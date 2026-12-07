package com.archmoba.robotruntime;

/** Detects acoustic activity, not words, from short PCM windows. */
final class SoundAttention {
    private double floor=.004;private int active=0;
    static final class Result {
        final float level;final boolean trigger;
        Result(float level,boolean trigger){this.level=level;this.trigger=trigger;}
    }
    void reset(){floor=.004;active=0;}
    Result observe(short[] pcm,int length){
        if(pcm==null||length<=0||length>pcm.length)return new Result(0,false);
        double square=0,mean=0;for(int i=0;i<length;i++)mean+=pcm[i];mean/=length;
        for(int i=0;i<length;i++){double v=(pcm[i]-mean)/32768.;square+=v*v;}
        double rms=Math.sqrt(square/length);
        double threshold=Math.max(.012,Math.min(.11,floor*3.5+.006));
        if(rms>threshold)active=Math.min(4,active+1);else{active=0;floor=.94*floor+.06*rms;}
        return new Result((float)Math.min(1,rms*8),active>=2);
    }
}
