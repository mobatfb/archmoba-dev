from .analyzer import loudness
from .ffmpeg import ff, input_args
from effects.pro.true_peak_limiter import filters

def length_filter(samples,rate):
    return f"aresample={rate},apad=whole_len={samples},atrim=end_sample={samples}"

def normalize(src,dest,target,peak,lra,rate,samples):
    """Fixed measured gain (never adaptive gain on silence), then 4x limiter."""
    measured=loudness(src,target,peak,lra)
    if measured["input_i"] is None or measured["input_i"] < -65:
        raise ValueError("El audio es silencioso o no tiene nivel medible.")
    gain=min(18.0,target-measured["input_i"])
    graph=",".join([f"volume={gain:.5f}dB",*filters(rate,peak),length_filter(samples,rate)])
    ff([*input_args(src),"-map","0:a:0","-af",graph,"-ar",rate,"-c:a","pcm_f32le",str(dest)])
    return {**measured,"method":"fixed_gain_4x_limiter","gain_db":gain,"filter":graph}

def peak_gain(measured_tp,ceiling):
    return min(0.0,ceiling-measured_tp-.15) if measured_tp>ceiling else 0.0
