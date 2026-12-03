"""Optional speech restoration using a user-installed compatible RNNoise model."""
import shutil,tempfile,subprocess
from pathlib import Path
from engine.normalize import length_filter
from engine.production.project import digest

def enhance(source,dest,rate,samples,model,wet=.25):
    if not model:return {"status":"bypassed","reason":"No local compatible RNNoise model supplied"}
    model=Path(model).resolve()
    if not model.is_file():return {"status":"unavailable","reason":"Local model not found"}
    with tempfile.TemporaryDirectory(prefix="rxx-nn-") as d:
        d=Path(d);shutil.copyfile(model,d/"model.rnnn")
        graph=f"arnndn=m=model.rnnn:mix={wet:.3f},"+length_filter(samples,rate)
        p=subprocess.run(["ffmpeg","-nostdin","-hide_banner","-y","-protocol_whitelist","file,pipe","-i",str(Path(source).resolve()),
                          "-map","0:a:0","-af",graph,"-ar",str(rate),"-ac","2","-c:a","pcm_f32le",str(Path(dest).resolve())],
                         cwd=d,capture_output=True,text=True,timeout=900)
        if p.returncode:return {"status":"fallback","reason":p.stderr[-500:]}
    return {"status":"applied","model_sha256":digest(model),"wet":wet,"filter":graph}
