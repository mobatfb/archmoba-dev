package com.archmoba.robotruntime;

/** Relative screen position, following the Colibri dock approach. */
final class FloatingPosition {
    static int clamp(int n,int lo,int hi){return Math.max(lo,Math.min(Math.max(lo,hi),n));}
    static int pixel(float fraction,int max){float f=Float.isFinite(fraction)?Math.max(0f,Math.min(1f,fraction)):.5f;return Math.round(f*Math.max(0,max));}
    static float fraction(int pixel,int max){return max<=0?0f:clamp(pixel,0,max)/(float)max;}
    static boolean moved(float dx,float dy,int slop){return dx*dx+dy*dy>=slop*(float)slop;}
    private FloatingPosition(){}
}
