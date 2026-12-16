package dev.flowkey;

import java.io.*;
import java.util.*;

/** Bounded N-best decoding. Explicit apostrophes must fall on syllable boundaries. */
final class Pinyin {
    static final class Choice {
        final String text;
        final int consumed;
        final long breaks;
        Choice(String value,int count){this(value,count,0);}
        Choice(String value,int count,long cuts){text=value;consumed=count;breaks=cuts;}
        public String toString(){return text;}
    }
    private static final class Path {
        final String value;
        final int cost;
        final long cuts;
        Path(String s,int score,long bits){value=s;cost=score;cuts=bits;}
    }
    private final WordIndex lex;
    // The beam for an endpoint only depends on what was typed up to it.
    // Keep endpoints for the active composition only, before personal ranking.
    private static final class Prefix {
        final List<Path> paths=new ArrayList<>(7);
        int row=-1;
        List<Choice> choices;
        List<Choice> shorter;
        String spelling;
    }
    private final List<Prefix> prefixes=new ArrayList<>();
    private final Prefix[] single=new Prefix[26];
    private final List<List<String>> partials=new ArrayList<>(26);
    private String last="";
    private long separators;
    Pinyin(InputStream data)throws IOException{
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(data,16384))){
            for(int i=0;i<26;i++){
                int count=in.readUnsignedByte();
                List<String> words=new ArrayList<>(count);
                for(int j=0;j<count;j++)words.add(in.readUTF());
                partials.add(words);
            }
            lex=new WordIndex(in);
        }
        Prefix root=new Prefix();
        root.paths.add(new Path("",0,0));
        prefixes.add(root);
    }
    void reset(){
        if(prefixes.size()>1)prefixes.subList(1,prefixes.size()).clear();
        last="";
        separators=0;
    }
    private static void offer(List<Path> paths,Path item){
        int i=0;
        while(i<paths.size()&&paths.get(i).cost<=item.cost)i++;
        if(i<6){
            paths.add(i,item);
            if(paths.size()>6)paths.remove(6);
        }
    }
    private void put(Map<String,Choice> out,String word,int used,long mask){
        if(!out.containsKey(word))out.put(word,new Choice(word,used,mask));
    }
    static String display(String raw,long bits){
        if(bits==0||raw.indexOf('\'')>=0)return raw;
        StringBuilder s=new StringBuilder();
        for(int i=0;i<raw.length();i++){
            if(i>0&&(bits&(1L<<(i-1)))!=0)s.append('\'');
            s.append(raw.charAt(i));
        }
        return s.toString();
    }
    private Prefix extend(String input,int j,long must){
        int letter=input.charAt(0)-'a';
        boolean fixed=j==1&&(must&1)==0&&letter>=0&&letter<26;
        if(fixed&&single[letter]!=null)return single[letter];
        Prefix end=new Prefix();
        List<Path> dest=end.paths;
        for(int i=Math.max(0,j-31);i<j;i++){
            List<Path> source=prefixes.get(i).paths;
            if(source.isEmpty())continue;
            int k=lex.findAscii(input,i,j);
            if(i==0)end.row=k;
            if(k<0)continue;
            int at=lex.start(k),p=at+1;
            long required=must&((1L<<j)-1)&(-1L<<i);
            for(int t=0;t<Math.min(lex.count(at),12);t++,p=lex.next(p)){
                long bits=(long)lex.mask(p)<<i;
                if((bits&required)!=required)continue;
                int score=lex.cost(p);
                if(dest.size()==6&&score+source.get(0).cost>=dest.get(5).cost)continue;
                String word=lex.word(p);
                for(Path pre:source){
                    int cost=pre.cost+score;
                    if(dest.size()==6&&cost>=dest.get(5).cost)break;
                    offer(dest,new Path(pre.value+word,cost,pre.cuts|bits));
                }
            }
        }
        if(fixed)single[letter]=end;
        return end;
    }
    private List<String> complete(String key){
        int c=key.charAt(0)-'a';
        return key.length()==1&&c>=0&&c<26?partials.get(c):lex.completions(key);
    }
    List<Choice> candidates(String raw){
        int length=raw.length();
        if(length==1){
            int letter=raw.charAt(0)-'a';
            Prefix first=letter>=0&&letter<26?single[letter]:null;
            if(first!=null&&raw.equals(first.spelling)){
                while(prefixes.size()>1)prefixes.remove(prefixes.size()-1);
                prefixes.add(first);
                last=raw;separators=0;
                return new ArrayList<>(first.choices);
            }
        }
        if(length>0&&separators==0&&last.startsWith(raw)){
            Prefix earlier=prefixes.get(length);
            if(raw.equals(earlier.spelling)){
                while(prefixes.size()>length+1)prefixes.remove(prefixes.size()-1);
                last=raw;
                return new ArrayList<>(earlier.choices);
            }
        }
        String input=raw.indexOf(39)<0?raw:raw.replace("'","");
        int n=input.length();
        if(n==0){reset();return Collections.emptyList();}
        int[] consumed=new int[n+1];long must=0;
        for(int i=0,j=0;i<raw.length();i++){
            if(raw.charAt(i)=='\'')must|=1L<<(j-1);
            else j++;
            consumed[j]=i+1;
        }
        int common=0;
        int max=Math.min(Math.min(last.length(),n),Long.numberOfTrailingZeros(must^separators));
        while(common<max&&input.charAt(common)==last.charAt(common))common++;
        while(prefixes.size()>common+1)prefixes.remove(prefixes.size()-1);
        for(int j=common+1;j<=n;j++)prefixes.add(extend(input,j,must));
        last=input;
        separators=must;
        Prefix tail=prefixes.get(n);
        // Callers can reorder their own copy or insert a personal shortcut.
        if(raw.equals(tail.spelling))return new ArrayList<>(tail.choices);
        Map<String,Choice> out=new LinkedHashMap<>();
        if(n==1){
            String initials="bpmfdtnlgkhjqxrzcsyw";
            int i=initials.indexOf(input);
            if(i>=0)put(out,String.valueOf("不跑没发的他你了个可好就去想人再才是有我".charAt(i)),raw.length(),1);
        }
        for(Path path:tail.paths){
            if(path.cost>tail.paths.get(0).cost+540)break;
            put(out,path.value,raw.length(),path.cuts);
        }
        if(tail.paths.isEmpty()||n==1){
            int start=n-1;
            while(start>0&&prefixes.get(start).paths.isEmpty())start--;
            Path pre=prefixes.get(start).paths.get(0);
            for(String word:complete(input.substring(start)))
                put(out,pre.value+word,raw.length(),pre.cuts);
        }
        for(int j=n;j>0;j--){
            Prefix prefix=prefixes.get(j);
            if(prefix.row<0)continue;
            if(j<n&&prefix.shorter!=null&&prefix.shorter.get(0).consumed==consumed[j]){
                for(Choice item:prefix.shorter)out.putIfAbsent(item.text,item);
                continue;
            }
            int at=lex.start(prefix.row),p=at+1,limit=Math.min(lex.count(at),j==n?240:12);
            long required=must&((1L<<j)-1);
            List<Choice> first=new ArrayList<>(Math.min(12,limit));
            for(int t=0;t<limit;t++,p=lex.next(p)){
                if((lex.mask(p)&required)!=required)continue;
                Choice item=new Choice(lex.word(p),consumed[j],lex.mask(p));
                if(t<12)first.add(item);
                out.putIfAbsent(item.text,item);
            }
            if(!first.isEmpty())prefix.shorter=first;
        }
        put(out,input,raw.length(),0);
        tail.spelling=raw;
        tail.choices=new ArrayList<>(out.values());
        return new ArrayList<>(tail.choices);
    }
}
