import tempfile
from pathlib import Path
import math
import numpy as np
from engine.pcm import decode_raw,encode_raw,levels,write_gain

def envelope_gains(rms,amount,hop=.005):
    """Fast/slow envelope ratio detects attacks independently of absolute volume."""
    fast=slow=0.0; gains=[]
    af=1-math.exp(-hop/.008); al=1-math.exp(-hop/.10)
    for x in rms:
        fast+=af*(x-fast);slow+=al*(x-slow)
        db=20*math.log10((fast+1e-6)/(slow+1e-6))
        change=float(np.clip(db*.25,-.8,2.5))*amount if x>1e-4 else 0
        gains.append(10**(change/20))
    return gains

def apply(source,dest,rate,channels,amount):
    with tempfile.TemporaryDirectory(prefix="rxx-transient-") as tmp:
        tmp=Path(tmp);x=decode_raw(source,tmp/"in.raw",rate,channels)
        block=max(1,int(rate*.005))
        gains=envelope_gains(levels(x,block),amount,block/rate)
        write_gain(x,tmp/"out.raw",block,gains)
        del x
        encode_raw(tmp/"out.raw",dest,rate,channels)
    return {"amount":amount,"min_gain_db":20*math.log10(min(gains)),"max_gain_db":20*math.log10(max(gains))}
