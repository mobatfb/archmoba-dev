#!/usr/bin/env python3
"""Create a signed immutable brain release manifest; private key stays offline."""
import argparse,base64,hashlib,json,pathlib,subprocess
def encode(b): return base64.b64encode(b).decode("ascii")
def main():
    p=argparse.ArgumentParser()
    p.add_argument("--brain",required=True,type=pathlib.Path)
    p.add_argument("--key",required=True,type=pathlib.Path)
    p.add_argument("--sequence",required=True,type=int)
    p.add_argument("--abi",type=int,choices=(1,2),default=2)
    p.add_argument("--version",required=True)
    p.add_argument("--brain-url",required=True)
    p.add_argument("--source",action="append",required=True)
    p.add_argument("--output",required=True,type=pathlib.Path)
    a=p.parse_args()
    if a.sequence<1 or not all(x.startswith("https://") for x in [a.brain_url,*a.source]): p.error("positive sequence and HTTPS required")
    raw=json.dumps({"project":"ARCHMOBA-ROBOT","abi":a.abi,"sequence":a.sequence,"version":a.version,"brainUrl":a.brain_url,"sha256":hashlib.sha256(a.brain.read_bytes()).hexdigest(),"sources":a.source},separators=(",",":"),ensure_ascii=True).encode()
    sig=subprocess.run(["openssl","dgst","-sha256","-sign",str(a.key)],input=raw,stdout=subprocess.PIPE,check=True).stdout
    a.output.parent.mkdir(parents=True,exist_ok=True)
    a.output.write_text(json.dumps({"payload":encode(raw),"signature":encode(sig)},separators=(",",":"))+"\n",encoding="utf-8")
if __name__=="__main__": main()
