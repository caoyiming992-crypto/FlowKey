package dev.flowkey;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Three-byte offsets into sorted rows and an interned UTF-8 word pool. */
final class WordIndex {
    private final byte[] data;
    private final int pool;
    private final int[] ranges;
    final int size;

    WordIndex(InputStream stream)throws IOException{
        try(DataInputStream in=new DataInputStream(stream)){
            size=in.readInt();
            pool=size*3+in.readInt();
            data=new byte[pool+in.readInt()];
            ranges=new int[in.readInt()];
            if(ranges.length!=0){
                byte[] buffer=new byte[4*ranges.length];
                in.readFully(buffer);
                ByteBuffer.wrap(buffer).asIntBuffer().get(ranges);
            }
            in.readFully(data);
        }
    }
    private int u(int at){return data[at]&255;}
    private int address(int at){return u(at)<<16|u(at+1)<<8|u(at+2);}
    private int offset(int row){return size*3+address(row*3);}
    private int compare(int row,byte[] code){
        int p=offset(row);
        for(byte b:code){
            int d=u(p++)-(b&255);if(d!=0)return d;
        }
        return u(p);
    }
    private int find(String key){
        byte[] code=key.getBytes(StandardCharsets.UTF_8);
        int lo=0,hi=size;
        while(lo<hi){
            int mid=(lo+hi)>>>1;
            int cmp=compare(mid,code);
            if(cmp==0)return mid;
            if(cmp<0)lo=mid+1;else hi=mid;
        }
        return -1;
    }
    // The three-letter prefix is implicit in the row range. Search only
    // suffixes inside that range, including the exact one- and two-key rows.
    private int bucket(String code,int from,int to){
        int b=0;
        for(int i=from;i<from+3;i++){
            int digit=i>=to?0:code.charAt(i)-96;
            if(digit<0||digit>26)return -1;
            b=b*27+digit;
        }
        return b;
    }
    private int suffix(int row,String code,int from,int to,boolean exact){
        int p=offset(row);
        for(int j=from+3;j<to;j++){
            int diff=u(p++)-code.charAt(j);
            if(diff!=0)return diff;
        }
        return exact?u(p):0;
    }
    int findAscii(String code,int from,int to){
        int b=bucket(code,from,to);
        if(b<0)return -1;
        int lo=ranges[b],hi=ranges[b+1];
        while(lo<hi){
            int mid=(lo+hi)>>>1;
            int diff=suffix(mid,code,from,to,true);
            if(diff==0)return mid;
            if(diff<0)lo=mid+1;else hi=mid;
        }
        return -1;
    }
    int start(int row){
        int at=offset(row);while(u(at)!=0)at++;return at+1;
    }
    int count(int at){return u(at);}
    int cost(int p){return (u(p)<<8)+u(p+1);}
    int mask(int p){
        int bits=0,shift=0;
        for(p+=2;;p++){
            int b=u(p);
            bits|=(b&127)<<shift;
            if(b<128)return bits;
            shift+=7;
        }
    }
    private int wordAddress(int p){
        if(ranges.length==0)return p;
        p+=2;
        while(data[p++]<0){}
        return p;
    }
    String word(int p){
        int at=pool+address(wordAddress(p));
        return new String(data,at+1,u(at),StandardCharsets.UTF_8);
    }
    int next(int p){return wordAddress(p)+3;}
    List<String> lookup(String key,int limit){
        List<String> out=new ArrayList<>();
        int i=find(key);
        if(i>=0){
            int at=start(i),p=at+1;
            for(int j=0;j<Math.min(count(at),limit);j++,p=next(p))out.add(word(p));
        }
        return out;
    }
    List<String> completions(String key){
        int len=key.length(),b=bucket(key,0,len);
        if(b<0)return Collections.emptyList();
        int lo=ranges[b],end=ranges[b+(len==1?729:len==2?27:1)];
        if(len>3){
            int hi=end;
            while(lo<hi){
                int mid=(lo+hi)>>>1;
                if(suffix(mid,key,0,len,false)<0)lo=mid+1;else hi=mid;
            }
        }
        PriorityQueue<Integer> top=new PriorityQueue<>((a,c)->cost(c)-cost(a));
        for(int i=lo;i<end&&i<lo+12000;i++){
            if(len>3&&suffix(i,key,0,len,false)!=0)break;
            int p=start(i)+1;
            if(top.size()<14||cost(p)<cost(top.peek())){
                top.add(p);
                if(top.size()>14)top.remove();
            }
        }
        List<String> values=new ArrayList<>();
        while(!top.isEmpty())values.add(word(top.remove()));
        Collections.reverse(values);return values;
    }
}
