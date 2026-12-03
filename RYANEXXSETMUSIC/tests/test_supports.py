import json,tempfile,unittest,shutil
from pathlib import Path
from engine.production.supports import support_paths,support_extras,support_name
from engine.production.autonomous import auto
from engine.production.project import digest
from engine.ffmpeg import ff

class Names(unittest.TestCase):
    def test_names(self):
        self.assertEqual(support_name("APOYO10.WAV")[0],10)
        self.assertEqual(support_name("apoyo.wav")[0],0)
        with self.assertRaises(ValueError):support_name("voz.wav")
        with tempfile.TemporaryDirectory() as d:
            p=Path(d);paths=[p/n for n in ("apoyo10.wav","apoyo2.wav","apoyo.wav")]
            for x in paths:x.write_bytes(b"x")
            self.assertEqual([x.name for x in support_paths(paths)],["apoyo.wav","apoyo2.wav","apoyo10.wav"])
            with self.assertRaises(ValueError):support_paths([paths[0],paths[0]])

@unittest.skipUnless(shutil.which("ffmpeg") and shutil.which("ffprobe"),"FFmpeg required")
class Mix(unittest.TestCase):
    def test_support_production(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)
            def tone(name,hz,codec):
                dest=p/name
                ff(["-f","lavfi","-i",f"sine=frequency={hz}:sample_rate=48000:duration=5","-c:a",codec,str(dest)])
                return dest
            v=tone("lead.wav",220,"pcm_s24le");b=tone("beat.mp3",110,"libmp3lame")
            a=tone("apoyo1.wav",330,"pcm_s24le");z=tone("apoyo2.wav",440,"pcm_s24le")
            result=auto(v,b,p/"projects",extras=support_extras([z,a]),pitch="off",separation="off",candidates=1)
            m=json.loads(result["manifest"].read_text());r=m["revisions"][-1]
            self.assertEqual(r["support_count"],2)
            self.assertEqual(r["support_mix"]["count"],2)
            self.assertLessEqual(r["support_mix"]["gain_db"],0)
            self.assertEqual(m["tracks"][2]["sha256"],digest(a))
            self.assertEqual(m["tracks"][3]["sha256"],digest(z))
            self.assertTrue((result["manifest"].parent/"originals"/"apoyo1.wav").is_file())
            self.assertEqual(r["offset_samples"][0],r["offset_samples"][2])
            self.assertTrue((result["output"]/(m["project"]+"_APOYOS.wav")).is_file())
            self.assertTrue((result["output"]/(m["project"]+"_VOZ_PRINCIPAL.wav")).is_file())
            self.assertEqual(r["tracks"]["track3"]["config"]["pitch"],"off")
            self.assertEqual(r["tracks"]["track4"]["config"]["pitch"],"off")
