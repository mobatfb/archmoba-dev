"""Immutable input copies and versioned, hash-verified session manifests."""
import hashlib,json,re,shutil,zipfile,os
from datetime import datetime,timezone
from pathlib import Path
from engine.ffmpeg import local_input
from .supports import SUPPORT_PATTERN

def digest(path):
    h=hashlib.sha256()
    with Path(path).open("rb") as f:
        for b in iter(lambda:f.read(1024*1024),b""):h.update(b)
    return h.hexdigest()

def safe_name(name):
    return re.sub(r"[^A-Za-z0-9_-]+","_",name).strip("_")[:80] or "RYANEXX_PROJECT"

def resolve(root,rel):
    p=(root/rel).resolve()
    if not p.is_relative_to(root.resolve()):raise ValueError("Path outside project")
    return p

def copy_input(root,source,label):
    source=local_input(source);p=root/"originals"/(label+source.suffix.lower())
    shutil.copy2(source,p)
    return {"path":str(p.relative_to(root)),"original_name":source.name,"sha256":digest(p),"bytes":p.stat().st_size}

def create(projects,vocal,beat,name=None,extras=(),reference=None):
    vocal=local_input(vocal);beat=local_input(beat)
    if vocal.suffix.lower()!=".wav" or beat.suffix.lower()!=".mp3":
        raise ValueError("Default inputs: vocal WAV and instrumental MP3")
    if len(extras)>12:raise ValueError("Maximum 12 optional extra tracks")
    allowed={"backing","adlib","harmony","drums","bass","other"}
    if any(role not in allowed for role,_ in extras):raise ValueError("Unknown extra track role")
    inputs=[local_input(p) for _,p in extras]
    if len(set([vocal,beat,*inputs]))!=len(inputs)+2:raise ValueError("Duplicate audio input")
    projects=Path(projects).resolve();projects.mkdir(parents=True,exist_ok=True)
    name=safe_name(name or vocal.stem);root=projects/name;i=2
    while True:
        try:root.mkdir();break
        except FileExistsError:root=projects/(name+"_"+str(i));i+=1
    (root/"originals").mkdir();(root/"exports").mkdir();(root/"reports").mkdir()
    tracks=[]
    for j,(role,src) in enumerate([("vocal",vocal),("beat",beat),*extras]):
        support=(role=="backing" and SUPPORT_PATTERN.fullmatch(Path(src).name) is not None)
        label=Path(src).stem if support else f"{j+1:02d}_{role}"
        if support and (root/"originals"/(label+".wav")).exists():raise ValueError("Duplicate support filename")
        tracks.append({"id":f"track{j+1}","role":role,"support_voice":support,**copy_input(root,src,label)})
    ref=copy_input(root,reference,"reference") if reference else None
    p={"schema":"rxxmprj/2.0","engine":"0.5.2","project":root.name,
       "created_utc":datetime.now(timezone.utc).isoformat(),"tracks":tracks,"reference":ref,
       "revisions":[],"status":"inputs_ready"}
    manifest=root/(root.name+".rxxmprj");save(manifest,p)
    return manifest,p

def save(path,data):
    path=Path(path);tmp=path.with_suffix(path.suffix+".tmp")
    tmp.write_text(json.dumps(data,indent=2,ensure_ascii=False,allow_nan=False)+"\n",encoding="utf-8")
    os.replace(tmp,path)

def load(manifest):
    manifest=Path(manifest).resolve();p=json.loads(manifest.read_text(encoding="utf-8"))
    if p.get("schema")!="rxxmprj/2.0":raise ValueError("Requires autonomous studio session v2")
    root=manifest.parent
    for entry in p["tracks"]+([p["reference"]] if p.get("reference") else []):
        f=resolve(root,entry["path"])
        if digest(f)!=entry["sha256"]:raise ValueError("Original changed: "+f.name)
    return manifest,p

def new_revision(root):
    for i in range(1,10000):
        name=f"v{i:03d}";out=root/"exports"/name
        try:out.mkdir(parents=True);return name,out
        except FileExistsError:continue
    raise RuntimeError("No available revision")

def archive(manifest,revision):
    root=Path(manifest).resolve().parent;out=root/"exports"/revision
    dest=out/(root.name+"_"+revision+"_PROJECT.zip")
    # Keep archive outside the set of files that will be added.
    files=[Path(manifest),root/"VISUALIZADOR_PROYECTO.html",root/"LETRA.txt",root/"LETRA_STATUS.json",root/"COVER.jpg",*sorted((root/"originals").rglob("*")),
           *sorted(out.rglob("*")),*sorted((root/"reports"/revision).rglob("*"))]
    with zipfile.ZipFile(dest,"w",compression=zipfile.ZIP_DEFLATED,compresslevel=3,allowZip64=True) as z:
        for p in files:
            if p.is_file() and p!=dest and p.suffix!=".zip":z.write(p,arcname=str(Path(root.name)/p.relative_to(root)))
    return dest
