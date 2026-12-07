package com.archmoba.robotruntime;
public final class SoundAttentionTest {
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    static short[] signal(int n,int amp,int offset){short[] a=new short[n];for(int i=0;i<n;i++)a[i]=(short)(offset+(i%2==0?amp:-amp));return a;}
    public static void main(String[] args){
        SoundAttention a=new SoundAttention();
        for(int i=0;i<15;i++)check(!a.observe(signal(1600,20,0),1600).trigger,"silence");
        check(!a.observe(signal(1600,0,5000),1600).trigger,"DC offset");
        check(!a.observe(signal(1600,4000,0),1600).trigger,"one window");
        SoundAttention.Result r=a.observe(signal(1600,4000,0),1600);
        check(r.trigger&&r.level>.5,"sustained sound");
        check(!a.observe(signal(1600,0,0),1600).trigger,"quiet reset");
        a.reset();check(!a.observe(signal(1600,4000,0),1600).trigger,"new session reset");
        check(!a.observe(null,0).trigger,"invalid input");
        System.out.println("Sound attention tests OK");
    }
}
