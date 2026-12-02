import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PROFILES = ("auto", "streaming", "urban", "dance", "pop", "studio")

def load(name):
    if name not in PROFILES:
        raise ValueError("Perfil no válido.")
    return json.loads((ROOT / "presets" / (name + ".json")).read_text(encoding="utf-8"))
