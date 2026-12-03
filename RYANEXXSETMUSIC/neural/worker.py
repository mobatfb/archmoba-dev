"""Private JSON worker protocol, no network audio upload."""
import argparse,importlib,json,traceback
from pathlib import Path
from importlib.metadata import version
def main():
    a=argparse.ArgumentParser();a.add_argument("backend",choices=("demucs","deepfilternet","crepe","basicpitch","roformer","whisper"))
    a.add_argument("request");a.add_argument("response");x=a.parse_args()
    try:
        req=json.loads(Path(x.request).read_text(encoding="utf-8"));m=importlib.import_module("neural.backends."+x.backend)
        r=m.run(req)
        package={"demucs":"demucs","deepfilternet":"deepfilternet","crepe":"torchcrepe","basicpitch":"basic-pitch","roformer":"audio-separator","whisper":"faster-whisper"}[x.backend]
        r["package_version"]=version(package)
    except Exception as e:r={"status":"failed","error":str(e),"trace":traceback.format_exc()[-2500:]}
    Path(x.response).write_text(json.dumps(r,allow_nan=False,ensure_ascii=False),encoding="utf-8")
    if r["status"]=="failed":raise SystemExit(1)
if __name__=="__main__":main()
