package dev.flowkey;

import android.app.Instrumentation;
import android.os.Bundle;
import android.content.*;
import android.view.inputmethod.*;
import android.widget.EditText;
import org.vosk.*;
import java.io.*;

/** Installed separately on a test emulator. Contains no credentials and makes no network calls. */
public final class DeviceChecks extends Instrumentation {
    private String mode;
    @Override public void onCreate(Bundle args){super.onCreate(args);mode=args.getString("mode","core");start();}
    private void check(boolean yes,String label){if(!yes)throw new AssertionError(label);status(label);}
    private void status(String msg){Bundle b=new Bundle();b.putString("stream",msg+"\n");sendStatus(0,b);}
    private Object[] live;
    private void memory(String label)throws IOException{
        System.gc();
        android.os.SystemClock.sleep(300);
        StringBuilder stats=new StringBuilder(label);
        stats.append(" PSS ").append(android.os.Debug.getPss()).append(" kB");
        try(BufferedReader in=new BufferedReader(new FileReader("/proc/self/status"))){
            String line;
            while((line=in.readLine())!=null)
                if(line.startsWith("VmHWM:")||line.startsWith("VmRSS:")||line.startsWith("RssAnon:"))
                    stats.append(" ").append(line.trim());
        }
        status(stats.toString());
    }
    private void profile(Context c, Models models)throws Exception{
        memory("initial");
        Pinyin p=new Pinyin(c.getAssets().open("pinyin.bin"));
        WordIndex en=new WordIndex(c.getAssets().open("english.bin"));
        WordIndex follow=new WordIndex(c.getAssets().open("next.bin"));
        live=new Object[]{p,en,follow};
        for(String s:new String[]{"jtws","woxiangqubeijing","jintianwanshang","nihao","xi'an"})
            for(int i=1;i<=s.length();i++)p.candidates(s.substring(0,i));
        check(en.lookup("h",1).get(0).equals("have")&&follow.lookup("今天",1).get(0).equals("晚上"),"language indexes");
        memory("typing");
        for(int i=0;i<2;i++){
            long start=android.os.SystemClock.elapsedRealtime();
            String text=models.translate("明天我们一起去看电影吧");
            status("translation "+i+" "+(android.os.SystemClock.elapsedRealtime()-start)+" ms "+text);
            memory("mt"+i);
        }
        models.speech();
        memory("mt+speech");
        models.unload();
        memory("released");
        live=null;
    }
    private Throwable editorFailure;
    private void editor(){
        try{
            EditText e=new EditText(getTargetContext());
            e.setText("你好吗😀见");
            e.setSelection(3);
            InputConnection c=e.onCreateInputConnection(new EditorInfo());
            History h=new History();
            h.delete(c,false);
            check(e.getText().toString().equals("你好😀见"),"delete in middle");
            check(h.undo(c)!=null&&e.getSelectionStart()==3&&e.getText().toString().equals("你好吗😀见"),"restore middle");
            e.setSelection(1,5);
            h.delete(c,false);
            check(e.getText().toString().equals("你见"),"delete selection");
            check(h.undo(c)!=null&&e.getSelectionStart()==1&&e.getSelectionEnd()==5,"restore selection including emoji");
            check(h.clear(c,"ni")&&e.getText().length()==0,"clear entire document");
            check("ni".equals(h.undo(c))&&e.getText().toString().equals("你好吗😀见"),"restore document and spelling");
            e.setSelection(5);h.delete(c,false);h.delete(c,true);
            check(h.undo(c)!=null&&e.getText().toString().equals("你好吗😀见"),"undo continuous deletion");
            h.clear(c,"");e.setText("别的内容");
            check(h.undo(c)==null&&e.getText().toString().equals("别的内容"),"reject stale undo");
        }catch(Throwable t){editorFailure=t;}
    }
    @Override public void onStart(){
        Bundle result=new Bundle();
        try{
            Context c=getTargetContext();
            Tone.load(c.getAssets().open("phrases.txt"));
            Models models=new Models(c);
            if(mode.equals("memory")){profile(c,models);}else if(mode.equals("core")){
                runOnMainSync(this::editor);
                if(editorFailure!=null)throw editorFailure;
                check(Lexicon.search(c,"finna").size()>1,"SQLite lexicon lookup");
                Pinyin engine=new Pinyin(c.getAssets().open("pinyin.bin"));
                String[] forms={"jtws","j't'w's","jintianws","jintianwanshang"};
                for(String form:forms)check(engine.candidates(form).get(0).text.equals("今天晚上"),"shorthand "+form);
                check(Pinyin.display("jtws",engine.candidates("jtws").get(0).breaks).equals("j't'w's"),"syllable display");
                check(engine.candidates("xi'an").get(0).text.equals("西安"),"manual break");
                check(new WordIndex(c.getAssets().open("english.bin")).lookup("h",5).toString().equals("[have, he, has, his, how]"),"English completion");
                check(new WordIndex(c.getAssets().open("next.bin")).lookup("今天",3).toString().equals("[晚上, 下午, 天气]"),"Chinese next word");
                Personal user=new Personal(c);
                user.clear();

                user.choose("nvhai",new Pinyin.Choice("女孩",5,18),"");
                user.choose("nvhai",new Pinyin.Choice("女孩",5,18),"");
                user=new Personal(c);
                java.util.List<Pinyin.Choice> rows=engine.candidates("nh");
                user.rank(rows,"pnh",2);check(rows.get(0).text.equals("女孩"),"learn initials from full spelling");
                user.shortcut("nh","你好，朋友");user.rank(rows,"pnh",2);
                check(rows.get(0).text.equals("你好，朋友"),"custom shortcut precedence");
                user.shortcut("nh","");user.clear();rows=engine.candidates("nh");user.rank(rows,"pnh",2);
                check(rows.get(0).text.equals("你好"),"reset personal data");
                check(new Draft("今晚一起吃饭吗").render(Tone.HIP,models::translate).contains("down"),"offline idiom");
            } else if(mode.equals("translation")){
                String src="明天我们一起去看电影吧";
                check(Tone.HIP.phrase(src)==null,"bypass phrase dictionary");
                Draft draft=new Draft(src);
                String en=draft.render(Tone.HIP,models::translate);
                check(draft.render(Tone.WORK,x->{throw new AssertionError();}).contains("movies"),"reuse preview");
                check(en.matches(".*[A-Za-z].*"),"ONNX on Android: "+en);
            } else if(mode.equals("asr")){
                try(InputStream raw=getContext().getAssets().open("test.pcm"); Recognizer rec=new Recognizer(models.speech(),16000)) {
                    byte[] block=new byte[3200];int n;
                    String text="";
                    while((n=raw.read(block))!=-1)if(rec.acceptWaveForm(block,n))text+=Dictation.text(rec.getResult(),"text");
                    text+=Dictation.text(rec.getFinalResult(),"text");
                    check(text.length()>=5,"Mandarin audio on Android: "+text);
                }
            }
            models.unload();result.putString("stream","PASS "+mode+"\n");finish(-1,result);
        }catch(Throwable t){
            StringWriter msg=new StringWriter();t.printStackTrace(new PrintWriter(msg));
            result.putString("stream","FAIL\n"+msg.toString());finish(0,result);
        }
    }
}
