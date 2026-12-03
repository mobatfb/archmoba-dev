"""Selective restoration filters; declipping estimates, not original recovery."""
from effects.pro.spectral_denoise import filters as denoise
def filters(p):
    out=[]
    if p.get("declip"):out.append("adeclip=w=55:o=75:a=8:t=10")
    if p.get("declick"):out.append("adeclick=w=55:o=75:a=2:t=3")
    out+=denoise(p.get("denoise_db",0),p.get("noise_floor",-55))
    return out

def dynamic_eq(freq,q=1,amount=2,threshold=.03):
    return f"adynamicequalizer=threshold={threshold:.4f}:dfrequency={freq}:dqfactor={q}:tfrequency={freq}:tqfactor={q}:attack=15:release=140:ratio=2:range={max(1,amount):.3f}:mode=cutabove"

def vocal_eq(p):
    return ["highpass=f=75",f'equalizer=f=240:t=q:w=1:g={p.get("mud_db",-1.5):.3f}',
            f'equalizer=f=3100:t=q:w=1:g={p.get("presence_db",1):.3f}',
            dynamic_eq(130,1.1,1+2*p.get("plosive",0),.055),
            dynamic_eq(3000,1.5,2,.08),
            "deesser=i=0.20:m=0.30:f=0.5"]
