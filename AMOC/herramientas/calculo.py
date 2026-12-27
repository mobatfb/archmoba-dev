import json
import subprocess
import sys
import time
from pathlib import Path


def ejecutar(codigo, cancelar):
    if getattr(sys,"frozen",False):
        raise ValueError("El intérprete restringido requiere ejecutar el anfitrión .py.")
    if len(codigo)>1400:
        raise ValueError("Código demasiado largo.")
    ruta=Path(__file__).with_name("python_limitado.py")
    python=Path(sys.executable)
    if python.name.lower()=="pythonw.exe":
        python=python.with_name("python.exe")
    with subprocess.Popen([str(python),"-I","-S","-B",str(ruta)], stdin=subprocess.PIPE,
                          stdout=subprocess.PIPE,stderr=subprocess.DEVNULL,
                          creationflags=getattr(subprocess,"CREATE_NO_WINDOW",0)) as p:
        try:
            limite=time.monotonic()+4
            entrada=json.dumps(codigo,ensure_ascii=False).encode("utf-8")
            while not cancelar.is_set() and time.monotonic()<limite:
                try:
                    bruto=p.communicate(entrada,timeout=.15)[0]
                    if p.returncode or not bruto:
                        raise ValueError("El proceso de cálculo no respondió.")
                    return json.loads(bruto)
                except subprocess.TimeoutExpired:
                    entrada=None
            raise ValueError("Cálculo cancelado o tiempo agotado.")
        finally:
            if p.poll() is None:
                p.kill()
                p.communicate()
