package com.archmoba.robotruntime;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.AtomicFile;
import android.util.Base64;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;

final class ReleaseStore {
    static final String DEFAULT="https://raw.githubusercontent.com/mobatfb/archmoba-dev/main/ROBOT/channel/manifest-v2.json";
    static final int MANIFEST_LIMIT=65536, BRAIN_LIMIT=8*1024*1024, ABI=2;
    final File root; final SharedPreferences prefs; final PublicKey key;
    static class Bundle {
        final byte[] manifest, html; final JSONObject meta; final long sequence; final String version;
        Bundle(byte[] m, byte[] h, JSONObject o) throws Exception {manifest=m;html=h;meta=o;sequence=o.getLong("sequence");version=o.getString("version");}
    }
    ReleaseStore(Context c) throws Exception {
        root=new File(c.getFilesDir(),"runtime"); if(!root.isDirectory()&&!root.mkdirs())throw new IOException("runtime");
        prefs=c.getSharedPreferences("runtime",0);
        String pem=new String(read(c.getAssets().open("public.pem"),8192),StandardCharsets.US_ASCII);
        key=KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Base64.decode(pem.replace("-----BEGIN PUBLIC KEY-----","").replace("-----END PUBLIC KEY-----","").replaceAll("\\s",""),Base64.DEFAULT)));
    }
    static byte[] read(InputStream in,int max) throws IOException {
        try(InputStream input=in; ByteArrayOutputStream b=new ByteArrayOutputStream()){
            byte[] a=new byte[8192]; int n,total=0;while((n=input.read(a))!=-1){total+=n;if(total>max)throw new IOException("Archivo demasiado grande");b.write(a,0,n);}return b.toByteArray();
        }
    }
    static void write(File f,byte[] data)throws IOException{
        AtomicFile af=new AtomicFile(f); FileOutputStream out=af.startWrite();
        try{out.write(data);af.finishWrite(out);}catch(IOException ex){af.failWrite(out);throw ex;}
    }
    static String hex(byte[] b){StringBuilder s=new StringBuilder();for(byte x:b)s.append(String.format(Locale.ROOT,"%02x",x&255));return s.toString();}
    static boolean https(String s){try{URI u=new URI(s);return "https".equalsIgnoreCase(u.getScheme())&&u.getHost()!=null&&u.getUserInfo()==null&&u.getFragment()==null&&s.length()<2048;}catch(Exception e){return false;}}
    JSONObject verifyManifest(byte[] m)throws Exception{
        if(m.length>MANIFEST_LIMIT)throw new IOException("manifest size");
        JSONObject env=new JSONObject(new String(m,StandardCharsets.UTF_8));
        byte[] payload=Base64.decode(env.getString("payload"),Base64.DEFAULT);
        byte[] signature=Base64.decode(env.getString("signature"),Base64.DEFAULT);
        Signature s=Signature.getInstance("SHA256withRSA");s.initVerify(key);s.update(payload);
        if(!s.verify(signature))throw new SecurityException("Firma no válida");
        JSONObject o=new JSONObject(new String(payload,StandardCharsets.UTF_8));
        if(!"ARCHMOBA-ROBOT".equals(o.getString("project"))||(o.getInt("abi")<1||o.getInt("abi")>ABI)||o.getLong("sequence")<1||!https(o.getString("brainUrl"))||!o.getString("sha256").matches("[0-9a-f]{64}")||o.getString("version").length()>80)throw new SecurityException("Cerebro incompatible");
        JSONArray sources=o.optJSONArray("sources");if(sources==null||sources.length()>16)throw new SecurityException("Fuentes inválidas");
        for(int i=0;i<sources.length();i++)if(!https(sources.getString(i)))throw new SecurityException("Fuente no HTTPS");
        return o;
    }
    Bundle verify(byte[] m,byte[] h)throws Exception{
        JSONObject o=verifyManifest(m);
        if(h.length==0||h.length>BRAIN_LIMIT||!hex(MessageDigest.getInstance("SHA-256").digest(h)).equals(o.getString("sha256")))throw new SecurityException("SHA-256 no coincide");
        return new Bundle(m,h,o);
    }
    byte[] download(String address,int max)throws Exception{
        if(!https(address))throw new SecurityException("HTTPS requerido");
        HttpsURLConnection c=(HttpsURLConnection)new URL(address).openConnection();c.setConnectTimeout(8000);c.setReadTimeout(10000);c.setInstanceFollowRedirects(false);c.setRequestProperty("Accept-Encoding","identity");c.setRequestProperty("User-Agent","ArchmobaRobot/1");
        try{if(c.getResponseCode()!=200)throw new IOException("HTTP "+c.getResponseCode());if(c.getContentLengthLong()>max)throw new IOException("Tamaño");return read(c.getInputStream(),max);}finally{c.disconnect();}
    }
    static boolean relayAddress(String url){try{URI u=new URI(url);return https(url)&&u.getRawQuery()==null&&u.getPath().endsWith("/package.json");}catch(Exception e){return false;}}
    Bundle fromSource(String url)throws Exception{
        if(relayAddress(url)){
            JSONObject p=new JSONObject(new String(download(url,12*1024*1024),StandardCharsets.UTF_8));
            return verify(Base64.decode(p.getString("manifest"),Base64.DEFAULT),Base64.decode(p.getString("brain"),Base64.DEFAULT));
        }
        byte[] m=download(url,MANIFEST_LIMIT);JSONObject o=verifyManifest(m);
        return verify(m,download(o.getString("brainUrl"),BRAIN_LIMIT));
    }
    String relay(){return prefs.getString("relay","");}
    synchronized void setRelay(String address)throws Exception{
        if(!address.isEmpty()&&!relayAddress(address))throw new IOException("Se requiere HTTPS y /package.json");
        prefs.edit().putString("relay",address).commit();
        if(!address.isEmpty())addSource(address);
    }
    void publishRelay(Bundle bundle)throws Exception{
        String address=relay();if(!relayAddress(address)||bundle==null)throw new IOException("Relay no autorizado");
        Bundle b=verify(bundle.manifest,bundle.html);
        byte[] bytes=new JSONObject().put("manifest",Base64.encodeToString(b.manifest,Base64.NO_WRAP)).put("brain",Base64.encodeToString(b.html,Base64.NO_WRAP)).toString().getBytes(StandardCharsets.UTF_8);
        if(bytes.length>12*1024*1024)throw new IOException("Paquete demasiado grande");
        HttpsURLConnection c=(HttpsURLConnection)new URL(address).openConnection();c.setRequestMethod("POST");c.setDoOutput(true);c.setConnectTimeout(8000);c.setReadTimeout(10000);c.setInstanceFollowRedirects(false);c.setRequestProperty("Content-Type","application/json");c.setFixedLengthStreamingMode(bytes.length);
        try{try(OutputStream out=c.getOutputStream()){out.write(bytes);}int status=c.getResponseCode();if(status!=200&&status!=201&&status!=409)throw new IOException("Relay HTTP "+status);}finally{c.disconnect();}
    }
    File slot(int n,String file){return new File(root,n+"-"+file);}
    synchronized Bundle at(int n){
        if(n<0||n>1)return null;
        try{return verify(read(new FileInputStream(slot(n,"manifest.json")),MANIFEST_LIMIT),read(new FileInputStream(slot(n,"brain.html")),BRAIN_LIMIT));}catch(Exception e){return null;}
    }
    synchronized Bundle current(){return at(prefs.getInt("active",-1));}
    synchronized Bundle start(){
        if(prefs.getBoolean("pending",false))rollback();
        Bundle b=current(); if(b==null){int n=prefs.getInt("active",-1);int other=n==0?1:0;Bundle old=at(other);if(old!=null){prefs.edit().putInt("active",other).putBoolean("pending",false).commit();b=old;}}
        return b;
    }
    synchronized boolean install(Bundle incoming,boolean manual)throws Exception{
        Bundle b=verify(incoming.manifest,incoming.html);
        long floor=prefs.getLong("highest",0);Bundle old=current();
        if(b.sequence<floor||(!manual&&b.sequence<=floor)||(old!=null&&b.sequence<=old.sequence))return false;
        if(b.sequence==floor&&!prefs.getString("highestHash","").equals(b.meta.getString("sha256")))return false;
        int prev=prefs.getInt("active",-1),next=prev==0?1:0;
        write(slot(next,"brain.html"),b.html);write(slot(next,"manifest.json"),b.manifest);
        if(at(next)==null)throw new IOException("slot inválido");
        if(!prefs.edit().putInt("active",next).putInt("previous",prev).putBoolean("pending",true).putLong("highest",Math.max(floor,b.sequence)).putString("highestHash",b.meta.getString("sha256")).commit())throw new IOException("No se pudo activar");
        learnSources(b.meta);offer(b);return true;
    }
    synchronized void healthy(long sequence){Bundle b=current();if(b!=null&&b.sequence==sequence)prefs.edit().putBoolean("pending",false).commit();}
    synchronized Bundle rollback(){
        int previous=prefs.getInt("previous",-1);Bundle b=at(previous);
        prefs.edit().putInt("active",b==null?-1:previous).putInt("previous",-1).putBoolean("pending",false).commit();
        return b;
    }
    // Public packages and signed source hints are intentionally separate from personal files.
    synchronized Bundle offered(){
        try{return verify(read(new FileInputStream(new File(root,"offer-manifest.json")),MANIFEST_LIMIT),read(new FileInputStream(new File(root,"offer-brain.html")),BRAIN_LIMIT));}
        catch(Exception e){return null;}
    }
    synchronized void offer(Bundle b)throws Exception{
        Bundle checked=verify(b.manifest,b.html);learnSources(checked.meta);Bundle prior=offered();
        if(prior!=null&&prior.sequence>=checked.sequence)return;
        write(new File(root,"offer-brain.html"),checked.html);write(new File(root,"offer-manifest.json"),checked.manifest);
        learnSources(checked.meta);
    }
    synchronized Bundle shareable(){
        Bundle b=offered(),a=current();
        if(prefs.getBoolean("pending",false))a=null;
        return b!=null&&(a==null||b.sequence>=a.sequence)?b:a;
    }
    static final String LEGACY="https://raw.githubusercontent.com/mobatfb/archmoba-dev/main/ROBOT/channel/manifest-v1.json";
    static boolean publicHint(String address){
        if(!https(address))return false;
        try{URI u=new URI(address);String h=u.getHost().toLowerCase(Locale.ROOT);
            return u.getRawQuery()==null&&(u.getPort()==-1||u.getPort()==443)&&h.matches("[a-z0-9][a-z0-9.-]*\\.[a-z]{2,63}")&&!h.endsWith(".local")&&!h.endsWith(".internal")&&!h.endsWith(".localhost")&&!h.endsWith(".lan")&&!h.endsWith(".home")&&!h.endsWith(".onion");
        }catch(Exception e){return false;}
    }
    synchronized JSONArray publicHints(){
        JSONArray a=new JSONArray();try{JSONArray saved=new JSONArray(prefs.getString("publicHints","[]"));for(int i=0;i<Math.min(16,saved.length());i++){String u=saved.optString(i);if(publicHint(u))a.put(u);}}catch(Exception ignored){}return a;
    }
    synchronized JSONArray receivedHints(){
        JSONArray a=new JSONArray();Set<String> known=new HashSet<>(sources());try{JSONArray saved=new JSONArray(prefs.getString("receivedHints","[]"));for(int i=0;i<Math.min(32,saved.length());i++){String u=saved.optString(i);if(publicHint(u)&&!known.contains(u))a.put(u);}}catch(Exception ignored){}return a;
    }
    synchronized void shareHint(String address){
        if(!publicHint(address))return;LinkedHashSet<String> values=new LinkedHashSet<>();values.add(address);JSONArray a=publicHints();for(int i=0;i<a.length();i++)values.add(a.optString(i));JSONArray next=new JSONArray();int count=0;for(String u:values)if(count++<16)next.put(u);prefs.edit().putString("publicHints",next.toString()).commit();
    }
    synchronized void receiveHints(JSONArray incoming){
        Set<String> known=new HashSet<>(sources());LinkedHashSet<String> values=new LinkedHashSet<>();for(int i=0;i<Math.min(16,incoming.length());i++){String u=incoming.optString(i);if(publicHint(u)&&!known.contains(u))values.add(u);}
        JSONArray previous=receivedHints();for(int i=0;i<previous.length();i++)values.add(previous.optString(i));JSONArray next=new JSONArray();int count=0;for(String u:values)if(count++<32)next.put(u);prefs.edit().putString("receivedHints",next.toString()).commit();
    }
    synchronized List<String> sources(){
        LinkedHashSet<String> r=new LinkedHashSet<>();try{JSONArray a=new JSONArray(prefs.getString("sources","[]"));for(int i=0;i<a.length();i++){String u=a.getString(i);if(https(u))r.add(u);}}catch(Exception ignored){}r.add(DEFAULT);if(ABI>=2)r.add(LEGACY);return new ArrayList<>(r);
    }
    synchronized void addSource(String url)throws Exception{
        if(!https(url))throw new IllegalArgumentException("Usa una URL HTTPS de manifiesto");
        LinkedHashSet<String> r=new LinkedHashSet<>();r.add(url);r.addAll(sources());JSONArray a=new JSONArray();int i=0;for(String u:r)if(i++<16)a.put(u);prefs.edit().putString("sources",a.toString()).commit();
    }
    synchronized void learnSources(JSONObject meta)throws Exception{JSONArray a=meta.getJSONArray("sources");for(int i=a.length()-1;i>=0;i--)addSource(a.getString(i));}
}
