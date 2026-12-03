import json,tempfile,unittest,shutil
from pathlib import Path
import numpy as np
from engine.ffmpeg import ff,probe
from engine.production.autonomous import auto,produce
from engine.production.project import digest,load
from engine.intelligence.analyze import rhythm,tonal_key,MAJ
from engine.intelligence.advanced import sections
from engine.production.optimization import candidate_specs

class Analyze(unittest.TestCase):
    def test_bpm_key(self):
        onset=np.zeros(600);onset[::25]=1
        self.assertAlmostEqual(rhythm(onset)["bpm"],120,delta=5)
        self.assertEqual(tonal_key(MAJ)["key"],"C:maj")
        self.assertEqual(tonal_key(np.zeros(12))["key"],"chromatic")
    def test_candidates(self):
        spec=candidate_specs({"unmask":.4,"target_lufs":-12},8,"spoken_or_rap")
        self.assertEqual(len(spec),8);self.assertTrue(any(s["repair"] for s in spec))

@unittest.skipUnless(shutil.which("ffmpeg") and shutil.which("ffprobe"),"FFmpeg required")
class EndToEnd(unittest.TestCase):
    def test_two_files_full_production(self):
        with tempfile.TemporaryDirectory() as tmp:
            d=Path(tmp);v=d/"lead.wav";b=d/"beat.mp3"
            ff(["-f","lavfi","-i","aevalsrc=if(lt(t\\,4)\\,0.10*sin(2*PI*223*t)*(0.65+0.3*sin(2*PI*2*t))\\,0):s=48000:d=5","-c:a","pcm_s24le",str(v)])
            ff(["-f","lavfi","-i","aevalsrc=if(lt(t\\,4)\\,0.12*sin(2*PI*110*t)+0.05*sin(2*PI*261.626*t)+0.03*sin(2*PI*329.628*t)\\,0):s=48000:d=5","-ac","2","-c:a","libmp3lame","-b:a","320k",str(b)])
            result=auto(v,b,d/"projects",pitch="off",candidates=2,separation="off")
            p=json.loads(result["manifest"].read_text());r=p["revisions"][-1]
            self.assertEqual(p["status"],"technical_pass")
            self.assertEqual(len(r["candidates"]),2)
            self.assertEqual(set(r["exports"]),{"wav","flac","mp3"})
            self.assertTrue(all(x["qc"]["technical_pass"] for x in r["exports"].values()))
            self.assertEqual(digest(v),p["tracks"][0]["sha256"])
            self.assertEqual(digest(b),p["tracks"][1]["sha256"])
            self.assertTrue(result["zip"].is_file())
            import zipfile
            html=result["visualizer"].read_text()
            self.assertIn('id="project-data"',html)
            self.assertIn('id="lyricsText"',html)
            self.assertTrue(result["lyrics"].is_file())
            self.assertTrue(result["cover"].is_file())
            from engine.cover import read_cover,cover_info
            for audio in result["output"].iterdir():
                if audio.suffix.lower() in (".wav",".mp3",".flac"):
                    self.assertEqual(read_cover(audio)["sha256"],cover_info(result["cover"])["sha256"])
            self.assertTrue((result["report"].parent/"LYRICS.json").is_file())
            self.assertNotIn("__RXX_EMBEDDED_DATA__",html)
            self.assertNotIn("fetch(",html)
            visual=json.loads((result["report"].parent/"VISUAL_SUMMARY.json").read_text())
            self.assertEqual(visual["tracks"][-1]["role"],"master")
            self.assertTrue(any(abs(x[0])+abs(x[1])>0 for x in visual["tracks"][-1]["waveform"]["peaks"]))
            with zipfile.ZipFile(result["zip"]) as archive:
                self.assertIn(p["project"]+"/VISUALIZADOR_PROYECTO.html",archive.namelist())
                self.assertIn(p["project"]+"/COVER.jpg",archive.namelist())
                self.assertIn(p["project"]+"/reports/v001/COVER.jpg",archive.namelist())
            load(result["manifest"])
            self.assertEqual(probe(result["output"]/(p["project"]+"_MASTER.wav"))["duration_ts"],r["length_samples"])
            # Stored revision settings are sufficient for a new revision.
            again=produce(result["manifest"],replay=True,separation="off")
            self.assertNotEqual(result["revision"],again["revision"])
            p2=json.loads(again["manifest"].read_text())
            self.assertEqual(p2["revisions"][-1]["replay_of"],r["id"])
