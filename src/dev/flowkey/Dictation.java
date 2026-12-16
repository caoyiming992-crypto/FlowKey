package dev.flowkey;

import android.media.*;
import android.os.*;
import org.vosk.*;
import org.json.*;
import java.util.concurrent.*;
import java.util.Arrays;
import java.util.regex.Pattern;
import java.io.*;
import java.nio.*;

/** Microphone and decoder run concurrently so model startup does not discard the first words. */
final class Dictation {
    interface Listener {
        void level(float volume);
        void partial(String text);
        void finished(String text,String error);
    }
    private static final int RATE=16000;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final BlockingQueue<short[]> frames=new ArrayBlockingQueue<>(305);
    private final Listener callback;
    private volatile boolean stop,cancel;
    private volatile String failure="";
    private final boolean remote;
    boolean fallback;
    boolean accepting(){return !stop;}
    Dictation(Models models,Listener listener){
        callback=listener;
        remote=Cloud.prefs(models.app).getBoolean("audio",false);
        new Thread(this::record,"FlowKey microphone").start();
        models.worker.execute(()->decode(models));
    }
    void finish(){stop=true;}
    void cancel(){cancel=true;stop=true;}
    private void record() {
        AudioRecord mic=null;
        try {
            int mono=AudioFormat.CHANNEL_IN_MONO, bits=AudioFormat.ENCODING_PCM_16BIT;
            int size=AudioRecord.getMinBufferSize(RATE,mono,bits);
            mic=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,RATE,mono,bits,Math.max(size*2,RATE));
            if(stop)return;
            mic.startRecording();
            if(mic.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IllegalStateException();
            int total=0;
            while(!stop&&total<30*RATE){
                short[] data=new short[1600];
                int n=mic.read(data,0,data.length);
                if(n<=0)throw new IllegalStateException();
                total+=n;
                int max=0;
                for(int i=0;i<n;i++)max=Math.max(max,Math.abs((int)data[i]));
                float level=Math.min(1f,max/7000f);
                main.post(()->{if(!cancel)callback.level(level);});
                frames.add(n==data.length?data:Arrays.copyOf(data,n));
            }
        }catch(Exception e){failure="麦克风不可用，请检查录音权限或其他应用占用";}
        finally {
            if(mic!=null)mic.release();
            frames.offer(new short[0]);
        }
    }
    private static final Pattern HAN_SPACE=Pattern.compile("(?<=[\\u3400-\\u9fff]) +(?=[\\u3400-\\u9fff])");
    static String text(String json,String key)throws Exception{
        return HAN_SPACE.matcher(new JSONObject(json).optString(key,"")).replaceAll("").trim();
    }
    private void decode(Models models) {
        StringBuilder whole=new StringBuilder();
        if(cancel)return;
        if(remote) {
            java.util.List<short[]> backup=new java.util.ArrayList<>();
            ByteBuffer pcm=ByteBuffer.allocate(30*RATE*2+3200).order(ByteOrder.LITTLE_ENDIAN);
            int peak=0;
            try{
                while(!cancel){
                    short[] data=frames.take();
                    if(data.length==0)break;
                    backup.add(data);
                    for(short value:data){pcm.putShort(value);peak=Math.max(peak,Math.abs((int)value));}
                }
                stop=true;
                if(cancel)return;
                if(!failure.isEmpty()||peak<80||pcm.position()<8000){
                    if(failure.isEmpty())failure="没有听清，请重说";
                    main.post(()->{if(!cancel)callback.finished("",failure);});
                    return;
                }
                main.post(()->{if(!cancel)callback.partial("OpenAI 正在识别…");});
                String text=Cloud.recognize(models.app,Arrays.copyOf(pcm.array(),pcm.position()));
                main.post(()->{if(!cancel)callback.finished(text,"");});
                return;
            } catch(Exception e){
                if(cancel)return;
                fallback=true;
                frames.addAll(backup);
                frames.offer(new short[0]);
            }
        }
        try(Recognizer decoder=new Recognizer(models.speech(),RATE)) {
            String last="";
            while(!cancel){
                short[] data=frames.take();
                if(data.length==0)break;
                boolean end=decoder.acceptWaveForm(data,data.length);
                if(end)whole.append(text(decoder.getResult(),"text"));
                String partial=whole.toString()+(end?"":text(decoder.getPartialResult(),"partial"));
                if(!partial.isEmpty()&&!partial.equals(last)){
                    last=partial;
                    main.post(()->{if(!cancel)callback.partial(partial);});
                }
            }
            if(cancel)return;
            whole.append(text(decoder.getFinalResult(),"text"));
            if(failure.isEmpty()&&whole.length()==0)failure="没有听清，请靠近麦克风重说";
        }catch(Exception|LinkageError e){failure="离线识别启动失败，请检查手机存储空间";}
        stop=true;
        main.post(()->{if(!cancel)callback.finished(whole.toString(),failure);});
    }
}
