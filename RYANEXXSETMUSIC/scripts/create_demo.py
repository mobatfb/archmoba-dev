from pathlib import Path
import subprocess
import sys

out = Path(sys.argv[1] if len(sys.argv)>1 else "output/demo.wav")
out.parent.mkdir(parents=True, exist_ok=True)
subprocess.run(["ffmpeg","-nostdin","-y","-v","error","-f","lavfi","-i",
                "aevalsrc=0.16*sin(2*PI*110*t)+0.08*sin(2*PI*440*t)+0.02*sin(2*PI*6000*t)|0.15*sin(2*PI*110*t)+0.06*sin(2*PI*550*t):s=48000:d=8",
                "-c:a","pcm_s24le",str(out)],check=True)
