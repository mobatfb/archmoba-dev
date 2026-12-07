package com.archmoba.robotruntime;
/** Pure limits for native runtime. No Android or network dependency. */
final class RuntimeBudget {
    static final long MIN_FREE=64L*1024*1024;
    static final int TICK_ACTIVE=3000,TICK_IDLE=6000,TICK_PRESSURE=12000;
    static boolean energyBlocked(boolean previous,int pct,int temperature,boolean charging){
        if(temperature>=450||(!charging&&pct<=15))return true;
        if(temperature<420&&(charging||pct>=20))return false;
        return previous;
    }
    static boolean heavyBlocked(boolean previous,boolean energy,boolean lowMemory,long heap,long max,long free,int thermal){
        if(energy||lowMemory||max<=0||heap>=max*.80||free<MIN_FREE||thermal>=4)return true;
        if(previous)return heap>=max*.65||free<MIN_FREE+16L*1024*1024||thermal>=3;
        return false;
    }
    static int interval(boolean alive,boolean heavy,boolean foreground,boolean recentActivity,boolean tasksPending){
        if(!alive||!heavy)return TICK_PRESSURE;
        if(foreground||recentActivity||tasksPending)return TICK_ACTIVE;
        return TICK_IDLE;
    }
    static boolean recent(long now,long sample,long ttl){return sample>0&&now>=sample&&now-sample<=ttl;}
    static long failureDelay(int failures){return Math.min(1800000L,60000L*(1L<<Math.max(0,Math.min(5,failures-1))));}
}
