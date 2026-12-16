package dev.flowkey;

import android.view.*;
import android.graphics.*;
import android.os.*;
import java.util.*;
import android.text.*;

final class Keyboard extends View {
    private static final int BG=0xffdcdde0,WHITE=0xfff9fafb,MOD=0xffc2c5cc,INK=0xff151619,BLUE=0xff1176ff,GRAY=0xff515357;
    private static final class Key {
        final String code,main,hint;
        final RectF rect;
        Key(String code,String main,String hint,float l,float t,float w,float h){
            this.code=code;this.main=main;this.hint=hint;rect=new RectF(l,t,l+w,t+h);
        }
    }
    private final FlowIME ime;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ArrayList<Key> keys=new ArrayList<>();
    private final ArrayList<Key> tools=new ArrayList<>();
    private float sx,sy,startX,startY;
    private float scroll;
    private float[] rightEdges=new float[32];
    private int measured;
    private String page,action;
    private boolean chinese,shift,split;
    void resetChoices(){
        scroll=0;
        measured=0;
        expanded=false;
    }
    private float scrollMax,initialScroll;
    private Key pressed;
    private int gesture;
    private boolean held,drag,voice,popup;
    boolean expanded;
    private int listStart,listEnd;
    private float popupCenter;
    private static final int H=414;

    Keyboard(FlowIME service){
        super(service);ime=service;setBackgroundColor(BG);setFocusable(false);
        setContentDescription("Flow 中英键盘");
    }
    @Override protected void onMeasure(int w,int h){
        float dp=getResources().getDisplayMetrics().density;
        int width=MeasureSpec.getSize(w);
        int height=(int)Math.min(Math.min(304*dp,width*H/576f),getResources().getDisplayMetrics().heightPixels*.49f);
        setMeasuredDimension(width,height);
        sx=width/576f;sy=height/(float)H;
    }
    private void fill(int color){
        paint.setStyle(Paint.Style.FILL);paint.setColor(color);paint.setShader(null);
    }
    private void line(int color,float size){
        fill(color);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(size);
        paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);
    }
    private void label(Canvas c,String s,float x,float y,float size,int col){
        fill(col);paint.setTextSize(size);paint.setTextAlign(Paint.Align.CENTER);
        c.drawText(s,x,y-(paint.ascent()+paint.descent())*.5f,paint);
    }
    private void icon(Canvas c,String name,float x,float y,int color){
        c.save();c.translate(x,y);line(color,2.6f);
        Path p=new Path();
        switch(name){
            case "@del":
                p.moveTo(-15,0);p.lineTo(-7,-10);p.lineTo(13,-10);p.lineTo(13,10);p.lineTo(-7,10);p.close();c.drawPath(p,paint);
                c.drawLine(0,-4,7,4,paint);c.drawLine(7,-4,0,4,paint);break;
            case "@shift":
                p.moveTo(0,-13);p.lineTo(14,1);p.lineTo(7,1);p.lineTo(7,11);p.lineTo(-7,11);p.lineTo(-7,1);p.lineTo(-14,1);p.close();
                if(ime.shift)fill(BLUE);c.drawPath(p,paint);
                if(ime.caps)c.drawLine(-8,16,8,16,paint);break;
            case "@enter":
                p.moveTo(13,-8);p.lineTo(13,4);p.lineTo(-13,4);p.lineTo(-6,-3);p.moveTo(-13,4);p.lineTo(-6,11);c.drawPath(p,paint);break;
            case "@space":
                line(0xffbdc1c6,1.9f);c.drawRoundRect(-5,-14,5,2,5,5,paint);
                c.drawArc(-9,-8,9,6,0,180,false,paint);c.drawLine(0,6,0,11,paint);break;
            case "@settings":
                line(color,2.3f);
                for(int i=0;i<4;i++){
                    int a=(i%2)*13-11,b=(i/2)*13-11;c.drawRoundRect(a,b,a+9,b+9,2,2,paint);
                }break;
            case "@pick":
                fill(color);for(int i=0;i<10;i++)c.drawRect(i%5*5-12,i/5*6-9,i%5*5-9,i/5*6-5,paint);
                c.drawRect(-12,6,11,9,paint);break;
            case "@emoji":
                line(color,2.3f);c.drawCircle(0,0,12,paint);c.drawArc(-6,-4,6,6,30,120,false,paint);
                fill(color);c.drawCircle(-4,-3,1.8f,paint);c.drawCircle(4,-3,1.8f,paint);break;
            case "@voice":
                line(color,2);c.drawArc(-12,-12,12,12,197,140,false,paint);c.drawArc(-12,-12,12,12,17,140,false,paint);
                label(c,"译",0,0,16,color);break;
            case "@restore":
                p.moveTo(-4,-12);p.lineTo(-12,-5);p.lineTo(-4,2);p.moveTo(-12,-5);
                p.lineTo(4,-5);p.cubicTo(15,-5,15,11,4,11);p.lineTo(-6,11);c.drawPath(p,paint);break;
            case "@hide":case "@more":
                if(name.equals("@more")&&expanded)c.rotate(180);
                c.drawLine(-9,-4,0,5,paint);c.drawLine(0,5,9,-4,paint);break;
            default:label(c,"×",0,0,36,color);
        }
        c.restore();
    }
    private void tool(Canvas c,String code,int x){
        tools.add(new Key(code,"","",x-32,0,64,84));
        icon(c,code,x,42,GRAY);
    }
    private void toolbar(Canvas c){
        tools.clear();
        if(ime.choices.isEmpty()){
            tool(c,"@settings",48);
            if(ime.undo.available())tool(c,"@restore",235);
            tool(c,"@pick",310);tool(c,"@emoji",382);
            if(!ime.privateField)tool(c,"@voice",455);
            tool(c,"@hide",528);return;
        }
        boolean zh=!ime.raw.isEmpty();
        if(zh){
            String s=ime.spelling();
            paint.setTextSize(21);
            while(paint.measureText(s)>495)s=s.substring(1);
            label(c,s,17+paint.measureText(s)/2,16,21,INK);
        }
        c.save();c.clipRect(0,0,513,84);
        float font=zh?28:29;
        paint.setTextSize(font);
        // Measure only up to the viewport. Clamp before drawing so swiping
        // past the final candidate can never leave a blank frame.
        int count=ime.choices.size();
        float end=measured==0?6:rightEdges[measured-1];
        while(measured<count&&end<scroll+513){
            if(measured==rightEdges.length)rightEdges=Arrays.copyOf(rightEdges,2*measured);
            end+=Math.min(497,paint.measureText(ime.choices.get(measured).text)+(measured==0?23:32));
            rightEdges[measured++]=end;
        }
        scrollMax=measured<count?Float.MAX_VALUE:Math.max(0,end-513);
        scroll=Math.min(scroll,scrollMax);
        float x=6-scroll;
        for(int i=0;i<measured&&x<513;i++){
            float w=rightEdges[i]-scroll-x;
            if(x+w>0){
                String word=ime.choices.get(i).text;
                paint.setTextSize(font);
                if(i==0){
                    fill(0xfff6f6f7);
                    float cy=zh?53:43;
                    c.drawRoundRect(x+3,cy-22,x+w-3,cy+22,10,10,paint);
                }
                if(word.length()>17)word=word.substring(0,16)+"…";
                float size=Math.min(font,(w-15)*font/Math.max(1,paint.measureText(word)));
                label(c,word,x+w/2,zh?53:43,size,INK);
                tools.add(new Key("#"+i,"","",x,0,w,84));
            }
            x+=w;
        }
        c.restore();
        tool(c,ime.predicting?"@cancel":"@more",545);
    }
    private void add(String code,String main,String hint,float left,int row,float width){
        keys.add(new Key(code,main,hint,left,84+row*84,width,71));
    }
    private void letters(String chars,String alt,float left,int row){
        for(int i=0;i<chars.length();i++){
            String code=chars.substring(i,i+1);
            String label=(ime.chinese||ime.shift)?code.toUpperCase(Locale.US):code;
            add(code,label,alt.substring(i,i+1),left+56.5f*i,row,50);
        }
    }
    private void row(String text,int row){
        String[] codes=text.split(" ");
        float w=565f/codes.length;
        for(int i=0;i<codes.length;i++)add(codes[i],codes[i],"",8+w*i,row,w-6);
    }
    private void layoutKeys(){
        if(ime.page.equals(page)&&ime.action.equals(action)&&chinese==ime.chinese&&
                shift==ime.shift&&split==!ime.raw.isEmpty())return;
        page=ime.page;action=ime.action;chinese=ime.chinese;shift=ime.shift;split=!ime.raw.isEmpty();
        keys.clear();
        boolean abc=ime.page.isEmpty(),num=ime.page.equals("num"),emoji=ime.page.equals("emoji");
        if(abc){
            letters("qwertyuiop","1234567890",8,0);
            letters("asdfghjkl","~!@#%&*;?",37,1);
            if(ime.raw.isEmpty())add("@shift","","",9,2,77);else add("@split","分词","",9,2,77);
            letters("zxcvbnm","()_-:/'",93,2);
        }else{
            if(num){
                row("1 2 3 4 5 6 7 8 9 0",0);row("+ - × ÷ = / % : .",1);
            }else if(emoji){
                row("😀 😂 🥹 🤣 😊 🥰 😍 😎",0);row("🤔 🙏 👍 🤝 ✌️ ❤️ 🔥 💯",1);
            }else{
                row("， 。 ？ ！ 、 ： ； “ ” …",0);row("@ # $ ¥ & * - _ + =",1);
            }
            String[] row=(emoji?"😭 🙃 🫡 😅 😘 🎉 👀 🥳":"( ) [ ] ' \" / ? !").split(" ");
            for(int i=0;i<row.length;i++)add(row[i],row[i],"",8+i*481f/row.length,2,481f/row.length-6);
        }
        add("@del","","",490,2,77);
        add(abc||num?"@sym":"@abc",abc||num?(ime.chinese?"符号":"!?#"):"ABC","",9,3,77);
        add(num?"@abc":"@num",num?"ABC":"123","",93,3,50);
        String comma=ime.chinese?"，":",",period=ime.chinese?"。":".";
        add(comma,comma,"",150,3,50);add("@space","","",207,3,163);
        add(period,period,"",376,3,50);add("@lang","","",433,3,50);
        add("@enter",ime.action.equals("enter")?"":ime.action,"",490,3,77);
    }
    @Override protected void onDraw(Canvas c){
        c.save();c.scale(sx,sy);
        toolbar(c);
        if(expanded&&!ime.choices.isEmpty()){
            page=null; // drawGrid replaces the key hit targets.
            drawGrid(c);c.restore();return;
        }
        layoutKeys();
        for(Key k:keys){
            boolean fn=k.code.length()>1&&k.code.startsWith("@")&&!k.code.equals("@space");
            float x=k.rect.centerX(),y=k.rect.centerY();
            boolean enter=k.code.equals("@enter"), down=pressed!=null&&pressed.code.equals(k.code);
            fill(down?0xffaeb2ba:enter?BLUE:fn?MOD:WHITE);
            c.drawRoundRect(k.rect,11,11,paint);
            if(k.code.equals("@lang")){
                label(c,"中",x-7,y-4,ime.chinese?19:13,ime.chinese?INK:0xff90949a);
                label(c,"英",x+8,y+6,ime.chinese?13:19,ime.chinese?0xff90949a:INK);
            }else if(k.main.isEmpty()){
                if(!ime.privateField||!k.code.equals("@space"))icon(c,k.code,x,y,enter?Color.WHITE:INK);
            }else {
                if(!k.hint.isEmpty())label(c,k.hint,x,y-21,15,0xffc1c3c7);
                label(c,k.main,x,y+(k.hint.isEmpty()?0:5),fn?k.main.length()>2?19:23:31,enter?Color.WHITE:INK);
            }
        }
        if(popup&&pressed!=null){
            float cy=pressed.rect.top-49;
            paint.setShadowLayer(8,0,4,0x29000000);
            fill(Color.WHITE);c.drawRoundRect(popupCenter-81,cy-42,popupCenter+81,cy+42,18,18,paint);
            paint.clearShadowLayer();
            for(int i=-1;i<=1;i++){
                float center=popupCenter+47*i;
                if(i==gesture){fill(BLUE);c.drawRoundRect(center-22,cy-32,center+22,cy+32,8,8,paint);}
                label(c,variant(i),center,cy,31,i==gesture?Color.WHITE:INK);
            }
        }
        if(pressed!=null&&pressed.code.equals("@del")&&!ime.privateField&&!held){
            int col=gesture>0?BLUE:0xfff05050;
            paint.setShadowLayer(8,0,3,0x23000000);fill(Color.WHITE);c.drawRoundRect(398,168,567,239,10,10,paint);
            paint.clearShadowLayer();label(c,gesture>0?"↶ 下滑撤回":"上滑清空",482,203,23,col);
        }
        c.restore();
    }
    private String variant(int index){
        return index==0?pressed.hint:index<0?pressed.code.toUpperCase(Locale.US):pressed.code;
    }
    private void drawGrid(Canvas c){
        keys.clear();
        float x=9;int row=0;
        int i=listStart;
        for(;i<ime.choices.size();i++){
            String word=ime.choices.get(i).text;
            if(word.length()>19)word=word.substring(0,18)+"…";
            paint.setTextSize(27);
            float width=Math.min(557,Math.max(79,paint.measureText(word)+38));
            if(x+width>571){row++;x=9;}
            if(row>=4)break;
            float y=84+row*64;
            fill(WHITE);c.drawRoundRect(x,y,x+width-6,y+56,9,9,paint);
            label(c,word,x+width/2-3,y+28,Math.min(27,27*(width-18)/paint.measureText(word)),INK);
            keys.add(new Key("#"+i,word,"",x,y,width-6,56));x+=width;
        }
        listEnd=i;
        String[] ids={"@first","@cancel","@next"};
        String[] names={"最前","取消拼写",i<ime.choices.size()?"下一页":"收起"};
        for(int j=0;j<3;j++){
            label(c,names[j],96+192*j,373,24,j==2?BLUE:GRAY);
            keys.add(new Key(ids[j],names[j],"",192*j,341,192,61));
        }
    }
    private Key hit(float x,float y){
        if(y<81){
            for(int i=tools.size()-1;i>=0;i--){Key k=tools.get(i);if(k.rect.contains(x,y))return k;}
            return null;
        }
        for(Key k:keys){
            RectF r=k.rect;
            if(x>=r.left-5&&x<=r.right+6&&y>=r.top-6&&y<r.bottom+7)return k;
        }
        return null;
    }
    private final Runnable repeat=new Runnable(){
        public void run(){
            if(pressed==null||gesture!=0||drag)return;
            ime.press(held?"@repeat":"@del");held=true;postDelayed(this,75);
        }
    };
    private final Runnable hold=()->longPress();
    private void longPress(){
        if(pressed==null||drag)return;
        held=true;
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        if(pressed.code.equals("@space"))voice=ime.startVoice(true);
        else if(pressed.code.equals("@voice"))ime.press("@mode");
        else if(!pressed.hint.isEmpty()){
            popup=true;gesture=0;popupCenter=Math.min(490,Math.max(86,pressed.rect.centerX()));
        }
        else held=false;
        invalidate();
    }
    void resetTouch(){
        removeCallbacks(hold);removeCallbacks(repeat);
        pressed=null;held=drag=voice=popup=false;gesture=0;invalidate();
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        float x=e.getX()/sx,y=e.getY()/sy,dx=x-startX,dy=y-startY;
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN:
                resetTouch();pressed=hit(x,y);startX=x;startY=y;initialScroll=scroll;
                if(pressed==null)return true;
                if(pressed.code.equals("@del"))postDelayed(repeat,460);
                else if(!pressed.hint.isEmpty()||pressed.code.equals("@space")||pressed.code.equals("@voice"))
                    postDelayed(hold,pressed.code.equals("@space")?270:430);
                break;
            case MotionEvent.ACTION_MOVE:
                if(pressed==null)return true;
                if(voice){ime.slide(x,dy);return true;}
                if(popup){
                    int next=dx<-23?-1:dx>23?1:0;
                    if(next!=gesture){gesture=next;performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);}
                    invalidate();return true;
                }
                if(pressed.code.equals("@del")&&!held&&!ime.privateField){
                    int next=dy<-30?-1:dy>30?1:0;
                    if(next!=gesture){gesture=next;removeCallbacks(repeat);performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);}
                }else if(pressed.code.startsWith("#")&&pressed.code.length()>1&&Math.abs(dx)>9){
                    drag=true;scroll=Math.max(0,Math.min(scrollMax,initialScroll-dx));
                }else if(!held&&!pressed.code.startsWith("@")&&Math.abs(dy)>38&&!pressed.hint.isEmpty()){
                    removeCallbacks(hold);gesture=dy<0?-1:1;
                }
                break;
            case MotionEvent.ACTION_UP:
                if(pressed==null)return true;
                if(popup)ime.literal(variant(gesture));
                else if(voice)ime.releaseVoice();
                else if(!held&&!drag){
                    String key=pressed.code;
                    if(key.equals("@del")&&gesture!=0)ime.press(gesture<0?"@clear":"@restore");
                    else if(gesture!=0&&!pressed.hint.isEmpty())ime.press(pressed.hint);
                    else if(key.startsWith("#")&&key.length()>1)ime.choose(Integer.parseInt(key.substring(1)));
                    else if(key.equals("@more")){expanded=!expanded;listStart=0;}
                    else if(key.equals("@first"))listStart=0;
                    else if(key.equals("@next")){if(listEnd<ime.choices.size())listStart=listEnd;else expanded=false;}
                    else ime.press(key);
                }
                resetTouch();break;
            case MotionEvent.ACTION_CANCEL:
                if(voice)ime.cancelVoice();
                resetTouch();break;
        }
        invalidate();
        return true;
    }
}
