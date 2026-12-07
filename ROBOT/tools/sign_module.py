#!/usr/bin/env python3
"""Sign an approved headless JS or ONNX module offline. Never commit the private key."""
import argparse, pathlib, hashlib, json, base64, subprocess, tempfile
p=argparse.ArgumentParser()
p.add_argument("id");p.add_argument("kind",choices=("js","onnx","json"));p.add_argument("revision",type=int);p.add_argument("source",type=pathlib.Path);p.add_argument("--key",required=True,type=pathlib.Path)
a=p.parse_args()
import re
if not re.fullmatch(r"[a-z][a-z0-9_-]{0,30}",a.id) or a.revision<1: p.error("invalid id/revision")
data=a.source.read_bytes()
limit=16384 if a.kind=="json" else 65536 if a.kind=="js" else 32*1024*1024
if not 0<len(data)<=limit:p.error("module outside size limits")
meta={"project":"ARCHMOBA-ROBOT-MODULE","id":a.id,"kind":a.kind,"abi":1,"revision":a.revision,"size":len(data),"sha256":hashlib.sha256(data).hexdigest()}
payload=json.dumps(meta,sort_keys=True,separators=(",",":")).encode()
signature=subprocess.run(["openssl","dgst","-sha256","-sign",str(a.key)],input=payload,check=True,stdout=subprocess.PIPE).stdout
root=pathlib.Path(__file__).resolve().parents[1]/"modules";root.mkdir(exist_ok=True)
(root/(a.id+"."+a.kind)).write_bytes(data)
(root/(a.id+".manifest.json")).write_text(json.dumps({"payload":base64.b64encode(payload).decode(),"signature":base64.b64encode(signature).decode()},indent=2)+"\n")
