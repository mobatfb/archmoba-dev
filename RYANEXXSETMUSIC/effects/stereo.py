def filters(p, strength, channels):
    if channels != 2:
        return []
    side = 1 + (p["width"] - 1)*strength
    return [f"stereotools=slev={side:.4f}:mlev=1"]
