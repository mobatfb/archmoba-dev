from pathlib import Path
import numpy as np
from .common import files_hash
def run(req):
    from basic_pitch import ICASSP_2022_MODEL_PATH
    from basic_pitch.inference import predict
    # Use installed runtime selection (ONNX extra); no network input.
    _,_,notes=predict(req["source"])
    chroma=np.zeros(12);count=0
    for row in notes:
        start,end,n,amp=row[:4]
        if end-start>=.09 and np.isfinite(amp) and amp>.15:
            chroma[int(n)%12]+=min(2,float(end-start))*float(amp);count+=1
    path=Path(ICASSP_2022_MODEL_PATH);paths=[path] if path.is_file() else list(path.rglob("*"))
    return {"status":"applied","model":"ICASSP_2022","device":"runtime selected","note_count":count,
            "chroma":chroma.tolist(),"weight_hashes":files_hash(paths)}
