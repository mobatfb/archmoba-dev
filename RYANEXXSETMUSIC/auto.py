"""RYANEXX AUTONOMOUS STUDIO — two files in, finished project out."""
import argparse
from pathlib import Path
from engine.production.autonomous import auto,produce
from effects.pro.pitch_correction import MODES
from engine.production.supports import support_extras
ROOT=Path(__file__).resolve().parent
def main():
    a=argparse.ArgumentParser(description=__doc__)
    a.add_argument("vocal",nargs="?");a.add_argument("beat",nargs="?")
    a.add_argument("supports",nargs="*",help="Optional apoyo.wav, apoyo1.wav, apoyo2.wav, ...")
    a.add_argument("--support",action="append",default=[],help="Additional named support WAV; repeat as needed")
    a.add_argument("--replay",help="Existing v2 .rxxmprj session; new revision")
    a.add_argument("--projects",default=str(ROOT/"projects"));a.add_argument("--name")
    a.add_argument("--pitch",choices=tuple(MODES),help="Default: automatically choose")
    a.add_argument("--key");a.add_argument("--candidates",type=int,default=5)
    a.add_argument("--stems",choices=("auto","on","off"),default="auto")
    a.add_argument("--lyrics-language",default="auto",help="Lyrics language code, e.g. es, or auto")
    a.add_argument("--no-neural",action="store_true",help="Use DSP only")
    a.add_argument("--neural-model",help="Local compatible FFmpeg arnndn model")
    a.add_argument("--reference");a.add_argument("--extra",action="append",default=[],metavar="ROLE=FILE")
    x=a.parse_args()
    try:
        args=dict(pitch=x.pitch,key=x.key,candidates=x.candidates,separation=x.stems,neural_model=x.neural_model,neural_enabled=not x.no_neural,lyrics_language=x.lyrics_language)
        if x.replay:
            if x.vocal or x.beat or x.supports or x.support:a.error("--replay uses the existing project inputs")
            result=produce(x.replay,replay=True,**args)
        else:
            if not x.vocal or not x.beat:a.error("Provide vocal.wav beat.mp3 or --replay project.rxxmprj")
            extras=[tuple(s.split("=",1)) for s in x.extra]
            if any(len(t)!=2 for t in extras):a.error("Extra format ROLE=FILE")
            extras.extend(support_extras([*x.supports,*x.support]))
            result=auto(x.vocal,x.beat,x.projects,x.name,extras,x.reference,**args)
        for k,p in result.items():print(k,p)
    except (ValueError,RuntimeError,OSError) as e:a.exit(1,f"Production error: {e}\n")
if __name__=="__main__":main()
