package dev.flowkey;

import java.io.*;
import org.vosk.*;
import org.json.JSONObject;

public class SpeechTest {
    public static void main(String[] args)throws Exception{
        LibVosk.setLogLevel(LogLevel.WARNINGS);
        long start=System.nanoTime();
        try(Model model=new Model(args[0])){
            System.out.printf("Vosk loading %.1f ms%n",(System.nanoTime()-start)/1e6);
            for(int i=1;i<args.length;i++){
                start=System.nanoTime();
                try(Recognizer rec=new Recognizer(model,16000); InputStream audio=new FileInputStream(args[i])){
                    byte[] bytes=new byte[3200];
                    int n,frames=0,changes=0,size=0;
                    String whole="",last="";
                    while((n=audio.read(bytes))>=0){
                        size+=n;
                        boolean end=rec.acceptWaveForm(bytes,n);
                        if(end)whole+=new JSONObject(rec.getResult()).getString("text");
                        String text=whole+(end?"":new JSONObject(rec.getPartialResult()).getString("partial"));
                        frames++;
                        if(!text.isEmpty()&&!text.equals(last)){changes++;last=text;}
                    }
                    whole+=new JSONObject(rec.getFinalResult()).getString("text");
                    if(whole.trim().isEmpty())throw new AssertionError("empty speech");
                    System.out.printf("audio %.2f s, decode %.1f ms, caption changes %d / %d, %s%n",
                            size/32000.0,(System.nanoTime()-start)/1e6,changes,frames,whole);
                }
            }
        }
    }
}
