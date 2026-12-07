package com.archmoba.robotruntime;

/** Lightweight local attention policy, not object recognition. No image history beyond one tiny grid. */
final class VisionAttention {
    static final int SIDE=12;
    static final long MIN_DWELL=12000,IDLE=9000,MAX_DWELL=45000;
    private byte[] previous;
    private double previousMean;
    private long started,lastInteresting;
    private long minDwell=MIN_DWELL,idle=IDLE,maxDwell=MAX_DWELL;private double motionThreshold=.038;
    void configure(long min,long quiet,long max,double motion){minDwell=min;idle=quiet;maxDwell=max;motionThreshold=motion;}
    static final class Result {
        final double brightness,contrast,motion;
        final boolean switchNow;
        final String reason;
        Result(double b,double c,double m,boolean s,String r){brightness=b;contrast=c;motion=m;switchNow=s;reason=r;}
    }
    void reset(long now){clear();started=lastInteresting=now;}
    void clear(){previous=null;previousMean=0;}
    Result observe(byte[] luma,long now){
        if(luma==null||luma.length!=SIDE*SIDE)throw new IllegalArgumentException("Invalid luma grid");
        double mean=0;for(byte v:luma)mean+=v&255;mean/=luma.length;
        double variance=0,motion=0;
        for(int i=0;i<luma.length;i++){
            double v=(luma[i]&255)-mean;variance+=v*v;
            if(previous!=null)motion+=Math.abs(v-((previous[i]&255)-previousMean));
        }
        double brightness=mean/255,contrast=Math.sqrt(variance/luma.length)/255;
        motion=motion/(luma.length*255);
        boolean useful=brightness>.055&&brightness<.96&&contrast>.035;
        if(useful&&(previous==null||motion>motionThreshold))lastInteresting=now;
        previous=luma.clone();previousMean=mean;
        long dwell=now-started;
        boolean due=dwell>=maxDwell,quiet=dwell>=minDwell&&now-lastInteresting>=idle;
        boolean change=due||quiet;
        return new Result(brightness,contrast,motion,change,due?"exploración periódica":quiet?(!useful?"poca luz o imagen uniforme":"sin cambios relevantes"):"observando");
    }
}
