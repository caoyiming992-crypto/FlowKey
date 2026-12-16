package dev.flowkey;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.inputmethodservice.InputMethodService;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;

public final class FlowIME extends InputMethodService {
    final Handler ui=new Handler(Looper.getMainLooper());
    final History undo=new History();
    private Models models;
    private Pinyin pinyin;
    Keyboard board;
    private FrameLayout root;
    private Panel panel;
    boolean chinese=true,shift,caps,privateField;
    String page="",raw="",english="",action="enter";
    final List<Pinyin.Choice> choices=new ArrayList<>();
    private WordIndex englishWords,following;
    private Personal personal;
    private String previous="";
    boolean predicting;
    private boolean noLearn;
    private SharedPreferences prefs;
    private long shiftAt;
    private int generation;
    private Dictation recording;
    private Future<?> pending;
    private History.Snapshot anchor;
    private boolean fromSelection,cloudFailed;
    private String transcript="",output="";
    private Draft draft;
    private final Runnable purge=()->models.worker.execute(models::unload);
    private final Runnable forget=()->{undo.forget();redraw();};

    @Override public void onCreate(){
        super.onCreate();
        models=new Models(this);
        prefs=Cloud.prefs(this);
        personal=new Personal(this);
        models.worker.execute(()->{
            try{
                Tone.load(getAssets().open("phrases.txt"));
                Pinyin p=new Pinyin(getAssets().open("pinyin.bin"));
                WordIndex en=new WordIndex(getAssets().open("english.bin"));
                WordIndex next=new WordIndex(getAssets().open("next.bin"));
                ui.post(()->{pinyin=p;englishWords=en;following=next;refresh();});
            }catch(Exception e){ui.post(()->notice("拼音词库加载失败"));}
        });
    }
    @Override public boolean onEvaluateFullscreenMode(){return false;}
    @Override public View onCreateInputView(){
        root=new FrameLayout(this);
        board=new Keyboard(this);
        panel=new Panel(this);
        root.addView(board,new FrameLayout.LayoutParams(-1,-2));
        root.addView(panel,new FrameLayout.LayoutParams(-1,-1));
        return root;
    }
    @Override public void onStartInput(EditorInfo info,boolean restarting){
        super.onStartInput(info,restarting);
        reset();
        int cls=info.inputType&InputType.TYPE_MASK_CLASS;
        int v=info.inputType&InputType.TYPE_MASK_VARIATION;
        privateField=cls==InputType.TYPE_CLASS_TEXT && (v==128||v==144||v==224)
                ||cls==InputType.TYPE_CLASS_NUMBER && v==16;
        noLearn=privateField||(info.imeOptions&EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)!=0;

        boolean numeric=cls==2||cls==3||cls==4;
        chinese=!privateField&&!numeric&&v!=InputType.TYPE_TEXT_VARIATION_URI&&v!=InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS&&prefs.getBoolean("zh",true);
        page=numeric?"num":"";
        action="enter";
        if((info.imeOptions&EditorInfo.IME_FLAG_NO_ENTER_ACTION)==0){
            switch(info.imeOptions&EditorInfo.IME_MASK_ACTION){
                case EditorInfo.IME_ACTION_DONE:action="完成";break;
                case EditorInfo.IME_ACTION_SEND:action="发送";break;
                case EditorInfo.IME_ACTION_SEARCH:action="搜索";break;
                case EditorInfo.IME_ACTION_NEXT:action="下一项";break;
                case EditorInfo.IME_ACTION_GO:action="前往";break;
            }
        }
        redraw();
    }
    @Override public void onStartInputView(EditorInfo info,boolean restarting){
        super.onStartInputView(info,restarting);
        expireModels(60000);
        board.resetTouch();redraw();
    }
    private void reset(){
        cancelVoice();
        if(board!=null)board.resetTouch();
        if(pinyin!=null)pinyin.reset();
        previous=raw=english="";predicting=false;caps=shift=false;undo.forget();choices.clear();
        ui.removeCallbacks(forget);
    }
    private void expireModels(long delay){
        ui.removeCallbacks(purge);
        ui.postDelayed(purge,delay);
    }
    @Override public void onTrimMemory(int level){
        super.onTrimMemory(level);
        if(level>=TRIM_MEMORY_RUNNING_LOW&&models!=null&&!models.worker.isShutdown()){
            ui.removeCallbacks(purge);
            purge.run();
        }
    }
    @Override public void onFinishInputView(boolean finishing){reset();expireModels(20000);super.onFinishInputView(finishing);}
    @Override public void onFinishInput(){reset();super.onFinishInput();}
    @Override public void onDestroy(){
        reset();ui.removeCallbacksAndMessages(null);
        models.worker.execute(models::unload);models.worker.shutdown();super.onDestroy();
    }
    void redraw(){if(board!=null)board.invalidate();}
    void notice(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    private InputConnection input(){return getCurrentInputConnection();}
    void refresh(){
        choices.clear();predicting=false;
        if(pinyin!=null&&(raw.isEmpty()||privateField))pinyin.reset();
        if(!privateField&&!raw.isEmpty()){
            if(pinyin!=null)choices.addAll(pinyin.candidates(raw));
            else choices.add(new Pinyin.Choice(raw,raw.length()));
            if(!noLearn&&raw.indexOf(39)<0)personal.rank(choices,"p"+raw,raw.length());
        }else if(!privateField&&!english.isEmpty()){
            choices.add(new Pinyin.Choice(english,english.length()));
            String prefix=english.toLowerCase(Locale.US);
            if(englishWords!=null)for(String word:englishWords.lookup(prefix,26)){
                String label=english+word.substring(prefix.length());
                choices.add(new Pinyin.Choice(caps?label.toUpperCase(Locale.US):label,english.length()));
            }
            if(!noLearn)personal.rank(choices,"e"+prefix,english.length());
        }else if(!privateField&&chinese&&following!=null&&!previous.isEmpty()&&page.isEmpty()&&prefs.getBoolean("predict",true)){
            Set<String> next=new LinkedHashSet<>();
            for(int n=Math.min(5,previous.length());n>=1;n--){
                next.addAll(following.lookup(previous.substring(previous.length()-n),18));
                if(next.size()>=5)break;
            }
            for(String word:next)choices.add(new Pinyin.Choice(word,0));
            if(!noLearn)personal.rank(choices,"n"+previous,0);
            predicting=!choices.isEmpty();
        }
        if(board!=null)board.resetChoices();
        redraw();
    }
    String spelling(){
        return Pinyin.display(raw,choices.isEmpty()?0:choices.get(0).breaks);
    }
    void choose(int index){
        if(index>=choices.size()||input()==null)return;
        Pinyin.Choice item=choices.get(index);
        if(!raw.isEmpty()||predicting){
            String used=raw.substring(0,item.consumed);
            if(input().commitText(item.text,1)){
                if(!noLearn&&personal.custom(used).isEmpty())personal.choose(used,item,previous);
                previous=item.text.matches("[一-龥]{1,12}")?item.text:"";
                raw=raw.substring(item.consumed);
            }
        }else if(!english.isEmpty()){
            CharSequence prior=input().getTextBeforeCursor(english.length(),0);
            if(prior!=null&&english.contentEquals(prior)){
                commit(item.text.substring(english.length()));
                if(!noLearn&&index>0)personal.english(english,item.text);
            }
            english="";
        }
        refresh();
    }
    private void commit(String s){if(input()!=null&&!s.isEmpty())input().commitText(s,1);}
    private void flush(){
        if(!raw.isEmpty()){
            if(choices.isEmpty())commit(raw);
            else {
                Pinyin.Choice best=choices.get(0);
                commit(best.text);
                if(!noLearn&&best.consumed==raw.length()&&personal.custom(raw).isEmpty())personal.choose(raw,best,previous);
                if(best.consumed<raw.length())commit(raw.substring(best.consumed));
                previous=best.text.matches("[一-龥]{1,12}")?best.text:"";
            }
        }
        raw=english="";refresh();
    }
    void literal(String s){
        flush();previous="";commit(s);refresh();
    }
    void openSettings(boolean mic){
        Intent i=new Intent(this,Setup.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if(mic)i.putExtra("mic",true);
        startActivity(i);
    }
    void press(String key){
        InputConnection c=input();
        if(c==null)return;
        if(!key.equals("@restore")&&!key.equals("@del")&&!key.equals("@repeat")&&!key.equals("@clear"))undo.forget();
        if(key.startsWith("@")&&!key.equals("@split")&&!(key.equals("@space")&&!raw.isEmpty()))previous="";
        switch(key){
            case "@split":
                if(!raw.isEmpty()&&!raw.endsWith("'")&&raw.length()<48)raw+="'";
                break;
            case "@settings": openSettings(false);break;
            case "@pick": ((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker();break;
            case "@hide":requestHideSelf(0);break;
            case "@voice":
                if(privateField){notice("隐私输入框不启用语音或翻译");return;}
                flush();previous="";refresh();
                CharSequence selected=c.getSelectedText(0);
                if(selected!=null&&selected.length()>0){
                    if(selected.length()>200){notice("请选中不超过 200 字的短句");return;}
                    anchor=History.read(c);fromSelection=true;
                    transcript=selected.toString();
                    translate(Cloud.tone(this)==Tone.ZH?Tone.HIP:Cloud.tone(this));
                }else startVoice(false);
                return;
            case "@mode":if(!privateField)panel.modes(false);return;
            case "@lang":
                flush();previous="";chinese=!chinese;page="";shift=caps=false;
                if(!noLearn)prefs.edit().putBoolean("zh",chinese).apply();
                break;
            case "@shift":
                long now=SystemClock.uptimeMillis();
                if(shift&&!caps&&now-shiftAt<360)caps=true;
                else {caps=false;shift=!shift;}
                shiftAt=now;break;
            case "@space":
                if(raw.isEmpty()){commit(" ");english="";}
                else {flush();}
                break;
            case "@enter":
                if(!raw.isEmpty()){commit(raw);raw="";}
                else if(!action.equals("enter"))sendDefaultEditorAction(true);
                else sendKeyChar('\n');
                english="";break;
            case "@num":case "@sym":case "@emoji":case "@abc":
                flush();previous="";page=key.equals("@abc")?"":key.substring(1);break;
            case "@del":case "@repeat":
                if(!raw.isEmpty()){raw=raw.substring(0,raw.length()-1);break;}
                english="";
                if(noLearn)History.ordinaryDelete(c);
                else {undo.delete(c,key.equals("@repeat"));expire();}
                break;
            case "@clear":
                if(!noLearn){
                    if(undo.clear(c,raw)){raw=english="";expire();}
                    else notice("当前输入框没有可安全清空的内容");
                }
                break;
            case "@restore":
                if(!noLearn){
                    String old=undo.undo(c);
                    if(old==null)notice("没有可撤回的删除");
                    else raw=old;
                }
                break;
            case "@cancel":raw=english="";break;
            default:
                if(key.startsWith("@")&&key.length()>1)return;
                if(key.length()==1&&key.charAt(0)>='a'&&key.charAt(0)<='z'&&page.isEmpty()){
                    if(chinese&&!shift&&!privateField) {
                        if(raw.length()>=48)flush();
                        raw+=key;
                    }else{
                        String typed=shift?key.toUpperCase(Locale.US):key;
                        commit(typed);
                        if(!privateField&&english.length()<30)english+=typed;
                        if(!caps)shift=false;
                    }
                }else{flush();previous="";commit(key);}
        }
        refresh();
    }
    private void expire(){ui.removeCallbacks(forget);ui.postDelayed(forget,60000);}
    void cancelVoice(){
        generation++;
        if(pending!=null||recording!=null)expireModels(60000);
        if(recording!=null)recording.cancel();
        recording=null;
        if(pending!=null)pending.cancel(true);
        pending=null;draft=null;anchor=null;fromSelection=false;transcript=output="";cloudFailed=false;
        if(panel!=null)panel.hide();
    }
    boolean startVoice(boolean hold){
        if(privateField){commit(" ");return false;}
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            openSettings(true);return false;
        }
        flush();previous="";refresh();cancelVoice();
        anchor=History.read(input());
        final int id=generation;
        panel.listen(hold);
        ui.removeCallbacks(purge);
        recording=new Dictation(models,new Dictation.Listener(){
            public void level(float volume){if(id==generation)panel.level(volume);}
            public void partial(String text){if(id==generation)panel.partial(text);}
            public void finished(String s,String error){
                if(id!=generation)return;
                cloudFailed=recording.fallback;
                recording=null;
                if(!error.isEmpty()){expireModels(60000);panel.error(error);return;}
                transcript=s;
                translate(Cloud.tone(FlowIME.this));
            }
        });
        return true;
    }
    void slide(float x,float dy){if(recording!=null)panel.slide(x,dy);}
    void releaseVoice(){
        if(recording==null)return;
        int choice=panel.hover;
        if(choice==0){cancelVoice();panel.modes(false);return;}
        if(choice==1){cancelVoice();startVoice(false);return;}
        if(choice==2){
            Tone next=Cloud.tone(this)==Tone.ZH?Tone.values()[prefs.getInt("englishTone",0)]:Tone.ZH;
            Cloud.setTone(this,next);
        }
        panel.busy("正在识别普通话…");recording.finish();
    }
    void translate(Tone tone){
        if(transcript.isEmpty())return;
        String src=transcript;
        if(draft==null||!draft.source.equals(src))draft=new Draft(src);
        Draft current=draft;
        int id=++generation;
        // Never send a result into a field the user navigated away from.
        boolean online=tone!=Tone.ZH&&prefs.getBoolean("online",false);
        panel.busy(online?"OpenAI 翻译中…":"正在本机处理…");
        ui.removeCallbacks(purge);
        pending=models.worker.submit(()->{
            try{
                String answer=null;
                boolean failed=cloudFailed;
                if(online){
                    try{answer=Cloud.translate(this,src,tone);}
                    catch(Exception e){failed=true;}
                }
                if(Thread.currentThread().isInterrupted())return;
                if(answer==null)answer=current.render(tone,models::translate);
                String result=answer;
                boolean warn=failed;
                ui.post(()->{
                    if(id!=generation)return;
                    expireModels(60000);
                    output=result;
                    if(!warn&&!fromSelection&&!prefs.getBoolean("preview",false)&&anchor!=null&&anchor.same(History.read(input())))
                        insert(false);
                    else panel.result(src,output,tone,warn);
                });
            }catch(Exception|LinkageError e){
                ui.post(()->{if(id==generation){expireModels(60000);panel.error("翻译失败，请缩短句子重试或保留原文");}});
            }
        });
    }
    void insert(boolean original){
        if(input()==null||privateField){cancelVoice();return;}
        String value=original?transcript:output;
        if(fromSelection){
            CharSequence s=input().getSelectedText(0);
            if(s==null||!transcript.contentEquals(s)){notice("选区已改变，已取消替换");cancelVoice();return;}
        }
        if(!value.isEmpty())commit(value);
        cancelVoice();
    }
    String source(){return transcript;}
}
