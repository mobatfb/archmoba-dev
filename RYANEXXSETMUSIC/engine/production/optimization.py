"""Finite candidate search, gain staging, masking/balance and final safeguards."""
from pathlib import Path
import numpy as np
from engine.ffmpeg import ff,input_args
from engine.normalize import normalize,length_filter
from engine.pcm import decode_raw,levels
from effects.pro import oversampling_clipper,silence_guard,reference_matching
from effects.studio import dynamics,automation
from .multitrack import write,mix,RATE
from .quality import measure,rank,verdict
from . import vocal_balance

def balance_proxy(vocal,beat,tmp):
    v=decode_raw(vocal,tmp/"bal-v.raw",RATE,2);b=decode_raw(beat,tmp/"bal-b.raw",RATE,2)
    a=levels(v,RATE//10);z=levels(b,RATE//10);del v,b
    n=min(len(a),len(z));a=a[:n];z=z[:n];active=(a>max(.001,np.percentile(a,85)*.25))&(z>.001)
    if not np.any(active):return None
    return float(20*np.log10(np.sqrt(np.mean(a[active]**2))/max(np.sqrt(np.mean(z[active]**2)),1e-12)))

def candidate_specs(cfg,count,style):
    # Balance, presence-band ducking, and loudness varied independently.
    raw=[(0.,0.,0.),(-1.5,-.08,0.),(-2.5,-.12,0.),(.7,.03,-1.),(-.5,-.05,-2.),
         (-3.,-.15,-.5),(1.0,.04,-1.),(-1.,-.04,.6)]
    return [{"vocal_gain_db":a,"unmask":float(np.clip(cfg["unmask"]+b,0,.45)),
             "target_lufs":max(-16,min(-10,cfg["target_lufs"]+c)),
             "balance_policy":vocal_balance.policy(style),
             "repair":i>=4} for i,(a,b,c) in enumerate(raw[:count])]

def optimize(prepared,originals,tmp,cfg,samples,style,reference=None,count=5,specs=None):
    tmp=Path(tmp);candidates=[];best=None
    specs=specs or candidate_specs(cfg,count,style)
    ceiling=cfg["ceiling_dbtp"]
    for i,spec in enumerate(specs):
        folder=tmp/f"candidate{i+1}";folder.mkdir()
        tracks=[]
        for j,(role,path) in enumerate(prepared):
            if role in ("vocal","backing","adlib","harmony") and spec["vocal_gain_db"]:
                shifted=write(path,folder/f"v{j}.wav",f'volume={spec["vocal_gain_db"]:.4f}dB')
                tracks.append((role,shifted))
            else:tracks.append((role,path))
        # Old revisions have no balance_policy: keep their legacy replay path.
        policy=spec.get("balance_policy")
        raw,graph,support_mix=mix(tracks,folder,spec["unmask"],samples,policy)
        q0=measure(raw,cfg["target_lufs"],ceiling)
        balance_report=support_mix.get("vocal_balance")
        if balance_report:
            ratio=balance_report["final"].get("overall_db")
        else:
            ratio=balance_proxy(folder/"vocals.wav",folder/"instrumental.wav",folder)
        gain=min(0.,-4-q0["loudness"]["input_tp"]) if q0["loudness"]["input_tp"] is not None else 0.
        ref_filters=[];ref_report=None
        if reference:ref_filters,ref_report=reference_matching.match(raw,reference,cfg["reference_strength"])
        clip=0. if spec["repair"] else cfg["clipper"]
        ratio_glue=1.15 if spec["repair"] else cfg["glue_ratio"]
        busgraph=",".join([f"volume={gain:.5f}dB",*ref_filters,dynamics.glue(ratio_glue),
                          *oversampling_clipper.filters(clip),length_filter(samples,RATE)])
        bus=write(raw,folder/"bus.wav",busgraph)
        stereo_report=None
        if q0["mono_loss_db"]<-2.0 and cfg.get("stereo",0):
            narrowed=folder/"stereo.wav";stereo_report=dynamics.stereo_control(bus,narrowed,RATE,max(.65,cfg["stereo"]) if spec["repair"] else cfg["stereo"]);bus=narrowed
        auto_report=None
        if cfg.get("automation"):
            dest=folder/"auto-master.wav";auto_report=automation.apply(bus,dest,RATE,"master",.2);bus=dest
        normal=folder/"normal.wav"
        norm=normalize(bus,normal,spec["target_lufs"],ceiling-.25,11,RATE,samples)
        guarded=folder/"guarded.wav";guard=silence_guard.apply(originals,normal,guarded,RATE,2)
        # Export validation follows; this score only evaluates unquantized master.
        q=measure(guarded,cfg["target_lufs"],ceiling)
        qc=verdict(q,ceiling,cfg["target_lufs"],samples)
        desired=1.5 if style=="spoken_or_rap" else .7
        if balance_report:
            balance_cost=vocal_balance.penalty(balance_report["final"],policy)
            qc["warnings"].extend(balance_report["warnings"])
        else:
            balance_cost=.22*abs(ratio-desired) if ratio is not None else 0.
        score=rank(q,q0,cfg["target_lufs"],ceiling)+balance_cost
        if not qc["technical_pass"]:score+=10000
        result={"index":i+1,"settings":spec,"score":float(score),"qc":qc,"metrics":q,
                "premix_metrics":q0,"vocal_to_beat_rms_db":ratio,"vocal_balance":balance_report,"balance_score":balance_cost,"gain_staging_db":gain,
                "mix_graph":graph,"support_mix":support_mix,"bus_graph":busgraph,"reference_matching":ref_report,"normalization":norm,
                "stereo":stereo_report,"automation":auto_report,"silence_guard":guard}
        candidates.append(result)
        if qc["technical_pass"] and (best is None or score<best[0]):
            best=(score,guarded,result,folder)
    if best is None:raise RuntimeError("All candidates failed technical QC; no release exported")
    return best[1],best[2],candidates,best[3]
