package dev.flowkey;

import android.view.*;
import android.widget.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.text.TextUtils;
import java.util.*;

final class Panel extends FrameLayout {
    static final int BLUE=0xff1679fe, INK=0xff16202a,MUTED=0xff646871;
    private final FlowIME ime;
    private TextView caption;
    private Wave wave;
    private LinearLayout options;
    private boolean listening;
    int hover=-1;
    Panel(FlowIME host){
        super(host);ime=host;setClickable(true);setVisibility(GONE);
        setBackgroundColor(0xcce9ebf0);
    }
    int dp(float v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private GradientDrawable rounded(int color,int r){
        GradientDrawable shape=new GradientDrawable();
        shape.setColor(color);shape.setCornerRadius(dp(r));return shape;
    }
    private LinearLayout card(boolean small){
        removeAllViews();setVisibility(VISIBLE);
        LinearLayout box=new LinearLayout(ime);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(10),dp(6),dp(10),dp(6));
        box.setBackground(rounded(Color.WHITE,small?12:14));
        LayoutParams params=new LayoutParams(-1,-1,Gravity.CENTER);
        int h=dp(small?44:9),w=dp(small?50:5);
        params.setMargins(w,h,w,h);
        addView(box,params);
        return box;
    }
    private TextView text(String s,int size,int color){
        TextView v=new TextView(ime);v.setText(s);v.setTextSize(size);v.setTextColor(color);v.setGravity(Gravity.CENTER);
        return v;
    }
    private TextView button(String name,boolean primary,Runnable run){
        TextView v=text(name,15,primary?Color.WHITE:INK);
        v.setBackground(rounded(primary?BLUE:0xfff0f2f5,10));
        v.setOnClickListener(t->run.run());return v;
    }
    private LinearLayout row(LinearLayout box){
        LinearLayout r=new LinearLayout(ime);r.setGravity(Gravity.CENTER);
        box.addView(r,new LinearLayout.LayoutParams(-1,dp(42)));return r;
    }
    private void add(LinearLayout row,TextView b){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-1,1);
        p.setMargins(dp(3),dp(2),dp(3),dp(2));row.addView(b,p);
    }
    void hide(){removeAllViews();hover=-1;listening=false;setVisibility(GONE);caption=null;wave=null;options=null;}
    void listen(boolean hold){
        listening=true;hover=-1;
        LinearLayout box=card(false);Tone tone=Cloud.tone(ime);
        String name=tone==Tone.ZH?"转文字  •  普通话":"翻译  •  中译英  /  "+tone.label;
        box.addView(text(name,14,MUTED),-1,dp(38));
        wave=new Wave();box.addView(wave,new LinearLayout.LayoutParams(-1,0,1));
        caption=text(Cloud.prefs(ime).getBoolean("audio",false)?"OpenAI 语音识别":"请说普通话",15,INK);
        caption.setMaxLines(2);caption.setEllipsize(TextUtils.TruncateAt.START);box.addView(caption,-1,dp(46));
        if(hold)box.addView(text("上滑切换模式、清空重说或"+(tone==Tone.ZH?"翻译":"转文字"),13,MUTED),-1,dp(35));
        else {
            LinearLayout r=row(box);
            add(r,button("取消",false,ime::cancelVoice));
            add(r,button("重新说",false,()->{ime.cancelVoice();ime.startVoice(false);}));
            add(r,button("完成",true,ime::releaseVoice));
        }
    }
    void level(float v){if(wave!=null){wave.volume=v;wave.invalidate();}}
    void partial(String s){if(listening&&caption!=null&&!s.isEmpty())caption.setText(s);}
    void slide(float x,float dy){
        if(!listening)return;
        if(dy>-55){
            if(hover!=-1){removeViewAt(1);getChildAt(0).setVisibility(VISIBLE);hover=-1;options=null;}
            return;
        }
        if(options==null){
            getChildAt(0).setVisibility(INVISIBLE);
            options=new LinearLayout(ime);options.setBackground(rounded(Color.WHITE,10));options.setGravity(Gravity.CENTER);
            options.setPadding(dp(7),0,dp(7),0);
            LayoutParams p=new LayoutParams(Math.min(dp(314),getWidth()-dp(20)),Math.min(dp(158),getHeight()-dp(20)),Gravity.CENTER);addView(options,p);
            String[] names={"选择模式\n\n◎","清空重说\n\n↺",Cloud.tone(ime)==Tone.ZH?"翻译\n\n译":"转文字\n\n文"};
            for(String name:names)options.addView(text(name,16,INK),new LinearLayout.LayoutParams(0,-1,1));
        }
        int next=x<194?0:x<382?1:2;
        if(hover!=next){
            hover=next;performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            for(int i=0;i<3;i++)((TextView)options.getChildAt(i)).setTextColor(i==hover?BLUE:INK);
        }
    }
    private void message(String s){
        listening=false;
        LinearLayout box=card(false);
        box.addView(text(s,16,INK),new LinearLayout.LayoutParams(-1,0,1));
    }
    void busy(String s){
        message(s);LinearLayout box=(LinearLayout)getChildAt(0);
        add(row(box),button("取消",false,ime::cancelVoice));
    }
    void error(String s){
        message(s);
        LinearLayout r=row((LinearLayout)getChildAt(0));
        add(r,button("取消",false,ime::cancelVoice));
        if(!ime.source().isEmpty())add(r,button("填入原文",false,()->ime.insert(true)));
        add(r,button("重说",true,()->ime.startVoice(false)));
    }
    void modes(boolean retone){
        listening=false;
        LinearLayout box=card(false);
        box.addView(text("语音模式",17,INK),-1,dp(32));
        for(Tone tone:Tone.values()){
            boolean selected=Cloud.tone(ime)==tone;
            TextView view=text((tone==Tone.ZH?"":"中译英  ·  ")+tone.label+(selected?"   ✓":""),15,selected?BLUE:INK);
            if(selected)view.setBackground(rounded(0xffeaf4ff,9));
            view.setOnClickListener(t->{
                Cloud.setTone(ime,tone);
                if(retone)ime.translate(tone);else ime.cancelVoice();
            });
            box.addView(view,new LinearLayout.LayoutParams(-1,0,1));
        }
        add(row(box),button("取消",false,ime::cancelVoice));
    }
    void result(String src,String english,Tone tone,boolean warn){
        listening=false;
        LinearLayout box=card(false);
        box.addView(text(warn?"联网失败，已切回本机  ·  "+tone.label:tone.label,13,warn?0xffad5107:BLUE),-1,dp(24));
        ScrollView scroll=new ScrollView(ime);
        LinearLayout content=new LinearLayout(ime);content.setOrientation(LinearLayout.VERTICAL);
        if(!src.equals(english)){
            TextView source=text(src,14,MUTED);source.setPadding(0,dp(3),0,dp(8));content.addView(source,-1,-2);
        }
        content.addView(text(english,21,INK),-1,-2);
        scroll.addView(content);box.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout r=row(box);add(r,button("取消",false,ime::cancelVoice));
        add(r,button("换风格",false,()->modes(true)));
        add(r,button("原文",false,()->ime.insert(true)));
        add(r,button("填入",true,()->ime.insert(false)));
    }
    private final class Wave extends View{
        float volume;
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Wave(){super(ime);}
        @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){
            if(w>0)p.setShader(new LinearGradient(0,0,w,0,new int[]{0xff61d7ef,0xff8396f8,0xffea73d1},null,Shader.TileMode.CLAMP));
        }
        @Override protected void onDraw(Canvas c){
            float w=getWidth(),h=getHeight()*.5f;
            double phase=System.nanoTime()/1.5e8;
            int r=dp(1);
            for(int i=0;i<51;i++){
                float x=w*(.12f+i*.0152f);
                float y=(float)(volume*h*.6*(.22+.78*Math.abs(Math.sin(i*13.3+phase))));
                c.drawRoundRect(x-r,h-y-r,x+r,h+y+r,r,r,p);
            }
        }
    }
}
