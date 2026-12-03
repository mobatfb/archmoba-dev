"""Automatic recognition and independent treatment of recorded support vocals."""
import math,re
from pathlib import Path
from engine.ffmpeg import local_input
from engine.intelligence.decision import plan

MAX_SUPPORTS=12
SUPPORT_PATTERN=re.compile(r"apoyo(\d*)\.wav",re.IGNORECASE)

def support_name(name):
    match=SUPPORT_PATTERN.fullmatch(Path(name).name)
    if match is None:raise ValueError("Support vocal must be named apoyo.wav, apoyo1.wav, apoyo2.wav, ...")
    return int(match.group(1) or "0"),Path(name).name.casefold()

def support_paths(paths):
    if len(paths)>MAX_SUPPORTS:raise ValueError("Maximum 12 support vocals")
    result=[];seen=set();names=set()
    for path in paths:
        p=local_input(path);order,name=support_name(p.name)
        if p in seen or name in names:raise ValueError("Duplicate support vocal: "+p.name)
        seen.add(p);names.add(name);result.append((order,name,p))
    return [p for _,_,p in sorted(result,key=lambda x:(x[0],x[1]))]

def support_extras(paths):
    return [("backing",p) for p in support_paths(paths)]

def configure(analysis,beat,lead,number,total,pitch_override=None):
    """Shared key and lead timeline; never invent lyrics or duplicate a performance."""
    p=plan(analysis,beat)["tracks"]["vocal"]
    target=float(lead["gain_target_lufs"])-8.0-10*math.log10(max(1,total))
    if total==1:pan=0.
    else:
        magnitude=min(.32,.18+.05*(number//2))
        pan=-magnitude if number%2==0 else magnitude
    stable=analysis["voiced_fraction"]>.62 and analysis["stable_pitch_fraction"]>.30
    key=lead.get("key","chromatic")
    if key in ("auto","chromatic"):key=beat.get("key",{}).get("key","chromatic")
    # Do not tune spoken ad-libs; do not turn an uncertain scale into a hard correction.
    tune=stable and key not in ("auto","chromatic") and pitch_override!="off"
    if beat.get("key",{}).get("confidence",0)<.15 and lead.get("key") in ("chromatic","auto"):tune=False
    p.update(role="backing",gain_target_lufs=target,pan=pan,
             offset_ms=lead.get("offset_ms",0),pitch="soft" if tune else "off",
             key=key if tune else "chromatic",room=.075,delay_mix=.025,
             formant_ratio=1.,double_mix=0.,harmony_mix=0.,
             presence_db=min(.8,p.get("presence_db",.8))-.35,
             parallel_mix=min(.25,p.get("parallel_mix",.2)),
             treatment="recorded_support_voice")
    return p
