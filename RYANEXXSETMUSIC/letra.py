"""RYANEXX: extract lyrics only, without mixing, mastering or uploading audio."""
import argparse
import math
import re
import sys
from pathlib import Path
from engine.production import lyrics,project
from neural.model_manager import Manager

ROOT=Path(__file__).resolve().parent
FORMATS={".wav",".mp3",".flac",".m4a",".ogg",".opus",".aiff",".aif"}
SETUP="python setup_neural.py --models whisper --accept-model-terms"

def transcribe(source,output=None,language="es",title=None,offset=0.,manager=None):
    source=Path(source).expanduser().resolve()
    if not source.is_file() or source.suffix.lower() not in FORMATS:
        raise ValueError("Provide a local audio file (preferably the isolated vocal WAV)")
    if not math.isfinite(offset):raise ValueError("Offset must be a finite number")
    if not re.fullmatch(r"(auto|[a-z]{2,3})",language):
        raise ValueError("Language must be auto or an ISO language code, e.g. es")
    source_hash=project.digest(source)
    name=project.safe_name(source.stem)
    root=(Path(output).expanduser().resolve() if output is not None else
          ROOT/"output"/"lyrics"/f"{name}-{source_hash[:12]}-{language}")
    root.mkdir(parents=True,exist_ok=True)
    old=lyrics.read_meta(root/"LETRA_STATUS.json")
    if old.get("source_sha256") and old["source_sha256"]!=source_hash:
        raise ValueError("Output belongs to another audio file; choose a different --output")
    if old.get("status")=="transcribed" and old.get("requested_language")!=language:
        raise ValueError("Output belongs to another transcription language; choose a different --output")
    # Never overwrite the source, even if it has an unusual name or location.
    if source in [(root/n).resolve() for n in ("LETRA.txt","LETRA_STATUS.json")]:
        raise ValueError("Output conflicts with the source")
    # A fresh report per invocation avoids stale timestamps and preserves previous results.
    reports=root/"reports"
    reports.mkdir(exist_ok=True)
    for i in range(1,10000):
        report=reports/f"v{i:03d}"
        try:report.mkdir();break
        except FileExistsError:continue
    else:raise RuntimeError("No available lyric report revision")
    manager=manager if manager is not None else Manager()
    data,text=lyrics.generate(root,report,title or source.stem,source,offset,manager,True,language)
    return data,text,root,report

def main(argv=None,manager=None):
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source",help="Original vocal WAV or other local audio")
    parser.add_argument("-o","--output",help="Output directory; default is output/lyrics/<source-hash-language>")
    parser.add_argument("--language",default="es",help="Default: es. Use auto to detect language.")
    parser.add_argument("--title",help="Optional title; defaults to source filename")
    parser.add_argument("--offset",type=float,default=0.,help="Subtitle timeline offset in seconds")
    args=parser.parse_args(argv)
    try:
        data,text,root,report=transcribe(args.source,args.output,args.language,args.title,args.offset,manager)
    except (OSError,ValueError,RuntimeError) as e:
        print(f"Error: {e}",file=sys.stderr)
        return 1
    print(f"Status: {data['status']}")
    print(f"TXT: {root/'LETRA.txt'}")
    print(f"JSON: {report/'LYRICS.json'}")
    if data.get("status")=="transcribed":
        for key in ("lrc","srt"):
            if data.get(key):print(f"{key.upper()}: {root/data[key]}")
        print("Review recognized lyrics before publishing.")
        print(text)
        return 0
    if data.get("status")=="provided":
        print("Existing artist-edited lyrics preserved; timestamps not regenerated.")
        print(text)
        return 0
    print(f"Transcription pending: {data.get('reason','No reliable segments')}",file=sys.stderr)
    print(f"If Whisper is missing, install it first: {SETUP}",file=sys.stderr)
    return 2

if __name__=="__main__":raise SystemExit(main())
