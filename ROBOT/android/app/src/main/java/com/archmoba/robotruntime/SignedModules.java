package com.archmoba.robotruntime;
import android.content.*;
import android.util.AtomicFile;
import android.util.Base64;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;

/** Two-slot verified packages. Candidate activation is distinct from verification.
 * Persistent revision floor and quarantine; no automatic rollback to remote older revisions.
 */
final class SignedModules{
    static final String PREFIX="https://raw.githubusercontent.com/mobatfb/archmoba-dev/main/ROBOT/modules/";
    private static final Object CACHE_LOCK=new Object();
    private static final Object[] LOCKS={new Object(),new Object(),new Object(),new Object(),new Object(),new Object(),new Object(),new Object()};
    private static Object lock(String id,String kind){return LOCKS[((String.valueOf(id)+":"+kind).hashCode()&0x7fffffff)%LOCKS.length];}
    private static final long CACHE_LIMIT=160L*1024*1024;
    private final ReleaseStore transport;
    private final File root;
    private final SharedPreferences prefs;
    SignedModules(Context c)throws Exception{
        transport=new ReleaseStore(c);prefs=c.getSharedPreferences("module-slots-v2",Context.MODE_PRIVATE);
        root=new File(c.getFilesDir(),"verified-modules-v2");if(!root.isDirectory()&&!root.mkdirs())throw new IOException("modules");
    }
    static final class Package{
        final long revision;final byte[] data;final String hash;final int slot;
        Package(long r,byte[] d,String h,int n){revision=r;data=d;hash=h;slot=n;}
    }
    private static String safe(String id)throws IOException{if(id==null||!id.matches("[a-z][a-z0-9_-]{0,30}"))throw new IOException("Nombre de módulo inválido");return id;}
    private String key(String id,String kind)throws IOException{safe(id);if(!"js".equals(kind)&&!"onnx".equals(kind)&&!"json".equals(kind))throw new IOException("Tipo inválido");return id+"-"+kind;}
    private File file(String k,int n){return new File(root,k+"-"+n+".pkg");}
    private JSONObject manifest(String id,String kind,byte[] envelope,int max)throws Exception{
        JSONObject env=new JSONObject(new String(envelope,StandardCharsets.UTF_8));byte[] payload=Base64.decode(env.getString("payload"),Base64.DEFAULT),sig=Base64.decode(env.getString("signature"),Base64.DEFAULT);
        Signature s=Signature.getInstance("SHA256withRSA");s.initVerify(transport.key);s.update(payload);if(!s.verify(sig))throw new SecurityException("Firma de módulo inválida");
        JSONObject m=new JSONObject(new String(payload,StandardCharsets.UTF_8));
        if(!"ARCHMOBA-ROBOT-MODULE".equals(m.getString("project"))||!id.equals(m.getString("id"))||!kind.equals(m.getString("kind"))||m.getInt("abi")!=1||m.getLong("revision")<1||m.getLong("size")<=0||m.getLong("size")>max||!m.getString("sha256").matches("[0-9a-f]{64}"))throw new SecurityException("Manifiesto incompatible");
        return m;
    }
    private Package verify(String id,String kind,byte[] e,byte[] d,int max,int n)throws Exception{
        JSONObject m=manifest(id,kind,e,max);String sha=m.getString("sha256");
        if(d.length!=m.getLong("size")||!sha.equals(ReleaseStore.hex(MessageDigest.getInstance("SHA-256").digest(d))))throw new SecurityException("Hash de módulo inválido");
        return new Package(m.getLong("revision"),d,sha,n);
    }
    private Package at(String id,String kind,String k,int max,int n){
        if(n<0||n>1)return null;
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new AtomicFile(file(k,n)).openRead()))){
            int size=in.readInt();if(size<1||size>65536)return null;byte[] e=new byte[size];in.readFully(e);
            JSONObject m=manifest(id,kind,e,max);byte[] d=new byte[m.getInt("size")];in.readFully(d);if(in.read()!=-1)return null;
            return verify(id,kind,e,d,max,n);
        }catch(Exception ignored){return null;}
    }
    private Package current(String id,String kind,String k,int max){
        Package p=at(id,kind,k,max,prefs.getInt(k+".active",-1));
        if(p!=null&&p.revision!=prefs.getLong(k+".rejected",-1))return p;
        return null;
    }
    Package cached(String id,String kind,int max)throws Exception{synchronized(lock(id,kind)){String k=key(id,kind);Package p=current(id,kind,k,max);if(p==null)throw new IOException("Sin módulo activo");return p;}}
    boolean isActive(String id,String kind,Package p)throws Exception{synchronized(lock(id,kind)){String k=key(id,kind);return prefs.getInt(k+".active",-1)==p.slot&&p.revision!=prefs.getLong(k+".rejected",-1);}}
    private void write(String k,int n,byte[] e,byte[] d)throws Exception{synchronized(CACHE_LOCK){
        long total=0;File[] files=root.listFiles();if(files!=null)for(File f:files)total+=f.length();
        if(total-file(k,n).length()+e.length+d.length+4>CACHE_LIMIT||root.getUsableSpace()<64L*1024*1024+d.length)throw new IOException("Caché sin espacio");
        AtomicFile atomic=new AtomicFile(file(k,n));FileOutputStream stream=atomic.startWrite();
        try{DataOutputStream out=new DataOutputStream(new BufferedOutputStream(stream));out.writeInt(e.length);out.write(e);out.write(d);out.flush();atomic.finishWrite(stream);}catch(Exception ex){atomic.failWrite(stream);throw ex;}
    }}
    Package refresh(String id,String kind,int max)throws Exception{
        synchronized(lock(id,kind)){
            String k=key(id,kind);Package old=current(id,kind,k,max);
            try{
                byte[] e=transport.download(PREFIX+id+".manifest.json",65536);JSONObject m=manifest(id,kind,e,max);
                long revision=m.getLong("revision");String sha=m.getString("sha256");long floor=prefs.getLong(k+".floor",0);
                if(revision==prefs.getLong(k+".rejected",-1)||revision<floor||revision==floor&&!sha.equals(prefs.getString(k+".hash","")))throw new SecurityException("Revisión bloqueada");
                if(old!=null&&revision<=old.revision){if(revision==old.revision&&sha.equals(old.hash))return old;throw new SecurityException("Revisión regresiva");}
                int active=prefs.getInt(k+".active",-1),n=active==0?1:0;
                Package candidate=at(id,kind,k,max,n);
                if(candidate==null||candidate.revision!=revision||!sha.equals(candidate.hash)){
                    byte[] data=transport.download(PREFIX+id+"."+kind,max);verify(id,kind,e,data,max,n);write(k,n,e,data);
                    candidate=at(id,kind,k,max,n);if(candidate==null)throw new IOException("Candidato inválido");
                }
                if(!prefs.edit().putLong(k+".floor",revision).putString(k+".hash",sha).commit())throw new IOException("No se pudo registrar revisión");
                // The caller must self-test and confirm before activation.
                return candidate;
            }catch(Exception e){if(old!=null)return old;throw e;}
        }
    }
    void confirm(String id,String kind,int max,Package candidate)throws Exception{
        synchronized(lock(id,kind)){String k=key(id,kind);Package check=at(id,kind,k,max,candidate.slot);
            if(check==null||check.revision!=candidate.revision||!check.hash.equals(candidate.hash)||check.revision==prefs.getLong(k+".rejected",-1))throw new IOException("Candidato cambiado");
            int active=prefs.getInt(k+".active",-1);
            if(active==check.slot)return;
            if(check.revision!=prefs.getLong(k+".floor",0)||!check.hash.equals(prefs.getString(k+".hash","")))throw new IOException("Candidato antiguo");
            if(!prefs.edit().putInt(k+".previous",active).putInt(k+".active",check.slot).commit())throw new IOException("No se pudo activar");
        }
    }
    void reject(String id,String kind,int max,Package candidate){
        synchronized(lock(id,kind)){try{String k=key(id,kind);
            Package active=current(id,kind,k,max);SharedPreferences.Editor ed=prefs.edit().putLong(k+".rejected",Math.max(candidate.revision,prefs.getLong(k+".rejected",-1)));
            if(active!=null&&active.revision==candidate.revision&&active.hash.equals(candidate.hash)){
                int previous=prefs.getInt(k+".previous",-1);Package fallback=at(id,kind,k,max,previous);
                ed.putInt(k+".active",fallback==null||fallback.revision==candidate.revision?-1:previous).putInt(k+".previous",-1);
            }
            ed.commit();
        }catch(Exception ignored){}}
    }
}
