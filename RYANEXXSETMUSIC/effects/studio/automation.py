"""Slow gain automation and section-aware adaptive master leveling."""
import tempfile
from pathlib import Path
import numpy as np
from engine.pcm import decode_raw,encode_raw,levels,write_gain
def apply(source,dest,rate,role="vocal",amount=.35,sections=()):
    with tempfile.TemporaryDirectory(prefix="rxx-auto-fx-") as d:
        d=Path(d);x=decode_raw(source,d/"in.raw",rate,2)
        block=max(1,int(rate*.10));r=levels(x,block)
        # Use robust active-window reference; never boost silence.
        active=r[r>max(.001,np.percentile(r,85)*.18)]
        center=float(np.median(active)) if len(active) else 0.
        gains=[];state=0.
        for i,value in enumerate(r):
            if value>max(.002,center*.28):
                a=r[max(0,i-10):min(len(r),i+11)]
                a=a[a>max(.002,center*.28)]
                wanted=float(np.clip(20*np.log10(max(center,1e-9)/max(float(np.median(a)),1e-9)),-2.,1.2))*amount
                state=.88*state+.12*wanted
            else:state=min(0.,state)*.8
            gains.append(10**(state/20))
        write_gain(x,d/"out.raw",block,gains);del x;encode_raw(d/"out.raw",dest,rate,2)
    return {"method":"slow bounded active-level automation","role":role,"amount":amount,
            "min_gain_db":float(20*np.log10(min(gains))),"max_gain_db":float(20*np.log10(max(gains))),
            "silence_boost":False}
