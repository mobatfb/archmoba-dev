"""Adaptive vocal/beat balance. Measurements are proxies, not artistic judgement."""
import tempfile
from pathlib import Path
import numpy as np

def policy(style):
    rap = style == "spoken_or_rap"
    return {"version": 1, "target_db": -.5 if rap else .5,
            "upper_db": .5 if rap else 1.5, "lower_db": -3.,
            "section_upper_db": 4.5 if rap else 5.5,
            "presence_upper_db": 8.5 if rap else 9.5,
            "max_cut_db": 5., "presence_cut_cap_db": 1.5}

def metrics(voice, beat, rate=48000):
    """Half-second windows; measure only when BOTH buses are active."""
    n = min(len(voice), len(beat))
    block = rate // 2
    if n < block:
        return {"status": "insufficient_overlap"}
    window = np.hanning(block)
    freq = np.fft.rfftfreq(block, 1/rate)
    mid = (freq >= 300) & (freq <= 4500)
    rows = []
    for i in range(0, n-block+1, block):
        row = []
        for audio in (voice, beat):
            x = np.asarray(audio[i:i+block], dtype=np.float64)
            if x.ndim == 1: x = x[:,None]
            if not np.isfinite(x).all():
                raise ValueError("Nonfinite balance audio")
            rms = np.sqrt(np.mean(x*x))
            spec = np.fft.rfft(x*window[:,None], axis=0)
            band = np.sqrt(2*np.sum(np.abs(spec[mid])**2)/(block*np.sum(window**2)*x.shape[1]))
            row.extend((rms, band))
        rows.append(row)
    a = np.asarray(rows)
    v, vm, b, bm = a.T
    # Relative and absolute gates exclude silent buses and very quiet tails.
    active = (v > max(.001, np.percentile(v,85)*.18)) & (b > max(.001, np.percentile(b,85)*.12))
    if active.sum() < 2:
        return {"status": "insufficient_overlap", "active_windows": int(active.sum())}
    def ratio(x,y):
        return 20*np.log10(np.maximum(x,1e-12)/np.maximum(y,1e-12))
    def power_ratio(x,y):
        return float(10*np.log10(np.sum(x*x)/max(np.sum(y*y),1e-24)))
    r = ratio(v[active], b[active])
    # Do not penalize an instrumental that has almost no energy in this band.
    presence = active & (bm > np.maximum(.0005,.08*b)) & (vm > .0005)
    return {"status": "measured", "active_windows": int(active.sum()),
            "overlap_seconds": float(active.sum()*block/rate),
            "overall_db": power_ratio(v[active],b[active]),
            "median_db": float(np.median(r)), "p90_db": float(np.percentile(r,90)),
            "presence_db": power_ratio(vm[presence],bm[presence]) if presence.sum() >= 2 else None,
            "presence_windows": int(presence.sum()), "presence_hz": [300,4500],
            "window_seconds": block/rate}

def inspect(voice, beat, tmp, rate=48000):
    from engine.pcm import decode_raw
    with tempfile.TemporaryDirectory(prefix="rxx-balance-",dir=tmp) as d:
        d=Path(d)
        v=decode_raw(voice,d/"v.raw",rate,2)
        b=decode_raw(beat,d/"b.raw",rate,2)
        result=metrics(v,b,rate)
        del v,b
        return result

def correction(m,p,remaining=None):
    """Cut only when dominance is detected; never boost quiet vocals blindly."""
    if m["status"] != "measured": return 0.
    excess = max(0., m["overall_db"]-p["upper_db"],
                 m["median_db"]-p["upper_db"], .5*(m["p90_db"]-p["section_upper_db"]))
    presence = m["presence_db"]
    extra = min(p["presence_cut_cap_db"], max(0., (presence-p["presence_upper_db"])*.4)) if presence is not None else 0.
    # Protect quiet performances; presence is only a secondary cue.
    room = max(0., min(m["overall_db"],m["median_db"])-p["lower_db"])
    cut = min(p["max_cut_db"] if remaining is None else max(0.,remaining),
              max(excess,extra) + (.5 if excess > .25 else 0.), room)
    return -round(cut,4) if cut >= .2 else 0.

def penalty(m,p):
    if m["status"] != "measured": return 0.
    overall=m["overall_db"]; median=m["median_db"]; presence=m["presence_db"]
    return float(.5*abs(overall-p["target_db"]) +
                 2.0*max(0.,overall-p["upper_db"],median-p["upper_db"]) +
                 .8*max(0.,p["lower_db"]-min(overall,median)) +
                 .7*max(0.,m["p90_db"]-p["section_upper_db"]) +
                 (.25*max(0.,presence-p["presence_upper_db"]) if presence is not None else 0.))

def warnings(m,p):
    if m["status"] != "measured":
        return ["Insufficient simultaneous vocal and beat activity; manual balance review"]
    result=[]
    if max(m["overall_db"],m["median_db"]) > p["upper_db"]+.5:
        result.append("Vocal bus remains prominent relative to effective beat")
    if m["p90_db"] > p["section_upper_db"]:
        result.append("Some active passages have prominent vocals; review verses/chorus")
    if m["presence_db"] is not None and m["presence_db"] > p["presence_upper_db"]:
        result.append("Vocal presence-band dominance; review 300-4500 Hz")
    if min(m["overall_db"],m["median_db"]) < p["lower_db"]:
        result.append("Vocal may be too quiet; review intelligibility")
    return result
