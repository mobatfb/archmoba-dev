"""Explainable descriptors, section candidates and masking proxies.
Not a trained genre/emotion classifier or a perceptual listening model.
"""
import numpy as np

def describe(v,b):
    bpm=b["tempo"].get("bpm");f=np.asarray(b["band_energy_fractions"])
    style="melodic" if v["voiced_fraction"]>.62 and v["stable_pitch_fraction"]>.30 else "spoken_or_rap"
    energy=float(np.clip((b["active_dbfs"][1]+35)/25,0,1))
    if bpm and bpm>=125 and energy>.55:genre="dance_like"
    elif style=="spoken_or_rap" and (bpm is None or 65<=bpm<=115):genre="rap_or_hiphop_like"
    elif style=="melodic":genre="melodic_pop_like"
    else:genre="undetermined"
    mood="energetic" if energy>.65 and bpm and bpm>=110 else "restrained" if energy<.35 else "moderate"
    key=b.get("key",{}).get("key","chromatic")
    # Major/minor alone is not an emotion detector.
    return {"genre_hint":genre,"vocal_style":style,"energy_index":round(energy,3),
            "character_hint":mood,"key_hint":key,
            "method":"signal heuristics, not verified genre or emotion",
            "brightness_index":round(float(f[3:].sum()),4)}

def sections(beat):
    """Candidate boundaries from onset-density changes; no verse/chorus labels."""
    x=np.asarray(beat.get("onset_envelope",[]),dtype=float)
    hop=beat.get("onset_hop_seconds",.02);block=max(1,int(4/hop))
    if len(x)<block*3:return [{"start_seconds":0.,"label":"full_track"}]
    a=np.array([np.mean(x[i:i+block]) for i in range(0,len(x),block)])
    scale=max(np.percentile(a,80),1e-8);out=[{"start_seconds":0.,"label":"opening_candidate"}]
    for i in range(1,len(a)-1):
        if abs(a[i]-a[i-1])/scale>.38 and (i*block*hop-out[-1]["start_seconds"])>=8:
            out.append({"start_seconds":round(i*block*hop,3),"label":"energy_change_candidate"})
    out.append({"start_seconds":round(len(x)*hop,3),"label":"end_of_analysis"})
    return out

def masking(v,b):
    a=np.asarray(v["band_energy_fractions"]);z=np.asarray(b["band_energy_fractions"])
    weights=np.array([.25,.6,1.,1.,.5])
    return {"overlap_index":round(float(np.minimum(a,z)@weights),5),
            "vocal_presence_fraction":round(float(a[2]+a[3]),5),
            "beat_presence_fraction":round(float(z[2]+z[3]),5),
            "method":"relative five-band masking proxy, not a psychoacoustic model"}
