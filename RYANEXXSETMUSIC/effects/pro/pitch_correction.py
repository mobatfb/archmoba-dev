"""Monophonic vocal pitch detection + time-varying Rubber Band correction.
No correction of polyphonic mixes. Preserves tempo/formants; not a commercial
Auto-Tune clone. Key inference is heuristic and may fall back to chromatic.
"""
import math
import subprocess
import tempfile
from pathlib import Path
import numpy as np
from engine.pcm import decode_raw

MODES={
 "off":(0,0,0), "recommended":(.55,55,.60), "soft":(.30,35,.80),
 "natural":(.65,75,.55), "aggressive":(.93,150,.15), "robotic":(1.,200,0.)
}
NOTES=("C","C#","D","D#","E","F","F#","G","G#","A","A#","B")
MAJOR=(0,2,4,5,7,9,11);MINOR=(0,2,3,5,7,8,10)
FLATS={"DB":"C#","EB":"D#","GB":"F#","AB":"G#","BB":"A#"}

def parse_key(key):
    if key.lower() in ("auto","chromatic"):return key.lower(),None
    try:root,mode=key.split(":");root=FLATS.get(root.upper(),root.upper());i=NOTES.index(root)
    except (ValueError,AttributeError):raise ValueError("Key: auto, chromatic or C:maj / A:min")
    if mode.lower() not in ("maj","min"):raise ValueError("Scale: maj or min")
    return NOTES[i]+":"+mode.lower(),{(i+x)%12 for x in (MAJOR if mode.lower()=="maj" else MINOR)}

def estimate(frame,rate):
    x=np.asarray(frame,dtype=np.float64);x-=x.mean()
    if np.sqrt(np.mean(x*x))<.003:return None,0.
    n=len(x);lo=max(1,int(rate/550));hi=min(n//2,int(rate/65));size=1<<(2*n-1).bit_length()
    corr=np.fft.irfft(abs(np.fft.rfft(x,size))**2,size)[:hi+1]
    energy=np.r_[0.,np.cumsum(x*x)]
    lag=np.arange(lo,hi+1)
    denom=np.sqrt(np.maximum((energy[n-lag])*(energy[n]-energy[lag]),1e-20))
    v=corr[lag]/denom
    peaks=np.where((v[1:-1]>v[:-2])&(v[1:-1]>=v[2:]))[0]+1
    if not len(peaks):return None,0.
    best=float(v[peaks].max())
    if best<.72:return None,best
    candidates=peaks[v[peaks]>=max(.72,best-.07)];k=int(candidates[0]);period=float(lag[k])
    d=v[k-1]-2*v[k]+v[k+1]
    if abs(d)>1e-12:period+=float(.5*(v[k-1]-v[k+1])/d)
    return 69+12*math.log2(rate/period/440),float(v[k])

def infer_key(notes):
    if len(notes)<20:return "chromatic",None,0.
    hist=np.bincount(np.round(notes).astype(int)%12,minlength=12).astype(float)
    if np.count_nonzero(hist)<4:return "chromatic",None,0.
    hist/=hist.sum();scores=[]
    for i in range(12):
        for mode,scale in (("maj",MAJOR),("min",MINOR)):
            allowed={(i+x)%12 for x in scale}
            score=sum(hist[j] for j in allowed)+.10*hist[i]+.05*hist[(i+7)%12]
            scores.append((float(score),NOTES[i]+":"+mode,allowed))
    scores.sort(key=lambda a:a[0],reverse=True);gap=scores[0][0]-scores[1][0]
    if gap<.045:return "chromatic",None,float(gap)
    return scores[0][1],scores[0][2],float(gap)

def correction_curve(x,rate,mode,key,external_frames=None):
    if mode not in MODES:raise ValueError("Unknown pitch mode")
    name,allowed=parse_key(key)
    window=int(rate*.064);hop=int(rate*.04)
    frames=[]
    if external_frames is not None:
        frames=[(float(t),float(n) if n is not None else None,float(c)) for t,n,c in external_frames
                if 0<=t<len(x)/rate and np.isfinite(c) and (n is None or np.isfinite(n))]
    else:
        for start in range(0,max(0,len(x)-window+1),hop):
            n,c=estimate(x[start:start+window],rate);frames.append((start/rate,n,c))
    notes=[n for _,n,c in frames if n is not None and c>=.72]
    confidence=0.
    if name=="auto":name,allowed,confidence=infer_key(notes)
    strength,max_cents,smooth=MODES[mode]
    if mode=="recommended" and name=="chromatic":
        strength,max_cents,smooth=MODES["soft"]
    commands=[(0.,1.)];last=0.;applied=[]
    for t,n,c in frames:
        if n is None or c<.72:
            delta=0.;last=0.
        else:
            candidates=[j for j in range(round(n)-5,round(n)+6) if allowed is None or j%12 in allowed]
            dest=min(candidates,key=lambda j:abs(j-n))
            delta=float(np.clip((dest-n)*100*strength,-max_cents,max_cents))
            if abs(delta)<4:delta=0.
            last=smooth*last+(1-smooth)*delta
        ratio=2**(last/1200)
        if abs(ratio-commands[-1][1])>.0008:
            commands.append((round(t,4),round(ratio,7)))
        applied.append(abs(last))
    meta={"mode":mode,"requested_key":key,"selected_key":name,"key_confidence_gap":confidence,
          "voiced_fraction":len(notes)/max(1,len(frames)),"max_correction_cents":max(applied,default=0.),
          "strength":strength,"max_allowed_cents":max_cents,"smoothing":smooth,"detector":"CREPE" if external_frames is not None else "DSP autocorrelation"}
    return commands,meta

def apply(source,dest,rate,channels,samples,mode="recommended",key="auto",external_frames=None):
    if mode not in MODES:raise ValueError("Unknown pitch mode")
    if mode=="off":raise ValueError("Call pitch correction only when enabled")
    source=Path(source).resolve();dest=Path(dest).resolve()
    with tempfile.TemporaryDirectory(prefix="rxx-pitch-") as tmp:
        tmp=Path(tmp);x=decode_raw(source,tmp/"analysis.raw",12000,1)
        cmds,meta=correction_curve(x[:,0],12000,mode,key,external_frames);del x
        if len(cmds)==1 or meta["voiced_fraction"]<.04:
            from shutil import copyfile
            copyfile(source,dest);meta["applied"]=False;meta["commands"]=[]
            return meta
        (tmp/"pitch.txt").write_text(";\n".join(f"{t:.4f} rubberband@tune pitch {p:.7f}" for t,p in cmds)+";\n",encoding="ascii")
        filt="asendcmd=f=pitch.txt,rubberband@tune=tempo=1:pitch=1:formant=preserved:pitchq=consistency:channels=together"
        filt+=f",aresample={rate},apad=whole_len={samples},atrim=end_sample={samples}"
        proc=subprocess.run(["ffmpeg","-nostdin","-hide_banner","-y","-protocol_whitelist","file,pipe","-i",str(source),
                             "-map","0:a:0","-af",filt,"-ar",str(rate),"-ac",str(channels),"-c:a","pcm_f32le",str(dest)],
                            cwd=tmp,capture_output=True,text=True,timeout=900)
        if proc.returncode:raise RuntimeError("Pitch correction requires FFmpeg with rubberband: "+proc.stderr[-1800:])
        meta["applied"]=True;meta["commands"]=[list(c) for c in cmds]
        return meta
