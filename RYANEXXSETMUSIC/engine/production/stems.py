"""Optional pretrained Demucs integration, explicit setup; offline base always works."""
import importlib.util,subprocess,sys
from pathlib import Path
def separate(source,folder,enabled=False):
    if not enabled:return [],{"status":"bypassed","reason":"Two clean input tracks; optional pretrained separation not enabled"}
    if importlib.util.find_spec("demucs") is None:
        return [],{"status":"unavailable","reason":"Install optional Demucs/model; intact beat used"}
    folder=Path(folder);folder.mkdir(parents=True,exist_ok=True)
    cmd=[sys.executable,"-m","demucs","-n","htdemucs","--shifts","0","--float32","-o",str(folder),str(source)]
    try:
        p=subprocess.run(cmd,capture_output=True,text=True,timeout=7200)
        if p.returncode:raise RuntimeError(p.stderr[-500:])
        dest=folder/"htdemucs"/Path(source).stem
        tracks=[(n,dest/(n+".wav")) for n in ("drums","bass","other","vocals")]
        if not all(p.is_file() for _,p in tracks):raise RuntimeError("Incomplete stems")
        return tracks,{"status":"separated","model":"htdemucs","shifts":0,"all_stems_retained":True}
    except (OSError,RuntimeError,subprocess.TimeoutExpired) as e:
        return [],{"status":"fallback","reason":str(e),"intact_beat_used":True}
