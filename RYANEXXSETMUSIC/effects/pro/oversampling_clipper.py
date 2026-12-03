def filters(amount=.35):
    """Controlled soft clip with 4x internal oversampling."""
    if amount <= 0: return []
    return [f"asoftclip=type=tanh:threshold={1-.12*amount:.5f}:param=1:oversample=4"]
