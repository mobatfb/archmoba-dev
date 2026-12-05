package com.archmoba.robotruntime;

import android.content.*;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Icon;
import android.os.SystemClock;
import android.util.Base64;
import org.json.JSONObject;
import java.io.*;
import java.security.MessageDigest;
import java.util.Collections;

/** Generic launcher bridge. Only the signed brain supplies the rendered icon.
 * The owner's identity is read from PersonalStore; no arbitrary target intents. */
final class ShortcutPublisher {
    private static final String ID="robot-face";
    private static final int MAX_PNG=256*1024;
    private final Context context;
    private final ShortcutManager manager;
    private final SharedPreferences preferences;
    private final File image;
    private long lastAttempt;
    ShortcutPublisher(Context c) {
        context=c.getApplicationContext();
        manager=context.getSystemService(ShortcutManager.class);
        preferences=context.getSharedPreferences("launcher-face",Context.MODE_PRIVATE);
        image=new File(context.getFilesDir(),"launcher-face.png");
    }
    private static JSONObject result(boolean ok,String error,boolean pinned) {
        JSONObject o=new JSONObject();try{o.put("ok",ok).put("error",error).put("pinned",pinned);}catch(Exception ignored){}return o;
    }
    private boolean pinned(){
        if(manager==null)return false;
        for(ShortcutInfo s:manager.getPinnedShortcuts())if(ID.equals(s.getId()))return true;
        return false;
    }
    private boolean dynamic(){
        for(ShortcutInfo s:manager.getDynamicShortcuts())if(ID.equals(s.getId()))return true;
        return false;
    }
    private String label(String name){String n=name==null?"":name.trim();if(n.isEmpty())n="ROBOT";return n.length()>40?n.substring(0,40):n;}
    private ShortcutInfo shortcut(String name,Bitmap bitmap){
        Intent intent=new Intent(context,MainActivity.class).setAction(Intent.ACTION_VIEW).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return new ShortcutInfo.Builder(context,ID).setShortLabel(label(name)).setLongLabel(label(name)).setIntent(intent)
            .setIcon(Icon.createWithBitmap(bitmap)).build();
    }
    private Bitmap bitmap(byte[] bytes)throws IOException{
        if(bytes.length<8||bytes.length>MAX_PNG||bytes[0]!=(byte)137||bytes[1]!=80||bytes[2]!=78||bytes[3]!=71)throw new IOException("Formato PNG inválido");
        BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,bounds);
        if(bounds.outWidth!=256||bounds.outHeight!=256)throw new IOException("Dimensión de icono inválida");
        Bitmap b=BitmapFactory.decodeByteArray(bytes,0,bytes.length);if(b==null)throw new IOException("Imagen inválida");return b;
    }
    synchronized JSONObject publish(String name,String encoded){
        if(encoded==null||encoded.length()>350000)return result(false,"Icono demasiado grande",false);
        try{
            byte[] png=Base64.decode(encoded,Base64.DEFAULT);
            Bitmap b=bitmap(png);String hash=ReleaseStore.hex(MessageDigest.getInstance("SHA-256").digest(png))+":"+label(name);
            // The overlay must receive the generated face even if the launcher rejects shortcuts.
            if(!hash.equals(preferences.getString("faceRevision",""))||!image.isFile()){
                ReleaseStore.write(image,png);preferences.edit().putString("name",label(name)).putString("faceRevision",hash).apply();
            }
            if(manager==null)return result(true,"Rostro local sincronizado; launcher sin soporte",false);
            if(hash.equals(preferences.getString("applied",""))&&image.isFile()&&(dynamic()||pinned()))return result(true,"",pinned());
            long now=SystemClock.elapsedRealtime();if(lastAttempt>0&&now-lastAttempt<5000)return result(false,"Sincronización limitada; se reintentará",pinned());
            lastAttempt=now;
            ShortcutInfo shortcut=shortcut(name,b);
            boolean ok=dynamic()?manager.updateShortcuts(Collections.singletonList(shortcut)):manager.addDynamicShortcuts(Collections.singletonList(shortcut));
            if(ok)preferences.edit().putString("applied",hash).apply();
            return result(ok,ok?"":"Android limitó la frecuencia; se reintentará",pinned());
        }catch(Exception e){return result(false,"No se pudo sincronizar el icono: "+e.getClass().getSimpleName(),false);}
    }
    synchronized String pin(){
        if(manager==null||!manager.isRequestPinShortcutSupported())return "Este launcher no admite fijar accesos directos.";
        try{
            if(pinned())return "El acceso directo ya está instalado.";
            if(!image.isFile())return "Todavía no hay un rostro generado.";
            Bitmap b=bitmap(ReleaseStore.read(new FileInputStream(image),MAX_PNG));
            boolean asked=manager.requestPinShortcut(shortcut(preferences.getString("name","ROBOT"),b),null);
            return asked?"Confirma Añadir en la pantalla de inicio de Android.":"Android no aceptó la solicitud.";
        }catch(Exception e){return "No se pudo solicitar el acceso directo: "+e.getClass().getSimpleName();}
    }
}
