package dev.flowkey;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Compare every 0.3 code and ranked result with the current runtime reader. */
public class IndexParity {
    static void require(boolean valid,String label){
        if(!valid)throw new AssertionError(label);
    }
    static DataInputStream open(String root,String name)throws IOException{
        return new DataInputStream(new BufferedInputStream(new FileInputStream(new File(root,name+".bin")),65536));
    }
    static void compare(String base,String name)throws Exception{
        boolean py=name.equals("pinyin");
        try(DataInputStream old=open(base,name);DataInputStream now=open("build/assets",name)){
            if(py){
                for(int i=0;i<26;i++){
                    int n=old.readUnsignedByte();
                    require(now.readUnsignedByte()==n,"prefix size");
                    for(int j=0;j<n;j++)require(now.readUTF().equals(old.readUTF()),"prefix rank");
                }
            }
            WordIndex index=new WordIndex(now);
            int rows=old.readInt();
            require(rows==index.size,name+" count");
            old.readInt();
            old.skipNBytes(4L*rows);
            int count=0;
            byte[] buf=new byte[256];
            for(int i=0;i<rows;i++){
                int length=0;
                while((buf[length]=old.readByte())!=0)length++;
                String key=new String(buf,0,length,StandardCharsets.UTF_8);
                int n=old.readUnsignedByte();
                if(py)require(index.findAscii(key,0,length)==i,key);
                List<String> words=py?null:index.lookup(key,255);
                int at=index.start(i),item=at+1;
                require(n==index.count(at)&&(py||n==words.size()),key);
                for(int j=0;j<n;j++,item=index.next(item)){
                    int score=old.readUnsignedShort(),mask=old.readInt();
                    int size=old.readUnsignedByte();
                    old.readFully(buf,0,size);
                    String value=new String(buf,0,size,StandardCharsets.UTF_8);
                    if(py)require(index.cost(item)==score&&index.mask(item)==mask,key);
                    else require(words.get(j).equals(value),key);
                    require(index.word(item).equals(value),key);
                    count++;
                }
            }
            require(old.read()==-1,name+" unread data");
            System.out.println(name+" matched "+rows+" keys, "+count+" ranked entries");
        }
    }
    public static void main(String[] args)throws Exception{
        for(String name:new String[]{"pinyin","english","next"})compare(args[0],name);
        try(DataInputStream old=open(args[0],"pieces");DataInputStream now=open("build/assets","pieces")){
            int[] offsets=new int[65002],scores=new int[65001];
            for(int i=0;i<offsets.length;i++)offsets[i]=now.readInt();
            for(int i=0;i<scores.length;i++)scores[i]=now.readInt();
            for(int i=0;i<scores.length;i++){
                require(old.readInt()==scores[i],"score "+i);
                byte[] bytes=new byte[old.readUnsignedShort()];
                old.readFully(bytes);
                String text=new String(bytes,StandardCharsets.UTF_8);
                require(text.length()==offsets[i+1]-offsets[i],"piece size "+i);
                for(int j=0;j<text.length();j++)require(text.charAt(j)==now.readChar(),"piece "+i);
            }
            require(old.read()==-1&&now.read()==-1,"trailing bytes");
            System.out.println("65001 translation tokens and their scores matched");
        }
    }
}
