"""Bounded-memory signal diagnostics, tempo, chroma and melodic confidence."""
import math
from pathlib import Path
import tempfile
import numpy as np
from engine.pcm import decode_raw,levels
from engine.analyzer import loudness
from engine.ffmpeg import probe
from effects.pro.pitch_correction import estimate,NOTES

def db(a):
    return float(20*np.log10(max(float(a),1e-12)))

def rhythm(onset,hop=.02):
    y=np.asarray(onset,dtype=float)
    if len(y)<150 or y.max()<=1e-8:return {"bpm":None,"confidence":0.,"phase_seconds":None}
    y=np.maximum(0,y-np.median(y));y-=y.mean()
    z=np.correlate(y[:min(len(y),6000)],y[:min(len(y),6000)],"full")
    z=z[len(z)//2:];z=z/max(z[0],1e-12)
    lo,hi=round(60/(180*hop)),round(60/(65*hop))
    if len(z)<=hi:return {"bpm":None,"confidence":0.,"phase_seconds":None}
    lags=np.arange(lo,hi+1)
    scores=z[lags]+.35*z[np.minimum(2*lags,len(z)-1)]
    scores+=.02*np.exp(-((60/(lags*hop)-105)/35)**2)
    lag=int(lags[np.argmax(scores)])
    conf=float(np.clip(z[lag],0,1))
    if conf<.09:return {"bpm":None,"confidence":conf,"phase_seconds":None}
    period=lag*hop
    t=np.arange(len(onset))*hop
    weights=np.maximum(0,onset-np.median(onset))
    vec=np.sum(weights*np.exp(2j*np.pi*t/period))
    phase=float((np.angle(vec)%(2*np.pi))*period/(2*np.pi))
    return {"bpm":round(60/period,2),"confidence":round(conf,3),"phase_seconds":round(phase,4)}

MAJ=np.array([6.35,2.23,3.48,2.33,4.38,4.09,2.52,5.19,2.39,3.66,2.29,2.88])
MIN=np.array([6.33,2.68,3.52,5.38,2.60,3.53,2.54,4.75,3.98,2.69,3.34,3.17])
def tonal_key(chroma):
    c=np.asarray(chroma,dtype=float)
    if c.sum()<=1e-12 or np.count_nonzero(c>c.max()*.08)<3:
        return {"key":"chromatic","confidence":0.,"candidates":[]}
    c=(c-c.mean())/max(np.linalg.norm(c-c.mean()),1e-12)
    results=[]
    for i in range(12):
        for mode,profile in (("maj",MAJ),("min",MIN)):
            p=np.roll(profile,i);p=(p-p.mean())/np.linalg.norm(p-p.mean())
            results.append((float(c@p),NOTES[i]+":"+mode))
    results.sort(reverse=True)
    top=results[0];gap=top[0]-results[1][0]
    conf=float(np.clip(gap*2.5,0,1))
    return {"key":top[1] if gap>=.06 and top[0]>.35 else "chromatic",
            "confidence":round(conf,3),"candidates":[{"key":k,"score":round(s,4)} for s,k in results[:3]]}

def inspect(path,role):
    info=probe(path);meter=loudness(path)
    with tempfile.TemporaryDirectory(prefix="rxx-analysis-") as d:
        d=Path(d);x=decode_raw(path,d/"full.raw",48000,2)
        power=np.zeros(2);cross=0.;clips=0;flat=0;clicks=0;count=0
        for i in range(0,len(x),48000):
            a=np.asarray(x[i:i+48000],dtype=np.float64)
            power+=np.sum(a*a,axis=0);cross+=float(a[:,0]@a[:,1]);count+=len(a)
            clips+=int(np.sum(np.abs(a)>=.9999))
            if len(a)>2:
                flat+=int(np.sum((np.abs(a[1:])>=.98)&(np.abs(np.diff(a,axis=0))<.00004)))
                delta=np.abs(np.diff(a,axis=0));clicks+=int(np.sum(delta>.55))
        r=levels(x,2400);del x
        corr=cross/max(float(np.sqrt(power[0]*power[1])),1e-12)
        active=r[r>max(.0005,np.percentile(r,85)*.12)]
        peak=float(meter["input_tp"]) if meter["input_tp"] is not None else -120.
        quiet=r[r<max(.002,np.percentile(r,85)*.08)]
        noise=db(np.percentile(quiet,75)) if len(quiet)>5 else None
        active_db=[db(np.percentile(active,q)) for q in (10,50,90)] if len(active) else [-120.]*3
        a=decode_raw(path,d/"low.raw",12000,1);a=a[:,0]
        win=2048;hop=240;window=np.hanning(win);prev=None;onsets=[]
        chroma=np.zeros(12);band=np.zeros(5);voiced=0;tested=0;stable=0;last=None;voice_onsets=[]
        hz=np.fft.rfftfreq(win,1/12000);valid=(hz>=60)&(hz<=3500)
        pitchclass=np.round(69+12*np.log2(np.maximum(hz,1)/440)).astype(int)%12
        for i in range(0,max(0,len(a)-win+1),hop):
            frame=np.asarray(a[i:i+win],dtype=float)
            spec=np.abs(np.fft.rfft(frame*window));p=spec**2
            band+=np.array([p[(hz>=lo)&(hz<hi)].sum() for lo,hi in ((25,100),(100,300),(300,1000),(1000,3500),(3500,5900))])
            scaled=np.log1p(spec)
            flux=float(np.maximum(0,scaled-prev).sum()) if prev is not None else 0.
            onsets.append(flux);prev=scaled
            if role=="beat" and i%(hop*4)==0:
                loc=np.r_[False,(spec[1:-1]>spec[:-2])&(spec[1:-1]>=spec[2:]),False]&valid
                idx=np.flatnonzero(loc)
                if len(idx):
                    idx=idx[np.argsort(spec[idx])[-12:]]
                    np.add.at(chroma,pitchclass[idx],np.sqrt(spec[idx]))
            if role=="vocal" and i%(hop*3)==0:
                note,c=estimate(frame[:768],12000)
                if np.sqrt(np.mean(frame*frame))>max(.003,10**(active_db[0]/20)*.25):
                    tested+=1
                    if note is not None and c>=.78:
                        voiced+=1
                        if last is not None and abs(last-note)<.35:stable+=1
                        last=note
                    else:last=None
        del a
    total=float(band.sum());ratios=[round(float(v/max(total,1e-12)),5) for v in band]
    rhythm_info=rhythm(np.asarray(onsets)) if role=="beat" else {}
    return {"role":role,"audio":info,"loudness":meter,"peak_dbtp":peak,
            "crest_proxy_db":round(peak-active_db[1],2),"active_dbfs":active_db,
            "noise_floor_dbfs":noise,"quiet_fraction":round(float(len(quiet)/max(1,len(r))),3),
            "clip_fraction":round(clips/max(1,2*count),8),"flat_top_fraction":round(flat/max(1,2*count),8),
            "large_jump_fraction":round(clicks/max(1,2*count),8),"stereo_correlation":round(corr,4),
            "band_energy_fractions":ratios,"tempo":rhythm_info,
            "key":tonal_key(chroma) if role=="beat" else None,
            "voiced_fraction":round(voiced/max(1,tested),4),"stable_pitch_fraction":round(stable/max(1,tested),4),
            "onset_envelope":[round(float(i),4) for i in onsets],
            "onset_hop_seconds":.02}

def compact(report):
    return {k:v for k,v in report.items() if k!="onset_envelope"}
