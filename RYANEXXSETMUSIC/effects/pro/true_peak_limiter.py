def filters(rate, ceiling=-1.5):
    """4x oversampled lookahead limiter, with safety margin.
    Actual dBTP must be remeasured after resampling and encoding.
    """
    limit=10**((ceiling-.25)/20)
    return [f"aresample={rate*4}",f"alimiter=limit={limit:.8f}:attack=5:release=90:level=false:latency=true",f"aresample={rate}"]
