package dev.flowkey;

import java.io.*;
import java.security.*;
import java.util.*;

/** Compile unchanged against either release. Times include producing the full candidate list. */
public final class Performance {
    static volatile Object sink;
    static final String[] SPELLINGS=("jtws jtwsykm jintianws jintianwanshang j't'w's nihao nh woaini woxiangqubeijing "
            +"mingtianwanshangyikanchangdianying xi'an xian shurufa zhongguo xiaomishouji chongqing "
            +"zaoshanghao keyi woxianzaiyouyidianshi ruguomingtiantianqihaowomenjiuchuquwan").split(" ");
    static final String[] SENTENCES={
        "明天我们一起去看电影吧","明天下午三点在学校门口见","我想去纽约旅行","昨天下午我忘了带雨伞",
        "我今天不想去上班。","这首歌真好听","你打算什么时候回上海","我已经把文件发给你了",
        "他每天早上六点起床","我今天有点累","你今天晚上有空吗","这家餐厅离车站有多远"
    };
    static void report(String label,long[] ns) {
        Arrays.sort(ns);
        System.out.printf(Locale.ROOT,"%s  n=%d  p50=%.3f us  p95=%.3f us  avg=%.3f us%n",label,ns.length,
            ns[(ns.length-1)/2]/1e3,ns[(int)Math.ceil(ns.length*.95)-1]/1e3,Arrays.stream(ns).average().getAsDouble()/1e3);
    }
    static void measure(Pinyin p,String label,List<String> sequence,int reps){
        long[] samples=new long[sequence.size()*reps];
        int i=0;
        for(int r=-6;r<reps;r++){
            for(String key:sequence){
                if(key.length()==1)p.candidates("");
                long t=System.nanoTime();
                sink=p.candidates(key);
                long took=System.nanoTime()-t;
                if(r>=0)samples[i++]=took;
            }
        }
        report(label,samples);
    }
    static void erase(Pinyin p){
        int count=0;
        for(String word:SPELLINGS)count+=word.length()-1;
        long[] samples=new long[20*count];
        int index=0;
        for(int r=-3;r<20;r++){
            for(String s:SPELLINGS){
                p.candidates("");
                for(int i=1;i<=s.length();i++)sink=p.candidates(s.substring(0,i));
                for(int i=s.length()-1;i>=1;i--){
                    String key=s.substring(0,i);
                    long t=System.nanoTime();
                    sink=p.candidates(key);
                    long took=System.nanoTime()-t;
                    if(r>=0)samples[index++]=took;
                }
            }
        }
        report("backspace after typing",samples);
    }
    static void compare(Pinyin p,List<String> keys)throws Exception{
        Random rng=new Random(12);
        List<String> edits=new ArrayList<>(keys);
        for(int i=0;i<320;i++){
            String s=SPELLINGS[rng.nextInt(SPELLINGS.length)];
            int k=rng.nextInt(s.length());
            edits.add(s);
            edits.add(s.substring(0,k));
            edits.add(s.substring(0,k)+(i%2==0?"'":String.valueOf((char)('a'+rng.nextInt(26))))+s.substring(k));
            edits.add(s);
        }
        MessageDigest md=MessageDigest.getInstance("SHA-256");
        try(DataOutputStream out=new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(),md))){
            for(String s:edits){
                out.writeUTF(s);
                List<Pinyin.Choice> choices=p.candidates(s);
                out.writeInt(choices.size());
                for(Pinyin.Choice item:choices){
                    out.writeUTF(item.text);out.writeInt(item.consumed);out.writeLong(item.breaks);
                }
            }
        }
        System.out.println("candidate parity "+edits.size()+" "+HexFormat.of().formatHex(md.digest()));
    }
    public static void main(String[] args)throws Exception{
        File dir=new File(args[0]);
        if(!args[1].equals("mt")){
            long t=System.nanoTime();
            Pinyin p=new Pinyin(new FileInputStream(new File(dir,"pinyin.bin")));
            System.out.println("pinyin load ms "+(System.nanoTime()-t)/1e6);
            List<String> initials=new ArrayList<>(),typing=new ArrayList<>(),deleting=new ArrayList<>();
            for(char c='a';c<='z';c++)initials.add(String.valueOf(c));
            for(String s:SPELLINGS){
                for(int i=1;i<=s.length();i++)typing.add(s.substring(0,i));
                for(int i=s.length();i>=1;i--)deleting.add(s.substring(0,i));
            }
            long[] cold=new long[26];
            for(int i=0;i<26;i++){
                long start=System.nanoTime();
                sink=p.candidates(initials.get(i));
                cold[i]=System.nanoTime()-start;
            }
            report("first use of each letter",cold);
            measure(p,"first letter",initials,60);
            measure(p,"typing",typing,30);
            erase(p);
            typing.addAll(deleting);typing.addAll(initials);
            compare(p,typing);
            return;
        }
        Tone.load(new FileInputStream("assets/phrases.txt"));
        long t=System.nanoTime();
        try(Marian mt=new Marian(dir,new FileInputStream(new File(dir,"pieces.bin")))){
            System.out.println("mt load ms "+(System.nanoTime()-t)/1e6);
            t=System.nanoTime();sink=mt.translate("你准备几点回家");
            System.out.println("mt first ms "+(System.nanoTime()-t)/1e6);
            long[] times=new long[3*SENTENCES.length];
            for(int i=0;i<times.length;i++){
                String src=SENTENCES[i%SENTENCES.length];
                t=System.nanoTime();
                String en=mt.translate(src);
                times[i]=System.nanoTime()-t;
                if(i<SENTENCES.length)System.out.println(src+" -> "+en);
            }
            report("translation",times);
            long[] switches=new long[9];
            for(int i=0;i<3;i++){
                String src=SENTENCES[i];
                if(Tone.HIP.phrase(src)!=null)throw new AssertionError(src);
                Draft draft=new Draft(src);
                sink=draft.render(Tone.HIP,mt::translate);
                for(int j=0;j<3;j++){
                    Tone tone=new Tone[]{Tone.US,Tone.WORK,Tone.HIP}[j];
                    t=System.nanoTime();
                    sink=draft.render(tone,mt::translate);
                    switches[i*3+j]=System.nanoTime()-t;
                }
            }
            report("restyle current preview",switches);
        }
    }
}
