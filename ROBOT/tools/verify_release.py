#!/usr/bin/env python3
"""Verify manifest and downloaded brain file before publishing."""
import base64,hashlib,json,pathlib,subprocess,tempfile,sys
root=pathlib.Path(__file__).resolve().parents[1]
env=json.loads((root/"channel/manifest.json").read_text())
payload=base64.b64decode(env["payload"],validate=True); sig=base64.b64decode(env["signature"],validate=True)
meta=json.loads(payload)
assert meta["project"]=="ARCHMOBA-ROBOT" and meta["abi"]==1 and isinstance(meta["sequence"],int) and meta["sequence"]>0
brain=root/"releases"/("v"+str(meta["sequence"]))/"brain.html"
assert hashlib.sha256(brain.read_bytes()).hexdigest()==meta["sha256"],"brain digest mismatch"
with tempfile.TemporaryDirectory() as tmp:
    f=pathlib.Path(tmp)/"signature"; f.write_bytes(sig)
    subprocess.run(["openssl","dgst","-sha256","-verify",str(root/"channel/public.pem"),"-signature",str(f)],input=payload,check=True)
assert meta["brainUrl"].endswith("/ROBOT/releases/v"+str(meta["sequence"])+"/brain.html")
print("Verified",meta["version"],meta["sequence"],brain)
