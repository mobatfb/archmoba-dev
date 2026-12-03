"""Single-file offline visualizer with embedded JSON, no fetch or audio loading."""
import json,shutil
from pathlib import Path
from .project import save
TEMPLATE=Path(__file__).resolve().parents[2]/"web"/"templates"/"visualizer.html"
def render(data,root,reports):
    root=Path(root);reports=Path(reports)
    save(reports/"VISUAL_SUMMARY.json",data)
    encoded=json.dumps(data,ensure_ascii=False,allow_nan=False,separators=(",",":")).replace("&","\\u0026").replace("<","\\u003c").replace(">","\\u003e")
    html=TEMPLATE.read_text(encoding="utf-8").replace("__RXX_EMBEDDED_DATA__",encoded)
    target=reports/"VISUALIZADOR_PROYECTO.html";target.write_text(html,encoding="utf-8")
    latest=root/"VISUALIZADOR_PROYECTO.html";shutil.copyfile(target,latest)
    return latest,target
