package dev.flowkey;

import android.content.Context;
import android.database.*;
import android.database.sqlite.*;
import java.io.*;
import java.util.*;

final class Lexicon {
    static List<String[]> cards(Context context)throws IOException{
        ArrayList<String[]> rows=new ArrayList<>();
        try(BufferedReader r=new BufferedReader(new InputStreamReader(context.getAssets().open("hints.txt"),"UTF-8"))){
            String line;
            while((line=r.readLine())!=null)rows.add(line.split("\\|"));
        }
        return rows;
    }
    static String hints(Context context,String source,boolean raw)throws IOException{
        StringBuilder out=new StringBuilder();
        int limit=4;
        for(String[] row:cards(context)) {
            if(!raw&&row[2].startsWith("粗口"))continue;
            for(String key:row[0].split("/"))if(source.contains(key)){
                out.append(row[1]).append(" (").append(row[2]).append(")\n"); limit--;break;
            }
            if(limit<=0)break;
        }
        // Mixed Mandarin/English input can refer to any headword in the full dictionary.
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("[A-Za-z][A-Za-z’-]+").matcher(source);
        if(m.find())try(SQLiteDatabase db=open(context)){
            do {
                if(limit<=0)break;
                String term=m.group();
                if(term.length()<3)continue;
                try(Cursor rows=db.rawQuery("SELECT tags,gloss FROM slang WHERE term=? LIMIT 6",new String[]{term})){
                    while(rows.moveToNext()){
                        String labels=rows.getString(0),gloss=rows.getString(1);
                        if(gloss.length()>160||labels.matches(".*(offensive|derogatory|slur|dated|obsolete|archaic).*"))continue;
                        if(!raw&&labels.contains("vulgar"))continue;
                        out.append(term).append(" may mean ").append(gloss).append('\n');
                        limit--;break;
                    }
                }
            }while(m.find());
        }catch(Exception ignored){/* Glosses are optional. */}
        return out.toString();
    }
    static synchronized SQLiteDatabase open(Context context)throws Exception{
        File f=new File(context.getNoBackupFilesDir(),"slang-v1.db");
        if(!f.exists()){
            File tmp=new File(f.getPath()+".tmp");
            try(InputStream in=context.getAssets().open("slang.db");FileOutputStream out=new FileOutputStream(tmp)){
                byte[] buf=new byte[65536];int n;
                while((n=in.read(buf))!=-1)out.write(buf,0,n);
            }
            if(!tmp.renameTo(f))throw new IOException();
        }
        return SQLiteDatabase.openDatabase(f.getPath(),null,SQLiteDatabase.OPEN_READONLY|SQLiteDatabase.NO_LOCALIZED_COLLATORS);
    }
    static List<String[]> search(Context context,String query)throws Exception{
        List<String[]> results=new ArrayList<>();
        String key=query.toLowerCase(Locale.US);
        for(String[] c:cards(context)){
            if(c[0].contains(key)||c[1].toLowerCase(Locale.US).startsWith(key)||c[2].contains(key))
                results.add(new String[]{c[1],"聊天用法",c[2]});
        }
        if(query.isEmpty())return results;
        try(SQLiteDatabase db=open(context);
            Cursor rows=db.rawQuery("SELECT term,tags,gloss FROM slang WHERE term>=? AND term<? ORDER BY term LIMIT 100",new String[]{key,key+"\uffff"})){
            while(rows.moveToNext())results.add(new String[]{rows.getString(0),rows.getString(1),rows.getString(2)});
        }
        return results;
    }
}
