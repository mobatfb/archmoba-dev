def filters(p, strength):
    result = []
    if p["deess"] > 0:
        result.append(f'deesser=i={p["deess"]*strength:.4f}:m=0.25:f=0.5')
    if p["exciter"] > 0:
        result.append(f'aexciter=amount={p["exciter"]*strength:.4f}:drive=2:blend=0:freq=6500:ceil=14000')
    if p["saturation"] > 0:
        # Only round high peaks, at a threshold selected by strength.
        threshold = 1 - p["saturation"]*strength
        result.append(f"asoftclip=type=tanh:threshold={threshold:.4f}:param=0.5:oversample=2")
    return result
