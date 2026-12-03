"""Conservative analog-style color, not physical hardware emulation."""
def tape(amount=.2):
    if not amount:return []
    return [f"volume={amount*1.6:.4f}dB","asoftclip=type=atan:threshold=0.98:param=1:oversample=4",
            f"volume=-{amount*1.6:.4f}dB",f"treble=f=10000:g={-.7*amount:.4f}"]
def tube(amount=.35):
    if not amount:return []
    return [f"volume={amount*1.5:.4f}dB","asoftclip=type=tanh:threshold=0.98:param=1:oversample=4",
            f"volume=-{amount*1.5:.4f}dB",f"aexciter=amount={amount*.12:.4f}:drive=2:blend=0:freq=5000:ceil=12000"]
def sub_bass(db=.8):
    return ["highpass=f=25",f"bass=f=65:g={db:.3f}"]
