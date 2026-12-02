import json
import math
import re
from .ffmpeg import ff, input_args

def loudness(path, target=-14, peak=-1.5, lra=11):
    filt = f"loudnorm=I={target}:TP={peak}:LRA={lra}:print_format=json"
    log = ff([*input_args(path), "-map", "0:a:0", "-af", filt, "-f", "null", "-"]).stderr
    matches = re.findall(r'\{[^{}]*"input_i"[^{}]*\}', log, re.S)
    if not matches:
        raise RuntimeError("No se pudo medir LUFS.")
    raw = json.loads(matches[-1])
    return {key: (float(v) if math.isfinite(float(v)) else None)
            for key, v in raw.items() if key != "normalization_type"} | {
                "normalization_type": raw.get("normalization_type")}

def band_energy(path):
    filters = {"low": "lowpass=f=120", "mid": "highpass=f=120,lowpass=f=3500",
               "high": "highpass=f=3500"}
    values = {}
    for band, filt in filters.items():
        log = ff([*input_args(path), "-map", "0:a:0", "-af", filt + ",volumedetect",
                  "-f", "null", "-"]).stderr
        match = re.search(r"mean_volume:\s*(-?[\d.]+)\s*dB", log)
        if not match:
            raise RuntimeError("No se pudo medir banda " + band)
        values[band] = float(match.group(1))
    return values

def adapt(bands, preset, reference=None):
    # Relative band level (broad estimates, not a perceptual target curve).
    desired = reference or preset["band_targets"]
    current = {k: bands[k] - bands["mid"] for k in ("low", "high")}
    if reference:
        desired = {k: reference[k] - reference["mid"] for k in ("low", "high")}
    return {k: round(max(-2.0, min(2.0, (desired[k] - current[k]) * 0.35)), 2)
            for k in current}
