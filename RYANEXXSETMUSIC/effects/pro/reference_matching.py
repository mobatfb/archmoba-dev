"""Six-band level-relative reference matching with bounded EQ."""
import re
from engine.ffmpeg import ff,input_args
BANDS=((60,35,100),(180,100,300),(500,300,850),(1500,850,2500),(4200,2500,6500),(9500,6500,15000))
def spectrum(path):
    result=[]
    for center,low,high in BANDS:
        s=ff([*input_args(path),"-map","0:a:0","-af",f"highpass=f={low},lowpass=f={high},volumedetect","-f","null","-"]).stderr
        m=re.search(r"mean_volume:\s*(-?[\d.]+)\s*dB",s)
        if not m: raise ValueError("Reference spectrum not measurable")
        result.append(float(m.group(1)))
    return result

def match(source,reference,amount=.65):
    a,b=spectrum(source),spectrum(reference)
    a0=(a[2]+a[3])/2;b0=(b[2]+b[3])/2
    gains=[round(max(-2.5,min(2.5,((y-b0)-(x-a0))*.5*amount)),3) for x,y in zip(a,b)]
    return [f"equalizer=f={band[0]}:t=q:w=0.85:g={g}" for band,g in zip(BANDS,gains)], {
        "centers_hz":[b[0] for b in BANDS],"source_db":a,"reference_db":b,"eq_gain_db":gains,
        "amount":amount,"method":"six-band relative energy"}
