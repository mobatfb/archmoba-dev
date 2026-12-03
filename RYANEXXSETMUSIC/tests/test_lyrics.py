import tempfile,unittest,json,zipfile
from pathlib import Path
from engine.production.lyrics import generate,NOTICE
from engine.production.project import archive

class Fake:
    def __init__(self,status="applied"):self.status=status;self.calls=[]
    def run(self,name,req):
        self.calls.append((name,req))
        return {"status":self.status,"model":"test-double","package_version":"test",
                "segments":[{"start":1.2,"end":2.4,"text":"Mi voz y mi canción","review":False},
                            {"start":5.2,"end":6.0,"text":"Otra frase","review":True}]}
class Lyrics(unittest.TestCase):
    def test_generated_reused_and_manual_preserved(self):
        with tempfile.TemporaryDirectory() as t:
            p=Path(t);v=p/"lead.wav";v.write_bytes(b"source")
            reports=p/"reports"/"v001";reports.mkdir(parents=True);f=Fake()
            r,text=generate(p,reports,"Mi tema",v,.3,f)
            self.assertEqual(r["status"],"transcribed")
            self.assertIn("Mi voz y mi canción",text)
            self.assertIn("[00:01.50]",(reports/"LETRA.lrc").read_text(encoding="utf-8"))
            self.assertEqual(r["uncertain_segments"],1)
            self.assertEqual(f.calls[0][0],"whisper")
            second=p/"reports"/"v002";second.mkdir()
            r,_=generate(p,second,"Mi tema",v,.5,f)
            self.assertTrue(r["reused"]);self.assertEqual(len(f.calls),1)
            (p/"LETRA.txt").write_text("Letra revisada por el artista\n",encoding="utf-8")
            third=p/"reports"/"v003";third.mkdir()
            r,text=generate(p,third,"Mi tema",v,.5,f)
            self.assertEqual(r["status"],"provided");self.assertEqual(text,"Letra revisada por el artista\n")
            self.assertFalse((third/"LETRA.lrc").exists())
            self.assertEqual(len(f.calls),1)
            (p/"originals").mkdir();(p/"exports"/"v003").mkdir(parents=True)
            manifest=p/"song.rxxmprj";manifest.write_text("{}")
            z=archive(manifest,"v003")
            with zipfile.ZipFile(z) as a:
                self.assertIn(p.name+"/LETRA.txt",a.namelist())
                self.assertIn(p.name+"/reports/v003/LYRICS.json",a.namelist())
    def test_pending_retried_without_fabricating_words(self):
        with tempfile.TemporaryDirectory() as t:
            p=Path(t);v=p/"lead.wav";v.write_bytes(b"source")
            a=p/"reports"/"v001";a.mkdir(parents=True)
            r,text=generate(p,a,"Tema",v,0,Fake("unavailable"))
            self.assertEqual(r["status"],"pending");self.assertEqual(text,NOTICE)
            b=p/"reports"/"v002";b.mkdir()
            r,text=generate(p,b,"Tema",v,0,Fake())
            self.assertEqual(r["status"],"transcribed")
            self.assertIn("Otra frase",text)
    def test_existing_lyrics_preserved(self):
        with tempfile.TemporaryDirectory() as t:
            p=Path(t);v=p/"lead.wav";v.write_bytes(b"source")
            (p/"LETRA.txt").write_text("Versos originales",encoding="utf-8")
            a=p/"reports"/"v001";a.mkdir(parents=True);f=Fake()
            r,text=generate(p,a,"Tema",v,0,f)
            self.assertEqual(r["status"],"provided")
            self.assertEqual(text,"Versos originales");self.assertFalse(f.calls)
