def filters(mix=.25):
    """Blend dry input and a compressed wet path."""
    return [f"acompressor=threshold=0.06:ratio=4:attack=10:release=120:knee=2.8:makeup=1.4:mix={mix:.4f}"] if mix > 0 else []
