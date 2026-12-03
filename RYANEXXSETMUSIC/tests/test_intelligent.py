import unittest,tempfile
from pathlib import Path
import numpy as np
from engine.production.neural_router import Router
from effects.pro.pitch_correction import correction_curve
from engine.production.waveform_peaks import peaks
from engine.ffmpeg import ff
class Intelligence(unittest.TestCase):
    def test_neural_disabled(self):
        router=Router(False)
        self.assertEqual(router.call("crepe",{},"p")["status"],"bypassed")
    def test_external_pitch(self):
        x=np.sin(np.arange(12000)*.1)
        frames=[(i*.04,69.4,.95) for i in range(24)]
        c,r=correction_curve(x,12000,"soft","chromatic",frames)
        self.assertEqual(r["detector"],"CREPE")
        self.assertGreater(len(c),1)
    def test_real_peaks(self):
        with tempfile.TemporaryDirectory() as d:
            f=Path(d)/"tone.wav"
            ff(["-f","lavfi","-i","sine=frequency=440:duration=1:sample_rate=48000","-c:a","pcm_f32le",str(f)])
            p=peaks(f,bins=20)
            self.assertEqual(p["sample_count"],48000)
            self.assertEqual(len(p["peaks"]),20)
            self.assertTrue(all(a<0<b for a,b in p["peaks"]))
