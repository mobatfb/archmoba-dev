"""Disk-backed float PCM processing (no whole-song allocation)."""
from pathlib import Path
import numpy as np
from .ffmpeg import ff,input_args

def decode_raw(source,path,rate,channels):
    ff([*input_args(source),"-map","0:a:0","-ar",rate,"-ac",channels,"-f","f32le","-c:a","pcm_f32le",str(path)])
    n=Path(path).stat().st_size//(4*channels)
    if not n: raise ValueError("Empty PCM")
    return np.memmap(path,dtype="<f4",mode="r",shape=(n,channels))

def encode_raw(path,dest,rate,channels):
    ff(["-f","f32le","-ar",rate,"-ac",channels,"-i",str(path),"-c:a","pcm_f32le",str(dest)])

def levels(x,block,peak=False):
    vals=[]
    for i in range(0,len(x),block):
        frame=np.asarray(x[i:i+block])
        if not np.isfinite(frame).all(): raise ValueError("Nonfinite PCM")
        vals.append(float(np.max(np.abs(frame))) if peak else float(np.sqrt(np.mean(frame**2,dtype=np.float64))))
    return np.asarray(vals)

def write_gain(x,path,block,gains):
    with Path(path).open("wb") as f:
        previous=float(gains[0])
        for j,i in enumerate(range(0,len(x),block)):
            chunk=x[i:i+block]
            value=float(gains[j])
            curve=np.linspace(previous,value,len(chunk),dtype=np.float32)
            data=np.asarray(chunk*curve[:,None],dtype="<f4")
            data.tofile(f);previous=value
