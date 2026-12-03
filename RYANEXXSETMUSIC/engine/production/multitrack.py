"""Track preparation and independent processing, then group mix with dynamic unmasking."""
import math
from pathlib import Path
from engine.ffmpeg import ff,input_args,probe
from engine.normalize import length_filter
from engine.analyzer import loudness
from effects.pro import pitch_correction,transient_shaper,parallel_compression,dynamic_unmasking
from effects.studio import restoration,dynamics,tone,ambience,creative
RATE=48000

def write(source,dest,graph):
    ff([*input_args(source),"-map","0:a:0","-af",graph,"-ar",RATE,"-ac",2,"-c:a","pcm_f32le",str(dest)])
    return dest

def decoded(source,dest):
    return write(source,dest,f"aresample={RATE}")

def aligned(source,dest,samples,delay):
    if delay<0:raise ValueError("Use common nonnegative timeline origin")
    return write(source,dest,f"adelay={delay}S:all=1,"+length_filter(samples,RATE))

def process_track(source,tmp,index,p,bpm,samples):
    role=p["role"];prefix=f"track-{index}";current=source
    meta={"role":role,"filters":[],"pitch":{"mode":"off","applied":False}}
    def stage(filt,name):
        nonlocal current
        if not filt:return
        graph=",".join([*filt,length_filter(samples,RATE)])
        current=write(current,tmp/(prefix+"-"+name+".wav"),graph)
        meta["filters"].append({"stage":name,"graph":graph})
    stage(restoration.filters(p),"restore")
    if role in ("vocal","backing","adlib","harmony"):
        if p.get("pitch","off")!="off":
            try:
                dest=tmp/(prefix+"-pitch.wav")
                meta["pitch"]=pitch_correction.apply(current,dest,RATE,2,samples,p["pitch"],p.get("key","auto"))
                current=dest
            except (RuntimeError,OSError) as e:
                meta["pitch"]={"mode":p["pitch"],"applied":False,"reason":str(e)}
        if p.get("formant_ratio",1)!=1:
            dest=tmp/(prefix+"-formant.wav");meta["formant"]=creative.formant(current,dest,RATE,samples,p["formant_ratio"]);current=dest
        stage(restoration.vocal_eq(p),"eq")
        dest=tmp/(prefix+"-rider.wav")
        meta["rider"]=dynamics.vocal_rider(current,dest,RATE,p.get("rider",.5),p.get("breath",.3));current=dest
        stage(["acompressor=threshold=.08:ratio=2.6:attack=12:release=130:knee=2.8:makeup=1",
               *parallel_compression.filters(p.get("parallel_mix",.22)),*tone.tube(p.get("tube",.3))],"vocal-dynamics")
        if p.get("double_mix",0) or p.get("harmony_mix",0):
            dest=tmp/(prefix+"-layers.wav");meta["layers"]=creative.layers(current,dest,RATE,samples,p.get("double_mix",0),p.get("harmony_mix",0),p.get("harmony_semitones",3));current=dest
        if p.get("room",0):
            dest=tmp/(prefix+"-room.wav");meta["convolution"]=ambience.convolution(current,dest,RATE,p["room"]);current=dest
        stage(ambience.delay_filter(bpm,p.get("delay_mix",0)),"tempo-delay")
    else:
        stage([*tone.sub_bass(p.get("sub_db",0)),f'equalizer=f=2700:t=q:w=1:g={p.get("presence_db",0):.3f}',
               *parallel_compression.filters(p.get("parallel_mix",.08)),*tone.tape(p.get("tape",0))],"beat-color")
        if p.get("transient",0):
            dest=tmp/(prefix+"-transient.wav");meta["transient"]=transient_shaper.apply(current,dest,RATE,2,p["transient"]);current=dest
        if p.get("stereo",0):
            dest=tmp/(prefix+"-stereo.wav");meta["stereo"]=dynamics.stereo_control(current,dest,RATE,p["stereo"]);current=dest
    m=loudness(current)
    if m["input_i"] is None:raise ValueError("Track has no measurable audio: "+role)
    gain=max(-24,min(16,p.get("gain_db",p.get("gain_target_lufs",-18)-m["input_i"])))
    pan=float(p.get("pan",0))
    if not -1<=pan<=1:raise ValueError("Pan range -1..1")
    # Balance preserving stereo; centered tracks are unchanged.
    l=1-max(0,pan);r=1+min(0,pan)
    stage([f"volume={gain:.5f}dB",f"pan=stereo|c0={l:.6f}*c0|c1={r:.6f}*c1"],"balance")
    meta.update(measured_before_balance=m,gain_db=gain,pan=pan)
    return current,meta

def group(paths,dest,samples):
    if not paths:raise ValueError("At least one track per group is required")
    if len(paths)==1:return write(paths[0],dest,length_filter(samples,RATE))
    args=[]
    for p in paths:args+=input_args(p)
    graph="".join(f"[{i}:a]" for i in range(len(paths)))+f"amix=inputs={len(paths)}:normalize=0:duration=longest,"+length_filter(samples,RATE)+"[out]"
    ff([*args,"-filter_complex",graph,"-map","[out]","-ar",RATE,"-ac",2,"-c:a","pcm_f32le",str(dest)])
    return dest

def mix(tracks,tmp,unmask,samples):
    vocals=[];instruments=[]
    for role,path in tracks:
        (vocals if role in ("vocal","backing","adlib","harmony") else instruments).append(path)
    v=group(vocals,tmp/"vocals.wav",samples);b=group(instruments,tmp/"instrumental.wav",samples)
    raw=tmp/"raw-mix.wav";graph=dynamic_unmasking.graph(unmask)
    ff([*input_args(v),*input_args(b),"-filter_complex",graph,"-map","[out]","-ar",RATE,"-ac",2,"-c:a","pcm_f32le",str(raw)])
    return raw,graph
