package com.archmoba.robotruntime;

/** Bridges audio events to visual attention without claiming a side for mono/ambiguous input. */
final class CrossSenseAttention {
    static final class Decision{
        final boolean engage;final int target;final String reason;
        Decision(boolean engage,int target,String reason){this.engage=engage;this.target=target;this.reason=reason;}
    }
    private long lastSound=Long.MIN_VALUE,lastAction=Long.MIN_VALUE,holdUntil=0;
    private boolean explored=false;
    private int lastSide=SoundBearing.UNKNOWN;
    void reset(){lastSound=lastAction=Long.MIN_VALUE;holdUntil=0;explored=false;lastSide=SoundBearing.UNKNOWN;}
    void quiet(long now){if(lastSound!=Long.MIN_VALUE&&now-lastSound>=1800){explored=false;lastSide=SoundBearing.UNKNOWN;}}
    boolean holding(long now){return now<holdUntil;}
    Decision sound(long now,int side,float confidence,float level,int current,boolean active,long activeSince,double motion,boolean both){
        quiet(now);lastSound=now;
        if(level<.13f||!active)return new Decision(false,current,"");
        if(lastAction!=Long.MIN_VALUE&&now-lastAction<3500)return new Decision(false,current,"");
        boolean known=(side==SoundBearing.FRONT||side==SoundBearing.REAR)&&confidence>=.52f;
        if(known){
            if(side==lastSide&&explored)return new Decision(false,current,"");
            lastSide=side;explored=true;lastAction=now;holdUntil=now+8500;
            return new Decision(true,both?side:current,side==SoundBearing.FRONT?"curiosidad · sonido probablemente frontal":"curiosidad · sonido probablemente trasero");
        }
        if(explored||now-activeSince<1800)return new Decision(false,current,"");
        explored=true;lastAction=now;holdUntil=now+8500;
        return new Decision(true,both&&motion<.035?(current==SoundBearing.FRONT?SoundBearing.REAR:SoundBearing.FRONT):current,"curiosidad · exploración sin dirección confirmada");
    }
}
