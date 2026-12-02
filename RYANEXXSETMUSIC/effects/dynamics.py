def compressor(ratio, attack, release, threshold=0.125):
    return (f"acompressor=threshold={threshold}:ratio={ratio:.3f}:"
            f"attack={attack}:release={release}:makeup=1:knee=2.8")

def broadband(p, strength):
    return compressor(1 + (p["ratio"] - 1) * strength, 24, 160)

def multiband(strength):
    # Slower low-band attack preserves kick transients; no upward makeup.
    return ("[pre]acrossover=split=120 3500:order=4th[l][m][h];"
            f"[l]{compressor(1+0.45*strength,32,170,0.18)}[lc];"
            f"[m]{compressor(1+0.35*strength,18,120,0.14)}[mc];"
            f"[h]{compressor(1+0.30*strength,10,90,0.10)}[hc];"
            "[lc][mc][hc]amix=inputs=3:normalize=0:duration=first[mb]")
