# ARGUMENTOS: search big file archivos grandes tamano tamaño buscar carpeta subcarpetas gigabytes seleccionar borrar papelera limpiar disco
#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Search Big File: búsqueda y limpieza segura de archivos grandes en PTM."""
import datetime
import fnmatch
import os
import queue
import subprocess
import sys
import threading
import tkinter as tk
from pathlib import Path
from tkinter import filedialog, messagebox, ttk

TOOL_NAME = "Search Big File"
TOOL_VERSION = "1.0.0"
TOOL_DESCRIPTION = (
    "Busca archivos desde un tamaño mínimo en una carpeta o subcarpetas; "
    "permite seleccionar varios y enviarlos a la papelera."
)
UNITS = {"B": 1, "KB": 1024, "MB": 1024 ** 2, "GB": 1024 ** 3, "TB": 1024 ** 4}
MAX_RESULTS = 50000


def human_size(value):
    number = float(value)
    for unit in ("B", "KB", "MB", "GB", "TB"):
        if number < 1024 or unit == "TB":
            return f"{number:,.2f} {unit}" if unit != "B" else f"{int(number):,} B"
        number /= 1024
    return f"{number:,.2f} TB"


def minimum_bytes(value, unit):
    raw = value.strip().replace(",", ".")
    try:
        amount = float(raw)
    except ValueError as exc:
        raise ValueError("Escribe un tamaño válido, por ejemplo 100 o 1,5.") from exc
    if not (0 <= amount < float("inf")):
        raise ValueError("El tamaño debe ser un número finito mayor o igual que cero.")
    return int(amount * UNITS[unit])


def match_name(name, pattern):
    pattern = pattern.strip().casefold().replace("%", "*")
    if not pattern:
        return True
    if any(char in pattern for char in ("*", "?", "[")):
        return fnmatch.fnmatch(name.casefold(), pattern)
    return pattern in name.casefold()


def scan_folder(root, recursive, threshold, pattern, output, cancel, token):
    """Escanea sin seguir enlaces simbólicos ni bloquear la interfaz Tk."""
    stack = [root]
    directories = scanned = found = skipped = 0
    over_limit = False
    batch = []

    def publish(kind, payload):
        while not cancel.is_set():
            try:
                output.put((token, kind, payload), timeout=0.15)
                return True
            except queue.Full:
                continue
        return False

    try:
        while stack and not cancel.is_set():
            folder = stack.pop()
            try:
                with os.scandir(folder) as iterator:
                    directories += 1
                    for entry in iterator:
                        if cancel.is_set():
                            break
                        try:
                            if entry.is_dir(follow_symlinks=False):
                                if recursive:
                                    stack.append(entry.path)
                                continue
                            if not entry.is_file(follow_symlinks=False):
                                continue
                            scanned += 1
                            info = entry.stat(follow_symlinks=False)
                            if info.st_size >= threshold and match_name(entry.name, pattern):
                                found += 1
                                if found <= MAX_RESULTS:
                                    batch.append((
                                        entry.path, info.st_size, info.st_mtime,
                                        info.st_mtime_ns, info.st_dev, info.st_ino,
                                    ))
                                else:
                                    over_limit = True
                            if len(batch) >= 50:
                                if not publish("batch", batch):
                                    break
                                batch = []
                            if scanned % 500 == 0:
                                publish("progress", (directories, scanned, found, skipped))
                        except OSError:
                            skipped += 1
            except OSError:
                skipped += 1
            if batch:
                if not publish("batch", batch):
                    break
                batch = []
            publish("progress", (directories, scanned, found, skipped))
    except Exception as exc:
        publish("error", str(exc))
    finally:
        # No bloquear el hilo si el usuario cierra la pestaña.
        try:
            output.put_nowait((token, "done", (
                directories, scanned, found, skipped, cancel.is_set(), over_limit
            )))
        except queue.Full:
            pass


class SearchBigFile(ttk.Frame):
    def __init__(self, parent, app=None):
        super().__init__(parent, padding=10)
        self.app = app
        self.folder_var = tk.StringVar(value=str(Path.home()))
        self.size_var = tk.StringVar(value="100")
        self.unit_var = tk.StringVar(value="MB")
        self.name_var = tk.StringVar()
        self.recursive_var = tk.BooleanVar(value=True)
        self.status_var = tk.StringVar(value="Elige una carpeta y pulsa Buscar.")
        self.selection_var = tk.StringVar(value="Seleccionados: 0 archivos")
        self.counters_var = tk.StringVar(value="0 coincidencias")
        self.events = queue.Queue(maxsize=3000)
        self.stop_signal = threading.Event()
        self.running = False
        self.deleting = False
        self.session = 0
        self.records = {}
        self.total_size = 0
        self.found_total = 0
        self.sort_column = "bytes"
        self.sort_desc = True
        self.folder_paths = {}
        self.closed = False
        self._build_ui()
        self._reset_folder_tree(Path.home())
        self.after(100, self._poll_events)
        self.bind("<Destroy>", self._on_destroy, add="+")

    def _build_ui(self):
        title = ttk.Frame(self)
        title.pack(fill="x", pady=(0, 9))
        ttk.Label(title, text="SEARCH BIG FILE", font=("Segoe UI", 16, "bold")).pack(side="left")
        ttk.Label(title, text="v" + TOOL_VERSION, foreground="#547491").pack(side="right")

        filter_box = ttk.LabelFrame(self, text="1. Buscar archivos grandes", padding=9)
        filter_box.pack(fill="x")
        filter_box.columnconfigure(1, weight=1)
        ttk.Label(filter_box, text="Carpeta:").grid(row=0, column=0, sticky="w")
        self.folder_entry = ttk.Entry(filter_box, textvariable=self.folder_var)
        self.folder_entry.grid(row=0, column=1, columnspan=3, sticky="ew", padx=(9, 8))
        ttk.Button(filter_box, text="Examinar...", command=self.choose_folder).grid(row=0, column=4)
        ttk.Label(filter_box, text="Tamaño desde:").grid(row=1, column=0, sticky="w", pady=(9, 0))
        ttk.Entry(filter_box, textvariable=self.size_var, width=11).grid(
            row=1, column=1, sticky="w", padx=(9, 4), pady=(9, 0)
        )
        ttk.Combobox(filter_box, textvariable=self.unit_var, values=list(UNITS),
                     state="readonly", width=5).grid(row=1, column=2, sticky="w", pady=(9, 0))
        ttk.Label(filter_box, text="Nombre (opcional):").grid(
            row=1, column=3, sticky="e", padx=(10, 4), pady=(9, 0)
        )
        name_entry = ttk.Entry(filter_box, textvariable=self.name_var, width=20)
        name_entry.grid(row=1, column=4, sticky="ew", pady=(9, 0))
        name_entry.bind("<Return>", lambda _e: self.search())
        controls = ttk.Frame(filter_box)
        controls.grid(row=2, column=0, columnspan=5, sticky="ew", pady=(11, 0))
        ttk.Checkbutton(controls, text="Incluir subcarpetas",
                        variable=self.recursive_var).pack(side="left")
        self.search_btn = ttk.Button(controls, text="Buscar archivos grandes", command=self.search)
        self.search_btn.pack(side="right", padx=(6, 0))
        self.stop_btn = ttk.Button(controls, text="Detener", command=self.stop, state="disabled")
        self.stop_btn.pack(side="right")

        pane = ttk.PanedWindow(self, orient="horizontal")
        pane.pack(fill="both", expand=True, pady=(9, 6))

        left = ttk.LabelFrame(pane, text="2. Carpetas", padding=5)
        left.columnconfigure(0, weight=1)
        left.rowconfigure(0, weight=1)
        self.folder_tree = ttk.Treeview(left, show="tree", selectmode="browse", height=16)
        self.folder_tree.grid(row=0, column=0, sticky="nsew")
        fscroll = ttk.Scrollbar(left, orient="vertical", command=self.folder_tree.yview)
        fscroll.grid(row=0, column=1, sticky="ns")
        self.folder_tree.configure(yscrollcommand=fscroll.set)
        self.folder_tree.bind("<<TreeviewOpen>>", self._expand_folder)
        self.folder_tree.bind("<<TreeviewSelect>>", self._folder_selected)
        ttk.Button(left, text="Ir a la carpeta superior", command=self.up_folder).grid(
            row=1, column=0, columnspan=2, sticky="ew", pady=(6, 0)
        )
        pane.add(left, weight=1)

        right = ttk.LabelFrame(pane, text="3. Resultados (Ctrl+A selecciona todos)", padding=5)
        right.columnconfigure(0, weight=1)
        right.rowconfigure(0, weight=1)
        cols = ("name", "size", "folder", "modified")
        self.tree = ttk.Treeview(right, columns=cols, show="headings", selectmode="extended")
        self.tree.grid(row=0, column=0, sticky="nsew")
        config = (
            ("name", "Archivo", 240, "w"),
            ("size", "Tamaño", 110, "e"),
            ("folder", "Ubicación", 380, "w"),
            ("modified", "Modificado", 148, "w"),
        )
        for key, label, width, anchor in config:
            self.tree.heading(key, text=label, command=lambda col=key: self.sort_results(col))
            self.tree.column(key, width=width, minwidth=80, anchor=anchor)
        scrollbar = ttk.Scrollbar(right, orient="vertical", command=self.tree.yview)
        scrollbar.grid(row=0, column=1, sticky="ns")
        hscroll = ttk.Scrollbar(right, orient="horizontal", command=self.tree.xview)
        hscroll.grid(row=1, column=0, sticky="ew")
        self.tree.configure(yscrollcommand=scrollbar.set, xscrollcommand=hscroll.set)
        self.tree.bind("<<TreeviewSelect>>", lambda _e: self._update_selection())
        self.tree.bind("<Control-a>", self.select_all)
        self.tree.bind("<Delete>", lambda _e: self.delete_selected())
        self.tree.bind("<Double-1>", lambda _e: self.open_location())
        self.tree.bind("<Button-3>", self._context_menu)
        pane.add(right, weight=4)

        action_bar = ttk.Frame(self)
        action_bar.pack(fill="x", pady=(0, 5))
        ttk.Button(action_bar, text="Seleccionar todos", command=self.select_all).pack(side="left")
        ttk.Button(action_bar, text="Deseleccionar", command=lambda: self.tree.selection_remove(
            self.tree.selection())).pack(side="left", padx=6)
        ttk.Button(action_bar, text="Abrir carpeta", command=self.open_location).pack(side="left")
        ttk.Button(action_bar, text="Copiar ruta", command=self.copy_paths).pack(side="left", padx=6)
        self.delete_btn = ttk.Button(
            action_bar, text="Enviar seleccionados a papelera", command=self.delete_selected
        )
        self.delete_btn.pack(side="right")
        self._toggle_delete_button()

        bottom = ttk.Frame(self)
        bottom.pack(fill="x")
        ttk.Label(bottom, textvariable=self.counters_var).pack(side="left")
        ttk.Label(bottom, textvariable=self.selection_var).pack(side="right")
        ttk.Label(self, textvariable=self.status_var, wraplength=1050).pack(
            fill="x", pady=(4, 0), anchor="w"
        )

        self.menu = tk.Menu(self, tearoff=0)
        self.menu.add_command(label="Abrir carpeta", command=self.open_location)
        self.menu.add_command(label="Copiar ruta", command=self.copy_paths)
        self.menu.add_separator()
        self.menu.add_command(label="Enviar a papelera", command=self.delete_selected)

    def _on_destroy(self, event):
        if event.widget is self:
            self.on_close()

    def on_close(self):
        self.closed = True
        self.stop_signal.set()

    def _safe_root(self):
        root = Path(self.folder_var.get().strip()).expanduser().resolve()
        if not root.is_dir():
            raise ValueError("La carpeta elegida no existe o no es accesible.")
        return root

    def choose_folder(self):
        if self.running or self.deleting:
            return
        initial = self.folder_var.get()
        if not Path(initial).is_dir():
            initial = str(Path.home())
        folder = filedialog.askdirectory(parent=self, initialdir=initial,
                                          title="Seleccionar carpeta para buscar")
        if folder:
            root = Path(folder).resolve()
            self.folder_var.set(str(root))
            self._reset_folder_tree(root)

    def up_folder(self):
        if self.running or self.deleting:
            return
        try:
            path = self._safe_root().parent
        except (OSError, ValueError):
            path = Path.home()
        self.folder_var.set(str(path))
        self._reset_folder_tree(path)

    def _reset_folder_tree(self, root):
        self.folder_tree.delete(*self.folder_tree.get_children(""))
        self.folder_paths.clear()
        iid = self.folder_tree.insert("", "end", text=str(root), open=True)
        self.folder_paths[iid] = str(root)
        self._populate_children(iid)
        self.folder_tree.selection_set(iid)

    def _populate_children(self, iid):
        path = self.folder_paths.get(iid)
        if not path:
            return
        old = self.folder_tree.get_children(iid)
        if old:
            self.folder_tree.delete(*old)
        try:
            with os.scandir(path) as iterator:
                folders = [
                    (item.name.casefold(), item.name, item.path)
                    for item in iterator if item.is_dir(follow_symlinks=False)
                ]
            folders.sort()
            for _order, name, folder_path in folders[:350]:
                child = self.folder_tree.insert(iid, "end", text=name)
                self.folder_paths[child] = folder_path
                self.folder_tree.insert(child, "end", text="...")
            if len(folders) > 350:
                self.folder_tree.insert(iid, "end", text="(Más carpetas: usar Examinar...)")
        except OSError:
            self.folder_tree.insert(iid, "end", text="(Sin acceso)")

    def _expand_folder(self, _event=None):
        iid = self.folder_tree.focus()
        if iid and iid in self.folder_paths:
            self._populate_children(iid)

    def _folder_selected(self, _event=None):
        if self.running or self.deleting:
            return
        selected = self.folder_tree.selection()
        if selected and selected[0] in self.folder_paths:
            self.folder_var.set(self.folder_paths[selected[0]])

    def search(self):
        if self.running or self.deleting:
            return
        try:
            root = self._safe_root()
            threshold = minimum_bytes(self.size_var.get(), self.unit_var.get())
        except (ValueError, OSError, KeyError) as exc:
            messagebox.showerror(TOOL_NAME, str(exc), parent=self)
            return
        if threshold == 0 and not messagebox.askyesno(
            TOOL_NAME, "El tamaño mínimo es 0: podrían aparecer muchísimos archivos. ¿Continuar?",
            parent=self
        ):
            return
        self.session += 1
        token = self.session
        self.stop_signal = threading.Event()
        self.events = queue.Queue(maxsize=3000)
        self.records.clear()
        self.tree.delete(*self.tree.get_children(""))
        self.total_size = 0
        self.found_total = 0
        self.running = True
        self.search_btn.configure(state="disabled")
        self.stop_btn.configure(state="normal")
        self._toggle_delete_button()
        self.status_var.set("Buscando... Los resultados aparecen en tiempo real.")
        self.counters_var.set("Escaneando...")
        self.selection_var.set("Seleccionados: 0 archivos")
        threading.Thread(
            target=scan_folder,
            args=(str(root), self.recursive_var.get(), threshold,
                  self.name_var.get(), self.events, self.stop_signal, token),
            daemon=True,
        ).start()

    def stop(self):
        if self.running:
            self.stop_signal.set()
            self.stop_btn.configure(state="disabled")
            self.status_var.set("Deteniendo búsqueda...")

    def _poll_events(self):
        if self.closed:
            return
        for _ in range(100):
            try:
                token, kind, data = self.events.get_nowait()
            except queue.Empty:
                break
            if token != self.session:
                continue
            if kind == "batch":
                for path, size, mtime, mtime_ns, dev, inode in data:
                    iid = f"file{len(self.records) + 1}"
                    self.records[iid] = {
                        "path": Path(path), "size": size, "mtime_ns": mtime_ns,
                        "dev": dev, "inode": inode,
                    }
                    modified = datetime.datetime.fromtimestamp(mtime).strftime(
                        "%Y-%m-%d %H:%M"
                    )
                    self.tree.insert("", "end", iid=iid, values=(
                        Path(path).name, human_size(size), str(Path(path).parent), modified
                    ))
                    self.total_size += size
            elif kind == "progress":
                folders, checked, found, skipped = data
                self.found_total = found
                self.counters_var.set(
                    f"{found:,} coincidencias  |  {checked:,} archivos revisados"
                    f"  |  {folders:,} carpetas  |  {skipped:,} inaccesibles"
                )
            elif kind == "error":
                self.status_var.set("Error durante el escaneo: " + str(data))
            elif kind == "deleted":
                successes, errors = data
                self._finish_delete(successes, errors)
            elif kind == "done":
                folders, checked, found, skipped, cancelled, limited = data
                self.found_total = found
                self.running = False
                self.search_btn.configure(state="normal")
                self.stop_btn.configure(state="disabled")
                self._toggle_delete_button()
                self.counters_var.set(
                    f"{found:,} coincidencias  |  {checked:,} archivos  | "
                    f"{folders:,} carpetas  |  {human_size(self.total_size)} visibles"
                )
                note = "Búsqueda detenida" if cancelled else "Búsqueda finalizada"
                if limited:
                    note += f". Se muestran solo los primeros {MAX_RESULTS:,} resultados"
                if skipped:
                    note += f". {skipped:,} elementos inaccesibles"
                self.status_var.set(note + ".")
        self.after(100, self._poll_events)

    def sort_results(self, column):
        if self.running:
            self.status_var.set("La clasificación estará disponible cuando termine la búsqueda.")
            return
        if self.sort_column == column:
            self.sort_desc = not self.sort_desc
        else:
            self.sort_column = column
            self.sort_desc = (column == "size")
        if column == "size":
            key = lambda iid: self.records[iid]["size"]
        elif column == "modified":
            key = lambda iid: self.records[iid]["mtime_ns"]
        elif column == "folder":
            key = lambda iid: str(self.records[iid]["path"].parent).casefold()
        else:
            key = lambda iid: self.records[iid]["path"].name.casefold()
        for index, iid in enumerate(sorted(self.records, key=key, reverse=self.sort_desc)):
            self.tree.move(iid, "", index)

    def _selected(self):
        return [
            (iid, self.records[iid]) for iid in self.tree.selection()
            if iid in self.records
        ]

    def _update_selection(self):
        selected = self._selected()
        self.selection_var.set(
            f"Seleccionados: {len(selected)} archivos  |  "
            f"{human_size(sum(record['size'] for _iid, record in selected))}"
        )
        self._toggle_delete_button()

    def _toggle_delete_button(self):
        if not hasattr(self, "delete_btn"):
            return
        state = "normal" if not self.running and not self.deleting and self._selected() else "disabled"
        self.delete_btn.configure(state=state)

    def select_all(self, _event=None):
        if self.records:
            self.tree.selection_set(list(self.records))
        return "break"

    def open_location(self):
        selected = self._selected()
        if not selected:
            return
        path = selected[0][1]["path"]
        try:
            if sys.platform == "win32":
                os.startfile(str(path.parent))
            elif sys.platform == "darwin":
                subprocess.Popen(["open", "-R", str(path)])
            else:
                subprocess.Popen(["xdg-open", str(path.parent)],
                                 stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        except Exception as exc:
            messagebox.showerror(TOOL_NAME, f"No se pudo abrir la carpeta:\n{exc}", parent=self)

    def copy_paths(self):
        selected = self._selected()
        if not selected:
            return
        self.clipboard_clear()
        self.clipboard_append("\n".join(str(item["path"]) for _iid, item in selected))
        self.status_var.set(f"Se copiaron {len(selected)} rutas al portapapeles.")

    def _context_menu(self, event):
        iid = self.tree.identify_row(event.y)
        if iid and iid not in self.tree.selection():
            self.tree.selection_set(iid)
        try:
            self.menu.tk_popup(event.x_root, event.y_root)
        finally:
            self.menu.grab_release()

    def delete_selected(self):
        if self.running or self.deleting:
            return "break"
        chosen = self._selected()
        if not chosen:
            return "break"
        total = sum(record["size"] for _iid, record in chosen)
        if not messagebox.askyesno(
            "Confirmar envío a la papelera",
            f"¿Enviar {len(chosen):,} archivo(s) a la papelera?\n\n"
            f"Tamaño total: {human_size(total)}\n\n"
            "Se enviarán únicamente los archivos seleccionados. "
            "No se borrarán carpetas completas.\n"
            "No se realizará eliminación permanente automática.",
            parent=self,
            icon="warning",
        ):
            return "break"

        try:
            from send2trash import send2trash
        except ImportError:
            messagebox.showerror(
                "Falta una dependencia",
                "No está disponible send2trash. Vuelve a abrir la herramienta "
                "para que PTM instale sus dependencias.",
                parent=self,
            )
            return "break"

        self.deleting = True
        self._toggle_delete_button()
        self.search_btn.configure(state="disabled")
        self.status_var.set(f"Enviando {len(chosen)} archivos a la papelera...")

        def worker():
            successes, errors = [], []
            root = Path(self.folder_var.get()).expanduser().resolve()
            for iid, record in chosen:
                path = record["path"]
                try:
                    resolved = path.resolve()
                    if not resolved.is_relative_to(root):
                        raise ValueError("La ruta ya no pertenece a la carpeta examinada.")
                    info = path.lstat()
                    if not path.is_file() or path.is_symlink():
                        raise ValueError("Ya no es un archivo normal.")
                    if (
                        info.st_size != record["size"]
                        or info.st_mtime_ns != record["mtime_ns"]
                        or info.st_dev != record["dev"]
                        or info.st_ino != record["inode"]
                    ):
                        raise ValueError("El archivo cambió después de la búsqueda.")
                    send2trash(str(path))
                    successes.append(iid)
                except Exception as exc:
                    errors.append(f"{path}: {exc}")
            # La cola está acotada: no bloquear indefinidamente el cierre.
            while not self.closed:
                try:
                    self.events.put((self.session, "deleted", (successes, errors)), timeout=0.2)
                    break
                except queue.Full:
                    continue

        threading.Thread(target=worker, daemon=True).start()
        return "break"

    def _finish_delete(self, successes, errors):
        self.deleting = False
        for iid in successes:
            record = self.records.pop(iid, None)
            if record:
                self.total_size -= record["size"]
            if self.tree.exists(iid):
                self.tree.delete(iid)
        self._update_selection()
        self.search_btn.configure(state="normal")
        self.status_var.set(
            f"Se enviaron {len(successes)} archivos a la papelera. "
            f"No enviados: {len(errors)}."
        )
        if errors:
            sample = "\n".join(errors[:7])
            messagebox.showwarning(
                "Archivos que no se pudieron mover",
                sample + ("\n..." if len(errors) > 7 else ""),
                parent=self,
            )


App = SearchBigFile


def main():
    root = tk.Tk()
    root.title(f"{TOOL_NAME} v{TOOL_VERSION}")
    root.geometry("1180x700")
    tool = App(root)
    tool.pack(fill="both", expand=True)
    root.protocol("WM_DELETE_WINDOW", lambda: (tool.on_close(), root.destroy()))
    root.mainloop()


if __name__ == "__main__":
    main()
