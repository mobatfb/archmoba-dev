import tempfile,unittest,shutil
from pathlib import Path
import numpy as np
from effects.pro.pitch_correction import estimate,correction_curve,parse_key,apply,MODES
from effects.pro.silence_guard import guard_gains,apply as guard
from effects.pro.transient_shaper import envelope_gains
from effects.pro.dynamic_unmasking import graph
from effects.pro.config import settings
from engine.ffmpeg import ff,probe
from engine.pcm import decode_raw

class DSP(unittest.TestCase):
    def test_pitch_modes(self):
        fs=12000;t=np.arange(fs*2)/fs
        f=440*2**(.35/12);x=.15*np.sin(2*np.pi*f*t)
        note,c=estimate(x[:768],fs)
        self.assertAlmostEqual(note,69.35,delta=.08)
        self.assertGreater(c,.9)
        soft,m=correction_curve(x,fs,"soft","chromatic")
        hard,n=correction_curve(x,fs,"robotic","chromatic")
        self.assertGreater(n["max_correction_cents"],m["max_correction_cents"])
        self.assertLessEqual(n["max_correction_cents"],200)
        self.assertEqual(parse_key("Bb:min")[0],"A#:min")
        self.assertEqual(len(MODES),6)

    def test_guard_does_not_gate_active_audio(self):
        r=np.r_[np.ones(50)*.2,np.zeros(100),np.ones(50)*.01]
        y=np.ones(200)*.1
        g,spans=guard_gains(r,y)
        self.assertEqual(g[0],1);self.assertEqual(g[-1],1)
        self.assertLess(g[100],.02)
        self.assertEqual(len(spans),1)

    def test_transients_and_validation(self):
        g=envelope_gains(np.r_[np.ones(40)*.02,.5,np.ones(40)*.02],1)
        self.assertGreater(g[40],1)
        with self.assertRaises(ValueError):settings(overrides={"unmask":2})
        self.assertEqual(graph(0),"[0:a][1:a]amix=inputs=2:normalize=0:duration=first[out]")

@unittest.skipUnless(shutil.which("ffmpeg") and shutil.which("ffprobe"),"FFmpeg required")
class Render(unittest.TestCase):
    def test_pitch_and_silence(self):
        with tempfile.TemporaryDirectory() as d:
            r=Path(d);source=r/"src.wav";tuned=r/"tuned.wav"
            ff(["-f","lavfi","-i","sine=frequency=449:sample_rate=48000:duration=2","-c:a","pcm_f32le",str(source)])
            result=apply(source,tuned,48000,1,96000,"aggressive","chromatic")
            self.assertTrue(result["applied"])
            self.assertEqual(probe(tuned)["duration_ts"],96000)
            x=decode_raw(tuned,r/"tuned.raw",12000,1)
            n,_=estimate(x[6000:6768,0],12000)
            self.assertIsNotNone(n)
            self.assertLess(abs(n-69),abs(12*np.log2(449/440)))
            del x
            silent=r/"quiet.wav";noisy=r/"noisy.wav";guarded=r/"guarded.wav"
            ff(["-f","lavfi","-i","aevalsrc=if(lt(t\\,1)\\,0.2*sin(2*PI*440*t)\\,0):s=48000:d=3","-c:a","pcm_f32le",str(silent)])
            ff(["-f","lavfi","-i","sine=frequency=330:sample_rate=48000:duration=3","-c:a","pcm_f32le",str(noisy)])
            info=guard(silent,noisy,guarded,48000,1)
            self.assertGreater(info["attenuated_blocks"],0)
            a=decode_raw(guarded,r/"guarded.raw",48000,1)
            self.assertLess(float(np.max(np.abs(a[96000:120000]))),.002)
            self.assertEqual(len(a),144000)
            del a

    def test_two_track_unmasking(self):
        with tempfile.TemporaryDirectory() as d:
            r=Path(d);out=r/"mix.wav"
            ff(["-f","lavfi","-i","sine=frequency=440:sample_rate=48000:duration=2",
                "-f","lavfi","-i","sine=frequency=900:sample_rate=48000:duration=2",
                "-filter_complex",graph(.5),"-map","[out]","-c:a","pcm_f32le",str(out)])
            self.assertEqual(probe(out)["duration_ts"],96000)
