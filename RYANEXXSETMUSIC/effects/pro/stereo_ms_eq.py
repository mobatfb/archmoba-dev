def filters(mid_db=0, side_db=.25, channels=2):
    if channels != 2 or (mid_db == 0 and side_db == 0): return []
    return ["pan=stereo|c0=0.5*c0+0.5*c1|c1=0.5*c0-0.5*c1",
            f"equalizer=f=300:t=q:w=1:g={mid_db:.4f}:c=FL",
            f"equalizer=f=8000:t=q:w=1:g={side_db:.4f}:c=FR",
            "pan=stereo|c0=c0+c1|c1=c0-c1"]
