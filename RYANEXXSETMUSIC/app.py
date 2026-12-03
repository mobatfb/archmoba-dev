"""Local upload/download interface. Never expose this server to the internet."""
import json
import re
import tempfile
import zipfile
from email import policy
from email.parser import BytesParser
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from threading import BoundedSemaphore
from engine.mastering import master
from engine.presets import PROFILES
from engine.production.autonomous import auto
from engine.production.supports import support_extras,support_name,MAX_SUPPORTS

ROOT = Path(__file__).resolve().parent
MAX_UPLOAD = 200 * 1024 * 1024
SLOT = BoundedSemaphore(1)

class Handler(BaseHTTPRequestHandler):
    def respond(self, status, data, kind, extra=None):
        self.send_response(status)
        self.send_header("Content-Type", kind)
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Cache-Control", "no-store")
        self.send_header("X-Content-Type-Options", "nosniff")
        if extra:
            for k,v in extra.items():
                self.send_header(k,v)
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        if self.path == "/auto":
            self.respond(200, (ROOT/"web"/"auto.html").read_bytes(), "text/html; charset=utf-8")
        elif self.path == "/":
            self.respond(200, (ROOT/"web"/"index.html").read_bytes(), "text/html; charset=utf-8")
        else:
            self.respond(404, b"Not found", "text/plain")

    def do_POST(self):
        if self.path == "/produce":
            return self.produce_audio()
        if self.path != "/master":
            return self.respond(404, b"Not found", "text/plain")
        # Reject cross-site requests to localhost.
        if self.headers.get("Origin") != "http://127.0.0.1:8765":
            return self.respond(403, b"Origen no permitido", "text/plain")
        if not SLOT.acquire(blocking=False):
            return self.respond(429, b"Ya se esta procesando otro audio.", "text/plain")
        try:
            length = int(self.headers.get("Content-Length", "0"))
            ctype = self.headers.get("Content-Type", "")
            if not 0 < length <= MAX_UPLOAD or not ctype.startswith("multipart/form-data;"):
                raise ValueError("Carga multipart requerida, máximo 200 MB.")
            data = self.rfile.read(length)
            message = BytesParser(policy=policy.default).parsebytes(
                ("Content-Type: "+ctype+"\r\nMIME-Version: 1.0\r\n\r\n").encode()+data)
            fields = {}
            audio = None
            name = None
            for part in message.iter_parts():
                key = part.get_param("name", header="content-disposition")
                if key == "audio":
                    name = part.get_filename()
                    audio = part.get_payload(decode=True)
                else:
                    fields[key] = part.get_content()
            if not name or not audio:
                raise ValueError("Selecciona un audio.")
            name = re.sub(r"[^\w. -]", "_", Path(name).name)[:140]
            with tempfile.TemporaryDirectory(prefix="ryanexx-web-") as tmp:
                root = Path(tmp)
                source = root/name
                source.write_bytes(audio)
                result = master(source, root/"out", fields.get("profile","auto"),
                                float(fields.get("strength",65))/100, fields.get("format","wav"),
                                source_type=fields.get("source_type","mix"), pitch=fields.get("pitch","off"),
                                pitch_key=fields.get("pitch_key","auto"))
                archive = root/"master.zip"
                with zipfile.ZipFile(archive, "w", zipfile.ZIP_STORED) as z:
                    for path in result:
                        z.write(path, arcname=path.name)
                self.respond(200, archive.read_bytes(), "application/zip",
                             {"Content-Disposition":"attachment; filename=RYANEXX_MASTER.zip"})
        except (ValueError, RuntimeError, OSError) as exc:
            self.respond(400, str(exc).encode("utf-8"), "text/plain; charset=utf-8")
        finally:
            SLOT.release()

    def produce_audio(self):
        if self.headers.get("Origin") != "http://127.0.0.1:8765":
            return self.respond(403,b"Origen no permitido","text/plain")
        if not SLOT.acquire(blocking=False):
            return self.respond(429,b"Otro proceso en curso","text/plain")
        try:
            length=int(self.headers.get("Content-Length","0"))
            ctype=self.headers.get("Content-Type","")
            if not 0<length<=MAX_UPLOAD or not ctype.startswith("multipart/form-data;"):
                raise ValueError("Carga multipart requerida, máximo 200 MB total.")
            message=BytesParser(policy=policy.default).parsebytes(
                ("Content-Type: "+ctype+"\r\nMIME-Version: 1.0\r\n\r\n").encode()+self.rfile.read(length))
            fields={};uploads={};support_uploads=[]
            for part in message.iter_parts():
                key=part.get_param("name",header="content-disposition")
                if key in ("vocal","beat"):
                    uploads[key]=(part.get_filename(),part.get_payload(decode=True))
                elif key=="supports" and part.get_filename():
                    if len(support_uploads)>=MAX_SUPPORTS:raise ValueError("Maximum 12 support WAVs")
                    name=Path(part.get_filename().replace("\\","/")).name
                    support_name(name)
                    support_uploads.append((name,part.get_payload(decode=True)))
                elif key in ("name","pitch","key"):
                    fields[key]=part.get_content()
            if set(uploads)!={"vocal","beat"}:
                raise ValueError("Selecciona voz WAV y pista MP3.")
            with tempfile.TemporaryDirectory(prefix="rxx-upload-") as tmp:
                paths={}
                for role,suffix in (("vocal",".wav"),("beat",".mp3")):
                    name,data=uploads[role]
                    if not name or not data or Path(name).suffix.lower()!=suffix:
                        raise ValueError("Formato incorrecto: "+role)
                    filename=re.sub(r"[^\w. -]","_",Path(name).stem)[:100]+suffix
                    folder=Path(tmp)/role;folder.mkdir()
                    paths[role]=folder/filename;paths[role].write_bytes(data)
                support_files=[]
                for i,(name,data) in enumerate(support_uploads):
                    if not data:raise ValueError("Empty support file: "+name)
                    folder=Path(tmp)/f"support{i}";folder.mkdir()
                    path=folder/name;path.write_bytes(data);support_files.append(path)
                result=auto(paths["vocal"],paths["beat"],ROOT/"projects",
                            fields.get("name") or Path(uploads["vocal"][0]).stem,
                            extras=support_extras(support_files),
                            pitch=None if fields.get("pitch","auto")=="auto" else fields["pitch"],
                            key=fields.get("key") or None)
                # Stream the finished archive without loading it all into memory.
                archive=result["zip"]
                self.send_response(200);self.send_header("Content-Type","application/zip")
                self.send_header("Content-Length",str(archive.stat().st_size))
                self.send_header("Content-Disposition",'attachment; filename="RYANEXX_PROJECT.zip"')
                self.send_header("Cache-Control","no-store");self.end_headers()
                import shutil
                with archive.open("rb") as f:shutil.copyfileobj(f,self.wfile,1024*1024)
        except (ValueError,RuntimeError,OSError) as e:
            if isinstance(e,(BrokenPipeError,ConnectionResetError)):return
            self.respond(400,str(e).encode("utf-8"),"text/plain; charset=utf-8")
        finally:
            SLOT.release()

if __name__ == "__main__":
    print("RYANEXXSETMUSIC: http://127.0.0.1:8765")
    ThreadingHTTPServer(("127.0.0.1",8765),Handler).serve_forever()
