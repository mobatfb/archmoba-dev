from pathlib import Path
import numpy as np
from .common import raw_audio,torch_device,files_hash
def run(req):
    import torch,torchcrepe
    rate=16000;hop=640
    x=raw_audio(req["source"],rate,1)[:,0]
    dev=torch_device(req["device"])
    with torch.inference_mode():
        f,c=torchcrepe.predict(torch.from_numpy(x)[None,:],rate,hop,50,1000,"full",
                               batch_size=256 if dev=="cpu" else 512,device=dev,return_periodicity=True)
    f=f.cpu().numpy().reshape(-1);c=c.cpu().numpy().reshape(-1)
    frames=[]
    for i,(hz,conf) in enumerate(zip(f,c)):
        a=x[max(0,i*hop-512):min(len(x),i*hop+512)]
        valid=len(a)>0 and np.sqrt(np.mean(a*a))>.003 and np.isfinite(hz) and hz>0 and np.isfinite(conf) and conf>=.75
        frames.append([round(i*hop/rate,4),float(69+12*np.log2(hz/440)) if valid else None,float(conf) if np.isfinite(conf) else 0.])
    assets=Path(torchcrepe.__file__).parent/"assets"
    return {"status":"applied","model":"CREPE full","device":dev,"frames":frames,
            "voiced_fraction":sum(f[1] is not None for f in frames)/max(1,len(frames)),
            "weight_hashes":files_hash(assets.rglob("*.pth"))}
