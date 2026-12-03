"""Release export with 24-bit triangular dither and codec-specific QC."""
from engine.ffmpeg import ff,input_args
from engine.analyzer import loudness
from engine.exporter import CODECS
from engine.normalize import peak_gain
from .quality import measure,verdict
from engine.cover import embed

def release(source,out,name,rate,samples,target,ceiling,cover_path=None):
    reports={}
    for fmt,codec in CODECS.items():
        dest=out/(name+"_MASTER."+fmt);gain=0.
        dither=fmt in ("wav","flac")
        for attempt in range(5):
            graph=f"volume={gain:.5f}dB"
            if dither:graph+=",aresample=osf=s32:output_sample_bits=24:dither_method=triangular"
            ff([*input_args(source),"-map","0:a:0","-map_metadata","-1","-af",graph,"-ar",rate,*codec,str(dest)])
            m=loudness(dest,target,ceiling,11)
            if m["input_tp"] is None:raise RuntimeError("Unmeasurable output")
            correction=peak_gain(m["input_tp"],ceiling)
            if correction==0:break
            gain+=correction
        else:raise RuntimeError("Codec true-peak limit not met")
        q=measure(dest,target,ceiling)
        qc=verdict(q,ceiling,target,samples)
        # Lossy decoding can carry a small codec padding difference; report it.
        if fmt=="mp3" and abs(q["samples_48k"]-samples)<=1152:
            qc["errors"]=[x for x in qc["errors"] if x!="Unexpected decoded sample length"]
            qc["technical_pass"]=not qc["errors"]
            if q["samples_48k"]!=samples:qc["warnings"].append("MP3 codec padding")
        if not qc["technical_pass"]:raise RuntimeError("Export failed QC: "+fmt+" "+str(qc["errors"]))
        cover=embed(dest,cover_path)
        reports[fmt]={"cover":cover,"file":dest.name,"codec_args":codec,"filter":graph,"gain_correction_db":gain,
                      "dither":"TPDF 24-bit" if dither else "not applicable","metrics":q,"qc":qc}
    return reports
