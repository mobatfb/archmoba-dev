package com.archmoba.robotruntime;
/** Limits shared by the native inference bridge and host-independent tests. */
final class TensorContract {
    static final int MAX_INPUT=262144,MAX_OUTPUT=8192,MAX_FEATURES=4096;
    static int count(long[] shape,int limit){
        if(shape==null||shape.length==0||shape.length>4||limit<=0)return -1;
        long size=1;
        for(long d:shape){if(d<1||d>16384||size>limit/d)return -1;size*=d;}
        return (int)size;
    }
    static boolean matches(long[] declared,long[] actual){
        if(declared==null||actual==null||declared.length!=actual.length)return false;
        for(int i=0;i<actual.length;i++){if(actual[i]<1||declared[i]>=0&&declared[i]!=actual[i])return false;}
        return true;
    }
    static int[] rgb(long[] shape,boolean nhwc){
        if(count(shape,MAX_INPUT)<0||shape.length!=4||shape[0]!=1||shape[nhwc?3:1]!=3)return null;
        long h=shape[nhwc?1:2],w=shape[nhwc?2:3];
        return w>=8&&w<=256&&h>=8&&h<=256?new int[]{(int)w,(int)h}:null;
    }
}
