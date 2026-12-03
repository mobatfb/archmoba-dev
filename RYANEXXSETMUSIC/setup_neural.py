"""Install/download and smoke-test models on the authorized processing computer."""
import argparse,json
from neural.model_manager import Manager,REGISTRY
def main():
    a=argparse.ArgumentParser(description=__doc__)
    a.add_argument("--status",action="store_true");a.add_argument("--accept-model-terms",action="store_true")
    a.add_argument("--models",nargs="+",choices=list(REGISTRY),default=[k for k,v in REGISTRY.items() if v["install"]=="core"])
    a.add_argument("--device",choices=("auto","cpu","cuda"),default="auto")
    a.add_argument("--checkpoint");a.add_argument("--config")
    a.add_argument("--rnnoise");a.add_argument("--sha256")
    x=a.parse_args();m=Manager()
    if x.status:
        print(json.dumps({k:{**m.state(k),"available":m.ready(k)} for k in REGISTRY},indent=2));return
    if not x.accept_model_terms:
        for k in x.models:print(k,REGISTRY[k]["source"],REGISTRY[k].get("terms","Review checkpoint terms"))
        a.exit(2,"Review model and software licenses (including commercial use), then run with --accept-model-terms.\n")
    failed=False
    for k in x.models:
        try:
            if m.ready(k):print(k,"already ready");continue
            if k=="rnnoise":
                if not x.rnnoise or not x.sha256:raise ValueError("Specify --rnnoise and --sha256")
                result=m.import_rnnoise(x.rnnoise,x.sha256,True)
            else:result=m.install(k,x.device,True,x.checkpoint,x.config)
            print(k,json.dumps(result),flush=True)
        except Exception as e:print(k,"FAILED",str(e),flush=True);failed=True
    if failed:raise SystemExit(1)
if __name__=="__main__":main()
