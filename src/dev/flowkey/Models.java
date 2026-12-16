package dev.flowkey;

import android.content.*;
import android.os.Build;
import android.os.SharedMemory;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.io.*;
import java.util.zip.*;
import java.util.concurrent.*;
import org.vosk.*;

final class Models {
    final Context app;
    private final File root;
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    private Model speech;
    private Marian mt;
    Models(Context context){
        app=context.getApplicationContext();
        root=new File(app.getNoBackupFilesDir(),"local-v1");
        root.mkdirs();
    }
    private static void copy(InputStream in,File target)throws IOException {
        File tmp=new File(target.getPath()+".part");
        try(OutputStream out=new FileOutputStream(tmp)) {
            byte[] buf=new byte[65536]; int n;
            while((n=in.read(buf))!=-1)out.write(buf,0,n);
        }
        if(!tmp.renameTo(target))throw new IOException();
    }
    Model speech()throws Exception {
        if(speech!=null)return speech;
        File dir=new File(root,"vosk-model-small-cn-0.22");
        File flag=new File(root,"voice.ready");
        if(!flag.exists()){
            try(ZipInputStream input=new ZipInputStream(new BufferedInputStream(app.getAssets().open("cn.zip"),65536))){
                ZipEntry e;
                while((e=input.getNextEntry())!=null){
                    File path=new File(root,e.getName());
                    if(!path.getCanonicalPath().startsWith(root.getCanonicalPath()+"/"))throw new IOException();
                    if(!e.isDirectory()){path.getParentFile().mkdirs();copy(input,path);}
                }
            }
            flag.createNewFile();
        }
        LibVosk.setLogLevel(LogLevel.WARNINGS);
        speech=new Model(dir.getPath());
        return speech;
    }
    // Anonymous, process-private native mappings. Dropping a model unmaps
    // it explicitly, without leaving another expanded copy in app storage.
    @android.annotation.TargetApi(27)
    private static final class ModelArena implements Marian.Arena {
        private final ArrayList<ByteBuffer> blocks=new ArrayList<>(2);
        public ByteBuffer allocate(int bytes)throws Exception{
            try(SharedMemory block=SharedMemory.create("flow-mt",bytes)){
                ByteBuffer buffer=block.mapReadWrite();
                blocks.add(buffer);
                return buffer;
            }
        }
        public void release(){
            for(ByteBuffer b:blocks)SharedMemory.unmap(b);
            blocks.clear();
        }
    }
    String translate(String s)throws Exception{
        if(mt==null){
            Marian.Arena arena=Build.VERSION.SDK_INT>=27?new ModelArena():ByteBuffer::allocateDirect;
            mt=new Marian(name->app.getAssets().open(name),app.getAssets().open("pieces.bin"),arena);
            // Retire only the two superseded app-generated v0.2 copies.
            new File(root,"encoder.onnx").delete();
            new File(root,"decoder.onnx").delete();
        }
        return mt.translate(s);
    }
    void unload(){
        if(speech!=null){speech.close();speech=null;}
        if(mt!=null){try{mt.close();}catch(Exception ignored){}mt=null;}
    }
}
