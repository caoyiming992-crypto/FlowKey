package dev.flowkey;

import org.json.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.io.*;
import java.util.*;

public class ContractTest {
    static int checks;
    static void check(boolean ok){if(!ok)throw new AssertionError("case "+(checks+1));checks++;}
    public static void main(String[] args)throws Exception{
        Tone.load(new FileInputStream("assets/phrases.txt"));
        check(Tone.HIP.phrase("今晚一起吃饭吗？").contains("down"));
        check(Tone.WORK.phrase("今晚一起吃饭吗？").startsWith("Would"));
        check(Tone.US.phrase("我不想去。").contains("don't"));
        check(Tone.HIP.local("Are you free tonight?").equals("You free tonight?"));
        check(Tone.HIP.local("I don't want to go to work today.").equals("I don't wanna go to work today."));
        check(Tone.HIP.local("I will be there at 3:30 p.m.").contains("3:30"));
        check(Tone.HIP.local("I'm going to Boston.").equals("I'm going to Boston."));
        Draft draft=new Draft("明天我们一起去看电影吧");
        int[] calls={0};
        Draft.Translator stub=src->{calls[0]++;return "Let's go to the movies tomorrow.";};
        check(draft.render(Tone.ZH,stub).equals(draft.source)&&calls[0]==0);
        check(draft.render(Tone.HIP,stub).equals("Let's catch a movie tomorrow."));
        check(draft.render(Tone.WORK,stub).equals("Let's go to the movies tomorrow.")&&calls[0]==1);
        check(new Draft(draft.source).render(Tone.US,stub).contains("movies")&&calls[0]==2);
        check(new Draft("今晚一起吃饭吗").render(Tone.HIP,stub).contains("down")&&calls[0]==2);
        String s="别忘了，明天八点。";
        JSONObject r=new JSONObject(new String(OpenAI.request(OpenAI.MODEL,s,Tone.HIP,"no cap",false),"UTF-8"));
        check(!r.getBoolean("store")&&r.getString("input").equals(s));
        check(r.getString("instructions").contains("habitual be")&&r.getString("instructions").contains("no cap"));
        JSONArray output=new JSONArray().put(new JSONObject().put("type","reasoning")).put(
            new JSONObject().put("type","message").put("content",new JSONArray().put(
                new JSONObject().put("type","output_text").put("text","Don't forget, 8 tomorrow."))));
        check(OpenAI.parse(new JSONObject().put("output",output).put("status","completed")).startsWith("Don't forget"));
        try {OpenAI.parse(new JSONObject().put("output",output).put("status","incomplete"));throw new AssertionError();}
        catch(IOException expected){checks++;}
        byte[] audio=OpenAI.audio(new byte[32000]);
        String wire=new String(audio,StandardCharsets.ISO_8859_1);
        int at=wire.indexOf("RIFF");
        ByteBuffer wav=ByteBuffer.wrap(audio).order(ByteOrder.LITTLE_ENDIAN);
        check(at>0&&wav.getInt(at+24)==16000&&wav.getInt(at+40)==32000);
        check(wire.contains("name=\"file\"")&&wire.contains(OpenAI.STT)&&wire.endsWith(OpenAI.BOUNDARY+"--\r\n"));
        check(new History.Snapshot("你😀好",3,3).backward().same(new History.Snapshot("你好",1,1)));
        check(new History.Snapshot("abcde",4,1).backward().same(new History.Snapshot("ae",1,1)));
        check(!new History.Snapshot("abc",2,2).same(new History.Snapshot("def",2,2)));
        System.out.println(checks+" checks passed. Phrase variants: "+Tone.phrases.size());
    }
}
