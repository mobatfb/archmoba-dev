import json
import shutil
import subprocess
from pathlib import Path

def require_tools():
    for binary in ("ffmpeg", "ffprobe"):
        if not shutil.which(binary):
            raise RuntimeError(f"Falta {binary} en PATH. Instala FFmpeg.")

def run(args):
    result = subprocess.run([str(v) for v in args], stdin=subprocess.DEVNULL,
                            stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                            text=True, encoding="utf-8", errors="replace", timeout=900)
    if result.returncode:
        raise RuntimeError(result.stderr[-3500:] or "Error de FFmpeg")
    return result

def ff(args):
    return run(["ffmpeg", "-nostdin", "-hide_banner", "-y", *args])

def local_input(path):
    path = Path(path).resolve(strict=True)
    if not path.is_file():
        raise ValueError("Se requiere un archivo local.")
    if path.suffix.lower() not in {".wav", ".mp3", ".flac", ".m4a", ".aac", ".ogg", ".opus", ".aiff", ".aif"}:
        raise ValueError("Formato de entrada no permitido.")
    return path

def input_args(path):
    return ["-protocol_whitelist", "file,pipe", "-i", str(path)]

def probe(path):
    data = json.loads(run(["ffprobe", "-v", "error", "-protocol_whitelist", "file,pipe",
                           "-select_streams", "a:0", "-show_streams", "-show_format",
                           "-of", "json", str(path)]).stdout)
    if not data.get("streams"):
        raise ValueError("No se encontró audio.")
    stream = data["streams"][0]
    duration = float(stream.get("duration") or data["format"].get("duration") or 0)
    channels = int(stream["channels"])
    rate = int(stream["sample_rate"])
    if channels not in (1, 2):
        raise ValueError("Solo se admite mono o estéreo.")
    if not 0.5 <= duration <= 3600:
        raise ValueError("Duración admitida: 0.5 segundos a 60 minutos.")
    return {"duration": duration, "channels": channels, "sample_rate": rate,
            "duration_ts": stream.get("duration_ts"), "time_base": stream.get("time_base")}
