"""Render a trusted two-track .rxxmprj to a separate PRO version.
Run from any directory: python scripts/render_pro.py projects/.../song.rxxmprj
"""
import argparse
import hashlib
import json
import sys
import tempfile
from pathlib import Path

sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from engine.ffmpeg import ff,input_args,probe,require_tools
from engine.analyzer import loudness
from engine.normalize import normalize,length_filter
from engine.exporter import export,CODECS
from effects.pro import (pitch_correction,transient_shaper,silence_guard,dynamic_unmasking,
                         reference_matching,spectral_denoise,parallel_compression,
                         analog_saturation,stereo_ms_eq,oversampling_clipper)
from effects.pro.config import settings

def resolve(root,rel):
    p=(root/rel).resolve()
    if not p.is_relative_to(root):raise ValueError("Path outside project")
    return p

def digest(path):
    with path.open("rb") as f:
        h=hashlib.sha256()
        for data in iter(lambda:f.read(1048576),b""):h.update(data)
    return h.hexdigest()

def filter_file(src,dest,filt,rate):
    ff([*input_args(src),"-map","0:a:0","-af",filt,"-ar",rate,"-ac",2,"-c:a","pcm_f32le",str(dest)])

def track_fx(role,p):
    return [*spectral_denoise.filters(p["denoise_db"],p["noise_floor"]),
            *parallel_compression.filters(p["parallel_mix"]),
            *analog_saturation.filters(p["saturation_db"]),
            *stereo_ms_eq.filters(p["mid_db"],p["side_db"],2),
            *oversampling_clipper.filters(p["clipper"])]

def render(manifest,pitch=None,key=None,reference=None,fx=None):
    require_tools()
    manifest=Path(manifest).resolve();root=manifest.parent
    p=json.loads(manifest.read_text(encoding="utf-8"))
    if [t["id"] for t in p["tracks"]]!=["vocal","beat"]:
        raise ValueError("Two-track vocal + beat session required")
    rate=int(p["sample_rate"]);samples=int(p["length_samples"])
    if rate not in (44100,48000,88200,96000) or not 0<samples<=3600*rate:
        raise ValueError("Unsupported timeline")
    if any(p.get("alignment",{}).get(k,0)!=0 for k in ("vocal_offset_samples","beat_offset_samples")):
        raise ValueError("Nonzero track offsets not yet supported by PRO renderer")
    prior=p.get("pro",{})
    pitch=pitch if pitch is not None else prior.get("pitch","off")
    key=key if key is not None else prior.get("pitch_key","auto")
    if pitch not in pitch_correction.MODES:raise ValueError("Invalid pitch mode")
    pitch_correction.parse_key(key)
    user_fx=fx if fx is not None else prior.get("overrides",{})
    cfg={role:settings(role,"urban",user_fx.get(role,{})) for role in ("vocal","beat","mix")}
    unknown=set(user_fx)-set(cfg)
    if unknown:raise ValueError("Unknown FX role")
    ref=reference if reference is not None else prior.get("reference")
    if ref:
        ref=Path(ref)
        if ref.is_absolute():raise ValueError("Reference must be a path relative to the project")
        ref_path=resolve(root,ref)
        ref=str(ref)
        if reference is None and prior.get("reference_sha256") and digest(ref_path)!=prior["reference_sha256"]:
            raise ValueError("Reference changed")
    else:ref_path=None
    out=resolve(root,"exports/pro");out.mkdir(parents=True,exist_ok=True)
    dest_manifest=resolve(root,p["project"]+"_PRO.rxxmprj")
    report={"engine":"0.2.0","pitch":pitch,"pitch_key":key,"reference":ref,
            "reference_sha256":digest(ref_path) if ref_path else None,
            "overrides":user_fx,"settings":cfg,"tracks":{},"outputs":{}}
    with tempfile.TemporaryDirectory(prefix="rxx-pro-") as d:
        tmp=Path(d); originals=[]; ready=[]
        for t in p["tracks"]:
            role=t["id"];src=resolve(root,t["source"])
            if digest(src)!=t["sha256"]:raise ValueError("Original changed: "+str(src))
            decoded=tmp/(role+"-decoded.wav")
            filter_file(src,decoded,length_filter(samples,rate),rate)
            originals.append(decoded);current=decoded
            detail={"pitch":{"mode":"off","applied":False},"transient":None}
            if role=="vocal" and pitch!="off":
                tuned=tmp/"vocal-tuned.wav"
                detail["pitch"]=pitch_correction.apply(current,tuned,rate,2,samples,pitch,key)
                current=tuned
            if cfg[role]["transient"]>0:
                shaped=tmp/(role+"-transient.wav")
                detail["transient"]=transient_shaper.apply(current,shaped,rate,2,cfg[role]["transient"])
                current=shaped
            effected=tmp/(role+"-effects.wav")
            # Retain the source session's EQ and other creative choices; apply PRO additions.
            graph=",".join([t["filter"],*track_fx(role,cfg[role]),length_filter(samples,rate)])
            filter_file(current,effected,graph,rate)
            measured=loudness(effected)
            if measured["input_i"] is None:raise ValueError("Silent track: "+role)
            gain=min(18.,float(t["target_lufs"])-measured["input_i"])
            balanced=tmp/(role+"-balanced.wav")
            filter_file(effected,balanced,f"volume={gain:.5f}dB,"+length_filter(samples,rate),rate)
            detail.update(filter=graph,gain_db=gain,measured=measured)
            report["tracks"][role]=detail;ready.append(balanced)
        raw=tmp/"mix.wav"
        graph=dynamic_unmasking.graph(cfg["mix"]["unmask"])
        ff([*input_args(ready[0]),*input_args(ready[1]),"-filter_complex",graph,
            "-map","[out]","-ar",rate,"-c:a","pcm_f32le",str(raw)])
        bus=tmp/"bus.wav";filters=[]
        report["reference_matching"]=None
        if ref_path:
            filters,report["reference_matching"]=reference_matching.match(raw,ref_path,cfg["mix"]["reference_strength"])
        filters+=track_fx("mix",{**cfg["mix"],"denoise_db":0})
        graph_bus=",".join([*filters,length_filter(samples,rate)])
        filter_file(raw,bus,graph_bus,rate)
        report["mix_filter"]=graph;report["bus_filter"]=graph_bus
        if cfg["mix"]["transient"]>0:
            shaped=tmp/"bus-transient.wav"
            report["bus_transient"]=transient_shaper.apply(bus,shaped,rate,2,cfg["mix"]["transient"])
            bus=shaped
        normalized=tmp/"normalized.wav";target=p["master"]["target_lufs"];ceiling=p["master"]["ceiling_dbtp"];lra=p["master"]["lra"]
        report["normalization"]=normalize(bus,normalized,target,ceiling-.2,lra,rate,samples)
        report["silence_guard"]={"enabled":False}
        if cfg["mix"]["silence_guard"]:
            guarded=tmp/"guarded.wav"
            report["silence_guard"]=silence_guard.apply(originals,normalized,guarded,rate,2)
            normalized=guarded
        for old in p["exports"]:
            fmt=Path(old["path"]).suffix.lstrip(".")
            if fmt not in CODECS:raise ValueError("Unsupported export")
            dest=out/(Path(p["project"]).name+"_RYANEXX_PRO."+fmt)
            measured,gain=export(normalized,dest,fmt,rate,ceiling,target,lra)
            report["outputs"][fmt]={"path":str(dest.relative_to(root)),"metrics":measured,
                                   "gain_correction_db":gain,"audio":probe(dest)}
    p["pro"]=report
    p["pro"]["source_manifest"]=prior.get("source_manifest",manifest.name)
    dest_manifest.write_text(json.dumps(p,ensure_ascii=False,indent=2)+"\n",encoding="utf-8")
    return dest_manifest

if __name__=="__main__":
    a=argparse.ArgumentParser(description=__doc__)
    a.add_argument("project")
    a.add_argument("--pitch",choices=tuple(pitch_correction.MODES))
    a.add_argument("--key")
    a.add_argument("--reference",help="Reference audio path relative to the project")
    a.add_argument("--fx-config",help="JSON object with vocal/beat/mix overrides")
    args=a.parse_args()
    print(render(args.project,args.pitch,args.key,args.reference,
          json.loads(Path(args.fx_config).read_text(encoding="utf-8")) if args.fx_config else None))
