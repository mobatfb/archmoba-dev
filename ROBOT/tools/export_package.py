#!/usr/bin/env python3
"""Make an offline package from the signed channel release."""
import base64,json,pathlib,sys
root=pathlib.Path(__file__).resolve().parents[1]
manifest=(root/"channel/manifest-v2.json").read_bytes()
meta=json.loads(base64.b64decode(json.loads(manifest)["payload"]))
brain=(root/"releases"/("v"+str(meta["sequence"]))/"brain.html").read_bytes()
path=pathlib.Path(sys.argv[1] if len(sys.argv)>1 else "robot-brain.json")
path.write_text(json.dumps({"manifest":base64.b64encode(manifest).decode(),"brain":base64.b64encode(brain).decode()},separators=(",",":")))
print(path)
