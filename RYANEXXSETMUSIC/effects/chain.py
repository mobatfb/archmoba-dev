from . import equalizer, dynamics, harmonics, stereo

def build(preset, adaptive, strength, channels):
    if strength == 0:
        return "[0:a:0]anull[out]"
    pre = ["volume=-4dB", *equalizer.filters(preset, adaptive, strength),
           dynamics.broadband(preset, strength)]
    post = [*harmonics.filters(preset, strength),
            *stereo.filters(preset, strength, channels),
            "alimiter=limit=0.95:attack=5:release=80:level=false:latency=true"]
    return ("[0:a:0]" + ",".join(pre) + "[pre];" +
            dynamics.multiband(strength) + ";[mb]" + ",".join(post) + "[out]")
