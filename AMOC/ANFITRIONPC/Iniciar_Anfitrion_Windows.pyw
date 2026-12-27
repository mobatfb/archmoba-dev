#!/usr/bin/env python3
"""Inicia el anfitrión de Windows con pythonw, sin ventana de consola."""
import os
import runpy
import sys
import tkinter as tk
from tkinter import messagebox
from pathlib import Path

if sys.platform != "win32":
    raise SystemExit("Este iniciador es para Windows.")
os.chdir(Path(__file__).resolve().parent)
try:
    runpy.run_path(str(Path(__file__).with_name("AMOC_Anfitrion.py")), run_name="__main__")
except Exception as exc:
    root = tk.Tk()
    root.withdraw()
    messagebox.showerror("OmniControl", "No se pudo iniciar el anfitrión.\n" + str(exc), parent=root)
    root.destroy()
    raise SystemExit(1)
