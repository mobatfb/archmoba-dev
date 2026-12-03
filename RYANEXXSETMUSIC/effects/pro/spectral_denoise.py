def filters(reduction_db=5, floor=-55):
    """Adaptive FFT noise attenuation, not source separation."""
    return [f"afftdn=nr={reduction_db:.3f}:nf={floor}:tn=1:gs=5"] if reduction_db > 0 else []
