"""Embed the studio cover without encoding or modifying audio samples."""
import base64,hashlib,io,json,shutil
from pathlib import Path
from PIL import Image
from mutagen.id3 import APIC
from mutagen.mp3 import MP3
from mutagen.flac import FLAC,Picture
from mutagen.wave import WAVE

ROOT=Path(__file__).resolve().parents[1]
FORMATS={".mp3",".flac",".wav"}
DESCRIPTION="RYANEXXSETMUSIC - Autonomous Studio"

def cover_info(path):
    path=Path(path)
    if not path.is_file() or not 0<path.stat().st_size<=10*1024*1024:
        raise ValueError("Cover missing or exceeds 10 MiB")
    data=path.read_bytes()
    with Image.open(io.BytesIO(data)) as im:
        w,h=im.size
        if im.format!="JPEG" or w!=h or not 256<=w<=4096:
            raise ValueError("Cover must be a square JPEG, 256-4096 pixels")
        im.verify()
    return {"sha256":hashlib.sha256(data).hexdigest(),"mime_type":"image/jpeg","width":w,"height":h,
            "bytes":len(data),"description":DESCRIPTION}

def default_cover():
    cfg=json.loads((ROOT/"config"/"default_cover.json").read_text(encoding="utf-8"))
    path=(ROOT/cfg["default_cover"]).resolve()
    if not path.is_relative_to(ROOT):raise ValueError("Invalid default cover path")
    info=cover_info(path)
    if any(info[k]!=cfg[k] for k in ("sha256","width","height","mime_type")):
        raise RuntimeError("Default cover does not match verified asset configuration")
    return path

def project_cover(root,reports):
    root=Path(root);reports=Path(reports)
    path=root/"COVER.jpg"
    if not path.exists():shutil.copyfile(default_cover(),path)
    info=cover_info(path)
    snapshot=reports/"COVER.jpg"
    shutil.copyfile(path,snapshot)
    return snapshot,{**info,"file":"COVER.jpg","revision_copy":str(snapshot.relative_to(root))}

def read_cover(path):
    path=Path(path);ext=path.suffix.lower()
    if ext==".flac":
        entries=[p for p in FLAC(path).pictures if p.type==3]
    elif ext in (".mp3",".wav"):
        f=MP3(path) if ext==".mp3" else WAVE(path)
        entries=[p for p in f.tags.getall("APIC") if p.type==3] if f.tags else []
    else:raise ValueError("Unsupported cover format")
    if len(entries)!=1:raise RuntimeError("Expected exactly one embedded front cover")
    pic=entries[0]
    return {"sha256":hashlib.sha256(pic.data).hexdigest(),"mime_type":pic.mime,"bytes":len(pic.data),
            "embedded":True,"metadata_format":"FLAC PICTURE" if ext==".flac" else "ID3 APIC"}

def embed(path,cover_path=None):
    path=Path(path);ext=path.suffix.lower()
    cover_path=Path(cover_path) if cover_path is not None else default_cover()
    info=cover_info(cover_path);data=cover_path.read_bytes()
    if ext==".flac":
        f=FLAC(path);others=[p for p in f.pictures if p.type!=3];f.clear_pictures()
        for p in others:f.add_picture(p)
        picture=Picture();picture.type=3;picture.mime="image/jpeg";picture.desc=DESCRIPTION
        picture.width=info["width"];picture.height=info["height"];picture.depth=24;picture.colors=0;picture.data=data
        f.add_picture(picture);f.save()
    elif ext in (".mp3",".wav"):
        f=MP3(path) if ext==".mp3" else WAVE(path)
        if f.tags is None:f.add_tags()
        for p in list(f.tags.getall("APIC")):
            if p.type==3:del f.tags[p.HashKey]
        f.tags.add(APIC(encoding=3,mime="image/jpeg",type=3,desc=DESCRIPTION,data=data))
        f.save(v2_version=3)
    else:raise ValueError("Unsupported cover format")
    verified=read_cover(path)
    if verified["sha256"]!=info["sha256"]:raise RuntimeError("Embedded cover verification failed")
    return {**info,**verified}

def data_url(path):
    return "data:image/jpeg;base64,"+base64.b64encode(Path(path).read_bytes()).decode("ascii")
