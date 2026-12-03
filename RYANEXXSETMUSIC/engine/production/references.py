"""Select only explicitly approved local references; verify actual hash."""
import json,math
from pathlib import Path
from engine.production.project import digest
from engine.analyzer import band_energy,loudness
ROOT=Path(__file__).resolve().parents[2]/"references"
def select(beat,descriptor,folder=ROOT):
    folder=Path(folder).resolve();catalog=folder/"approved.json"
    if not catalog.is_file():return None,{"status":"bypassed","reason":"No approved reference catalog"}
    rows=json.loads(catalog.read_text());best=None
    a=band_energy(beat)
    for row in rows:
        if not row.get("approved_for_processing") or not row.get("license_note"):continue
        p=(folder/row["file"]).resolve()
        if not p.is_relative_to(folder) or not p.is_file() or digest(p)!=row.get("sha256"):continue
        try:
            b=band_energy(p);m=loudness(p)
            if m["input_i"] is None:continue
            score=sum(abs((a[k]-a["mid"])-(b[k]-b["mid"])) for k in ("low","high"))
            if row.get("genre_hint")==descriptor.get("genre_hint"):score-=2
            if best is None or score<best[0]:best=(score,p,row)
        except (OSError,ValueError,RuntimeError):continue
    if not best:return None,{"status":"bypassed","reason":"No matching verified licensed reference"}
    score,p,row=best
    return p,{"status":"selected","file":p.name,"sha256":digest(p),"score":score,"license_note":row["license_note"]}
