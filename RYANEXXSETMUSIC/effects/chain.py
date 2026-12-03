from . import equalizer,dynamics,harmonics,stereo
from .pro import spectral_denoise,parallel_compression,analog_saturation,stereo_ms_eq,oversampling_clipper

def build(preset,adaptive,strength,channels,pro=None,reference_filters=()):
    if strength==0:return "[0:a:0]anull[out]"
    pre=["volume=-4dB"]
    if pro is not None:
        pre+=spectral_denoise.filters(pro["denoise_db"]*strength,pro["noise_floor"])
    pre += [*equalizer.filters(preset,adaptive,strength),*reference_filters,dynamics.broadband(preset,strength)]
    h=dict(preset,saturation=0) if pro is not None else preset
    post=[*harmonics.filters(h,strength),*stereo.filters(preset,strength,channels)]
    if pro is not None:
        post += parallel_compression.filters(pro["parallel_mix"]*strength)
        post += analog_saturation.filters(pro["saturation_db"]*strength)
        post += stereo_ms_eq.filters(pro["mid_db"]*strength,pro["side_db"]*strength,channels)
        post += oversampling_clipper.filters(pro["clipper"]*strength)
    post+=["alimiter=limit=0.95:attack=5:release=80:level=false:latency=true"]
    return ("[0:a:0]"+",".join(pre)+"[pre];"+dynamics.multiband(strength)+";[mb]"+",".join(post)+"[out]")
