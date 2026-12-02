import json
import shutil
import tempfile
import unittest
from pathlib import Path
from engine.ffmpeg import ff, probe
from engine.mastering import master
from engine.presets import PROFILES, load
from effects.chain import build

@unittest.skipUnless(shutil.which("ffmpeg") and shutil.which("ffprobe"), "FFmpeg required")
class Integration(unittest.TestCase):
    def test_all_formats_duration_and_peak(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            source = root/"tone.wav"
            ff(["-f","lavfi","-i","sine=frequency=440:sample_rate=48000:duration=5",
                "-af","volume=1.5","-ac","2","-c:a","pcm_s24le",source])
            result = master(source, root/"output", fmt="all")
            self.assertEqual(len(result),4)
            report=json.loads(result[-1].read_text())
            for form in ("wav","flac","mp3"):
                metrics=report["outputs"][form]["metrics"]
                self.assertLessEqual(metrics["input_tp"], -1.5)
                self.assertIsNotNone(metrics["input_i"])
            self.assertEqual(probe(result[0])["duration_ts"], probe(source)["duration_ts"])
            self.assertEqual(probe(result[0])["channels"],2)

    def test_silence_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp)
            path=root/"silence.wav"
            ff(["-f","lavfi","-i","anullsrc=r=48000:cl=mono","-t","2",path])
            with self.assertRaises(ValueError):
                master(path,root/"out")

    def test_profiles(self):
        for name in PROFILES:
            self.assertIn("[out]",build(load(name),{"low":0,"high":0},.65,2))
        self.assertNotIn("stereotools",build(load("auto"),{"low":0,"high":0},.65,1))
        self.assertEqual(build(load("auto"),{"low":0,"high":0},0,1),"[0:a:0]anull[out]")

if __name__ == "__main__":
    unittest.main()
