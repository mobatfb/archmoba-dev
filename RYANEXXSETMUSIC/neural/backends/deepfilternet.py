from pathlib import Path
import os
import numpy as np
from .common import raw_audio,write_audio,torch_device,files_hash
def run(req):
    import torch
    from df.enhance import init_df,enhance
    # The released and current APIs return either 3 or 4 elements.
    model,state,*_=init_df("DeepFilterNet3")
    dev=str(next(model.parameters()).device)
    sr=int(state.sr());x=raw_audio(req["source"],sr,2)
    # Speech denoising is intentionally blended to preserve musical articulation.
    result=[]
    chunk=sr*25;over=sr//2
    for start in range(0,len(x),chunk):
        left=max(0,start-over);right=min(len(x),start+chunk+over)
        a=torch.from_numpy(x[left:right].T.copy())
        with torch.inference_mode():y=enhance(model,state,a,pad=True,atten_lim_db=12).cpu().numpy().T
        z=y[start-left:start-left+min(chunk,len(x)-start)]
        if len(z)!=min(chunk,len(x)-start):raise ValueError("Neural restoration changed length")
        result.append(z)
    y=np.concatenate(result,axis=0)
    wet=float(req.get("wet",.32));write_audio(req["dest"],x*(1-wet)+y*wet,sr)
    cache=Path(os.environ["XDG_CACHE_HOME"])
    weights=[p for p in cache.rglob("*") if p.is_file() and p.suffix in (".ckpt",".pt",".pth",".best")]
    return {"status":"applied","model":"DeepFilterNet3","device":dev,"wet":wet,"weight_hashes":files_hash(weights)}
