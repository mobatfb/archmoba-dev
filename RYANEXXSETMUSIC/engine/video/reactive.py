"""Deterministic frame-synchronous audio spectrum; no decorative oscillators."""
from dataclasses import dataclass
import math
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

@dataclass(frozen=True)
class Spectrum:
    fps: int = 30
    bands: int = 72
    bass: float = 1.55
    transient: float = 0.65
    attack_ms: float = 12.0
    release_ms: float = 85.0


def analyze(samples, rate=48000, cfg=Spectrum()):
    """One row per video frame. Stereo power avoids phase cancellation."""
    x = np.asarray(samples, dtype=np.float32)
    if x.ndim == 1:
        x = x[:, None]
    if x.ndim != 2 or not len(x) or not np.isfinite(x).all():
        raise ValueError('Invalid audio samples')
    if not (1 <= cfg.fps <= 60 and 12 <= cfg.bands <= 120 and rate >= 8000):
        raise ValueError('Invalid spectrum configuration')
    if not (0 <= cfg.bass <= 4 and 0 <= cfg.transient <= 2 and cfg.attack_ms > 0 and cfg.release_ms > 0):
        raise ValueError('Invalid dynamics configuration')
    edges = np.geomspace(25, min(18000, rate * .45), cfg.bands + 1)
    centers = np.sqrt(edges[:-1] * edges[1:])
    n = math.ceil(len(x) * cfg.fps / rate)
    raw = np.zeros((n, cfg.bands), np.float32)
    level = np.zeros(n, np.float32)
    sizes = (8192, 2048)
    padded = np.pad(x, ((4096, 4096), (0, 0)))
    windows = [np.hanning(s).astype(np.float32) for s in sizes]
    freqs = [np.fft.rfftfreq(s, 1 / rate) for s in sizes]
    low = centers < 300
    ranges = []
    for k, f in enumerate(freqs):
        ids = np.flatnonzero(low if k == 0 else ~low)
        spans = [(j, min(len(f)-1, np.searchsorted(f, edges[j])), min(len(f), np.searchsorted(f, edges[j+1]))) for j in ids]
        ranges.append(spans)
    for i in range(n):
        c = round((i + .5) * rate / cfg.fps) + 4096
        for k, s in enumerate(sizes):
            chunk = padded[c-s//2:c+s//2]
            if len(chunk) != s:
                chunk = np.pad(chunk, ((0, s-len(chunk)), (0, 0)))
            power = np.sqrt(np.mean(abs(np.fft.rfft(chunk * windows[k][:, None], axis=0))**2, axis=1)) / (windows[k].sum()/2)
            mask = low if k == 0 else ~low
            raw[i, mask] = np.interp(centers[mask], freqs[k], power)
            for j, lo, hi in ranges[k]:
                if hi > lo:
                    raw[i,j] = max(raw[i,j], float(power[lo:hi].max()))
            if k == 1:
                level[i] = np.sqrt(np.mean(chunk**2))
    ref = max(float(np.percentile(raw, 99)), 1e-6)
    band_ref = np.maximum(np.percentile(raw, 97, axis=0), ref * .14)
    energy = np.maximum(raw / band_ref, 0)
    flux = np.maximum(energy - np.vstack([np.zeros_like(energy[:1]), energy[:-1]]), 0)
    onset = np.clip(flux / max(float(np.percentile(flux, 98)), .15), 0, 1)
    weights = 1 + (cfg.bass - 1) / (1 + (centers / 160)**2)
    loud_ref = max(float(np.percentile(level, 95)), 1e-5)
    gate = np.clip((level - max(10**(-65/20), loud_ref*.018)) / (loud_ref*.12), 0, 1)
    target = np.clip((energy**.86 * .67 * weights + cfg.transient * .26 * onset * np.minimum(energy, 1)) * gate[:, None], 0, 1)
    up = 1 - math.exp(-1000 / (cfg.fps * cfg.attack_ms))
    down = 1 - math.exp(-1000 / (cfg.fps * cfg.release_ms))
    out = np.zeros_like(raw)
    prev = np.zeros(cfg.bands, np.float32)
    for i, v in enumerate(target):
        prev = prev + (v - prev) * np.where(v > prev, up, down)
        out[i] = prev
    return out


def draw_bars(values, width=880, height=134):
    """Transparent cyan spectrum. Bar positions and height depend only on data."""
    im = Image.new('RGBA', (width, height))
    d = ImageDraw.Draw(im)
    step = width / len(values)
    for j, v in enumerate(values):
        if v < .008:
            continue
        x = round(j * step + 1)
        r = max(x, round((j + 1) * step - 3))
        y = height - 4 - round(float(v) * (height - 13))
        a = min(255, 125 + int(130*v))
        d.rectangle((x, y, r, height-4), fill=(8, 125, 225, a))
        d.rectangle((x, y, max(x, r-2), height-4), fill=(20, 209, 248, a))
        d.rectangle((x, y, r, min(y+2, height-4)), fill=(184, 250, 255, a))
    glow = im.filter(ImageFilter.GaussianBlur(4))
    return Image.alpha_composite(glow, im)
