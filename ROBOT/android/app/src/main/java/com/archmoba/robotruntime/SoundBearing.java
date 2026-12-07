package com.archmoba.robotruntime;

/** Estimates a side only for a verified front/back microphone pair. Scores are heuristic, not probabilities. */
final class SoundBearing {
    static final int UNKNOWN=0,FRONT=1,REAR=2;
    static String label(int side){return side==FRONT?"front":side==REAR?"rear":"unknown";}
    static final class Result{
        static final Result UNKNOWN=new Result(SoundBearing.UNKNOWN,0);
        final int side;final float confidence;
        Result(int side,float confidence){this.side=side;this.confidence=confidence;}
    }
    static Result estimate(short[] pcm,int frames,int front,double maxLag,double gainDifference){
        if(pcm==null||frames<256||frames>pcm.length/2||(front!=0&&front!=1))return Result.UNKNOWN;
        int rear=1-front;
        double sf=0,sr=0,mf=0,mr=0;
        for(int i=0;i<frames;i++){mf+=pcm[2*i+front];mr+=pcm[2*i+rear];}
        mf/=frames;mr/=frames;
        for(int i=0;i<frames;i++){double a=pcm[2*i+front]-mf,b=pcm[2*i+rear]-mr;sf+=a*a;sr+=b*b;}
        if(Math.max(sf,sr)/frames<40000)return Result.UNKNOWN;
        Result delay=Result.UNKNOWN,energy=Result.UNKNOWN;
        if(maxLag>=1.15&&maxLag<=32&&Math.min(sf,sr)/frames>4000){
            int limit=(int)Math.ceil(maxLag);double best=-2,second=-2;int at=0;
            double[] scores=new double[2*limit+1];
            for(int lag=-limit;lag<=limit;lag++){
                double ab=0,aa=0,bb=0;int start=Math.max(1,1-lag),end=Math.min(frames,frames-lag);
                for(int i=start;i<end;i++){
                    double a=pcm[2*i+front]-pcm[2*(i-1)+front],b=pcm[2*(i+lag)+rear]-pcm[2*(i+lag-1)+rear];
                    ab+=a*b;aa+=a*a;bb+=b*b;
                }
                double score=aa>0&&bb>0?ab/Math.sqrt(aa*bb):0;scores[lag+limit]=score;
                if(score>best){best=score;at=lag;}
            }
            for(int lag=-limit;lag<=limit;lag++)if(lag!=at)second=Math.max(second,scores[lag+limit]);
            if(at!=0&&best>.60&&best-second>.055&&Math.abs(at)<=maxLag+.55)
                delay=new Result(at>0?FRONT:REAR,(float)Math.min(.95,.55+(best-second)*.45));
        }
        if(Double.isFinite(gainDifference)&&sf>0&&sr>0){
            double db=10*Math.log10(sf/sr)-gainDifference;
            if(Math.abs(db)>=7)energy=new Result(db>0?FRONT:REAR,(float)Math.min(.88,.52+(Math.abs(db)-7)*.025));
        }
        if(delay.side!=UNKNOWN&&energy.side!=UNKNOWN&&delay.side!=energy.side)return Result.UNKNOWN;
        if(delay.side!=UNKNOWN)return delay;
        return energy;
    }
    static final class Stability{
        private int side=UNKNOWN,count=0;
        void reset(){side=UNKNOWN;count=0;}
        Result accept(Result r){
            if(r.side==UNKNOWN){reset();return r;}
            if(r.side!=side){side=r.side;count=1;}else count=Math.min(4,count+1);
            return count>=2?r:Result.UNKNOWN;
        }
    }
}
