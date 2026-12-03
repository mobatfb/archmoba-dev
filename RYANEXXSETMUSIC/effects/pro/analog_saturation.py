def filters(drive_db=1):
    """Oversampled tanh waveshaping; analog-style, not a hardware model."""
    if drive_db <= 0: return []
    return [f"volume={drive_db:.4f}dB","asoftclip=type=tanh:threshold=0.95:param=1:oversample=4",f"volume=-{drive_db:.4f}dB"]
