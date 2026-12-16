package dev.flowkey;

import java.io.*;
import java.util.*;
public class PinyinTest {
 public static void main(String[] args) throws Exception {
    Pinyin p=new Pinyin(new FileInputStream("build/assets/pinyin.bin"));
    for(String s:new String[]{"n","nh","nihao","ni","n","xian","xi'an","xi","xian","jtws"}){
        List<Pinyin.Choice> before=p.candidates(s);
        String top=before.get(0).text;
        before.clear();
        if(!p.candidates(s).get(0).text.equals(top))throw new AssertionError("personal rank leaked");
        p.candidates(s+"x");
        if(!p.candidates(s).get(0).text.equals(top))throw new AssertionError("backspace "+s);
    }
    p.candidates("");
    for(String pair:args) {
        String[] fields=pair.split("=");
        List<Pinyin.Choice> result=p.candidates(fields[0]);
        System.out.println(pair+" "+result.subList(0,Math.min(9,result.size())));
        if(fields.length==2 && !result.get(0).text.equals(fields[1]))throw new AssertionError(pair);
    }
 }
}
