"""One-call production from vocal WAV + beat MP3, with reproducible sessions."""
import copy,json,shutil,tempfile
from pathlib import Path
from engine.ffmpeg import require_tools,probe,ff,input_args,run
from engine.intelligence.analyze import inspect,compact
from engine.intelligence.decision import plan
from engine.intelligence.advanced import describe,sections,masking
from engine.normalize import length_filter
from effects.pro.pitch_correction import MODES,parse_key
from . import project,quality,neural,stems,supports
from .multitrack import RATE,decoded,aligned,process_track,write
from .optimization import optimize
from .release import release
from .visual_summary import build as build_visual
from .html_visualizer import render as render_visual

def log(text):print(text,flush=True)

def produce(manifest,pitch=None,key=None,candidates=5,separation="auto",neural_model=None,replay=False):
    require_tools()
    manifest,p=project.load(manifest);root=manifest.parent
    if not 1<=candidates<=8:raise ValueError("Candidate count must be 1..8")
    if separation not in ("auto","on","off"):raise ValueError("Invalid separation mode")
    last=p["revisions"][-1] if replay and p["revisions"] else None
    if replay and not last:raise ValueError("No prior revision")
    if last and last.get("neural",{}).get("status")=="applied":
        if not neural_model or project.digest(neural_model)!=last["neural"]["model_sha256"]:
            raise ValueError("Replay requires same neural model")
    name,out=project.new_revision(root);reports=root/"reports"/name;reports.mkdir(parents=True)
    ref=project.resolve(root,p["reference"]["path"]) if p.get("reference") else None
    try:
        with tempfile.TemporaryDirectory(prefix="rxx-auto-") as d:
            tmp=Path(d);paths=[];analyses=[]
            for i,t in enumerate(p["tracks"]):
                src=project.resolve(root,t["path"]);role="vocal" if t["role"] in ("vocal","backing","adlib","harmony") else "beat"
                log("Analyzing "+t["id"]+" "+t["role"]);a=inspect(src,role)
                if a["loudness"]["input_i"] is None and t["role"] not in ("backing","adlib","harmony"):raise ValueError("Unmeasurable track: "+t["id"])
                paths.append(decoded(src,tmp/f"decoded{i}.wav"));analyses.append(a)
            v,b=analyses[:2]
            advanced={"descriptors":describe(v,b),"sections":sections(b),"masking":masking(v,b)}
            choice=copy.deepcopy(last["plan"]) if last else plan(v,b)
            if not last:
                choice["mix"]["unmask"]=min(.75,max(.25,choice["mix"]["unmask"]+.25*(advanced["masking"]["overlap_index"]-.35)))
            vp=choice["tracks"]["vocal"]
            if not replay and pitch is not None:
                if pitch not in MODES:raise ValueError("Unknown pitch mode")
                vp["pitch"]=pitch
            if not replay and key is not None:vp["key"]=key
            elif not replay and pitch and pitch!="off" and vp["key"]=="chromatic":vp["key"]=choice["key"]["key"]
            parse_key(vp["key"])
            # Move both onto a common nonnegative origin; never truncate an original.
            offset=round(vp["offset_ms"]*RATE/1000);base=max(0,-offset)
            offsets=[base+offset,base]+[base+offset if t["role"] in ("backing","adlib","harmony") else base for t in p["tracks"][2:]]
            lengths=[int(probe(path)["duration_ts"]) for path in paths]
            samples=max(n+o for n,o in zip(lengths,offsets))
            original=[];prepared=[];track_reports={}
            for i,(t,path,delay) in enumerate(zip(p["tracks"],paths,offsets)):
                original.append(aligned(path,tmp/f"aligned{i}.wav",samples,delay))
            # Neural de-noise only when the measurement indicates background noise.
            current_vocal=original[0]
            nreport={"status":"bypassed","reason":"No need detected or model not supplied"}
            if neural_model and (vp["denoise_db"]>=4 or (last and last.get("neural",{}).get("status")=="applied")):
                dest=tmp/"neural.wav";nreport=neural.enhance(current_vocal,dest,RATE,samples,neural_model)
                if nreport["status"]=="applied":current_vocal=dest;vp["denoise_db"]=min(3,vp["denoise_db"])
            if last:
                want_stems=last.get("separation",{}).get("status")=="separated"
            else:
                want_stems=separation=="on" or (separation=="auto" and advanced["masking"]["overlap_index"]>.5)
            separated,sreport=stems.separate(project.resolve(root,p["tracks"][1]["path"]),tmp/"separation",want_stems)
            if last and want_stems and not separated:raise RuntimeError("Replay requires the same separation backend/model")
            jobs=[("vocal",current_vocal,vp,p["tracks"][0]["id"])]
            if separated:
                # Keep all stems; use measured relative loudness to avoid normalizing each to equal level.
                beat_lufs=b["loudness"]["input_i"];target=choice["tracks"]["beat"]["gain_target_lufs"]
                for j,(role,path) in enumerate(separated):
                    aligned_stem=aligned(path,tmp/f"stem{j}.wav",samples,offsets[1])
                    sc={**choice["tracks"]["beat"],"role":role,"gain_db":max(-24,min(16,target-beat_lufs))}
                    if role not in ("drums",):sc["transient"]=0.
                    if role!="bass":sc["sub_db"]=0.
                    jobs.append((role,aligned_stem,sc,"stem_"+role))
            else:jobs.append(("beat",original[1],choice["tracks"]["beat"],p["tracks"][1]["id"]))
            support_indices=[i for i,t in enumerate(p["tracks"]) if t["role"] in ("backing","adlib","harmony") and analyses[i]["loudness"]["input_i"] is not None]
            for i,t in enumerate(p["tracks"][2:],2):
                role=t["role"]
                if role in ("backing","adlib","harmony"):
                    if i not in support_indices:
                        track_reports[t["id"]]={"role":role,"processing":{"status":"bypassed","reason":"Silent support; original retained"}}
                        continue
                    saved=(last or {}).get("tracks",{}).get(t["id"],{}).get("config")
                    cfg=copy.deepcopy(saved) if saved else supports.configure(analyses[i],b,vp,support_indices.index(i),len(support_indices),pitch)
                    cfg["role"]=role
                else:
                    cfg=copy.deepcopy(choice["tracks"]["beat"])
                    cfg.update(role=role,offset_ms=0,gain_target_lufs=-22)
                jobs.append((role,original[i],cfg,t["id"]))
            for i,(role,src,config,tid) in enumerate(jobs):
                log("Processing "+tid)
                processed,meta=process_track(src,tmp,i,config,choice["bpm"],samples)
                prepared.append((role,processed));track_reports[tid]={"config":config,"processing":meta}
            log("Optimizing mix and master")
            specs=[x["settings"] for x in last["candidates"]] if last else None
            final,selected,alternatives,folder=optimize(prepared,original,tmp,choice["mix"],samples,choice["style_heuristic"],ref,candidates,specs)
            # Group stems from the selected balance; preserve exact timeline and export 24-bit.
            stem_exports=[(folder/"vocals.wav","VOCAL"),(folder/"instrumental.wav","INSTRUMENTAL")]
            if (folder/"support-bus.wav").is_file():
                stem_exports.extend([(folder/"lead.wav","VOZ_PRINCIPAL"),(folder/"support-bus.wav","APOYOS")])
            for source,label in stem_exports:
                dest=out/(p["project"]+"_"+label+".wav")
                ff([*input_args(source),"-af","alimiter=limit=0.94:attack=5:release=90:level=false:latency=true,aresample=osf=s32:output_sample_bits=24:dither_method=triangular",
                    "-ar",RATE,"-c:a","pcm_s24le",str(dest)])
            exports=release(final,out,p["project"],RATE,samples,choice["mix"]["target_lufs"],choice["mix"]["ceiling_dbtp"])
            # Loudness-matched before/after preview (not a listening judgement).
            before=tmp/"before.wav"
            from .multitrack import group
            group(original,before,samples)
            before_q=quality.measure(before,choice["mix"]["target_lufs"],choice["mix"]["ceiling_dbtp"])
            after=exports["wav"]["metrics"];delta=after["loudness"]["input_i"]-before_q["loudness"]["input_i"] if before_q["loudness"]["input_i"] is not None else 0.
            ff([*input_args(before),"-af",f"volume={min(0,delta):.5f}dB","-t","45","-c:a","libmp3lame","-b:a","192k",str(out/"AB_ORIGINAL.mp3")])
            ff([*input_args(final),"-af",f"volume={min(0,-delta):.5f}dB","-t","45","-c:a","libmp3lame","-b:a","192k",str(out/"AB_MASTER.mp3")])
            rev={"id":name,"status":"technical_pass","engine":"0.4.1","ffmpeg":run(["ffmpeg","-version"]).stdout.splitlines()[0],
                 "sample_rate":RATE,"length_samples":samples,"offset_samples":offsets,
                 "analysis":[compact(a) for a in analyses],"advanced":advanced,"plan":choice,
                 "neural":nreport,"separation":sreport,"tracks":track_reports,
                 "candidates":alternatives,"selected":selected,"exports":exports,
                 "before_mix_metrics":before_q,"ab_gain_difference_db":delta,
                 "support_mix":selected.get("support_mix"),
                 "support_count":sum(t["role"] in ("backing","adlib","harmony") for t in p["tracks"]),
                 "support_timing":"Shared vocal timeline; starts must be aligned when recording/exporting",
                 "replay_of":last["id"] if last else None,
                 "warnings":["Technical QC is not artistic approval; check timing, lyrics and rights before release"]}
            log("Generating offline multitrack visualizer")
            visual=build_visual(p,rev,original,prepared,jobs,folder,out/exports["wav"]["file"],RATE)
            viewer,_=render_visual(visual,root,reports)
            rev["visualizer"]="VISUALIZADOR_PROYECTO.html"
            rev["visual_summary"]=str((reports/"VISUAL_SUMMARY.json").relative_to(root))
            project.save(reports/"QUALITY_REPORT.json",rev)
            p["status"]="technical_pass";p["revisions"].append(rev);project.save(manifest,p)
            archive=project.archive(manifest,name)
            log("Completed "+str(archive));return {"manifest":manifest,"revision":name,"output":out,"zip":archive,"report":reports/"QUALITY_REPORT.json","visualizer":viewer}
    except Exception as exc:
        project.save(reports/"ERROR.json",{"status":"failed","error":str(exc)})
        # A partially written export is not a release. Keep it isolated for diagnosis.
        raise

def auto(vocal,beat,projects,name=None,extras=(),reference=None,**kwargs):
    manifest,_=project.create(projects,vocal,beat,name,extras,reference)
    return produce(manifest,**kwargs)
