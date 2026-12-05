#!/usr/bin/env python3
"""Optional relay: distributes ONLY developer-signed public packages, no identity or memories.
Bind to localhost behind an HTTPS reverse proxy. Never use as an unrestricted production server."""
import argparse, base64, hashlib, json, os, pathlib, subprocess, tempfile, threading, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
LIMIT=12*1024*1024
class Repository:
    def __init__(self,key,path):
        self.key=pathlib.Path(key).resolve();self.path=pathlib.Path(path).resolve();self.lock=threading.Lock()
    def verify(self,raw):
        if len(raw)>LIMIT: raise ValueError("size")
        p=json.loads(raw);m=base64.b64decode(p["manifest"],validate=True);b=base64.b64decode(p["brain"],validate=True)
        if not 0<len(m)<=65536 or not 0<len(b)<=8*1024*1024: raise ValueError("size")
        e=json.loads(m);payload=base64.b64decode(e["payload"],validate=True);sig=base64.b64decode(e["signature"],validate=True);meta=json.loads(payload)
        if meta["project"]!="ARCHMOBA-ROBOT" or type(meta["sequence"]) is not int or meta["sequence"]<1 or type(meta["abi"]) is not int or meta["abi"]<1: raise ValueError("project/ABI")
        if hashlib.sha256(b).hexdigest()!=meta["sha256"]: raise ValueError("digest")
        if not isinstance(meta["sources"],list) or len(meta["sources"])>16 or not all(isinstance(x,str) and x.startswith("https://") for x in [meta["brainUrl"],*meta["sources"]]): raise ValueError("sources")
        with tempfile.TemporaryDirectory() as tmp:
            sf=pathlib.Path(tmp)/"sig";sf.write_bytes(sig)
            subprocess.run(["openssl","dgst","-sha256","-verify",str(self.key),"-signature",str(sf)],input=payload,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL,check=True,timeout=5)
        # Canonical envelope excludes everything but the signed package.
        return meta,json.dumps({"manifest":base64.b64encode(m).decode(),"brain":base64.b64encode(b).decode()},separators=(",",":")).encode()
    def put(self,raw):
        meta,clean=self.verify(raw)
        with self.lock:
            if self.path.is_file():
                old,_=self.verify(self.path.read_bytes())
                if old["sequence"]>meta["sequence"] or (old["sequence"]==meta["sequence"] and old["sha256"]!=meta["sha256"]): return False
            self.path.parent.mkdir(parents=True,exist_ok=True)
            temp=self.path.with_suffix(".tmp");temp.write_bytes(clean);os.replace(temp,self.path);return True
    def get(self):
        with self.lock:
            if not self.path.is_file(): return None
            return self.path.read_bytes()
class Handler(BaseHTTPRequestHandler):
    server_version="RobotRelay/1"
    def setup(self):
        super().setup();self.connection.settimeout(12)
    def send_bytes(self,code,data):
        self.send_response(code);self.send_header("Content-Type","application/json");self.send_header("Content-Length",str(len(data)));self.send_header("Cache-Control","no-store");self.end_headers();self.wfile.write(data)
    def do_GET(self):
        if self.path!="/package.json":return self.send_bytes(404,b'{"error":"path"}')
        b=self.server.repo.get()
        return self.send_bytes(200,b) if b else self.send_bytes(404,b'{"error":"empty"}')
    def do_POST(self):
        if self.path!="/package.json":return self.send_bytes(404,b'{"error":"path"}')
        try:n=int(self.headers.get("Content-Length","0"))
        except ValueError:n=0
        if n<1 or n>LIMIT:return self.send_bytes(413,b'{"error":"size"}')
        if not self.server.gate.acquire(blocking=False):return self.send_bytes(429,b'{"error":"busy"}')
        try:
            body=self.rfile.read(n)
            if len(body)!=n:raise ValueError("incomplete")
            ok=self.server.repo.put(body);self.send_bytes(201 if ok else 409,b'{"ok":true}' if ok else b'{"error":"older or conflict"}')
        except Exception:self.send_bytes(400,b'{"error":"invalid signed package"}')
        finally:self.server.gate.release()
def main():
    p=argparse.ArgumentParser();p.add_argument("--key",required=True);p.add_argument("--data",default="relay-package.json");p.add_argument("--port",type=int,default=8787);p.add_argument("--seed",type=pathlib.Path);a=p.parse_args()
    repo=Repository(a.key,a.data)
    if a.seed:repo.put(a.seed.read_bytes())
    server=ThreadingHTTPServer(("127.0.0.1",a.port),Handler);server.repo=repo;server.gate=threading.BoundedSemaphore(2)
    print("Relay localhost",a.port,flush=True);server.serve_forever()
if __name__=="__main__":main()
