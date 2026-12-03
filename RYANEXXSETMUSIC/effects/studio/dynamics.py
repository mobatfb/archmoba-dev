"""Vocal rider, conservative breath attenuation and dynamic stereo/phase control."""
import math,tempfile
from pathlib import Path
import numpy as np
from engine.pcm import decode_raw,encode_raw,levels,write_gain
def vocal_rider(source,dest,rate,amount=.5,breath=.3):
    with tempfile.TemporaryDirectory(prefix="rxx-rider-") as d:
        d=Path(d);x=decode_raw(source,d/"in.raw",rate,2)
        block=max(1,int(rate*.05));r=levels(x,block);active=r[r>max(.002,np.percentile(r,85)*.14)]
        center=float(np.median(active)) if len(active) else .03
        gate=max(.0015,center*.13);g=[];state=0.;breaths=0
        for j,i in enumerate(range(0,len(x),block)):
            a=np.asarray(x[i:i+block],dtype=np.float64).mean(axis=1)
            energy=float(np.mean(a*a));hf=float(np.mean(np.diff(a)**2))/max(energy,1e-12) if len(a)>1 else 0.
            wanted=float(np.clip(20*np.log10(center/max(r[j],1e-7)),-5,4))*amount if r[j]>gate else 0.
            if gate<r[j]<center*.52 and hf>.55:
                wanted-=min(3,breath*4);breaths+=1
            state=.72*state+.28*wanted
            if r[j]<=gate:state=min(state,0.)
            g.append(10**(state/20))
        write_gain(x,d/"out.raw",block,g);del x;encode_raw(d/"out.raw",dest,rate,2)
    return {"gain_min_db":20*math.log10(min(g)),"gain_max_db":20*math.log10(max(g)),
            "breath_like_blocks":breaths,"amount":amount,"breath_amount":breath}

def stereo_control(source,dest,rate,amount=.45):
    with tempfile.TemporaryDirectory(prefix="rxx-stereo-") as d:
        d=Path(d);x=decode_raw(source,d/"in.raw",rate,2)
        block=int(rate*.1);last=1.;minimum=1.;total=0
        with (d/"out.raw").open("wb") as f:
            for i in range(0,len(x),block):
                a=np.asarray(x[i:i+block]);mid=(a[:,0]+a[:,1])*.5;side=(a[:,0]-a[:,1])*.5
                em=float(np.mean(mid*mid));es=float(np.mean(side*side))
                if em<1e-10 and es>1e-6:
                    # For near anti-phase only, narrow does not reconstruct lost mono content.
                    want=max(.35,1-.65*amount)
                else:
                    want=1-amount*min(.65,max(0,es/max(em,1e-10)-.65)*.45)
                smooth=.55*last+.45*want
                g=np.linspace(last,smooth,len(a));s=side*g
                np.column_stack((mid+s,mid-s)).astype("<f4").tofile(f)
                if smooth<.98:total+=1
                last=smooth;minimum=min(minimum,smooth)
        del x;encode_raw(d/"out.raw",dest,rate,2)
    return {"method":"dynamic M/S side attenuation","min_side_gain":minimum,"adjusted_blocks":total,
            "limitation":"Cannot restore missing mono content or arbitrary phase offsets"}

def glue(ratio=1.45):
    return f"acompressor=threshold=0.18:ratio={ratio:.3f}:attack=30:release=180:knee=2.8:makeup=1"
