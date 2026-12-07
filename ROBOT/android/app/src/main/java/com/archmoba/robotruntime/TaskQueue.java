package com.archmoba.robotruntime;
import android.content.*;
import org.json.*;
import java.util.*;

/** Persistent bounded deferred local actions, evaluated by active runtime (not exact alarms). */
final class TaskQueue {
    private final SharedPreferences prefs;private JSONArray cached;
    private static final int MAX=64;
    TaskQueue(Context c){prefs=c.getSharedPreferences("body-tasks",Context.MODE_PRIVATE);}
    private JSONArray load(){if(cached==null)try{cached=new JSONArray(prefs.getString("queue","[]"));}catch(Exception e){cached=new JSONArray();}return cached;}
    private void save(JSONArray a){if(!prefs.edit().putString("queue",a.toString()).commit())throw new IllegalStateException("No se pudo persistir la tarea");cached=a;}
    synchronized boolean add(String id,long delay,String action,String arg)throws Exception{
        if(!id.matches("[a-zA-Z0-9_-]{1,48}")||delay<5000||delay>604800000L||!Arrays.asList("speak","notify","curious","vibrate").contains(action)||arg.length()>160)return false;
        JSONArray old=load(),next=new JSONArray();for(int i=0;i<old.length();i++){JSONObject t=old.getJSONObject(i);if(!id.equals(t.optString("id")))next.put(t);}
        if(next.length()>=MAX)return false;next.put(new JSONObject().put("id",id).put("due",System.currentTimeMillis()+delay).put("action",action).put("arg",arg));save(next);return true;
    }
    synchronized JSONArray due(){
        JSONArray old=load(),next=new JSONArray(),due=new JSONArray();long now=System.currentTimeMillis();for(int i=0;i<old.length();i++){JSONObject t=old.optJSONObject(i);if(t==null)continue;long time=t.optLong("due");
            if(time<=now&&due.length()<2){if(now-time<=3600000L)due.put(t);}else next.put(t);}
        if(next.length()!=old.length()){try{save(next);}catch(RuntimeException e){return new JSONArray();}}return due;
    }
    synchronized int count(){return load().length();}
    synchronized void clear(){save(new JSONArray());}
}
