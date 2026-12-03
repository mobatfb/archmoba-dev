"""Objective playback translation checks. Not actual listening or neural MOS."""
import tempfile
from pathlib import Path
import numpy as np
from engine.ffmpeg import ff,input_args
from engine.pcm import decode_raw,levels
from engine.analyzer import loudness
PROFILES={
 "phone":"highpass=f=300,lowpass=f=6500,pan=mono|c0=.5*c0+.5*c1",
 "mono":"pan=mono|c0=.5*c0+.5*c1",
 "small_speaker":"highpass=f=140,lowpass=f=9500",
 "car_proxy":"bass=f=100:g=3,treble=f=8000:g=-2",
 "headphone_proxy":"equalizer=f=3000:t=q:w=1:g=2",
 "studio_reference":"anull"}
def evaluate(path,target,ceiling):
    baseline=loudness(path,target,ceiling,11);rows={}
    with tempfile.TemporaryDirectory(prefix="rxx-listening-") as t:
        for name,graph in PROFILES.items():
            f=Path(t)/(name+".wav")
            ff([*input_args(path),"-af",graph,"-ar","48000","-c:a","pcm_f32le",str(f)])
            m=loudness(f,target,ceiling,11)
            rows[name]={"filter":graph,"lufs":m["input_i"],"true_peak_dbtp":m["input_tp"],
                        "relative_lufs":round(m["input_i"]-baseline["input_i"],2) if m["input_i"] is not None and baseline["input_i"] is not None else None}
    return {"method":"Approximate EQ and mono playback profiles, not calibrated hardware simulations","profiles":rows,
            "perceptual_model":"not installed; objective proxies only"}
