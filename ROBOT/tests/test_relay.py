#!/usr/bin/env python3
import base64,json,pathlib,sys,tempfile,unittest,subprocess
ROOT=pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/"community"))
from relay import Repository
class RelayTest(unittest.TestCase):
    def test_signed_release_and_tamper(self):
        with tempfile.TemporaryDirectory() as t:
            t=pathlib.Path(t);pack=t/"package.json"
            subprocess.run([sys.executable,str(ROOT/"tools/export_package.py"),str(pack)],check=True)
            repo=Repository(ROOT/"channel/public.pem",t/"stored.json")
            self.assertTrue(repo.put(pack.read_bytes()))
            self.assertEqual(json.loads(repo.get()),json.loads(pack.read_bytes()))
            corrupt=json.loads(pack.read_bytes());corrupt["brain"]=base64.b64encode(b"tampered").decode()
            with self.assertRaises(Exception):repo.put(json.dumps(corrupt).encode())
            self.assertEqual(json.loads(repo.get()),json.loads(pack.read_bytes()))
if __name__=="__main__":unittest.main()
