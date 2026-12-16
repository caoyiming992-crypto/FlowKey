package dev.flowkey;

import android.view.inputmethod.*;
import android.view.KeyEvent;

/** Kept by one editor session, never persisted. Do not overwrite text after an external edit. */
final class History {
    static final class Snapshot {
        final String value;
        final int left,right;
        Snapshot(String s,int start,int end){
            value=s; left=Math.min(start,end); right=Math.max(start,end);
        }
        boolean same(Snapshot s){
            return s!=null && left==s.left && right==s.right && value.equals(s.value);
        }
        Snapshot replace(String s){
            return new Snapshot(value.substring(0,left)+s+value.substring(right),left+s.length(),left+s.length());
        }
        Snapshot backward(){
            if(left!=right)return replace("");
            if(left==0)return this;
            int pos=value.offsetByCodePoints(left,-1);
            return new Snapshot(value,pos,left).replace("");
        }
    }
    static Snapshot read(InputConnection c){
        if(c==null)return null;
        ExtractedTextRequest r=new ExtractedTextRequest();
        r.hintMaxChars=50000;r.hintMaxLines=2000;
        ExtractedText t=c.getExtractedText(r,0);
        if(t==null||t.text==null||t.startOffset!=0||t.partialStartOffset>=0||
           Math.min(t.selectionStart,t.selectionEnd)<0||Math.max(t.selectionStart,t.selectionEnd)>t.text.length()
           ||t.text.length()>50000)return null;
        return new Snapshot(t.text.toString(),t.selectionStart,t.selectionEnd);
    }
    private Snapshot before,after;
    private String spelling="";
    private int prefix;
    private String insertion="";
    boolean available(){return before!=null;}
    void forget(){before=null;after=null;spelling="";insertion="";}
    private void save(Snapshot start,Snapshot end,String raw){
        before=start;after=end;spelling=raw;
        prefix=end.left;
        int removed=start.value.length()-end.value.length();
        insertion=start.value.substring(prefix,prefix+removed);
    }
    static void ordinaryDelete(InputConnection c){
        c.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DEL));
        c.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DEL));
    }
    void delete(InputConnection c, boolean repeat){
        Snapshot s=read(c);
        if(s==null){forget();ordinaryDelete(c);return;}
        if(s.right==0)return;
        Snapshot start=repeat&&s.same(after)?before:s;
        boolean ok=s.left==s.right?c.deleteSurroundingTextInCodePoints(1,0):c.commitText("",1);
        if(ok)save(start,s.backward(),"");
        else {forget();ordinaryDelete(c);}
    }
    boolean clear(InputConnection c,String raw) {
        Snapshot s=read(c);
        if(s==null||s.value.isEmpty()&&raw.isEmpty())return false;
        c.beginBatchEdit();
        try{
            if(!s.value.isEmpty()){
                if(!c.setSelection(0,s.value.length()))return false;
                CharSequence selected=c.getSelectedText(0);
                CharSequence rest=c.getTextAfterCursor(1,0);
                if(selected==null||!s.value.contentEquals(selected)||rest==null||rest.length()!=0||!c.commitText("",1)){
                    c.setSelection(s.left,s.right);return false;
                }
            }
            save(s,new Snapshot("",0,0),raw);
            return true;
        }finally{c.endBatchEdit();}
    }
    String undo(InputConnection c){
        if(!available()||!after.same(read(c))){forget();return null;}
        c.beginBatchEdit();
        try{
            if(!c.setSelection(prefix,prefix)||!c.commitText(insertion,1))return null;
            c.setSelection(before.left,before.right);
            return spelling;
        }finally{forget();c.endBatchEdit();}
    }
}
