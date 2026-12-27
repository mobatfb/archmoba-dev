#!/usr/bin/env python3
"""Omni IA · Instalador local de Ollama y varios Qwen. Python 3.9+ con Tk."""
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


def catalogo_local():
    resultado = {}
    for item in api("tags", timeout=10).get("models", []):
        nombre = item.get("name") or item.get("model")
        if nombre and not item.get("remote_host") and not item.get("remote_model"):
            resultado[nombre] = item
    emit("locales", tuple(resultado))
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


def worker(modelos, accion):
    try:
        stage(1, "Revisando el equipo")
        log(platform.system()+" "+platform.release()+"  ·  "+(platform.processor() or platform.machine()))
        log(f"Hilos lógicos: {os.cpu_count()}  ·  Espacio libre en el perfil: {shutil.disk_usage(Path.home()).free/GIB:.1f} GiB")
        ram()
        if accion == "listar":
            if not version():
                raise RuntimeError("Ollama no está activo. Abre Ollama o elige Instalar.")
        elif accion == "probar" and not binary() and not version():
            raise RuntimeError("Primero instala Ollama y los modelos que quieras probar.")
        else:
            log("Ollama " + str(connect()) + "  ·  API local disponible")
        locales = catalogo_local()
        if accion == "listar":
            nombres = sorted(n for n in locales if n.lower().startswith("qwen"))
            log("Modelos Qwen locales\n" + ("\n".join(nombres) or "Ninguno"))
            emit("finish", f"{len(nombres)} modelos Qwen instalados", True)
            return
        fallos = []
        for i, modelo in enumerate(modelos, 1):
            check()
            log(f"\n[{i}/{len(modelos)}]  {modelo}")
            stage(3, f"{i}/{len(modelos)} · {modelo}", 0)
            try:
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
        self.cola = []
        root.title("Omni IA · Ollama y Qwen")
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
        for i, nombre in enumerate(("Tipo","Versión","Tamaño")):
            filtros.columnconfigure(i,weight=1,uniform="campo")
            label(filtros,nombre,10,INK,BG,True).grid(row=0,column=i,sticky="ew")
            combo = ttk.Combobox(filtros, state="readonly", width=12)
            combo.grid(row=1,column=i,sticky="ew",padx=(0,9),pady=4)
            self.selectores.append(combo)
        self.familia,self.version,self.tam = self.selectores
        self.familia.config(values=tuple(CATALOGO))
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
        label(main,"B indica miles de millones de parámetros. El consumo real depende de la cuantización y el contexto.",
              9,"#4c5f80").pack(fill="x")
        extra = tk.Frame(main,bg=BG)
        extra.pack(fill="x",pady=(10,6))
        label(extra,"Otra etiqueta Qwen",10,INK,BG,True).pack(side="left")
        self.extra = ttk.Entry(extra)
        self.extra.pack(side="left",padx=8,fill="x",expand=True)
        self.extra.bind("<Return>",lambda e:self.agregar_extra())
        self.personal = boton(extra,"Añadir etiqueta",self.agregar_extra)
        self.personal.pack(side="right")
        label(main,"Ejemplo: qwen2.5-coder:7b. Usa etiquetas locales del catálogo de Ollama.",
              9,"#4c5f80").pack(fill="x")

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
        self.write("Añade los modelos en la pestaña Modelos. Si falta Ollama, se ofrecerá instalarlo.")
        self.cambiar_familia()
        self.actualizar_cola()
        root.after(70,self.poll)

    def cambiar_familia(self, event=None):
        self.version.config(values=tuple(CATALOGO[self.familia.get()]))
        self.version.current(0)
        self.cambiar_version()

    def cambiar_version(self, event=None):
        familia, version = self.familia.get(), self.version.get()
        variantes = CATALOGO[familia][version][1].split()
        self.tam.config(values=tuple(v+"B" for v in variantes))
        self.tam.current(variantes.index("2") if "2" in variantes else 0)
        self.describir()

    def describir(self, event=None):
        familia, version, tam = self.familia.get(), self.version.get(), self.tam.get()[:-1]
        self.modelo = CATALOGO[familia][version][0] + ":" + tam + "b"
        self.nombre.config(text=self.modelo + ("  ·  Instalado" if self.modelo in self.locales else ""))
        for linea,titulo,texto in zip(self.lineas, ("Para qué sirve", "Qué mejora", tam+"B"),
                                      orientacion(familia,version,tam)):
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
            self.lista.insert("end",f"{i}.   {nombre}" + ("     ·  Instalado" if nombre in self.locales else ""))
        self.titulo_cola.config(text=f"Cola  ·  {len(self.cola)}")
        self.describir()
        self.controles()

    def controles(self):
        for combo in self.selectores:
            combo.config(state="disabled" if self.busy else "readonly")
        for widget in (self.agregar,self.ver,self.extra,self.personal):
            widget.config(state="disabled" if self.busy else "normal")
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
                self.actualizar_cola()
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
