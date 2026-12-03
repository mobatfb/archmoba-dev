"""Separate virtual environments, upstream cache paths and verified local assets."""
import json,os,sys,subprocess,tempfile,shutil,venv
from pathlib import Path
from .device_manager import choose
from engine.production.project import digest
ROOT=Path(__file__).resolve().parents[1]
REGISTRY=json.loads((ROOT/"neural"/"registry.json").read_text())["models"]

class Manager:
    def __init__(self,home=None):
        self.home=Path(home or os.environ.get("RYANEXX_MODELS_DIR",ROOT/"models")).resolve()
    def directory(self,name):
        if name not in REGISTRY:raise ValueError("Unknown neural backend")
        return self.home/name
    def python(self,name):
        return self.directory(name)/"venv"/("Scripts/python.exe" if os.name=="nt" else "bin/python")
    def state(self,name):
        p=self.directory(name)/"ready.json"
        try:return json.loads(p.read_text())
        except (FileNotFoundError,json.JSONDecodeError):return {"status":"not_installed"}
    def ready(self,name):
        s=self.state(name)
        if s.get("status")!="ready":return False
        if name=="rnnoise":
            p=self.directory(name)/"model.rnnn"
            return p.is_file() and digest(p)==s.get("sha256")
        if not self.python(name).is_file():return False
        if name=="roformer":
            for field in ("checkpoint","config"):
                p=Path(s.get(field,""))
                if not p.is_file() or digest(p)!=s.get(field+"_sha256"):return False
        return True
    def env(self,name,device):
        d=self.directory(name);env=os.environ.copy()
        env.update(TORCH_HOME=str(d/"cache"/"torch"),XDG_CACHE_HOME=str(d/"cache"),
                   PYTHONNOUSERSITE="1",PYTHONPATH=str(ROOT))
        if device=="cpu":env["CUDA_VISIBLE_DEVICES"]=""
        return env
    def _save(self,name,data):
        d=self.directory(name);d.mkdir(parents=True,exist_ok=True)
        p=d/"ready.json";tmp=d/"ready.tmp";tmp.write_text(json.dumps(data,indent=2),encoding="utf-8");os.replace(tmp,p)
    def _run(self,name,req,device,timeout=7200):
        with tempfile.TemporaryDirectory(prefix="rxx-neural-") as d:
            d=Path(d);a=d/"request.json";b=d/"response.json"
            req={**req,"device":device};a.write_text(json.dumps(req),encoding="utf-8")
            p=subprocess.run([str(self.python(name)),"-m","neural.worker",name,str(a),str(b)],cwd=ROOT,
                             env=self.env(name,device),capture_output=True,text=True,timeout=timeout)
            if not b.exists():raise RuntimeError(p.stderr[-1800:] or "Worker did not return")
            r=json.loads(b.read_text(encoding="utf-8"))
            if p.returncode or r.get("status")=="failed":raise RuntimeError(r.get("error",p.stderr[-1800:]))
            return r
    def run(self,name,req):
        if not self.ready(name):return {"status":"unavailable","backend":name,"reason":"Run setup_neural.py first"}
        s=self.state(name)
        if name=="rnnoise":raise ValueError("Use RNNoise DSP adapter")
        if name=="roformer":req={**req,"checkpoint":s["checkpoint"],"config":s["config"]}
        try:
            r=self._run(name,req,s.get("device","cpu"))
            # Match hashes measured at setup whenever exposed by backend.
            if s.get("weight_hashes") and s["weight_hashes"]!=r.get("weight_hashes"):
                raise RuntimeError("Model assets changed since setup; verify/reinstall")
            return {"backend":name,**r}
        except (RuntimeError,ValueError,OSError,subprocess.TimeoutExpired) as e:
            return {"status":"fallback","backend":name,"reason":str(e)}
    def install(self,name,device="auto",accept=False,checkpoint=None,config=None):
        if not accept:raise ValueError("Review upstream code/model terms and use --accept-model-terms")
        spec=REGISTRY[name]
        if name=="rnnoise":raise ValueError("Import a compatible local .rnnn file with explicit hash")
        if name=="roformer" and (not checkpoint or not config):raise ValueError("Local approved RoFormer checkpoint/config required")
        if sys.version_info[:2] not in ((3,10),(3,11)):
            raise RuntimeError("Use Python 3.10 or 3.11 for neural environments")
        d=self.directory(name);d.mkdir(parents=True,exist_ok=True)
        requested=choose(device) if spec.get("torch") else "cpu"
        self._save(name,{"status":"installing"})
        if not self.python(name).is_file():venv.EnvBuilder(with_pip=True).create(d/"venv")
        py=str(self.python(name));env=self.env(name,requested)
        def pip(*args):subprocess.run([py,"-m","pip","install",*args],check=True,env=env,timeout=3600)
        try:
            if spec.get("torch"):
                index="https://download.pytorch.org/whl/"+("cu121" if requested=="cuda" else "cpu")
                pip("--index-url",index,"torch==2.5.1","torchaudio==2.5.1")
                pip("numpy<2",spec["package"])
            else:pip("numpy<2",spec["package"])
            with tempfile.TemporaryDirectory(prefix="rxx-model-check-") as t:
                t=Path(t);sample=t/"smoke.wav"
                subprocess.run(["ffmpeg","-v","error","-y","-f","lavfi","-i","sine=frequency=440:duration=2:sample_rate=48000",
                                "-ac","2",str(sample)],check=True,timeout=30)
                req={"source":str(sample),"dest":str(t/"out.wav"),"folder":str(t/"stems")}
                extra={}
                if name=="whisper":req.update(setup=True,language="es")
                if name=="roformer":
                    a,b=Path(checkpoint).resolve(),Path(config).resolve()
                    if a.name!=spec["model"] or not a.is_file() or not b.is_file():raise ValueError("Unsupported/missing checkpoint or config")
                    local=d/"approved";local.mkdir(exist_ok=True)
                    for f in (a,b):
                        target=local/f.name
                        if f!=target:shutil.copy2(f,target)
                    a,b=local/a.name,local/b.name
                    extra={"checkpoint":str(a),"config":str(b),"checkpoint_sha256":digest(a),"config_sha256":digest(b)}
                    req.update(checkpoint=str(a),config=str(b))
                r=self._run(name,req,requested)
                if r["status"] not in ("applied","separated"):raise RuntimeError("Model smoke test did not pass")
                # Keep exact package versions and actual model hashes, not a guessed digest.
                frozen=subprocess.run([py,"-m","pip","freeze"],capture_output=True,text=True,check=True,timeout=60).stdout
                (d/"packages.lock.txt").write_text(frozen,encoding="utf-8")
                self._save(name,{"status":"ready","device":requested,"actual_device":r.get("device"),
                                 "model":r.get("model"),"package_version":r["package_version"],
                                 "weight_hashes":r.get("weight_hashes",{}),"smoke_test":"passed",
                                 "package_lock_sha256":digest(d/"packages.lock.txt"),**extra})
                return self.state(name)
        except Exception as e:
            self._save(name,{"status":"failed","reason":str(e)});raise
    def import_rnnoise(self,source,sha256,accept=False):
        if not accept:raise ValueError("Review model-specific license first")
        source=Path(source).resolve()
        if source.suffix!=".rnnn" or digest(source)!=sha256.lower():raise ValueError("RNNoise hash or format mismatch")
        d=self.directory("rnnoise");d.mkdir(parents=True,exist_ok=True)
        p=d/"model.rnnn"
        if source!=p:shutil.copy2(source,p)
        self._save("rnnoise",{"status":"ready","sha256":digest(p),"model":"local arnndn compatible asset",
                             "smoke_test":"validated at inference"})
        return self.state("rnnoise")
