#!/usr/bin/env python3
"""Preparador gráfico de Ollama y Qwen 3.5 2B para Linux."""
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
from pathlib import Path
from urllib.error import URLError
from urllib.request import ProxyHandler, Request, build_opener, HTTPRedirectHandler
from urllib.parse import urlsplit
import tkinter as tk
from tkinter import messagebox, scrolledtext, ttk

MODELO = "qwen3.5:2b"
API = "http://127.0.0.1:11434"
INSTALADOR = "https://ollama.com/install.sh"
SIN_PROXY = build_opener(ProxyHandler({}))
eventos = queue.Queue()


def informar(texto):
    eventos.put(("log", texto))


def api(ruta, datos=None, timeout=10):
    cuerpo = None if datos is None else json.dumps(datos).encode()
    solicitud = Request(API + ruta, data=cuerpo, headers={"Content-Type":"application/json"})
    with SIN_PROXY.open(solicitud, timeout=timeout) as respuesta:
        bruto = respuesta.read(4 * 1024 * 1024 + 1)
        if len(bruto) > 4 * 1024 * 1024:
            raise ValueError("Respuesta de Ollama demasiado grande.")
        return json.loads(bruto.decode("utf-8"))


def binario():
    for candidato in (shutil.which("ollama"), "/usr/local/bin/ollama", "/usr/bin/ollama"):
        if candidato and os.path.isfile(candidato) and os.access(candidato, os.X_OK):
            return candidato
    return None


def instalado():
    try:
        salida = api("/api/tags")
        return any(m.get("name") in (MODELO, MODELO + ":latest") or m.get("model")==MODELO
                   for m in salida.get("models", []))
    except (OSError, ValueError, KeyError):
        return False


def consulta_version():
    try:
        return api("/api/version", timeout=3).get("version", "desconocida")
    except (OSError, ValueError):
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
    solicitud = Request(INSTALADOR, headers={"User-Agent":"OmniIA-Linux/1.2"})
    with build_opener(RedireccionOficial()).open(solicitud, timeout=60) as respuesta:
        destino = respuesta.geturl()
        if not url_instalador_valida(destino):
            raise RuntimeError("Destino no autorizado: " + destino)
        informar("Origen del instalador: " + urlsplit(destino).hostname)
        datos = respuesta.read(500001)
    if len(datos) > 500000 or not datos.startswith((b"#!/bin/sh", b"#!/usr/bin/env sh", b"#!/bin/bash", b"#!/usr/bin/env bash")):
        raise RuntimeError("El instalador recibido no tiene el formato esperado.")
    return datos


def ejecutar(cmd, env=None, maximo=1200):
    proceso = subprocess.Popen(cmd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                               stdin=subprocess.DEVNULL, text=True, errors="replace", env=env)
    reloj = time.monotonic()
    for linea in proceso.stdout:
        texto = linea.strip()
        if texto:
            informar(texto[-300:])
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
        informar("Instalando dependencias faltantes: " + ", ".join(paquetes))
        informar("Linux solicitará autorización de administrador.")
        ejecutar(["pkexec", apt, "update"])
        ejecutar(["pkexec", "env", "DEBIAN_FRONTEND=noninteractive", apt,
                  "install", "-y", *paquetes])
        if not shutil.which("curl"):
            raise RuntimeError("No se encontró curl después de instalar las dependencias.")
    informar("Descargando el instalador oficial de Ollama…")
    datos = descargar_instalador()
    with tempfile.TemporaryDirectory(prefix="omniia-ollama-") as tmp:
        archivo = Path(tmp) / "instalar-ollama.sh"
        archivo.write_bytes(datos)
        archivo.chmod(0o600)
        informar("Linux solicitará autorización de administrador para instalar Ollama.")
        ejecutar(["pkexec", "sh", str(archivo)])


def iniciar_servicio(ollama):
    if consulta_version():
        return
    informar("Iniciando Ollama en esta sesión…")
    ruta = Path.home() / ".local" / "share" / "omniia-preparador"
    ruta.mkdir(mode=0o700, parents=True, exist_ok=True)
    with (ruta / "ollama.log").open("ab") as salida:
        subprocess.Popen([ollama, "serve"], stdin=subprocess.DEVNULL, stdout=salida,
                         stderr=subprocess.STDOUT, start_new_session=True)
    for _ in range(40):
        if consulta_version():
            return
        time.sleep(.5)
    raise RuntimeError("Ollama no respondió en 127.0.0.1:11434. Revisa el registro en ~/.local/share/omniia-preparador/ollama.log.")


def descargar_modelo():
    informar("Descargando Qwen 3.5 2B. Puede tardar varios minutos y necesita conexión a Internet.")
    cuerpo=json.dumps({"model":MODELO,"stream":True}).encode()
    req=Request(API+"/api/pull", data=cuerpo, headers={"Content-Type":"application/json"})
    ultimo = ""
    porcentaje = -1
    with SIN_PROXY.open(req, timeout=180) as respuesta:
        for linea in respuesta:
            if len(linea)>65536:
                raise ValueError("Respuesta de descarga demasiado grande.")
            fila=json.loads(linea)
            if fila.get("error"):
                raise RuntimeError(str(fila["error"])[:300])
            estado=fila.get("status","Descargando")
            total=fila.get("total") or 0
            actual=fila.get("completed") or 0
            porcentaje_nuevo = min(100, int(actual*100/total)) if total else -1
            if estado!=ultimo or (porcentaje_nuevo>=0 and porcentaje_nuevo//10>porcentaje//10):
                informar(estado + (f" · {porcentaje_nuevo} %" if porcentaje_nuevo>=0 else ""))
                ultimo,porcentaje=estado,porcentaje_nuevo
    if not instalado():
        raise RuntimeError("La descarga terminó, pero Ollama no confirma el modelo.")


def detalles_modelo():
    detalles=api("/api/show",{"model":MODELO})
    if detalles.get("remote_host") or detalles.get("remote_model"):
        raise RuntimeError("Se requiere una copia local del modelo.")
    capacidades=detalles.get("capabilities") or []
    if "tools" not in capacidades:
        informar("Aviso: Ollama no anuncia herramientas para este modelo. Revisa la versión y el modelo instalado.")
    informar("Capacidades informadas: " + (", ".join(capacidades) if capacidades else "no disponibles"))
    return detalles


def preparar():
    try:
        if platform.system()!="Linux":
            raise RuntimeError("Este instalador está diseñado para Linux.")
        informar("Equipo: " + platform.machine())
        version=consulta_version()
        ollama=binario()
        if version:
            informar("Ollama ya responde. Versión: "+version)
        elif ollama:
            informar("Ollama ya está instalado. No se modificará.")
            iniciar_servicio(ollama)
            informar("Ollama responde. Versión: "+str(consulta_version()))
        else:
            instalar_ollama()
            ollama=binario()
            if not ollama:
                raise RuntimeError("No se encontró Ollama después de la instalación.")
            iniciar_servicio(ollama)
            informar("Ollama responde. Versión: "+str(consulta_version()))
        if instalado():
            informar("Qwen 3.5 2B ya está instalado. Se conservará.")
        else:
            descargar_modelo()
        detalles_modelo()
        eventos.put(("hecho","Modelo instalado y disponible."))
    except Exception as exc:
        eventos.put(("error",str(exc)))


def probar():
    try:
        if not instalado():
            raise RuntimeError("Primero instala y activa el modelo.")
        informar("Enviando una prueba breve a Qwen 3.5 2B…")
        inicio=time.monotonic()
        r=api("/api/generate",{"model":MODELO,"prompt":"Hola. Preséntate brevemente en español como Omni IA.",
            "stream":False,"think":False,"options":{"num_ctx":2048,"temperature":0.7,"num_predict":100}},timeout=600)
        if r.get("error"):
            raise RuntimeError(str(r["error"]))
        texto=r.get("response","").strip()
        if not texto:
            raise RuntimeError("El modelo no devolvió texto.")
        informar("\nOmni IA\n"+texto)
        if r.get("eval_duration") and r.get("eval_count"):
            informar("Velocidad: %.2f tokens/s" % (r["eval_count"]/(r["eval_duration"]/1e9)))
        informar("Duración total: %.1f s" % (time.monotonic()-inicio))
        eventos.put(("hecho","Prueba completada."))
    except Exception as exc:
        eventos.put(("error",str(exc)))


class Ventana:
    def __init__(self):
        self.root=tk.Tk()
        self.root.title("Omni IA · Instalador Linux")
        self.root.geometry("700x600")
        self.root.minsize(540,440)
        self.root.protocol("WM_DELETE_WINDOW",self.cerrar)
        self.ocupado=False
        marco=ttk.Frame(self.root,padding=18)
        marco.pack(fill="both",expand=True)
        ttk.Label(marco,text="Omni IA",font=("TkDefaultFont",20,"bold")).pack(anchor="w")
        ttk.Label(marco,text="Ollama + Qwen 3.5 2B · Preparación local para Linux",wraplength=650).pack(anchor="w",pady=(4,12))
        ttk.Label(marco,text="EliteBook 8470p · 8 GB de RAM\nLa descarga requiere Internet y varios GB de espacio libre.",
                  wraplength=650).pack(anchor="w")
        self.estado=tk.StringVar(value="Listo para comenzar.")
        ttk.Label(marco,textvariable=self.estado,wraplength=650).pack(anchor="w",pady=(12,5))
        self.barra=ttk.Progressbar(marco,mode="indeterminate")
        self.barra.pack(fill="x",pady=(0,12))
        self.salida=scrolledtext.ScrolledText(marco,wrap="word",height=16,state="disabled")
        self.salida.pack(fill="both",expand=True)
        botones=ttk.Frame(marco)
        botones.pack(fill="x",pady=(12,0))
        self.instalar=ttk.Button(botones,text="Instalar y preparar",command=lambda:self.iniciar(preparar))
        self.instalar.pack(side="left")
        self.prueba=ttk.Button(botones,text="Probar Omni IA",command=lambda:self.iniciar(probar))
        self.prueba.pack(side="left",padx=10)
        ttk.Button(botones,text="Cerrar",command=self.cerrar).pack(side="right")
        self.root.after(100,self.actualizar)

    def escribir(self,texto):
        self.salida.config(state="normal")
        self.salida.insert("end",texto+"\n")
        self.salida.see("end")
        self.salida.config(state="disabled")

    def iniciar(self,funcion):
        if self.ocupado:
            return
        self.ocupado=True
        self.instalar.config(state="disabled")
        self.prueba.config(state="disabled")
        self.estado.set("Trabajando…")
        self.barra.start(12)
        threading.Thread(target=funcion,daemon=True).start()

    def actualizar(self):
        try:
            while True:
                tipo,mensaje=eventos.get_nowait()
                if tipo=="log":
                    self.escribir(mensaje)
                else:
                    self.barra.stop()
                    self.ocupado=False
                    self.instalar.config(state="normal")
                    self.prueba.config(state="normal")
                    self.estado.set(mensaje)
                    if tipo=="error":
                        self.escribir("Error: "+mensaje)
        except queue.Empty:
            pass
        self.root.after(100,self.actualizar)

    def cerrar(self):
        if self.ocupado:
            messagebox.showinfo("Omni IA","Espera a que termine el proceso antes de cerrar.")
            return
        self.root.destroy()


if __name__=="__main__":
    Ventana().root.mainloop()
