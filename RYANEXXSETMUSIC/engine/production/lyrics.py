"""Transcribe the original lead once, preserve user corrections, and archive each revision."""
import json,math,os,shutil
from pathlib import Path
from .project import digest,save

NOTICE="[Letra pendiente de transcripción. No se generó texto de la interpretación.]\n"
REVIEW="Transcripción automática de la voz original; revisar palabras, repeticiones y nombres antes de publicar."
def atomic_text(path,text):
    tmp=path.with_suffix(path.suffix+".tmp")
    tmp.write_text(text,encoding="utf-8");os.replace(tmp,path)

def read_meta(path):
    try:return json.loads(path.read_text(encoding="utf-8"))
    except (OSError,ValueError):return {}

def format_text(title,segments):
    lines=[title,"Letra — transcripción automática de la voz original",""]
    last=None
    for s in segments:
        if last is not None and s["start"]-last>1.8:lines.append("")
        lines.append(s["text"])
        last=s["end"]
    return "\n".join(lines).rstrip()+"\n"

def make_lrc(segments,offset):
    lines=[]
    for s in segments:
        cs=max(0,round((s["start"]+offset)*100))
        m,rest=divmod(cs,6000);sec,fraction=divmod(rest,100)
        lines.append(f"[{m:02d}:{sec:02d}.{fraction:02d}]{s['text']}")
    return "\n".join(lines)+"\n"

def srt_timestamp(ms):
    h,rest=divmod(ms,3600000)
    m,rest=divmod(rest,60000)
    sec,ms=divmod(rest,1000)
    return f"{h:02d}:{m:02d}:{sec:02d},{ms:03d}"

def make_srt(segments,offset=0.):
    if not math.isfinite(offset):raise ValueError("Nonfinite subtitle offset")
    lines=[]
    for s in valid_segments(segments):
        start=max(0,round((s["start"]+offset)*1000))
        end=round((s["end"]+offset)*1000)
        if end<=0:continue
        end=max(start+1,end)
        lines.append(f"{len(lines)+1}\n{srt_timestamp(start)} --> {srt_timestamp(end)}\n{s['text']}")
    return "\n\n".join(lines)+("\n" if lines else "")

def valid_segments(rows):
    clean=[]
    for s in rows:
        try:
            start,end=float(s["start"]),float(s["end"]);text=" ".join(s["text"].split())
            if not text or not math.isfinite(start) or not math.isfinite(end) or start<0 or end<=start:continue
            clean.append({**s,"start":start,"end":end,"text":text})
        except (KeyError,TypeError,ValueError):continue
    return sorted(clean,key=lambda s:s["start"])

def generate(root,reports,title,source,offset_seconds,manager,enabled=True,language="auto"):
    root,reports,source=Path(root),Path(reports),Path(source)
    target=root/"LETRA.txt";meta_path=root/"LETRA_STATUS.json"
    old=read_meta(meta_path);source_hash=digest(source)
    exists=target.is_file();current_hash=digest(target) if exists else None
    # Any pre-existing or edited non-placeholder lyric is authoritative; never overwrite it.
    edited=exists and current_hash!=old.get("text_sha256") and target.read_text(encoding="utf-8").strip()!=NOTICE.strip()
    reusable=exists and current_hash==old.get("text_sha256") and old.get("status")=="transcribed" and old.get("source_sha256")==source_hash and old.get("requested_language")==language
    if edited or (exists and current_hash==old.get("text_sha256") and old.get("status")=="provided"):
        data={"status":"provided","source":"existing user text","review_required":False,
              "note":"Existing text preserved; no ASR timestamps assumed","segments":[]}
    elif reusable:
        data=dict(old);data["reused"]=True
    else:
        r={"status":"bypassed","reason":"Neural transcription disabled"}
        if enabled:
            try:r=manager.run("whisper",{"source":str(source.resolve()),"language":language})
            except Exception as e:r={"status":"fallback","reason":str(e)}
        segments=valid_segments(r.get("segments",[])) if r.get("status")=="applied" else []
        if segments:
            atomic_text(target,format_text(title,segments))
            data={"status":"transcribed","source":"original lead vocal","review_required":True,"note":REVIEW,
                  "model":r.get("model"),"backend":"whisper","package_version":r.get("package_version"),
                  "ctranslate2_version":r.get("ctranslate2_version"),"weight_hashes":r.get("weight_hashes",{}),
                  "language":r.get("language"),"language_probability":r.get("language_probability"),
                  "segments":segments,"uncertain_segments":sum(bool(s.get("review")) for s in segments)}
        else:
            # Preserve an earlier valid lyric even if retranscription is unavailable.
            if exists and target.read_text(encoding="utf-8").strip()!=NOTICE.strip():
                data=dict(old) if old.get("status")=="transcribed" else {"status":"provided","segments":[]}
                data["retry_status"]=r.get("status")
                data["retry_reason"]=r.get("reason","No speech recognized")
            else:
                atomic_text(target,NOTICE)
                data={"status":"pending","backend_status":r.get("status"),
                      "reason":r.get("reason","No speech recognized or no reliable segments"),"review_required":True,
                      "segments":[]}
    data["source_sha256"]=source_hash;data["text_sha256"]=digest(target)
    data["requested_language"]=language
    data["file"]="LETRA.txt"
    data["timeline_offset_seconds"]=float(offset_seconds)
    data["timestamps_note"]="Segment times estimated from original voice, shifted to project timeline in LRC/SRT. Not word-level karaoke."
    segments=data.get("segments",[]) if data.get("status")=="transcribed" else []
    if segments:
        atomic_text(reports/"LETRA.lrc",make_lrc(segments,offset_seconds))
        data["lrc"]=str((reports/"LETRA.lrc").relative_to(root))
        atomic_text(reports/"LETRA.srt",make_srt(segments,offset_seconds))
        data["srt"]=str((reports/"LETRA.srt").relative_to(root))
    else:
        data.pop("lrc",None)
        data.pop("srt",None)
    shutil.copyfile(target,reports/"LETRA.txt")
    save(meta_path,data);save(reports/"LYRICS.json",data)
    return data,target.read_text(encoding="utf-8")
