package com.archmoba.robotruntime;

import android.content.*;
import android.graphics.BitmapFactory;
import android.util.Base64;
import java.io.File;
import java.security.MessageDigest;

/** The overlay mirrors the brain's last reported state; the launcher icon is independent. */
final class BrainFaceState {
    static final String KEY="brainFaceState",REST_REV="restFaceRevision";
    static final String AWAKE="awake",REST="rest",PAUSED="paused",UNKNOWN="unknown";
    static final String REST_FILE="rest-face.png";
    static String read(SharedPreferences p){return p.getString(KEY,UNKNOWN);}
    static boolean resting(String state){return REST.equals(state);}
    static boolean voiceBlocked(String state){return REST.equals(state)||PAUSED.equals(state);}
    static synchronized boolean publish(Context c,String state,String encoded){
        if(!AWAKE.equals(state)&&!REST.equals(state)&&!PAUSED.equals(state)&&!UNKNOWN.equals(state))return false;
        SharedPreferences p=c.getSharedPreferences("launcher-face",Context.MODE_PRIVATE);
        SharedPreferences.Editor edit=p.edit().putString(KEY,state);
        if(REST.equals(state)){
            String revision="";
            try{
                if(encoded!=null&&!encoded.isEmpty()&&encoded.length()<=350000){
                    byte[] png=Base64.decode(encoded,Base64.DEFAULT);
                    if(png.length>=8&&png.length<=256*1024&&png[0]==(byte)137&&png[1]==80&&png[2]==78&&png[3]==71){
                        BitmapFactory.Options b=new BitmapFactory.Options();b.inJustDecodeBounds=true;
                        BitmapFactory.decodeByteArray(png,0,png.length,b);
                        if(b.outWidth==256&&b.outHeight==256){
                            String hash=ReleaseStore.hex(MessageDigest.getInstance("SHA-256").digest(png));
                            File target=new File(c.getFilesDir(),REST_FILE);
                            if(!hash.equals(p.getString(REST_REV,""))||!target.isFile())ReleaseStore.write(target,png);
                            revision=hash;
                        }
                    }
                }
            }catch(Exception ignored){}
            // Never reuse stale sleeping art if the current render was unavailable.
            edit.putString(REST_REV,revision);
        }
        edit.apply();return true;
    }
}
