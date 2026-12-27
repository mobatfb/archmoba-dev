#!/usr/bin/env python3
"""Omni IA · Instalador local de Qwen con Ollama y modelos de video Wan. Python 3.9+ con Tk."""
import ctypes
import http.client
import json
import os
import platform
import queue
import re
import shutil
import subprocess
import tempfile
import threading
import time
import urllib.request
from pathlib import Path
from urllib.request import Request, build_opener, HTTPRedirectHandler
from urllib.parse import urlsplit

SYSTEM = platform.system()
WIN = SYSTEM == "Windows"
if SYSTEM not in ("Windows", "Linux"):
    raise SystemExit("Omni IA requiere Windows o Linux.")
try:
    import tkinter as tk
    from tkinter import ttk, messagebox, filedialog
    from tkinter.scrolledtext import ScrolledText
except ImportError:
    raise SystemExit("Falta Tkinter. En Debian o Ubuntu instala python3-tk." if not WIN
                     else "Activa Tcl/Tk en el instalador de Python.")

INSTALADOR = "https://ollama.com/install.sh"
SETUP = "https://ollama.com/download/OllamaSetup.exe"
FLAGS = getattr(subprocess, "CREATE_NO_WINDOW", 0)
GIB = 1024**3
PROMPT = "Preséntate brevemente como Omni IA en español y explica para qué puedes ayudar."
BG, INK, ACC = "#eef1fb", "#233155", "#603fd1"
FONT = "Segoe UI" if WIN else "DejaVu Sans"
events = queue.Queue()
cancel = threading.Event()

# Familia, versión, etiqueta oficial de Ollama y variantes locales.
# Las mejoras son orientativas y dependen de la cuantización y del equipo.
CATALOGO = {
    "Qwen": {
        "3.5": ("qwen3.5", "0.8 2 4 9 27 35 122",
                "Asistente multimodal para conversar, redactar y analizar imágenes.",
                "Integra visión y texto en la misma familia. Las imágenes requieren un cliente compatible."),
        "3": ("qwen3", "0.6 1.7 4 8 14 30 32 235",
              "Asistente de texto para explicar, razonar y programar.",
              "Incorpora modos de respuesta directa y razonamiento para problemas con varios pasos."),
        "2.5": ("qwen2.5", "0.5 1.5 3 7 14 32 72",
                "Redacción, resúmenes y extracción de información.",
                "Refuerza el seguimiento de instrucciones y la producción de tablas y datos estructurados."),
        "2": ("qwen2", "0.5 1.5 7 72",
              "Chat y traducción para aplicaciones de texto.",
              "Amplía la cobertura multilingüe y ofrece variantes compactas para equipos modestos."),
        "1.5": ("qwen", "0.5 1.8 4 7 14 32 72 110",
                "Generación anterior para conversación básica y tareas de texto.",
                "Ofrece compatibilidad con proyectos que ya utilizan las etiquetas originales de Qwen.")
    },
    "Qwen Coder": {
        "3": ("qwen3-coder", "30 480",
              "Programación, análisis de repositorios y edición de código.",
              "Está orientado a trabajar con contextos amplios y herramientas de desarrollo."),
        "2.5": ("qwen2.5-coder", "0.5 1.5 3 7 14 32",
                "Asistente especializado en escribir, explicar y reparar código.",
                "Prioriza la generación de código y la corrección de errores frente al chat general.")
    },
    "Qwen VL": {
        "3": ("qwen3-vl", "2 4 8 30 32 235",
              "Modelo de visión y lenguaje para imágenes, capturas y documentos.",
              "Permite interpretar elementos visuales además del texto si el cliente envía imágenes.")
    }
}



# Puntos de control originales de Wan-AI. No se ejecuta código del repositorio.
WAN = {
    "2.2": {
        "TI2V · 5B": ("TI2V-5B", "Genera video a partir de texto o una imagen.",
                       "Combina ambas entradas en un modelo de 5B y admite 720p a 24 fps."),
        "T2V · A14B": ("T2V-A14B", "Crea secuencias de video desde una descripción.",
                       "Usa expertos especializados en diferentes fases de generación. Admite 480p y 720p."),
        "I2V · A14B": ("I2V-A14B", "Genera movimiento desde una imagen de referencia.",
                       "La imagen guía la composición inicial. Admite 480p y 720p."),
        "S2V · 14B": ("S2V-14B", "Crea un video guiado por una voz y una imagen.",
                      "Añade la voz como guía del movimiento y la expresión."),
        "Animate · 14B": ("Animate-14B", "Anima un personaje a partir de una referencia y un video.",
                          "Permite transferir gestos y movimientos del video de referencia.")
    },
    "2.1": {
        "T2V · 1.3B": ("T2V-1.3B", "Convierte una descripción de texto en video a 480p.",
                       "Variante compacta para comenzar con menos memoria que la edición de 14B."),
        "T2V · 14B": ("T2V-14B", "Convierte una descripción de texto en video.",
                      "Añade la opción de 720p además de 480p y requiere más memoria que 1.3B."),
        "I2V · 14B · 480p": ("I2V-14B-480P", "Anima una imagen inicial a 480p.",
                             "Usa una imagen para guiar la escena con menor carga que la versión de 720p."),
        "I2V · 14B · 720p": ("I2V-14B-720P", "Anima una imagen inicial a 720p.",
                             "Ofrece mayor resolución que 480p a cambio de más procesamiento."),
        "FLF2V · 14B": ("FLF2V-14B-720P", "Crea una transición entre dos imágenes a 720p.",
                        "Controla tanto el primer fotograma como el último."),
        "VACE · 1.3B": ("VACE-1.3B", "Genera o edita video a 480p.",
                        "Permite guiar la edición con imágenes, máscaras o video de referencia."),
        "VACE · 14B": ("VACE-14B", "Genera o edita video a 480p y 720p.",
                       "Aporta una opción de mayor resolución que VACE 1.3B.")
    }
}
WAN_IDS = {f"Wan{v}-{datos[0]}" for v, modos in WAN.items() for datos in modos.values()}
BASE_WAN = Path.home() / "OmniIA" / "Wan"
MARCA_WAN = ".omniia-wan.json"


def archivo_wan(carpeta, nombre):
    partes = nombre.split("/")
    if any(not p or p in (".", "..") or not re.fullmatch(r"[A-Za-z0-9_.+-]+", p) for p in partes):
        raise ValueError("Nombre de archivo no válido en el catálogo Wan.")
    destino = carpeta.joinpath(*partes)
    if carpeta.is_symlink() or carpeta.resolve() not in destino.resolve().parents or destino.is_symlink():
        raise ValueError("La ruta Wan está fuera de la carpeta del modelo.")
    return destino


def wan_instalados():
    locales = set()
    for modelo in WAN_IDS:
        carpeta = BASE_WAN / modelo
        try:
            manifest = json.loads((carpeta / MARCA_WAN).read_text(encoding="utf-8"))
            archivos = manifest["archivos"]
            if (manifest["modelo"] == modelo and archivos and
                    all(archivo_wan(carpeta, n).stat().st_size == t for n, t in archivos.items())):
                locales.add(modelo)
        except (OSError, ValueError, TypeError, KeyError, AttributeError, RuntimeError):
            continue
    return locales


class RedireccionWan(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        u = urlsplit(newurl)
        host = u.hostname or ""
        if (u.scheme != "https" or u.username or u.password or u.port not in (None, 443)
                or not (host == "huggingface.co" or host.endswith((".huggingface.co", ".hf.co")))):
            raise RuntimeError("El destino de descarga no pertenece a Hugging Face.")
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def descargar_wan(modelo):
    import hashlib
    if modelo not in WAN_IDS:
        raise ValueError("Modelo Wan no reconocido.")
    if modelo in wan_instalados():
        log("Wan ya está instalado. Se omite la descarga.")
        return True
    carpeta = BASE_WAN / modelo
    repo = "Wan-AI/" + modelo
    servidor = "https://huggingface.co"
    web = build_opener(RedireccionWan())
    stage(3, "Consultando " + repo)
    with web.open(servidor + "/api/models/" + repo + "?blobs=true", timeout=30) as r:
        datos = json.loads(r.read(8 * 1024 * 1024))
    revision = datos["sha"]
    if not re.fullmatch("[a-f0-9]{40}", revision):
        raise RuntimeError("Revisión de Wan no válida.")
    archivos = {}
    for item in datos["siblings"]:
        nombre = item["rfilename"]
        # Solo los pesos, configuraciones y recursos del modelo.
        if nombre.endswith((".py", ".sh", ".exe", ".bat", ".md")) or nombre.startswith("."):
            continue
        ruta = archivo_wan(carpeta, nombre)
        size = item["size"]
        lfs = item.get("lfs") or {}
        digest = lfs.get("sha256") or item.get("blobId")
        if (type(size) is not int or size < 0 or not isinstance(digest, str)
                or not re.fullmatch(r"[a-f0-9]{40}|[a-f0-9]{64}", digest)):
            raise RuntimeError("Faltan metadatos para verificar " + nombre)
        archivos[nombre] = (ruta, size, digest)
    if not any(n.endswith((".safetensors", ".pth", ".bin")) for n in archivos):
        raise RuntimeError("No se encontraron los pesos de Wan.")
    total = sum(t for _, t, _ in archivos.values())
    carpeta.mkdir(parents=True, exist_ok=True)
    if carpeta.is_symlink():
        raise RuntimeError("Se requiere una carpeta de modelo local.")
    def huella(size, digest):
        if len(digest) == 64:
            return hashlib.sha256()
        return hashlib.sha1(f"blob {size}\0".encode())
    def verificar(ruta, h):
        with ruta.open("rb") as f:
            for bloque in iter(lambda: f.read(4*1024*1024), b""):
                check()
                h.update(bloque)
    pendientes = []
    faltan = 0
    for nombre, (ruta, size, digest) in archivos.items():
        check()
        if ruta.exists():
            stage(3, "Verificando " + nombre)
            h = huella(size, digest)
            verificar(ruta, h)
            if h.hexdigest() != digest:
                raise RuntimeError("El archivo local difiere del oficial. Se conservó sin reemplazar: " + str(ruta))
            continue
        parcial = ruta.with_name(ruta.name + "." + digest[:16] + ".part")
        if parcial.is_symlink():
            raise RuntimeError("Archivo parcial no válido.")
        inicio = parcial.stat().st_size if parcial.exists() else 0
        if inicio > size:
            raise RuntimeError("Revisa el archivo parcial " + str(parcial))
        pendientes.append((nombre, ruta, parcial, inicio, size, digest))
        faltan += size - inicio
    libre = shutil.disk_usage(carpeta).free
    if libre < faltan + 512 * 1024**2:
        raise RuntimeError(f"Faltan {faltan/GIB:.2f} GiB por descargar y solo hay {libre/GIB:.2f} GiB libres.")
    if faltan and not ask(f"{modelo}\n\nDescarga pendiente: {faltan/GIB:.2f} GiB\n"
                           f"Espacio libre: {libre/GIB:.2f} GiB\nDestino: {carpeta}\n\n"
                           "Se instalarán los archivos del modelo. Para generar video hace falta un motor Wan compatible. ¿Continuar?"):
        return False
    hechos = total - faltan
    ultimo = 0
    for nombre, ruta, parcial, inicio, size, digest in pendientes:
        check()
        ruta.parent.mkdir(parents=True, exist_ok=True)
        url = f"{servidor}/{repo}/resolve/{revision}/{nombre}"
        h = huella(size, digest)
        if inicio:
            verificar(parcial, h)
        if inicio < size:
            cab = {"Accept-Encoding":"identity"}
            if inicio:
                cab["Range"] = f"bytes={inicio}-"
            with web.open(Request(url, headers=cab), timeout=120) as src:
                if src.status == 200 and inicio:
                    hechos -= inicio
                    inicio = 0
                    h = huella(size, digest)
                if src.status == 206 and not src.headers.get("Content-Range","").startswith(f"bytes {inicio}-"):
                    raise RuntimeError("Rango de descarga incorrecto.")
                with parcial.open("ab" if inicio else "wb") as out:
                    while True:
                        check()
                        chunk = src.read(2*1024*1024)
                        if not chunk:
                            break
                        if out.tell() + len(chunk) > size:
                            raise RuntimeError("La descarga supera el tamaño oficial.")
                        out.write(chunk)
                        h.update(chunk)
                        hechos += len(chunk)
                        if time.monotonic() - ultimo > .25:
                            stage(3, f"{modelo} · {hechos/GIB:.2f} de {total/GIB:.2f} GiB", 100*hechos/total)
                            ultimo = time.monotonic()
        elif not size:
            parcial.touch()
        if parcial.stat().st_size != size:
            raise RuntimeError("Descarga incompleta. Pulsa Instalar para continuar.")
        if h.hexdigest() != digest:
            parcial.unlink()
            raise RuntimeError("Falló la verificación de " + nombre + ". Pulsa Instalar para reintentar.")
        if ruta.exists():
            raise RuntimeError("El destino ya existe. No se ha reemplazado.")
        parcial.rename(ruta)
    registro = {"modelo":modelo, "revision":revision, "archivos":{n:t for n,(_,t,_) in archivos.items()}}
    with tempfile.NamedTemporaryFile("w", dir=carpeta, delete=False, encoding="utf-8") as out:
        json.dump(registro, out)
    os.replace(out.name, carpeta / MARCA_WAN)
    stage(3, modelo + " · instalado", 100)
    log("Archivos Wan guardados en " + str(carpeta))
    return True


def orientacion(familia, version, tam):
    prefijo, variantes, uso, diferencia = CATALOGO[familia][version]
    valores = variantes.split()
    indice = valores.index(tam)
    n = float(tam)
    if n < 1:
        objetivo = "Clasificación, respuestas cortas y tareas muy sencillas."
    elif n <= 2:
        objetivo = "Conversación breve y resúmenes sencillos en equipos con poca RAM."
    elif n <= 4:
        objetivo = "Mejor equilibrio entre consumo y detalle para consultas cotidianas."
    elif n <= 9:
        objetivo = "Explicaciones más completas y seguimiento de varias instrucciones."
    elif n <= 14:
        objetivo = "Análisis de varias condiciones y redacción con más matices."
    elif n <= 32:
        objetivo = "Tareas exigentes de análisis, programación y revisión de documentos."
    elif n <= 72:
        objetivo = "Trabajo especializado y consultas complejas en equipos de gran memoria."
    else:
        objetivo = "Cargas intensivas para estaciones de trabajo o servidores de alta capacidad."
    if familia == "Qwen Coder":
        objetivo = ("Funciones cortas y autocompletado." if n <= 3 else
                    "Detección de errores y refactorización de funciones." if n <= 8 else
                    "Revisión de cambios que afectan a varios archivos." if n <= 32 else
                    "Análisis de proyectos grandes en servidores de alta capacidad.")
    elif familia == "Qwen VL":
        objetivo = ("Lectura de imágenes sencillas y etiquetas." if n <= 2 else
                    "Descripción de capturas y lectura de texto en imágenes." if n <= 4 else
                    "Interpretación de gráficos con varios elementos." if n <= 8 else
                    "Análisis de documentos visuales densos y escenas complejas.")
    if indice:
        anterior = valores[indice - 1]
        coste = f"Frente a {anterior}B puede captar más detalles, pero suele requerir más memoria."
    else:
        coste = "Es el tamaño más pequeño de esta lista. Prioriza el ahorro de memoria."
    if (prefijo, tam) in {("qwen3.5","35"), ("qwen3","30"), ("qwen3","235"),
                           ("qwen3-coder","30"), ("qwen3-coder","480"),
                           ("qwen3-vl","30"), ("qwen3-vl","235")}:
        coste = "Arquitectura MoE. Activa parte de sus parámetros por consulta, pero necesita almacenar el modelo completo."
    return uso, diferencia, objetivo + " " + coste


class Cancelled(Exception):
    pass

def check():
    if cancel.is_set():
        raise Cancelled()

def emit(kind, *args):
    events.put((kind, args))

def log(s):
    emit("log", str(s))

def stage(n, text, value=None):
    emit("stage", n, text, value)

def ask(text):
    result = queue.Queue()
    emit("ask", text, result)
    return result.get()

def memory():
    if WIN:
        class Status(ctypes.Structure):
            _fields_ = [("length", ctypes.c_uint32), ("load", ctypes.c_uint32)] + [
                (k, ctypes.c_uint64) for k in ("total","avail","page","free","virtual","unused","ext")]
        m = Status()
        m.length = ctypes.sizeof(m)
        if ctypes.windll.kernel32.GlobalMemoryStatusEx(ctypes.byref(m)):
            return m.total/GIB, m.avail/GIB
    elif Path("/proc/meminfo").exists():
        data = {s.split(":")[0]:int(s.split()[1]) for s in Path("/proc/meminfo").read_text().splitlines()
                if s.startswith(("MemTotal:", "MemAvailable:"))}
        if len(data)==2:
            return data["MemTotal"]/2**20, data["MemAvailable"]/2**20
    return None

def ram():
    m = memory()
    if m:
        log(f"RAM disponible: {m[1]:.2f} de {m[0]:.2f} GiB")
        emit("metric", 2, f"{m[1]:.2f} GiB")
    return m

def api(route, data=None, timeout=600, progress=False):
    # HTTP directo a la interfaz local, sin proxies ni redirecciones.
    check()
    c = http.client.HTTPConnection("127.0.0.1", 11434, timeout=timeout)
    try:
        c.request("GET" if data is None else "POST", "/api/"+route,
                  None if data is None else json.dumps(data).encode(),
                  {"Content-Type":"application/json"})
        r = c.getresponse()
        if r.status != 200:
            raise RuntimeError(f"Ollama HTTP {r.status}: "+r.read(2048).decode(errors="replace"))
        if not progress:
            obj = json.loads(r.read(8 * 1024 * 1024))
            if obj.get("error"):
                raise RuntimeError(obj["error"])
            return obj
        last = None
        for line in r:
            check()
            if len(line) > 65536:
                raise ValueError("Respuesta de descarga demasiado grande.")
            if not line.strip():
                continue
            item = json.loads(line)
            if item.get("error"):
                raise RuntimeError(item["error"])
            if item.get("status") == "success":
                return
            total = item.get("total", 0)
            done = item.get("completed", 0)
            if total:
                pct = int(100*done/total)
                mark = (item.get("digest"),pct)
                if mark != last:
                    stage(3, f"Descarga del componente  ·  {done/1e6:.0f} de {total/1e6:.0f} MB",pct)
                    last = mark
            else:
                status = item.get("status","")
                if last != status:
                    stage(3,"Preparando Qwen  ·  "+status)
                    last = status
        raise RuntimeError("Se interrumpió la descarga. Pulsa Reintentar para continuar.")
    finally:
        c.close()

def version():
    try:
        return api("version",timeout=2)["version"]
    except (OSError, http.client.HTTPException, ValueError, KeyError, RuntimeError):
        return None

def binario():
    for candidato in (shutil.which("ollama"), "/usr/local/bin/ollama", "/usr/bin/ollama"):
        if candidato and os.path.isfile(candidato) and os.access(candidato, os.X_OK):
            return candidato
    return None


def url_instalador_valida(url):
    u = urlsplit(url)
    if u.scheme != "https" or u.username or u.password or u.port not in (None, 443):
        return False
    host = u.hostname
    if host in ("ollama.com", "www.ollama.com"):
        return u.path == "/install.sh"
    if host == "github.com":
        return u.path in (
            "/ollama/ollama/raw/main/scripts/install.sh",
            "/ollama/ollama/raw/refs/heads/main/scripts/install.sh",
            "/ollama/ollama/releases/latest/download/install.sh",
        ) or bool(re.fullmatch(r"/ollama/ollama/releases/download/[^/]+/install\.sh", u.path))
    if host == "raw.githubusercontent.com":
        return u.path in ("/ollama/ollama/main/scripts/install.sh",
                          "/ollama/ollama/refs/heads/main/scripts/install.sh")
    if host in ("release-assets.githubusercontent.com", "objects.githubusercontent.com"):
        return u.path.startswith(("/github-production-release-asset/", "/github-production-release-asset-2e65be/"))
    return False


class RedireccionOficial(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        if not url_instalador_valida(newurl):
            raise RuntimeError("Redirección no autorizada: " + newurl)
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def descargar_instalador():
    solicitud = Request(INSTALADOR, headers={"User-Agent":"OmniIA"})
    with build_opener(RedireccionOficial()).open(solicitud, timeout=60) as respuesta:
        destino = respuesta.geturl()
        if not url_instalador_valida(destino):
            raise RuntimeError("Destino no autorizado: " + destino)
        log("Origen del instalador: " + urlsplit(destino).hostname)
        datos = respuesta.read(500001)
    if len(datos) > 500000 or not datos.startswith((b"#!/bin/sh", b"#!/usr/bin/env sh", b"#!/bin/bash", b"#!/usr/bin/env bash")):
        raise RuntimeError("El instalador recibido no tiene el formato esperado.")
    return datos


def ejecutar(cmd, env=None, maximo=1200):
    check()
    proceso = subprocess.Popen(cmd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                               stdin=subprocess.DEVNULL, text=True, errors="replace", env=env)
    reloj = time.monotonic()
    for linea in proceso.stdout:
        texto = linea.strip()
        if texto:
            log(texto[-300:])
        if time.monotonic() - reloj > maximo:
            proceso.terminate()
            raise TimeoutError("El proceso tardó demasiado.")
    if proceso.wait() != 0:
        raise RuntimeError("La instalación no se completó. Revisa el mensaje anterior.")


def instalar_ollama():
    if not shutil.which("pkexec"):
        raise RuntimeError("Falta pkexec. Un administrador debe instalar Ollama o habilitar Polkit.")
    # Dependencias del instalador oficial en Debian/Ubuntu.
    paquetes = [paquete for comando, paquete in (
        ("curl", "curl"), ("tar", "tar"), ("gzip", "gzip"),
        ("zstd", "zstd"), ("awk", "mawk"), ("grep", "grep"),
        ("sed", "sed"), ("tee", "coreutils"),
    ) if not shutil.which(comando)]
    if paquetes:
        apt = shutil.which("apt-get")
        if not apt:
            raise RuntimeError("Instala las dependencias faltantes: " + ", ".join(paquetes))
        log("Instalando dependencias faltantes: " + ", ".join(paquetes))
        log("Linux solicitará autorización de administrador.")
        ejecutar(["pkexec", apt, "update"])
        ejecutar(["pkexec", "env", "DEBIAN_FRONTEND=noninteractive", apt,
                  "install", "-y", *paquetes])
        if not shutil.which("curl"):
            raise RuntimeError("No se encontró curl después de instalar las dependencias.")
    log("Descargando el instalador oficial de Ollama…")
    check()
    datos = descargar_instalador()
    check()
    with tempfile.TemporaryDirectory(prefix="omniia-ollama-") as tmp:
        archivo = Path(tmp) / "instalar-ollama.sh"
        archivo.write_bytes(datos)
        archivo.chmod(0o600)
        log("Linux solicitará autorización de administrador para instalar Ollama.")
        ejecutar(["pkexec", "sh", str(archivo)])


def binary():
    if WIN:
        path = Path(os.environ["LOCALAPPDATA"])/"Programs"/"Ollama"/"ollama.exe"
        if path.is_file():
            return str(path)
    return shutil.which("ollama") if WIN else binario()

def install():
    if not WIN:
        if not ask("Falta Ollama. ¿Descargar y ejecutar su instalador oficial? Linux pedirá autorización de administrador para instalar Ollama y las dependencias que falten."):
            raise Cancelled()
        stage(2, "Preparando Ollama en Linux")
        instalar_ollama()
        return
    if not ask("Falta Ollama. ¿Descargar el instalador oficial de ollama.com y abrirlo?\n\nCompleta el asistente de Windows. Después se procesará tu selección de modelos."):
        raise Cancelled()
    with tempfile.TemporaryDirectory() as folder:
        file = Path(folder)/"OllamaSetup.exe"
        stage(2,"Descargando el instalador oficial de Ollama")
        with urllib.request.urlopen(SETUP,timeout=90) as src, file.open("wb") as out:
            if not src.geturl().startswith("https://"):
                raise RuntimeError("Descarga no segura.")
            size = int(src.headers.get("Content-Length") or 0)
            count = 0
            while True:
                check()
                chunk = src.read(1024*1024)
                if not chunk:
                    break
                out.write(chunk)
                count += len(chunk)
                stage(2,f"Descargando Ollama  ·  {count/1e6:.0f} MB",100*count/size if size else None)
        if not count or (size and count!=size):
            raise RuntimeError("Descarga incompleta del instalador.")
        stage(2,"Verificando firma digital")
        ps = Path(os.environ["SystemRoot"])/"System32"/"WindowsPowerShell"/"v1.0"/"powershell.exe"
        cmd = "$s=Get-AuthenticodeSignature -LiteralPath $env:OMNI_SETUP; if($s.Status -ne 'Valid'){exit 1}; $s.SignerCertificate.Subject"
        sig = subprocess.run([str(ps),"-NoProfile","-NonInteractive","-Command",cmd],
            env=dict(os.environ,OMNI_SETUP=str(file)),capture_output=True,creationflags=FLAGS,timeout=90)
        if sig.returncode or not sig.stdout.strip():
            raise RuntimeError("No se pudo validar la firma. Instala Ollama desde https://ollama.com/download/windows y reintenta.")
        log("Firma válida: "+sig.stdout.decode(errors="replace").strip())
        check()
        stage(2,"Completa la instalación en la ventana de Ollama")
        if subprocess.call([str(file)],cwd=folder):
            raise RuntimeError("El instalador no terminó correctamente.")
        check()

def connect():
    stage(2,"Comprobando Ollama en 127.0.0.1:11434")
    v = version()
    if v:
        return v
    exe = binary()
    if not exe:
        install()
        exe = binary()
    stage(2,"Esperando a Ollama")
    for i in range(60):
        check()
        v = version()
        if v:
            return v
        if i == 2 and exe:
            env = dict(os.environ,OLLAMA_HOST="127.0.0.1:11434",OLLAMA_NO_CLOUD="1")
            log("Iniciando el servicio local de Ollama…")
            if WIN:
                subprocess.Popen([exe,"serve"], env=env, stdin=subprocess.DEVNULL,
                                 stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, creationflags=FLAGS)
            else:
                ruta = Path.home() / ".local/share/omniia-preparador"
                ruta.mkdir(mode=0o700, parents=True, exist_ok=True)
                with (ruta / "ollama.log").open("ab") as salida:
                    subprocess.Popen([exe,"serve"], env=env, stdin=subprocess.DEVNULL, stdout=salida,
                                     stderr=subprocess.STDOUT, start_new_session=True)
        cancel.wait(1)
    raise RuntimeError("No responde la API local. Abre Ollama y pulsa Reintentar.")


def catalogo_local(timeout=10):
    resultado = {}
    for item in api("tags", timeout=timeout).get("models", []):
        nombre = item.get("name") or item.get("model")
        if (isinstance(nombre, str) and nombre and not item.get("remote_host")
                and not item.get("remote_model") and "cloud" not in nombre.lower()):
            resultado[nombre] = item
    emit("locales", tuple(resultado), tuple(wan_instalados()))
    return resultado


def probar(modelo, peso, caps):
    stage(4,"Ejecutando la prueba local de Omni IA")
    m = ram()
    if m and m[1] < max(4, peso / GIB + 1) and not ask(
            f"{modelo} podría superar la RAM disponible ({m[1]:.1f} GiB). La estimación no incluye la GPU. ¿Probarlo de todas formas?"):
        return False
    log("Contexto 2048  ·  Máximo 150 tokens  ·  Temperatura 0,7")
    peticion = {"model":modelo, "prompt":PROMPT, "stream":False, "keep_alive":"30s",
                "options":{"num_ctx":2048, "temperature":0.7, "num_predict":150}}
    if "thinking" in caps:
        peticion["think"] = False
    r = api("generate", peticion)
    check()
    if not r.get("done") or not r.get("response","").strip():
        raise RuntimeError("La prueba no devolvió una respuesta completa de la API.")
    log("\nRespuesta de Omni IA\n"+r["response"].strip()+"\n")
    duration = r.get("eval_duration",0)/1e9
    tokens = r.get("eval_count",0)
    speed = f"{tokens/duration:.2f}" if duration else "—"
    total = r.get("total_duration",0)/1e9
    emit("metric",0,speed)
    emit("metric",1,f"{total:.2f} s")
    log(f"{tokens} tokens  ·  {speed} tokens/s  ·  Tiempo total: {total:.2f} s")
    log(f"Carga: {r.get('load_duration',0)/1e9:.2f} s  ·  Generación: {duration:.2f} s  ·  Fin: {r.get('done_reason','—')}")
    if r.get("done_reason")=="length":
        log("La respuesta alcanzó el límite de la prueba. Es normal que se corte.")
    stage(5,"Consultando recursos utilizados")
    for model in api("ps")["models"]:
        if modelo in (model.get("name"),model.get("model")):
            size = model.get("size",0)
            gpu = model.get("size_vram")
            log(f"Memoria del modelo: {size/1e9:.2f} GB  ·  Contexto: {model.get('context_length','—')}")
            if size and gpu is not None:
                log(f"Distribución de memoria: {100*(1-gpu/size):.0f}% CPU / {100*gpu/size:.0f}% GPU")
    ram()
    return True


def leer_instalados():
    # Consultar una vez al abrir, sin iniciar servicios ni descargar modelos.
    try:
        return catalogo_local(timeout=2)
    except (OSError, http.client.HTTPException, ValueError, RuntimeError, KeyError, TypeError):
        emit("locales", (), tuple(wan_instalados()))
        emit("sin_ollama")
        return {}


def worker(modelos, accion):
    try:
        stage(1, "Revisando el equipo")
        log(platform.system()+" "+platform.release()+"  ·  "+(platform.processor() or platform.machine()))
        log(f"Hilos lógicos: {os.cpu_count()}  ·  Espacio libre en el perfil: {shutil.disk_usage(Path.home()).free/GIB:.1f} GiB")
        ram()
        if accion == "listar":
            locales = leer_instalados()
            nombres = sorted(n for n in locales if n.lower().startswith("qwen"))
            videos = sorted(wan_instalados())
            log("Qwen · Ollama\n" + ("\n".join(nombres) or "Sin modelos detectados"))
            log("Wan · " + str(BASE_WAN) + "\n" + ("\n".join(videos) or "Sin modelos detectados"))
            emit("finish", f"Detectados · {len(nombres)} Qwen y {len(videos)} Wan", True)
            return
        locales = None
        error_ollama = ""
        fallos = []
        for i, modelo in enumerate(modelos, 1):
            check()
            log(f"\n[{i}/{len(modelos)}]  {modelo}")
            stage(3, f"{i}/{len(modelos)} · {modelo}", 0)
            try:
                if modelo in WAN_IDS:
                    if accion == "probar":
                        if modelo not in wan_instalados():
                            raise RuntimeError("Primero instala este modelo de video.")
                        log("Archivos y tamaños de Wan confirmados. No se genera video en esta prueba.")
                    else:
                        if not descargar_wan(modelo):
                            log("Descarga omitida.")
                            fallos.append(modelo)
                        emit("wan", tuple(wan_instalados()))
                    continue
                if locales is None:
                    if error_ollama:
                        raise RuntimeError(error_ollama)
                    try:
                        if accion == "probar" and not binary() and not version():
                            raise RuntimeError("Primero instala Ollama y los modelos que quieras probar.")
                        log("Ollama " + str(connect()) + "  ·  API local disponible")
                        locales = catalogo_local()
                    except Cancelled:
                        raise
                    except Exception as exc:
                        error_ollama = str(exc)
                        raise
                if modelo not in locales:
                    if accion == "probar":
                        raise RuntimeError("No está instalado. Añádelo mediante Instalar.")
                    log("Descargando los componentes que faltan…")
                    api("pull", {"model":modelo, "stream":True}, timeout=900, progress=True)
                    locales = catalogo_local()
                    if modelo not in locales:
                        raise RuntimeError("Ollama no ha confirmado una copia local.")
                else:
                    log("Ya instalado. Se conserva sin volver a descargar.")
                info = api("show", {"model":modelo}, timeout=30)
                if info.get("remote_host") or info.get("remote_model"):
                    raise RuntimeError("Esta etiqueta corresponde a un modelo remoto.")
                d = info.get("details") or {}
                caps = info.get("capabilities") or []
                log(f"{modelo}  ·  {d.get('parameter_size','')}  ·  {d.get('quantization_level','')}")
                log("Capacidades: " + (", ".join(caps) or "no declaradas"))
                if caps and "tools" not in caps:
                    log("El modelo no anuncia compatibilidad con herramientas.")
                if accion == "probar":
                    if caps and "completion" not in caps and "chat" not in caps:
                        raise RuntimeError("Esta variante no genera texto.")
                    if not probar(modelo, locales[modelo].get("size") or 0, caps):
                        log("Prueba omitida.")
                        fallos.append(modelo)
                else:
                    log("Disponible en Ollama.")
            except Cancelled:
                raise
            except Exception as exc:
                fallos.append(modelo)
                log(f"No se completó {modelo}. {exc}")
        check()
        total = len(modelos)
        fin = "Modelos disponibles" if accion == "instalar" else "Pruebas completadas"
        if fallos:
            log("Pendientes: " + ", ".join(fallos))
        emit("finish", f"{fin} · {total-len(fallos)} de {total}", not fallos)
    except Cancelled:
        emit("finish", "Operación detenida", False)
    except Exception as exc:
        log("Error: " + str(exc))
        emit("finish", "Revisa el registro y vuelve a intentarlo", False)


class Window:
    def __init__(self, root):
        self.root = root
        self.busy = False
        self.locales = set()
        self.wan_locales = set()
        self.tipos = tuple(CATALOGO) + ("Wan",)
        self.cola = []
        root.title("Omni IA · Instalador de Qwen y Wan")
        root.configure(bg=BG)
        root.geometry(f"850x{min(825, max(545, root.winfo_screenheight()-96))}")
        root.minsize(650, 505)
        root.protocol("WM_DELETE_WINDOW", self.close)
        root.option_add("*Font", (FONT, 10))

        def label(parent, text, size=10, color=INK, bg=BG, bold=False):
            return tk.Label(parent, text=text, fg=color, bg=bg,
                            font=(FONT,size,"bold" if bold else "normal"), anchor="w", justify="left")

        def boton(parent, texto, cmd, color=INK):
            return tk.Button(parent, text=texto, command=cmd, bg=color, fg="white", relief="flat",
                             cursor="hand2", font=(FONT,10,"bold"), padx=12, pady=6,
                             activebackground="#45527e", activeforeground="white", disabledforeground="#b9c2da")

        head = tk.Frame(root, bg=INK, padx=18, pady=9)
        head.pack(fill="x")
        label(head, "Omni IA", 17, "white", INK, True).pack(side="left")
        label(head, SYSTEM + "  ·  " + platform.machine(), 10, "#c5daff", INK, True).pack(side="right")

        bottom = tk.Frame(root, bg=BG, padx=16, pady=9)
        bottom.pack(side="bottom", fill="x")
        self.state = label(bottom, "Elige una versión y añade uno o varios modelos.", 10, INK, BG, True)
        self.state.pack(fill="x")
        self.bar = ttk.Progressbar(bottom, maximum=100)
        self.bar.pack(fill="x", pady=(4,9))
        self.startbtn = boton(bottom,"Instalar",lambda:self.start("instalar"),ACC)
        self.startbtn.pack(side="right")
        self.testbtn = boton(bottom,"Probar",lambda:self.start("probar"))
        self.testbtn.pack(side="right",padx=7)
        self.stopbtn = boton(bottom,"Detener",self.stop)
        self.stopbtn.pack(side="right")
        self.savebtn = boton(bottom,"Guardar informe",self.save)
        self.savebtn.pack(side="left")
        self.savebtn.config(state="disabled")

        tabs = ttk.Notebook(root)
        tabs.pack(fill="both", expand=True, padx=16, pady=(10,0))
        catalog = tk.Frame(tabs, bg=BG)
        report = tk.Frame(tabs, bg=BG, padx=12, pady=12)
        tabs.add(catalog,text="  Modelos  ")
        tabs.add(report,text="  Registro y rendimiento  ")
        self.tabs, self.report = tabs, report

        canvas = tk.Canvas(catalog, bg=BG, highlightthickness=0)
        scroll = ttk.Scrollbar(catalog, orient="vertical", command=canvas.yview)
        canvas.configure(yscrollcommand=scroll.set)
        scroll.pack(side="right",fill="y")
        canvas.pack(side="left",fill="both",expand=True)
        main = tk.Frame(canvas,bg=BG,padx=12,pady=10)
        area = canvas.create_window((0,0),window=main,anchor="nw")
        main.bind("<Configure>",lambda e:canvas.configure(scrollregion=canvas.bbox("all")))
        def ajustar(e):
            canvas.itemconfigure(area,width=e.width)
            for linea in self.lineas:
                linea.config(wraplength=max(260,e.width-70))
        canvas.bind("<Configure>",ajustar)
        def desplazar(e):
            if self.tabs.index("current") != 0 or canvas.yview() == (0.,1.):
                return
            if isinstance(e.widget,(ttk.Combobox,tk.Listbox)):
                return
            arriba = e.num == 4 or getattr(e,"delta",0) > 0
            canvas.yview_scroll(-2 if arriba else 2,"units")
        for secuencia in ("<MouseWheel>","<Button-4>","<Button-5>"):
            root.bind(secuencia, desplazar)

        filtros = tk.Frame(main,bg=BG)
        filtros.pack(fill="x")
        self.selectores = []
        for i, nombre in enumerate(("Tipo","Versión","Variante / tamaño")):
            filtros.columnconfigure(i,weight=1,uniform="campo")
            label(filtros,nombre,10,INK,BG,True).grid(row=0,column=i,sticky="ew")
            combo = ttk.Combobox(filtros, state="readonly", width=12)
            combo.grid(row=1,column=i,sticky="ew",padx=(0,9),pady=4)
            self.selectores.append(combo)
        self.familia,self.version,self.tam = self.selectores
        self.familia.config(values=self.tipos)
        self.familia.current(0)
        self.familia.bind("<<ComboboxSelected>>",self.cambiar_familia)
        self.version.bind("<<ComboboxSelected>>",self.cambiar_version)
        self.tam.bind("<<ComboboxSelected>>",self.describir)
        self.agregar = boton(filtros,"+ Añadir",self.agregar_actual,ACC)
        self.agregar.grid(row=1,column=3)

        tarjeta = tk.Frame(main,bg="white",padx=14,pady=10)
        tarjeta.pack(fill="x",pady=(9,6))
        self.nombre = label(tarjeta,"",13,ACC,"white",True)
        self.nombre.pack(fill="x")
        self.lineas = []
        for color in (INK,"#354679","#4d5b78"):
            linea = label(tarjeta,"",10,color,"white")
            linea.config(wraplength=550)
            linea.pack(fill="x",pady=(5,0))
            self.lineas.append(linea)
        self.leyenda = label(main,"* Instalado en el equipo   ·   B indica miles de millones de parámetros.",9,"#4c5f80")
        self.leyenda.pack(fill="x")
        extra = tk.Frame(main,bg=BG)
        extra.pack(fill="x",pady=(10,6))
        self.extra_titulo = label(extra,"Otra etiqueta Qwen",10,INK,BG,True)
        self.extra_titulo.pack(side="left")
        self.extra = ttk.Entry(extra)
        self.extra.pack(side="left",padx=8,fill="x",expand=True)
        self.extra.bind("<Return>",lambda e:self.agregar_extra())
        self.personal = boton(extra,"Añadir etiqueta",self.agregar_extra)
        self.personal.pack(side="right")
        self.ayuda = label(main,"",9,"#4c5f80")
        self.ayuda.pack(fill="x")

        fila = tk.Frame(main,bg=BG)
        fila.pack(fill="x",pady=(12,5))
        self.titulo_cola = label(fila,"Cola",11,INK,BG,True)
        self.titulo_cola.pack(side="left")
        self.quitar = boton(fila,"Quitar de la cola",self.retirar)
        self.quitar.pack(side="right")
        self.ver = boton(fila,"Ver instalados",lambda:self.start("listar"))
        self.ver.pack(side="right",padx=7)
        lista = tk.Frame(main,bg="white")
        lista.pack(fill="x")
        self.lista = tk.Listbox(lista, selectmode="extended", exportselection=False, relief="flat",
                                height=5, fg=INK,bg="white",selectbackground=ACC,highlightthickness=0)
        barra = ttk.Scrollbar(lista, orient="vertical",command=self.lista.yview)
        self.lista.config(yscrollcommand=barra.set)
        barra.pack(side="right",fill="y")
        self.lista.pack(side="left",fill="x",expand=True,padx=8,pady=6)
        self.lista.bind("<Delete>",lambda e:self.retirar())
        label(main,"Instalar omite los modelos existentes. Probar ejecuta la cola en orden, solo si lo solicitas.",
              9,"#4c5f80").pack(fill="x",pady=5)

        stats = tk.Frame(report,bg=BG)
        stats.pack(fill="x")
        self.values = []
        for i,name in enumerate(("Tokens / segundo","Tiempo total","RAM disponible")):
            stats.columnconfigure(i,weight=1,uniform="card")
            card=tk.Frame(stats,bg="white",padx=12,pady=8)
            card.grid(row=0,column=i,sticky="ew",padx=(0 if i==0 else 5,0 if i==2 else 5))
            label(card,name,10,"#536183","white").pack(fill="x")
            val=label(card,"—",16,ACC,"white",True)
            val.pack(fill="x")
            self.values.append(val)
        self.out=ScrolledText(report,wrap="word",height=6,font=(FONT,10),bg="white",fg=INK,relief="flat",padx=12,pady=10)
        self.out.pack(fill="both",expand=True,pady=(12,0))
        self.write("Elige Qwen para Ollama o Wan para video. Los modelos Wan se guardan en " + str(BASE_WAN))
        self.cambiar_familia()
        self.actualizar_cola()
        root.after(70,self.poll)
        self.ver.config(state="disabled")
        threading.Thread(target=leer_instalados, daemon=True).start()

    @staticmethod
    def dato(combo):
        # El asterisco pertenece a la presentación, nunca al nombre enviado a Ollama.
        return combo.get().removesuffix("*")

    def versiones(self, tipo):
        return WAN if tipo == "Wan" else CATALOGO[tipo]

    def nombre_wan(self, version, variante):
        return f"Wan{version}-{WAN[version][variante][0]}"

    def instalado(self, tipo, version, variante=None):
        if tipo == "Wan":
            return any(self.nombre_wan(version, v) in self.wan_locales
                       for v in ([variante] if variante else WAN[version]))
        prefijo = CATALOGO[tipo][version][0] + ":"
        for etiqueta in self.locales:
            nombre = etiqueta.lower().rsplit("/", 1)[-1]
            if nombre.startswith(prefijo):
                if not variante:
                    return True
                if nombre[len(prefijo):].split("-")[0] == variante.lower():
                    return True
        return False

    def refrescar_marcas(self):
        tipo, version, variante = (self.dato(c) for c in self.selectores)
        valores = []
        for t in self.tipos:
            tiene = any(self.instalado(t, v) for v in self.versiones(t))
            if t == "Qwen" and any(n.lower().rsplit("/",1)[-1].startswith("qwen") for n in self.locales):
                tiene = True
            valores.append(t + ("*" if tiene else ""))
        self.familia.config(values=tuple(valores))
        self.familia.current(self.tipos.index(tipo))
        self.cambiar_familia(conservar=(version, variante))
        self.actualizar_cola()

    def cambiar_familia(self, event=None, conservar=None):
        tipo = self.dato(self.familia)
        versiones = list(self.versiones(tipo))
        self.version.config(values=tuple(v + ("*" if self.instalado(tipo,v) else "") for v in versiones))
        self.version.current(versiones.index(conservar[0]) if conservar and conservar[0] in versiones else 0)
        self.cambiar_version(conservar=conservar[1] if conservar else None)
        self.controles()

    def cambiar_version(self, event=None, conservar=None):
        tipo, version = self.dato(self.familia), self.dato(self.version)
        if tipo == "Wan":
            variantes = list(WAN[version])
        else:
            variantes = [v+"b" for v in CATALOGO[tipo][version][1].split()]
        self.tam.config(values=tuple(v + ("*" if self.instalado(tipo,version,v) else "") for v in variantes))
        elegido = conservar if conservar in variantes else ("2b" if "2b" in variantes else variantes[0])
        self.tam.current(variantes.index(elegido))
        self.describir()

    def describir(self, event=None):
        tipo, version, variante = (self.dato(c) for c in self.selectores)
        if tipo == "Wan":
            self.modelo = self.nombre_wan(version,variante)
            _, uso, mejora = WAN[version][variante]
            titulos = ("Para qué sirve", "Qué mejora", "Instalación")
            textos = (uso, mejora, "Pesos oficiales de Wan-AI. Generar video requiere un motor compatible y memoria suficiente.")
            self.ayuda.config(text="Carpeta de video · " + str(BASE_WAN))
            self.extra_titulo.config(text="Video · Hugging Face")
        else:
            tam = variante[:-1]
            self.modelo = CATALOGO[tipo][version][0] + ":" + variante
            titulos = ("Para qué sirve", "Qué mejora", tam+"B")
            textos = orientacion(tipo,version,tam)
            self.extra_titulo.config(text="Otra etiqueta Qwen")
            self.ayuda.config(text="Ejemplo: qwen2.5-coder:7b. Usa etiquetas locales del catálogo de Ollama.")
        estado = ""
        if self.modelo in self.locales or self.modelo in self.wan_locales:
            estado = "  ·  Instalado"
        elif self.instalado(tipo, version, variante):
            estado = "  ·  Otra cuantización instalada"
        self.nombre.config(text=self.modelo+estado)
        for linea, titulo, texto in zip(self.lineas, titulos, textos):
            linea.config(text=titulo + "  ·  " + texto)

    def agregar_actual(self):
        self.encolar(self.modelo)

    def agregar_extra(self):
        if self.busy:
            return
        nombre = self.extra.get().strip().lower()
        if not re.fullmatch(r"qwen[a-z0-9_.-]{0,60}:[a-z0-9][a-z0-9_.-]{0,100}",nombre) or "cloud" in nombre or ".." in nombre:
            messagebox.showerror("Etiqueta local","Escribe una etiqueta local completa, por ejemplo qwen3:4b.",parent=self.root)
            return
        self.encolar(nombre)
        self.extra.delete(0,"end")

    def encolar(self,nombre):
        if self.busy:
            return
        if nombre not in self.cola:
            self.cola.append(nombre)
        self.actualizar_cola()
        pos = self.cola.index(nombre)
        self.lista.selection_set(pos)
        self.lista.see(pos)
        self.state.config(text=f"{len(self.cola)} en cola  ·  {nombre}")

    def retirar(self):
        if self.busy:
            return
        for i in reversed(self.lista.curselection()):
            del self.cola[i]
        self.actualizar_cola()
        self.state.config(text="Cola actualizada. Los modelos instalados se conservan.")

    def actualizar_cola(self):
        self.lista.delete(0,"end")
        for i,nombre in enumerate(self.cola,1):
            self.lista.insert("end",f"{i}.   {nombre}" + ("     ·  Instalado" if nombre in self.locales or nombre in self.wan_locales else ""))
        self.titulo_cola.config(text=f"Cola  ·  {len(self.cola)}")
        self.describir()
        self.controles()

    def controles(self):
        for combo in self.selectores:
            combo.config(state="disabled" if self.busy else "readonly")
        for widget in (self.agregar,self.ver):
            widget.config(state="disabled" if self.busy else "normal")
        for widget in (self.extra,self.personal):
            widget.config(state="disabled" if self.busy or self.dato(self.familia) == "Wan" else "normal")
        for widget in (self.startbtn,self.testbtn,self.quitar):
            widget.config(state="disabled" if self.busy or not self.cola else "normal")
        self.stopbtn.config(state="normal" if self.busy else "disabled")

    def start(self,accion):
        if self.busy or (accion != "listar" and not self.cola):
            return
        self.busy=True
        cancel.clear()
        self.controles()
        self.savebtn.config(state="disabled")
        for v in self.values:
            v.config(text="—")
        self.tabs.select(self.report)
        self.state.config(text="Preparando…")
        self.write("Omni IA  ·  "+time.strftime("%Y-%m-%d %H:%M:%S"),True)
        threading.Thread(target=worker,args=(tuple(self.cola),accion),daemon=True).start()

    def write(self,s,clear=False):
        self.out.config(state="normal")
        if clear:
            self.out.delete("1.0","end")
        self.out.insert("end",s+"\n")
        self.out.see("end")
        self.out.config(state="disabled")
    def stop(self):
        cancel.set()
        self.stopbtn.config(state="disabled")
        self.write("Se detendrá al terminar la operación en curso. Si el instalador está abierto, ciérralo primero.")
    def close(self):
        if self.busy:
            self.stop()
        else:
            self.root.destroy()
    def save(self):
        path=filedialog.asksaveasfilename(defaultextension=".txt",initialfile="OmniIA_"+time.strftime("%Y%m%d_%H%M%S")+".txt",filetypes=[("Texto","*.txt")])
        if path:
            try:
                Path(path).write_text(self.out.get("1.0","end-1c"),encoding="utf-8-sig")
            except OSError as e:
                messagebox.showerror("Error al guardar",str(e))
    def poll(self):
        for _ in range(100):
            try:
                kind,a=events.get_nowait()
            except queue.Empty:
                break
            if kind=="log":
                self.write(a[0])
            elif kind=="locales":
                self.locales=set(a[0])
                self.wan_locales=set(a[1])
                self.leyenda.config(text="* Instalado en el equipo   ·   B indica miles de millones de parámetros.")
                self.refrescar_marcas()
            elif kind=="wan":
                self.wan_locales=set(a[0])
                self.refrescar_marcas()
            elif kind=="sin_ollama":
                self.leyenda.config(text="* Instalado   ·   Ollama no responde. Ábrelo y pulsa Ver instalados para actualizar Qwen.")
            elif kind=="metric":
                self.values[a[0]].config(text=a[1])
            elif kind=="ask":
                a[1].put(not cancel.is_set() and messagebox.askyesno("Omni IA",a[0],parent=self.root))
            elif kind=="stage":
                n,text,val=a
                self.state.config(text=f"{n}/5   {text}")
                if val is None:
                    if self.bar["mode"]!="indeterminate":
                        self.bar.config(mode="indeterminate")
                        self.bar.start(14)
                else:
                    self.bar.stop()
                    self.bar.config(mode="determinate",value=val)
            elif kind=="finish":
                self.busy=False
                text,ok=a
                self.state.config(text=text)
                self.bar.stop()
                self.bar.config(mode="determinate",value=100 if ok else 0)
                self.controles()
                self.savebtn.config(state="normal")
        self.root.after(70,self.poll)

if __name__=="__main__":
    try:
        root=tk.Tk()
    except tk.TclError as exc:
        raise SystemExit("Abre Omni IA en una sesión con escritorio gráfico.") from exc
    Window(root)
    root.mainloop()
