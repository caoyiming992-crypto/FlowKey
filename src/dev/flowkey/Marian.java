package dev.flowkey;

import ai.onnxruntime.*;
import java.io.*;
import java.nio.*;
import java.util.zip.GZIPInputStream;
import java.text.Normalizer;
import java.util.*;
import java.util.concurrent.CancellationException;

/** Quantized OPUS-MT zh-en. Owned and used only by the inference worker. */
final class Marian implements AutoCloseable {
    private static final int VOCAB=65001;
    private static final int COLUMNS=512;
    private final int[] offsets=new int[VOCAB+1];
    private final float[] scores=new float[VOCAB];
    private final char[] index=new char[1<<17];
    private char[] tokens;
    private final OrtEnvironment env=OrtEnvironment.getEnvironment();
    private final OrtSession encoder,decoder;
    private final OnnxTensor matrix;
    // ORT references these buffers through the lifetime of the sessions.
    private final ByteBuffer encoderData,decoderData;
    private final Arena arena;
    private int maxPiece;

    interface ModelSource { InputStream open(String name) throws IOException; }
    interface Arena {
        ByteBuffer allocate(int length)throws Exception;
        default void release(){}
    }
    Marian(File dir, InputStream pieces) throws Exception {
        this(name->new FileInputStream(new File(dir,name)),pieces,ByteBuffer::allocateDirect);
    }
    Marian(ModelSource source, InputStream pieces,Arena arena) throws Exception {
        this.arena=arena;
        readVocabulary(pieces);
        OrtSession enc=null,dec=null;
        OnnxTensor shared=null;
        try(OrtSession.SessionOptions opt=new OrtSession.SessionOptions()) {
            opt.setIntraOpNumThreads(2);
            opt.setInterOpNumThreads(1);
            opt.setCPUArenaAllocator(false);
            opt.addConfigEntry("session.intra_op.allow_spinning","0");
            opt.addConfigEntry("session.load_model_format","ORT");
            opt.addConfigEntry("session.use_ort_model_bytes_directly","1");
            opt.addConfigEntry("session.use_ort_model_bytes_for_initializers","1");
            encoderData=read(source,"encoder.flow");
            enc=env.createSession(encoderData,opt);
            decoderData=read(source,"decoder.flow");
            int start=decoderData.position();
            decoderData.rewind();
            dec=env.createSession(decoderData,opt);
            ByteBuffer slice=decoderData.duplicate();
            slice.position(start);
            slice.limit(start+VOCAB*COLUMNS);
            shared=OnnxTensor.createTensor(env,slice.slice().order(ByteOrder.nativeOrder()),
                    new long[]{COLUMNS,VOCAB},OnnxJavaType.UINT8);
            encoder=enc;decoder=dec;matrix=shared;
        }catch(Exception|Error e){
            try{if(shared!=null)shared.close();if(dec!=null)dec.close();if(enc!=null)enc.close();}
            finally{arena.release();}
            throw e;
        }
    }

    // Stream the compressed asset straight into its single native backing
    // buffer. The decoder's offset marks the table also used by the encoder.
    private ByteBuffer read(ModelSource source,String name)throws Exception{
        try(DataInputStream in=new DataInputStream(source.open(name))){
            int size=in.readInt(),start=in.readInt();
            ByteBuffer out=arena.allocate(size);
            byte[] chunk=new byte[65536];
            try(GZIPInputStream zip=new GZIPInputStream(in,chunk.length)){
                int n;
                while((n=zip.read(chunk))!=-1)out.put(chunk,0,n);
            }
            if(out.hasRemaining())throw new EOFException(name);
            out.flip();
            if(start>=0)out.position(start);
            return out;
        }
    }
    private static int slot(int hash){return (hash^(hash>>>16))&131071;}
    private void readVocabulary(InputStream pieces)throws IOException{
        try(DataInputStream in=new DataInputStream(pieces)){
            byte[] header=new byte[4*(2*VOCAB+1)];
            in.readFully(header);
            ByteBuffer buf=ByteBuffer.wrap(header);
            buf.asIntBuffer().get(offsets);
            buf.position(4*offsets.length);
            buf.asFloatBuffer().get(scores);
            byte[] data=new byte[2*offsets[VOCAB]];
            in.readFully(data);
            tokens=new char[offsets[VOCAB]];
            ByteBuffer.wrap(data).asCharBuffer().get(tokens);
        }
        for(int id=2;id<VOCAB-1;id++){
            if(scores[id]<=-99)continue;
            int hash=0;
            for(int j=offsets[id];j<offsets[id+1];j++)hash=31*hash+tokens[j];
            int pos=slot(hash);
            while(index[pos]!=0)pos=(pos+1)&(index.length-1);
            index[pos]=(char)id;
            maxPiece=Math.max(maxPiece,offsets[id+1]-offsets[id]);
        }
    }
    private int find(String text,int from,int to,int hash){
        for(int pos=slot(hash);index[pos]!=0;pos=(pos+1)&(index.length-1)){
            int id=index[pos],at=offsets[id];
            if(offsets[id+1]-at!=to-from)continue;
            int i=from;
            while(i<to&&tokens[at++]==text.charAt(i))i++;
            if(i==to)return id;
        }
        return 0;
    }

    // Highest-probability SentencePiece unigram segmentation, retaining the Marian vocabulary IDs.
    long[] encode(String src) {
        String s="▁"+Normalizer.normalize(src.trim(),Normalizer.Form.NFKC).replaceAll("\\s+","▁");
        int n=s.length();
        double[] best=new double[n+1];
        Arrays.fill(best,Double.NEGATIVE_INFINITY);
        best[0]=0;
        int[] prev=new int[n+1], piece=new int[n+1];
        for(int i=0;i<n;i++) {
            int hash=0;
            for(int j=i+1;j<=Math.min(i+maxPiece,n);j++) {
                hash=31*hash+s.charAt(j-1);
                int id=find(s,i,j,hash);
                if(id==0 && j!=i+1) continue;
                double score=best[i]+(id==0?-30:scores[id]);
                if(score>best[j]){
                    best[j]=score;
                    prev[j]=i;
                    piece[j]=id==0?1:id;
                }
            }
        }
        long[] path=new long[n+1];
        int pos=n;
        for(int i=n;i>0;i=prev[i])path[--pos]=piece[i];
        return Arrays.copyOfRange(path,pos,path.length);
    }

    private OnnxTensor tensor(long[] data) throws OrtException {
        return OnnxTensor.createTensor(env,LongBuffer.wrap(data),new long[]{1,data.length});
    }

    String translate(String input) throws Exception {
        if(input.trim().isEmpty() || input.length()>200)throw new IllegalArgumentException();
        long[] src=encode(input);
        long[] ones=new long[src.length];
        Arrays.fill(ones,1L);
        try(OnnxTensor ids=tensor(src); OnnxTensor mask=tensor(ones)) {
            Map<String,OnnxTensor> params=new HashMap<>();
            params.put("input_ids",ids);
            params.put("attention_mask",mask);
            params.put("matrix",matrix);
            try(OrtSession.Result encoded=encoder.run(params)) {
                params.clear();
                params.put("encoder_attention_mask",mask);
                params.put("encoder_hidden_states",(OnnxTensor)encoded.get(0));
                long[] text=new long[Math.min(100,src.length*4+14)];
                text[0]=VOCAB-1;
                StringBuilder result=new StringBuilder();
                for(int n=1;n<text.length;n++) {
                    if(Thread.currentThread().isInterrupted())throw new CancellationException();
                    int top;
                    try(OnnxTensor prefix=tensor(Arrays.copyOf(text,n))) {
                        params.put("input_ids",prefix);
                        try(OrtSession.Result out=decoder.run(params)) {
                            // The decoder returns only the two possible winners, with
                            // EOS suppressed on the first step and enabled afterwards.
                            top=(int)((OnnxTensor)out.get(0)).getLongBuffer().get(n==1?0:1);
                        }
                    }
                    if(top==0) {
                        String en=result.toString().replace('▁',' ').trim();
                        if(en.isEmpty())throw new IOException("empty");
                        return en;
                    }
                    text[n]=top;
                    result.append(tokens,offsets[top],offsets[top+1]-offsets[top]);
                    if(n>=9 && text[n]==text[n-3] && text[n]==text[n-6] &&
                            text[n-1]==text[n-4] && text[n-1]==text[n-7] &&
                            text[n-2]==text[n-5] && text[n-2]==text[n-8]) break;
                }
                throw new IOException("incomplete translation");
            }
        }
    }

    public void close() throws OrtException {
        try { try { decoder.close(); } finally { encoder.close(); } }
        finally {matrix.close();arena.release();}
    }
}
