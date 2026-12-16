package dev.flowkey;

import java.io.*;
public class Translate {
 public static void main(String[] args) throws Exception {
    File dir=new File("build/assets");
    try(Marian mt=new Marian(dir,new FileInputStream(new File(dir,"pieces.bin")))) {
      for(String s:args) {
        long now=System.currentTimeMillis();
        String text=mt.translate(s);
        System.out.println(s+" -> "+text+" ("+(System.currentTimeMillis()-now)+" ms)");
        if(!text.matches(".*[A-Za-z].*"))throw new AssertionError(text);
      }
    }
 }
}
