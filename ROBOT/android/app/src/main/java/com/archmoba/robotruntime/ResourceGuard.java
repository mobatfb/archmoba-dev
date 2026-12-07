package com.archmoba.robotruntime;
import android.app.ActivityManager;
import android.content.*;
import android.os.*;
import org.json.*;
final class ResourceGuard{
    private final Context c;private long checked=0;private boolean blocked=false;private JSONObject snapshot=new JSONObject();
    ResourceGuard(Context c){this.c=c;}
    synchronized boolean allowHeavy(){
        long now=SystemClock.elapsedRealtime();if(now-checked<3000&&checked!=0)return !blocked;checked=now;
        ActivityManager.MemoryInfo mem=new ActivityManager.MemoryInfo();ActivityManager am=c.getSystemService(ActivityManager.class);if(am!=null)am.getMemoryInfo(mem);
        Runtime r=Runtime.getRuntime();long heap=r.totalMemory()-r.freeMemory(),max=r.maxMemory(),free=c.getFilesDir().getUsableSpace();int thermal=0;PowerManager pm=c.getSystemService(PowerManager.class);if(Build.VERSION.SDK_INT>=29&&pm!=null)thermal=pm.getCurrentThermalStatus();
        blocked=RuntimeBudget.heavyBlocked(blocked,CompanionEnergy.low(c),mem.lowMemory,heap,max,free,thermal);
        try{snapshot=new JSONObject().put("heapBytes",heap).put("heapMaxBytes",max).put("ramAvailable",mem.availMem).put("storageAvailable",free).put("thermal",thermal).put("cpuCores",r.availableProcessors()).put("heavyAllowed",!blocked);}catch(Exception ignored){}
        return !blocked;
    }
    synchronized JSONObject status(){allowHeavy();return snapshot;}
}
