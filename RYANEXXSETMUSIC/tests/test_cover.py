import json,hashlib,shutil,tempfile,unittest
from pathlib import Path
from engine.cover import default_cover,cover_info,embed,read_cover,project_cover,data_url
from engine.ffmpeg import ff
from engine.exporter import CODECS

class Cover(unittest.TestCase):
    def test_verified_default(self):
        c=default_cover();self.assertEqual(cover_info(c)["width"],1000)
        self.assertTrue(data_url(c).startswith("data:image/jpeg;base64,"))
    @unittest.skipUnless(shutil.which("ffmpeg"),"FFmpeg required")
    def test_tagging_preserves_decoded_audio(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d)
            for ext,codec in CODECS.items():
                path=root/("demo."+ext)
                ff(["-f","lavfi","-i","sine=frequency=440:duration=2:sample_rate=48000","-ac","2",*codec,path])
                def decoded_hash():
                    return ff(["-i",path,"-map","0:a:0","-c:a","pcm_s32le","-f","hash","-hash","sha256","-"]).stdout.strip()
                before=decoded_hash()
                self.assertTrue(before.startswith("SHA256="))
                info=embed(path)
                self.assertEqual(read_cover(path)["sha256"],cover_info(default_cover())["sha256"])
                self.assertEqual(decoded_hash(),before)
                embed(path) # idempotent: exactly one front picture
                self.assertEqual(read_cover(path)["sha256"],info["sha256"])
                self.assertEqual(decoded_hash(),before)
    def test_project_snapshot(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d);reports=root/"reports"/"v001";reports.mkdir(parents=True)
            snapshot,meta=project_cover(root,reports)
            self.assertEqual((root/"COVER.jpg").read_bytes(),default_cover().read_bytes())
            self.assertEqual(snapshot.read_bytes(),default_cover().read_bytes())
            self.assertEqual(meta["sha256"],cover_info(default_cover())["sha256"])
