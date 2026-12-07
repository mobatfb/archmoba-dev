package com.archmoba.robotruntime;
import java.util.Arrays;

public final class VisionAttentionTest {
    private static void require(boolean b,String message){if(!b)throw new AssertionError(message);}
    private static byte[] uniform(int n){byte[] a=new byte[VisionAttention.SIDE*VisionAttention.SIDE];Arrays.fill(a,(byte)n);return a;}
    private static byte[] pattern(int flip,int offset){
        byte[] a=new byte[VisionAttention.SIDE*VisionAttention.SIDE];
        for(int i=0;i<a.length;i++)a[i]=(byte)((((i+i/VisionAttention.SIDE+flip)&1)==0?60:160)+offset);return a;
    }
    public static void main(String[] args){
        VisionAttention p=new VisionAttention();
        p.reset(0);require(!p.observe(uniform(0),0).switchNow,"dark initial");
        require(!p.observe(uniform(0),11999).switchNow,"minimum dwell");
        require(p.observe(uniform(0),12000).switchNow,"darkness triggers exploration");
        p.reset(20000);p.observe(pattern(0,0),20000);
        require(p.observe(pattern(0,20),25000).motion<.001,"exposure changes ignored");
        require(p.observe(pattern(0,20),32000).switchNow,"static scene triggers exploration");
        p.reset(40000);p.observe(pattern(0,0),40000);
        for(int i=1;i<=14;i++){VisionAttention.Result r=p.observe(pattern(i%2,0),40000+i*2000);require(r.motion>.1,"movement observed");require(!r.switchNow,"active scene kept");}
        require(p.observe(pattern(1,0),85000).switchNow,"periodic exploration even if active");
        p.reset(90000);require(!p.observe(pattern(0,0),90000).switchNow,"new camera reset");
        require(p.observe(pattern(0,0),102000).switchNow,"new camera has independent dwell");
        p.clear();System.out.println("Vision attention tests OK");
    }
}
