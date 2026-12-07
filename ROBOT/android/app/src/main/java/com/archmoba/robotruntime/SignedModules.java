package com.archmoba.robotruntime;
import android.content.Context;
import android.util.Base64;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import javax.net.ssl.HttpsURLConnection;

/** Authenticated, fixed-repository artifact channel. Existing public key; private key remains offline. */
final class SignedModules{
    static final String PREFIX="https://raw.githubusercontent.com/mobatfb/archmoba-dev/main/ROBOT/modules/";
    private final ReleaseStore transport;
    private final File root;
    SignedModules(Context c)throws Exception{transport=new ReleaseStore(c);root=new File(c.getFilesDir(),"verified-modules");if(!root.isDirectory()&&!root.mkdirs())throw new IOException("modules");}
    static final class Package{
        final long revision;final byte[] data;final String hash;Package(long r,byte[] d,String h){revision=r;data=d;hash=h;}
    }
    private static String safe(String id)throws IOException{if(id==null||!id.matches("[a-z][a-z0-9_-]{0,30}"))throw new IOException("Nombre de módulo inválido");return id;}
    Package verify(String id,String kind,byte[] envelope,byte[] data)throws Exception{
        JSONObject env=new JSONObject(new String(envelope,StandardCharsets.UTF_8));byte[] payload=Base64.decode(env.getString("payload"),Base64.DEFAULT),sig=Base64.decode(env.getString("signature"),Base64.DEFAULT);
        Signature s=Signature.getInstance("SHA256withRSA");s.initVerify(transport.key);s.update(payload);if(!s.verify(sig))throw new SecurityException("Firma de módulo inválida");
        JSONObject m=new JSONObject(new String(payload,StandardCharsets.UTF_8));long revision=m.getLong("revision");String hash=m.getString("sha256");
        if(!"ARCHMOBA-ROBOT-MODULE".equals(m.getString("project"))||!id.equals(m.getString("id"))||!kind.equals(m.getString("kind"))||m.getInt("abi")!=1||revision<1||data.length!=m.getLong("size")||!hash.equals(ReleaseStore.hex(MessageDigest.getInstance("SHA-256").digest(data))))throw new SecurityException("Módulo incompatible");
        return new Package(revision,data,hash);
    }
    private File file(String id,String suffix){return new File(root,id+suffix);}
    synchronized Package cached(String id,String kind,int max)throws Exception{
        safe(id);byte[] e=ReleaseStore.read(new android.util.AtomicFile(file(id,".manifest")).openRead(),65536),d=ReleaseStore.read(new android.util.AtomicFile(file(id,".data")).openRead(),max);return verify(id,kind,e,d);
    }
    synchronized Package refresh(String id,String kind,int max)throws Exception{
        safe(id);if(!"js".equals(kind)&&!"onnx".equals(kind))throw new IOException("Tipo inválido");
        Package old=null;try{old=cached(id,kind,max);}catch(Exception ignored){}
        try{
            byte[] manifest=transport.download(PREFIX+id+".manifest.json",65536);
            JSONObject env=new JSONObject(new String(manifest,StandardCharsets.UTF_8));byte[] payload=Base64.decode(env.getString("payload"),Base64.DEFAULT),sig=Base64.decode(env.getString("signature"),Base64.DEFAULT);
            Signature signature=Signature.getInstance("SHA256withRSA");signature.initVerify(transport.key);signature.update(payload);if(!signature.verify(sig))throw new SecurityException("Firma inválida");
            JSONObject m=new JSONObject(new String(payload,StandardCharsets.UTF_8));long rev=m.getLong("revision");String sha=m.getString("sha256");
            if(!"ARCHMOBA-ROBOT-MODULE".equals(m.getString("project"))||!id.equals(m.getString("id"))||!kind.equals(m.getString("kind"))||m.getInt("abi")!=1||rev<1||m.getLong("size")<=0||m.getLong("size")>max||!sha.matches("[0-9a-f]{64}"))throw new SecurityException("Manifiesto inválido");
            if(old!=null&&rev<=old.revision){if(rev==old.revision&&sha.equals(old.hash))return old;throw new SecurityException("Revisión regresiva");}
            android.content.SharedPreferences prefs=transport.prefs;long floor=prefs.getLong("module-floor-"+id,0);if(rev<floor||rev==floor&&!sha.equals(prefs.getString("module-hash-"+id,"")))throw new SecurityException("Revisión bloqueada");
            byte[] data=transport.download(PREFIX+id+"."+kind,max);Package next=verify(id,kind,manifest,data);
            ReleaseStore.write(file(id,".data"),data);ReleaseStore.write(file(id,".manifest"),manifest);
            prefs.edit().putLong("module-floor-"+id,rev).putString("module-hash-"+id,sha).commit();return next;
        }catch(Exception e){if(old!=null)return old;throw e;}
    }
}
