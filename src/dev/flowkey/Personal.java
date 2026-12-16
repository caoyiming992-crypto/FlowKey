package dev.flowkey;

import android.content.*;
import java.util.*;

/** Only completed choices, never raw editor contents, are eligible for ranking. */
final class Personal {
    private final SharedPreferences ranks,shortcuts,config;
    Personal(Context c){
        ranks=c.getSharedPreferences("ranks",Context.MODE_PRIVATE);
        shortcuts=c.getSharedPreferences("shortcuts",Context.MODE_PRIVATE);
        config=Cloud.prefs(c);
    }
    void clear(){ranks.edit().clear().apply();}
    void shortcut(String code,String phrase){
        if(phrase.isEmpty())shortcuts.edit().remove(code).apply();
        else shortcuts.edit().putString(code,phrase).apply();
    }
    Set<String> codes(){return new TreeSet<>(shortcuts.getAll().keySet());}
    String custom(String code){return shortcuts.getString(code,"");}
    private boolean enabled(){return config.getBoolean("learn",true);}
    private void remember(String key,String word){
        if(key.length()>50||word.length()>12||!word.matches("[\\u4e00-\\u9fff]+|[a-zA-Z']{2,12}"))return;
        StringBuilder others=new StringBuilder();
        int count=1,kept=0;
        for(String token:ranks.getString(key,"").split(",")){
            int colon=token.indexOf(':');if(colon<0)continue;
            String item=token.substring(colon+1);
            if(item.equals(word))count=Math.min(50,Integer.parseInt(token.substring(0,colon))+1);
            else if(kept++<5)others.append(',').append(token);
        }
        SharedPreferences.Editor editor=ranks.edit();
        if(!ranks.contains(key)){
            int index=ranks.getInt("index",0);
            String slot="#"+index,evict=ranks.getString(slot,"");
            if(!evict.isEmpty())editor.remove(evict);
            editor.putString(slot,key).putInt("index",(index+1)%768);
        }
        editor.putString(key,count+":"+word+others).apply();
    }
    void choose(String input,Pinyin.Choice item,String previous){
        if(!enabled())return;
        if(!input.isEmpty()){
            String code=input.replace("'","");
            remember("p"+code,item.text);
            StringBuilder initial=new StringBuilder();
            if(item.breaks!=0){
                for(int i=0;i<code.length();i++)
                    if(i==0||(item.breaks&(1L<<(i-1)))!=0)initial.append(code.charAt(i));
                if(initial.length()>=2&&initial.length()<code.length())remember("p"+initial,item.text);
            }
        }
        if(!previous.isEmpty()&&previous.length()<=8)remember("n"+previous,item.text);
    }
    void english(String key,String word){if(enabled())remember("e"+key.toLowerCase(Locale.US),word.toLowerCase(Locale.US));}
    void rank(List<Pinyin.Choice> out,String key,int used){
        String best=null;int high=0;
        if(enabled())for(String pair:ranks.getString(key,"").split(",")){
            int colon=pair.indexOf(':');if(colon<0)continue;
            int count=Integer.parseInt(pair.substring(0,colon));
            if(count>high){high=count;best=pair.substring(colon+1);}
        }
        if(best!=null&&high>=2)promote(out,best,used,key.startsWith("e")?1:0);
        if(key.startsWith("p")){
            String pinned=custom(key.substring(1));
            if(!pinned.isEmpty())promote(out,pinned,used,0);
        }
    }
    private void promote(List<Pinyin.Choice> out,String value,int used,int at){
        Pinyin.Choice pick=new Pinyin.Choice(value,used);
        for(int i=0;i<out.size();i++){
            Pinyin.Choice c=out.get(i);
            if(c.text.equalsIgnoreCase(value)&&c.consumed==used){
                if(i<at)return;
                pick=out.remove(i);break;
            }
        }
        out.add(Math.min(out.size(),at),pick);
    }
}
