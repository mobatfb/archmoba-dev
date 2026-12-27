#!/usr/bin/env python3
"""Omni IA · Ahorro para un equipo Linux conectado por Ethernet."""
import json
import os
import tempfile
import queue
import re
import shutil
import subprocess
import sys
import threading
import time
import tkinter as tk
from tkinter import messagebox
from pathlib import Path

if not sys.platform.startswith("linux"):
    raise SystemExit("Este modo de ahorro está diseñado para Linux.")

ROOT = '''
set -e
systemctl mask sleep.target suspend.target hibernate.target hybrid-sleep.target suspend-then-hibernate.target
# Disable Wi-Fi only; Ethernet remains untouched.
if command -v nmcli >/dev/null 2>&1 && nmcli radio wifi off; then
  :
elif command -v rfkill >/dev/null 2>&1; then
  rfkill block wlan
else
  for nic in /sys/class/net/*; do
    [ -d "$nic/wireless" ] || [ -e "$nic/phy80211" ] || continue
    ip link set dev "${nic##*/}" down
  done
fi
mkdir -p /etc/systemd/logind.conf.d
printf '[Login]\\nHandleLidSwitch=ignore\\nHandleLidSwitchExternalPower=ignore\\nHandleLidSwitchDocked=ignore\\nIdleAction=ignore\\n' > /etc/systemd/logind.conf.d/90-omniia.conf
for p in /sys/devices/system/cpu/cpufreq/policy*; do
  [ -f "$p/scaling_available_governors" ] || continue
  if grep -qw powersave "$p/scaling_available_governors"; then
    echo powersave > "$p/scaling_governor" || true
  fi
done
if [ -w /sys/devices/system/cpu/intel_pstate/no_turbo ]; then
  echo 1 > /sys/devices/system/cpu/intel_pstate/no_turbo
elif [ -w /sys/devices/system/cpu/cpufreq/boost ]; then
  echo 0 > /sys/devices/system/cpu/cpufreq/boost
fi
'''

OBJETIVOS = ("sleep.target", "suspend.target", "hibernate.target",
             "hybrid-sleep.target", "suspend-then-hibernate.target")
TAPA = Path("/etc/systemd/logind.conf.d/90-omniia.conf")
PROPIEDADES = ("HandleLidSwitch", "HandleLidSwitchExternalPower",
               "HandleLidSwitchDocked", "IdleAction")
CPU = Path("/sys/devices/system/cpu")
OK, NO, DUDA, NA = "ok", "no", "duda", "na"
COLORES = {OK: "#087356", NO: "#b33442", DUDA: "#975706", NA: "#526584"}


def leer(ruta):
    try:
        return ruta.read_text(errors="replace").strip()
    except OSError:
        return None


def consultar(*comando):
    try:
        proceso = subprocess.run(comando, capture_output=True, text=True, errors="replace",
                                 timeout=4, env=dict(os.environ, LC_ALL="C"))
        if proceso.returncode == 0:
            return proceso.stdout.strip()
    except (OSError, subprocess.TimeoutExpired):
        pass
    return None


def suspension():
    salida = consultar("systemctl", "show", "--no-pager", "--property=Id,LoadState", *OBJETIVOS)
    if not salida:
        return DUDA, "No se pudo consultar systemd"
    estados = {}
    for bloque in salida.split("\n\n"):
        datos = dict(l.split("=", 1) for l in bloque.splitlines() if "=" in l)
        estados[datos.get("Id")] = datos.get("LoadState")
    pendientes = [n for n in OBJETIVOS if estados.get(n) != "masked"]
    if not pendientes:
        return OK, "Bloqueada · 5 de 5"
    if any(estados.get(n) in ("loaded", "merged") for n in pendientes):
        return NO, f"Bloqueados {5-len(pendientes)} de 5"
    return DUDA, f"Solo se confirmaron {5-len(pendientes)} de 5"


def wifi():
    radio = consultar("nmcli", "radio", "wifi")
    radios = [r for r in Path("/sys/class/rfkill").glob("rfkill*") if leer(r / "type") == "wlan"]
    if radios:
        bloqueos = [leer(r / "soft") == "1" or leer(r / "hard") == "1" for r in radios]
        if all(bloqueos):
            return OK, "Radio bloqueada"
        if radio == "disabled":
            return DUDA, "Desactivado en NetworkManager · revisa la radio"
    elif radio == "disabled":
        return OK, "Desactivado"
    redes = [r for r in Path("/sys/class/net").glob("*")
             if (r / "wireless").exists() or (r / "phy80211").exists()]
    if not radios and not redes and radio is None:
        return NA, "Sin adaptador detectado"
    if redes:
        # El mecanismo alternativo solo baja las interfaces, no apaga la radio.
        flags = [leer(r / "flags") for r in redes]
        if all(f and not (int(f, 0) & 1) for f in flags):
            return DUDA, "Interfaz inactiva · radio sin confirmar"
    if radio == "enabled" or any(leer(r / "operstate") == "up" for r in redes):
        return NO, "Encendido"
    return DUDA, "No se confirmó el apagado"


def ethernet():
    cables = [r for r in Path("/sys/class/net").glob("*")
              if (r / "device").exists() and leer(r / "type") == "1"
              and not (r / "wireless").exists() and not (r / "phy80211").exists()]
    activos = [r.name for r in cables if leer(r / "carrier") == "1"]
    if activos:
        return OK, "Enlace físico · " + ", ".join(activos)
    return DUDA, "Sin enlace por cable detectado"


def gobernador():
    politicas = list((CPU / "cpufreq").glob("policy[0-9]*"))
    if not politicas:
        return NA, "Sin control de frecuencia expuesto"
    compatibles = activos = dudosos = 0
    for ruta in politicas:
        valor = leer(ruta / "scaling_governor")
        opciones = leer(ruta / "scaling_available_governors")
        if valor == "powersave":
            activos += 1
            compatibles += 1
        elif opciones is None or valor is None:
            dudosos += 1
        elif "powersave" in opciones.split():
            compatibles += 1
    if activos < compatibles:
        return NO, f"Powersave en {activos} de {compatibles} grupos"
    if dudosos:
        return DUDA, "No se pudieron leer todos los grupos"
    if not compatibles:
        return NA, "Powersave no compatible"
    return OK, f"Powersave · {activos} de {compatibles} grupos"


def turbo():
    for nombre, apagado in (("intel_pstate/no_turbo", "1"), ("cpufreq/boost", "0")):
        ruta = CPU / nombre
        if ruta.exists():
            valor = leer(ruta)
            if valor not in ("0", "1"):
                return DUDA, "No se pudo leer"
            return (OK, "Desactivado") if valor == apagado else (NO, "Activado")
    return NA, "Sin control de turbo expuesto"


def wayland():
    return os.getenv("XDG_SESSION_TYPE", "").lower() == "wayland" or bool(os.getenv("WAYLAND_DISPLAY"))


SEGUNDOS = 30
RESPALDO = Path(os.getenv("XDG_STATE_HOME") or Path.home() / ".local/state") / "omniia" / "pantalla.json"
# Solo se cambia el bloqueo automático. No tocar la contraseña, el inicio
# de sesión, el bloqueo manual ni las políticas de suspensión del escritorio.
AJUSTES = {
    "light-locker": ("apps.light-locker", "lock-after-screensaver", "0"),
    "xfce": ("xfce4-screensaver", "/saver/idle-activation/enabled", "false"),
    "mate": ("org.mate.screensaver", "idle-activation-enabled", "false"),
    "cinnamon": ("org.cinnamon.desktop.screensaver", "lock-enabled", "false"),
    "gnome": ("org.gnome.desktop.screensaver", "lock-enabled", "false"),
    "tiempo-gnome": ("org.gnome.desktop.session", "idle-delay", str(SEGUNDOS)),
}


def escritorio():
    return os.getenv("XDG_CURRENT_DESKTOP", "").lower().split(":")


def ajustes_sesion():
    # Identificar el protector en uso, no solo los paquetes instalados.
    procesos = (consultar("ps", "-u", str(os.getuid()), "-o", "comm=") or "").splitlines()
    detectados = [clave for prefijo, clave in (
        ("light-locker", "light-locker"), ("xfce4-screensav", "xfce"),
        ("mate-screensave", "mate"), ("cinnamon-screen", "cinnamon"),
    ) if any(p.startswith(prefijo) for p in procesos)]
    if "gnome" in escritorio():
        detectados.extend(("tiempo-gnome", "gnome"))
    if not detectados or "xscreensaver" in procesos:
        raise RuntimeError("No se identificó un protector compatible. Revisa el bloqueo automático en tu escritorio.")
    if wayland() and "tiempo-gnome" not in detectados:
        raise RuntimeError("Este escritorio Wayland gestiona el apagado. Configúralo en sus opciones de energía.")
    return detectados


def leer_ajuste(clave):
    esquema, propiedad, _ = AJUSTES[clave]
    if clave == "xfce":
        rutas = consultar("xfconf-query", "-c", esquema, "-l")
        if rutas is not None and propiedad not in rutas.splitlines():
            return None  # Usaba el valor predeterminado de Xfce.
        valor = consultar("xfconf-query", "-c", esquema, "-p", propiedad)
    else:
        valor = consultar("gsettings", "get", esquema, propiedad)
    if valor is None or not re.fullmatch(r"true|false|(?:uint32 )?\d+", valor):
        raise RuntimeError(f"No se pudo leer {esquema} · {propiedad}.")
    return valor.split()[-1]


def escribir_ajuste(clave, valor):
    esquema, propiedad, _ = AJUSTES[clave]
    if clave == "xfce":
        cmd = ["xfconf-query", "-c", esquema, "-p", propiedad]
        cmd += ["-r"] if valor is None else ["-n", "-t", "bool", "-s", valor]
    else:
        cmd = ["gsettings", "set", esquema, propiedad, valor]
    if consultar(*cmd) is None or leer_ajuste(clave) != valor:
        raise RuntimeError(f"El escritorio no confirmó el cambio en {esquema} · {propiedad}.")


def respaldo_pantalla():
    try:
        datos = json.loads(RESPALDO.read_text(encoding="utf-8"))
    except FileNotFoundError:
        return {}
    if not isinstance(datos, dict) or not datos or any(
            k not in AJUSTES or not ((k == "xfce" and v is None) or
            (isinstance(v, str) and re.fullmatch(r"true|false|\d+", v))) for k, v in datos.items()):
        raise ValueError("El respaldo de pantalla no es válido.")
    return datos


def restaurar_bloqueo():
    originales = respaldo_pantalla()
    if not originales:
        return
    for clave, anterior in originales.items():
        actual = leer_ajuste(clave)
        # Respetar los cambios que hizo el usuario desde otro panel.
        if actual == AJUSTES[clave][2] and actual != anterior:
            escribir_ajuste(clave, anterior)
    RESPALDO.unlink()


def apagar_pantalla():
    if not wayland() and "gnome" not in escritorio():
        for args in [("+dpms",), ("dpms", "0", "0", str(SEGUNDOS))]:
            if consultar("xset", *args) is None:
                raise RuntimeError("No se pudo configurar el apagado de pantalla con xset.")


def sin_bloqueo():
    if os.geteuid() == 0:
        raise RuntimeError("Abre el panel con tu usuario de escritorio, sin sudo.")
    claves = ajustes_sesion()
    anteriores = respaldo_pantalla()
    if anteriores and set(anteriores) != set(claves):
        raise RuntimeError("Restaura primero los ajustes del escritorio anterior.")
    if not anteriores:
        anteriores = {k: leer_ajuste(k) for k in claves}
        RESPALDO.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
        with tempfile.NamedTemporaryFile("w", dir=RESPALDO.parent, delete=False, encoding="utf-8") as f:
            json.dump(anteriores, f)
        os.replace(f.name, RESPALDO)
    try:
        for clave in claves:
            destino = AJUSTES[clave][2]
            if leer_ajuste(clave) != destino:
                escribir_ajuste(clave, destino)
        apagar_pantalla()
        if pantalla()[0] != OK:
            raise RuntimeError("No se confirmó el apagado a los 30 s.")
    except Exception:
        restaurar_bloqueo()
        raise


def bloqueo():
    if not RESPALDO.exists():
        return NA, "Según tu escritorio"
    try:
        claves = ajustes_sesion()
        if set(claves) == set(respaldo_pantalla()) and all(
                leer_ajuste(c) == AJUSTES[c][2] for c in claves):
            return OK, "Sin bloqueo por inactividad"
    except (RuntimeError, OSError, ValueError):
        pass
    return DUDA, "No se confirmó el ajuste del escritorio"


def pantalla():
    if "gnome" in escritorio():
        try:
            segundos = leer_ajuste("tiempo-gnome")
        except RuntimeError:
            return DUDA, "GNOME · apagado sin confirmar"
        if segundos == str(SEGUNDOS):
            return OK, f"Apagado configurado a los {SEGUNDOS} s"
        return NO, f"GNOME · inactividad configurada en {segundos} s"
    if wayland():
        return DUDA, "Wayland · revisa el apagado en el escritorio"
    salida = consultar("xset", "q")
    if not salida:
        return DUDA, "No se pudo consultar X11"
    tiempos = re.search(r"Standby:\s*(\d+)\s+Suspend:\s*(\d+)\s+Off:\s*(\d+)", salida)
    if not tiempos:
        return DUDA, "DPMS no disponible"
    if "DPMS is Disabled" in salida:
        return NO, "Apagado automático desactivado"
    if "DPMS is Enabled" not in salida:
        return DUDA, "No se confirmó DPMS"
    if tiempos.groups() != ("0", "0", str(SEGUNDOS)):
        return NO, f"DPMS distinto · apagado en {tiempos[3]} s"
    return OK, f"Apagado configurado a los {SEGUNDOS} s"


def tapa():
    contenido = leer(TAPA)
    if contenido is None:
        return (DUDA, "No se pudo leer la configuración") if TAPA.exists() else (NO, "Sin configurar")
    ajustes = dict(l.split("=", 1) for l in contenido.splitlines() if "=" in l)
    if not all(ajustes.get(p) == "ignore" for p in PROPIEDADES):
        return NO, "Configuración incompleta"
    # Leer valores efectivos si la versión de logind los publica por D-Bus.
    salida = consultar("busctl", "--system", "get-property", "org.freedesktop.login1",
                       "/org/freedesktop/login1", "org.freedesktop.login1.Manager", *PROPIEDADES)
    if salida and salida.splitlines() == ['s "ignore"'] * len(PROPIEDADES):
        return OK, "logind ignora la tapa y la inactividad"
    if salida:
        return DUDA, "Guardada · logind aún no aplica todos los cambios"
    return DUDA, "Guardada · efecto sin confirmar en logind"


REVISION = (("CPU", gobernador), ("Turbo", turbo), ("Wi-Fi", wifi),
            ("Ethernet", ethernet), ("Suspensión", suspension),
            ("Pantalla", pantalla), ("Bloqueo automático", bloqueo),
            ("Tapa e inactividad", tapa))


def comprobar():
    resultado = {}
    for nombre, funcion in REVISION:
        try:
            resultado[nombre] = funcion()
        except (OSError, ValueError, subprocess.SubprocessError):
            resultado[nombre] = DUDA, "No se pudo comprobar"
    return resultado


def activar():
    if not shutil.which("pkexec") and os.geteuid() != 0:
        raise RuntimeError("Falta pkexec para solicitar autorización de administrador.")
    cmd = ["/bin/sh", "-c", ROOT]
    if os.geteuid() != 0:
        cmd = ["pkexec"] + cmd
    proceso = subprocess.run(cmd, capture_output=True, text=True, errors="replace")
    if proceso.returncode:
        detalle = proceso.stderr.strip() or proceso.stdout.strip()
        if proceso.returncode == 126:
            raise RuntimeError("Se canceló la autorización de administrador." + ("\n" + detalle[-500:] if detalle else ""))
        if proceso.returncode == 127 and not detalle:
            raise RuntimeError("No se pudo obtener autorización de administrador. Revisa el agente gráfico de Polkit.")
        raise RuntimeError("No se completó la activación. " + (detalle[-500:] or f"Código {proceso.returncode}."))
    try:
        sin_bloqueo()
    except Exception:
        # Aun sin acceso al protector, intentar ahorrar energía en X11.
        apagar_pantalla()
        raise


DESACTIVAR = r'''
errores=0
systemctl unmask sleep.target suspend.target hibernate.target hybrid-sleep.target suspend-then-hibernate.target || errores=1
if [ -f /etc/systemd/logind.conf.d/90-omniia.conf ] &&
   cmp -s /etc/systemd/logind.conf.d/90-omniia.conf - <<'EOF'
[Login]
HandleLidSwitch=ignore
HandleLidSwitchExternalPower=ignore
HandleLidSwitchDocked=ignore
IdleAction=ignore
EOF
then
  rm /etc/systemd/logind.conf.d/90-omniia.conf || errores=1
fi
if command -v nmcli >/dev/null 2>&1; then nmcli radio wifi on || errores=1
elif command -v rfkill >/dev/null 2>&1; then rfkill unblock wlan || errores=1
fi
for p in /sys/devices/system/cpu/cpufreq/policy*; do
  [ -f "$p/scaling_available_governors" ] || continue
  if grep -qw schedutil "$p/scaling_available_governors"; then
    echo schedutil > "$p/scaling_governor" || errores=1
  elif grep -qw ondemand "$p/scaling_available_governors"; then
    echo ondemand > "$p/scaling_governor" || errores=1
  fi
done
if [ -w /sys/devices/system/cpu/intel_pstate/no_turbo ]; then
  echo 0 > /sys/devices/system/cpu/intel_pstate/no_turbo || errores=1
elif [ -w /sys/devices/system/cpu/cpufreq/boost ]; then
  echo 1 > /sys/devices/system/cpu/cpufreq/boost || errores=1
fi
exit "$errores"
'''


def desactivar():
    cmd = ["/bin/sh", "-c", DESACTIVAR]
    if os.geteuid() != 0:
        if not shutil.which("pkexec"):
            raise RuntimeError("Falta pkexec para solicitar autorización.")
        cmd = ["pkexec"] + cmd
    proceso = subprocess.run(cmd, capture_output=True, text=True, errors="replace")
    if proceso.returncode:
        raise RuntimeError("No se pudieron revertir todos los ajustes. Revisa la autorización y comprueba el estado.")
    restaurar_bloqueo()
    error = ""
    if not wayland() and "gnome" not in escritorio() and shutil.which("xset"):
        for args in [("s", "default"), ("dpms", "0", "0", "0")]:
            try:
                subprocess.run(["xset", *args], capture_output=True, timeout=5, check=True)
            except (OSError, subprocess.SubprocessError):
                error = "No se pudieron revertir todos los ajustes de pantalla."
    if error:
        raise RuntimeError(error)


class Panel:
    def __init__(self, root):
        self.root = root
        self.cola = queue.Queue()
        self.ocupado = False
        self.cable = False
        self.filas = {}
        fondo, tinta = "#f0f3fb", "#1d3052"
        root.title("Omni IA · Ahorro de energía")
        root.configure(bg=fondo)
        root.minsize(510, 460)
        root.protocol("WM_DELETE_WINDOW", self.cerrar)
        marco = tk.Frame(root, bg=fondo, padx=20, pady=16)
        marco.pack(fill="both", expand=True)
        tk.Label(marco, text="Modo servidor de bajo consumo", bg=fondo, fg=tinta,
                 font=("Sans", 14, "bold")).pack(anchor="w")
        self.estado = tk.Label(marco, bg=fondo, font=("Sans", 16, "bold"), anchor="w")
        self.estado.pack(fill="x", pady=(8, 0))
        self.resumen = tk.Label(marco, bg=fondo, fg="#526584", anchor="w", font=("Sans", 10))
        self.resumen.pack(fill="x", pady=(0, 10))
        tabla = tk.Frame(marco, bg="white", padx=12, pady=6)
        tabla.pack(fill="both", expand=True)
        tabla.columnconfigure(1, weight=1)
        for i, (nombre, _) in enumerate(REVISION):
            tabla.rowconfigure(i, weight=1)
            tk.Label(tabla, bg="white", text=nombre, fg=tinta, anchor="w",
                     font=("Sans", 10, "bold")).grid(row=i, column=0, sticky="w", pady=5, padx=(0,12))
            valor = tk.Label(tabla, bg="white", text="…", fg=tinta, font=("Sans", 10),
                             justify="left", anchor="w", wraplength=340)
            valor.grid(row=i, column=1, sticky="ew", pady=4)
            self.filas[nombre] = valor
        self.aviso = tk.Label(marco, text="", bg=fondo, fg="#88431b", anchor="w",
                              justify="left", wraplength=490, font=("Sans", 10))
        self.aviso.pack(fill="x", pady=(10, 4))
        self.pantalla = tk.Button(marco, text="Aplicar 30 s sin bloqueo",
                                  command=lambda: self.iniciar("pantalla"), relief="flat",
                                  bg="#dce5f7", fg=tinta, pady=5)
        self.pantalla.pack(fill="x", pady=(0, 2))
        self.restaurar = tk.Button(marco, text="Restaurar bloqueo anterior",
                                   command=lambda: self.iniciar("restaurar"), relief="flat",
                                   bg=fondo, fg=tinta, pady=3)
        self.restaurar.pack(fill="x")
        pie = tk.Frame(marco, bg=fondo)
        pie.pack(fill="x", pady=(6, 0))
        self.ver = tk.Button(pie, text="Comprobar estado", command=self.iniciar,
                             relief="flat", bg="#dce5f7", fg=tinta, padx=12, pady=9)
        self.ver.pack(side="left")
        self.aplicar = tk.Button(pie, text="Activar modo ahorro", command=self.alternar,
                                 relief="flat", bg="#503ac6", fg="white", padx=12, pady=9)
        self.aplicar.pack(side="right")
        self.iniciar()

    def cerrar(self):
        if not self.ocupado or not self.cambiando:
            self.root.destroy()
        else:
            messagebox.showinfo("Omni IA", "Espera a que termine el cambio.", parent=self.root)

    def alternar(self):
        if getattr(self, "activo", False):
            if messagebox.askyesno("Desactivar ahorro",
                "Se habilitarán Wi-Fi, turbo y suspensión, y se quitará la configuración de tapa de Omni IA. "
                "La configuración anterior no se guardó. Se aplicarán ajustes generales del sistema. "
                "La tapa se actualizará después de reiniciar. ¿Continuar?", parent=self.root):
                self.iniciar("desactivar")
        else:
            self.iniciar("activar")

    def iniciar(self, aplicar=False):
        if self.ocupado:
            return
        if aplicar == "activar" and not self.cable and not messagebox.askyesno(
                "Sin enlace Ethernet", "No se detectó un cable activo. Al apagar el Wi-Fi podrías perder la conexión remota. ¿Continuar?",
                parent=self.root, default="no"):
            return
        if aplicar in ("activar", "pantalla") and not messagebox.askyesno(
                "Apagar pantalla sin bloquear",
                "La pantalla se apagará a los 30 s sin actividad. Cualquiera con acceso al equipo "
                "podrá volver al escritorio sin clave. El bloqueo manual seguirá disponible.\n\n"
                "El ajuste de bloqueo se conserva al cerrar el panel y se restaura al desactivar "
                "el ahorro. ¿Aplicar?", parent=self.root, default="no"):
            return
        self.ocupado = True
        self.cambiando = aplicar
        self.ver.config(state="disabled")
        self.aplicar.config(state="disabled")
        self.pantalla.config(state="disabled")
        self.restaurar.config(state="disabled")
        self.estado.config(text="Aplicando cambios…" if aplicar else "Comprobando…", fg="#503ac6")
        self.resumen.config(text="Configurando el equipo" if aplicar else "Consultando Linux")
        self.aviso.config(text="")
        for fila in self.filas.values():
            fila.config(text="…", fg="#526584")

        def trabajar():
            error = ""
            if aplicar:
                try:
                    acciones = {"activar": activar, "desactivar": desactivar,
                                "pantalla": sin_bloqueo, "restaurar": restaurar_bloqueo}
                    acciones[aplicar]()
                except Exception as exc:
                    error = str(exc)
                self.cola.put(None)
            self.cola.put((comprobar(), error))

        threading.Thread(target=trabajar, daemon=True).start()
        self.root.after(100, self.recibir)

    def recibir(self):
        try:
            dato = self.cola.get_nowait()
        except queue.Empty:
            dato = None
        else:
            if dato is None:
                self.estado.config(text="Verificando cambios…")
                self.resumen.config(text="Leyendo el estado real del sistema")
        if dato is None:
            self.root.after(100, self.recibir)
            return
        resultados, error = dato
        self.ocupado = False
        self.cable = resultados["Ethernet"][0] == OK
        self.activo = any(resultados[n][0] == OK for n in ("Turbo", "Wi-Fi", "Suspensión")) or TAPA.exists()
        marcas = {OK: "✓", NO: "✗", DUDA: "?", NA: "—"}
        for nombre, (codigo, texto) in resultados.items():
            self.filas[nombre].config(text=f"{marcas[codigo]}  {texto}", fg=COLORES[codigo])
        estados = [c for nombre, (c, _) in resultados.items() if nombre != "Ethernet" and c != NA]
        confirmados = estados.count(OK)
        if error:
            titulo, color = "Cambio incompleto", NO
        elif estados and confirmados == len(estados):
            titulo, color = "Ahorro activo", OK
        elif confirmados:
            titulo, color = "Ahorro parcial", DUDA
        elif NO in estados:
            titulo, color = "Ahorro inactivo", NO
        else:
            titulo, color = "Estado sin confirmar", DUDA
        self.estado.config(text=titulo, fg=COLORES[color])
        self.resumen.config(text=f"{confirmados} de {len(estados)} ajustes confirmados  ·  Revisado a las {time.strftime('%H:%M:%S')}")
        notas = []
        if error:
            notas.append(error[:145])
        if resultados["Bloqueo automático"][0] == OK:
            notas.append("Cualquiera con acceso físico puede usar esta sesión sin clave.")
        if resultados["Tapa e inactividad"][0] == DUDA:
            notas.append("Deja la tapa abierta hasta confirmar el cambio tras reiniciar.")
        if not self.cable:
            notas.append("Sin enlace Ethernet. Al activar se apaga el Wi-Fi.")
        self.aviso.config(text="\n".join(notas) or "Al activar se apaga el Wi-Fi. Comprueba de nuevo después de reiniciar.")
        listo = resultados["Bloqueo automático"][0] == OK and resultados["Pantalla"][0] == OK
        self.pantalla.config(state="disabled" if listo else "normal",
                             text="30 s sin bloqueo · aplicado" if listo else "Aplicar 30 s sin bloqueo")
        self.restaurar.config(state="normal" if RESPALDO.exists() else "disabled")
        self.ver.config(state="normal")
        self.aplicar.config(state="normal", text="Desactivar modo ahorro" if self.activo else "Activar modo ahorro")
        if error:
            messagebox.showerror("Omni IA · No se completó el cambio", error, parent=self.root)


if __name__ == "__main__":
    ventana = tk.Tk()
    Panel(ventana)
    ventana.mainloop()
