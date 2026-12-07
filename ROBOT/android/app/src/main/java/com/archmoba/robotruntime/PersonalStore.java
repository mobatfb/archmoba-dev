package com.archmoba.robotruntime;
import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import org.json.*;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;

/** Transactional, row-based memory; legacy ROBOT1 imports and authenticated streaming ROBOT2 backups. */
final class PersonalStore {
    static final int LIMIT=24*1024*1024;
    private static final int MAX_ROW=8*1024*1024,MAX_FRAME=24*1024*1024;
    private static final long MAX_TOTAL=512L*1024*1024;
    private static final byte[] MAGIC2="ROBOT2".getBytes(StandardCharsets.US_ASCII),MAGIC1="ROBOT1".getBytes(StandardCharsets.US_ASCII);
    private final SQLiteDatabase db;
    private final Context context;
    private static PersonalStore shared;
    static synchronized PersonalStore get(Context c)throws Exception{if(shared==null)shared=new PersonalStore(c.getApplicationContext());return shared;}
    private PersonalStore(Context c)throws Exception{
        context=c;
        SQLiteOpenHelper helper=new SQLiteOpenHelper(c,"consciousness.db",null,1,corrupt->{throw new SQLiteDatabaseCorruptException("Memoria dañada; se conserva el archivo original");}){
            @Override public void onCreate(SQLiteDatabase d){d.execSQL("CREATE TABLE meta(k TEXT PRIMARY KEY,v TEXT NOT NULL)");d.execSQL("CREATE TABLE records(id INTEGER PRIMARY KEY AUTOINCREMENT,kind TEXT NOT NULL,body TEXT NOT NULL)");d.execSQL("CREATE INDEX records_kind ON records(kind,id)");d.execSQL("CREATE TABLE knowledge(k TEXT PRIMARY KEY,v TEXT NOT NULL)");}
            @Override public void onUpgrade(SQLiteDatabase d,int a,int b){}
        };
        db=helper.getWritableDatabase();db.setMaximumSize(MAX_TOTAL);
        // Never silently delete a corrupt database or restore an older identity automatically.
        try(Cursor check=db.rawQuery("PRAGMA quick_check(1)",null)){if(!check.moveToFirst()||!"ok".equalsIgnoreCase(check.getString(0)))throw new IOException("Memoria requiere recuperación; no se eliminaron datos");}
        if(meta("migration")==null){
            File old=new File(c.getFilesDir(),"personal/state.json");
            db.beginTransaction();try{
                if(old.exists()||new File(old.getPath()+".bak").exists()){
                    JSONObject legacy=new JSONObject(new String(ReleaseStore.read(new android.util.AtomicFile(old).openRead(),LIMIT),StandardCharsets.UTF_8));importLegacy(legacy);
                }
                put("migration","1");db.setTransactionSuccessful();
            }finally{db.endTransaction();}
            // Keep the original as a migration recovery copy; never read it again after success.
        }
    }
    private static int bytes(String s){return s.getBytes(StandardCharsets.UTF_8).length;}
    private String meta(String key){if(!"cognition".equals(key)){try(Cursor c=db.rawQuery("SELECT v FROM meta WHERE k=?",new String[]{key})){return c.moveToFirst()?c.getString(0):null;}}int length;try(Cursor cursor=db.rawQuery("SELECT length(v) FROM meta WHERE k=?",new String[]{key})){if(!cursor.moveToFirst())return null;length=cursor.getInt(0);}StringBuilder result=new StringBuilder(length);for(int i=1;i<=length;i+=65536){try(Cursor cursor=db.rawQuery("SELECT substr(v,?,65536) FROM meta WHERE k=?",new String[]{String.valueOf(i),key})){if(cursor.moveToFirst())result.append(cursor.getString(0));}}return result.toString();}
    private String record(long id,int length){if(length<65536){try(Cursor c=db.rawQuery("SELECT body FROM records WHERE id=?",new String[]{String.valueOf(id)})){return c.moveToFirst()?c.getString(0):"";}}StringBuilder result=new StringBuilder(length);for(int i=1;i<=length;i+=65536){try(Cursor c=db.rawQuery("SELECT substr(body,?,65536) FROM records WHERE id=?",new String[]{String.valueOf(i),String.valueOf(id)})){if(c.moveToFirst())result.append(c.getString(0));}}return result.toString();}
    private void put(String key,String value){ContentValues v=new ContentValues();v.put("k",key);v.put("v",value);if(db.insertWithOnConflict("meta",null,v,SQLiteDatabase.CONFLICT_REPLACE)<0)throw new IllegalStateException("No se pudo guardar");}
    private void space(int extra)throws IOException{
        File path=context.getDatabasePath("consciousness.db");if(path.length()+extra>MAX_TOTAL||context.getFilesDir().getUsableSpace()<Math.max(32L*1024*1024,extra*3L))throw new IOException("Espacio de memoria insuficiente");
    }
    private void insert(String kind,String raw)throws IOException{
        int n=bytes(raw);if(n>MAX_ROW)throw new IOException("Registro demasiado grande");space(n);
        ContentValues v=new ContentValues();v.put("kind",kind);v.put("body",raw);db.insertOrThrow("records",null,v);
    }
    static void validate(JSONObject s)throws Exception{
        if(s.getInt("schema")!=1)throw new IOException("Esquema desconocido");if(!s.isNull("identity"))validateIdentity(s.getJSONObject("identity"));
        s.getJSONArray("memories");s.getJSONArray("files");if(s.has("cognition"))validateCognition(s.getJSONObject("cognition"));
    }
    private static void validateIdentity(JSONObject id)throws Exception{UUID.fromString(id.getString("id"));if(id.getString("name").isEmpty()||id.getString("name").length()>80)throw new IOException("Identidad inválida");id.getLong("created");}
    private static void validateCognition(JSONObject c)throws Exception{if(c.getInt("schema")!=1||c.getJSONArray("concepts").length()>256||bytes(c.toString())>6*1024*1024)throw new IOException("Estado cognitivo incompatible");}
    private void importLegacy(JSONObject s)throws Exception{
        validate(s);if(!s.isNull("identity"))put("identity",s.getJSONObject("identity").toString());
        if(s.has("cognition"))put("cognition",s.getJSONObject("cognition").toString());
        for(String kind:new String[]{"memories","files"}){JSONArray a=s.getJSONArray(kind);for(int i=0;i<a.length();i++)insert(kind,a.getJSONObject(i).toString());}
    }
    synchronized String identity(){String s=meta("identity");return s==null?"null":s;}
    private void requireIdentity()throws IOException{if(meta("identity")==null)throw new IOException("Sin identidad");}
    synchronized String birth(String name)throws Exception{
        if(meta("identity")!=null)return identity();name=name.trim();if(name.isEmpty()||name.length()>80)throw new IllegalArgumentException("Nombre inválido");
        JSONObject id=new JSONObject().put("id",UUID.randomUUID().toString()).put("name",name).put("created",System.currentTimeMillis());put("identity",id.toString());return id.toString();
    }
    synchronized String loadCognition(){String s=meta("cognition");return s==null?"null":s;}
    synchronized String saveCognition(String raw)throws Exception{requireIdentity();if(raw==null||bytes(raw)>6*1024*1024)throw new IOException("Estado cognitivo demasiado grande");JSONObject next=new JSONObject(raw);validateCognition(next);space(bytes(raw));put("cognition",next.toString());return "{\"ok\":true}";}
    synchronized int count(){try(Cursor c=db.rawQuery("SELECT COUNT(*) FROM records WHERE kind='memories'",null)){return c.moveToFirst()?c.getInt(0):0;}}
    synchronized String remember(String raw)throws Exception{requireIdentity();if(raw==null||bytes(raw)>100000)throw new IOException("Registro demasiado grande");JSONObject in=new JSONObject(raw);String type=in.getString("type");
        if(!Arrays.asList("visual-example","visual-change","sound-example","experience","appearance","state").contains(type))throw new IllegalArgumentException("Tipo no permitido");
        insert("memories",new JSONObject().put("id",UUID.randomUUID().toString()).put("time",System.currentTimeMillis()).put("type",type).put("data",in.getJSONObject("data")).toString());return "{\"ok\":true}";}
    private String find(String kind,String q,int limit)throws Exception{JSONArray out=new JSONArray();q=q==null?"":q.trim();if(q.length()>500)throw new IOException("Consulta demasiado larga");int total=0;
        try(Cursor c=db.rawQuery("SELECT id,length(body) FROM records WHERE kind=? AND instr(lower(body),lower(?))>0 ORDER BY id DESC LIMIT ?",new String[]{kind,q,String.valueOf(limit)})){while(c.moveToNext()){int length=c.getInt(1);if(length>2*1024*1024)continue;String raw=record(c.getLong(0),length);if(total+bytes(raw)>2*1024*1024)break;JSONObject f=new JSONObject(raw);if("files".equals(kind)){String s=f.optString("text");f=new JSONObject().put("name",f.optString("name")).put("mime",f.optString("mime")).put("preview",s.substring(0,Math.min(240,s.length())));}out.put(f);total+=bytes(raw);}}return out.toString();}
    synchronized String search(String q)throws Exception{return find("memories",q,500);}
    synchronized void index(String name,String mime,String text)throws Exception{index(name,mime,text,new JSONObject());}
    synchronized void index(String name,String mime,String text,JSONObject info)throws Exception{requireIdentity();JSONObject metadata=new JSONObject(info.toString());metadata.remove("text");insert("files",new JSONObject().put("name",name).put("mime",mime).put("text",text).put("metadata",metadata).toString());}
    synchronized String searchFiles(String q)throws Exception{return find("files",q,100);}
    synchronized String knowledge(String key)throws Exception{requireIdentity();checkKey(key);try(Cursor c=db.query("knowledge",new String[]{"v"},"k=?",new String[]{key},null,null,null)){return c.moveToFirst()?c.getString(0):"null";}}
    synchronized void knowledge(String key,String raw)throws Exception{requireIdentity();checkKey(key);if(raw==null||bytes(raw)>256*1024)throw new IOException("Valor demasiado grande");new JSONTokener(raw).nextValue();space(bytes(raw));ContentValues v=new ContentValues();v.put("k",key);v.put("v",raw);if(db.insertWithOnConflict("knowledge",null,v,SQLiteDatabase.CONFLICT_REPLACE)<0)throw new IOException("No se pudo guardar conocimiento");}
    private static void checkKey(String k)throws IOException{if(k==null||!k.matches("[a-zA-Z0-9_.:-]{1,120}"))throw new IOException("Clave inválida");}
    private static SecretKeySpec derive(char[] password,byte[] salt)throws Exception{PBEKeySpec p=new PBEKeySpec(password,salt,310000,256);try{return new SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(p).getEncoded(),"AES");}finally{p.clearPassword();}}
    private static Cipher frameCipher(int mode,SecretKeySpec key,byte[] prefix,int seq)throws Exception{
        byte[] nonce=ByteBuffer.allocate(12).put(prefix).putInt(seq).array();Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(mode,key,new GCMParameterSpec(128,nonce));cipher.updateAAD(MAGIC2);cipher.updateAAD(ByteBuffer.allocate(4).putInt(seq).array());return cipher;
    }
    private static void frame(DataOutputStream out,SecretKeySpec key,byte[] prefix,int seq,JSONObject value)throws Exception{
        byte[] raw=value.toString().getBytes(StandardCharsets.UTF_8);if(raw.length>MAX_FRAME)throw new IOException("Registro de respaldo demasiado grande");byte[] encrypted=frameCipher(Cipher.ENCRYPT_MODE,key,prefix,seq).doFinal(raw);out.writeInt(encrypted.length);out.write(encrypted);
    }
    synchronized void exportTo(OutputStream stream,char[] password,BackupPassword policy)throws Exception{
        requireIdentity();if(policy==null)throw new IOException("No hay política de respaldo");policy.require(password,true);
        byte[] salt=new byte[16],prefix=new byte[8];SecureRandom rng=new SecureRandom();rng.nextBytes(salt);rng.nextBytes(prefix);SecretKeySpec key=derive(password,salt);
        DataOutputStream out=new DataOutputStream(new BufferedOutputStream(stream));out.write(MAGIC2);out.write(salt);out.write(prefix);int seq=0;
        frame(out,key,prefix,seq++,new JSONObject().put("type","identity").put("value",identity()));
        String cog=meta("cognition");if(cog!=null)frame(out,key,prefix,seq++,new JSONObject().put("type","cognition").put("value",cog));
        try(Cursor c=db.rawQuery("SELECT kind,id,length(body) FROM records ORDER BY id",null)){while(c.moveToNext())frame(out,key,prefix,seq++,new JSONObject().put("type",c.getString(0)).put("value",record(c.getLong(1),c.getInt(2))));}
        try(Cursor c=db.rawQuery("SELECT k,v FROM knowledge ORDER BY k",null)){while(c.moveToNext())frame(out,key,prefix,seq++,new JSONObject().put("type","knowledge").put("key",c.getString(0)).put("value",c.getString(1)));}
        frame(out,key,prefix,seq,new JSONObject().put("type","end").put("count",seq));out.flush();
    }
    synchronized void restoreFrom(InputStream stream,char[] password,BackupPassword policy)throws Exception{
        if(meta("identity")!=null)throw new IOException("Solo importar en una instalación sin identidad");if(policy==null)throw new IOException("No hay política de respaldo");policy.require(password,false);
        DataInputStream in=new DataInputStream(new BufferedInputStream(stream));byte[] magic=new byte[6];in.readFully(magic);
        db.beginTransaction();try{
            if(Arrays.equals(magic,MAGIC1)){
                byte[] remainder=ReleaseStore.read(in,LIMIT+64);if(remainder.length<44)throw new IOException("Respaldo inválido");
                ByteBuffer b=ByteBuffer.wrap(remainder);byte[] salt=new byte[16],iv=new byte[12];b.get(salt);b.get(iv);byte[] encrypted=new byte[b.remaining()];b.get(encrypted);
                Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,derive(password,salt),new GCMParameterSpec(128,iv));c.updateAAD(MAGIC1);importLegacy(new JSONObject(new String(c.doFinal(encrypted),StandardCharsets.UTF_8)));
            }else if(Arrays.equals(magic,MAGIC2)){
                byte[] salt=new byte[16],prefix=new byte[8];in.readFully(salt);in.readFully(prefix);SecretKeySpec key=derive(password,salt);long total=0;boolean identitySeen=false,cognitionSeen=false;
                for(int seq=0;;seq++){
                    int size=in.readInt();if(size<16||size>MAX_FRAME+16||(total+=size)>MAX_TOTAL*2||seq>2000000)throw new IOException("Respaldo fuera de límites");
                    byte[] encrypted=new byte[size];in.readFully(encrypted);JSONObject f=new JSONObject(new String(frameCipher(Cipher.DECRYPT_MODE,key,prefix,seq).doFinal(encrypted),StandardCharsets.UTF_8));String type=f.getString("type");
                    if("end".equals(type)){if(!identitySeen||f.getInt("count")!=seq||in.read()!=-1)throw new IOException("Fin de respaldo inválido");break;}
                    String value=f.getString("value");
                    if("identity".equals(type)){if(seq!=0||identitySeen)throw new IOException("Identidad duplicada");validateIdentity(new JSONObject(value));put("identity",value);identitySeen=true;}
                    else if(!identitySeen)throw new IOException("Identidad ausente");
                    else if("cognition".equals(type)){if(cognitionSeen)throw new IOException("Cognición duplicada");validateCognition(new JSONObject(value));put("cognition",value);cognitionSeen=true;}
                    else if("memories".equals(type)||"files".equals(type)){new JSONObject(value);insert(type,value);}
                    else if("knowledge".equals(type)){knowledge(f.getString("key"),value);}
                    else throw new IOException("Tipo de respaldo desconocido");
                }
            }else throw new IOException("Formato inválido");
            requireIdentity();db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
}
