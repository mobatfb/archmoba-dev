"""Conservative global alignment; never quantizes syllables."""
import numpy as np

def suggest(vocal,beat):
    v=np.asarray(vocal.get("onset_envelope",[]))
    b=np.asarray(beat.get("onset_envelope",[]))
    n=min(len(v),len(b));tempo=beat.get("tempo",{})
    if n<300 or tempo.get("confidence",0)<.22:
        return {"offset_ms":0,"confidence":0.,"applied":False,"reason":"Insufficient rhythmic evidence; original timing retained"}
    v=v[:n];b=b[:n];v=np.maximum(0,v-np.percentile(v,70));b=np.maximum(0,b-np.percentile(b,70))
    if np.count_nonzero(v)<30:return {"offset_ms":0,"confidence":0.,"applied":False,"reason":"Too few vocal attacks"}
    def score(k):
        x,y=(v[:-k],b[k:]) if k>0 else (v[-k:],b[:k]) if k<0 else (v,b)
        return float(x@y/max(np.linalg.norm(x)*np.linalg.norm(y),1e-12))
    scores={k:score(k) for k in range(-5,6)};best=max(scores,key=scores.get)
    improvement=scores[best]-scores[0]
    # Coincidence of syllables and drums is weak evidence, so default to no change.
    apply=bool(best and improvement>.09 and scores[best]>.32 and
               scores[best]>max([s for k,s in scores.items() if abs(k-best)>1] or [0])+.04)
    return {"offset_ms":best*20 if apply else 0,"candidate_ms":best*20,
            "confidence":round(max(0,improvement),4),"applied":apply,
            "reason":"Strong local onset agreement" if apply else "Original performance retained; onset evidence inconclusive",
            "scores":{str(k*20):round(s,4) for k,s in scores.items()}}
