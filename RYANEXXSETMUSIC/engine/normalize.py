import math
from .analyzer import loudness
from .ffmpeg import ff, input_args

def length_filter(samples, rate):
    return f"aresample={rate},apad=whole_len={samples},atrim=end_sample={samples}"

def normalize(src, dest, target, peak, lra, rate, samples):
    measured = loudness(src, target, peak, lra)
    keys = {"input_i":"measured_I", "input_tp":"measured_TP",
            "input_lra":"measured_LRA", "input_thresh":"measured_thresh",
            "target_offset":"offset"}
    if any(measured[k] is None for k in keys):
        raise ValueError("El audio es silencioso o no tiene nivel medible.")
    # A small safety margin for resampling/encoding.
    filt = f"loudnorm=I={target}:TP={peak}:LRA={lra}:linear=true"
    filt += "".join(f":{v}={measured[k]}" for k,v in keys.items())
    ff([*input_args(src), "-map", "0:a:0", "-af",
        filt + "," + length_filter(samples, rate), "-ar", rate,
        "-c:a", "pcm_f32le", str(dest)])
    return measured

def peak_gain(measured_tp, ceiling):
    return min(0.0, ceiling - measured_tp - 0.15) if measured_tp > ceiling else 0.0
