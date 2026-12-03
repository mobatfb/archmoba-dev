"""Measured min/max envelopes. No PCM or external URLs in visual exports."""
import tempfile
from pathlib import Path
import numpy as np
from engine.pcm import decode_raw
def peaks(source,rate=48000,bins=1400):
    with tempfile.TemporaryDirectory(prefix="rxx-peaks-") as d:
        x=decode_raw(source,Path(d)/"audio.raw",rate,2)
        n=len(x);count=min(bins,n);edges=np.linspace(0,n,count+1,dtype=np.int64)
        out=[]
        for a,b in zip(edges[:-1],edges[1:]):
            chunk=np.asarray(x[a:b]);lo=float(chunk.min());hi=float(chunk.max())
            out.append([round(lo,5),round(hi,5)])
        del x
    return {"sample_count":n,"sample_rate":rate,"peaks":out}
