package com.archmoba.robotruntime;
import android.content.Context;
import org.json.*;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;

final class PersonalStore {
    final File file; JSONObject state;
    static final int LIMIT=24*1024*1024;
    PersonalStore(Context c)throws Exception{
        File dir=new File(c.getFilesDir(),"personal");if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("personal");
        file=new File(dir,"state.json");
        if(file.exists()||new File(file.getPath()+".bak").exists()){
            state=new JSONObject(new String(ReleaseStore.read(new android.util.AtomicFile(file).openRead(),LIMIT),StandardCharsets.UTF_8));validate(state);
        }else{state=new JSONObject().put("schema",1).put("identity",JSONObject.NULL).put("memories",new JSONArray()).put("files",new JSONArray());}
    }
    static void validate(JSONObject s)throws Exception{
        if(s.getInt("schema")!=1)throw new IOException("Esquema desconocido");
        if(!s.isNull("identity")){JSONObject id=s.getJSONObject("identity");UUID.fromString(id.getString("id"));if(id.getString("name").isEmpty()||id.getString("name").length()>80)throw new IOException("Identidad inválida");id.getLong("created");}
        if(s.getJSONArray("memories").length()>20000||s.getJSONArray("files").length()>500)throw new IOException("Límite de registros");if(s.has("cognition")&&(s.getJSONObject("cognition").getInt("schema")!=1||s.getJSONObject("cognition").getJSONArray("concepts").length()>256))throw new IOException("Estado cognitivo incompatible");
    }
    private synchronized void save(JSONObject s)throws Exception{
        byte[] b=s.toString().getBytes(StandardCharsets.UTF_8);if(b.length>LIMIT)throw new IOException("Memoria llena; exporta tus datos");
        ReleaseStore.write(file,b);state=s;
    }
    private JSONObject copy()throws Exception{return new JSONObject(state.toString());}
    synchronized String identity(){return state.optJSONObject("identity")==null?"null":state.optJSONObject("identity").toString();}
    synchronized String birth(String name)throws Exception{
        if(!state.isNull("identity"))return identity();
        name=name.trim();if(name.isEmpty()||name.length()>80)throw new IllegalArgumentException("Nombre inválido");
        JSONObject s=copy(),id=new JSONObject().put("id",UUID.randomUUID().toString()).put("name",name).put("created",System.currentTimeMillis());s.put("identity",id);save(s);return id.toString();
    }
    synchronized String loadCognition(){JSONObject o=state.optJSONObject("cognition");return o==null?"null":o.toString();}
    synchronized String saveCognition(String raw)throws Exception{
        if(state.isNull("identity"))throw new IOException("Sin identidad");
        if(raw==null||raw.getBytes(StandardCharsets.UTF_8).length>6*1024*1024)throw new IOException("Estado cognitivo demasiado grande");
        JSONObject next=new JSONObject(raw);if(next.getInt("schema")!=1||next.getJSONArray("concepts").length()>256)throw new IOException("Esquema cognitivo inválido");
        JSONObject s=copy();s.put("cognition",next);save(s);return "{\"ok\":true}";
    }
    synchronized int count(){return state.optJSONArray("memories").length();}
    synchronized String remember(String raw)throws Exception{
        if(state.isNull("identity"))throw new IllegalStateException("Sin identidad");
        if(raw.length()>100000)throw new IOException("Registro demasiado grande");
        JSONObject input=new JSONObject(raw),data=input.getJSONObject("data");String type=input.getString("type");
        if(!Arrays.asList("visual-example","visual-change","sound-example","experience","appearance","state").contains(type))throw new IllegalArgumentException("Tipo no permitido");
        JSONObject s=copy();JSONArray a=s.getJSONArray("memories");if(a.length()>=20000)throw new IOException("Límite de recuerdos");
        a.put(new JSONObject().put("id",UUID.randomUUID().toString()).put("time",System.currentTimeMillis()).put("type",type).put("data",data));save(s);
        return "{\"ok\":true}";
    }
    synchronized String search(String q)throws Exception{
        q=q.toLowerCase(Locale.ROOT).trim();JSONArray a=state.getJSONArray("memories"),out=new JSONArray();
        for(int i=a.length()-1;i>=0&&out.length()<500;i--){JSONObject m=a.getJSONObject(i);if(q.isEmpty()||m.toString().toLowerCase(Locale.ROOT).contains(q))out.put(m);}return out.toString();
    }
    synchronized void index(String name,String mime,String text)throws Exception{
        if(state.isNull("identity"))throw new IOException("Sin identidad");JSONObject s=copy();JSONArray a=s.getJSONArray("files");if(a.length()>=500)throw new IOException("Límite de archivos");
        a.put(new JSONObject().put("name",name).put("mime",mime).put("text",text));save(s);
    }
    synchronized String searchFiles(String q)throws Exception{
        q=q.trim().toLowerCase(Locale.ROOT);JSONArray a=state.getJSONArray("files"),out=new JSONArray();for(int i=a.length()-1;i>=0&&out.length()<100;i--){JSONObject f=a.getJSONObject(i);if(f.toString().toLowerCase(Locale.ROOT).contains(q))out.put(new JSONObject().put("name",f.getString("name")).put("mime",f.getString("mime")).put("preview",f.optString("text").substring(0,Math.min(240,f.optString("text").length()))));}return out.toString();
    }
    private static SecretKeySpec derive(char[] password,byte[] salt)throws Exception{
        PBEKeySpec p=new PBEKeySpec(password,salt,310000,256);try{return new SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(p).getEncoded(),"AES");}finally{p.clearPassword();}
    }
    synchronized byte[] export(char[] password,BackupPassword policy)throws Exception{
        if(state.isNull("identity"))throw new IOException("Sin identidad");if(policy==null)throw new IOException("No hay política de respaldo");policy.require(password,true);
        byte[] salt=new byte[16],iv=new byte[12];SecureRandom r=new SecureRandom();r.nextBytes(salt);r.nextBytes(iv);Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,derive(password,salt),new GCMParameterSpec(128,iv));cipher.updateAAD("ROBOT1".getBytes(StandardCharsets.US_ASCII));
        byte[] data=cipher.doFinal(state.toString().getBytes(StandardCharsets.UTF_8));return ByteBuffer.allocate(6+16+12+data.length).put("ROBOT1".getBytes(StandardCharsets.US_ASCII)).put(salt).put(iv).put(data).array();
    }
    synchronized void restore(byte[] bytes,char[] password,BackupPassword policy)throws Exception{
        if(!state.isNull("identity"))throw new IOException("Solo importar en una instalación sin identidad");
        if(policy==null)throw new IOException("No hay política de respaldo");policy.require(password,false);
        if(bytes.length<50||bytes.length>LIMIT+64)throw new IOException("Respaldo inválido");
        ByteBuffer b=ByteBuffer.wrap(bytes);byte[] magic=new byte[6],salt=new byte[16],iv=new byte[12];b.get(magic).get(salt).get(iv);
        if(!Arrays.equals(magic,"ROBOT1".getBytes(StandardCharsets.US_ASCII)))throw new IOException("Formato");
        byte[] encrypted=new byte[b.remaining()];b.get(encrypted);Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,derive(password,salt),new GCMParameterSpec(128,iv));c.updateAAD(magic);JSONObject candidate=new JSONObject(new String(c.doFinal(encrypted),StandardCharsets.UTF_8));validate(candidate);if(candidate.isNull("identity"))throw new IOException("Respaldo sin identidad");save(candidate);
    }
}
