#!/usr/bin/env python3
"""Reproduce headless JS; never compiles Android."""
from pathlib import Path
import argparse
root=Path(__file__).resolve().parents[1]
order=["core.js","hardware/explore.js","hearing/attention.js","vision/attention.js","learning/observations.js","personality/profile.js","speech/dialogue.js","autonomy/step.js"]
p=argparse.ArgumentParser();p.add_argument("--output",type=Path,default=root/"body/headless.js");p.add_argument("--check",action="store_true");a=p.parse_args()
text="\n".join("// source: brain/headless/"+name+"\n"+(root/"brain/headless"/name).read_text(encoding="utf-8").rstrip()+"\n" for name in order).encode("utf-8")
if len(text)>65536: raise SystemExit("Headless bundle exceeds native limit")
if a.check:
    if a.output.read_bytes()!=text: raise SystemExit("Headless bundle differs")
else:
    a.output.parent.mkdir(parents=True,exist_ok=True);a.output.write_bytes(text)
