"""Validated, conservative defaults. Never tune a complete mix."""
import math

RANGES = {
    "denoise_db": (0,18), "noise_floor": (-80,-30),
    "parallel_mix": (0,0.6), "saturation_db": (0,6),
    "transient": (0,1), "unmask": (0,1),
    "mid_db": (-3,3), "side_db": (-3,3),
    "clipper": (0,1), "reference_strength": (0,1),
}
def settings(role="mix", profile="auto", overrides=None):
    if role not in ("mix","vocal","beat"):
        raise ValueError("Invalid source role")
    p = dict(denoise_db=0, noise_floor=-55, parallel_mix=.12,
             saturation_db=.6, transient=0, unmask=.45,
             mid_db=0, side_db=.25, clipper=.35, reference_strength=.65,
             silence_guard=True)
    if profile in ("urban","dance"):
        p.update(transient=.35, saturation_db=1.0, clipper=.5)
    if profile == "studio":
        p.update(parallel_mix=.06, saturation_db=0, clipper=0, side_db=0)
    if role == "vocal":
        p.update(denoise_db=5, parallel_mix=.28, saturation_db=1.0,
                 transient=0, mid_db=0, side_db=0, clipper=.2)
    if role == "beat":
        p.update(denoise_db=0, parallel_mix=.1, transient=.5, side_db=.25)
    for key,value in (overrides or {}).items():
        if key == "silence_guard":
            if not isinstance(value,bool): raise ValueError("silence_guard must be boolean")
        elif key in RANGES:
            lo,hi=RANGES[key]
            if isinstance(value,bool) or not isinstance(value,(float,int)) or not math.isfinite(value) or not lo <= value <= hi:
                raise ValueError("Invalid FX parameter: "+key)
        else:
            raise ValueError("Unknown FX parameter: "+key)
        p[key]=value
    return p
