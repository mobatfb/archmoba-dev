from .ffmpeg import ff, input_args
from .analyzer import loudness
from .normalize import peak_gain
from .cover import embed

CODECS = {"wav": ["-c:a","pcm_s24le"], "flac": ["-c:a","flac","-sample_fmt","s32","-bits_per_raw_sample","24"],
          "mp3": ["-c:a","libmp3lame","-b:a","320k"]}

def export(src, output, fmt, rate, ceiling, target, lra):
    if fmt not in CODECS:
        raise ValueError("Formato de salida inválido")
    gain = 0.0
    for attempt in range(4):
        opts = ["-af", f"volume={gain:.4f}dB"] if gain else []
        # MP3 at 44.1/48 kHz; preserve higher rates for lossless.
        out_rate = min(rate, 48000) if fmt == "mp3" else rate
        ff([*input_args(src), "-map", "0:a:0", "-map_metadata", "-1",
            *opts, "-ar", out_rate, *CODECS[fmt], str(output)])
        stats = loudness(output, target, ceiling, lra)
        if stats["input_tp"] is None:
            raise RuntimeError("Salida sin pico medible")
        correction = peak_gain(stats["input_tp"], ceiling)
        if correction == 0:
            embed(output)
            return stats, gain
        gain += correction
    raise RuntimeError("No se consiguió respetar el techo de pico verdadero.")
