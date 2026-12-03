"""Protect long near-silent passages without deleting samples."""
import math
import tempfile
from pathlib import Path
import numpy as np
from engine.pcm import decode_raw,encode_raw,levels,write_gain

def guard_gains(ref,processed,block_seconds=.02,threshold_db=-65,cap_db=-55,min_seconds=.6,grace=.35):
    # Peak, not average: avoid treating quiet transients or consonants as silence.
    quiet=ref<=10**(threshold_db/20)
    cap=10**(cap_db/20);gain=np.ones(len(processed))
    spans=[];start=None
    for i,isquiet in enumerate(list(quiet)+[False]):
        if isquiet and start is None: start=i
        if not isquiet and start is not None:
            end=i
            if (end-start)*block_seconds >= min_seconds:
                a=start+math.ceil(grace/block_seconds)
                b=min(end,len(gain))
                for j in range(a,b):
                    # Account for the preceding block during interpolation.
                    level=max(float(processed[j]),float(processed[j+1]) if j+1<b else 0.0,1e-12)
                    gain[j]=min(1.0,cap/level)
                if b>a: spans.append([round(a*block_seconds,3),round(b*block_seconds,3)])
            start=None
    return gain,spans

def apply(reference,processed,dest,rate,channels):
    with tempfile.TemporaryDirectory(prefix="rxx-guard-") as tmp:
        tmp=Path(tmp)
        x=decode_raw(processed,tmp/"processed.raw",rate,channels)
        block=max(1,int(rate*.02));q=levels(x,block,True)
        refs=reference if isinstance(reference,(tuple,list)) else [reference]
        if not refs: raise ValueError("Missing original reference")
        r=np.zeros_like(q)
        for i,src in enumerate(refs):
            ref=decode_raw(src,tmp/("ref"+str(i)+".raw"),rate,channels)
            if len(ref)!=len(x): raise ValueError("Silence Guard requires sample-aligned tracks")
            r=np.maximum(r,levels(ref,block,True));del ref
        gain,spans=guard_gains(r,q,block/rate)
        write_gain(x,tmp/"guard.raw",block,gain);del x
        encode_raw(tmp/"guard.raw",dest,rate,channels)
    return {"enabled":True,"source_quiet_dBFS":-65,"processed_cap_dBFS":-55,
            "grace_seconds":.35,"spans":spans,"attenuated_blocks":int(np.sum(gain<.999)),
            "max_attenuation_db":round(-20*math.log10(max(float(gain.min()),1e-12)),3)}
