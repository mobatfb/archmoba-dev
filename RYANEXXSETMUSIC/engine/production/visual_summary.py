"""Build data from actual selected render stages, not illustrative waveforms."""
from .waveform_peaks import peaks
from .project import save
from pathlib import Path
import re

NAMES={"afftdn":"Reducción espectral de ruido","adeclip":"De-Clip","adeclick":"De-Click",
       "highpass":"Filtro pasaaltos","lowpass":"Filtro pasabajos","equalizer":"EQ paramétrica",
       "adynamicequalizer":"EQ dinámica","deesser":"De-Esser","acompressor":"Compresión",
       "asoftclip":"Saturación / clipper","aexciter":"Excitador armónico","aecho":"Delay",
       "bass":"Refuerzo de graves","treble":"EQ agudos","volume":"Ganancia","pan":"Panorama",
       "alimiter":"Limitador","sidechaincompress":"Compresión sidechain","acrossover":"Separación por bandas",
       "rubberband":"Pitch / formantes","arnndn":"Reducción neuronal de ruido"}
def effect_labels(graph):
    out=[]
    for token in re.findall(r"(?:^|[,;\]])([a-z][a-z0-9_]*)(?=[:=,\[;]|$)",graph or ""):
        if token in NAMES and NAMES[token] not in out:out.append(NAMES[token])
    return out

def track_effects(meta):
    labels=[]
    for stage in meta.get("filters",[]):
        for label in effect_labels(stage["graph"]):
            if label not in labels:labels.append(label)
    for key,label in (("rider","Vocal Rider / respiraciones"),("convolution","Reverb por convolución"),("transient","Transient Shaper"),("stereo","Control estéreo M/S"),("formant","Formantes"),("layers","Capas vocales"),("automation","Automatización dinámica")):
        if meta.get(key):labels.append(label)
    if meta.get("pitch",{}).get("applied"):labels.append("Afinación: "+meta["pitch"]["mode"])
    if meta.get("neural",{}).get("status")=="applied":labels.append("Restauración neuronal")
    return labels

def build(project,rev,originals,prepared,jobs,folder,master,rate):
    sources={t["id"]:t for t in project["tracks"]}
    rows=[]
    for t,path,offset in zip(project["tracks"],originals,rev["offset_samples"]):
        rows.append({"id":t["id"],"name":t["original_name"],"role":t["role"],"stage":"original",
                     "offset_samples":offset,"offset_seconds":offset/rate,
                     "gain_db":None,"pan":None,"effects":[],"waveform":peaks(path,rate),
                     "details":{"sha256":t["sha256"],"aligned_timeline":True}})
    for j,((role,path),job) in enumerate(zip(prepared,jobs)):
        tid=job[3];info=rev["tracks"][tid];meta=info["processing"]
        selected_path=folder/f"v{j}.wav"
        selected_gain=rev["selected"]["settings"]["vocal_gain_db"] if role in ("vocal","backing","adlib","harmony") else 0
        if not selected_path.is_file():selected_path=path
        name=sources.get(tid,{}).get("original_name",tid)
        offset=rev["offset_samples"][list(sources).index(tid)] if tid in sources else rev["offset_samples"][1]
        rows.append({"id":tid,"name":name,"role":role,"stage":"processed",
                     "offset_samples":offset,"offset_seconds":offset/rate,
                     "gain_db":meta.get("gain_db"),"candidate_gain_db":selected_gain,"pan":meta.get("pan"),
                     "effects":track_effects(meta),"waveform":peaks(selected_path,rate),"details":info})
    selected=rev["selected"]
    for file,label,role,graph in (("lead.wav","Voz principal · bus","vocal",None),
                                 ("support-bus.wav","Apoyos · bus","backing",(selected.get("support_mix") or {}).get("ducking_filter")),
                                 ("vocals.wav","Voces · bus","bus",None),
                                 ("instrumental.wav","Instrumental · bus","beat",None),
                                 ("raw-mix.wav","Mezcla antes de máster","bus",selected.get("mix_graph"))):
        path=folder/file
        if path.is_file():rows.append({"id":file,"name":label,"role":role,"stage":"bus","offset_seconds":0,
                                        "gain_db":None,"pan":None,"effects":effect_labels(graph),
                                        "waveform":peaks(path,rate),"details":{"filter":graph}})
    fx=effect_labels(selected.get("bus_graph"))+["Limitación true peak 4x","Silence Guard","Dither 24 bits (WAV/FLAC)"]
    if selected.get("reference_matching"):fx.append("Reference Matching")
    if selected.get("stereo"):fx.append("Control estéreo M/S")
    if selected.get("automation"):fx.append("Automatización dinámica de máster")
    rows.append({"id":"master","name":"MASTER · WAV final","role":"master","stage":"master",
                 "offset_seconds":0,"gain_db":selected.get("gain_staging_db"),"pan":None,"effects":list(dict.fromkeys(fx)),
                 "waveform":peaks(master,rate),"details":{"selected":selected,"exports":rev["exports"]}})
    return {"schema":"rxx-visual/1","project":project["project"],"revision":rev["id"],"engine":rev["engine"],
            "duration_seconds":rev["length_samples"]/rate,"sample_rate":rate,"created_utc":project["created_utc"],
            "bpm":rev["plan"]["bpm"],"key":rev["plan"]["key"],"status":rev["status"],"support_count":rev["support_count"],
            "tracks":rows,"exports":rev["exports"],"candidates":[{"index":c["index"],"score":c["score"],"settings":c["settings"],"qc":c["qc"]} for c in rev["candidates"]],
            "selected_candidate":selected["index"],"sections":rev["advanced"].get("sections",[]),
            "intelligence":rev["advanced"],"neural":rev.get("neural_models",{}),"warnings":rev["warnings"]}
