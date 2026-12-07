package com.archmoba.robotruntime;

import android.content.*;
import android.os.SystemClock;

/** Shared, cached low-battery guard with hysteresis. No sensor calls for each frame. */
final class CompanionEnergy {
    private static long next=0;private static boolean blocked=false;private static int percent=-1;
    static synchronized int percent(Context c){low(c);return percent;}
    static synchronized boolean low(Context c){
        long now=SystemClock.elapsedRealtime();if(now<next)return blocked;next=now+5000;
        try{
            Intent i=c.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));if(i==null)return blocked;
            int level=i.getIntExtra("level",-1),scale=i.getIntExtra("scale",100),status=i.getIntExtra("status",-1),temp=i.getIntExtra("temperature",0);
            int pct=level<0||scale<=0?100:level*100/scale;
            boolean charging=status==2||status==5;
            percent=level<0||scale<=0?-1:pct;blocked=RuntimeBudget.energyBlocked(blocked,pct,temp,charging);
        }catch(RuntimeException ignored){}return blocked;
    }
}
