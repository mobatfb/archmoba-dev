#!/usr/bin/env python3
"""Omni IA · Ahorro para un equipo Linux conectado por Ethernet."""
import os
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


def pantalla():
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
    if tiempos.groups() != ("0", "0", "60"):
        return NO, f"DPMS distinto · apagado en {tiempos[3]} s"
    if not re.search(r"timeout:\s*0\b", salida):
        return DUDA, "60 s · salvapantallas sin confirmar"
    return OK, "Apagado configurado a los 60 s"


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
            ("Pantalla", pantalla), ("Tapa e inactividad", tapa))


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
    if not wayland() and shutil.which("xset"):
        for args in [("s", "off"), ("+dpms",), ("dpms", "0", "0", "60")]:
            subprocess.run(["xset", *args], capture_output=True, timeout=5, check=True)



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
    error = ""
    if proceso.returncode:
        error = "No se pudieron revertir todos los ajustes. Revisa la autorización y comprueba el estado."
    if not wayland() and shutil.which("xset"):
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
            messagebox.showinfo("Omni IA", "Espera a que termine la activación.", parent=self.root)

    def alternar(self):
        if getattr(self, "activo", False):
            if messagebox.askyesno("Desactivar ahorro",
                "Se habilitarán Wi-Fi, turbo y suspensión, y se quitará la configuración de tapa de Omni IA. "
                "La configuración anterior no se guardó. Se aplicarán ajustes generales del sistema. "
                "La tapa se actualizará después de reiniciar. ¿Continuar?", parent=self.root):
                self.iniciar("desactivar")
        else:
            self.iniciar(True)

    def iniciar(self, aplicar=False):
        if self.ocupado:
            return
        if aplicar is True and not self.cable and not messagebox.askyesno(
                "Sin enlace Ethernet", "No se detectó un cable activo. Al apagar el Wi-Fi podrías perder la conexión remota. ¿Continuar?",
                parent=self.root, default="no"):
            return
        self.ocupado = True
        self.cambiando = aplicar
        self.ver.config(state="disabled")
        self.aplicar.config(state="disabled")
        self.estado.config(text=("Desactivando…" if aplicar == "desactivar" else "Activando…" if aplicar else "Comprobando…"), fg="#503ac6")
        self.resumen.config(text="Esperando autorización y aplicando ajustes" if aplicar else "Consultando Linux")
        self.aviso.config(text="")
        for fila in self.filas.values():
            fila.config(text="…", fg="#526584")

        def trabajar():
            error = ""
            if aplicar:
                try:
                    desactivar() if aplicar == "desactivar" else activar()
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
            titulo, color = "Activación incompleta", NO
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
            notas.append(error)
        if resultados["Tapa e inactividad"][0] == DUDA:
            notas.append("Deja la tapa abierta hasta confirmar el cambio tras reiniciar.")
        if not self.cable:
            notas.append("Sin enlace Ethernet. Al activar se apaga el Wi-Fi.")
        self.aviso.config(text="\n".join(notas) or "Al activar se apaga el Wi-Fi. Comprueba de nuevo después de reiniciar.")
        self.ver.config(state="normal")
        self.aplicar.config(state="normal", text="Desactivar modo ahorro" if self.activo else "Activar modo ahorro")
        if error:
            messagebox.showerror("Omni IA · No se completó el cambio", error, parent=self.root)


if __name__ == "__main__":
    ventana = tk.Tk()
    Panel(ventana)
    ventana.mainloop()
