package com.archmoba.robotruntime;
import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.location.*;
import android.os.*;
import org.json.*;

/** GPS/network provider, only while the activity is visible. No background location request. */
final class PositionEngine implements LocationListener {
    private final Context c;private final LocationManager manager;
    private volatile Location last;
    private volatile boolean running=false;private volatile boolean precise=false;
    PositionEngine(Context c){this.c=c;manager=c.getSystemService(LocationManager.class);}
    private boolean fine(){return c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;}
    private boolean coarse(){return c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED;}
    void sync(boolean active){
        if(manager==null)return;
        if(!active||!coarse()){if(running){try{manager.removeUpdates(this);}catch(Exception ignored){}running=false;}last=null;return;}
        if(running&&precise==fine())return;if(running){try{manager.removeUpdates(this);}catch(Exception ignored){}last=null;}running=true;precise=fine();
        for(String provider:new String[]{LocationManager.NETWORK_PROVIDER,LocationManager.GPS_PROVIDER}){
            if(LocationManager.GPS_PROVIDER.equals(provider)&&!fine())continue;
            try{manager.requestLocationUpdates(provider,20000,15,this,Looper.getMainLooper());Location l=manager.getLastKnownLocation(provider);if(l!=null)onLocationChanged(l);}catch(Exception ignored){}
        }
    }
    @Override public void onLocationChanged(Location l){if(!running||!coarse()||l==null)return;Location old=last;if(old==null||l.getElapsedRealtimeNanos()>=old.getElapsedRealtimeNanos())last=new Location(l);}
    @Override public void onProviderEnabled(String p){}
    @Override public void onProviderDisabled(String p){}
    @Override public void onStatusChanged(String p,int s,Bundle e){}
    JSONObject snapshot(){JSONObject j=new JSONObject();try{
        Location l=last;long age=l==null?Long.MAX_VALUE:Math.max(0,(SystemClock.elapsedRealtimeNanos()-l.getElapsedRealtimeNanos())/1000000L);
        if(!running||!coarse()||age>300000||l==null||precise!=fine())return j.put("ok",false).put("error","Sin ubicación reciente o permiso");
        j.put("ok",true).put("latitude",l.getLatitude()).put("longitude",l.getLongitude()).put("accuracyMeters",l.getAccuracy()).put("ageMs",age).put("approximate",!fine()).put("provider",l.getProvider());
        if(fine()&&l.hasAltitude())j.put("altitudeMeters",l.getAltitude());if(fine()&&l.hasSpeed())j.put("speedMps",l.getSpeed());if(fine()&&l.hasBearing())j.put("bearing",l.getBearing());
    }catch(Exception ignored){}return j;}
}
