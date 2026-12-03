from pathlib import Path
import subprocess,sys,os
from .common import torch_device,files_hash
def run(req):
    folder=Path(req["folder"]);folder.mkdir(parents=True,exist_ok=True)
    device=torch_device(req["device"])
    p=subprocess.run([sys.executable,"-m","demucs","-n","htdemucs","-d",device,"--shifts","0",
                      "--float32","--clip-mode","clamp","-o",str(folder),req["source"]],
                     capture_output=True,text=True,timeout=7200)
    if p.returncode:raise RuntimeError(p.stderr[-1800:])
    dest=folder/"htdemucs"/Path(req["source"]).stem
    tracks={n:str(dest/(n+".wav")) for n in ("drums","bass","other","vocals")}
    if not all(Path(p).is_file() for p in tracks.values()):raise ValueError("Incomplete Demucs output")
    return {"status":"separated","model":"htdemucs","device":device,"tracks":tracks,"shifts":0,
            "weight_hashes":files_hash(Path(os.environ["TORCH_HOME"]).rglob("*.th"))}
