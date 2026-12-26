#!/usr/bin/env python3
"""OmniControl en Tkinter. Pad binario por HTTPS persistente con la cuenta AM Link."""

import struct
import hashlib
import hmac
import json
import secrets
import os
import sys
from base64 import b64decode, b64encode
from tempfile import NamedTemporaryFile
from pathlib import Path
from http.client import HTTPException, HTTPSConnection
import ssl
from math import cos, sin, tau
from queue import Empty, Queue
import re
from threading import Condition, Event, Thread
from collections import deque
from time import monotonic
import tkinter as tk
from tkinter import ttk, simpledialog
from urllib.error import HTTPError
from urllib.parse import urlsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener, urlopen
from xml.etree import ElementTree as ET

CONFIG_BASE = "https://raw.githubusercontent.com/mobatfb/archmoba-dev/main/config/"
REMOTE_CONFIG_URL = CONFIG_BASE + "amoc.json"
GLOBAL_CONFIG_URL = CONFIG_BASE + "global.json"
APP_NAME = "ArchMoba OmniControl"
ANCHO, ALTO = 800, 450
FILAS, COLUMNAS = 3, 3
TITULO = "ArchMoba OmniControl"
NOMBRES = {"mouse": "Mouse", "teclado": "Teclado", "gamepad": "Gamepad",
           "remoto": "Control remoto"}
ESTADOS = {"normal": (12, 3, "d9d9d9"), "sobre": (9, 4, "7cb5f1"),
           "pulsado": (15, 1, "598fc6")}


def leer_json(nombre):
    """Lee la rama main. La segunda ruta entrega el mismo archivo desde GitHub."""
    rutas = (REMOTE_CONFIG_URL if nombre == "amoc.json" else GLOBAL_CONFIG_URL,
             f"https://api.github.com/repos/mobatfb/archmoba-dev/contents/config/{nombre}?ref=main")
    for indice, ruta in enumerate(rutas):
        try:
            solicitud = Request(ruta, headers={
                "Cache-Control": "no-cache",
                "Accept": "application/vnd.github.raw+json" if indice else "*/*",
                "User-Agent": "ArchMoba-OmniControl",
            })
            with urlopen(solicitud, timeout=8) as respuesta:
                datos = respuesta.read(65537)
            if len(datos) > 65536:
                raise ValueError("Configuración demasiado grande")
            config = json.loads(datos.decode("utf-8-sig"))
            if not isinstance(config, dict):
                raise ValueError("Se esperaba un objeto JSON")
            return config
        except (OSError, HTTPException, ValueError):
            if indice:
                raise


def leer_configuracion():
    config = leer_json("amoc.json")
    # Si la API se centraliza, basta con retirar api_url de amoc.json.
    general = {} if config.get("api_url") else leer_json("global.json")
    url = config.get("api_url") or general.get("api_url")
    if not isinstance(url, str):
        raise ValueError("Falta api_url")
    url = url.strip()
    partes = urlsplit(url)
    if (partes.scheme != "https" or not partes.hostname or partes.username is not None
            or partes.query or partes.fragment or partes.port == 0
            or "\\" in url or not url.isprintable() or any(c.isspace() for c in url)):
        raise ValueError("Dirección de API inválida")
    nombre = config.get("app")
    if not isinstance(nombre, str) or not nombre.strip() or not nombre.isprintable():
        raise ValueError("Nombre de aplicación inválido")
    identidad = config.get("app_name", nombre)
    if (not isinstance(identidad, str) or not 1 <= len(identidad.strip()) <= 100
            or not identidad.isprintable()):
        raise ValueError("Identificador de aplicación inválido")
    version = str(config.get("version", "")).strip()
    if not version or len(version) > 32 or not version.isprintable():
        raise ValueError("Versión inválida")
    for bloque in (general, config):
        if not isinstance(bloque.get("maintenance", False), bool):
            raise ValueError("maintenance debe ser un booleano")
    return {
        "app": nombre.strip(), "app_name": identidad.strip(), "version": version,
        "api_url": url, "update_url": config.get("update_url", ""),
        "maintenance": general.get("maintenance", False) or config.get("maintenance", False),
    }


def consultar_api(cola):
    try:
        cola.put((leer_configuracion(), None))
    except HTTPError as error:
        cola.put((None, f"No se pudo descargar la configuración (HTTP {error.code})."))
    except (OSError, HTTPException):
        cola.put((None, "No se pudo leer la configuración. Revisa tu conexión."))
    except (ValueError, RecursionError):
        cola.put((None, "Revisa el formato de amoc.json y la dirección de la API."))


def aplicar_configuracion(config):
    # Se ejecuta en el hilo de la interfaz, sin consultas ni túneles en curso.
    global APP_NAME
    APP_NAME = config["app_name"]
    return f'{config["app"]} · v{config["version"]}'




def endpoint(base):
    base = base.rstrip("/")
    return base + ("/amlink" if base.endswith("/api") else "/api/amlink")


class SinRedireccion(HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


class ErrorEnlace(Exception):
    pass


# POST /modo usa un único byte binario, incluido el cero del menú.
INACTIVO = bytes([0x00])
MODOS = {
    "mouse": bytes([0x01]),
    "teclado": bytes([0x02]),
    "gamepad": bytes([0x03]),
    "remoto": bytes([0x04]),
}


# /mouse usa tramas binarias. Movimiento relativo en orden de red, dos int16.
MOVER = 0x10
MOVIMIENTO = struct.Struct("!Bhh")
ACCIONES = {
    "izquierdo": b"\x11", "derecho": b"\x12",
    "arriba": b"\x13", "abajo": b"\x14",
    "subir": b"\x15", "bajar": b"\x16", "silencio": b"\x17",
}
PENDIENTE, LISTO, PAUSADO, BLOQUEADO = (bytes([i]) for i in (240, 241, 242, 244))


# El cuerpo del POST contiene únicamente acciones binarias concatenadas.
# La cabecera X-AM-Lote identifica solicitud, revisión y primera acción.
SONDEO = b"\x00"
MAX_ACCIONES = 64
ACUSE = struct.Struct("!cIQ")
ABRIR_PAD = "/mouse/abrir"
RUTA_PAD = "/mouse"


# Mando v1. Cada bit representa una de las 24 salidas de juego, en este orden.
# Las direcciones y los botones se pueden mantener a la vez.
ABRIR_MANDO, RUTA_MANDO = "/mando/abrir", "/mando"
TECLAS_JUEGO = ("W", "A", "S", "D", "I", "J", "K", "L",
                 "Arriba", "Izquierda", "Abajo", "Derecha", "Espacio", "X", "R", "E",
                 "Q", "Z", "C", "F", "G", "V", "Enter", "Esc")
ESTADO_MANDO = 0x18
TRAMA_MANDO = struct.Struct("!B3s")
AUDIO_MANDO = (ACCIONES["subir"], ACCIONES["bajar"], ACCIONES["silencio"])


# Teclado v1: código de acción, modificadores y posición en el alfabeto común.
ABRIR_TECLADO, RUTA_TECLADO = "/teclado/abrir", "/teclado"
PULSAR = 0x19
TRAMA_TECLA = struct.Struct("!BBB")
CTRL, ALT = 1, 2
LETRAS = "abcdefghijklmnopqrstuvwxyzñáéíóúü"
TECLAS_PANEL = tuple(LETRAS + LETRAS.upper() + "0123456789@#€%&*+-=/¿?¡!()[]{}:,.") + (
    "Esc", "⌫", "Espacio", "↵", "←", "↑", "↓", "→", "⊞")


def llave_teclado(llave):
    return prueba_pad(llave, b"teclado-v1", MODOS["teclado"])


def llave_mando(llave):
    return prueba_pad(llave, b"mando-v1", MODOS["gamepad"])



def prueba_pad(llave, rol, datos):
    return hmac.digest(llave, b"OmniControl/http-pad/v1\0" + rol + b"\0" + datos, "sha256")


def firma_lote(llave, lote, datos):
    return prueba_pad(llave, b"lote", lote.encode("ascii") + b"\0" + datos)


def llave_modos(url, clave):
    sal = ("OmniControl/panel/v1\n" + APP_NAME + "\n" + url).encode("utf-8")
    return hashlib.pbkdf2_hmac("sha256", clave.encode("utf-8"), sal, 600_000)


def firma_modo(llave, orden, codigo):
    datos = b"POST /modo\n" + orden.encode("ascii") + b"\n" + codigo
    return hmac.digest(llave, datos, "sha256").hex()


def canal_modos(enlace, clave):
    # No reenviar datos de la cuenta ni seguir redirecciones a otro servidor.
    url = enlace.strip().removesuffix("/").lower()
    if not re.fullmatch(r"https://[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.trycloudflare\.com", url):
        return None
    if urlsplit(url).hostname in {"api.trycloudflare.com", "www.trycloudflare.com"}:
        return None
    return url, llave_modos(url, clave)


class EmisorModo(Thread):
    """Un único emisor conserva el orden sin detener el hilo gráfico."""

    def __init__(self):
        super().__init__(daemon=True)
        self.pendientes = Queue()
        self.resultados = Queue()
        self.numero = 0
        # F5 mantiene la identidad de este panel mientras siga abierto.
        self.id_panel = secrets.token_hex(12)
        self.canal = None
        self.codigo = INACTIVO
        self.start()

    def conectar(self, canal):
        self.cambiar(INACTIVO)
        self.canal = (*canal, self.id_panel) if canal else None
        # Informar del primer panel aunque el cliente se abra en el menú.
        self.codigo = None
        self.numero += 1

    def cambiar(self, codigo, renovar=False):
        if not self.canal or (self.codigo == codigo and not renovar):
            return
        self.codigo = codigo
        self.numero += 1
        self.pendientes.put((self.canal, self.numero, codigo))

    def cerrar(self):
        self.conectar(None)
        self.pendientes.put(None)

    def run(self):
        abrir = build_opener(SinRedireccion()).open
        while True:
            tarea = self.pendientes.get()
            if tarea is None:
                return
            (url, llave, cliente), numero, codigo = tarea
            # Si se acumulan cambios durante un fallo de red, enviar el actual.
            if codigo != INACTIVO and numero != self.numero:
                continue
            orden = f"{cliente}.{numero:x}"
            solicitud = Request(url + "/modo", data=codigo, method="POST", headers={
                "Content-Type": "application/octet-stream",
                "Cache-Control": "no-store",
                "X-AM-Orden": orden,
                "X-AM-Firma": firma_modo(llave, orden, codigo),
            })
            try:
                with abrir(solicitud, timeout=3) as respuesta:
                    correcto = respuesta.status == 204
            except HTTPError as error:
                error.close()
                correcto = False
            except (OSError, HTTPException, ValueError):
                correcto = False
            self.resultados.put((numero, correcto))


def consultar_enlace(destino, usuario, clave, guardar, cola):
    """La ruta de Laravel usa POST para consultar. La URL solo se lee en la respuesta."""
    datos = {"app_name": APP_NAME, "username": usuario, "password": clave}
    try:
        solicitud = Request(destino, data=json.dumps(datos).encode("utf-8"), method="POST",
                            headers={"Content-Type": "application/json",
                                     "Accept": "application/json", "Cache-Control": "no-store"})
        with build_opener(SinRedireccion()).open(solicitud, timeout=8) as respuesta:
            resultado = json.loads(respuesta.read(65537))
        if (not isinstance(resultado, dict) or resultado.get("status") != "success"
                or resultado.get("action", "read") != "read" or "url_remote" not in resultado):
            raise ValueError("Respuesta inesperada")
        enlace = resultado["url_remote"]
        if enlace is None:
            enlace = ""
        if not isinstance(enlace, str) or len(enlace) > 512 or (enlace and not enlace.isprintable()):
            raise ValueError("Enlace inválido")
        mensaje = "Enlace obtenido" if enlace else "Aún no hay enlace. Inicia el anfitrión y pulsa F5."
        if guardar:
            try:
                guardar_inicio(destino, usuario, clave)
            except ErrorEnlace as error:
                mensaje += f" · {error}"
            except OSError:
                mensaje += " · No se pudo guardar panel_svg.json junto al programa."
            except Exception:
                mensaje += " · No se pudo guardar la cuenta en este equipo."
            else:
                mensaje += " · Cuenta guardada."
        canal = canal_modos(enlace, clave) if enlace else None
        if enlace and canal is None:
            mensaje += " · El enlace no es un túnel de OmniControl."
        cola.put((mensaje, enlace, canal))
    except HTTPError as error:
        mensajes = {
            401: "Usuario o contraseña incorrectos.",
            403: "Acceso denegado.",
            404: "No se encontró la cuenta o la ruta de AM Link.",
            405: "AM Link respondió con HTTP 405. Revisa la configuración del servidor.",
            422: "Revisa los datos de la cuenta.",
            429: "Demasiadas consultas. Espera un minuto y vuelve a intentarlo.",
        }
        cola.put((mensajes.get(error.code, f"Error de la API (HTTP {error.code})."), ""))
    except (OSError, HTTPException):
        cola.put(("No se pudo consultar AM Link. Revisa la conexión.", ""))
    except (ValueError, RecursionError):
        cola.put(("La respuesta de AM Link no es válida.", ""))


# Archivo privado del cliente. La URL de Cloudflare siempre se pide de nuevo.
DIRECTORIO = Path(sys.executable if getattr(sys, "frozen", False) else __file__).resolve().parent
PREFERENCIAS = DIRECTORIO / "panel_svg.json"
ANTERIOR = Path.home() / ".config" / "ArchMobaOmniControl" / "enlace.json"


def dpapi(contenido, cifrar):
    """Cifrado de Windows limitado al usuario actual, sin dependencias de pip."""
    import ctypes as ct
    from ctypes import wintypes as wt

    class Blob(ct.Structure):
        _fields_ = [("n", wt.DWORD), ("p", ct.c_void_p)]

    crypt32 = ct.WinDLL("crypt32.dll", use_last_error=True)
    kernel32 = ct.WinDLL("kernel32.dll", use_last_error=True)
    liberar = kernel32.LocalFree
    liberar.argtypes = [ct.c_void_p]
    liberar.restype = ct.c_void_p
    llamada = crypt32.CryptProtectData if cifrar else crypt32.CryptUnprotectData
    llamada.restype = wt.BOOL
    llamada.argtypes = [ct.POINTER(Blob), ct.c_void_p, ct.POINTER(Blob), ct.c_void_p,
                        ct.c_void_p, wt.DWORD, ct.POINTER(Blob)]
    memoria = ct.create_string_buffer(contenido)
    entrada = Blob(len(contenido), ct.addressof(memoria))
    etiqueta = b"OmniControl/panel_svg/cuenta/v1"
    contexto = ct.create_string_buffer(etiqueta)
    extra = Blob(len(etiqueta), ct.addressof(contexto))
    salida = Blob()
    try:
        # CRYPTPROTECT_UI_FORBIDDEN. No se usa el ámbito de máquina.
        if not llamada(ct.byref(entrada), None, ct.byref(extra), None, None, 1, ct.byref(salida)):
            raise ct.WinError(ct.get_last_error())
        return ct.string_at(salida.p, salida.n)
    finally:
        ct.memset(memoria, 0, len(contenido))
        if salida.p:
            ct.memset(salida.p, 0, salida.n)
            liberar(salida.p)


def llavero():
    try:
        import keyring
        backend = keyring.get_keyring()
        if type(backend).__module__.startswith(("keyring.backends.SecretService",
                                                "keyring.backends.Windows",
                                                "keyring.backends.macOS",
                                                "keyring.backends.kwallet")):
            return backend
    except Exception:
        pass
    raise ErrorEnlace("No está disponible el llavero del sistema.")


def guardar_inicio(destino, usuario, clave):
    identidad = {"usuario": usuario, "destino": destino, "app_name": APP_NAME}
    if sys.platform == "win32":
        datos = json.dumps(dict(identidad, clave=clave), ensure_ascii=False).encode("utf-8")
        registro = {"version": 1, "proteccion": "DPAPI",
                    "cuenta": b64encode(dpapi(datos, True)).decode("ascii")}
    else:
        # En Linux/macOS solo se escribe la referencia a la clave del llavero.
        llavero().set_password(APP_NAME + " " + destino, usuario, clave)
        registro = dict(identidad, version=1, proteccion="llavero")
    temporal = None
    try:
        with NamedTemporaryFile(mode="w", encoding="utf-8", dir=DIRECTORIO,
                                prefix=".omnicontrol-", suffix=".tmp", delete=False) as f:
            temporal = Path(f.name)
            json.dump(registro, f, ensure_ascii=False, indent=2)
        os.replace(temporal, PREFERENCIAS)
    finally:
        if temporal is not None:
            temporal.unlink(missing_ok=True)


def leer_registro(ruta):
    with ruta.open("rb") as f:
        contenido = f.read(65537)
    if len(contenido) > 65536:
        raise ValueError("Registro de cuenta demasiado grande")
    registro = json.loads(contenido)
    if not isinstance(registro, dict):
        raise ValueError("Registro de cuenta inválido")
    return registro


def leer_inicio(destino):
    # Mantener el acceso a cuentas del cliente anterior que usaba el llavero.
    ruta = PREFERENCIAS if PREFERENCIAS.is_file() else ANTERIOR
    if not ruta.is_file():
        return None
    try:
        datos = leer_registro(ruta)
        protegido = ruta == PREFERENCIAS and datos.get("proteccion") == "DPAPI"
        if protegido:
            if sys.platform != "win32":
                raise ErrorEnlace("Esta cuenta se guardó en Windows. Vuelve a iniciar sesión.")
            datos = json.loads(dpapi(b64decode(datos["cuenta"], validate=True), False))
        elif ruta == PREFERENCIAS and datos.get("proteccion") != "llavero":
            raise ValueError("Formato de cuenta desconocido")
        # Comprobar la identidad y el destino antes de recuperar o enviar la clave.
        if datos["destino"] != destino or datos["app_name"] != APP_NAME:
            raise ErrorEnlace("Cambió la aplicación o el servidor. Ingresa tu cuenta de nuevo.")
        usuario = datos["usuario"]
        if not isinstance(usuario, str) or not usuario.strip() or len(usuario) > 90:
            raise ValueError("Usuario inválido")
        clave = datos["clave"] if protegido else llavero().get_password(APP_NAME + " " + destino, usuario)
        if not isinstance(clave, str) or not clave.strip() or len(clave.encode()) > 72:
            raise ValueError("Clave no disponible")
        return usuario, clave
    except ErrorEnlace:
        raise
    except Exception as exc:
        raise ErrorEnlace("No se pudo abrir la cuenta local. Vuelve a ingresar tus datos.") from exc


def olvidar_inicio(destino):
    # Solo retirar contraseñas del servicio de esta aplicación.
    servicios = set()
    for ruta in (PREFERENCIAS, ANTERIOR):
        if not ruta.is_file():
            continue
        try:
            datos = leer_registro(ruta)
        except (ValueError, RecursionError):
            datos = {}
        servicio = datos.get("destino")
        nombre = datos.get("app_name")
        if (ruta == ANTERIOR or datos.get("proteccion") == "llavero"):
            usuario = datos.get("usuario")
            if (isinstance(usuario, str) and usuario and isinstance(nombre, str)
                    and isinstance(servicio, str) and servicio.startswith("https://")
                    and servicio.endswith("/api/amlink") and nombre == APP_NAME
                    and (not destino or servicio == destino)):
                servicios.add((nombre + " " + servicio, usuario))
        ruta.unlink(missing_ok=True)
    for servicio, usuario in servicios:
        almacen = llavero()
        if almacen.get_password(servicio, usuario) is not None:
            almacen.delete_password(servicio, usuario)


class SVG:
    """Trazados SVG con colores sólidos o degradados de arriba abajo."""

    def __init__(self, w, h):
        self.raiz = ET.Element("svg", xmlns="http://www.w3.org/2000/svg",
                               width=str(w), height=str(h), viewBox=f"0 0 {w} {h}")
        self.defs = ET.SubElement(self.raiz, "defs")
        self.colores = {}

    def trazo(self, color, d):
        if "-" in color and color not in self.colores:
            clave = f"g{len(self.colores)}"
            grad = ET.SubElement(self.defs, "linearGradient", id=clave,
                                 x1="0", y1="0", x2="0", y2="1")
            tonos = color.split("-")
            for i, tono in enumerate(tonos):
                ET.SubElement(grad, "stop", offset=str(i / (len(tonos) - 1)),
                              **{"stop-color": "#" + tono})
            self.colores[color] = f"url(#{clave})"
        d = re.sub(r"\d+\.\d+", lambda m: f"{float(m[0]):.2f}".rstrip("0").rstrip("."), d)
        ET.SubElement(self.raiz, "path", fill=self.colores.get(color, "#" + color),
                      d=d + " Z")

    def caja(self, color, x, y, w, h, r=0):
        a, b = x + w, y + h
        self.trazo(color, f"M{x+r} {y} L{a-r} {y} Q{a} {y} {a} {y+r} "
                   f"L{a} {b-r} Q{a} {b} {a-r} {b} L{x+r} {b} "
                   f"Q{x} {b} {x} {b-r} L{x} {y+r} Q{x} {y} {x+r} {y}")

    def ovalo(self, color, x, y, rx, ry=None):
        ry = ry or rx
        u, v = round(rx*.5523, 2), round(ry*.5523, 2)
        self.trazo(color, f"M{x-rx} {y} C{x-rx} {y-v} {x-u} {y-ry} {x} {y-ry} "
                   f"C{x+u} {y-ry} {x+rx} {y-v} {x+rx} {y} "
                   f"C{x+rx} {y+v} {x+u} {y+ry} {x} {y+ry} "
                   f"C{x-u} {y+ry} {x-rx} {y+v} {x-rx} {y}")

    def texto(self):
        return ET.tostring(self.raiz, encoding="unicode")


def miniatura(nombre):
    ancho = {"mouse": 90, "teclado": 146, "gamepad": 116, "remoto": 116}[nombre]
    s = SVG(ancho, 86)
    p, c, o = s.trazo, s.caja, s.ovalo
    azul = "21baff-006be9-0039bc"
    gris = "555d6e-343944-181b23"
    negro = "090c15"
    for i, tono in enumerate(("fafafa", "efefef", "e4e4e6", "d6d6da")):
        y = {"mouse": 73, "teclado": 74}.get(nombre, 80)
        radio = .35 if nombre == "mouse" else .46
        o(tono, ancho/2, y, ancho*(radio-i*.035), 5-i)

    if nombre == "mouse":
        p("424854-171922", "M6 51 C8 39 32 13 53 9 C75 4 87 22 83 36 "
          "C80 47 62 54 49 68 C34 84 3 70 6 51")
        p("008dff-04b5ff-0050c9", "M7 55 Q31 73 46 61 C58 51 65 34 81 28 "
          "L83 25 Q84 30 80 31 C63 38 56 59 44 66 Q25 76 7 55")
        p(negro, "M6 51 C7 39 37 6 58 6 Q77 5 83 25 "
          "C62 34 58 54 44 64 Q30 74 7 56")
        p("454b58-292f3b-555969", "M6 50 C8 38 36 6 57 6 Q78 4 83 24 "
          "C62 33 57 53 44 62 Q31 72 7 54")
        p("5e6575-414854-717787", "M6 50 C8 38 36 6 57 6 Q61 6 64 7 "
          "Q50 13 34 36 L18 61 Q6 56 6 50")
        p(negro, "M17 62 Q34 31 46 19 Q34 35 19 64")
        p(negro, "M22 48 Q26 29 37 31 Q41 32 37 38 L30 50 Q22 53 22 48")
        p(azul, "M24 47 Q27 31 37 33 Q32 38 29 49 Q24 50 24 47")
        p("5acaff", "M24 45 Q27 32 36 33 Q29 34 24 45")
        for i in range(5):
            x, y = 29-i, 36+2*i
            p("0059ba", f"M{x} {y} L{x+3} {y+.7} L{x+3} {y+1.3}")

    elif nombre == "teclado":
        c(gris, 4, 14, 138, 61, 5)
        c("737887-393e48", 4, 12, 138, 60, 5)
        c(negro, 7, 15, 132, 54, 3)
        filas = [[1]*13, [1.5]+[1]*10+[1.5], [2]+[1]*9+[2],
                 [2.5]+[1]*8+[.5, 1, 1], [1, 1, 1, 5, 1, 1, 1, 1, 1]]
        for j, fila in enumerate(filas):
            x, y = 9, 17+j*10.5
            for i, largo in enumerate(fila):
                w = 10*largo-1.2
                activo = (j, i) in ((0, 0), (2, 10), (3, 10)) or j == 4 and i >= 6
                if largo >= 1:
                    c(azul if activo else "444957-1c202a", x, y, w, 9.6, 1.6)
                    c("24adff-0064f6" if activo else "757c8a-464b58",
                      x+.5, y, w-1, 7.3, 1.2)
                x += 10*largo
        for x, y, dx, dy in ((118, 63, -1, 0), (128, 63, 0, 1), (138, 63, 1, 0),
                             (128, 52, 0, -1), (129, 42, -1, 0)):
            x -= 5
            puntos = [(-2, -.5), (0, -.5), (0, -2), (2.5, 0), (0, 2), (0, .5), (-2, .5)]
            p("ffffff", "M" + " L".join(f"{x+a*dx-b*dy} {y+a*dy+b*dx}" for a,b in puntos))

    elif nombre == "gamepad":
        for x in (20, 73):
            c(gris, x, 4, 23, 10, 5)
        p("6a7180-3d424f-151922", "M5 68 C3 54 13 18 23 12 C34 6 82 6 93 12 "
          "C103 18 113 54 111 68 Q109 87 96 79 L80 65 Q76 62 71 62 L45 62 "
          "Q40 62 36 65 L20 79 Q7 87 5 68")
        p("4d5360-353b48-262b35", "M5 68 Q4 49 17 20 Q22 9 33 10 L83 10 "
          "Q94 9 99 20 Q112 49 111 68 Q110 81 101 80 L85 64 Q81 59 72 59 "
          "L44 59 Q35 59 31 64 L15 80 Q6 81 5 68")
        p("697180-343b48", "M18 20 Q22 9 33 10 L83 10 Q94 10 98 19 "
          "Q94 12 83 11 L33 11 Q22 11 18 20")
        c("00a8ff", 51, 14, 14, 2.5, 1)
        c("75fcff", 53, 14, 10, 1, .5)
        for x, y in ((30, 28), (72, 45)):
            o("131823-494f5f", x, y, 11)
            o("0071f7-09bbff", x, y, 9)
            o(negro, x, y-.5, 8)
            o("70788c-11141d", x, y-1.5, 7.5)
            o("252934-424854", x, y-2, 5.5)
        o("282d38", 43, 46, 10)
        for t, r in ((negro, 3.8), ("656d7d-303440", 2.6)):
            c(t, 43-r, 38, r*2, 16, 1)
            c(t, 35, 46-r, 16, r*2, 1)
        for x, y, tono in ((87, 19, "ffeb59-ffa400"), (95, 27, "ff7770-e30b12"),
                           (87, 35, "76fa70-008430"), (79, 27, azul),
                           (52, 27, gris), (64, 27, gris)):
            r = 4.4 if x > 70 else 3.2
            o(negro, x, y, r)
            o(tono, x, y-.4, r-.7)

    else:
        c(gris, 34, 54, 15, 16, 1)
        c(gris, 22, 66, 43, 5, 2)
        c("3d4350-161924", 5, 5, 89, 56, 3)
        c("0075ff-0041da", 8, 8, 83, 48, 1)
        p("ffffff", "M26 19 L44 34 L36 35 L41 43 L37 45 L32 36 L27 42")
        p(gris, "M56 37 Q56 34 59 34 L108 34 Q111 34 111 37 L108 71 L54 71")
        p("0074ff-003fd0", "M59 37 L108 37 L106 68 L57 68")
        for x,y,d in ((82,48,1),(81,58,-1)):
            p("ffffff", f"M{x-10*d} {y-1} L{x+6*d} {y-1} L{x+3*d} {y-4} "
              f"L{x+5*d} {y-5} L{x+11*d} {y} L{x+5*d} {y+5} "
              f"L{x+3*d} {y+4} L{x+6*d} {y+1} L{x-10*d} {y+1}")
        p(gris, "M43 78 L108 70 L104 82 L44 81")
        p("434b5e-737d92", "M54 70 L108 70 L104 79 L43 78")
        for j in range(3):
            for i in range(10):
                c("182133", 55+i*4.9-j, 71+j*1.6, 4.2, 1.2)
        c("434e62", 65, 76, 15, 2)
    return s.texto()


# Intérprete limitado a los trazados SVG propios del panel, compatible con Tk 8.6.
def contorno(d):
    tokens = iter(re.findall(r"[MLQCZ]|-?[0-9.]+", d))

    def punto():
        return float(next(tokens)), float(next(tokens))

    for orden in tokens:
        if orden in "ML":
            ultimo = punto()
            if orden == "M":
                inicio = ultimo
            yield ultimo
        elif orden == "Z":
            yield inicio
        else:
            a = ultimo
            b, c = punto(), punto()
            fin = punto() if orden == "C" else c
            for i in range(1, 17):
                t = i / 16
                u = 1 - t
                if orden == "C":
                    yield tuple(u**3*x + 3*u*u*t*y + 3*u*t*t*z + t**3*w
                                for x, y, z, w in zip(a, b, c, fin))
                else:
                    yield tuple(u*u*x + 2*u*t*y + t*t*z for x, y, z in zip(a,b,c))
            ultimo = fin


def tono(paleta, t):
    if len(paleta) == 1:
        return paleta[0]
    t = max(0, min(t, 1)) * (len(paleta) - 1)
    i = min(int(t), len(paleta)-2)
    return bytes(round(a+(b-a)*(t-i)) for a,b in zip(paleta[i], paleta[i+1]))


def dibujar(svg, escala=3):
    """Rellena los trazados por filas y suaviza los contornos al reducirlos."""
    raiz = ET.fromstring(svg)
    w, h = int(raiz.get("width")), int(raiz.get("height"))
    ancho = w * escala
    pixeles = [bytearray(b'\xff' * (3*ancho)) for _ in range(h*escala)]
    gradientes = {"url(#" + g.get("id") + ")":
                  [bytes.fromhex(n.get("stop-color")[1:]) for n in g] for g in raiz[0]}
    for capa in raiz[1:]:
        color = capa.get("fill")
        paleta = [bytes.fromhex(color[1:])] if color.startswith("#") else gradientes[color]
        puntos = [(x*escala, y*escala) for x,y in contorno(capa.get("d"))]
        cortes = {}
        for (x,y), (a,b) in zip(puntos, puntos[1:]):
            if y > b:
                x,y,a,b = a,b,x,y
            for fila in range(round(y), round(b)):
                cruce = x + (fila+.5-y)*(a-x)/(b-y)
                cortes.setdefault(fila, []).append(round(cruce))
        if not cortes:
            continue
        arriba = min(cortes)
        alto = max(1, max(cortes)-arriba)
        for fila, xs in cortes.items():
            rgb = tono(paleta, (fila-arriba)/alto)
            xs.sort()
            for inicio, fin in zip(xs[::2], xs[1::2]):
                pixeles[fila][inicio*3:fin*3] = rgb * (fin-inicio)

    filas = []
    n = escala * escala
    for y in range(0, h*escala, escala):
        lineas = pixeles[y:y+escala]
        fila = bytearray(3*w)
        for canal in range(3):
            muestras = list(map(sum, zip(*(linea[canal::3] for linea in lineas))))
            fila[canal::3] = bytes((sum(muestras[x:x+escala])+n//2)//n
                                   for x in range(0, ancho, escala))
        filas.append(bytes(fila))
    return filas


def navegacion(tipo, estado):
    """Iconos de navegación en SVG, sin depender de fuentes de símbolos."""
    s = SVG(44, 44)
    y = {"normal": 21, "sobre": 20, "pulsado": 23}[estado]
    borde = ESTADOS[estado][2]
    tinta = "55647a-253246" if estado == "normal" else "2286fc-0854b9"
    s.caja("f0f2f5-b1b7bf", 3, 4, 38, 38, 10)
    s.caja(borde, 3, y-18, 38, 36, 9)
    s.caja("ffffff-f6f8fa", 4, y-17, 36, 34, 8)
    if tipo == "volver":
        s.trazo(tinta, f"M11 {y} L21 {y-10} L24 {y-7} L19 {y-2} "
                f"L33 {y-2} L33 {y+2} L19 {y+2} L24 {y+7} L21 {y+10}")
    else:
        puntos = []
        for i in range(8):
            for paso, radio in ((-.26, 9), (-.17, 12), (.17, 12), (.26, 9)):
                a = (i + paso) * tau / 8
                puntos.append(f"{22+radio*cos(a)} {y+radio*sin(a)}")
        s.trazo(tinta, "M" + " L".join(puntos))
        s.ovalo("f9fafb", 22, y, 5.1)
        s.ovalo("1589fd-0655ba", 22, y, 3.2)
    return s.texto()


def foto(raiz, filas):
    cabecera = f"P6\n{len(filas[0])//3} {len(filas)}\n255\n".encode()
    return tk.PhotoImage(master=raiz, format="ppm", data=cabecera + b"".join(filas))


class Boton(tk.Button):
    def __init__(self, padre, nombre, imagenes, accion):
        super().__init__(padre, name=nombre, image=imagenes["normal"], command=accion,
                         cursor="hand2", takefocus=True, bg="white", relief="flat",
                         activebackground="white", bd=0, highlightthickness=0,
                         padx=0, pady=0)
        self.imagenes = imagenes
        self.dentro = self.foco = self.pulsado = False
        for evento, atributo, valor in (
            ("Enter", "dentro", True), ("Leave", "dentro", False),
            ("FocusIn", "foco", True), ("FocusOut", "foco", False),
            ("ButtonPress-1", "pulsado", True), ("ButtonRelease-1", "pulsado", False),
        ):
            self.bind(f"<{evento}>", lambda e, a=atributo, v=valor: self.cambiar(a, v))
        for tecla in ("<Return>", "<KP_Enter>", "<space>"):
            self.bind(tecla, self.activar)

    def activar(self, evento):
        self.invoke()
        return "break"

    def cambiar(self, atributo, valor):
        setattr(self, atributo, valor)
        if self.pulsado and self.dentro:
            estado = "pulsado"
        else:
            estado = "sobre" if self.dentro or self.foco else "normal"
        self.configure(image=self.imagenes[estado])

    def limpiar(self):
        self.dentro = self.foco = self.pulsado = False
        self.configure(image=self.imagenes["normal"])


class Panel(tk.Frame):
    """Cada pantalla conserva sus propios controles cuando queda oculta."""
    def __init__(self, app, clave, titulo):
        super().__init__(app.ventana, name=clave, bg="white", bd=0)
        self.app, self.titulo = app, titulo
        if clave not in ("main", "mouse", "teclado", "gamepad"):
            self.volver = Boton(self, "volver", app.iconos["volver"], app.volver)
            self.volver.place(x=10, y=5, width=44, height=44)

    def ocultar(self):
        self.place_forget()
        for control in self.winfo_children():
            if isinstance(control, Boton):
                control.limpiar()

    def mostrar(self):
        self.place(x=0, y=0, relwidth=1, relheight=1)

    def encabezado(self, y):
        tk.Label(self, text=self.titulo, bg="white", fg="#202d41",
                 font=("TkDefaultFont", -24, "bold")).place(relx=.5, y=y, anchor="center")


class TeclaInicio(tk.Canvas):
    """Botón con relieve. El fondo queda fijo cuando se mueve la tapa."""

    def __init__(self, panel, clave, x, y, tapa, imagen=None, nombre="", accion=None):
        self.alto = tapa.height()
        self.ancho = tapa.width()
        self.destino = clave
        self.accion = accion
        self.panel = panel
        super().__init__(panel, name=clave, bg="#e2e7ff", bd=0, highlightthickness=0,
                         cursor="hand2", takefocus=True, width=self.ancho, height=self.alto+9)
        self.place(x=x, y=y-4)
        self.create_image(-x, 4-y, anchor="nw", image=panel.fondo)
        self.create_image(0, 4, anchor="nw", image=tapa, tags="cara")
        self.icono = self.etiqueta = None
        if imagen is not None:
            self.icono = self.create_image(self.ancho//2, 51, image=imagen, tags="cara")
            self.etiqueta = self.create_text(self.ancho//2, 86, text=nombre, fill="#394782",
                                             font=("Segoe UI", -13, "bold"), tags="cara")
        self.dy = 0
        self.dentro = self.foco = self.pulsado = False
        self.bind("<Enter>", lambda e: self.cambiar("dentro", True))
        self.bind("<Leave>", lambda e: self.cambiar("dentro", False))
        self.bind("<ButtonPress-1>", self.presionar)
        self.bind("<ButtonRelease-1>", self.soltar)
        self.bind("<FocusIn>", lambda e: self.cambiar("foco", True))
        self.bind("<FocusOut>", lambda e: self.cambiar("foco", False))
        for tecla in ("<Return>", "<KP_Enter>", "<space>"):
            self.bind(tecla, self.activar)

    def mostrar_nombre(self, visible):
        self.coords(self.icono, self.ancho//2, (43 if visible else 51) + self.dy)
        self.itemconfigure(self.etiqueta, state="normal" if visible else "hidden")

    def cambiar(self, atributo, valor):
        setattr(self, atributo, valor)
        activo = self.dentro or (self.foco and not self.pulsado)
        dy = 4 if self.pulsado and self.dentro else (-3 if activo else 0)
        if dy != self.dy:
            self.move("cara", 0, dy-self.dy)
            self.dy = dy

    def presionar(self, e):
        self.dentro = True
        self.cambiar("pulsado", True)

    def soltar(self, e):
        dentro = 0 <= e.x < self.ancho and 0 <= e.y < self.alto + 9
        activar = self.pulsado and dentro
        self.dentro = dentro
        self.cambiar("pulsado", False)
        if activar:
            self.invoke()

    def invoke(self):
        if self.accion is not None:
            self.accion()
        else:
            self.panel.app.abrir(self.destino)

    def activar(self, e):
        self.invoke()
        return "break"

    def limpiar(self):
        self.dentro = self.foco = False
        self.cambiar("pulsado", False)


class Inicio(Panel):
    def __init__(self, app):
        super().__init__(app, "main", "Inicio")
        self.arte = {k: tk.PhotoImage(master=self, format="png", data=png)
                     for k, png in MENU_PNG.items()}
        self.fondo = self.arte["fondo"]
        # Reutilizar la sombra de la tuerca para el botón contiguo.
        self.fondo.tk.call(str(self.fondo), "copy", str(self.fondo),
                           "-from", 724, 1, 782, 57, "-to", 664, 1)
        self.base = c = tk.Canvas(self, width=ANCHO, height=ALTO, bd=0,
                                  bg="#dfe4ff", highlightthickness=0)
        c.place(x=0, y=0)
        c.create_image(0, 0, image=self.fondo, anchor="nw")
        c.create_text(68, 30, text="OmniControl", fill="#414c92", anchor="w",
                      font=("Segoe UI", -20, "bold"))
        self.estado = c.create_text(652, 30, text=app.aviso.get(), width=437,
                                    justify="right", anchor="e", fill="#4c5b95",
                                    activefill="#5338be", font=("Segoe UI", -13))
        c.tag_bind(self.estado, "<Enter>", lambda e: c.configure(cursor="hand2"))
        c.tag_bind(self.estado, "<Leave>", lambda e: c.configure(cursor=""))
        c.tag_bind(self.estado, "<Button-1>", lambda e: app.abrir("configuracion"))
        app.aviso.trace_add("write", self.actualizar_aviso)
        self.botones = {}
        for i, (clave, nombre) in enumerate(NOMBRES.items()):
            fila, columna = divmod(i, COLUMNAS)
            x = 48 + columna * 240
            y = 82 + fila * 116
            self.botones[clave] = TeclaInicio(self, clave, x, y, self.arte["tecla"],
                                              self.arte[clave], nombre)
        self.refrescar = TeclaInicio(self, "refrescar", 668, 10, self.arte["refrescar"],
                                      accion=app.refrescar_enlace)
        self.ajustes = TeclaInicio(self, "configuracion", 728, 10, self.arte["tuerca"])
        self.distribuir()

    def actualizar_aviso(self, *_):
        self.base.itemconfigure(self.estado, text=self.app.aviso.get())

    def distribuir(self):
        for boton in self.botones.values():
            boton.mostrar_nombre(self.app.nombres.get())

    def ocultar(self):
        super().ocultar()
        for boton in (*self.botones.values(), self.refrescar, self.ajustes):
            boton.limpiar()
        self.base.configure(cursor="")


class RespuestaPad(Exception):
    pass


class CanalPad(Thread):
    """HTTPS persistente, una conexión por hilo. Solo Tk actualiza la interfaz."""

    def __init__(self, canal, orden, mando=False, teclado=False):
        super().__init__(daemon=True)
        self.canal = canal
        self.orden = orden
        self.mando, self.teclado = mando, teclado
        if teclado:
            self.abrir, self.ruta = ABRIR_TECLADO, RUTA_TECLADO
        elif mando:
            self.abrir, self.ruta = ABRIR_MANDO, RUTA_MANDO
        else:
            self.abrir, self.ruta = ABRIR_PAD, RUTA_PAD
        self.latencia = None
        self.host = urlsplit(canal[0]).hostname
        self.avisos = Queue()
        self.fin = Event()
        self.activo = Event()
        self.lock = Condition()
        self.cola = deque()
        self.sin_acuse = deque()
        self.peticion = self.ultima_respuesta = 0
        self.revision = self.ultima_accion = 0
        self.siguiente = self.sondeo = 0.0
        self.situacion = None
        self.llave = self.contexto = None

    def descartar(self):
        with self.lock:
            self.cola.clear()

    def cerrar(self, texto=None):
        with self.lock:
            if self.fin.is_set():
                return
            self.fin.set()
            self.activo.clear()
            self.cola.clear()
            self.sin_acuse.clear()
            if texto:
                self.avisos.put(texto)
            self.lock.notify_all()

    def enviar(self, accion, dx=0, dy=0):
        with self.lock:
            if self.fin.is_set() or not self.activo.is_set():
                return False
            if accion == MOVER and self.cola and self.cola[-1][1] == MOVER:
                previo, _, x, y = self.cola.pop()
                if monotonic() - previo <= .2:
                    dx, dy = dx+x, dy+y
            if len(self.cola) >= 24:
                if self.mando or self.teclado:
                    self.cerrar("Enlace saturado · F5 para reintentar")
                return False
            self.cola.append((monotonic(), accion, dx, dy))
            self.lock.notify()
            return True

    def _conexion(self):
        return HTTPSConnection(self.host, timeout=4, context=self.contexto)

    def _post(self, conexion, ruta, datos, firma, lote=""):
        cabeceras = {"Content-Type": "application/octet-stream",
                     "Cache-Control": "no-store", "Connection": "keep-alive",
                     "X-AM-Firma": firma.hex()}
        if lote:
            cabeceras["X-AM-Lote"] = lote
        # Un envío reintentado conserva el mismo número y firma. Si el primer
        # envío ya se aplicó, el anfitrión solo repetirá el acuse.
        for intento in range(2):
            if self.fin.is_set():
                raise RespuestaPad("Sesión cerrada")
            inicio = monotonic()
            try:
                conexion.request("POST", ruta, datos, cabeceras)
                with conexion.getresponse() as r:
                    if r.status != 200:
                        raise RespuestaPad({
                            403: "Cuenta o sesión no válida · F5",
                            404: "Actualiza el anfitrión y pulsa F5",
                            409: "Vuelve a conectar con F5",
                            410: "Sesión finalizada · F5 para solicitar",
                            423: "Otro panel tiene el control · F5",
                            429: "Espera un momento y pulsa F5",
                        }.get(r.status, f"Anfitrión HTTP {r.status} · F5"))
                    # Leer hasta el final permite reutilizar el socket TLS.
                    respuesta = r.read(129)
                    if len(respuesta) > 128:
                        raise ValueError
                    return respuesta
            except (OSError, HTTPException):
                conexion.close()
                if intento or ruta == self.abrir or monotonic()-inicio > .22:
                    raise
        raise RespuestaPad("Sin conexión · F5")

    def _abrir(self, conexion):
        _, llave, cliente = self.canal
        if self.mando:
            llave = llave_mando(llave)
        elif self.teclado:
            llave = llave_teclado(llave)
        saludo = bytes.fromhex(cliente) + self.orden.to_bytes(8, "big") + secrets.token_bytes(16)
        firma = prueba_pad(llave, b"inicio", saludo)
        respuesta = self._post(conexion, self.abrir, saludo, firma)
        datos = saludo + respuesta[:24]
        if len(respuesta) != 56 or not hmac.compare_digest(
                respuesta[24:], prueba_pad(llave, b"host", datos)):
            raise ValueError
        self.llave = prueba_pad(llave, b"sesion", datos)
        self.situacion = None

    def _lote(self):
        with self.lock:
            while not self.fin.is_set():
                ahora = monotonic()
                espera = self.siguiente if self.cola else self.sondeo
                if espera > ahora:
                    self.lock.wait(espera - ahora)
                    continue
                if self.sin_acuse and ahora - self.sin_acuse[0][0] > 1.5:
                    raise RespuestaPad("Enlace lento · Reconecta con F5")
                # Solo se suman movimientos seguidos. Un clic o una acción
                # de volumen siempre marca un límite entre desplazamientos.
                while self.cola and self.activo.is_set() and len(self.sin_acuse) < MAX_ACCIONES:
                    instante, accion, dx, dy = self.cola.popleft()
                    if self.mando and ahora - instante > .45:
                        raise RespuestaPad("Enlace lento · F5 para reintentar")
                    if self.teclado:
                        # No saltar letras silenciosamente cuando hay latencia.
                        if ahora - instante > 1.5:
                            raise RespuestaPad("Enlace lento · F5 para reintentar")
                        trama = accion if isinstance(accion, bytes) else ACCIONES[accion]
                    elif self.mando and isinstance(accion, bytes):
                        trama = accion
                    elif ahora - instante > .25:
                        continue
                    elif accion == MOVER:
                        limitar = lambda d: min(2048, max(-2048, d))
                        trama = MOVIMIENTO.pack(MOVER, limitar(dx), limitar(dy))
                    else:
                        trama = ACCIONES[accion]
                    self.ultima_accion += 1
                    self.sin_acuse.append((ahora, self.ultima_accion, trama))
                self.peticion += 1
                if self.sin_acuse:
                    primera = self.sin_acuse[0][1]
                    datos = b"".join(entrada[2] for entrada in self.sin_acuse)
                else:
                    primera, datos = 0, SONDEO
                lote = f"{self.peticion:x}.{self.revision:x}.{primera:x}"
                self.siguiente = ahora + (1/120 if self.mando else 1/60)
                self.sondeo = ahora + (.45 if self.activo.is_set() else .30)
                return self.peticion, lote, datos
        return None

    def _confirmar(self, numero, firma, respuesta):
        cuerpo = respuesta[:ACUSE.size]
        if len(respuesta) != ACUSE.size + 32 or not hmac.compare_digest(
                respuesta[ACUSE.size:], prueba_pad(self.llave, b"acuse", firma+cuerpo)):
            raise ValueError
        estado, revision, aplicada = ACUSE.unpack(cuerpo)
        with self.lock:
            if self.fin.is_set() or numero <= self.ultima_respuesta or revision < self.revision:
                return
            self.ultima_respuesta = numero
            if estado == BLOQUEADO:
                self.cerrar("Windows bloqueó la entrada · F5")
                return
            if estado not in (LISTO, PAUSADO, PENDIENTE):
                raise ValueError
            cambio = revision != self.revision or estado != self.situacion
            if cambio:
                self.revision, self.situacion = revision, estado
                self.ultima_accion = aplicada
                self.cola.clear()
                self.sin_acuse.clear()
                if estado == LISTO:
                    self.activo.set()
                    self.avisos.put("Conectado")
                else:
                    self.activo.clear()
                    self.avisos.put("Pausa en el anfitrión" if estado == PAUSADO else "Conectando al anfitrión")
            while self.sin_acuse and self.sin_acuse[0][1] <= aplicada:
                self.sin_acuse.popleft()
            self.lock.notify_all()

    def _canal(self, conexion):
        try:
            while not self.fin.is_set():
                tarea = self._lote()
                if tarea is None:
                    break
                numero, lote, datos = tarea
                firma = firma_lote(self.llave, lote, datos)
                try:
                    inicio = monotonic()
                    respuesta = self._post(conexion, self.ruta, datos, firma, lote)
                except (HTTPException, OSError):
                    # Otra conexión pudo confirmar el lote por adelantado.
                    with self.lock:
                        if self.ultima_respuesta > numero:
                            continue
                    raise
                self._confirmar(numero, firma, respuesta)
                if self.mando:
                    ms = (monotonic()-inicio)*1000
                    self.latencia = ms if self.latencia is None else .75*self.latencia + .25*ms
        except RespuestaPad as error:
            self.cerrar(str(error))
        except (OSError, ValueError, HTTPException, struct.error):
            self.cerrar("Sin conexión al anfitrión · F5")
        finally:
            conexion.close()

    def run(self):
        try:
            self.contexto = ssl.create_default_context()
            conexion = self._conexion()
            try:
                self._abrir(conexion)
                # El intervalo entre lotes es común para todas las conexiones.
                # La primera reutiliza la negociación TLS de apertura.
                for _ in range(3):
                    if self.fin.is_set():
                        return
                    Thread(target=self._canal, args=(self._conexion(),), daemon=True).start()
                self._canal(conexion)
            finally:
                conexion.close()
        except RespuestaPad as error:
            self.cerrar(str(error))
        except (OSError, ValueError, HTTPException, struct.error):
            self.cerrar("Sin conexión al anfitrión · F5")
        finally:
            self.cerrar("Sesión finalizada · F5 para solicitar")


class PanelConectado(Panel):
    """Ciclo de conexión, avisos y temporizadores del mouse y el teclado."""

    def __init__(self, app, clave, titulo):
        super().__init__(app, clave, titulo)
        self.es_teclado = clave == "teclado"
        self.tareas = {}
        self.conexion = None
        self.intento = False
        self.estado_conexion = "Sin enlace · F5 para actualizar"

    def _anular(self, tarea):
        pendiente = self.tareas.pop(tarea, None)
        if pendiente is not None:
            self.after_cancel(pendiente)

    def _luego(self, tarea, ms, accion):
        self._anular(tarea)
        def ejecutar():
            self.tareas.pop(tarea, None)
            accion()
        self.tareas[tarea] = self.after(ms, ejecutar)

    def estado_pad(self, texto):
        self.estado_conexion = texto
        self._anular("aviso")
        self._aviso()

    def conectar_pad(self, canal, orden):
        if self.conexion or self.intento:
            return
        self.intento = True
        self.estado_pad("Conectando…")
        self.conexion = CanalPad(canal, orden, teclado=self.es_teclado)
        self.conexion.start()
        self.leer_pad()

    def leer_pad(self):
        if not self.conexion:
            return
        while True:
            try:
                texto = self.conexion.avisos.get_nowait()
            except Empty:
                break
            self._cancelar()
            self.estado_pad(texto)
        self._luego("estado_pad", 65, self.leer_pad)

    def desconectar_pad(self):
        self._anular("estado_pad")
        if self.conexion:
            self.conexion.cerrar()
            self.conexion = None
        self.intento = False
        self._cancelar()
        self.estado_pad("Sin enlace · F5 para actualizar")

    def _aviso(self, texto=""):
        conectado = self.conexion and self.conexion.activo.is_set()
        color = "#136957" if conectado else "#52629b"
        self.c.itemconfigure(self.info, text=texto or self.estado_conexion, fill=color)
        if texto:
            self._luego("aviso", 1000, self._aviso)

    def mostrar(self):
        super().mostrar()
        self.c.focus_set()

    def ocultar(self):
        self.desconectar_pad()
        super().ocultar()


class PanelMouse(PanelConectado):
    """Pad relativo sin puntero local, autenticado con la cuenta AM Link."""

    # x, y, ancho, alto del frente y radio de la esquina.
    TECLAS = {
        "volver": (150, 9, 48, 34, 15),
        "silencio": (30, 17, 88, 54, 21),
        "subir": (30, 89, 88, 54, 21),
        "bajar": (30, 161, 88, 54, 21),
        "arriba": (682, 89, 88, 54, 21),
        "abajo": (682, 161, 88, 54, 21),
        "izquierdo": (20, 242, 108, 176, 35),
        "derecho": (672, 242, 108, 176, 35),
    }
    PAD = (152, 60, 496, 360, 48)
    REPETIBLES = ("subir", "bajar", "arriba", "abajo")
    NOMBRES = {"volver": "Volver al menú", "silencio": "Silenciar", "subir": "Subir volumen",
               "bajar": "Bajar volumen", "arriba": "Scroll arriba", "abajo": "Scroll abajo",
               "izquierdo": "Clic izquierdo", "derecho": "Clic derecho"}

    def __init__(self, app):
        super().__init__(app, "mouse", "Mouse")
        self.c = tk.Canvas(self, width=ANCHO, height=ALTO, bg="#dfe4ff",
                           highlightthickness=0, bd=0, takefocus=True)
        self.c.pack(fill="both", expand=True)
        self.fotos = {}
        self.capas = {}
        self.desnivel = dict.fromkeys(self.TECLAS, 0)
        self.pulsado = self.sobre = self.destacado = None
        self.origen = self.anterior = None
        self.movido = self.largo = False
        self.paso = 0
        self._crear_controles()
        for secuencia, metodo in (
                ("<Motion>", self._pasar), ("<Leave>", self._salir),
                ("<ButtonPress-1>", self._presionar), ("<B1-Motion>", self._arrastrar),
                ("<ButtonRelease-1>", self._soltar), ("<ButtonPress-3>", self._secundario),
                ("<MouseWheel>", self._rueda), ("<FocusOut>", self._cancelar),
                ("<KeyPress>", self._tecla)):
            self.c.bind(secuencia, metodo)
        if self.tk.call("tk", "windowingsystem") == "x11":
            self.c.bind("<Button-4>", self._rueda)
            self.c.bind("<Button-5>", self._rueda)

    def _crear_controles(self):
        c = self.c
        self.fondo = tk.PhotoImage(master=c, data=PAD_FONDO, format="png")
        c.create_image(0, 0, image=self.fondo, anchor="nw")
        pequenas, grandes, signos = (tk.PhotoImage(master=c, data=datos, format="png")
                                      for datos in (PAD_TECLAS, PAD_CLICS, PAD_SIMBOLOS))

        def recorte(atlas, x, y, w, h):
            imagen = tk.PhotoImage(master=c, width=w, height=h)
            c.tk.call(str(imagen), "copy", str(atlas), "-from", x, y, x+w, y+h)
            return imagen

        # Las tapas y los símbolos son independientes. La sombra queda fija
        # al hundirse una tecla. La posición activa conserva la misma zona táctil.
        for nombre, origen, x, w, h in (
                ("volver", pequenas, 0, 48, 38), ("perla", pequenas, 50, 88, 61),
                ("silencio", pequenas, 140, 88, 61),
                ("izquierdo", grandes, 0, 108, 183), ("derecho", grandes, 110, 108, 183)):
            self.fotos[nombre] = (recorte(origen, x, 0, w, h),
                                  recorte(origen, x, 0, w, h-(3 if w == 48 else 5)))
        for i, nombre in enumerate(("silencio", None, "subir", "bajar",
                                     "arriba", "abajo", "volver")):
            if nombre is None:
                continue
            cx = 72 if i % 2 or i == 6 else 24
            self.fotos["ico_"+nombre] = recorte(signos, cx-21, 2+38*(i//2), 42, 34)
        for nombre, (x, y, w, h, _) in self.TECLAS.items():
            tapa = nombre if nombre in self.fotos else "perla"
            capa = c.create_image(x, y, image=self.fotos[tapa][0], anchor="nw", tags=(nombre,))
            if nombre in ("izquierdo", "derecho"):
                for dy, color in ((1, "#504db6" if nombre == "izquierdo" else "#2d65ba"),
                                  (0, "white")):
                    c.create_text(x+w//2, y+123+dy, text=nombre.capitalize(), fill=color,
                                  font=("Segoe UI", -14, "bold"), tags=(nombre,))
                icono = None
            else:
                icono = c.create_image(x+w//2, y+h//2, image=self.fotos["ico_"+nombre],
                                       tags=(nombre,))
            self.capas[nombre] = (capa, icono, tapa)

        c.create_text(211, 27, text="Panel táctil", anchor="w", fill="#414c92",
                      font=("Segoe UI", -18, "bold"))
        c.create_text(725, 74, text="Scroll", fill="#455394", font=("Segoe UI", -12, "bold"))
        self.info = c.create_text(645, 28, text=self.estado_conexion, anchor="e", fill="#52629b",
                                  font=("Segoe UI", -13, "bold"))
        self.muesca = c.create_line(718, 36, 732, 36, width=3, fill="#ffffff",
                                     capstyle="round", state="hidden")
        self.toque = c.create_oval(0, 0, 0, 0, width=2, outline="#8772ed", state="hidden")

    @staticmethod
    def _dentro(x, y, caja):
        a, b, w, h, r = caja
        dx = max(a+r-x, 0, x-(a+w-r))
        dy = max(b+r-y, 0, y-(b+h-r))
        return dx*dx + dy*dy <= r*r

    def _zona(self, x, y):
        if self._dentro(x, y, self.PAD):
            return "pad"
        for nombre, (a, b, w, h, r) in self.TECLAS.items():
            if self._dentro(x, y, (a-4, b-3, w+8, h+13, r)):
                return nombre
        return None

    def _relieve(self):
        for k, (capa, icono, base) in self.capas.items():
            hundida = (k == self.pulsado and k == self.sobre) or k == self.destacado
            dy = (3 if k == "volver" else 5) if hundida else (-2 if k == self.sobre else 0)
            if self.desnivel[k] != dy:
                self.c.move(k, 0, dy - self.desnivel[k])
                self.desnivel[k] = dy
            self.c.itemconfigure(capa, image=self.fotos[base][int(hundida)])

    def _enfocar(self, zona):
        if self.sobre != zona:
            self.sobre = zona
            self.c.configure(cursor="hand2" if zona in self.TECLAS else "")
            self._relieve()

    def _pasar(self, e):
        self._enfocar(self._zona(e.x, e.y))

    def _salir(self, e):
        self._enfocar(None)
        self._anular("repetir")

    def _iluminar(self, tecla=None):
        self.destacado = tecla
        self._relieve()
        if tecla:
            self._luego("destello", 130, self._iluminar)

    def _accion(self, tecla, destello=False):
        if tecla == "volver":
            self.app.volver()
            return
        if not self.conexion or not self.conexion.enviar(tecla):
            return
        texto = "Silencio alternado" if tecla == "silencio" else self.NOMBRES[tecla]
        if tecla in ("arriba", "abajo"):
            self.paso = (self.paso + (-1 if tecla == "arriba" else 1)) % 5
            y = 24 + 6*self.paso
            self.c.coords(self.muesca, 718, y, 732, y)
            self.c.itemconfigure(self.muesca, state="normal")
            self._luego("muesca", 350, lambda: self.c.itemconfigure(self.muesca, state="hidden"))
        elif tecla in ("izquierdo", "derecho") and self.sobre == "pad" and self.anterior:
            color = "#7156de" if tecla == "izquierdo" else "#3486e6"
            self._onda(*self.anterior, color)
        self._aviso(texto)
        self._iluminar(tecla if destello else None)

    def _onda(self, x, y, color):
        self.c.delete("onda")
        def cuadro(i=0):
            self.c.delete("onda")
            if i >= 6:
                return
            radio = 6 + i*2
            self.c.create_oval(x-radio, y-radio, x+radio, y+radio, tags="onda",
                               outline=color, width=2 if i < 4 else 1)
            self._luego("onda", 34, lambda: cuadro(i+1))
        cuadro()

    def _mover(self, dx, dy):
        if self.conexion and (dx or dy):
            self.conexion.enviar(MOVER, dx, dy)

    def _repetir(self):
        if self.pulsado == self.sobre and self.pulsado in self.REPETIBLES:
            self._accion(self.pulsado)
            self._luego("repetir", 100 if self.pulsado in ("arriba", "abajo") else 145,
                        self._repetir)

    def _mantener(self):
        if self.pulsado == "pad" and not self.movido:
            self.largo = True
            self._accion("derecho", True)

    def _marca(self, x, y):
        if self._dentro(x, y, (165, 73, 470, 334, 35)):
            self.c.coords(self.toque, x-12, y-12, x+12, y+12)
            self.c.itemconfigure(self.toque, state="normal")
        else:
            self.c.itemconfigure(self.toque, state="hidden")

    def _presionar(self, e):
        self.c.focus_set()
        self.pulsado = self._zona(e.x, e.y)
        if self.pulsado != "volver" and not (self.conexion and self.conexion.activo.is_set()):
            self.pulsado = None
            return
        self._enfocar(self.pulsado)
        self._relieve()
        if self.pulsado == "pad":
            self.origen = self.anterior = (e.x, e.y)
            self.movido = self.largo = False
            self._marca(e.x, e.y)
            self._luego("mantener", 550, self._mantener)
        elif self.pulsado in self.REPETIBLES:
            self._accion(self.pulsado)
            self._luego("repetir", 380, self._repetir)

    def _arrastrar(self, e):
        if self.pulsado != "pad":
            anterior = self.sobre
            self._pasar(e)
            if (self.pulsado in self.REPETIBLES and anterior != self.sobre
                    and self.pulsado == self.sobre):
                self._luego("repetir", 380, self._repetir)
            if self.pulsado != self.sobre:
                self._anular("repetir")
            return
        self._marca(e.x, e.y)
        x, y = self.origen
        if not self.movido and (e.x-x)**2 + (e.y-y)**2 <= 16:
            return
        self.movido = True
        self._anular("mantener")
        ax, ay = self.anterior
        self._mover(e.x-ax, e.y-ay)
        self.anterior = (e.x, e.y)

    def _soltar(self, e):
        self._anular("mantener")
        self._anular("repetir")
        self.c.itemconfigure(self.toque, state="hidden")
        tecla, self.pulsado = self.pulsado, None
        self._pasar(e)
        self._relieve()
        if tecla is None or self.sobre != tecla:
            return
        if tecla == "pad":
            if not self.movido and not self.largo:
                self._accion("izquierdo", True)
        elif tecla not in self.REPETIBLES:
            self._accion(tecla)

    def _secundario(self, e):
        if self._zona(e.x, e.y) == "pad":
            self.anterior = (e.x, e.y)
            self._accion("derecho", True)

    def _rueda(self, e):
        delta = 1 if e.num == 4 else -1 if e.num == 5 else e.delta
        if delta:
            self._accion("arriba" if delta > 0 else "abajo", True)
        return "break"

    def _tecla(self, e):
        movimientos = {"Left": (-10, 0), "Right": (10, 0), "Up": (0, -10), "Down": (0, 10)}
        acciones = {"space": "izquierdo", "Return": "izquierdo", "Menu": "derecho",
                    "Prior": "arriba", "Next": "abajo", "minus": "bajar", "plus": "subir",
                    "KP_Add": "subir", "KP_Subtract": "bajar", "m": "silencio"}
        if e.keysym in movimientos and not (e.state & (8 | 0x20000)):
            self._mover(*movimientos[e.keysym])
        elif e.keysym in acciones:
            self._accion(acciones[e.keysym], True)
        else:
            return
        return "break"

    def _cancelar(self, evento=None):
        for tarea in tuple(self.tareas):
            if tarea != "estado_pad":
                self._anular(tarea)
        if self.conexion:
            self.conexion.descartar()
        self.c.delete("onda")
        self.c.itemconfigure(self.toque, state="hidden")
        self.c.itemconfigure(self.muesca, state="hidden")
        self.pulsado = self.sobre = self.destacado = None
        self.c.configure(cursor="")
        self._relieve()
        self._aviso()


class PanelTeclado(PanelConectado):
    """Teclado en pantalla. Solo transmite los botones pulsados en este panel."""

    FILAS = {
        "ABC": ("qwertyuiop", "asdfghjklñ", "⇧zxcvbnm⌫"),
        "#+=": ("@#€%&*+-=/", "áéíóúü¿?¡!", "⇧()[]{}:⌫"),
        "123": ("789÷", "456×", "123−", "0.⌫+"),
    }
    SUPERIOR = ("Esc", "bajar", "subir", "silencio", "ABC", "#+=", "123")
    INFERIOR = ("Ctrl", "⊞", "Alt", ",", "Espacio", ".", "←", "↑", "↓", "→", "↵")
    MODIFICADORES = {"Ctrl": CTRL, "Alt": ALT}
    REPETIBLES = ("⌫", "Espacio", "←", "↑", "↓", "→", "bajar", "subir")

    def __init__(self, app, fotos_mouse):
        super().__init__(app, "teclado", "Teclado")
        self.c = c = tk.Canvas(self, width=ANCHO, height=ALTO, bg="#dfe4ff",
                               bd=0, highlightthickness=0, takefocus=True)
        c.pack(fill="both", expand=True)
        self.fotos = fotos_mouse
        self.fondo = self._marco()
        self.base = c.create_image(0, 0, image=self.fondo, anchor="nw")
        self.halo = tk.PhotoImage(master=c, data=TECLADO_SOMBRA, format="png")
        self.materiales = {k: tk.PhotoImage(master=c, data=MANDO_PNG[k], format="png")
                           for k in ("violeta", "cielo")}
        self.materiales["perla"] = fotos_mouse["perla"][0]
        self.sombras, self.imagenes, self.botones = {}, {}, {}
        self.modo, self.mayus, self.mods = "ABC", False, 0
        self.pulsada = self.sobre = None
        c.create_text(82, 26, text="Teclado", anchor="w", fill="#414c92",
                      font=("Segoe UI", -18, "bold"))
        self.info = c.create_text(778, 26, anchor="e", text=self.estado_conexion,
                                  fill="#52629b", font=("Segoe UI", -13, "bold"))
        self._dibujar()
        for evento, metodo in (("<Motion>", self._pasar), ("<Leave>", self._salir),
                               ("<ButtonPress-1>", self._presionar),
                               ("<ButtonRelease-1>", self._soltar),
                               ("<FocusOut>", self._cancelar)):
            c.bind(evento, metodo)

    def _marco(self):
        """Conservar el bisel y la luz del mando, sin las huellas de sus controles."""
        original = tk.PhotoImage(master=self.c, data=MANDO_PNG["mando"], format="png")
        fondo = original.copy()
        # Las tres franjas libres de botones tienen el mismo patrón de 16 px.
        # Al rellenar por tramos se conserva la curvatura interior de las esquinas.
        for y, fin, izq, der, columna in (
                (73, 76, 56, 744, 560), (76, 83, 48, 752, 560),
                (83, 90, 42, 758, 560), (90, 154, 38, 769, 560),
                (154, 238, 38, 769, 256), (238, 399, 38, 769, 384),
                (399, 408, 40, 760, 384), (408, 413, 42, 758, 384),
                (413, 417, 46, 754, 384), (417, 422, 50, 750, 384),
                (422, 428, 56, 744, 384)):
            fase = izq % 16
            if fase:
                self.tk.call(str(fondo), "copy", str(original), "-to", izq, y,
                             "-from", columna+fase, y, columna+16, fin)
                izq += 16 - fase
            self.tk.call(str(fondo), "copy", str(original), "-to", izq, y, der, fin,
                         "-from", columna, y, columna+16, fin)
        return fondo

    def _sombra(self, ancho):
        if ancho not in self.sombras:
            # Doce píxeles de luz y sombra por lado, fuera de la superficie táctil.
            w = ancho + 24
            borde = min(w//2, 31)
            img = tk.PhotoImage(master=self.c, width=w, height=86)
            for a, b, origen, fin in ((0, borde, 0, borde), (borde, w-borde, 31, 32),
                                       (w-borde, w, 64-borde, 64)):
                if a < b:
                    self.tk.call(str(img), "copy", str(self.halo), "-from", origen, 0, fin, 86,
                                 "-to", a, 0, b, 86)
            self.sombras[ancho] = img
        return self.sombras[ancho]

    def _tapas(self, estilo, ancho):
        if estilo in ("volver", "silencio") or (estilo == "perla" and ancho == 88):
            return self.fotos[estilo]
        clave = (estilo, ancho)
        if clave not in self.imagenes:
            # Usar el canto original y la franja sin rótulo de L1, R1 o Volumen.
            # Reflejar la esquina conserva el radio también en Espacio y Enter.
            origen = self.materiales[estilo]
            borde = min(22, ancho//2)
            tapa = tk.PhotoImage(master=self.c, width=ancho, height=61)
            self.tk.call(str(tapa), "copy", str(origen), "-from", 0, 0, borde, 61)
            if ancho > 2*borde:
                self.tk.call(str(tapa), "copy", str(origen), "-from", borde, 0, borde+1, 61,
                             "-to", borde, 0, ancho-borde, 61)
            self.tk.call(str(tapa), "copy", str(origen), "-from", 0, 0, borde, 61,
                         "-to", ancho-borde, 0, "-subsample", -1, 1)
            hundida = tk.PhotoImage(master=self.c, width=ancho, height=56)
            self.tk.call(str(hundida), "copy", str(tapa), "-from", 0, 0, ancho, 56)
            self.imagenes[clave] = (tapa, hundida)
        return self.imagenes[clave]

    def _estilo(self, tecla):
        if tecla in ("volver", "silencio"):
            return tecla
        if (tecla == "↵" or (tecla == "⇧" and self.mayus)
                or self.mods & self.MODIFICADORES.get(tecla, 0)
                or (self.modo == "123" and tecla in ("÷", "×", "−", "+"))):
            return "cielo"
        if tecla in (self.modo, "⇧", "⌫", "⊞"):
            return "violeta"
        return "perla"

    def _rotulo(self, tecla):
        if tecla == "ABC":
            return "abc" if self.modo == "ABC" and self.mayus else "ABC"
        return tecla.upper() if self.mayus and len(tecla) == 1 else tecla

    def _leyenda(self, tecla, estilo, x, y, tags):
        c = self.c
        if tecla in ("volver", "bajar", "subir", "silencio"):
            c.create_image(x, y, image=self.fotos["ico_"+tecla], tags=tags)
            return
        color = {"violeta": "#5539b6", "cielo": "#2666bc"}.get(estilo)
        tinta = "#ffffff" if color else "#36467f"
        if not color and (tecla in self.FILAS or tecla in ("Esc", "Ctrl", "Alt")):
            tinta = "#5442bd"
        # Relieve de las leyendas. Los iconos no dependen de la fuente instalada.
        for dy, tono in ((1, color or "#ffffff"), (0, tinta)):
            cy = y + dy
            if tecla == "⊞":
                for a in (-10, 1):
                    for b in (-10, 1):
                        c.create_rectangle(x+a, cy+b, x+a+9, cy+b+9,
                                           fill=tono, outline="", tags=tags)
            elif tecla == "↵":
                c.create_line(x+12, cy-8, x+12, cy+3, x-13, cy+3, width=3,
                              fill=tono, capstyle="round", joinstyle="round", arrow="last",
                              arrowshape=(9, 10, 5), tags=tags)
            elif tecla == "⌫":
                c.create_polygon(x-14, cy, x-6, cy-9, x+13, cy-9, x+13, cy+9, x-6, cy+9,
                                 fill="", outline=tono, width=2, joinstyle="round", tags=tags)
                for d in (-4, 4):
                    c.create_line(x-2, cy+d, x+6, cy-d, width=2, fill=tono,
                                  capstyle="round", tags=tags)
            elif tecla == "⇧":
                c.create_polygon(x, cy-11, x+11, cy, x+5, cy, x+5, cy+9, x-5, cy+9,
                                 x-5, cy, x-11, cy, fill="", outline=tono, width=2,
                                 joinstyle="round", tags=tags)
            elif tecla in ("←", "↑", "↓", "→"):
                dx, dy_flecha = {"←": (-9, 0), "↑": (0, -9), "↓": (0, 9), "→": (9, 0)}[tecla]
                c.create_line(x-dx, cy-dy_flecha, x+dx, cy+dy_flecha, width=2,
                              arrow="last", arrowshape=(7, 8, 4), fill=tono,
                              capstyle="round", tags=tags)
            else:
                tam = 16 if len(tecla) > 1 else 20
                c.create_text(x, cy, text=self._rotulo(tecla), fill=tono,
                              font=("Segoe UI", -tam, "bold"), tags=tags)

    def _boton(self, tecla, x, y, paso, ancho):
        grupo = "frente" + str(len(self.botones))
        tags = ("teclas", grupo)
        estilo = self._estilo(tecla)
        fotos = self._tapas(estilo, ancho)
        izq = x + (paso-ancho)//2
        if tecla != "volver":
            self.c.create_image(izq-12, y-12, anchor="nw", image=self._sombra(ancho),
                                tags=("teclas", "sombras"))
        fondo = self.c.create_image(izq, y, anchor="nw", image=fotos[0], tags=tags)
        self._leyenda(tecla, estilo, izq+ancho//2, y+(17 if tecla == "volver" else 27), tags)
        caja = (x, y-3, x+paso, y+(41 if tecla == "volver" else 65))
        self.botones[tecla] = (caja, fondo, fotos, grupo)

    def _dibujar(self):
        self.c.delete("teclas")
        self.botones.clear()
        self.sobre = None
        self.c.configure(cursor="")
        self._boton("volver", 22, 9, 48, 48)
        x = 30
        for tecla, paso in zip(self.SUPERIOR, (105, 106, 106, 106, 106, 106, 105)):
            self._boton(tecla, x, 74, paso, 88)
            x += paso
        filas = list(self.FILAS[self.modo])
        if self.modo != "123":
            filas.append(self.INFERIOR)
        for i, fila in enumerate(filas):
            if self.modo == "123":
                pasos = (106,)*4
            elif i == 3:
                pasos = (61, 61, 61, 46, 150, 46, 54, 54, 54, 54, 99)
            elif i == 2:
                pasos = (111,) + (74,)*7 + (111,)
            else:
                pasos = (74,)*10
            x = (ANCHO - sum(pasos))//2
            for tecla, paso in zip(fila, pasos):
                ancho = 88 if self.modo == "123" else paso-8
                self._boton(tecla, x, 145 + 71*i, paso, ancho)
                x += paso
        self.c.tag_raise("sombras", self.base)

    def _zona(self, evento):
        for tecla, (caja, _, _, _) in self.botones.items():
            x, y, derecha, abajo = caja
            if x <= evento.x < derecha and y <= evento.y < abajo:
                return tecla
        return None

    def _enfocar(self, tecla):
        if tecla != self.sobre:
            if self.sobre:
                self.c.move(self.botones[self.sobre][3], 0, 2)
            self.sobre = tecla
            if tecla:
                self.c.move(self.botones[tecla][3], 0, -2)
            self.c.configure(cursor="hand2" if tecla else "")

    def _pasar(self, evento):
        tecla = self._zona(evento)
        if self.pulsada and self.pulsada != tecla:
            self._levantar()
        self._enfocar(tecla)

    def _salir(self, evento):
        self._levantar()
        self._enfocar(None)

    def _relieve(self, hundida):
        tecla = self.pulsada
        _, fondo, fotos, grupo = self.botones[tecla]
        self.c.itemconfigure(fondo, image=fotos[int(hundida)])
        # Compensar los dos píxeles de elevación cuando el cursor está encima.
        paso = (3 if tecla == "volver" else 5) + 2
        self.c.move(grupo, 0, paso if hundida else -paso)

    def _levantar(self):
        self._anular("repetir")
        if self.pulsada:
            self._relieve(False)
            self.pulsada = None

    def _presionar(self, evento):
        self.c.focus_set()
        self._levantar()
        self.pulsada = self._zona(evento)
        self._enfocar(self.pulsada)
        if self.pulsada:
            self._relieve(True)
            if self.pulsada in self.REPETIBLES and not self.mods:
                if self._enviar(self.pulsada):
                    self._luego("repetir", 420, self._repetir)

    def _repetir(self):
        if self.pulsada in self.REPETIBLES and self._enviar(self.pulsada):
            self._luego("repetir", 145 if self.pulsada in ("bajar", "subir") else 85,
                        self._repetir)

    def _soltar(self, evento):
        tecla = self.pulsada
        self._levantar()
        if not tecla or tecla != self._zona(evento):
            return
        if tecla == "volver":
            self.app.volver()
            return
        if tecla in self.FILAS:
            if tecla == self.modo == "ABC":
                self.mayus = not self.mayus
            self.modo = tecla
        elif tecla == "⇧":
            self.mayus = not self.mayus
        elif tecla in self.MODIFICADORES:
            self.mods ^= self.MODIFICADORES[tecla]
        else:
            if tecla in self.REPETIBLES and not self.mods:
                return  # Ya se envió al presionar.
            self._enviar(tecla)
            if not self.mods:
                return
            self.mods = 0
        self._dibujar()

    def _enviar(self, tecla):
        if tecla in ("bajar", "silencio", "subir"):
            accion = tecla
        else:
            nombre = {"×": "*", "÷": "/", "−": "-"}.get(tecla, self._rotulo(tecla))
            accion = TRAMA_TECLA.pack(PULSAR, self.mods, TECLAS_PANEL.index(nombre))
        if not self.conexion or not self.conexion.enviar(accion):
            self._aviso()
            return False
        return True

    def _cancelar(self, evento=None):
        self._salir(evento)
        if self.mods:
            self.mods = 0
            self._dibujar()


RUTA_PERFILES = DIRECTORIO / "mando_perfiles.json"
DIRECCIONES = ("arriba", "izquierda", "abajo", "derecha")
ASIGNACION = dict(zip(
    tuple("stick_l_"+d for d in DIRECCIONES) + tuple("stick_r_"+d for d in DIRECCIONES)
    + DIRECCIONES + ("A", "B", "X", "Y", "L1", "L2", "L3", "R1", "R2", "R3", "start", "select"),
    TECLAS_JUEGO))
BITS_JUEGO = {tecla: 1 << i for i, tecla in enumerate(TECLAS_JUEGO)}
BITS_JUEGO["Sin tecla"] = 0
BASE_JUEGO = "Predeterminado"


def perfil_base():
    return {"zona_muerta": 18, "teclas": ASIGNACION.copy()}


class PerfilesMando:
    def __init__(self):
        self.nombre = BASE_JUEGO
        self.datos = {BASE_JUEGO: perfil_base()}
        self.aviso = ""
        self.recuperar = False
        try:
            contenido = json.loads(RUTA_PERFILES.read_text(encoding="utf-8"))
            perfiles = contenido["perfiles"]
            if not isinstance(perfiles, dict) or BASE_JUEGO not in perfiles:
                raise ValueError
            for nombre, perfil in perfiles.items():
                if not nombre.strip() or len(nombre) > 32:
                    raise ValueError
                zona, teclas = perfil["zona_muerta"], perfil["teclas"]
                if type(zona) is not int or not 0 <= zona <= 60:
                    raise ValueError
                if (not isinstance(teclas, dict) or teclas.keys() != ASIGNACION.keys()
                        or any(t not in BITS_JUEGO for t in teclas.values())):
                    raise ValueError
            activo = contenido["activo"]
            if activo not in perfiles:
                raise ValueError
            self.datos, self.nombre = perfiles, activo
        except FileNotFoundError:
            try:
                self.guardar(self.nombre, self.datos)
            except OSError:
                self.aviso = "No se puede guardar en esta carpeta."
        except (ValueError, TypeError, KeyError, OSError, RecursionError):
            self.aviso = "Archivo ilegible. Al guardar se conservará una copia."
            self.recuperar = True

    @property
    def perfil(self):
        return self.datos[self.nombre]

    def guardar(self, nombre, perfiles):
        contenido = json.dumps({"activo": nombre, "perfiles": perfiles},
                               ensure_ascii=False, indent=2)
        temporal = None
        try:
            if self.recuperar and RUTA_PERFILES.exists():
                copia = RUTA_PERFILES.with_suffix("."+secrets.token_hex(4)+".bak")
                copia.write_bytes(RUTA_PERFILES.read_bytes())
            with NamedTemporaryFile("w", dir=DIRECTORIO, encoding="utf-8", delete=False) as f:
                temporal = Path(f.name)
                f.write(contenido+"\n")
            temporal.replace(RUTA_PERFILES)
        finally:
            if temporal:
                temporal.unlink(missing_ok=True)
        self.nombre, self.datos = nombre, perfiles
        self.aviso, self.recuperar = "", False


class EditorMando(Panel):
    """Editor local. El perfil se activa únicamente al guardar."""
    def __init__(self, app, perfiles):
        super().__init__(app, "perfiles", "Perfiles del mando")
        self.perfiles = perfiles
        self.volver.place_forget()
        fondo, papel, tinta = "#e5eaff", "#f8f9ff", "#414c92"
        self.configure(bg=fondo)
        self.nombre = tk.StringVar(self)
        self.mensaje = tk.StringVar(self)
        self.zona = tk.IntVar(self)
        self.campos = {}
        self.borradores = {}

        def boton(texto, x, y, ancho, funcion, principal=False):
            b = tk.Button(self, text=texto, command=funcion, relief="flat", bd=0,
                          bg="#674ae2" if principal else papel, fg="white" if principal else tinta,
                          activebackground="#cfdbff", activeforeground=tinta, cursor="hand2",
                          font=("Segoe UI", -13, "bold"), highlightthickness=0)
            b.place(x=x, y=y, width=ancho, height=34)
            return b

        boton("←  Volver", 17, 13, 86, app.volver)
        tk.Label(self, text="Perfiles", fg=tinta, bg=fondo, font=("Segoe UI", -19, "bold")).place(x=117, y=16)
        self.lista = ttk.Combobox(self, textvariable=self.nombre, state="readonly",
                                  font=("Segoe UI", -14))
        self.lista.place(x=204, y=14, width=268, height=32)
        self.lista.bind("<<ComboboxSelected>>", self._elegir)
        boton("+ Nuevo", 486, 13, 90, self._nuevo)
        boton("Restablecer", 584, 13, 108, lambda: self._poner(perfil_base()))
        self.borrar = boton("Eliminar", 700, 13, 83, self._eliminar)

        bloques = (
            ("Palanca izquierda", tuple("stick_l_"+d for d in DIRECCIONES)+("L1", "L2")),
            ("Palanca derecha", tuple("stick_r_"+d for d in DIRECCIONES)+("R1", "R2")),
            ("Cruceta", DIRECCIONES+("L3", "R3")),
            ("Acciones", ("A", "B", "X", "Y", "start", "select")))
        opciones = sorted(t for t in TECLAS_JUEGO if len(t)==1)
        opciones += [t for t in TECLAS_JUEGO if len(t)>1] + ["Sin tecla"]
        for col, (titulo, grupo) in enumerate(bloques):
            marco = tk.Frame(self, bg=papel, highlightbackground="#c9d2f8", highlightthickness=1)
            marco.place(x=17+194*col, y=62, width=184, height=302)
            tk.Label(marco, text=titulo, bg=papel, fg=tinta, font=("Segoe UI", -15, "bold")).place(x=9, y=10)
            for fila, clave in enumerate(grupo):
                y = 44+fila*42
                texto = clave.split("_")[-1].capitalize()
                tk.Label(marco, text=texto, bg=papel, fg="#414d7e",
                         font=("Segoe UI", -13, "bold")).place(x=8, y=y+4)
                campo = ttk.Combobox(marco, state="readonly", values=opciones, height=9,
                                     font=("Segoe UI", -13))
                campo.place(x=79, y=y, width=94, height=29)
                self.campos[clave] = campo
        tk.Label(self, text="Zona muerta (%)", bg=fondo, fg=tinta,
                 font=("Segoe UI", -13, "bold")).place(x=17, y=388)
        tk.Scale(self, variable=self.zona, from_=0, to=60, orient="horizontal", bg=fondo,
                 fg=tinta, troughcolor="#cad3ff", bd=0, highlightthickness=0,
                 sliderlength=18, length=140, font=("Segoe UI", -12)).place(x=134, y=376)
        tk.Label(self, textvariable=self.mensaje, bg=fondo, fg=tinta, anchor="w",
                 wraplength=302, justify="left", font=("Segoe UI", -12)).place(
                     x=291, y=376, width=305, height=55)
        boton("Guardar y usar", 603, 386, 180, self._guardar, True)

    def _poner(self, perfil):
        for k, campo in self.campos.items():
            campo.set(perfil["teclas"][k])
        self.zona.set(perfil["zona_muerta"])

    def _capturar(self):
        self.borradores[self.actual] = {"zona_muerta": self.zona.get(),
                                       "teclas": {k: c.get() for k, c in self.campos.items()}}

    def _cargar(self, nombre):
        self.lista.configure(values=tuple(self.borradores))
        self.actual = nombre
        self.nombre.set(nombre)
        self._poner(self.borradores[nombre])
        self.borrar.configure(state="disabled" if nombre == BASE_JUEGO else "normal")
        self.mensaje.set(self.perfiles.aviso or "Guarda para aplicar los cambios. Volver los descarta.")

    def _elegir(self, evento):
        self._capturar()
        self._cargar(self.nombre.get())

    def _nuevo(self):
        nombre = simpledialog.askstring("Nuevo perfil", "Nombre del juego", parent=self)
        if nombre is None:
            return
        nombre = nombre.strip()
        if not nombre or len(nombre) > 32 or nombre.casefold() in {n.casefold() for n in self.borradores}:
            self.mensaje.set("Usa un nombre distinto de 1 a 32 caracteres.")
            return
        self._capturar()
        self.borradores[nombre] = self.borradores[self.actual]
        self._cargar(nombre)

    def _eliminar(self):
        if self.actual != BASE_JUEGO:
            del self.borradores[self.actual]
            self._cargar(BASE_JUEGO)
            self.mensaje.set("Perfil quitado. Guarda para confirmar.")

    def _guardar(self):
        self._capturar()
        try:
            self.perfiles.guardar(self.actual, self.borradores)
        except (OSError, ValueError):
            self.mensaje.set("No se pudo guardar. Revisa los permisos de la carpeta.")
            return
        self.app.volver()

    def mostrar(self):
        self.borradores = self.perfiles.datos.copy()
        self._cargar(self.perfiles.nombre)
        super().mostrar()
        self.lista.focus_set()



class ToquesWindows:
    """Recoge contactos solo en el lienzo del mando, en su hilo de interfaz."""
    def __init__(self, canvas):
        import ctypes as ct
        from ctypes import wintypes as wt
        class Contacto(ct.Structure):
            _fields_ = [("x", wt.LONG), ("y", wt.LONG), ("origen", wt.HANDLE),
                        ("numero", wt.DWORD), ("flags", wt.DWORD), ("mask", wt.DWORD),
                        ("tiempo", wt.DWORD), ("extra", ct.c_size_t),
                        ("ancho", wt.DWORD), ("alto", wt.DWORD)]
        def funcion(lib, nombre, tipo, *args):
            f = getattr(lib, nombre)
            f.restype, f.argtypes = tipo, args
            return f
        puntero, entero = ct.c_size_t, ct.c_ssize_t
        firma = ct.WINFUNCTYPE(entero, wt.HWND, wt.UINT, puntero, entero, puntero, puntero)
        user, controles = ct.WinDLL("user32"), ct.WinDLL("comctl32")
        registrar = funcion(user, "RegisterTouchWindow", wt.BOOL, wt.HWND, wt.ULONG)
        leer = funcion(user, "GetTouchInputInfo", wt.BOOL, wt.HANDLE, wt.UINT,
                       ct.POINTER(Contacto), ct.c_int)
        cerrar = funcion(user, "CloseTouchInputHandle", wt.BOOL, wt.HANDLE)
        convertir = funcion(user, "PhysicalToLogicalPointForPerMonitorDPI", wt.BOOL,
                            wt.HWND, ct.POINTER(wt.POINT))
        local = funcion(user, "ScreenToClient", wt.BOOL, wt.HWND, ct.POINTER(wt.POINT))
        extra = funcion(user, "GetMessageExtraInfo", entero)
        instalar = funcion(controles, "SetWindowSubclass", wt.BOOL, wt.HWND, firma, puntero, puntero)
        quitar = funcion(controles, "RemoveWindowSubclass", wt.BOOL, wt.HWND, firma, puntero)
        siguiente = funcion(controles, "DefSubclassProc", entero, wt.HWND, wt.UINT, puntero, entero)
        self.cola = deque()
        self.hwnd = canvas.winfo_id()

        @firma
        def recibir(hwnd, msg, wp, lp, ident, datos):
            if msg == 0x0240:  # WM_TOUCH
                try:
                    n = wp & 0xffff
                    if 0 < n <= 100:
                        eventos = (Contacto*n)()
                        if leer(lp, n, eventos, ct.sizeof(Contacto)):
                            for e in eventos:
                                punto = wt.POINT(round(e.x/100), round(e.y/100))
                                convertir(hwnd, ct.byref(punto))
                                if local(hwnd, ct.byref(punto)):
                                    numero = (e.origen, e.numero)
                                    self.cola.append((numero, e.flags, punto.x, punto.y))
                        else:
                            self.cola.append(None)
                except Exception:
                    self.cola.append(None)
                finally:
                    cerrar(lp)
                return 0
            if msg in (0x0200, 0x0201, 0x0202, 0x0203) and extra() & 0xffffff80 == 0xff515700:
                return 0  # Windows puede duplicar el contacto principal como clic.
            if msg == 0x0082:  # WM_NCDESTROY
                quitar(hwnd, recibir, ident)
            return siguiente(hwnd, msg, wp, lp)

        self.callback = recibir
        if not instalar(self.hwnd, recibir, 1, 0):
            raise OSError("No se pudo conectar el lienzo táctil")
        if not registrar(self.hwnd, 1):
            quitar(self.hwnd, recibir, 1)
            raise OSError("Pantalla táctil no disponible")



class PanelGamepad(Panel):
    """Mando táctil con perfiles locales y estados binarios firmados."""

    # Posición en el panel, nombre de la lámina, fila, ancho, alto total y recorrido.
    TECLAS = {
        "L1":        (45, 82, "violeta", 0, 78, 61, 5),
        "L2":        (137, 82, "violeta", 61, 78, 61, 5),
        "R1":        (585, 82, "cielo", 0, 78, 61, 5),
        "R2":        (677, 82, "cielo", 61, 78, 61, 5),
        "select":    (312, 181, "perla", 86, 74, 42, 4),
        "start":     (414, 181, "perla", 128, 74, 42, 4),
        "L3":        (46, 369, "perla", 0, 66, 43, 4),
        "R3":        (688, 369, "perla", 43, 66, 43, 4),
        "arriba":    (107, 161, "cruceta", 0, 56, 90, 4),
        "izquierda": (47, 221, "cruceta", 90, 84, 62, 4),
        "derecha":   (139, 221, "cruceta", 152, 84, 62, 4),
        "abajo":     (107, 253, "cruceta", 214, 56, 90, 4),
        "Y":         (632, 157, "color", 0, 66, 73, 5),
        "X":         (571, 218, "cielo", 122, 66, 73, 5),
        "B":         (693, 218, "color", 73, 66, 73, 5),
        "A":         (632, 279, "color", 146, 66, 73, 5),
    }
    CRUCETA = ("arriba", "izquierda", "derecha", "abajo")
    PALANCAS = {"stick_l": (291, 331, "violeta", 122), "stick_r": (509, 331, "cielo", 195)}

    def __init__(self, app, fotos_mouse):
        super().__init__(app, "gamepad", "Mando")
        self.configure(bg="#dfe4ff")
        self.c = c = tk.Canvas(self, width=ANCHO, height=ALTO, bg="#dfe4ff",
                               highlightthickness=0, bd=0, takefocus=True)
        self.perfiles = PerfilesMando()
        self.fotos_mouse = fotos_mouse
        self.botones, self.palancas, self.retorno = {}, {}, {}
        self.alturas, self.contactos, self.escaladas = {}, {}, {}
        self.fondo = self.sobre = self.tactil = None
        self.conexion = self.pulso = self.redibujo = None
        self.repetir = {}
        self.lectura = None
        self.enviada = self.ultima = 0
        self.completa = False
        self.escala, self.razon = 1, (1, 1)
        self.estado = "Sin enlace · F5 para actualizar"
        self.ultimo_ms = None
        c.bind("<Motion>", self._pasar)
        c.bind("<Leave>", lambda e: self._relieve(None))
        c.bind("<ButtonPress-1>", lambda e: self._evento("raton", 2, e.x, e.y))
        c.bind("<B1-Motion>", lambda e: self._evento("raton", 1, e.x, e.y))
        c.bind("<ButtonRelease-1>", lambda e: self._evento("raton", 4, e.x, e.y))
        c.bind("<FocusOut>", self._cancelar)
        self.bind("<Configure>", self._ajustar)
        app.ventana.bind("<F11>", self._ampliar, add=True)

    def _ampliar(self, evento=None):
        if self.app.actual == "gamepad":
            self._pantalla(not self.completa)
            return "break"

    def _pantalla(self, activa):
        self._cancelar()
        self.completa = activa
        w = self.app.ventana
        if activa:
            self.geometria = w.geometry()
            w.resizable(True, True)
        w.attributes("-fullscreen", activa)
        if not activa:
            w.resizable(False, False)
            w.geometry(self.geometria)
        self._ajustar()

    def _ajustar(self, evento=None):
        if self.redibujo is not None:
            self.after_cancel(self.redibujo)
        self.redibujo = self.after(65, self._dimensionar)

    def _dimensionar(self):
        self.redibujo = None
        if self.app.actual != "gamepad":
            return
        n = max(1, int(8 * min(self.winfo_width()/ANCHO, self.winfo_height()/ALTO))) if self.completa else 8
        if n/8 != self.escala or self.icono_completo != self.completa:
            self._cancelar()
            from math import gcd
            self.escala = n/8
            self.razon = n//gcd(n, 8), 8//gcd(n, 8)
            self._dibujar()

    def _escalar(self, img):
        """Escala por bandas para evitar una imagen intermedia de pantalla completa."""
        if self.escala == 1:
            return img
        if str(img) in self.escaladas:
            return self.escaladas[str(img)]
        p, q = self.razon
        w, h = img.width(), img.height()
        salida = tk.PhotoImage(master=self.c, width=(w*p+q-1)//q, height=(h*p+q-1)//q)
        if q == 1:
            self.tk.call(str(salida), "copy", str(img), "-zoom", p, p)
        else:
            alto = q*max(1, 700000//(w*p*p*q))
            banda = tk.PhotoImage(master=self.c, width=w*p, height=min(alto,h)*p)
            for y in range(0, h, alto):
                fin = min(y+alto, h)
                self.tk.call(str(banda), "copy", str(img), "-from", 0, y, w, fin,
                             "-zoom", p, p, "-compositingrule", "set")
                self.tk.call(str(salida), "copy", str(banda), "-from", 0, 0, w*p, (fin-y)*p,
                             "-to", 0, y*p//q, "-subsample", q, q)
        self.escaladas[str(img)] = salida
        return salida

    def _cabecera(self):
        c = self.c
        fotos = []
        for original in self.fotos_mouse["volver"]:
            tapa = tk.PhotoImage(master=c, width=202, height=original.height())
            for inicio, fin, x in ((0, 23, 0), (23, 25, 23), (25, 48, 179)):
                self.tk.call(str(tapa), "copy", str(original), "-from", inicio, 0, fin,
                             original.height(), "-to", x, 0, "-zoom", 78 if x==23 else 1, 1)
            fotos.append(tapa)
        self._boton("perfiles", 172, 9, fotos, 3)
        self.rotulo = c.create_text(265, 26, fill="#4b51a3", font=("Segoe UI", -13, "bold"),
                                    tags=("perfiles",))
        c.create_line(348, 24, 353, 29, 358, 24, width=2, fill="#4b51a3", tags=("perfiles",))
        self._boton("completa", 730, 9, self.fotos_mouse["volver"], 3)
        for dx in (-1, 1):
            for dy in (-1, 1):
                a, b = (3, 9) if self.completa else (9, 3)
                c.create_line(754+b*dx, 26+a*dy, 754+a*dx, 26+a*dy,
                              754+a*dx, 26+b*dy, width=2, capstyle="round",
                              fill="#4b51a3", tags=("completa",))
        self.info = c.create_text(710, 28, anchor="e", fill="#52629b",
                                  font=("Segoe UI", -13, "bold"))
        self._rotular()

    def _rotular(self):
        n = self.perfiles.nombre
        self.c.itemconfigure(self.rotulo, text="Perfiles · "+(n if len(n)<=14 else n[:13]+"…"))
        while len(n) > 4 and self.c.bbox(self.rotulo)[2]-self.c.bbox(self.rotulo)[0] > 155*self.escala:
            n = n[:min(13, len(n)-1)]
            self.c.itemconfigure(self.rotulo, text="Perfiles · "+n+"…")
        self.estado_enlace(self.estado)

    def _dibujar(self):
        self.c.delete("all")
        self.botones.clear()
        self.alturas.clear()
        self.palancas.clear()
        self.escaladas.clear()
        self.icono_completo = self.completa
        self.c.place(relx=.5, rely=.5, anchor="center",
                     width=round(ANCHO*self.escala), height=round(ALTO*self.escala))
        c = self.c
        laminas = {k: tk.PhotoImage(master=c, data=png, format="png")
                   for k, png in MANDO_PNG.items()}
        self.fondo = laminas.pop("mando")
        c.create_image(0, 0, image=self._escalar(self.fondo), anchor="nw")
        c.create_text(83, 27, text="Mando", anchor="w", fill="#414c92",
                      font=("Segoe UI", -18, "bold"))
        self._cabecera()
        for x, texto in ((349, "SELECT"), (451, "START")):
            c.create_text(x, 237, text=texto, fill="#5261a0", font=("Segoe UI", -12, "bold"))

        def recorte(lamina, fila, w, h):
            img = tk.PhotoImage(master=c, width=w, height=h)
            c.tk.call(str(img), "copy", str(laminas[lamina]), "-from", 0, fila, w, fila+h)
            return img

        for nombre, (x, y, lamina, fila, w, h, recorrido) in self.TECLAS.items():
            imagenes = (recorte(lamina, fila, w, h), recorte(lamina, fila, w, h-recorrido))
            self._boton(nombre, x, y, imagenes, recorrido)

        # Regreso, altavoces y silencio usan las mismas imágenes que el panel táctil.
        for nombre, base, x, y in (("volver", "volver", 22, 9), ("bajar", "perla", 252, 82),
                                    ("subir", "perla", 356, 82), ("silencio", "silencio", 460, 82)):
            normales = self.fotos_mouse[base]
            self._boton(nombre, x, y, normales, normales[0].height()-normales[1].height())
            c.create_image(x+normales[0].width()//2, y+(17 if nombre == "volver" else 27),
                           image=self._escalar(self.fotos_mouse["ico_"+nombre]), tags=(nombre,))

        for nombre, (x, y, lamina, fila) in self.PALANCAS.items():
            img = recorte(lamina, fila, 136, 136)
            self.palancas[nombre] = (c.create_image(x, y, image=self._escalar(img)), img)

        if self.escala != 1:
            c.scale("all", 0, 0, self.escala, self.escala)
            for item in c.find_all():
                if c.type(item) == "text":
                    fuente = self.tk.splitlist(c.itemcget(item, "font"))
                    c.itemconfigure(item, font=(fuente[0], round(int(fuente[1])*self.escala), *fuente[2:]))
                elif c.type(item) == "line":
                    c.itemconfigure(item, width=2*self.escala)

    def _boton(self, nombre, x, y, imagenes, recorrido):
        tapa = self.c.create_image(x, y, image=self._escalar(imagenes[0]), anchor="nw", tags=(nombre,))
        self.botones[nombre] = (x, y, tapa, imagenes, recorrido)
        self.alturas[nombre] = 0

    def _zona(self, x, y):
        for nombre, (cx, cy, *_) in self.PALANCAS.items():
            if (x-cx)**2 + (y-cy)**2 <= 78**2:
                return nombre
        # Las cuatro puntas comparten el centro para deslizar el dedo en la cruz.
        dx, dy = x-135, y-249
        if min(abs(dx), abs(dy)) <= 29 and max(abs(dx), abs(dy)) <= 90:
            if max(abs(dx), abs(dy)) < 4:
                return None
            if abs(dx) > abs(dy):
                return "derecha" if dx > 0 else "izquierda"
            return "abajo" if dy > 0 else "arriba"
        for nombre, (a, b, _, imagenes, recorrido) in self.botones.items():
            if nombre in self.CRUCETA:
                continue
            img = imagenes[0]
            if (a <= x < a+img.width() and b <= y < b+img.height()
                    and not img.transparency_get(x-a, y-b)):
                return nombre
        return None

    def _relieve(self, zona):
        self.sobre = zona
        self.c.configure(cursor="fleur" if zona in self.PALANCAS else "hand2" if zona else "")
        pulsadas = set()
        for origen, salidas in self.contactos.values():
            pulsadas.update(salidas)
        for nombre, (_, _, tapa, imagenes, recorrido) in self.botones.items():
            pulsado = nombre in pulsadas
            dy = recorrido if pulsado else (-2 if zona == nombre and not self.contactos else 0)
            if self.alturas[nombre] != dy:
                self.c.move(nombre, 0, self.escala*(dy-self.alturas[nombre]))
                self.c.itemconfigure(tapa, image=self._escalar(imagenes[int(pulsado)]))
                self.alturas[nombre] = dy

    def _pasar(self, e):
        zona = self._zona(int(e.x/self.escala), int(e.y/self.escala))
        if zona != self.sobre:
            self._relieve(zona)

    def _vector(self, nombre, x, y):
        if nombre in self.PALANCAS:
            cx, cy, *_ = self.PALANCAS[nombre]
            dx, dy = x-cx, y-cy
            distancia = (dx*dx+dy*dy)**.5
            factor = 23/max(23, distancia)
            s = self.escala
            self.c.coords(self.palancas[nombre][0], (cx+factor*dx)*s, (cy+factor*dy)*s)
            if distancia <= self.perfiles.perfil["zona_muerta"]*.78:
                return ()
            prefijo = nombre+"_"
        else:
            dx, dy = x-135, y-249
            if not 9 <= (dx*dx+dy*dy)**.5 <= 99:
                return ()
            prefijo = ""
        # Ocho sectores de 45 grados, con dos salidas por diagonal.
        direccion = []
        if abs(dx) >= .414214*abs(dy):
            direccion.append(prefijo+("derecha" if dx>0 else "izquierda"))
        if abs(dy) >= .414214*abs(dx):
            direccion.append(prefijo+("abajo" if dy>0 else "arriba"))
        return tuple(direccion)

    def _evento(self, dedo, flags, px, py):
        if self.app.actual != "gamepad" or not self.fondo:
            return
        x, y = int(px/self.escala), int(py/self.escala)
        destino = self._zona(x, y)
        if flags & 2:
            if not destino or dedo in self.contactos:
                return
            if destino in self.PALANCAS and any(p[0] == destino for p in self.contactos.values()):
                return
            self.c.focus_set()
            self._detener_retorno(destino)
            self.contactos[dedo] = (destino, ())
            if destino in ("subir", "bajar", "silencio") and self.conexion:
                self.conexion.enviar(destino)
                if destino != "silencio":
                    self.repetir[dedo] = monotonic()+.38
        if dedo not in self.contactos:
            return
        origen, anterior = self.contactos[dedo]
        if flags & 4:
            del self.contactos[dedo]
            self.repetir.pop(dedo, None)
            if origen in self.PALANCAS:
                self._centrar(origen)
            self._transmitir()
            self._relieve(destino if dedo == "raton" else None)
            if origen == destino:
                if origen == "volver":
                    self.app.volver()
                elif origen == "perfiles":
                    self.app.abrir("perfiles")
                elif origen == "completa":
                    self._ampliar()
            return
        if origen in self.PALANCAS or origen in self.CRUCETA:
            salidas = self._vector(origen, x, y)
        else:
            salidas = (origen,) if origen == destino else ()
        self.contactos[dedo] = (origen, salidas)
        if salidas != anterior or flags & 2:
            self._relieve(origen if origen in self.PALANCAS else destino)
            self._transmitir()

    def _leer_toques(self):
        self.lectura = None
        if not self.tactil or self.app.actual != "gamepad":
            return
        while self.tactil.cola:
            e = self.tactil.cola.popleft()
            if e is None:
                self._cancelar()
            elif e[1] & 128:
                if e[0] in self.contactos:
                    self._evento(e[0], 4, -100, -100)
            else:
                self._evento(*e)
            if self.app.actual != "gamepad":
                return
        self.lectura = self.after(8, self._leer_toques)

    def estado_enlace(self, texto):
        self.estado = texto
        if self.fondo is not None:
            conectada = self.conexion and self.conexion.activo.is_set()
            self.c.itemconfigure(self.info, text=texto, fill="#136957" if conectada else "#52629b")

    def conectar_pad(self, canal, orden):
        if self.conexion:
            return
        self.estado_enlace("Conectando…")
        self.conexion = CanalPad(canal, orden, mando=True)
        self.conexion.start()
        self._leer_red()

    def _transmitir(self):
        canal = self.conexion
        if not canal or not canal.activo.is_set():
            return
        teclas = self.perfiles.perfil["teclas"]
        mascara = 0
        for _, controles in self.contactos.values():
            for control in controles:
                if control in teclas:
                    mascara |= BITS_JUEGO[teclas[control]]
        ahora = monotonic()
        if mascara != self.enviada or (mascara and ahora-self.ultima >= .15):
            trama = TRAMA_MANDO.pack(ESTADO_MANDO, mascara.to_bytes(3, "big"))
            if canal.enviar(trama):
                self.enviada, self.ultima = mascara, ahora

    def _leer_red(self):
        self.pulso = None
        canal = self.conexion
        if not canal:
            return
        while True:
            try:
                texto = canal.avisos.get_nowait()
            except Empty:
                break
            self._cancelar()
            self.enviada = 0
            self.estado_enlace(texto)
            self.ultimo_ms = None
        if canal.activo.is_set():
            ahora = monotonic()
            for dedo, instante in self.repetir.items():
                nombre, salidas = self.contactos[dedo]
                if ahora >= instante and nombre in salidas:
                    canal.enviar(nombre)
                    self.repetir[dedo] = ahora+.12
            self._transmitir()
            if canal.latencia is not None:
                ms = round(canal.latencia)
                if ms != self.ultimo_ms:
                    self.ultimo_ms = ms
                    self.estado_enlace(f"Conectado · {ms} ms")
        if not canal.fin.is_set() or not canal.avisos.empty():
            self.pulso = self.after(50, self._leer_red)

    def desconectar_pad(self):
        self._cancelar()
        if self.pulso is not None:
            self.after_cancel(self.pulso)
            self.pulso = None
        if self.conexion:
            self.conexion.cerrar()
            self.conexion = None
        self.enviada = 0
        self.estado_enlace("Sin enlace · F5 para actualizar")


    def _detener_retorno(self, nombre):
        tarea = self.retorno.pop(nombre, None)
        if tarea is not None:
            self.after_cancel(tarea)

    def _centrar(self, nombre):
        cx, cy, *_ = self.PALANCAS[nombre]
        cx, cy = cx*self.escala, cy*self.escala
        tapa = self.palancas[nombre][0]
        x, y = self.c.coords(tapa)
        inicio = monotonic()

        def cuadro():
            t = max(0, 1-(monotonic()-inicio)/.12)**3
            self.c.coords(tapa, cx+(x-cx)*t, cy+(y-cy)*t)
            if t > 0:
                self.retorno[nombre] = self.after(15, cuadro)
            else:
                self.retorno.pop(nombre, None)
        cuadro()

    def _cancelar(self, evento=None):
        self.contactos.clear()
        self.repetir.clear()
        if self.tactil:
            self.tactil.cola.clear()
        self._transmitir()
        self._relieve(None)
        for nombre, (tapa, _) in self.palancas.items():
            self._detener_retorno(nombre)
            cx, cy = self.PALANCAS[nombre][:2]
            self.c.coords(tapa, self.escala*cx, self.escala*cy)

    def mostrar(self):
        if self.fondo is None or self.escala != 1 or self.icono_completo:
            self.escala, self.razon = 1, (1, 1)
            self._dibujar()
        self._rotular()
        super().mostrar()
        self.c.focus_set()
        if sys.platform == "win32":
            if self.tactil is None:
                try:
                    self.tactil = ToquesWindows(self.c)
                except (AttributeError, OSError, tk.TclError):
                    self.tactil = False
            if self.tactil:
                self.tactil.cola.clear()
                self._leer_toques()

    def ocultar(self):
        if self.completa:
            self._pantalla(False)
        for tarea in (self.redibujo, self.lectura):
            if tarea is not None:
                self.after_cancel(tarea)
        self.redibujo = self.lectura = None
        self.desconectar_pad()
        super().ocultar()



class Dispositivo(Panel):
    def __init__(self, app, clave):
        super().__init__(app, clave, NOMBRES[clave])
        self.icono = foto(self, app.dibujos[clave])
        tk.Label(self, bg="white", image=self.icono, bd=0).place(
            relx=.5, y=193, anchor="center")
        self.encabezado(266)


class Configuracion(Panel):
    def __init__(self, app):
        super().__init__(app, "configuracion", "Configuración")
        self.encabezado(30)

        def texto(t, x, y, grande=False):
            tk.Label(self, text=t, bg="white", fg="#22364d", anchor="w",
                     font=("TkDefaultFont", -17 if grande else -14,
                           "bold" if grande else "normal")).place(x=x, y=y)

        def boton(t, accion, x, y, w, principal=False):
            b = tk.Button(self, text=t, command=accion, cursor="hand2", bd=0,
                          font=("TkDefaultFont", -14), relief="flat",
                          fg="white" if principal else "#134b96",
                          bg="#1262c2" if principal else "#eaf2ff")
            b.place(x=x, y=y, width=w, height=34)
            return b

        def entrada(x, y, secreta=False):
            e = tk.Entry(self, font=("TkDefaultFont", -15), bg="#f5f8fc",
                         fg="#172c42", insertbackground="#172c42", bd=0,
                         highlightthickness=1, highlightbackground="#c5d3e5",
                         show="*" if secreta else "")
            e.place(x=x, y=y, width=332, height=31)
            return e

        texto("Servidor de AM Link", 40, 77, True)
        self.estado = tk.Label(self, bg="white", font=("TkDefaultFont", -14),
                               wraplength=304, justify="left", anchor="w")
        self.estado.place(x=40, y=105, width=308, height=61)
        self.recargar = boton("Recargar API", app.cargar_api, 40, 177, 142)
        self.olvidar = boton("Olvidar cuenta", app.olvidar, 194, 177, 154)
        self.opcion = tk.Checkbutton(self, text="Mostrar nombres en el menú principal",
            variable=app.nombres, command=app.inicio.distribuir,
            font=("TkDefaultFont", -14), bg="white", activebackground="white",
            fg="#25344a", activeforeground="#0866dc", cursor="hand2")
        self.opcion.place(x=36, y=228)
        tk.Label(self, text="Este equipo solo consulta la URL publicada por el otro equipo.",
                 bg="white", fg="#53687f", wraplength=308, justify="left",
                 font=("TkDefaultFont", -14)).place(x=40, y=276)
        tk.Frame(self, bg="#dfe7f0").place(x=388, y=78, width=1, height=251)
        self.marca = tk.Label(self, text=APP_NAME, bg="white", fg="#22364d",
                              font=("TkDefaultFont", -17, "bold"), anchor="w")
        self.marca.place(x=424, y=77, width=340, height=27)
        texto("Usuario", 424, 113)
        self.usuario = entrada(424, 138)
        texto("Contraseña de AM Link", 424, 180)
        self.clave = entrada(424, 205, True)
        self.clave.bind("<Return>", lambda e: app.consultar())
        self.nombre_cuenta = tk.StringVar(master=self)
        self.usuario.configure(textvariable=self.nombre_cuenta)
        self.nombre_cuenta.trace_add("write", lambda *_: app.limpiar_enlace("usuario"))
        self.automatico = tk.BooleanVar(master=self, value=True)
        self.recordar = tk.Checkbutton(self, text="Recordar cuenta y consultar al iniciar",
            variable=self.automatico, command=app.cambiar_recuerdo,
            bg="white", activebackground="white",
            fg="#25344a", cursor="hand2", font=("TkDefaultFont", -14))
        self.recordar.place(x=420, y=245)
        self.boton_consultar = boton("Consultar enlace", app.consultar, 424, 289, 198, True)
        self.copiar = boton("Copiar URL", app.copiar, 634, 289, 122)
        self.copiar.configure(state="disabled")
        self.info = tk.Label(self, textvariable=app.aviso, bg="white", fg="#21456c",
                             font=("TkDefaultFont", -14), wraplength=730)
        self.info.place(x=26, y=342, width=748, height=47)
        tk.Entry(self, textvariable=app.url, fg="#0767ba", readonlybackground="white",
                 state="readonly", justify="center", bd=0, highlightthickness=0,
                 font=("TkDefaultFont", -15)).place(x=40, y=395, width=720, height=27)


class Aplicacion:
    def __init__(self, ventana):
        self.ventana = ventana
        self.marca = TITULO
        self.config = {}
        self.api_url = None
        self.cargando = False
        ventana.geometry(f"{ANCHO}x{ALTO}")
        ventana.resizable(False, False)
        ventana.configure(bg="white")
        self.nombres = tk.BooleanVar(master=ventana, value=False)
        self.iconos = {tipo: {e: foto(ventana, dibujar(navegacion(tipo, e)))
                              for e in ESTADOS} for tipo in ("volver",)}
        self.dibujos = {k: dibujar(miniatura(k)) for k in NOMBRES if k not in ("mouse", "teclado", "gamepad")}
        self.consultando = False
        self.aviso = tk.StringVar(master=ventana, value="Cargando AM Link…")
        self.url = tk.StringVar(master=ventana)
        self.inicio = Inicio(self)
        ventana.iconphoto(False, self.inicio.arte["logo"])
        mouse = PanelMouse(self)
        self.paneles = {"main": self.inicio, "mouse": mouse,
                        "teclado": PanelTeclado(self, mouse.fotos),
                        "gamepad": PanelGamepad(self, mouse.fotos)}
        self.paneles["perfiles"] = EditorMando(self, self.paneles["gamepad"].perfiles)
        for clave in self.dibujos:
            self.paneles[clave] = Dispositivo(self, clave)
        self.paneles["configuracion"] = Configuracion(self)
        self.cfg = self.paneles["configuracion"]
        self.controles = (self.cfg.usuario, self.cfg.clave, self.cfg.recargar,
                          self.cfg.recordar, self.cfg.olvidar, self.cfg.boton_consultar)
        self.historial = []
        self.actual = None
        self.emisor = EmisorModo()
        self.renovacion = None
        ventana.protocol("WM_DELETE_WINDOW", self.cerrar)
        self.revisar_envios()
        self.abrir("main")
        ventana.bind("<F5>", self.refrescar_enlace)
        self.cargar_api()

    def refrescar_enlace(self, evento=None):
        """Consultar de nuevo la cuenta guardada y retomar el panel visible."""
        if self.cargando or self.consultando:
            return "break"
        if not self.api_url:
            self.cargar_api()
            return "break"
        if self.actual == "configuracion":
            self.consultar()
            return "break"
        try:
            cuenta = leer_inicio(endpoint(self.api_url)) if self.cfg.automatico.get() else None
        except ErrorEnlace as error:
            self.aviso.set(str(error))
            self.abrir("configuracion")
            return "break"
        if cuenta:
            self.iniciar(*cuenta, guardar=not PREFERENCIAS.is_file())
        else:
            self.abrir("configuracion")
            self.aviso.set("Ingresa tu cuenta para obtener el enlace del anfitrión.")
            campo = self.cfg.clave if self.cfg.usuario.get().strip() else self.cfg.usuario
            campo.focus_set()
        return "break"

    def cargar_api(self):
        if self.cargando or self.consultando:
            return
        self.cargando = True
        self.limpiar_enlace()
        self.aviso.set("Cargando AM Link…")
        self.api_url = None
        panel = self.paneles["configuracion"]
        panel.estado.configure(text="Leyendo amoc.json…", fg="#52647b")
        panel.clave.delete(0, "end")
        for control in self.controles:
            control.configure(state="disabled")
        cola = Queue()
        Thread(target=consultar_api, args=(cola,), daemon=True).start()
        self.ventana.after(50, self.recibir_api, cola)

    def recibir_api(self, cola):
        try:
            config, error = cola.get_nowait()
        except Empty:
            self.ventana.after(50, self.recibir_api, cola)
            return
        self.cargando = False
        panel = self.paneles["configuracion"]
        for control in self.controles:
            if control is not panel.boton_consultar:
                control.configure(state="normal")
        self.config = config or {}
        if config:
            self.marca = aplicar_configuracion(config)
            panel.marca.configure(text=self.marca)
            self.ventana.title(f"{self.marca} · {self.paneles[self.actual].titulo}")
            if config["maintenance"]:
                error = "OmniControl está en mantenimiento. Vuelve a cargar más tarde."
        if error:
            panel.estado.configure(text=error, fg="#ae3434")
            self.aviso.set(error)
            return
        self.api_url = config["api_url"]
        panel.estado.configure(fg="#0866dc")
        self.al_cargar()

    def al_cargar(self):
        self.cfg.boton_consultar.configure(state="normal" if self.api_url else "disabled")
        if not self.api_url:
            self.aviso.set("API no disponible. Abre Configuración para reintentar.")
            return
        self.cfg.estado.configure(text="Ingresa tu cuenta para consultar el enlace del anfitrión.")
        try:
            inicio = leer_inicio(endpoint(self.api_url))
        except ErrorEnlace as error:
            self.aviso.set(str(error))
            return
        except Exception:
            self.aviso.set("No se pudo leer el inicio automático.")
            return
        if inicio:
            usuario, clave = inicio
            self.cfg.usuario.delete(0, "end")
            self.cfg.usuario.insert(0, usuario)
            self.cfg.automatico.set(True)
            self.indicar_cuenta()
            self.iniciar(usuario, clave, guardar=not PREFERENCIAS.is_file())
        else:
            self.aviso.set("Abre Configuración para consultar tu enlace de AM Link.")

    def indicar_cuenta(self):
        self.cfg.estado.configure(text="Cuenta guardada. Deja la contraseña en blanco para volver a usarla.")

    def cambiar_recuerdo(self):
        if self.cfg.automatico.get():
            self.aviso.set("Pulsa Consultar enlace para guardar tu cuenta en este equipo.")
        else:
            self.olvidar(limpiar=False)

    def olvidar(self, limpiar=True):
        if self.consultando or self.cargando:
            return
        if limpiar:
            self.limpiar_enlace()
            self.cfg.clave.delete(0, "end")
            self.cfg.usuario.delete(0, "end")
        self.cfg.automatico.set(False)
        try:
            olvidar_inicio(endpoint(self.api_url) if self.api_url else None)
        except Exception:
            self.cfg.automatico.set(PREFERENCIAS.is_file() or ANTERIOR.is_file())
            self.aviso.set("No se pudo eliminar toda la cuenta local. Revisa los permisos y el llavero.")
            return
        if self.api_url:
            self.cfg.estado.configure(text="Ingresa tu cuenta para consultar el enlace del anfitrión.")
        self.aviso.set("Cuenta eliminada de este equipo." if limpiar else "Inicio automático desactivado.")

    def copiar(self):
        if self.url.get():
            self.ventana.clipboard_clear()
            self.ventana.clipboard_append(self.url.get())
            self.aviso.set("Enlace copiado")

    def limpiar_enlace(self, evento=None):
        self.paneles["mouse"].desconectar_pad()
        self.paneles["teclado"].desconectar_pad()
        self.paneles["gamepad"].desconectar_pad()
        self.emisor.conectar(None)
        if self.actual == "gamepad":
            self.paneles["gamepad"].estado_enlace("Actualizando enlace…" if self.consultando else "Sin enlace · F5 para actualizar")
        self.url.set("")
        self.cfg.copiar.configure(state="disabled")
        if evento is not None and not self.consultando:
            self.aviso.set("Ingresa los datos para consultar el enlace.")

    def consultar(self):
        if self.consultando or self.cargando or not self.api_url:
            return
        usuario = self.cfg.usuario.get().strip()
        clave = self.cfg.clave.get()
        if usuario and not clave and self.cfg.automatico.get():
            try:
                inicio = leer_inicio(endpoint(self.api_url))
                if inicio and inicio[0] == usuario:
                    clave = inicio[1]
            except Exception:
                pass
        if not usuario or len(usuario) > 90 or not clave.strip() or len(clave.encode()) > 72:
            self.aviso.set("Ingresa tu usuario y contraseña de AM Link.")
            return
        self.iniciar(usuario, clave, self.cfg.automatico.get())

    def iniciar(self, usuario, clave, guardar=False):
        self.consultando = True
        self.limpiar_enlace()
        self.cfg.clave.delete(0, "end")
        for control in self.controles:
            control.configure(state="disabled")
        self.aviso.set("Consultando el enlace publicado…")
        cola = Queue()
        Thread(target=consultar_enlace, daemon=True,
               args=(endpoint(self.api_url), usuario, clave, guardar, cola)).start()
        self.ventana.after(80, self.recibir_enlace, cola)

    def recibir_enlace(self, cola):
        try:
            mensaje, enlace, *datos = cola.get_nowait()
        except Empty:
            self.ventana.after(80, self.recibir_enlace, cola)
            return
        self.consultando = False
        for control in self.controles:
            control.configure(state="normal")
        if self.cfg.automatico.get() and PREFERENCIAS.is_file():
            self.indicar_cuenta()
        self.aviso.set(mensaje)
        self.url.set(enlace)
        self.emisor.conectar(datos[0] if datos else None)
        self.avisar_modo()
        self.cfg.copiar.configure(state="normal" if enlace else "disabled")

    def avisar_modo(self):
        if self.renovacion is not None:
            self.ventana.after_cancel(self.renovacion)
            self.renovacion = None
        codigo = MODOS.get(self.actual, INACTIVO)
        self.emisor.cambiar(codigo)
        if self.actual in ("mouse", "teclado", "gamepad"):
            texto = "Conectando…" if self.emisor.canal else "Sin enlace · F5 para actualizar"
            if self.actual == "gamepad":
                self.paneles["gamepad"].estado_enlace(texto)
            else:
                self.paneles[self.actual].estado_pad(texto)
        if codigo != INACTIVO and self.emisor.canal:
            self.renovacion = self.ventana.after(30_000, self.renovar_modo)

    def renovar_modo(self):
        self.renovacion = None
        if self.actual in MODOS and self.emisor.canal:
            self.emisor.cambiar(MODOS[self.actual], renovar=True)
            self.renovacion = self.ventana.after(30_000, self.renovar_modo)

    def revisar_envios(self):
        aviso = "El anfitrión no confirmó el panel. Revisa el enlace y la versión del anfitrión."
        while True:
            try:
                numero, correcto = self.emisor.resultados.get_nowait()
            except Empty:
                break
            if numero == self.emisor.numero:
                if self.actual in ("mouse", "teclado") and self.emisor.canal:
                    pad = self.paneles[self.actual]
                    if correcto:
                        pad.conectar_pad(self.emisor.canal, numero)
                    elif pad.conexion is None:
                        pad.estado_pad("Sin conexión · F5 para reintentar")
                elif self.actual == "gamepad" and self.emisor.canal:
                    mando = self.paneles["gamepad"]
                    if correcto:
                        mando.conectar_pad(self.emisor.canal, numero)
                    elif mando.conexion is None:
                        mando.estado_enlace("Sin conexión · F5 para reintentar")
                if not correcto:
                    self.aviso.set(aviso)
                elif self.aviso.get() == aviso:
                    self.aviso.set("Anfitrión conectado.")
        self.ventana.after(80, self.revisar_envios)

    def cerrar(self):
        self.paneles["gamepad"].desconectar_pad()
        self.ventana.withdraw()
        self.paneles["mouse"].desconectar_pad()
        self.paneles["teclado"].desconectar_pad()
        self.emisor.cerrar()
        self.emisor.join(timeout=1.0)
        self.ventana.destroy()

    def abrir(self, clave):
        if clave != self.actual:
            if self.actual is not None:
                self.historial.append(self.actual)
            self.mostrar(clave)

    def volver(self):
        if self.historial:
            self.mostrar(self.historial.pop())
        return "break"

    def mostrar(self, clave):
        if self.actual is not None:
            self.ventana.focus_set()
            self.paneles[self.actual].ocultar()
        self.actual = clave
        panel = self.paneles[clave]
        panel.mostrar()
        self.avisar_modo()
        self.ventana.title(f"{self.marca} · {panel.titulo}")


# Miniaturas y fondo del menú en PNG indexado, incluidos en el cliente.
MENU_PNG = {
    "refrescar": (
        "iVBORw0KGgoAAAANSUhEUgAAADAAAAAnCAMAAAB+DzuWAAAAnFBMVEXR2PTp7fr4+f35+v36+/719/z5+v3U2/e3wu7m6vzN1va+yfLK"
        "0/a6xfCqt+vEzvO0wO/BzPO1we+uu+2ruOusuuyqt+upt+v9/f76+v72+P76+/719/zy9Pzx8/vT1u6wtN6Um9SMks6aodeyvOqlqtpx"
        "ecN7gsdcZLlOWLNhabvN0e3c4vnt8f5RWrRrc8HCxuiEi82Lk9GnruBiBVhjAAAAGHRSTlMAJmip2fuH/v7+/tyu/mr+Joqr3f6L261f"
        "vd4mAAAC1klEQVQ4y4WVjXaiMBCFo4IhuIK22xZCgkUFRRJEef9325mEP1s9e0+bg+R+uckkACG9ZvOF40ZP5DqL+Yz81Gz53N0zyx/I"
        "3IHb8W9x8xcnUeTMp/6lGyXxS3EhRBy5y9G/eDr6AyFFFC2G8Xt/0inCPNvGcQoAFzKVcdRlzF3wJxN7uvvO9vvDkYooFnmRi45IXLOO"
        "mWOGQ8CkSO90Lo0u+ypml/KicFIy1TJxZmZCCR+nG7F9XQ465xUA1AKMyWRpAvgIJOqEviLL8/0VyLo4I8AtwGKImLuxGAEG/vrUaKw/"
        "O14BrgdAaybdGVlA3BDBD+DIGF7hLXXrAYEARiyIEwsAcERodpeyzFK85FiEiJkJUrAAgHPiDmEWsIKAKzN+nlYNKKsRwACbIBjhXA4E"
        "K8oyt37+fa6NANjZGSEgBQKWgGZ3hl7MB92H2l4gQVpASW4AIMw6mhpmxI2fV6frtSgK+M81OKS2gBgANHl1WTAhrXAGRuZXioAaAGlc"
        "3CTIRzGVQoG0DUBAiDTt+gSuobLXKdqgaa7XBqfTAakEQFsCWlMlY9Tajqph67LRj4AUGnttfwb7QK3TKG3OZX3s/AZIiRZjv67gYN/Z"
        "+JtCZKGGAKqkfgQwAs7S4MejOAkAgBEl5QQwp/vkmUFpi6cVcFtd8FMtFam03ZOO8AvzPNwPh5t5Hu5q4ocZVWTFxi1C0dv0iTuo3g5+"
        "yoRakT+QMwWYOvbP9Pm2HuzohwD/DwkaKnHT1QRZ5/fbLWtD1Zmtn8KymoBsVqGyxGuh28cVh6sNIdsQCXMTZQ1QQTqV7yv0h1t8L63W"
        "ocKjSF/J930KVaThemXe4YHnrX2s1UtEMSiMv/a8wL4rtx4gMMZkBxnTD2IU7N62fxu/eaiQKvZUiobG8Da+77ft0ch7KtvXbqdflOD9"
        "73/0Hjx+szYfn+1rd/v5sfn1WdwEX8+Z9vMrGO3/AKugtoUrpGfhAAAAAElFTkSuQmCC"
    ),
    "fondo": (
        "iVBORw0KGgoAAAANSUhEUgAAAyAAAAHCCAMAAAAgvV36AAABU1BMVEXp6/7k6v7t8P3x8/32+P7t8Pfq7Pbl6PXj5fS5wN6Yoby1u9Tc"
        "4fTY3O7U2e3Z3fTAxuJTX3gFGD4YS27c4O/R1evN0unJ0OnIzeYPLVMGG0EFFTsEDDPEyeS7wuLg5vy4vt3T2vWqscsEZJIDyc0D6vcD"
        "+vmzutvIzuuRl6oDzvmwttuuuNyrtNnAxuh5hKEDnK8DntiosNa3vuLQ1vXc4/wDrvvL0/TY3voCBCumsNbDy+yor9imsNilrta0veGk"
        "rdh7g5f9/f5uepfe3+TQ0tm7wMvG0PL39vYDecPBur62wOPn6e29yO65w+zEzfKzvuyireWZpeaVoeSRneKKluCJld+dqOapte2NmeCl"
        "seu2wOy7xfCrt/C+yPGqtePEzffO2PXM1fnQ1vnF0PrT2/qhrerW4PzO2Prf6P6dqeicp9StuvKwvfaxv/izwPm6x/lapNJrAABFNklE"
        "QVR42u2d/UPbVpb3JZsGso+DM8kCCSFWPGkXOrzMFKxaxbwNO7vMLA+QtJmnoZ1Jajwe2dvdpv//T8859033SrItGRsk+ZxS4ALX1rm5"
        "n/s9575IliXNtm5nVJ/qF7++nebXNtWn+rmqb41d3w59b8uP4Le2FVui+lQ/6/XTsRKpb5sXYv65PfjlbPU/1af6Ga2fCI6h769RYqsv"
        "Oqe2fkl25M2pPtXPbP10lMS/v4GQ+nPzymzjb2wreCmb6lP9jNZXVrJKJfZJGZRiJSTu/bXXEu8cJkj/YxmZ2XHXQvWpfmbqSzhK5QFW"
        "KsVEbnHvjz+xbVvPS2w9G5KXFLCsXseWv6H6VD979YfQEWJkyPtbdjj1kfJlR8i1gysKR4dUn+pnp77kAyGYG2gMkWjqH3l/O5Kg2EZS"
        "ZMdPsFF9qp/R+onwEIRIRAa+f/AGQmVs29aQ1X5raxcs8JIlqk/1s1Sf2Sg8BCJBoj7g/YPvwzMFwY8tWymbFg7aFtWn+tmsz/TDZEEo"
        "RsRiZ7Ps0NvZMk+xecajeBU/MCaKbZHVyKiQ6lP9LNWXgOg68Vn5wWcPQoY/CCZ8B72/ZQXZjy2pCdiU18br2MGf2ZYdXDvVp/qZqR/i"
        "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"
    ),
    "tecla": (
        "iVBORw0KGgoAAAANSUhEUgAAAOAAAABlCAMAAABjjh+4AAABy1BMVEUAAADo7vX29vv2+Pz5+v36+/34+v36+/3z8/v19/z19vz4+f31"
        "9vvx9fq8yfLz+f/4+fzAy/HP1+/4+f34+f25yPD09f719vz09/3w9P319/3y9f7G0PTCzPPEz/TCzfS/yvK9x/G0wfC5xPG0wO+vvuyw"
        "ve+ywO+3w/C1wu+xve6suuyquOyxwe+sueyzwfGzv+6tuu2uu+2sue2suuyquOynter9/f78/P75+v39/v7////+/v/3+f319/zz9Pvy"
        "9Pvw9Prz9fvy9fvw8vry8/v09fv29/39/v/09vzy9Pry8/rz9fz4+f3+///7/P72+Pz09vv19vz09fzy9Pzt8f7y9vvz9vz09/z19/38"
        "/f/y9fz2+P329/z19v3w8vz7+/729vz3+P34+P32+f309v36+v75+v74+v74+v31+Pzx9Pzy8/zp7f74+fz3+f72+P76+/73+v35+/73"
        "+P79/f/5+f74+f74+P729/709Pz6+//6+v/6/P77/P/5+//5+v/4+f/j6Pf7+//4+v/09v7y9vz3+f/h5ffk6v3b4fbg5vzc4vvY3vbX"
        "4PrU3fjY3vrL1PXT2/a9yPK5xfDP2fW1we+xve6otuvTdZHsAAAAN3RSTlMAE4DD4/X4/iK8euaDM6+G4BIQ8/Uzz534dvH+/v7y23rx"
        "MOXleXRx/pXY8voh/iWU6rDw2vP+G6QnQAAACpBJREFUeNrd3I9f02YeB/Awxek43dTp7i50m07nD9zu5nY3mC0UKJRoESiNWAuNlktb"
        "KLHptVARKG1paNNfqQXn/bn3fZ70R4AGqraQ+PElP+wP8s73+zxJin0IomE6Pjt1uvPM57/rIb19ZzpPn/qsg2g6Z891/vEAxWjUA/AP"
        "I97Y3zvPnW2K90UXPMD4ual/wAwZhKDP5qGWZLjpmA+NZW9GRq19Y7DVXV8cyftL54MHY33UQ7P50dCQzWyz2doMOUJyeEZGRupY8zj0"
        "Xednh/LOdz1+PDE59BBwD4eooSlqagpv7+iovXGo5jPd0gzgOAA5MGJ2jCAgbaGpicePu86r+y70GnsnwfOEGh2lpij71FT/VNUwdMxp"
        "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"
        "DPk/NwLNh/VdowoAAAAASUVORK5CYII="
    ),
    "tuerca": (
        "iVBORw0KGgoAAAANSUhEUgAAADAAAAAnCAMAAAB+DzuWAAABvFBMVEW+0/75+fzu8Pv7/P38/f7////w8vv7/P75+v36+/77+/329v31"
        "9vz2+f34+f34+v329/3x9P70+P3x9PrIyPf3+P3z+Pzo7fr19v3N1fXQ1/bL1fjG0Pa9xu7Cy/W4xvHDzfLAyfHAy/KyzOW7yPK0v++5"
        "xvG1we22wu+0wO+oteusueyyve6rueysuO2yvu78/P7+/v/9/v/9/v7////6+/75+v34+f33+f34+Pz3+P33+Pz7/P75+v76+v74+v34"
        "+v75+/74+P709vz8/f/6/P72+P7y9Pz6+//7/P/6/P/c4fV9hcl1fMX5+v/3+f719/37+/+TmdJSW7X2+P3s8f33+P7O0ey0ueD09v35"
        "+/+Lks76+v/5+f/19v7p7fz09Py5veKzt+BgaLuDisv4+f/k6vv4+v/3+P/29//09v5cZbn3+f/y9P7x9P7i6Pf2+P95f8f19//z9v7g"
        "4/X2+f6Bh8qtst71+P709/709//29/7S1u9XYLfIzOpfaLvy9v/FyenCxunc4vrg5vvZ3vXY3vjU3PjR2farsuGpr+Gor9+JkdF3gMhu"
        "dsO+yPLP2Pe5xfC1we+xvu4mevRRAAAAMHRSTlMAbdj0/BC7/ZX8w/7+0eb+5f6VkBHCcGff/v7yyv1taf65tBSQjcjA49D+/rXy8mqk"
        "f2J7AAADz0lEQVQ4y42VjVvaRhzHr9ra2rJ1bO4ltq7sxdm5bgO2IDKhoJQkgAGLZ0ucXlWSIjWBgopgX6hBEra26vYP7+7Ca3HdPs8D"
        "z93l873fHQkXADpcGBq+6HT14Xb/4nZeHB66AAa4NHL5V4zrHMj45ZFL/f6VUZfLyXpmevESZmd8vt88rMs1eqXXv+pyzc16/IG7wVDo"
        "bhecCvpn533XFmwzLtcHXf9DdxiLIfb6PZZlAxQ/JUSG/V5v5Bq3EHZ/1Jnf6fSwfpblhWiUp8Tii4vxGG36A2IwkUxynD3gvGr5H4eF"
        "oN+/xPJz4XB4DtdgQ/dTmPt4fjwLL/DBxPICB+E94RMaGA2v+IP8Er4gCEv8g4dpSVolgVVJSj98wP++tiZKkXUOIhR+NIb9T4WgzxsK"
        "8FGBrGAjlYqjzS0S2NqEmVRqU5TFhIw3AZGSFkZwYEZYTniDa1gWRXEjNcDG48dydjvH2RFS+AUAPosmkvNBj1+UsC8+GQw8keWdbCSt"
        "alDJc9HPwRf8sm05MS9JazJmdTCwuoMprOMKSh7xQ2BYepRc8a3IokwucE/f9Z/as4VCoVjiNBzIS7vAJnLJ5N7OHtGz2ey+pWXK5YzV"
        "2sd64aBSVfGm87siB/ZkznZ4uH1AxuHuMyo9f0GW9+I57TyLwWK1pNpJIBbhQCLBpSvJFRJQXraWUZYp5VZ3K19TW4FKBUQiHJe2HVaK"
        "xeKr9rqhFUDt/quaZoc0UCpZgfXtSrWaO2pdfym3aFc80jQN+4reDnBqrlSrqZ0K6J0KRxokBeo0UClCu92uqniZ+a1/2cMu8UngWFXB"
        "egFCXFFT8QcdM4O/EnOMIC1AAjkNqAeQJOzQonUf9svldssapwVixwcQaEXYA1ocuNOI6laBWBEBWMX9TiAz+CxlEGr5DaNeVYCe0+gI"
        "nQad97RavqLrDRPlYmBcq6EuzT6X7rpJbKVOChgqZMANpQYVi1Yirv9h/eOaejyV+rOl67phKjX9BrjJQBWPKG0mmrhNt5LBy2hO1OvU"
        "Jn5DRcxN8CWjaxpeYF2vd3lNAq+pa9m6YZgG1AzmFgAOh6JBvR/Hm7dv3zg63UbDMMdNqOkOBz4EvrISDQz+0mmjBwPv1TRNxqD+1zgw"
        "NnFyQldlWJi9WL1Txqxr0Dg5mfiGHGTfnp2dmQgfCnhfp6fjXU4JDMOYugI1hcHapHVWfoebZwaC70ExiTPVPo1v/0VwNOrKOSn81BkO"
        "KtzunvdTf/8Pvu99o0xO//AfTE/2v7PG7rw3Mn1nbPC9eGvqx+lz+Wnq5671Dx2HSVZfuK6fAAAAAElFTkSuQmCC"
    ),
    "mouse": (
        "iVBORw0KGgoAAAANSUhEUgAAAJAAAABYCAMAAAAtI45TAAACN1BMVEVTPL5cRr6ymP+Zd/nHsf+7o/+QfNpON61bQsfSwv/i1P/m2f/p"
        "3f+kkupaQrzRvv/Rw/ZdR73Ouf6EbNTb1vV4UeZ4UOibe/qJZfRcR79cR76Ucfiwlf6QbfZ4Ue6EZtmdhuSXhNl+WPB6ZMxELaR5X9BI"
        "Mqe7pf9hScF0S+xvUM9HMaiki+yGZOtrQuNrQ9xwRuJGMqh8Z813YM1BK6BHMKiKdOZJM6lIMKleRr6Ziu9FL6VYQ7FbRb1dR75EL6NK"
        "NKhBLKFBLKJdRr/ayv/Muv/BrP7Qvv+7o/7Fs/7Itf++qfyBY9VlQ72AZc6xm/KegPWmiP20m/59XNupjP6ig/y4n/+njPOhgvWAX9et"
        "kf6Ydvmrk/GUcvV8ZdOVc/iNavWEZOKJZfN6W82GYfLTyu5pRcOCXPH2+P/5+/+cfPWKbNtxWsTt8v/y9f59VvB6Uu5jSL2tqejCzPa0"
        "vfLj6v6VeuLl6f3b4/6ptfF4T+6YdvLI0ffS2/1wRuqBXOONbOqjsO++yPVzUsvN2f5uROm4pPVqSsOTcuuWmOaKd9WSd+LK1f61ovTF"
        "0f68y/7Dzfu6p/eQbumplutzS+OKauVoPt2wne6CXOxmPNmIZeR4VteGYeyumfBxTdF6U+JlSLxyS9tpR8hrQ9VjOdSgiOhlQcJkPcdg"
        "NtBgNs5dM8ppP9d+WeVaMMVWNrZpP+BYLsHB+/+99P2Xp+xsTNhXLcBUKrq87/xFMKVZRLNfOMCRe9xmUrs8o/kBAAAARHRSTlMAEWaU"
        "q9DmTSr+/v7+5yla8gi2qv6WT/7UIx3q/v7a/f78/v7O0odbDP75aP6I/v7icPnt8Jf9/vIV9pD5MizB/P6rGROqONoAAAgtSURBVGje"
        "7dn7VxpnGgdwjYmaQNLQmLJsxRvWlsWF3dTUugZbXEEuTiIo0aAERKpd1ISJ0URdja0X1NZk8YJ3U5V4a92aG6tJ/rh9n/cdhlG7+1Ne"
        "3HPW7y/K8Rznc77PMzMwJCSc5CQnOclJTnIMSTyVdPrMmeTTSSmp/wucU2fOlp0TicWic2V6w/mkC8fM+eAisiAMCvopPlduPH9KcozD"
        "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"
        "gg=="
    ),
    "teclado": (
        "iVBORw0KGgoAAAANSUhEUgAAAJAAAABYCAMAAAAtI45TAAACOlBMVEVGaLcuWbZ+y/yF2P2J3v+H2f9Ja7hwvPOE2/5IaLtHa7mI3f+M"
        "1viF0v5HZ7dIargnVbQ0bdI/fNxgo+posPBYmuZ8yPtjrPQybNBRletam+w+e9lFarpSmuopWbV1yPk9e98pW71AgORLjO1LkvVChupI"
        "j/Y4duBssvA7euI+ge05eN5np/MlVLQoXcMzc+Iycd1HarklVLQlVLRIa7iL2/+HxvSJ1f6T1fmc2f2BzP2n3fvC+f6j5Pu64f35/f9v"
        "wPd8y/219v6Pz/3y+v55xP2t9f2r1PhinOCc8fyW5vm00vXh7vx0wfyJ7fvA2ffs+P/T5vt90fxxvf2E7Pvo9v6syfNtuvyJs+t84/mC"
        "4Pl3rOzF2/rb7P3V6f2+1Pdqs/udvPGpxPV9pORPjNdckNZkk9pfk9hTi9VcpuxmsftxtPtkrPrL4fySxfuFtflbpPuex/nk9P6KtfRq"
        "q/lvqvZ8sfRTm/p2qfGcvO9jmuzf8P5Egthbp/ZKkvlWj+KVte5Eie1Ng9VpldxdjtpCf9dQhdZFivRIjvhGjfixzfyazve98f7D9f62"
        "0fq7+P5AguSixfih8v1xpvFXmPOU8PxAhPGwyvZVjul66fqhyPZei9ZynOBtmN5KftI7feo/d9Jzmt85eN57qPHM3vrZ5/ukwvWx4/uV"
        "uPRks/M3eOZYou1quvVMk+ppmea50vg8ccuHquiJq+iBpeUwbdM+gOYwbt0was8uatIsatkpYstKkOcqZdImVrgzdbtRAAAANXRSTlMA"
        "OVebo44T1v4ILeb6/iAQl0mlxai6u/6t6/xPFv5y/szO2P7+/v7s+/7++/7b/v7+M+7+JouPhSgAAAWfSURBVGje7Zr9W1NlGMcRtJ5D"
        "7qXXqWwskWmbsoMsATGEUwxJPQJnwrHkZUCRTtQF5UplalpTqSRTMK2WZi+M0QvZUoT/red5tgNnuHtnup1z1XXt89OXs/u578+1jXtc"
        "7BQU5MmTJ0+ePHny5MnzRKwoLFqpMqsKn8rY5mm0TROqi5gMdIqf2aYdqwsVfVYhVKMdCK1S8FmJanRaUoPSP0dFiFTVEqhYzXaCmhHp"
        "9OnezkhXV7fjtTj1dXU7G+LsVC/WoSLYh2lEHFf3ugT3RuJcQ5NqkeOQzgAKGRHndtc2S7h3NUmoFt1une5ZUKgF4YLVbybY7d4jndur"
        "WnS7Od1z4AZyI57nV+9LsJtvbUvQrlrkeU73PCRUyAkej6d6f4Jqz56OBJ2qRY8njdALHCeK4oGatwhv1x4UD3R1E3p61YuiyHEvQkIv"
        "CW6v19vS108ZMGkRvV7OvQYSWit4cIHpnXcHBwffO3RYk+j1Cjy4q9ch0UcgZd4jBO8QwZvziH/A0GE+JJZAQibkwyd2NTUscXRo6Ei3"
        "CpHSdowYIh+0GM1DCD9+vCGJY0PtqkTKXipkgp6gEp/O7/cvLq047/vViZRhPM+ns0BCpV4OF7Qmnxn5QJ1IaSdCwlpIaI3I44KjbUl8"
        "eEKdSGnF80Try5DQel4MBAJdHXK6Ax+pEuP04Xkivx4SKuN9uKCvZ3iJ9o8DJ1tP5T5SultP4nm8F9yLp7nRYDDY0i+j70xww1kVYmJR"
        "l+N53FApJGQT/Ljg3CeD5yUunMZHPr2Q80gZ/MyGxwUFP7gXyxEpCG48t0iIXgjlPMabX6QXUMAM+BgC6BJmZK/8F7Pt8sVLwcsd2cax"
        "z794lB0BPC6INoJ7MSDgghMNyzh+6cus49iVlGzH8wLCOLgX/dZQKNTbtIyvQh1Zx/rmlNTjeX7rJnAvjoq4oH250Ego+3g1NbV43qhY"
        "Bu5Fnw8XdLct4+tr2cfrqanG83w+cA2ViaMTExM9ybu0Y3jDyazjuv2peQXPE0dBoU3Wa7hgcjiJU50TN7qyjrXfpKL2Bp5nDYB70S6U"
        "OxyOgf5JOf0XHON9/dnHm4/SP4DHOYTyFZDQBJrABZtvfSvju+/DjvAP53MTk7l96A4RQiFoL+pDKEyw35FhX7qUfVwGfcCGHOBeLOdI"
        "xY93f8K0/+yA4pYdv2TEiCODZuEN3GZwL17jiY+0Xn8F4pYrmXJCuVk4bOHL4L04FYlE7krbrBeI25szZUy5WSQyHa0A96JpFBcsfrJ2"
        "ArH+aqZUKzeLREwmcA1VRC24oENar2eBeD1jDio3i0Si06CQs3GGZe3D0n79DYj7MmadYjOWZa0z4F6spEKJ9TrcZQdi6qWbag/bFZth"
        "IRQG9yIbnWbZyrOTvxMmB8B4cywjbg4oN2NZSzQC/r2I3/BY6I/bf87Ozv516176qIhiBxLJK1YJPUFb2b+RPRaL3fsHc/9BLH1URLED"
        "jdONrBP8/2IlOzX1QFtsgp1dD339UnyftQszmvqMCzY2VsIARvo5lh0XLBr6THM2lnXqGcioAr+odqv1oTY2lRZhio3F5o0GUMjoJIUP"
        "G1F06rDKmKJWzmQn46qKDQbwNXPNxd3HH1pUZsZGbR7cXyg1m0GhAmPCSDPmFoz6dELMGpdzXjud+QUX9UkjZDC6XM45TZzmnQuuqlLs"
        "Y4bf1AX4kZIKF2ZBbciQKmMx9UkjRIzMK4wVVEpVqiqMpVuJTnofasQYDGaKnvBqnGLK1icmfj7RjDaOz6A6ab+5Z+JKkpTkJYnJ7OQk"
        "z5UjP6eXmVCZuI7SnQQMsyi1ZLVk9qgfjPxEUivDogyTyY0NklPCarlYasVkgANSv8UBj3EvCiPHIMf8WCQdTWr6RLfIMCkwPBapOuTg"
        "3h0mJ6h1Z9F/wSFPnv8R/wLD2ec618LksQAAAABJRU5ErkJggg=="
    ),
    "gamepad": (
        "iVBORw0KGgoAAAANSUhEUgAAAJAAAABYCAMAAAAtI45TAAACTFBMVEWZMGWpN2dlUZNlUpRlUZRlUZP3sMz0Z5dcSopkUpOVM2WWMmWW"
        "MWX9vc/vUYaVNGfbQ3r2WY31XI77gKftUIWVM2adVZHGPHDoU4SMUI7bSX3/vc/7mr3vZ5XfRnv4hayqNmfmS4D/nLvqV4qWM2S7N2n8"
        "eqWWMmTBQG/EPXDDPHC8OGu3N2y8OWu9OGvGNGmXM2TENGmYM2W7OGu3OWm7OGqVNWKbNGfENGpkUpNpVJKJaJe3hK/Vja75pcn+s8n/"
        "q8T/pcD/ob7+m7r9lrj+krX9jbH9ia78g6r7e6X6daH6cZ75a5rqZpbQZ5S3W5OJT4h4WJf+w9P+zNn+0t3/1N7/2uD/2N/4Y5T+us7/"
        "3OL/4OT0XZD/vdD4XpDsXZLZTIH/yNb4W4/udKLsiaz/1uD6spD71o3/85f/6Yf/4nz5zWv/3XT/1GbonF/zVIlhUIf0cp3+yFZlWJLB"
        "R3r/w0zUf1TwUodgUY3XVYegMmnVvNb1msKpN227Wl72iLX2eadbTIney9/Y+f/I9P+17f2o6/+6y9b9uNntUIWW5f+grNKK3PpYSIWH"
        "4f/URnrpTYLJVIV52vy+SnS8PXVUQ4OKkrbMRXvLQXWaNGx7qNOrs7RIMGtPPoCp99uM7NBy5MZ2TnxMOn2seKa4a5pj38HjSX5pVY9X"
        "2rxF0rRJNnpZRntYRXngR3yTQ3tfUItYRHeVP3lp1r04za9VQntmk5ZXjpB+MGtYKmrYQXZFKWrCOW3WQHVQPn9AJ2lELnHNPHDSPXLL"
        "OW7INmtE3U5HAAAAOXRSTlMAQ8Dzvoj4/vpNMisj+PYJ/v7Wo4w7ZmjsS/y1+U+p+0v+s/w5ifEdLJb+0/v+3PkV/jbmRuERJ+q5LRba"
        "AAAJRUlEQVRo3u3a+19T5x0HcNJaslLWJA7rylqRuQ4SEzaClyJiuCeBgJaLJkFCuFm1CMFhISglrEoXuggokGReAGupqLRuUiEJRcB/"
        "bM/1XJKDck6yvfoDn1+Q4zHn7fd5nu95zoGkpJ3sZCc72clO/jeRvfV2PpO3d8kSfb7YvJMflXcSe77o+uTHRJbI80XnrdgL7Erk+aKD"
        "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"
    ),
    "remoto": (
        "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"
        "rkJggg=="
    ),
    "logo": (
        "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"
        "JHf5KIFgOS4AAAAASUVORK5CYII="
    ),
}


# Luz superior y sombra inferior transparentes de las teclas (64 × 86).
TECLADO_SOMBRA = (
    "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"
    "AGAPv9KRvBDSAAAAAElFTkSuQmCC"
)


# Recursos compactos del pad en PNG indexado. No requieren Pillow ni archivos externos.
PAD_FONDO = (
    "iVBORw0KGgoAAAANSUhEUgAAAyAAAAHCCAMAAAAgvV36AAABLFBMVEXp6/7k6v7t8P7x8/72+P7h5v7S2vvK0vXCx/K7xPC0xvLDzPLY"
    "3vuzveyptOiYpeeRmtzl6Pbj5fXX4vi9yfLd4/7c4vXa3fPT2O6KlNl4hcjR1e7M0ezY1vGDj81ndbZygL/JzezBx+bT2vWjqOSGjdaM"
    "meG7wuTDyu2SnOK5vOTR1fSzuuKwt96qst66w+yys+PBxOurtOFyecVXZ6rJzvLF0fS8yu6msN61we1ncbemrt6CkNuBjtrK1va1tebM"
    "1fnO2PvQ1vm5vev8/f6ls/Dg3vXQz+/C1O7Avue6zu6zyOyrwuqnweawreGwrd+sq+KiveWrqd6opd2bueOkodygndqZtuWRsuCdmdmi"
    "vOmotvKsuvWOsOCwvveywPmZltmLreCWlNmLq94u+5ZDAABkZklEQVR42u2dC2PaRtb3JeyRnCLbsbEgzqVdlzTGITG2+0CSJktA9T7P"
    "bm+bvtvtNm0u3fb7f4d37nNmNBICBMgwJ45tARMm6Pz0P+fMRZ4nzPfmM9fetV//9v40T/uuvWu/Ie1943dffKlnfc96tIz204Fdvf67"
    "9je6va//Q/rL5xWuHHf25d+c9y/wL03f/yne37Xf9PaAEl/+gJz55XHig84Y/4PU+0+pHYX6P837u/aufVpCZKuSyTC7JLviZ7z/1Nzl"
    "9t/XXlPk/V17114855ue62dGaqVIiMJa9cXy/sxqzLZqW9hq7A8zC0wZ/Yf/2eLv79q79kJMCCU+zEv8heUfqn++xDr9/hKPrWxTjOT3"
    "3xdv6Rd/f9fetddSFe1YyI+/kPxc63PW+1vx2CZf+M/2tkDEnnpp/deuHL76RPLf37W/2e21atTc7++nEhQ/DU/pJSwv5/0VHtsUiG0F"
    "hS4iZuiW7r/PPhZLga/Y/9+1v4Ht9Zh+zvdXL+Aq4/s+DNYWgwjH0/fkm6n3V3xs58ChBVlZ/ffh/84HL8t7f9f+xrbHhoJw59Ynn9yq"
    "hwGC9anZ31/9ns70U1YTWXNB82A2bYiI73vZ76/4ECzY/yWj7KD13wfvIZUVhKN57+/a38D2nhfVd/f2929j29/f261H8N+a/f1F8i7Q"
    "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"
    "Brlhob+TRAAAAABJRU5ErkJggg=="
)

PAD_TECLAS = (
    "iVBORw0KGgoAAAANSUhEUgAAAUAAAABACAMAAABcOV4sAAACHFBMVEXe3v++x+719v33+P35+f307PTFze/3+P386e394+r96u797fD0"
    "9fz0pLj0qbz8s8P0rcDPZoX73+f1prr88vX4+v7u4+/vnbPrnLTGR3T92+PQ2PL75+z7rsD7q7z7r7/N0/L72uH6orb2+P78m7HGRGzz"
    "9f784uj0lKz3mK7HRm/e4/i9x+7z9f33n7TX3vbT2vXmW4HL1PO9xu29x+/Cy/DByvG2wuy6xe7tiaTtorngWH3pgJ7P1fPTS3LmmK/W"
    "VHreU3jCPmjnkKvljanRQ2vGR23liqfHOmXghKHFPGbLO2XhiaW3wuzffp3IQmvEO2Xy9Pz6+/77/P7z9vz2s8T8/P79/v/19/32+P70"
    "9vz2+P394Ob3t8f19v31qrzt8f79uMb0pbn7pbj1obTp7f7+1uD1nLH+0t30mK7+zNn9mK7ok639k6ryjqjziqTk6v38jqjyhaH2xdP9"
    "iqT9haDygZ3+ydb9gZ3g5vzzfJntepj2wc/9fJnzeJbvepfzc5Psc5Pb4vv2u8v9eJb0aYz8c5LzbpDraoztcI/+xNL6v9D1tsjX4Pv6"
    "bpD5ao3rZYnY3vr1ZInU3PrzYIbsYYX9vMrY3vf+wM7R1/b4Z4vH0PLtWYHxXIO+yO/uVoDpWH7kWX3kUnvqU33jTXnqbZD9sL/oTnrh"
    "S3blYYXma4zZS3Prm7PcUHbjhKLWSG++yfDOP2ngfZ3HN2IYulUdAAAAUXRSTlMAaMrr/ki28fX+/v6I0fn+/g3WW/z+40brEv5F9P7+"
    "6Yz8/v7+R/7r/sha/dLp6vL+/v7E5v72/v79/vv+5/HIwf7A/v7+Y/785+b+0/X70fNiGFkYAAAQwElEQVR42u3ci1cb150H8DEe4oww"
    "AeqdYCtFjRVbVYHdAHbirpP4tU026SPtSEjRSEISiEFCTY2AGCzADgg/WNZyINRg4qQGTBLHdtt9/IP7+917NS89mBnYc/bsyRfDsR10"
    "nfnodx9zZwaOU3Oo4bDEB4JqAjS8dLjhEFc7jS81HOnng3UTMIXvP9LwUiO3R6DllwVXE8RlPcLLVlo+2vxKqMVmWl9pPlq75bajUjj8"
    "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"
)

PAD_CLICS = (
    "iVBORw0KGgoAAAANSUhEUgAAANwAAAC4CAMAAAC/4XL/AAAC5VBMVEWBiv9TW85TVNHItPi0wfnItPrFtPXJtfrMuPzCrPmZz/mc0PiY"
    "z/md1fp/fOCDo+ic2v12gd/ItvbHuPWb0/vArvWcyfZXY8/Fsfq9qvWtm+yFkeTCrPuSzPq5pPW8rPCFwfZ3reaPuu7Gt/NqSdg2cttl"
    "Q9IuZtJfPMwoXs0tY81PQsgtYMkxbdgtaNZgP9BgPc1ZN8laOcwpYtIkW86d2Pyi0vil0PajzfaizfabzfihzveZxvW+qPmTw/WT0fyR"
    "xfjApv61ofSLy/uKxPiMwfa7o/y2oPmynPWL0P64nv6KvPWDw/qJvPe0mv2Dy/6DvfiDuvWwlvaumfSH0P+vmfiqlPN+wPd8uvV6xP17"
    "vPmtkvx+yP6xlf6mkPF2t/Z7s/SCtPSojfV0wf6ji/JyvPxzs/SpjP1ytPmghfTZ2PTo5/nx7v319v3+/v6lifyp1/vG4/vX5vjo8/zQ"
    "z/m84f1ssvRqtPpyrPOcgvKw0PNrq/Pg3PSOed6ahOpxrOtond2Md+KVfOhpp+psuv3i3Pqbg+2ihP2eiPF6rPKegPuZffNprflmtvyU"
    "euxjq/Sae/1irPmhjO6VefNis/1ipO2Qde2WePtqpPGRdPRjo/OMcuuYd/tcouxdqfRbq/uTc/t6Y9qCa9yFa+WJceWJbuZZktxcm+NU"
    "i9hesP1bo/RfoOdTk+RapfiOcfOJbexbmu1UmuxWqPuFaeuKa/WOcPmQb/mLa/hVofVmm+panPKBZuZTnPNTo/pinfB9YuVQjeJRnviB"
    "ZeuGaPVOid1Tk+yHaPd2XdtalvBSlfBim+19YepMm/hMmfaDY/VPoPlJlfRak+xIlviAX/F+YPNNkO17XPJ5W+xEkvZHlvhHjPBLiut5"
    "XeZBjfNFiO12WPB4V+52WOtRjetzVOt2WeVypfE+ifJChex2VvBLieQ+iO5zVeY8hvBAfeE9hO08euBvUehjQtQva9hePdBYN8smXdBV"
    "NMmUGRS1AAAANXRSTlMANKrD3Pb+/v6sqPL6+QiJ/k7+/v7+/iP+/voW/v7++P7v/Pr+/vX15PXdkY7+/v7P+P7+/oS7gOQAACKFSURB"
    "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"
)

PAD_SIMBOLOS = (
    "iVBORw0KGgoAAAANSUhEUgAAAGQAAAC4CAMAAAAiwLkyAAABI1BMVEU0M2+yOWWyOGOzN2Py8vf8/P38/PxLRoOzOGT5+fr+/v739/my"
    "OWazOGT29vr+/v6zOWSzOGSzN2T+/v5gRcxhRs5ERHtiR81iRs5hRc1fRsxiRs5iRs1hRs5iRs5gSM9iRs1iRs5iRs5iRs9iRs4oZsQo"
    "ZsMoZsQpZsQpZ8QpZsRHR4pKUqNLUaNLUaP6+v3r6/BFQ3uLiq3w8PXPz93l5O34+Prn5+7f3ujX1+JDQ3tFQ3xEQ3xERHuFhahFRHxC"
    "QX+PjbBERHtGRHmzOGQpZsRLUaOro+piU9d9cd7h3/dlV9iyq+v08/yNguLu7ftuYNrNyPLo5vmbkeXj4fh4a9zZ1vWEeeDSzvRqXNnG"
    "wfCVi+TBvO+km+e5su2Cdt/w7/voZkYkAAAARHRSTlMANZlANqdACsmW/sko8ibzXvTs5TygRJ/+ySjS816ZNWfs5d3vUrl0esz4Iq/k"
    "zPtvFHmKrpnx0cSSVUs0PIIrGXIdLaw5nY4AAASkSURBVHja7ZtrW9NIFMeplgZOlgbNbjftinhro6ZsSdtFLbKoFAxyqYKyFhfd7/8p"
    "dmaS0CRt2pw4M9bnmf8LWuCc/DiXOXNe0IUFJaVrFW7cRNkXF0tYhHaj31/C2C8D6EjGL0v9fn8lu31ZBwADx1i91afKbF8ygAqbKgyE"
    "pgoLYalCQFiqkJAgVZkhQaqyQlZv9+PyW3lpqbCQeBc83oS4gsD0YtDUul4egyQZPoQkb4U9u7CS6Ookw4eQ5BmMUjQmdXU/DcIolBGH"
    "QBqEUSgjM4Q9fKUQvMyGsIcbxeAlIySgjDNSIAElhZEG8SlEtxLDLAXiUyhj0jBLgwSURBzpkIAyKY6ZkGQgMyElDERGumQUXkoLcz6M"
    "UsaKlAEpZdRLvLTkXL9yFokwZbeRK5E5j8sdW1MLuDV1uah2eyUlpWn69beKUHs68H63rKpAe6raH5Zl3RFnT7V2x6ISZk9Dv2tZGCes"
    "/XXoCCesfST0uNN6tbqOsU/XvftWXKNfVSf1zhT7dCV9Ik4PLOsBxj5dFhJiKciY03r1IRH9jr7GemyKfajxnpzoVI3/qPod9j8YIiVd"
    "qoV/6FiRMiCljHqJl5ac61fOIhGm4JE4e3nLHV0779aE2ispKc2V6o1GXaQ9lb1PZCMY1L6eg4GhNKh5Iw9jf/9xVo8n1PpJLkZ2ChoS"
    "YWSmYCExRta6ICEJRsZYcJAxRjYKChIynl5/yZYxDCRkPPad7MyxICCjhwZOmSnZIfVRekKnkFLnBmmMSnDtFFAaM6ZiFDJ9VjZGZR45"
    "2emQ+qgrIhB7euRYJ+wflSt8dHrzFPI7GgXRLflbHtOSuQ8vqu/zjiHc4co5UJEn2M7NyDPw9rHLR67RjYwj5yWEZOS9Tm0MA7us2XkY"
    "6LXTzsGQs3ArKSkpKf1EcppNRzhj4+CgKYEhGsIYG45izBPjYOPPqLh3c/Nggpo/I0RKuqQUfr4pmiaeoplmKQcF11JlAFjW0BQ8BHTc"
    "/7OiLy0CeduC1qbQbikBeIfvSDBloZCW5x0dp30mghfkxCM6HQAsuuIgAwrx3n8AMEUF04Yzz9d5C6CjCYFswscA4n26EFX/TbgIIX79"
    "RTRzJwLxvH/OALquAMjnCMQbXoqofwc+eDF9OUEPs5nqwmUcIqL+i/Cvl9QV7/r/BV/HIN43vvXXunAcrfvh6fnV18vPZ/SDGdwKo+lR"
    "yNEg8qkfrpC3fgxDCjmB1tazZ8+7L9qlMsd06XBFGYf/DSjlGIy13navUnnpuK7GGXJIDgeNaHgCHcrY4Qsx4dxnwODID4UiXjqcIV9I"
    "rmDr7xalsVB2HeeVy5GxoBlwyhi95/7MJ6HUKEHjOFk0gCvCaG/32gCnQSiuxnd2afREbLVJrSu6P49JKA7n+ehSxuserTUJ5VsQCmfI"
    "G3Ky1yqVPYdIZwN5eAEG52uL7NvbO+xUuA4J5dPwmHSz6XKuies4u+xQkHcmXBCE0alxhhCKS0+FRt+8oJ/m7G7vONwhGjsVDFczjW6v"
    "RwrEG0Io4alw3RrpZDa3xOx4QX1293b2dkUy/C7wm0AkhNbHFRpHWCDRDCWludf/2qEdwso+kCkAAAAASUVORK5CYII="
)


# Gráficos del mando en PNG indexado. Las sombras fijas y las tapas se dibujan por separado.
MANDO_PNG = {
    "mando": (
        "iVBORw0KGgoAAAANSUhEUgAAAyAAAAHCCAMAAAAgvV36AAABhlBMVEWksuXn6f+5xfn07vXZb5ZojNL////T2veinNmLrtxqu7m0vuPn"
        "nGTI0e/ovaGbktfe5f7l6//k6fzq2Nl9nNm2wu7ZdZypwujimLaXjdXQ1/agrdvz9f51wL7s7/7i4POvuuDH0v7otMuhruusp97AzP2v"
        "u/ORnuHj6f9ygseote+Hx8i3tOR4iMvj1Ovj5/e5w+foqXzV3fq72+fDzO3o7f9/j9Hjnm/nzsSqt+fq4enO4/DEw+v4+f/be6DZkrXA"
        "y/bdhaiqtd7X3fhhuLSZpeXv8fzotpWEk93s5/Lg6P/a3fPd4/qIq9yPsd7J0/fN2PWHltagvOTO1O/E3+vuybLhv7CfreTJyu+Zp9xt"
        "fsS9yO+wvOvu8v+c0NTT2fFatbCTtN/s7/txk9XX5vaZuOKjr9qzwPeu1t/7/P/Z4PqOqd+nodvi6P/Fz/W+x+jfpcPjxt/oo3Det9Sx"
        "reGLmN7P2Py/0fG9u+jb4vy0yeumstzg5vydmNbM1PbpsIiQntno7PzDp+MSAACV3ElEQVR42u29jWPb1nX/LTmtmFZlQ2JVs1AcpSx+"
        "YbO01FgyqVpr1cSGqykkYsOush5KY8M68sSa0vprYpsWzBr/+XPPOfcVBEgABKkX86xrDUvGxQW+n3vOua9Ly4FWnWjLC1vYLbelyXgU"
        "RmyByMLeckAC2RihZPEKF/b2ATKRDo2RxTtc2NsGiIbHSYBpiCxe4sLeLkAkHydjbUHIwt5KQAQfSEE+wCQiC0IW9nYBovExlo6T+iIP"
        "WdjbBwjnY5z3YFYHUx5kQcjC3hJAFB9+SJgmPMjiLS7sbQLEywdDoRtkBdd1F4As7K0BROYfGh7druuWfM0FW3YXb3Fhb1MOojuQehfY"
        "2NjY97ONDfYzy7KWl63s4k0u7C0JsTQ+EI+N/U6n0/Ix9tcMEkTEYoRYi5e5sLcLkHq3VNrfZ3CkK9IumIk/pwGSfdsmRKwFIQt7C3IQ"
        "mYGw5AO8B6PjQtqWZkhKusW8iF1yFoQs7K0BhBxIve6WOB6MhlU/A0gAkZptO46zIGRhbwsg6ECQD8RDErEpbXWTM8IQYU6kB4T0+wtA"
        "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"
    ),
    "violeta": (
        "iVBORw0KGgoAAAANSUhEUgAAAIgAAAECCAMAAAASOG9qAAACK1BMVEUAAAD////9/f/y7P7n2f7f0P3bzP7YyP7Vxf3SwfvQv/zOvfvN"
        "u/zMu/rLufzKuPvJtvvHtPvGsv3EsfjEr/vCrP3Aqf6+qfa+qPu+pv68pP66o/q6of64n/62nvq2nP20mf+ymvSymPmyl/6xlf+wlf2t"
        "lvGuk/6tkf+qkfSrj/6qjf+njfSoiv+nivumiP6jiPOkhv6jhP+ghPShgf+fgfiffv+cfvaaf+qcfP6ZfPGbef+Zd/6ZePmYdv2Xdf2V"
        "dvWTd+iVdPiUc/aUcvuScfeScPqRb/iRbvqQb/WPbfeOcemMbueObPiNaviMa/KLafeKaPSKZ/aIaeeIZ/GIZvKIZfSHZfOFZPOGY/OF"
        "YfOFZO6EYvCCYuiDX/GBX/CBX+uAXe9/W/F9XOt9Wux8Xt16Wt58Wet7WOx6WOh5Vul6WOV4VuV3V+B0UuVwUNtsS99qSthmRtllRdRi"
        "QtVfP9FePs9dPs1cPctbO8taOshYOcZXOMRWN8NVNcJTO7zbzPpATJJFSJxDS5XLuvenlubPvvjBrvRBSI1BSpNTQLlLQqlUNsBhQ9OC"
        "YOyunelyU+BHRp4LD3pETJReQszIs/nNvPlESZhLQalDTpRCS5S3pe9xUeNDTpTSwfpuUd5JRqK6pfRmWcCfj+JeQc5IRqFXO8PWx/tF"
        "SJqWefC7qPNBSpBDTpTJtvjYyPvQvvp8aNZESZipkPJGS5pHRaDEs/VETJZxUeJRPLcXirvcAAAAuXRSTlMA////////////////////"
        "////////////////////////////////////////////////////////////////////////////////////////////////////////"
        "////////////////////////////////////////////1fgSWUK5iJnmCC6wjfbu92KHcCEgtUL5SZ8kO7L1FtjBZ/VUeZh53d9h9iAN"
        "G/TthT5R9imG0jTgv4wtKUgAACApSURBVHja7Z2NX1LZ9v8rAUGzLDJKS0XzKIp6EBUkMfAZQVHRzJSyCMtQUUTNrCYzp9S6Xat7K6ca"
        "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"
        "TkSuQmCC"
    ),
    "cielo": (
        "iVBORw0KGgoAAAANSUhEUgAAAIgAAAFLCAMAAAA6bzTOAAACK1BMVEUAAAD////+///+/v/8/v/j/P/n9f3M8v/H6v7G5Pu65v+54v22"
        "3/uz2/qu3f2u2vqt2fmo2/2h2v+s1vmn1fqi1/2i1Pqb1v6Z0/2R1P+R0v6hz/iVz/yP0P6Nz/6fy/eSyvmRwvSJ0P+Izv+Hzf6HzP6D"
        "y/+GyfyCyf+Ayf9+yf99x/+Fw/h9xPx6xf53w/90wv9zwP6EvPV3vfmCtu92tvRwvv5tvv9uu/xvtfdpu/9nuf5nt/5jt/9mtPphtP5f"
        "tP9fsv50rvBorfResf1frflbr/1arf1arPxZq/trp+1fp/NYqftZpvdloetgm+panu5Vp/tUpfpUpPpTovlSoPpToPRQn/hOn/dRnPRO"
        "nPhOmfZRmO1MmvZKmfVKl/VVlOZMlO5KlfRHk/hHk/BKkO1GkPFKjOdGi+xEkPBEje9Di+1EietAiOs/hOJCfdY1f+YzeeAzddkvctot"
        "ct0sbtcqadEoZ9AlaNUmY8wlXsciXskjXMQiWsMhWMBAUZTE6Ps1UaC03vk7T5ghWL4vdN41et+r1/c+R4g3UJ2dy/IlWr+by/JAVJo8"
        "guOz3fokW8M1UaBAUZbA5/stW7iy3fpDj+s/TZI9T5YkWsE5T5qv2vgsa9I/T5Y9T5dqo+QvVKugzfG44fqHwPU3UqAoV7c8T5e85Ps5"
        "UJt8rOFnq/E1b810quSSwuxRne6x2/io1fgGFXovbdKYzPczUqWv2/lWjtoxdNul1fjRv1jfAAAAuXRSTlMA////////////////////"
        "////////////////////////////////////////////////////////////////////////////////////////////////////////"
        "////////////////////////////////////////////FviMmE/475deB27n2FEmw/mHgx3tsYbsEDrqY8+UCzCXo67a93i/ReRZevZY"
        "Z4DzuvUgsyiYkT3gQF+/1HQAACfSSURBVHja7Z37QxPHFsdBUhLYRNREa42YxBc+eIYEgyLIQhAS8gBCMBBoomBQSAgYUIrWd6uleCta"
        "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"
        "kJIuA4oAAAAASUVORK5CYII="
    ),
    "cruceta": (
        "iVBORw0KGgoAAAANSUhEUgAAAFQAAAEwCAMAAAAep6YLAAABm1BMVEUAAAD///////79/f/5+f3k4Pvb1/7U0PzQy/rLxvjHwffEvvbC"
        "u/fAufe+t/a9tva7s/i5s/K4sPe1rPm0rPKyqvOwpvmvpvKto/arofmpnvmpoPKmm/mlm/KjmfWhlviglPiglfCdkvebkPecke6ZjvaY"
        "jPaYjO+VifWTh/WUiPKTiOiRhPSQhOyOgfSNgPOLfvONgfCMgeaKfeuJe/KIevKGefGFd/GIeu2He+OFd/CEeOWEdvCDde+Cde+Bc+6C"
        "dOyAcu2BdOF+cex+cOp9b+t7bup6bOl9cN98beR6beJ4auh2aOd3aeF1Z+FzZuRzZd5yZOFxY+BvYuFuYOBvYdtsX91rXdxpW9pqXdZo"
        "WtZnWddoWNFlV9RjVNNURMhOP8FMPL5KOrlIOLVGNrO/ufRzZeB1adVSQshGNrJ7buFnWdbJxPhJObdENK68tvTEvve9tvVPP8BLO7rG"
        "wfdRQsV1Z+GkmvDQy/nJw/hQQb7LxvmglurFv/fEvvfCu/dPQMKajupqW9tGNrJNPr9NPbylm/DCvPbDvfZZyqsKAAAAiXRSTlMA////"
        "////////////////////////////////////////////////////////////////////////////////////////////////////////"
        "//////////////////////////jED/XX81vSWPl4oVumlvi9k1T5uC/m+cathNot6enrgTy3lttkeegAABw5SURBVHja7Zz7XxJp+8f1"
        "WwzMgLAYRkWk4KgoeCI84FlERfFAKoqiHHSL3U1302rbcjtutf3Z3/u6T3MPIDPW/vhcr/Z5kuT9uu4ZZkY/n891NzWxqpw/O33xV4N6"
        "fPrsvNJ0naq8v5QskmS9smw2qyRJl++vgT2/tEg2WbGL5cDVAuXE1WKXJcvluVnmN0myKQ6BwkguXD+hakXlcbsUq/TNHPOdxao4WqqY"
        "QOVIDPV42to8Tpvlnak+LVZ7S0t1mxxHumxtvdXW1ub1et2yxUSv55LIdAkwirtFCpB3fD6vxyYZHtfKpaQQJkL+VNUcr9uo7iCkz+/3"
        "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"
    ),
    "perla": (
        "iVBORw0KGgoAAAANSUhEUgAAAEoAAACqCAMAAAA9SinBAAABNVBMVEUAAAD////+///8/f/6/P/7+/76+//5+//6+v/5+v/5+v75+v34"
        "+v75+f/4+f/4+f74+f34+P33+f/3+f33+P72+f/2+P/2+P30+P/29/719//19/719v709v7z9v709f7z9f/z9f3z9fzy9f7y9P3x9P7w"
        "8/3v8v3u8v3u8f3t8Pzr7/3q7v3p7fzm6/zl6vzk6fvi6Pvh5/vg5vvf5fve5Prd5Prc4/rb4vra4fnY4PnX3/na2fbR2/m/y/O2xPCw"
        "wPGtve6puu2lt+uDldVUW7QkY8NYRsE+Sqimt+y3xu3y9Py2xfL3+P2svu74+f3k6fr29/2itOra4vanuO7J1Pbc4vjJ0/H5+v3H0/fx"
        "9Pzf5vn19/z3+P3c5vzL1Oz3+fy0xPLV3vWsvfGktuykuO2xwfCcl8dDAAAAZ3RSTlMA////////////////////////////////////"
        "////////////////////////////////////////////////////////////0CX2oKVhzFrs+CiZqNEW+e2Q62KaGwrV0jT56FeOfEBD"
        "DgAADFhJREFUeNrtmn1b2sgahx0SQJAFG7NBwKQIeSEJCQFBBCUIhK2ttpW2W/u67Xa7/f4fYZ+ZvJAgdonnOn+c6/i7NApmbmYmE3xu"
        "x62tIH98ev518W6DLL4+//TH1t359nmBEEpQGyQBJy4+f7sD9OXDO4R2dot7kbChFIOUirXiHkLvPnxZR3r9ElE7j/ZWsw5ULFYqPC/U"
        "ijR6+XrN4BZoF1rmctlszkthNYwflitW+ENRrBXR4tYgXy9Qbm+vkF0blxtCA6vEC6Ioi8Ba6deXr2iXZYGUwknfTfT6CqyKUBeVhlxE"
        "X6Pz9QHtFIs+yUs6fScPWFyFB5SqKUX0ITI8OlksMYUIyaWlM6vBqDxBibKiabqykwoP8TNiKyUmt4KCZiFEPp/3QIDKk17JDU03dBF9"
        "Dq3xBVXjOUBlIt2BlehzfimlEgmKZTxQngGUIMqqZhiGRi2W6/4T2uMBVchmMgTjtVc0Ne/1KIW4Tk9DiVKehCHTDlOlG4Zp1NCnAPUc"
        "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"
    ),
    "color": (
        "iVBORw0KGgoAAAANSUhEUgAAAEIAAADbCAMAAADu47dRAAAC91BMVEUAAAD////+/////v///v7//ur//P3/+t7/9N//6tb/4uz+4qX+"
        "3pb/3I7x/v329OjK+vG98ef85rn84LD94KT83J781tH815r+2Yz81Y7/2IL/1n3/1Hr8z+H6zcf6xtr6wNX70Ir90Hv6yX//0nP/0HH/"
        "z2//zW3/zGn+y2j9x2v/yGD9xGP/xFj7wGL/wVL/vk+07+Or7uCh8N+g7d6Z792S7tuF7deg6tyb5diN6daM4dKB6dN56tJ/38106dBv"
        "585u5cxn5cpl4slf4sdu3she3sVX38Nk2MJez7xR3cBO2r5K2r1F2LtG1rpK0Lg/1bc807U70LQ20LI0zrAzza9FyrNExLA3yq83w6wx"
        "y64vy60xxKstyqwsyKsqxakqwqgqv6YlwKX8vNP9t9D8t4r/vUz/u0v9uEv/uUj+uEn+t0f/tET8tEb+skP9r8v+qsj+pcX+ocL+nsD/"
        "nL/9sEL9n5b9rkD9qz38qDz9ozX5udD5sMv5tIn5tl75tVH5r0z4q0z5qj/5osH4pFf4pTz5ojj3nTX1qZX1ojv2nF/2nDVHuKIlu6Ii"
        "u6IfuaAXsJoUqJUPppQQoJAOm47/lrv7lrr9krj/jrb5jrT+ibP8hrD9hK/+gK36kCX7fqb+eqn6eaf7dqX8c6P4cqL6b6D6a535a5z5"
        "aZv3apv3Zpj2YZXyjbHyf6jwgyHyc6DybZzxZ5TxYpTxX5LxXpHxW4/uWo7uVYrrfS/oehzqY3PrVYnoS4PiUmTcOXOgUHfRMGrkXlCw"
        "7uLwhiMQoJH6x9vZN3G38ub81ub5lSv74av7zN+u8OPyaJn4uVcZqJfskC/y0sHkzLvSMmvcPnfoZkzpfSDpehzxiib6xNn857b4rkIO"
        "nY4ZqJb4sEb97sHxiyay8ONd2MH85bLQL2n8463xa5vH4NAOm46cnYWy8eQ6ybAvwqr747H6wdcVppTWx7PK1MLwYpXE9+36x9v7yNz9"
        "6rr6z4bmdhsfr5vcP3i08eXiSoFerlSyAAAA/XRSTlMA////////////////////////////////////////////////////////////"
        "////////////////////////////////////////////////////////////////////////////////////////////////////////"
        "////////////////////////////////////////////////////////////////////////////////////////////J/ah8brv0vfu"
        "+NSR0/KZYlw02J0UkNQ0kdSVRDDO9lC6952RkfVP2QvoyOu66yUUJ5r29Z3l+fFYOp1YzX2zBgAAFvBJREFUeNqdmHlQk9fex4OleEnf"
        "erMxKW+bCch7rxUFSertBdMba1uUuIGCKIsK6NS4UVrrqJAhQIoMw4iALe5UZFEwkVWYDgxTq0W9aqlL3VqrrRtSi6VWrlb/eH+/c57l"
        "PBBc7tcRQnK+n+e3nPPkOUcmG0qnT9349VL/FVD/pV9vnDotez7dvnXt0pXhw4d7g1TwH15euXTt1u1nBvTd6AePCqTmBa/hrf4bfc8E"
        "OH3tynBvdL/0koaXj49GAxzv4VeuPT2h324gAP1EPIFKA7FcufHbkwmn+hEAThHA2bVEGrVqeP+pJ1XxGgtABJr/hxMQfH21PlDea0PW"
        "te/S8IEA3v7yyy+/4kul1aiGXxqirKf7gUBip37RDX4iAPj7+/tqIRm3VT19ZbiKZP+SRrg+Y3/lf1H+RFq195XT7gjeKo0P1wHBL3ip"
        "Xn115MiRAQH+vu4YfZAFab+GFpDzi17Qa68hARkB/hrv/gH1uA2V5LvPVU/wv8r5USMFhnr4JWlfrpEYBIAYP2N/7f9AfyOijGuSGQV1"
        "0GoZgFs7BYwaNSowMDAgwFflzcyx3/q9X4KJw6cwhB8Af//7KEpAiFbVL871G8PVQCBdoBEwdtaPhNdfHz2aY2iG3xC6cUXlQwgU4O7y"
        "IgAIo8eOHRscHBjor7rSJ9RSDbOfFIFEwLoF/yji5wmAAIjW+5oQBBB8uRDc2XnAaNSYMWMoITg4gA8DKoHLRwqgTu7yo0aN5jWGiENA"
        "GKQat/tJEL6UwF+bcIibRE9InB8UFBSUCYIw+nF+3VKpff0FAon8b6Nf8UJ5jyb+14NUXi/CP58gARAUNM4OjECN6hbJQ4OrDwk0frze"
        "2L94oLRBmP+YkZ74h1dgkAAIGjfObrdnBvuSTC6ptEiAFQQAvmzjAjxRL44dA9GPU3l4wj/tyqAgDgCEEDsyAlSXYJGrVBjESCQIdR8b"
        "nKMmNs04uOxIT3zpnWMPEgDjQgjCHqhWn5adUqn9A0ZyhNf5ugdn2V+kYQSNCfEmtOCcEJZgtZIwtKpTshvePgEBlPC62LWgzHx/YlSH"
        "jKMvVPn2EM6PhPetVmtWVlamv+qG7FeVlgRBCGPEttnzycW9Aq1/8YBwvLJzrOM4hQBhidW6EhD2ANWvUE1fjAIJYxhCkD0nk5RAHUBr"
        "mWcPkRCWrVwJDHsg1LNf5Q+Iv40KHD2G6Tr2PQ8r6uGFNfH4S/5qawi1h7wPslqXE0RWoLpf9m9AICFwrGiniJxscJPp4ekRuN66JIQK"
        "CRAEIFZnZ2cFq/8NiACy+sdKAIAIseaRQpJaFmRZ3+f9QFhCCKuBEfwSixA6xqVsXU0qChCvT3JXLnmf8wNgyTKCyMmRIMaOZe0E8b51"
        "PVYUa1mwctn7IoAjACInW0xkLCLGMV1DWbMK1JjIX/NzIAjODlq6bDkNQkD4IyKYEkJYLbHmaT28YGrnr1y2RNDSZZRAEYGA+A8i4PYR"
        "xPq5mK3rKSJXQCwFEULq6jUEEaD6DyB8kQAIxsznna7FRLxzVi5dspTYUUBYwRF4hI+IYEpGJCJELV++AmMARG5uTpYvIL5RqwMQQdYO"
        "40ZZByGWg1ZADKsJITcn00f9jewbHxUiMpHAuIkBEJ5enp6AWM7ZESAScnOC1VpABKh8gZBpx1uAlTdTLYMoQIhYLgA4AkFAKQK+kf04"
        "VqUJhDup3Q6EZcuWLpUg/F8EqXJXruDsLCE/P9euVQf/KPvRCpkQhB0Ry5myLV+xBsaBclJX8P5USliHhPxcyMP6o+z7FQEqbTCPWC7R"
        "itU5eQUFBblrUgUCANasXUsJ+dn+qsAV38u+Tc2CnlDEShQNmYadugY7l7M6VQDwhPXrIYhMjSYr9VvZhZy1WFBEZCFhBatUnACrCSGV"
        "A/AEQGAx1+ZckMl+XGvFMBABjNTUFQMgnKgfATyBBLH2R/gq+j41nVSDIlbDWOpB+wqpHwBIAMD6PFqJdanfA+Lq2vWrsSmIyFrtVmvW"
        "MABKyMvPCVRp1+SuvYrf7MfWpWeqIJUsDoHZS72cHwBcCKD8TI3anr7uGHlyPLduPaTiE2zPys7OzlkzWGupWEBevt1XFZi+ft058ohy"
        "8Fheerq/SptJEERrB2kdDwACTBUshH96et6xg/RJ6VB6Xvparco/M5tj4PgB9nXr1nMASoAOrAPbIe5x7eCxgrz0NRrK4BFSrRcAPMFn"
        "bXpeAR8EhlGWnr7GR+VLGbm8RC8LKMi3+yMBTIeER9fvjpWVpZet06q0gQJi/QDl8YCC3ExfyAIMZce+E5+gr5aVleWVQU01AZnZBJE/"
        "wCwA8rMDYRalw/Cysqvsc/yhMqJgFSyX7Gy6Dlk358cQ/NXqYDr6kHQ/cp6+m62Fhx6oCL1PDATAsgjQqHxz6NjzA/aJB4/R98syNQAJ"
        "tlNIAav8bARoMrmBYjd4XThWth8/2V8AD5NqbUDmJwwFliX4fdUqTXABHVV27MLg/R0y8OP9+wug5EDxD4CbWeYn9k/wMRd2hfCIm8kP"
        "cUsAxgP4jFN+pr+GnBzghpEcHGj8M/OFj8seXHC/1z14XmTAsPzMQLg4yD8gMDNf8tH5g0Pu2Q/t3/+FMPCLL75w8xIHHHrSWcjVBzic"
        "iPdKX8IfD64++fThu3MixJ32Pzj33VMPQS4cGhqy/8GhC890FHPw3Pkv3FD2f3H+3MFnP1G6eu78AyngwflzV28/58HUwW/PHTr/gOj8"
        "oXPfHpQ9v06fuvj18T+Ogv44/vXF/+Jo7P7xo3KJjh6//zxHYxd75V5yuU6n1/tR6fU6HWB6Lz7j0dj9o15o9/NbhMrg5acHytH7z3A0"
        "dhEBemrnEItRNpuNUI5efNrRWC8A/ETAokWLF/MEVAZAep94NHYfKuDG/wHI9gEQ0hAil98f+mjsuJecSYHxo9KIPkyz+enkx4c6GuvF"
        "EDJYgMSd9iHIAcqAZNwfjR0FQkbGQD9jpwCQTS//47R7wqLFGVIA4/7wIxTHSPNzw+jrleszFi9m82f8xP7RKqrS0lKHw0/eO/Bo7Lhc"
        "l8EC3Ng/JiqlAsZxaV/uA8EmATD+VYL/s88+K+UZevl9yYyCOthsAwAfDfYTwubNm7du3VqappOzR2O9cj+b7YPBgAF+0GYKQIZN3ivO"
        "9YtyPRC4GjL2jz+W+ilhCyE4naV+8otCN45CIT4QIpBcnfVTwBZEbN/udDoduqN9Qi31tjQmBNE+0I+ALVu2bduOcm7N4CsKQdjS0ihA"
        "9H8m0WYRAASKcIlhQCX4SQwEd9cmv7ZsYQg7dux0uVzODFqN271y24ccYRXrF15v3rZty2YRQAmfA8Ll0PWSozEIwkHbuIpp3mdyL15y"
        "+aLN23k/R9j5OTKcfvJbJI9FDkQwAAx7s5cHI6+0HRxAIJSXA8NGMjkutwGCD2EzV7htW708XnjBg0SBJzGeH+0UAARRDqpzleqOwyLX"
        "6WD1IkFsPGj7dkCIUXh6yHdu5/wAIITKyro6p15/GpaHn8OBM4kQhLLvcJEo9A6bTY8pvfBC6S4BsHPXrvLy3Yhw2XSnoBQZAoGzY9Y7"
        "EeHp4Wpva293kvMcx25qJ4Rd5bspwgHF+FpuKyXtIyFs48UhShvr6xsbvXDzX1q5cxChrq5U97XsuC4Nlz8hCIBt2z+nCGdTZVWzE0/7"
        "vFwVAgARFZWV9fX1dU6oZ6/OUUpuAkzbIelyirBtXbXKRl75NZbvonYUBlFFEb2yPzgEnbk7OO0sL2c74umlb6jfvYshVFBEvVP/B4fY"
        "zAIwXA7Bz4u/uloqd7sh1LsoYiveiQhhp6DddUwUeLjlqGEIuyuqqvbU1CDCjyJASBABO3dVVJJ5AU8JOjlOCw+PrVUCAIKoqqqpqW1o"
        "EKKQEOjAijo6Lzra29vr5FAMD101tQOgggbRAAingNhOCGK9dlVShLOtsbml3YmnW167K6SEWh7Riwi4B0kJAqIZ8m11eXjCiiuvon4k"
        "AKK2obGxoX4rNLVXZ0PCDilhVxWHaN27t7ZJTxB11RUVIqGmthFU7yCIDBqEhLCbIGCZwfeTnxyq6ekpb6ziAQKhsc4GiJt6fSkG8fnn"
        "u8q5cqGqBjTVy6P0QBVL4BAZ+puym4t1ju0uF96FykXC7up6L7Iy6NyCauraaquoqvfsIYSmpqYGp94GCIcuDRECgea7p15y4/PIaDtQ"
        "U80RanhCU0OpbtVN2cntukVOguDdHIK5/epsde0tDTXor67esxcI+xqbmpubm+ps+h0nZScrMnSlLhcGUVlRyROqqhubWtp4wfRqaazd"
        "U10tIbQ0N0IeFSdlv1eV6mwQBt7IKmmyWLLq2maB0NbS0sQR9uyFJhPCgZaWZmjp1qrfZY+r66AngKgUECRjrmuYcmPjvtq9SNhLARyh"
        "pcnl51dX/Vj2Z8M+h87mctXVsQQsGkbMae9eAQCEJkpoaXDoSvc1/CmTnaytxDDwRli1B1Utivy9l5ipnxIOEAIGUbn3JHwV/V7dBNUg"
        "iPqamhpomYQi8TMhtLRgJRqrfwfE49rmmgydAxiwooBRs3eQ+Hz2AaGZEKDE2I6a5trH+M1+sqnZpdM7KUJInrXyfgIAQisQml2L9OXN"
        "TSfJk+PZfS3NpboMJyIaat1rHwtoxT7DAtva3LLvLN0K3mw70JSG5QBEQ0MjjkYXGjkz9YuANiyEo/lA201u4/j7AcgMy4EIMhn2SQVz"
        "A/0EIBBsjQfaDvzO70hvtre2NixCBkE0sWomOsACgACJN7a2td8Udq9nW5GRoUsjDMEnmMk8aG0VCHUOJIDprHhc0NkO3+BNNlgs9Yjg"
        "fIKb2lu5FdMMTwS2ZvzK72QOER63o1odOr/SOmA0t4hq5cUvuQYnlK2VGB6zz/FnyVvtTh0mA+tc6m4VF22jy6HXu+jos9L9yJl2/NJp"
        "b7Dp9FDVRoJoG6SmulI/aAWO7Gg/M/BorJMwOtpdfjo/bM1gRkuDq3SRbpGLG9g56Czhz86ODvgM/jv9dHobLN2GJoHS0tJY73La9LoM"
        "Vzsd1dH55+D9HWEQtbtgsD7D4XSStQdPVPC4jW856tr5Me4ILKOjo83l8NNxe38/2KrrMLs28XP3BKjHmQ5G7S11TtiSghwOZ11LO/vZ"
        "maGPxs6y47788ks3L1Fnn3QW8rizQzp6oODTzsdPORq7jpCh1dF5/elHYwfPDg3p6Dz7bCdLB6+f+dINpePLM9ef42jsz+tnOqWAzjPX"
        "/3zuo7HH18+eOdMJOnPm7PXH/83RWN+pEz/1fHUP9FXPTydO9T330dijI/cUEt078uh5jsZO9ChGKBRKpcFgpDIYlAp4q+fEs8XS9+je"
        "CLQbjW+gxhOFjh9vRMy9R0+H/HYCAQZqf4OH/AMVFmo0AOTEU47GbvUAwCgFEP8/3kSFhQKk59aTqvgIKsD632Dsb05AEcijoY/GjoxQ"
        "sCmIbs4PMpnCjErFkaGOxnoghPHjB/knTPgnp7dQADEoetwfjd0TCYL/nxI3kdlsmmBQ3DvtlmAgHSQAennW/i9OZpTJ6IbR16MwQO1p"
        "/ZnrM+Z//WsiFWX0DDwaO0IIfP0nDPJT89tvvz1p0qTw8HBkHJH25ZFCOX4AwI2dAJAAMhkUjyQzSqEY/+abDEDwT2T8BPDOO+++SxlK"
        "BTPHfutRGPn+s/Gz9rfRjXoXFRERHh6m6BHn+gmFIWwCPwU4/0S3fgJ4b/LkCJDZqDghdOOeIhQmHgd4a/DlJf73gEAZJuW9PqGWRjp7"
        "KYC1M/53qJ8SCARSecQHoQzjCQTAmbnqsdenhClEFkuEmQ/jBBcEhsD07p13BtsFwNSpU6cBI4xW43aPIuytt2gSEwe433vXnR8I01AW"
        "i1nRQ47GFAYTtwomMqWHi78zxTiCaNIUUoEpPGAqQURGWiKMZG6cUIRSwsSJnP9d/tqTR9Dt4fhpgp0AkDA9EmQxkUyOKCaYzQKBDXyq"
        "eRiVYhrrR8L06TMRERmuOAL9UCpNsPQgCQJ4T9Tk6QaPYRjEsGHh0wU7DWH6TIqIMBr6oBRGvAMAYRLTN9SUqSMAAZBhHqFRwvUJAAjA"
        "iI2NtIRBMaAUSJjEEZiqTTfTIODniJnTGD8hREXNjgUGFuMnRZjZPIkSJjNVmzJlJuQxzEMxAn+GR03l7dOnz5gxAxCzZwMj0qz4Capp"
        "ImsXCZKyT5tGzGYF/jTOmibYkRAVNWs2YYQrj8h6lCZKoCFMFRRlRu+wuWH4a8TMmbwdFBVFEPPmxcZGGHpkXynNBIEE0Q9RzyJ5jNgY"
        "QWoaPnvGQAIg5sVajF/JvjKYWcI0XjMiSR7GwrnktyGGBfCEeXNFRMRkfuJzJZs+y0yuHpGSQqOJjBL8QJhFCQICbx+Tp0hLPiNaSZyW"
        "yFgTYZljZkZFMQSCiJtHEEozT5jOVgzzgCnhBfObTA3lHBEgEABhYBEMYMbMaH5eefCzK3I25yeEGCAkxsXFRQACmgoIEgRMGAERoyRB"
        "cEKGOYH6kRAdPW9efCIiwpU9gJgQEWGxAIEAoriK0zzYMJQJfASzo2NikACMuWZA/KwMBQIEMZNMfE4JtB+muRbQXBpRZAwHAMKceIqI"
        "NRl+lv1sMIZbMAqWEBVP+xFXtBFUEk55C2aBPZohJMZFhhoBEao0AyIykiPMgoyjoiNHYAmUG8nA5Djyl2J+tEhISExMAoTFEPaz7I5Z"
        "aRIQXL1mzefmQiG2Lj6xkGZiSZAQkpIS48xK8x3ZnclYDHILEgiz5hvwsiPmLoxB07zCcDI/zAvBHzNnTnzC/AULk5KSkxJjwwxT7sh+"
        "mYmZcITZVNFzYmPngpLiaeSJyfhX7LwEAuAJycmYR9Qvsq5Z4cowgojl/KA5CwuhjCmJcygiPgn/LFwYzwE4QjK0NHxWl+xhdKzREM4j"
        "ormK0YLHz8HUY2Li52PmCxckAIAhJFqMxtjoh7LLcQuwoECIJQSSPVYMNCeGimS/YH5CAgHwhGQoZviCuMsy2S/xNAxAQPljeJdE8Xj5"
        "hPkgACAhJYULIv4X+Crqil5IqgH3Y2zhnDmD3GinBAQsTEoBbYBKmJQRC6O7APEwIXkeNIVHxEuUkMDYKQAJGzZsSIZFGhafnPAQv9nv"
        "JKVEKo3hkTwiYYDmi34+BERYQg2RKUl3yJNj14LkFEwFpgLeBBKxcowWCHYGsCE5FtJISV7QRR5R7t7ZkJJigq7MnQs3AOjlAokW8iIp"
        "pKQUFiIBpoQZYHfu0ielLng7KQwZFLHQnVI4fyEikBCWVFiY0sU9rl2+A3MvMVRgJKFEM724AAAEEAxhiWC6c5l/auwqLNpYFMcxOASG"
        "LZpFPxJiIQYgFBV2iQ/xh4uAkRymDIsgDDL33NqRkBgJhUsGQ9Fh5kH+YRFqoxl7CwwWwbo3Yh3iImAWbSSGh+xzfFdRMb5nMZBkKAN7"
        "x/o3YghxkWaDwYJji4u6pPuR7qLi4qLikrgwpdEMEB6xQeKHHMxGpSmupAhHdw/YJ949XFxSXFxcUmQxCpANGxgKTmmLOVQZaqEDiw/f"
        "HbizuswxSjYCxBAWTvPhKGCfGxluMgKgCEch4fLg/d0Ph4s3EcimIovJABQTfDlE4g0w1mIJN8P21GCKLOKGFB/+wd0uE+LYtKkEhsDP"
        "ZAtckuz9Q0PJwYHBaLJsKNm0CeOEn+5iIPXoBjeqeNOnn24qioNHfVNYWJjJZI6IjCva9Cl+QD/vvjvknr2rZJOoT0EDXxGVdD3pLORh"
        "d4l0+ADBhyXdD59yBNN1GCFDquRw19OPYy4/AQKAy890FHO3q3uTG0rJpu6uu89+ovRDV/dhKeBwd9cPz3s0dvlhV1d392FQd3dX18Oh"
        "E/h/2lQbuN72vrIAAAAASUVORK5CYII="
    ),
}


if __name__ == "__main__":
    ventana = tk.Tk()
    app = Aplicacion(ventana)
    ventana.mainloop()
