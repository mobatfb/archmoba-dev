package com.archmoba.robotruntime;
import java.util.Random;
public final class CrossSenseAttentionTest{
    static void check(boolean v,String s){if(!v)throw new AssertionError(s);}
    static short[] pair(int lag){
        Random r=new Random(12);short[] src=new short[4096];for(int i=0;i<src.length;i++)src[i]=(short)(r.nextInt(12001)-6000);
        short[] out=new short[6000];for(int i=0;i<3000;i++){out[2*i]=src[i+10];out[2*i+1]=src[i+10-lag];}return out;
    }
    public static void main(String[] args){
        check(SoundBearing.estimate(pair(2),3000,0,3,Double.NaN).side==SoundBearing.FRONT,"front arrival first");
        check(SoundBearing.estimate(pair(-2),3000,0,3,Double.NaN).side==SoundBearing.REAR,"rear arrival first");
        check(SoundBearing.estimate(pair(0),3000,0,3,Double.NaN).side==SoundBearing.UNKNOWN,"identical channels ambiguous");
        check(SoundBearing.estimate(pair(2),3000,0,0,Double.NaN).side==SoundBearing.UNKNOWN,"no geometry unknown");
        SoundBearing.Stability s=new SoundBearing.Stability();SoundBearing.Result f=new SoundBearing.Result(SoundBearing.FRONT,.8f);
        check(s.accept(f).side==0&&s.accept(f).side==1,"two consistent estimates");
        CrossSenseAttention c=new CrossSenseAttention();
        check(c.sound(3000,1,.8f,.5f,2,true,1000,0,true).target==1,"look toward front");
        check(c.holding(4000),"hold for exploration");
        check(!c.sound(3100,2,.9f,.5f,1,true,3000,0,true).engage,"cooldown");
        c.reset();
        CrossSenseAttention.Decision d=c.sound(3000,0,0,.5f,2,true,1000,0,true);
        check(d.engage&&d.target==1&&d.reason.contains("sin dirección"),"unknown visual exploration");
        for(long now=4000;now<=7000;now+=1000)check(!c.sound(now,0,0,.5f,1,true,3000,0,true).engage,"no repetitive switching");
        c.quiet(9000);check(c.sound(9500,0,0,.5f,1,true,3000,.15,true).target==1,"visual activity retains current camera");
        System.out.println("Cross-sense attention tests OK");
    }
}
