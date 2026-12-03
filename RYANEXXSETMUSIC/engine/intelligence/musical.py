"""Conservative musical decisions with measurable descriptors, not emotion recognition."""
import numpy as np
from effects.pro.pitch_correction import parse_key

def enrich(v,b,choice,advanced):
    p=choice["tracks"]["vocal"]
    energy=advanced["descriptors"]["energy_index"]
    stable=v["stable_pitch_fraction"];voiced=v["voiced_fraction"]
    dynamic=v["active_dbfs"][2]-v["active_dbfs"][0]
    melodic=choice["style_heuristic"]=="melodic"
    room=float(np.clip((.065 if melodic else .037)*(1.15-.35*energy),.025,.085))
    p["room"]=room
    p["breath"]=float(np.clip(.18+max(0,dynamic-9)*.015,.18,.4))
    p["delay_mix"]=float(np.clip(p["delay_mix"]*(.8+.4*(1-energy)),0,.08))
    p["automation"]=True
    choice["mix"]["automation"]=True
    return {"vocal_character":{"melodic":melodic,"voiced_fraction":voiced,"stable_pitch_fraction":stable,
                              "dynamic_span_db":dynamic,"energy_proxy":energy},
            "room":{"wet":room,"type":"short synthetic convolution room","decision":"More restrained ambience on dense recordings"},
            "breath":{"amount":p["breath"],"method":"Conservative breath-like attenuation, not semantic breath detection"},
            "limitations":"Character and emotion are not classified by a trained model"}

def harmony(analysis,lead,beat):
    key=lead.get("key","chromatic")
    if key in ("auto","chromatic"):key=beat.get("key",{}).get("key","chromatic")
    _,allowed=parse_key(key)
    return {"key":key,"melodic_support":analysis["stable_pitch_fraction"]>.30,
            "scale_available":allowed is not None,
            "policy":"Preserve recorded harmonies; shared scale only when credible. No invented harmony or chord-level guarantee."}
