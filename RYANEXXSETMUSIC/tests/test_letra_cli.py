import contextlib
import io
import tempfile
import unittest
from pathlib import Path
from engine.production.lyrics import make_srt,NOTICE
from letra import transcribe,main

class Fake:
    def __init__(self,status="applied"):self.status=status;self.calls=[]
    def run(self,name,req):
        self.calls.append((name,req))
        return {"status":self.status,"reason":"Test unavailable","segments":[
            {"start":1.2,"end":2.4,"text":"Mi voz original","review":False},
            {"start":5.2,"end":6.0,"text":"Otra frase","review":True}]}

class StandaloneLyricsTests(unittest.TestCase):
    def test_formats_reuse_and_manual_preservation(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d);v=p/"voz coro en 2m27s.wav";v.write_bytes(b"voice")
            out=p/"lyrics";f=Fake()
            data,text,root,r=transcribe(v,out,offset=.3,manager=f)
            self.assertEqual(data["status"],"transcribed")
            self.assertEqual(f.calls[0][1]["language"],"es")
            self.assertIn("Mi voz original",text)
            self.assertIn("00:00:01,500 --> 00:00:02,700",(r/"LETRA.srt").read_text(encoding="utf-8"))
            self.assertIn("[00:01.50]",(r/"LETRA.lrc").read_text(encoding="utf-8"))
            self.assertTrue((root/data["srt"]).is_file())
            data,_,_,r2=transcribe(v,out,offset=1.,manager=f)
            self.assertTrue(data["reused"])
            self.assertEqual(len(f.calls),1)
            self.assertNotEqual(r,r2)
            self.assertIn("00:00:02,200",(r2/"LETRA.srt").read_text(encoding="utf-8"))
            (root/"LETRA.txt").write_text("Letra corregida",encoding="utf-8")
            data,text,_,r3=transcribe(v,out,manager=f)
            self.assertEqual(data["status"],"provided")
            self.assertEqual(text,"Letra corregida")
            self.assertFalse((r3/"LETRA.srt").exists())
            self.assertFalse((r3/"LETRA.lrc").exists())
            self.assertEqual(v.read_bytes(),b"voice")
    def test_pending_exit_and_retry(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d);v=p/"v.wav";v.write_bytes(b"voice")
            out=p/"lyrics";err=io.StringIO()
            with contextlib.redirect_stdout(io.StringIO()),contextlib.redirect_stderr(err):
                code=main([str(v),"-o",str(out)],Fake("unavailable"))
            self.assertEqual(code,2)
            self.assertIn("setup_neural.py",err.getvalue())
            self.assertEqual((out/"LETRA.txt").read_text(encoding="utf-8"),NOTICE)
            data,_,_,report=transcribe(v,out,manager=Fake())
            self.assertEqual(data["status"],"transcribed")
            self.assertTrue((report/"LETRA.srt").exists())
    def test_output_collision(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d);a=p/"a.wav";b=p/"b.wav";a.write_bytes(b"a");b.write_bytes(b"b")
            out=p/"lyrics"
            transcribe(a,out,manager=Fake())
            with self.assertRaises(ValueError):transcribe(b,out,manager=Fake())
            with self.assertRaises(ValueError):transcribe(a,out,language="en",manager=Fake())
    def test_srt_offsets(self):
        rows=[{"start":0.,"end":.5,"text":"first"},{"start":.7,"end":1.5,"text":"second"}]
        s=make_srt(rows,-1.)
        self.assertNotIn("first",s)
        self.assertIn("1\n00:00:00,000 --> 00:00:00,500\nsecond",s)

if __name__=="__main__":unittest.main()
