"""Technical QC, not a substitute for a musical listening review."""
import tempfile,math
from pathlib import Path
import numpy as np
from engine.pcm import decode_raw
from engine.analyzer import loudness

def measure(path,target,ceiling):
    m=loudness(path,target,ceiling,11)
    with tempfile.TemporaryDirectory(prefix="rxx-qc-") as d:
        x=decode_raw(path,Path(d)/"qc.raw",48000,2)
        sums=np.zeros(2);sq=np.zeros(2);cross=0.;peak=0.;clipped=0;n=len(x)
        for i in range(0,n,48000):
            a=np.asarray(x[i:i+48000],dtype=np.float64)
            sums+=a.sum(axis=0);sq+=(a*a).sum(axis=0);cross+=float(a[:,0]@a[:,1])
            peak=max(peak,float(np.max(np.abs(a))));clipped+=int(np.count_nonzero(np.abs(a)>=1))
        del x
    rms=math.sqrt(float(sq.sum())/max(1,2*n));mono=math.sqrt(max(0,float(sq.sum()+2*cross))/max(1,4*n))
    corr=float(cross/max(math.sqrt(float(sq[0]*sq[1])),1e-20))
    return {"loudness":m,"samples_48k":n,"clipped_samples":clipped,
            "crest_db":20*math.log10(max(peak,1e-12)/max(rms,1e-12)),
            "mono_loss_db":20*math.log10(max(mono,1e-12)/max(rms,1e-12)),
            "correlation":corr,"dc_offset":(sums/max(1,n)).tolist()}

def rank(q,source,target,ceiling):
    m=q["loudness"];l=m["input_i"];p=m["input_tp"]
    if l is None or p is None or not math.isfinite(l+p):return 1e6
    return (abs(l-target)+max(0,source["crest_db"]-q["crest_db"]-2.5)*2
            +max(0,-3-q["mono_loss_db"])*2+max(0,p-ceiling)*100+min(100,q["clipped_samples"])*10)

def verdict(q,ceiling,target,expected_samples):
    m=q["loudness"];warnings=[];errors=[]
    if m["input_tp"] is None or m["input_tp"]>ceiling:errors.append("True peak limit exceeded")
    if q["clipped_samples"]:errors.append("Digital clipping")
    if abs(q["samples_48k"]-expected_samples)>1:errors.append("Unexpected decoded sample length")
    if m["input_i"] is None:errors.append("No measurable loudness")
    elif abs(m["input_i"]-target)>1.5:warnings.append("Loudness outside target; dynamics prioritized")
    if q["mono_loss_db"]<-3:warnings.append("Check mono compatibility")
    if max(map(abs,q["dc_offset"]))>.001:warnings.append("DC offset")
    if q["crest_db"]<6:warnings.append("Low crest factor; check dynamics")
    return {"technical_pass":not errors,"errors":errors,"warnings":warnings,
            "musical_review":"Automated measurements cannot verify artistic quality, lyrics or exact phrasing"}
