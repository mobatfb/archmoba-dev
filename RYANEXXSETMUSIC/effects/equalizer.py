def filters(p, adaptive, strength):
    low = (p["bass_db"] + adaptive["low"]) * strength
    high = (p["air_db"] + adaptive["high"]) * strength
    mud = p["mud_db"] * strength
    return [f"highpass=f=25", f"bass=f=95:g={low:.3f}",
            f"equalizer=f=280:t=q:w=0.8:g={mud:.3f}",
            f"treble=f=6500:g={high:.3f}"]
