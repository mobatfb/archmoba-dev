"""Tempo delay and convolution room using a seeded synthetic impulse response."""
import tempfile
from pathlib import Path
import numpy as np
from engine.pcm import decode_raw,encode_raw

def delay_filter(bpm,wet):
    if not bpm or not wet:return []
    ms=max(60,min(350,round(60000/bpm/4)))
    return [f"aecho=in_gain=1:out_gain=1:delays={ms}|{ms*2}:decays={wet:.4f}|{wet*.35:.4f}"]

def convolution(source,dest,rate,wet=.04,seed=1234):
    # Short synthetic stereo room. No claim that the IR represents a real location.
    n=int(rate*.42);rng=np.random.default_rng(seed);t=np.arange(n)/rate
    ir=rng.normal(0,1,(n,2))*np.exp(-t[:,None]*16)
    ir[:int(rate*.011)]=0
    ir/=np.sqrt(np.sum(ir*ir,axis=0,keepdims=True))+1e-12
    for ms,amp in ((17,.55),(29,.32),(47,.20),(73,.12)):
        ir[int(rate*ms/1000)]+=amp
    block=32768;fft_size=1<<(block+n-2).bit_length()
    H=np.fft.rfft(ir,fft_size,axis=0)
    with tempfile.TemporaryDirectory(prefix="rxx-room-") as d:
        d=Path(d);x=decode_raw(source,d/"in.raw",rate,2);tail=np.zeros((n-1,2))
        with (d/"out.raw").open("wb") as f:
            for i in range(0,len(x),block):
                a=np.asarray(x[i:i+block],dtype=np.float64);k=len(a)
                y=np.fft.irfft(np.fft.rfft(a,fft_size,axis=0)*H,fft_size,axis=0)[:k+n-1]
                y[:n-1]+=tail;tail=y[k:k+n-1].copy()
                ((1-wet)*a+wet*y[:k]).astype("<f4").tofile(f)
        del x;encode_raw(d/"out.raw",dest,rate,2)
    return {"method":"FFT overlap-add convolution","ir":"synthetic short stereo room","seed":seed,
            "ir_seconds":n/rate,"wet":wet}
