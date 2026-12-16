package dev.flowkey;

import android.content.*;
import android.security.keystore.*;
import android.util.Base64;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import javax.net.ssl.HttpsURLConnection;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import org.json.*;
import java.io.*;

final class Cloud {
    private static final String ALIAS="flowkey-translation";
    static SharedPreferences prefs(Context context){return context.getSharedPreferences("flow",Context.MODE_PRIVATE);}
    static Tone tone(Context c){return Tone.values()[prefs(c).getInt("tone",0)];}
    static void setTone(Context c,Tone tone){
        SharedPreferences.Editor p=prefs(c).edit().putInt("tone",tone.ordinal());
        if(tone!=Tone.ZH)p.putInt("englishTone",tone.ordinal());
        p.apply();
    }
    private static SecretKey key() throws Exception {
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if(store.containsAlias(ALIAS))return (SecretKey)store.getKey(ALIAS,null);
        KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return g.generateKey();
    }
    static void save(Context context,String token)throws Exception {

        if(token.isEmpty()||token.contains("\n"))throw new IllegalArgumentException();
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE,key());
        c.updateAAD(OpenAI.BASE.getBytes(StandardCharsets.UTF_8));
        prefs(context).edit()
            .putString("iv",Base64.encodeToString(c.getIV(),Base64.NO_WRAP))
            .putString("secret",Base64.encodeToString(c.doFinal(token.getBytes(StandardCharsets.UTF_8)),Base64.NO_WRAP))
            .putBoolean("online",true).apply();
    }
    static String translate(Context c,String text,Tone tone)throws Exception {
        SharedPreferences p=prefs(c);
        boolean raw=p.getBoolean("explicit",false);
        String examples=tone==Tone.HIP?Lexicon.hints(c,text,raw):"";
        return OpenAI.parse(post(c,"responses","application/json",OpenAI.request(
            p.getString("model",OpenAI.MODEL),text,tone,examples,raw)));
    }
    static String recognize(Context c,byte[] pcm)throws Exception{
        String s=post(c,"audio/transcriptions","multipart/form-data; boundary="+OpenAI.BOUNDARY,
            OpenAI.audio(pcm)).getString("text").trim();
        if(s.isEmpty())throw new IOException();
        return s;
    }
    private static JSONObject post(Context context,String route,String type,byte[] json)throws Exception {
        SharedPreferences p=prefs(context);

        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(p.getString("iv",""),0)));
        cipher.updateAAD(OpenAI.BASE.getBytes(StandardCharsets.UTF_8));
        String token=new String(cipher.doFinal(Base64.decode(p.getString("secret",""),0)),StandardCharsets.UTF_8);
        HttpsURLConnection http=(HttpsURLConnection)new URL(OpenAI.BASE+route).openConnection();
        try{
            http.setInstanceFollowRedirects(false);
            http.setConnectTimeout(5000);http.setReadTimeout(12000);
            http.setRequestMethod("POST");http.setDoOutput(true);
            http.setRequestProperty("Content-Type",type);
            http.setRequestProperty("Authorization","Bearer "+token);
            http.setFixedLengthStreamingMode(json.length);
            try(OutputStream os=http.getOutputStream()){os.write(json);}
            if(http.getResponseCode()!=200)throw new IOException("HTTP "+http.getResponseCode());
            ByteArrayOutputStream buf=new ByteArrayOutputStream();
            try(InputStream is=http.getInputStream()){
                byte[] block=new byte[2048]; int n;
                while((n=is.read(block))!=-1){
                    if(buf.size()+n>65536)throw new IOException();
                    buf.write(block,0,n);
                }
            }
            return new JSONObject(buf.toString("UTF-8"));
        }finally{http.disconnect();}
    }
}
