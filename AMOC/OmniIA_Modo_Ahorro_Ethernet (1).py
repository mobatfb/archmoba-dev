#!/usr/bin/env python3
import os, sys, shutil, subprocess, pathlib, tkinter as tk
from tkinter import messagebox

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

def activar():
    try:
        if not shutil.which('pkexec') and os.geteuid() != 0:
            raise RuntimeError('Falta pkexec. Se requiere autorización de administrador.')
        cmd = ['/bin/sh', '-c', ROOT]
        if os.geteuid() != 0:
            cmd = ['pkexec'] + cmd
        subprocess.run(cmd, check=True)
        for args in [('s','off'), ('+dpms',), ('dpms','0','0','60')]:
            subprocess.run(['xset', *args], check=True)
        messagebox.showinfo('Omni IA', 'Modo ahorro activado. Wi-Fi desactivado; Ethernet sin cambios. Pantalla: 60 segundos. Suspensión bloqueada. La configuración de tapa se aplica tras reiniciar; deja la tapa abierta. Los ajustes de CPU y pantalla pueden perderse al reiniciar.')
    except Exception as exc:
        messagebox.showerror('Omni IA', 'No se completaron todos los ajustes: '+str(exc))

if __name__ == '__main__':
    root=tk.Tk(); root.title('Omni IA | Modo ahorro'); root.geometry('460x260')
    tk.Label(root,text='Modo servidor de bajo consumo',font=('Sans',15,'bold')).pack(pady=18)
    tk.Label(root,text='Sin suspensión · Pantalla apagada en 60 s\nCPU en ahorro y turbo desactivado si es compatible\nWi-Fi desactivado · Solo cable Ethernet',wraplength=410).pack(pady=8)
    tk.Button(root,text='Activar modo ahorro',command=activar,padx=18,pady=8).pack(pady=12)
    tk.Label(root,text='Requiere autorización de administrador.').pack()
    root.mainloop()
