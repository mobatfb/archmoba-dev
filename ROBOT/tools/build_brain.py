#!/usr/bin/env python3
"""Reproduce the signed HTML package from independently editable modules."""
import argparse,pathlib
r=pathlib.Path(__file__).resolve().parents[1];p=argparse.ArgumentParser();p.add_argument("--output",required=True,type=pathlib.Path);a=p.parse_args()
b=(r/"brain/base.html").read_text(encoding="utf-8")
c=(r/"brain/cognition.js").read_text(encoding="utf-8")
s=(r/"brain/platform.js").read_text(encoding="utf-8")
e=(r/"brain/extension.html").read_text(encoding="utf-8")
auto=(r/"brain/autonomy.js").read_text(encoding="utf-8")
assert b.count("</body></html>")==1
out=b.replace("</body></html>","<script>\n"+c+"\n</script>\n<script>\n"+s+"\n</script>\n<script>\n"+auto+"\n</script>\n"+e+"\n</body></html>")
a.output.parent.mkdir(parents=True,exist_ok=True);a.output.write_bytes(out.encode("utf-8"))
