"""Helpers shared by isolated backend workers."""
import os,hashlib,subprocess
from pathlib import Path
import numpy as np
def sha(path):
    h=hashlib.sha256()
    with Path(path).open("rb") as f:
        for b in iter(lambda:f.read(1024*1024),b""):h.update(b)
    return h.hexdigest()
def files_hash(paths):
    return {str(Path(p).name)+":"+str(i):sha(p) for i,p in enumerate(sorted(set(Path(p) for p in paths))) if p.is_file()}
def raw_audio(path,sr=48000,channels=1):
    p=subprocess.run(["ffmpeg","-v","error","-nostdin","-protocol_whitelist","file,pipe","-i",str(path),
                      "-ar",str(sr),"-ac",str(channels),"-f","f32le","-c:a","pcm_f32le","-"],
                     capture_output=True,check=True,timeout=900)
    return np.frombuffer(p.stdout,dtype="<f4").reshape(-1,channels).copy()
def write_audio(path,a,rate):
    a=np.asarray(a,dtype="<f4")
    if a.ndim==1:a=a[:,None]
    if not np.isfinite(a).all():raise ValueError("Nonfinite model output")
    subprocess.run(["ffmpeg","-v","error","-nostdin","-y","-f","f32le","-ar",str(rate),"-ac",str(a.shape[1]),"-i","-",
                    "-c:a","pcm_f32le",str(path)],input=a.tobytes(),capture_output=True,check=True,timeout=900)
def torch_device(request):
    import torch
    return "cuda:0" if request=="cuda" and torch.cuda.is_available() else "cpu"
