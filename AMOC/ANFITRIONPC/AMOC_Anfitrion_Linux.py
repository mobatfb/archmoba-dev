#!/usr/bin/env python3
"""OmniControl para Linux. Extrae el ZIP completo y ejecuta este archivo.
Al iniciar se ofrece instalar las dependencias que falten.
Usa --diagnostico para comprobar el equipo sin abrir dispositivos ni publicar enlaces.
"""
import sys
if not sys.platform.startswith("linux") or sys.version_info < (3, 10):
    raise SystemExit("Se requiere Linux con Python 3.10 o posterior.")
import argparse
import ctypes as ct
import hashlib
import os
import re
import secrets
import shutil
import socket
import stat
import subprocess
import tempfile
import threading
from contextlib import contextmanager, suppress
from pathlib import Path
from queue import SimpleQueue, Empty
from time import monotonic
from urllib.parse import urlsplit
try:
    import tkinter as tk
    import AMOC_Anfitrion_Windows as am
except ImportError as exc:
    raise SystemExit(f"Falta {exc.name}. Instala python3-tk y extrae los dos .py y herramientas/ juntos.") from exc

MODOS = am.MODOS
avisos = SimpleQueue()
PROGRAMA = Path(__file__).resolve()
DATOS = Path.home() / ".local/share/archmoba-omnicontrol"
_llave = None
_cerrojo = threading.Lock()


def sesion():
    tipo = os.getenv("XDG_SESSION_TYPE", "").lower()
    if tipo in ("wayland", "x11"):
        return tipo
    if os.getenv("WAYLAND_DISPLAY"):
        return "wayland"
    return "x11" if os.getenv("DISPLAY") else "ninguna"


def escribir(ruta, contenido):
    ruta.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=ruta.parent, delete=False) as f:
        temporal = Path(f.name)
        try:
            f.write(contenido)
            f.flush()
            os.fsync(f.fileno())
            os.replace(temporal, ruta)
        finally:
            temporal.unlink(missing_ok=True)


def llave_local(crear):
    """La clave no se guarda junto a la base ni se entrega en argumentos."""
    global _llave
    with _cerrojo:
        if _llave is not None:
            return _llave

        def secret(*args, entrada=b""):
            try:
                return subprocess.run(["secret-tool", *args, "application", "archmoba-omnicontrol",
                                       "perfil", "linux-v1"], input=entrada, capture_output=True,
                                      timeout=15, check=False)
            except subprocess.TimeoutExpired as exc:
                raise OSError("Desbloquea el llavero de Linux.") from exc
        r = secret("lookup")
        marca = DATOS / "llavero-v1"
        if r.returncode == 1 and crear and not r.stderr and not marca.exists():
            valor = secrets.token_hex(32).encode()
            if secret("store", "--label=OmniControl", entrada=valor).returncode:
                raise OSError("No se pudo usar el llavero.")
            r = secret("lookup")
        if r.returncode or not re.fullmatch(b"[a-f0-9]{64}", r.stdout.strip()):
            raise OSError("No se pudo recuperar la clave de OmniControl del llavero.")
        clave = bytes.fromhex(r.stdout.decode())
        huella = hashlib.sha256(clave).digest()
        if marca.exists() and marca.read_bytes() != huella:
            raise OSError("El llavero no corresponde a este perfil.")
        if not marca.exists():
            escribir(marca, huella)
        _llave = clave
        return clave


def proteger(datos, guardar):
    from cryptography.hazmat.primitives.ciphers.aead import AESGCM
    from cryptography.exceptions import InvalidTag
    aes = AESGCM(llave_local(guardar))
    etiqueta = b"omnicontrol-linux-v1"
    if guardar:
        iv = secrets.token_bytes(12)
        return iv + aes.encrypt(iv, datos, etiqueta)
    try:
        return aes.decrypt(datos[:12], datos[12:], etiqueta)
    except (InvalidTag, ValueError) as exc:
        raise OSError("Datos dañados o de otra cuenta local.") from exc


def carpeta_inicio():
    return Path(os.environ.get("XDG_CONFIG_HOME") or Path.home() / ".config") / "autostart/omnicontrol.desktop"


def crear_acceso(ruta):
    def citar(valor):
        if any(ord(c) < 32 for c in valor):
            raise ValueError
        valor = re.sub(r'(["\\$\x60])', r'\\\1', valor).replace("\\", "\\\\").replace("%", "%%")
        return '"' + valor + '"'
    comando = " ".join(map(citar, (sys.executable, str(PROGRAMA))))
    escribir(ruta, ("[Desktop Entry]\nType=Application\nName=OmniControl\nTerminal=false\n"
                     f"Exec={comando}\n").encode())


def consultar_dns_actual(url):
    try:
        host = urlsplit(am.url_de_tunel(url)).hostname
        if host:
            socket.getaddrinfo(host, 443, type=socket.SOCK_STREAM)
            return 0
    except socket.gaierror as exc:
        return exc.errno
    except (OSError, ValueError):
        return None


def ubicaciones_disponibles():
    home = Path.home()
    rutas = [("home", home, "Inicio", False)]
    for clave, nombre, carpeta in (("desktop", "Escritorio", "Desktop"),
                                    ("downloads", "Descargas", "Downloads"),
                                    ("documents", "Documentos", "Documents"),
                                    ("pictures", "Imágenes", "Pictures"),
                                    ("music", "Música", "Music"), ("videos", "Vídeos", "Videos")):
        opciones = [home / nombre, home / carpeta]
        with suppress(OSError, subprocess.SubprocessError):
            salida = subprocess.check_output(["xdg-user-dir", "DOWNLOAD" if clave == "downloads"
                                               else clave.upper()], text=True, timeout=1).strip()
            if salida:
                opciones.insert(0, Path(salida))
        for ruta in opciones:
            if (ruta != home and ruta.is_relative_to(home) and ruta.is_dir()
                    and all(map(segmento_valido, ruta.relative_to(home).parts))):
                rutas.append((clave, ruta, nombre, False))
                break
    import pwd
    usuario = pwd.getpwuid(os.getuid()).pw_name
    for base in (Path("/media") / usuario, Path("/run/media") / usuario, Path("/mnt")):
        with suppress(OSError):
            for ruta in sorted(base.iterdir()):
                if ruta.is_mount() and ruta.is_dir() and not ruta.is_symlink() and segmento_valido(ruta.name):
                    ident = hashlib.sha256(os.fsencode(ruta)).hexdigest()[:12]
                    rutas.append(("drive-" + ident, ruta, ruta.name, True))
    return tuple(rutas)


def segmento_valido(nombre):
    return (isinstance(nombre, str) and 0 < len(nombre) <= 255 and not nombre.startswith(".")
            and not re.search(r"[/\\\x00-\x1f\ud800-\udfff]", nombre))


@contextmanager
def ubicacion_archivo(raiz, partes):
    if (not raiz.is_absolute() or not isinstance(partes, list) or len(partes) > 128
            or not all(map(segmento_valido, partes)) or ".." in raiz.parts):
        raise ValueError
    flags = os.O_DIRECTORY | os.O_NOFOLLOW | os.O_RDONLY
    fd = os.open("/", flags)
    try:
        for nombre in (*raiz.parts[1:], *partes):
            nuevo = os.open(nombre, flags, dir_fd=fd)
            os.close(fd)
            fd = nuevo
        yield fd
    finally:
        os.close(fd)


@contextmanager
def abrir_archivo(fd, nombre):
    info = os.stat(nombre, dir_fd=fd, follow_symlinks=False)
    if not stat.S_ISREG(info.st_mode) or info.st_nlink != 1:
        raise ValueError
    with os.fdopen(os.open(nombre, os.O_NOFOLLOW | os.O_RDONLY | os.O_NONBLOCK, dir_fd=fd), "rb") as f:
        yield f, info


# X11 y el portal de Wayland emplean símbolos XKB.
SIMBOLOS = {"Esc": 0xff1b, "⌫": 0xff08, "Espacio": 32, "↵": 0xff0d, "Enter": 0xff0d,
            "\n": 0xff0d, "\t": 0xff09, "⊞": 0xffeb, "Ctrl": 0xffe3, "Alt": 0xffe9,
            "Shift": 0xffe1, "AltGr": 0xfe03, "←": 0xff51, "↑": 0xff52, "→": 0xff53,
            "↓": 0xff54, "Izquierda": 0xff51, "Arriba": 0xff52, "Derecha": 0xff53,
            "Abajo": 0xff54, "subir": 0x1008ff13, "bajar": 0x1008ff11, "silencio": 0x1008ff12}


def simbolo(tecla):
    if tecla in SIMBOLOS:
        return SIMBOLOS[tecla]
    valor = ord(tecla)
    return valor if valor <= 255 or valor == 0x20ac else 0x01000000 | valor


class Entrada:
    def pulsar(self, tecla, mods=0):
        teclas = (["Ctrl"] if mods & am.CTRL else []) + (["Alt"] if mods & am.ALT else [])
        teclas.append(tecla)
        abajo = []
        try:
            for t in teclas:
                self.tecla(t, True)
                abajo.append(t)
        finally:
            for t in reversed(abajo):
                self.tecla(t, False)
        self.enviar()

    def enviar(self):
        pass


class X11(Entrada):
    """XTest se limita al servidor gráfico del usuario."""
    def __init__(self):
        x = ct.CDLL("libX11.so.6")
        xt = ct.CDLL("libXtst.so.6")
        d, i, u, w = ct.c_void_p, ct.c_int, ct.c_uint, ct.c_ulong
        ptr = ct.POINTER
        self.cerrar_display = am.funcion(x, "XCloseDisplay", i, d)
        self.root = am.funcion(x, "XDefaultRootWindow", w, d)
        self.focus = am.funcion(x, "XGetInputFocus", i, d, ptr(w), ptr(i))
        self.query = am.funcion(x, "XQueryPointer", i, d, w, ptr(w), ptr(w), ptr(i), ptr(i), ptr(i), ptr(i), ptr(u))
        self.flush = am.funcion(x, "XFlush", i, d)
        self.codigo = am.funcion(x, "XKeysymToKeycode", ct.c_ubyte, d, w)
        self.simbolo = am.funcion(x, "XkbKeycodeToKeysym", w, d, ct.c_ubyte, i, i)
        self.key = am.funcion(xt, "XTestFakeKeyEvent", i, d, u, i, w)
        self.button = am.funcion(xt, "XTestFakeButtonEvent", i, d, u, i, w)
        self.motion = am.funcion(xt, "XTestFakeMotionEvent", i, d, i, i, i, w)
        self.relative = am.funcion(xt, "XTestFakeRelativeMotionEvent", i, d, i, i, w)
        self.d = am.funcion(x, "XOpenDisplay", d, ct.c_char_p)(None)
        if not self.d:
            raise OSError("No se puede abrir la sesión X11.")
        self.pulsadas = {}
        self.lock = threading.Lock()

    def cerrar(self):
        with self.lock:
            if self.d:
                self.cerrar_display(self.d)
                self.d = None

    def foco(self):
        ventana, modo = ct.c_ulong(), ct.c_int()
        self.focus(self.d, ct.byref(ventana), ct.byref(modo))
        return ventana.value

    def enviar(self):
        self.flush(self.d)

    def tecla(self, nombre, presionar):
        if presionar:
            sym = simbolo(nombre)
            codigo = self.codigo(self.d, sym)
            if not codigo:
                raise OSError("Símbolo no disponible en X11.")
            nivel = next((n for n in range(4) if self.simbolo(self.d, codigo, 0, n) == sym), 0)
            secuencia = []
            if nivel & 2:
                secuencia.append(self.codigo(self.d, SIMBOLOS["AltGr"]))
            if nivel & 1:
                secuencia.append(self.codigo(self.d, SIMBOLOS["Shift"]))
            secuencia.append(codigo)
            if not all(secuencia):
                raise OSError("Distribución de teclado incompatible.")
            self.pulsadas[nombre] = secuencia
        else:
            secuencia = reversed(self.pulsadas.pop(nombre, ()))
        for codigo in secuencia:
            if not self.key(self.d, codigo, presionar, 0):
                raise OSError("XTest no pudo enviar la tecla.")

    def pulsar(self, tecla, mods=0):
        if len(tecla) == 1 and not mods and not self.codigo(self.d, simbolo(tecla)):
            # Entrada Unicode de GTK/IBus cuando la distribución no incluye la letra.
            self.tecla("Shift", True)
            try:
                super().pulsar("u", am.CTRL)
            finally:
                self.tecla("Shift", False)
            for c in format(ord(tecla), "x"):
                super().pulsar(c)
            tecla = "Enter"
        super().pulsar(tecla, mods)

    def mover(self, dx, dy):
        self.relative(self.d, dx, dy, 0)

    def punto(self, monitor, x, y):
        x1, y1, x2, y2 = monitor
        self.motion(self.d, -1, x1 + round(x*(x2-x1-1)), y1 + round(y*(y2-y1-1)), 0)

    def boton(self, numero):
        for estado in (1, 0):
            self.button(self.d, numero, estado, 0)

    def monitores(self):
        with suppress(OSError, subprocess.SubprocessError):
            salida = subprocess.check_output(["xrandr", "--listactivemonitors"], text=True, timeout=2)
            rects = []
            for a, b, x, y in re.findall(r"(\d+)(?:/\d+)?x(\d+)(?:/\d+)?([+-]\d+)([+-]\d+)", salida):
                rects.append((int(x), int(y), int(x)+int(a), int(y)+int(b)))
            if rects:
                return rects
        from PIL import ImageGrab
        with ImageGrab.grab(xdisplay="") as img:
            return [(0, 0, *img.size)]

    def imagen(self, monitor):
        from PIL import ImageGrab
        img = ImageGrab.grab(bbox=monitor, xdisplay="")
        x, y = ct.c_int(), ct.c_int()
        raiz, hijo, i, j, mask = ct.c_ulong(), ct.c_ulong(), ct.c_int(), ct.c_int(), ct.c_uint()
        with self.lock:
            if not self.d:
                img.close()
                raise OSError
            ok = self.query(self.d, self.root(self.d), *map(ct.byref, (raiz, hijo, x, y, i, j, mask)))
        cursor = (x.value-monitor[0], y.value-monitor[1]) if ok else (-1, -1)
        return img, cursor, *img.size


class Wayland(Entrada):
    """Una conexión privada al portal por permiso. Sin tokens de acceso persistente."""
    BUS = "org.freedesktop.portal.Desktop"
    OBJ = "/org/freedesktop/portal/desktop"
    RD = "org.freedesktop.portal.RemoteDesktop"
    SC = "org.freedesktop.portal.ScreenCast"

    def __init__(self, fin):
        from gi.repository import Gio, GLib
        self.Gio, self.GLib = Gio, GLib
        self.fin, self.handle, self.bus = fin, None, None
        self.fuentes, self.tamanos, self.pipes = [], {}, {}
        self.ultimo = None
        self.lock = threading.Lock()

    def pedir(self, interfaz, metodo, firma, *args, **opts):
        gio, glib = self.Gio, self.GLib
        token = "amoc" + secrets.token_hex(12)
        opts["handle_token"] = glib.Variant("s", token)
        respuesta = {}

        def recibir(bus, emisor, ruta, iface, nombre, params, datos):
            respuesta[ruta] = params.unpack()

        sub = self.bus.signal_subscribe(self.BUS, "org.freedesktop.portal.Request", "Response",
                                        None, None, gio.DBusSignalFlags.NONE, recibir, None)
        try:
            parametros = glib.Variant("(" + firma + "a{sv})", (*args, opts))
            ruta, = self.bus.call_sync(self.BUS, self.OBJ, interfaz, metodo, parametros,
                                        None, 0, 5000, None).unpack()
            limite = monotonic() + 45
            while ruta not in respuesta:
                if self.fin.wait(.025) or monotonic() >= limite:
                    raise OSError("Se canceló la autorización de Wayland.")
                self.procesar()
            estado, datos = respuesta[ruta]
            if estado:
                raise OSError("El escritorio no autorizó esta solicitud.")
            return datos
        finally:
            self.bus.signal_unsubscribe(sub)

    def procesar(self):
        while self.contexto.pending():
            self.contexto.iteration(False)
        if self.bus.is_closed():
            self.fin.set()

    def preparar(self, pantalla):
        gio, v = self.Gio, self.GLib.Variant
        self.contexto = self.GLib.MainContext.new()
        self.contexto.push_thread_default()
        direccion = gio.dbus_address_get_for_bus_sync(gio.BusType.SESSION, None)
        flags = gio.DBusConnectionFlags
        self.bus = gio.DBusConnection.new_for_address_sync(
            direccion, flags.AUTHENTICATION_CLIENT | flags.MESSAGE_BUS_CONNECTION, None, None)
        self.bus.set_exit_on_close(False)
        self.handle = self.pedir(self.RD, "CreateSession", "",
                                 session_handle_token=v("s", "amoc" + secrets.token_hex(12)))["session_handle"]
        self.bus.signal_subscribe(self.BUS, "org.freedesktop.portal.Session", "Closed", self.handle,
                                  None, gio.DBusSignalFlags.NONE, lambda *_: self.fin.set(), None)
        self.pedir(self.RD, "SelectDevices", "o", self.handle, types=v("u", 3))
        if pantalla:
            import gi
            gi.require_version("Gst", "1.0")
            from gi.repository import Gst
            Gst.init(None)
            self.Gst = Gst
            self.pedir(self.SC, "SelectSources", "o", self.handle, types=v("u", 1),
                       multiple=v("b", True), cursor_mode=v("u", 2))
        datos = self.pedir(self.RD, "Start", "os", self.handle, "")
        if datos.get("devices", 0) & 3 != 3:
            raise OSError("Se necesitan permisos de teclado y puntero.")
        if pantalla:
            for nodo, props in datos.get("streams", []):
                self.fuentes.append(nodo)
                self.tamanos[nodo] = props.get("logical_size") or props.get("size")
            if not self.fuentes:
                raise OSError("No se seleccionó una pantalla.")
            self.abrir_video(self.fuentes[0])

    def abrir_video(self, nodo):
        if nodo not in self.pipes:
            params = self.GLib.Variant("(oa{sv})", (self.handle, {}))
            resp, fds = self.bus.call_with_unix_fd_list_sync(
                self.BUS, self.OBJ, self.SC, "OpenPipeWireRemote", params, None, 0, 5000, None, None)
            fd = fds.get(resp.unpack()[0])
            try:
                pipe = self.Gst.parse_launch(
                    f"pipewiresrc fd={int(fd)} path={int(nodo)} do-timestamp=true ! "
                    "queue max-size-buffers=1 leaky=downstream ! videoconvert ! video/x-raw,format=RGB ! "
                    "appsink name=captura max-buffers=1 drop=true sync=false")
                self.pipes[nodo] = (pipe, pipe.get_by_name("captura"), fd)
            except Exception:
                os.close(fd)
                raise
        pipe, sink, _ = self.pipes[nodo]
        if pipe.set_state(self.Gst.State.PLAYING) == self.Gst.StateChangeReturn.FAILURE:
            raise OSError("PipeWire no pudo capturar el monitor.")
        return sink

    def imagen(self, nodo):
        from PIL import Image
        with self.lock:
            if self.fin.is_set():
                raise OSError
            anterior = self.ultimo if self.ultimo and self.ultimo[0] == nodo else None
            sink = self.abrir_video(nodo)
            sample = sink.emit("try-pull-sample", 0 if anterior else 3 * self.Gst.SECOND)
            if sample is None:
                # Los escritorios sin cambios pueden dejar de producir cuadros.
                if not anterior or sink.get_property("eos"):
                    raise OSError("No llegó una imagen de PipeWire.")
                img = anterior[1].copy()
                return img, (-1, -1), *img.size
            caps = sample.get_caps().get_structure(0)
            w, h = caps.get_value("width"), caps.get_value("height")
            buf = sample.get_buffer()
            raw = buf.extract_dup(0, buf.get_size())
            img = Image.frombytes("RGB", (w, h), raw, "raw", "RGB", (w*3+3) & ~3)
            self.ultimo = (nodo, img.copy())
            self.tamanos[nodo] = self.tamanos[nodo] or (w, h)
            return img, (-1, -1), w, h

    def monitores(self):
        return self.fuentes

    def foco(self):
        # Wayland no expone la ventana de otra aplicación. Vigilar la sesión y el latido.
        return None if self.fin.is_set() else self.handle

    def notificar(self, metodo, firma, *args):
        if self.fin.is_set():
            raise OSError("La sesión de Wayland está cerrada.")
        msg = self.Gio.DBusMessage.new_method_call(self.BUS, self.OBJ, self.RD, "Notify" + metodo)
        msg.set_body(self.GLib.Variant("(oa{sv}" + firma + ")", (self.handle, {}, *args)))
        msg.set_flags(self.Gio.DBusMessageFlags.NO_REPLY_EXPECTED)
        self.bus.send_message(msg, self.Gio.DBusSendMessageFlags.NONE)

    def mover(self, dx, dy):
        self.notificar("PointerMotion", "dd", float(dx), float(dy))

    def punto(self, nodo, x, y):
        if not self.tamanos.get(nodo):
            raise OSError("Aún no hay dimensiones de pantalla.")
        w, h = self.tamanos[nodo]
        self.notificar("PointerMotionAbsolute", "udd", nodo, x*(w-1), y*(h-1))

    def boton(self, numero):
        if numero in (4, 5):
            self.notificar("PointerAxisDiscrete", "ui", 0, -1 if numero == 4 else 1)
        else:
            for estado in (1, 0):
                self.notificar("PointerButton", "iu", 272 if numero == 1 else 273, estado)

    def tecla(self, nombre, presionar):
        self.notificar("KeyboardKeysym", "iu", simbolo(nombre), int(presionar))

    def cerrar(self):
        with self.lock:
            for pipe, _, fd in self.pipes.values():
                with suppress(Exception):
                    pipe.set_state(self.Gst.State.NULL)
                with suppress(OSError):
                    os.close(fd)
            self.pipes.clear()
            self.ultimo = None
        if self.bus:
            if self.handle:
                with suppress(Exception):
                    self.bus.call_sync(self.BUS, self.handle, "org.freedesktop.portal.Session",
                                       "Close", None, None, 0, 1500, None)
            with suppress(Exception):
                self.bus.close_sync(None)
        if hasattr(self, "contexto"):
            self.contexto.pop_thread_default()


class Escritorio(am.Escritorio):
    def __init__(self, llave, entrada):
        self.entrada_grafica = entrada
        super().__init__(llave)

    def monitores(self):
        return self.entrada_grafica.monitores() if self.entrada_grafica else [None]

    def imagen_monitor(self, monitor, fuente=None):
        return self.entrada_grafica.imagen(monitor)

    @contextmanager
    def fuente(self):
        yield None, self.monitor


class PermisoPad(am.PermisoPad):
    def __init__(self, cliente, llave, modo, propietario_ia=None):
        self.dispositivo = None
        grafico = modo in (MODOS["gamepad"], MODOS["teclado"], MODOS["mouse"], MODOS["remoto"])
        if grafico and sesion() == "x11":
            self.dispositivo = X11()
        try:
            super().__init__(cliente, llave, modo, propietario_ia)
            if grafico and not self.dispositivo:
                self.aceptado.clear()
                self.dispositivo = Wayland(self.fin)
                if modo == MODOS["remoto"]:
                    self.escritorio.entrada_grafica = self.dispositivo
                threading.Thread(target=self.portal, daemon=True).start()
        except Exception:
            if self.dispositivo:
                self.dispositivo.cerrar()
            raise

    def crear_escritorio(self, llave):
        return Escritorio(llave, self.dispositivo)

    def portal(self):
        try:
            remoto = self.modo == MODOS["remoto"]
            self.dispositivo.preparar(remoto)
            if self.fin.is_set():
                return
            if remoto:
                self.escritorio.monitor = self.dispositivo.monitores()[0]
            self.aceptado.set()
            while not self.fin.wait(.08):
                self.dispositivo.procesar()
        except Exception as exc:
            if not self.fin.is_set():
                avisos.put("Wayland no disponible. Revisa el portal y los permisos. " + str(exc))
            self.fin.set()
        finally:
            self.dispositivo.cerrar()

    def foco(self):
        return self.dispositivo.foco()

    def mando(self, mascara):
        if mascara and not self.mascara:
            self.ventana_juego = self.foco()
            if not self.ventana_juego:
                return False
        try:
            for presionar in (False, True):
                cambios = mascara & ~self.mascara if presionar else self.mascara & ~mascara
                for i, nombre in enumerate(am.TECLAS_JUEGO):
                    if cambios & (1 << i):
                        self.dispositivo.tecla(nombre.lower() if len(nombre) == 1 else nombre, presionar)
                        self.mascara ^= 1 << i
            self.dispositivo.enviar()
            return True
        except Exception:
            return False

    def aplicar(self, trama, ahora):
        d = self.dispositivo
        try:
            if trama[0] in (am.CAMBIAR_PANTALLA, am.ESTADO_MANDO):
                return super().aplicar(trama, ahora)
            if trama[0] == am.PULSAR:
                _, mods, indice = am.TRAMA_TECLA.unpack(trama)
                d.pulsar(am.TECLAS_PANEL[indice], mods)
            elif trama[0] == am.TEXTO:
                for letra in trama[3:].decode():
                    d.pulsar(letra)
            elif trama[0] == am.MOVER:
                _, dx, dy = am.MOVIMIENTO.unpack(trama)
                d.mover(dx, dy)
            elif trama[0] == am.PUNTO:
                _, x, y, clic = am.TRAMA_PUNTO.unpack(trama)
                d.punto(self.escritorio.monitor, x/65535, y/65535)
                if clic:
                    d.boton(1 if clic == 1 else 3)
            elif trama in am.AUDIO_MANDO:
                d.pulsar(next(k for k, v in am.ACCIONES.items() if v == trama))
            else:
                d.boton({b"\x11": 1, b"\x12": 3, b"\x13": 4, b"\x14": 5}[trama])
            d.enviar()
            return True
        except Exception:
            avisos.put("Se interrumpió la entrada. Revisa los permisos del escritorio.")
            return False

    def cerrar(self):
        super().cerrar()
        if isinstance(self.dispositivo, X11):
            self.dispositivo.cerrar()


class Bandeja:
    """Si no hay bandeja compatible, el indicador flotante sigue accesible."""
    def __init__(self, cola):
        self.icono = self.gtk = None
        self.lista = False
        try:
            import gi
            gi.require_version("Gtk", "3.0")
            from gi.repository import Gtk
            if not Gtk.init_check()[0]:
                return
            self.gtk = Gtk
            self.icono = Gtk.StatusIcon.new_from_icon_name("network-offline")
            self.icono.connect("activate", lambda *_: cola.put("config"))
            self.icono.connect("popup-menu", lambda *_: cola.put("menu"))
            self.icono.set_visible(True)
        except (ImportError, ValueError, AttributeError, RuntimeError):
            self.icono = None

    def procesar(self):
        if self.icono:
            for _ in range(12):
                if not self.gtk.events_pending():
                    break
                self.gtk.main_iteration_do(False)
            self.lista = self.icono.is_embedded()

    def cambiar(self, verde, texto):
        if self.icono:
            self.icono.set_from_icon_name("network-transmit-receive" if verde else "network-offline")
            self.icono.set_tooltip_text("OmniControl · " + texto)

    def cerrar(self):
        if self.icono:
            self.icono.set_visible(False)


class Anfitrion(am.Anfitrion):
    def __init__(self, raiz):
        am.area_trabajo = lambda x, y: (0, 0, raiz.winfo_screenwidth(), raiz.winfo_screenheight())
        super().__init__(raiz)
        self.config.title("OmniControl · " + sesion())
        self.inicio_btn.configure(text="Iniciar con Linux")
        self.atender_linux()
        if not am.CUENTA.exists():
            self.abrir_config()

    def atender_linux(self):
        if self.cerrando:
            return
        self.bandeja.procesar()
        try:
            texto = avisos.get_nowait()
        except Empty:
            pass
        else:
            self.aviso.set(texto)
            self.abrir_config()
        self.raiz.after(150, self.atender_linux)

    def ajustar_barra_titulo(self):
        self.config.resizable(False, False)

    def minimizar(self):
        if self.bandeja.lista:
            super().minimizar()
        else:
            self.config.withdraw()
            self.mostrar()

    def ventana_camara(self, p):
        # El acceso requiere una sesión AM Link autenticada.
        if self.solicitud_pad is not p or self.pausa.is_set() or not p.camara.activo():
            p.fin.set()
            return
        p.camara.iniciar(True)
        p.aceptado.set()
        self.actualizar_modo_local()


def configurar():
    # Único punto de adaptación. El protocolo, la autenticación, FSS, la IA,
    # los controles Tk y el servicio HTTP se comparten con el otro anfitrión.
    am.DIRECTORIO = DATOS
    am.CUENTA = DATOS / "anfitrion.dat"
    am.POSICION = DATOS / "posicion.json"
    am.ruta_cloudflared = ruta_cloudflared
    am.PAQUETES = PAQUETES
    am.instalar_cloudflared = instalar_cloudflared
    am.instalar_paquetes = instalar_paquetes
    am.PermisoPad = PermisoPad
    am.Bandeja = Bandeja
    am.escribir = escribir
    am.proteger = proteger
    am.carpeta_inicio = carpeta_inicio
    am.crear_acceso = crear_acceso
    am.consultar_dns_actual = consultar_dns_actual
    am.ubicaciones_disponibles = ubicaciones_disponibles
    am.segmento_valido = segmento_valido
    am.ubicacion_archivo = ubicacion_archivo
    am.abrir_archivo = abrir_archivo


ENTORNO = DATOS / "venv"
PYTHON = ENTORNO / "bin/python"
CLOUDFLARED = DATOS / "bin/cloudflared"
PAQUETES = {
    "PIL": "Pillow",
    "cryptography": "cryptography",
    "cv2": "opencv-python-headless",
    "cv2_enumerate_cameras": "cv2-enumerate-cameras>=1.2",
    "sounddevice": "sounddevice",
}


def ruta_cloudflared():
    return shutil.which("cloudflared") or (str(CLOUDFLARED) if os.access(CLOUDFLARED, os.X_OK) else None)


def instalar_cloudflared():
    import json
    import platform
    from urllib.request import Request, urlopen
    arquitectura = {"x86_64": "amd64", "aarch64": "arm64", "armv7l": "arm",
                    "i686": "386"}.get(platform.machine())
    if not arquitectura:
        raise OSError("Instala cloudflared para la arquitectura de tu equipo.")
    nombre = "cloudflared-linux-" + arquitectura
    api = "https://api.github.com/repos/cloudflare/cloudflared/releases/latest"
    with urlopen(Request(api, headers={"User-Agent": "OmniControl-Linux"}), timeout=15) as r:
        release = json.loads(r.read(2_000_000))
    recurso = next((a for a in release["assets"] if a["name"] == nombre), None)
    if not recurso or not re.fullmatch("sha256:[0-9a-f]{64}", recurso.get("digest") or ""):
        raise OSError("GitHub no publicó un SHA-256 verificable. Instala cloudflared desde Cloudflare.")
    url = recurso["browser_download_url"]
    patron = r"https://github\.com/cloudflare/cloudflared/releases/download/[\w.-]+/" + nombre
    if not re.fullmatch(patron, url) or not 0 < recurso["size"] <= 128 * 1024 * 1024:
        raise OSError("El archivo de Cloudflare no es válido.")
    with urlopen(url, timeout=60) as r:
        contenido = r.read(recurso["size"] + 1)
    if len(contenido) != recurso["size"] or recurso["digest"] != "sha256:" + hashlib.sha256(contenido).hexdigest():
        raise OSError("La descarga de cloudflared no coincide con el SHA-256 publicado.")
    escribir(CLOUDFLARED, contenido)
    CLOUDFLARED.chmod(0o700)


def instalar_paquetes(faltantes):
    """Usar un entorno privado sin cambiar el Python de la distribución."""
    if not PYTHON.is_file() or not (ENTORNO / "bin/pip").is_file():
        try:
            import venv
            venv.EnvBuilder(with_pip=True, system_site_packages=True).create(ENTORNO)
        except (ImportError, OSError, subprocess.SubprocessError) as exc:
            raise OSError("No se pudo crear el entorno Python. En Debian instala python3-venv.") from exc
    resultado = subprocess.run(
        [str(PYTHON), "-I", "-m", "pip", "--isolated", "install", "--require-virtualenv",
         "--no-input", "--disable-pip-version-check", "--only-binary=:all:",
         "--index-url", "https://pypi.org/simple", *(PAQUETES[m] for m in faltantes)],
        cwd=DATOS, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
        timeout=600, encoding="utf-8", errors="replace")
    if resultado.returncode:
        raise OSError(resultado.stdout.strip()[-600:] or "No se pudieron instalar las bibliotecas.")


def preparar():
    """Modo opcional para preparar el equipo desde una terminal sin abrir la interfaz."""
    from importlib.util import find_spec
    faltantes = [m for m in PAQUETES if find_spec(m) is None]
    if faltantes:
        print("Preparando las bibliotecas de OmniControl…", flush=True)
        instalar_paquetes(faltantes)
    if not ruta_cloudflared():
        print("Verificando cloudflared de Cloudflare…", flush=True)
        instalar_cloudflared()
    return subprocess.call([sys.executable, str(PROGRAMA), "--diagnostico"])


def preparar_llavero_linux():
    """Ofrece instalar el llavero con autorización del administrador."""
    if shutil.which("secret-tool"):
        return
    from tkinter import messagebox
    if not shutil.which("apt-get"):
        messagebox.showwarning("OmniControl · Llavero",
            "Para guardar la cuenta, instala secret-tool y un llavero compatible con Secret Service.")
        return
    if not shutil.which("pkexec"):
        messagebox.showwarning("OmniControl · Llavero",
            "Falta secret-tool. Para instalarlo automáticamente se necesita pkexec y permisos de administrador.\n\n"
            "Un administrador puede instalar los paquetes libsecret-tools y gnome-keyring.")
        return
    if not messagebox.askyesno("OmniControl · Guardar cuenta",
            "Para recordar la cuenta se necesitan libsecret-tools y gnome-keyring.\n\n"
            "¿Deseas instalarlos? Linux solicitará autorización de administrador."):
        return
    try:
        # Sin shell ni contraseña en argumentos. La autenticación la gestiona Polkit.
        # El actualizador de listas y la instalación se ejecutan con comandos fijos.
        for comando in (["pkexec", "apt-get", "update"],
                        ["pkexec", "apt-get", "install", "-y", "libsecret-tools", "gnome-keyring"]):
            resultado = subprocess.run(comando, stdin=subprocess.DEVNULL,
                stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                encoding="utf-8", errors="replace", timeout=600)
            if resultado.returncode:
                raise OSError("La autorización fue cancelada o el administrador no permitió la instalación.")
        if not shutil.which("secret-tool"):
            raise OSError("No se encontró secret-tool después de la instalación.")
        messagebox.showinfo("OmniControl · Llavero",
            "Componentes instalados. Para activar el llavero, cierra sesión en Linux y vuelve a entrar. "
            "Después abre OmniControl y marca «Recordar y conectar al abrir».")
    except (OSError, subprocess.SubprocessError) as exc:
        messagebox.showwarning("OmniControl · Llavero",
            "No se pudo instalar el llavero automáticamente. " + str(exc)
            + "\n\nLa conexión seguirá disponible, pero la cuenta podría no guardarse.")


def preparar_audio_linux():
    """Prepara PortAudio y sounddevice usando el Python del anfitrión."""
    from tkinter import messagebox

    def disponible():
        try:
            import sounddevice
            return True, ""
        except (ImportError, OSError) as exc:
            return False, str(exc)

    listo, detalle = disponible()
    if listo:
        return
    try:
        ct.CDLL("libportaudio.so.2")
        falta_portaudio = False
    except OSError:
        falta_portaudio = True

    if falta_portaudio:
        if not shutil.which("apt-get") or not shutil.which("pkexec"):
            messagebox.showwarning("OmniControl · Audio",
                "Falta PortAudio. Se necesita apt-get, pkexec y autorización de administrador "
                "para instalar libportaudio2. La cámara seguirá disponible.")
            return
        if not messagebox.askyesno("OmniControl · Audio",
                "Falta PortAudio, necesario para la voz. ¿Instalar libportaudio2? "
                "Linux solicitará autorización de administrador."):
            return
        try:
            for comando in (["pkexec", "apt-get", "update"],
                            ["pkexec", "apt-get", "install", "-y", "libportaudio2"]):
                resultado = subprocess.run(comando, stdin=subprocess.DEVNULL,
                    stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                    encoding="utf-8", errors="replace", timeout=600)
                if resultado.returncode:
                    raise OSError("La instalación fue cancelada o no se autorizó.")
            ct.CDLL("libportaudio.so.2")
        except (OSError, subprocess.SubprocessError) as exc:
            messagebox.showwarning("OmniControl · Audio",
                "No se pudo preparar PortAudio. " + str(exc))
            return

    # Si el módulo no puede importarse, instalarlo en el entorno que utilizará
    # el anfitrión; no es suficiente comprobar solo que existe el paquete.
    listo, detalle = disponible()
    if not listo:
        if not messagebox.askyesno("OmniControl · Audio",
                "Para activar la voz falta el módulo Python sounddevice. "
                "¿Instalarlo en el entorno privado de OmniControl?"):
            return
        try:
            instalar_paquetes(["sounddevice"])
            # Un proceso limpio cargará el paquete recién instalado.
            if not PYTHON.is_file():
                raise OSError("No se encontró el Python del entorno privado.")
            entorno = dict(os.environ, AMOC_AUDIO_REINICIO=str(os.getpid()))
            os.execve(str(PYTHON), [str(PYTHON), str(PROGRAMA)], entorno)
        except (OSError, subprocess.SubprocessError) as exc:
            messagebox.showwarning("OmniControl · Audio",
                "No se pudo instalar sounddevice. Revisa la conexión y el entorno Python. " + str(exc))


def preparar_al_abrir():
    # El diálogo compartido ya comprueba los módulos y cloudflared antes de
    # crear una ventana. Tras instalar, cargar las bibliotecas en un proceso limpio.
    reinicio_audio = os.environ.pop("AMOC_AUDIO_REINICIO", "") == str(os.getpid())
    if os.environ.pop("AMOC_LINUX_REINICIO", "") != str(os.getpid()) and not reinicio_audio:
        preparar_llavero_linux()
        am.preparar_dependencias()
        if PYTHON.is_file() and Path(sys.prefix) != ENTORNO:
            entorno = dict(os.environ, AMOC_LINUX_REINICIO=str(os.getpid()))
            os.execve(str(PYTHON), [str(PYTHON), str(PROGRAMA)], entorno)
    if not reinicio_audio:
        preparar_audio_linux()
    else:
        try:
            import sounddevice
        except (ImportError, OSError) as exc:
            from tkinter import messagebox
            messagebox.showwarning("OmniControl · Audio",
                "La voz aún no está disponible. Revisa PortAudio y sounddevice. " + str(exc))
    try:
        from cryptography.hazmat.primitives.ciphers.aead import AESGCM
        from PIL import ImageGrab
    except (ImportError, OSError) as exc:
        from tkinter import messagebox
        mensaje = "OmniControl requiere Pillow y cryptography. Vuelve a abrirlo para instalar lo que falta."
        messagebox.showerror("OmniControl · Dependencias", mensaje)
        raise SystemExit(mensaje) from exc


def diagnostico():
    import importlib
    problemas = []
    print("Sesión gráfica:", sesion())
    if not os.getenv("DISPLAY"):
        problemas.append("DISPLAY para Tk (X11 o XWayland)")
    if sesion() == "wayland":
        try:
            import gi
            gi.require_version("Gst", "1.0")
            from gi.repository import Gst
            Gst.init(None)
            for plugin in ("pipewiresrc", "appsink", "videoconvert"):
                if not Gst.ElementFactory.find(plugin):
                    problemas.append(plugin)
        except (ImportError, ValueError):
            problemas.append("GStreamer y PyGObject")
    else:
        for lib in ("libXtst.so.6", "libX11.so.6"):
            try:
                ct.CDLL(lib)
            except OSError:
                problemas.append(lib)
    if not ruta_cloudflared():
        problemas.append("cloudflared")
    for nombre in ("secret-tool", "xdg-user-dir", "setpriv"):
        if not shutil.which(nombre):
            problemas.append(nombre)
    for nombre in ("PIL.ImageGrab", "cryptography.hazmat.primitives.ciphers.aead", "cv2",
                   "cv2_enumerate_cameras", "sounddevice"):
        try:
            importlib.import_module(nombre)
        except (ImportError, OSError):
            problemas.append(nombre)
    print("Nodos de vídeo:", len(list(Path("/dev").glob("video[0-9]*"))))
    try:
        modelos = am.etiquetas_ollama()
        print("Ollama · modelos locales:", ", ".join(sorted(modelos)) or "ninguno")
        print("Omni IA · chat:", am.modelo_chat_ia(am.preferido_ia())["nombre"])
    except am.ErrorIA as exc:
        problemas.append(str(exc))
    except (OSError, am.HTTPException, ValueError):
        problemas.append("Ollama no responde en 127.0.0.1:11434")
    print("Falta o requiere revisión: " + ", ".join(problemas) if problemas else "Dependencias disponibles.")
    return int(bool(problemas))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--diagnostico", action="store_true")
    parser.add_argument("--preparar", action="store_true",
                        help="Instala los paquetes Python en un entorno privado y cloudflared si falta.")
    args = parser.parse_args()
    if os.geteuid() == 0:
        raise SystemExit("Inicia OmniControl con el usuario del escritorio, sin sudo.")
    if PYTHON.is_file() and Path(sys.prefix) != ENTORNO:
        if Path(sys.executable) == PYTHON:
            raise SystemExit(f"El entorno Python de {ENTORNO} está incompleto. Revisa python3-venv.")
        os.execv(str(PYTHON), [str(PYTHON), str(PROGRAMA), *sys.argv[1:]])
    if args.diagnostico:
        return diagnostico()
    os.umask(0o077)
    DATOS.mkdir(mode=0o700, parents=True, exist_ok=True)
    if DATOS.is_symlink() or DATOS.stat().st_uid != os.getuid():
        raise SystemExit("Directorio de perfil no válido.")
    DATOS.chmod(0o700)
    if not args.preparar and not os.getenv("DISPLAY"):
        raise SystemExit("Abre el anfitrión en el escritorio. Tk requiere X11 o XWayland.")
    import fcntl
    with open(DATOS / "sesion.lock", "a") as bloqueo:
        try:
            fcntl.flock(bloqueo, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            raise SystemExit("OmniControl ya está abierto en tu cuenta.")
        if args.preparar:
            try:
                return preparar()
            except (OSError, ValueError, KeyError, subprocess.SubprocessError) as exc:
                raise SystemExit(f"No se pudo completar la instalación. {exc}") from exc
        configurar()
        ct.CDLL("libX11.so.6").XInitThreads()
        preparar_al_abrir()
        raiz = tk.Tk()
        app = Anfitrion(raiz)
        try:
            raiz.mainloop()
            return 70 if app.fallo else 0
        except KeyboardInterrupt:
            return 0
        finally:
            if app.tunel:
                app.tunel.parar.set()
                app.tunel.indicador.activar(None)
                app.tunel.join(timeout=18)
                am.terminar_proceso(app.tunel.proceso)
            app.bandeja.cerrar()


if __name__ == "__main__":
    raise SystemExit(main())
