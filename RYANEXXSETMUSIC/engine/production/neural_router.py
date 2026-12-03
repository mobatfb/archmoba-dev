"""Use installed, smoke-tested neural backends only; retain DSP fallbacks."""
from pathlib import Path
import numpy as np
from neural.model_manager import Manager
from engine.intelligence.analyze import tonal_key
from engine.ffmpeg import probe
from engine.production.project import digest
from . import neural,stems
from .multitrack import write,RATE
from engine.normalize import length_filter

class Router:
    def __init__(self,enabled=True,manager=None):
        self.enabled=enabled;self.manager=manager or Manager();self.events={}
    def call(self,name,req,tag):
        r=self.manager.run(name,req) if self.enabled else {"status":"bypassed","reason":"Neural disabled"}
        self.events[tag]={k:v for k,v in r.items() if k not in ("frames","tracks","chroma")}
        return r
    def key(self,path,beat):
        if beat["key"]["confidence"]>=.35:return
        r=self.call("basicpitch",{"source":str(path)},"instrumental_notes")
        if r.get("status")=="applied" and r.get("note_count",0)>=12:
            k=tonal_key(r["chroma"])
            if k["key"]!="chromatic" and k["confidence"]>=.15 and k["confidence"]>beat["key"]["confidence"]:
                beat["key"]={**k,"source":"Basic Pitch note chroma"}
                self.events["instrumental_notes"]["selected_key"]=beat["key"]
    def pitch_frames(self,path,tag):
        r=self.call("crepe",{"source":str(path)},tag)
        if r.get("status")=="applied" and r.get("voiced_fraction",0)>.08:
            return r.get("frames")
        return None
    def restore(self,path,tmp,samples,config,tag,explicit=None):
        if config.get("denoise_db",0)<4:return path,{"status":"bypassed","reason":"Noise reduction not needed"}
        dest=tmp/(tag+"-neural.wav")
        if explicit:
            r=neural.enhance(path,dest,RATE,samples,explicit)
            self.events[tag]={"backend":"rnnoise",**r}
        else:
            r=self.call("deepfilternet",{"source":str(path),"dest":str(dest),"wet":.28},tag)
            if r.get("status")!="applied" and self.enabled and self.manager.ready("rnnoise"):
                r=neural.enhance(path,dest,RATE,samples,self.manager.directory("rnnoise")/"model.rnnn")
                self.events[tag]={"backend":"rnnoise",**r}
        if r.get("status")=="applied" and dest.is_file():
            fixed=tmp/(tag+"-neural-aligned.wav")
            write(dest,fixed,length_filter(samples,RATE))
            config["denoise_db"]=min(config["denoise_db"],3)
            return fixed,r
        return path,r
    def separate(self,path,folder,wanted):
        if not wanted:return [],{"status":"bypassed"}
        if self.enabled:
            for model in ("demucs","roformer"):
                r=self.call(model,{"source":str(path),"folder":str(folder/model)},model)
                if r.get("status")=="separated":
                    tracks=[(k,Path(v)) for k,v in r.get("tracks",{}).items()]
                    if tracks and all(p.is_file() for _,p in tracks):
                        return tracks,{k:v for k,v in r.items() if k!="tracks"}
        # Do not run the unmanaged optional backend when neural is explicitly disabled.
        return [],{"status":"fallback","reason":"No verified managed separation model; intact instrumental retained"}
