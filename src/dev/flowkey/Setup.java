package dev.flowkey;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.provider.Settings;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;

public final class Setup extends Activity {
    private static final int INK=0xff15213b,GRAY=0xff606d83,BLUE=0xff126ef6,SOFT=0xffeef4ff;
    private SharedPreferences prefs;
    private LinearLayout body;
    private TextView enable,choose,mic,tone;
    private EditText practice;
    private InputMethodManager imm;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private int lookup;
    private int dp(float n){return Math.round(getResources().getDisplayMetrics().density*n);}
    private GradientDrawable bg(int color,int r){
        GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(r));return g;
    }
    private TextView text(String label,float size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(label);t.setTextSize(size);t.setTextColor(color);
        t.setLineSpacing(0,1.08f);t.setGravity(Gravity.CENTER_VERTICAL);
        if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;
    }
    private void add(LinearLayout parent,View v,int height,int top){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,height<0?-2:dp(height));p.topMargin=dp(top);parent.addView(v,p);
    }
    private LinearLayout card(String title){
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(17),dp(15),dp(17),dp(17));box.setBackground(bg(Color.WHITE,19));add(body,box,-2,14);
        add(box,text(title,17,INK,true),-2,0);return box;
    }
    private TextView button(LinearLayout parent,String label,Runnable run,boolean primary){
        TextView b=text(label,15,primary?Color.WHITE:BLUE,true);
        b.setGravity(Gravity.CENTER);b.setBackground(bg(primary?BLUE:SOFT,12));b.setOnClickListener(v->run.run());
        add(parent,b,45,10);return b;
    }
    private void info(LinearLayout box,String s){add(box,text(s,13,GRAY,false),-2,7);}
    private Switch toggle(LinearLayout parent,String label,String key,boolean initial){
        Switch s=new Switch(this);s.setText(label);s.setTextSize(15);s.setTextColor(INK);
        s.setChecked(prefs.getBoolean(key,initial));s.setOnCheckedChangeListener((v,value)->prefs.edit().putBoolean(key,value).apply());
        add(parent,s,43,2);return s;
    }
    private EditText field(LinearLayout box,String hint){
        EditText e=new EditText(this);e.setHint(hint);e.setHintTextColor(0xff77859a);e.setTextColor(INK);
        e.setTextSize(16);e.setPadding(dp(13),dp(10),dp(13),dp(10));e.setBackground(bg(0xfff4f6fa,10));
        e.setMinHeight(dp(48));add(box,e,-2,10);return e;
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        prefs=Cloud.prefs(this);
        imm=getSystemService(InputMethodManager.class);
        if(Build.VERSION.SDK_INT>=26)getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR|View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        layout();
        if(getIntent().getBooleanExtra("mic",false))askMic();
    }
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);if(i.getBooleanExtra("mic",false))askMic();}
    @Override protected void onResume(){super.onResume();update();}
    @Override protected void onDestroy(){worker.shutdownNow();super.onDestroy();}
    private void layout(){
        ScrollView scroll=new ScrollView(this);scroll.setBackgroundColor(0xfff4f6fa);
        body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(17),dp(18),dp(17),dp(34));
        if(Build.VERSION.SDK_INT>=35)scroll.setOnApplyWindowInsetsListener((v,insets)->{
            Insets b=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.ime());
            v.setPadding(b.left,b.top,b.right,b.bottom);return insets;
        });
        scroll.addView(body);setContentView(scroll);
        body.setFocusableInTouchMode(true);body.requestFocus();
        TextView brand=text("Flow  语音输入法",23,INK,true);
        brand.setCompoundDrawablesWithIntrinsicBounds(R.drawable.icon,0,0,0);brand.setCompoundDrawablePadding(dp(12));
        add(body,brand,58,0);
        LinearLayout start=card("开始使用");
        enable=button(start,"启用输入法",()->startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)),true);
        choose=button(start,"切换到 Flow",imm::showInputMethodPicker,false);
        mic=button(start,"打开麦克风",this::askMic,false);
        LinearLayout tryBox=card("试一试");
        practice=field(tryBox,"长按空格说中文，松手翻译");
        practice.setMinLines(2);practice.setMaxLines(5);
        practice.setGravity(Gravity.TOP|Gravity.START);
        info(tryBox,"按住空格上滑可换模式。选中文字后点「译」即可翻译，长按「译」可选风格。删除键上滑清空，下滑撤回。");
        LinearLayout voice=card("语音与翻译");
        tone=button(voice,"",()->{
            String[] labels=new String[Tone.values().length];
            for(Tone t:Tone.values())labels[t.ordinal()]=t.label;
            new AlertDialog.Builder(this).setTitle("选择语音模式").setSingleChoiceItems(labels,Cloud.tone(this).ordinal(),
                (d,i)->{Cloud.setTone(this,Tone.values()[i]);d.dismiss();update();}).show();
        },false);
        toggle(voice,"先预览再填入","preview",false);
        info(voice,"关闭预览时，松手后自动填入当前输入框，不会自动发送。录音最长 30 秒。");
        button(voice,"俚语词典     ·     21,890 个词条",this::dictionary,false);
        LinearLayout words=card("分词与联想");
        toggle(words,"选词后联想下一词","predict",true);
        toggle(words,"在本机学习常用词","learn",true);
        info(words,"输入 jtws 可选「今天晚上」。拼音输入中，点左侧「分词」手动切分。选过的短词、对应缩写和接续词会保存在应用私有目录，可随时清空。");
        button(words,"管理自定义短语",this::shortcuts,false);
        button(words,"清空学习记录",()->new AlertDialog.Builder(this).setTitle("清空学习记录？")
            .setMessage("将清除本机选词偏好和接续记录，自定义短语会保留。")
            .setNegativeButton("取消",null).setPositiveButton("清空",(d,i)->{new Personal(this).clear();toast("已清空");}).show(),false);
        LinearLayout ai=card("OpenAI  ·  可选");
        boolean saved=prefs.contains("secret");
        info(ai,"默认在本机处理。保存新密钥后开启联网翻译，语音识别单独选择。联网翻译会发送本次原文和相关用语提示，开启联网识别会上传本次录音。使用你的 API 额度，可能产生费用。");
        Switch online=toggle(ai,"OpenAI 翻译","online",false);
        Switch audio=toggle(ai,"OpenAI 语音识别","audio",false);
        online.setEnabled(saved);audio.setEnabled(saved);
        toggle(ai,"嘻哈模式保留原话中的粗口","explicit",false);
        info(ai,"翻译模型可修改。语音识别使用 "+OpenAI.STT+"。");
        EditText model=field(ai,OpenAI.MODEL);model.setSingleLine(true);
        model.setText(prefs.getString("model",OpenAI.MODEL));
        EditText token=field(ai,saved?"密钥已加密保存，输入可更新":"粘贴你的 OpenAI API Key");
        token.setSingleLine(true);token.setSaveEnabled(false);
        token.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        token.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        button(ai,"保存设置",()->{
            try{
                String key=token.getText().toString().trim();
                if(!key.isEmpty()){
                    Cloud.save(this,key);
                    online.setEnabled(true);audio.setEnabled(true);online.setChecked(true);token.setText("");
                    token.setHint("密钥已加密保存，输入可更新");
                }
                String m=model.getText().toString().trim();
                prefs.edit().putString("model",m.isEmpty()?OpenAI.MODEL:m).apply();
                toast("设置已保存");
            }catch(Exception ex){toast("密钥保存失败，请检查系统密钥库");}
        },true);
        button(ai,"测试翻译连接",()->{
            if(!prefs.contains("secret")){toast("请先保存密钥");return;}
            toast("正在测试固定例句「今晚一起吃饭吗」");
            worker.execute(()->{
                try{String result=Cloud.translate(this,"今晚一起吃饭吗",Tone.HIP);runOnUiThread(()->toast(result));}
                catch(Exception e){String msg=e.getMessage();runOnUiThread(()->toast("连接失败 "+(msg!=null&&msg.matches("HTTP [0-9]+")?msg:"请检查网络、模型与密钥")));}
            });
        },false);
        button(ai,"移除密钥并关闭联网",()->{
            prefs.edit().remove("secret").remove("iv").putBoolean("online",false).putBoolean("audio",false).apply();
            token.setText("");token.setHint("粘贴你的 OpenAI API Key");
            online.setChecked(false);online.setEnabled(false);audio.setChecked(false);audio.setEnabled(false);
            toast("已移除");
        },false);
        info(body,"普通打字不上传。密钥通过 Android Keystore 加密保存。本机识别使用 Vosk，翻译使用 OPUS-MT。离线结果可能有误，请核对数字和专名。");
        button(body,"词库来源与开源许可",this::notices,false);
        update();
    }
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    private void update(){
        boolean enabled=false;
        for(InputMethodInfo i:imm.getEnabledInputMethodList())if(i.getPackageName().equals(getPackageName()))enabled=true;

        String id=Settings.Secure.getString(getContentResolver(),Settings.Secure.DEFAULT_INPUT_METHOD);
        enabled=enabled||id!=null&&id.startsWith(getPackageName()+"/");
        enable.setText(enabled?"✓  已启用 Flow     ·     管理键盘":"1    在系统中启用 Flow");
        enable.setTextColor(enabled?BLUE:Color.WHITE);
        enable.setBackground(bg(enabled?SOFT:BLUE,12));
        choose.setText(id!=null&&id.startsWith(getPackageName()+"/")?"✓  当前使用 Flow     ·     切换":"2    选择 Flow 输入法");
        mic.setText(checkSelfPermission(Manifest.permission.RECORD_AUDIO)==0?"✓  麦克风已授权":"3    允许麦克风录音");
        tone.setText(Cloud.tone(this).label+"    ⌄");
    }
    private void askMic(){
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=0)
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},5);
        else toast("已授权，回到输入框长按空格即可");
    }
    @Override public void onRequestPermissionsResult(int request,String[] names,int[] results){
        super.onRequestPermissionsResult(request,names,results);update();
        if(results.length>0&&results[0]!=0)toast("可以在应用权限中打开麦克风，打字不受影响");
    }
    private void shortcuts(){
        Personal dict=new Personal(this);
        java.util.List<String> codes=new ArrayList<>(dict.codes());
        String[] labels=new String[codes.size()+1];
        labels[0]="＋  新增短语";
        for(int i=0;i<codes.size();i++)labels[i+1]=codes.get(i)+"    →    "+dict.custom(codes.get(i));
        new AlertDialog.Builder(this).setTitle("自定义短语").setItems(labels,(d,i)->{
            String code=i==0?"":codes.get(i-1);
            LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(20),0,dp(20),0);
            info(box,"中文模式下输入缩写，短语会排在首位。请勿存入密码或密钥。");
            EditText key=field(box,"2 至 24 位字母，例如 wdz");
            key.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
            key.setSingleLine(true);key.setText(code);key.setEnabled(i==0);
            EditText phrase=field(box,"常用短语，最多 60 个字符");
            phrase.setText(dict.custom(code));
            AlertDialog.Builder builder=new AlertDialog.Builder(this).setTitle(i==0?"新增短语":"编辑短语")
                .setView(box).setPositiveButton("保存",null).setNegativeButton("取消",null);
            if(i>0)builder.setNeutralButton("删除",(v,j)->{dict.shortcut(code,"");toast("已删除");});
            AlertDialog dialog=builder.show();
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                String k=key.getText().toString().trim().toLowerCase(Locale.US),value=phrase.getText().toString().trim();
                if(!k.matches("[a-z]{2,24}")){key.setError("请填写 2 至 24 位字母");return;}
                if(i==0&&!dict.custom(k).isEmpty()){key.setError("已有这个缩写，请在列表中选择编辑");return;}
                if(value.isEmpty()||value.length()>60){phrase.setError("请输入 1 至 60 个字符");return;}
                dict.shortcut(k,value);dialog.dismiss();toast("已保存 "+k);
            });
        }).setNegativeButton("关闭",null).show();
    }
    private void dictionary(){
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(18),0,dp(18),0);
        EditText q=field(box,"输入英文词头或常用中文意思");q.setSingleLine(true);
        info(box,"英文释义来自 Wiktionary / Kaikki。AAE 表示非裔美国英语。dated 表示过时，vulgar 或 offensive 表示粗俗或冒犯。");
        ListView list=new ListView(this);add(box,list,315,8);
        Runnable search=()->{
            int id=++lookup;
            String term=q.getText().toString().trim();
            worker.execute(()->{
                List<String> lines=new ArrayList<>();
                try{
                    for(String[] item:Lexicon.search(this,term))lines.add(item[0]+"  ·  "+item[1]+"\n"+item[2]);
                    if(lines.isEmpty())lines.add("没有匹配项，可试试 no cap");
                }catch(Exception e){lines.add("暂时无法读取词典");}
                runOnUiThread(()->{if(id==lookup)list.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,lines){
                    public View getView(int pos,View old,ViewGroup parent){
                        TextView t=(TextView)super.getView(pos,old,parent);t.setSingleLine(false);t.setTextSize(15);
                        t.setPadding(0,dp(11),0,dp(11));return t;
                    }
                });});
            });
        };
        q.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence t,int a,int b,int c){}
            public void onTextChanged(CharSequence t,int a,int b,int c){}
            public void afterTextChanged(Editable t){q.removeCallbacks(search);q.postDelayed(search,160);}
        });
        new AlertDialog.Builder(this).setTitle("俚语词典").setView(box).setPositiveButton("关闭",null).show();
        search.run();
    }
    private void notices(){
        try{
            String[] names=getAssets().list("licenses");
            new AlertDialog.Builder(this).setTitle("来源与许可").setItems(names,(d,i)->{
                try(java.util.Scanner in=new java.util.Scanner(getAssets().open("licenses/"+names[i]),"UTF-8")){
                    new AlertDialog.Builder(this).setMessage(in.useDelimiter("\\A").next()).setPositiveButton("关闭",null).show();
                }catch(Exception ignored){}
            }).show();
        }catch(Exception ignored){}
    }
}
