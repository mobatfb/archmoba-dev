"""Omni IA | Preparación y prueba local de Qwen. Python 3.9+ con Tk."""
import ctypes
import http.client
import json
import os
import platform
import queue
import shutil
import subprocess
import tempfile
import threading
import time
import tkinter as tk
import urllib.request
import webbrowser
from pathlib import Path
from tkinter import ttk, messagebox, filedialog
from tkinter.scrolledtext import ScrolledText

MODEL = "qwen3.5:4b"
SETUP = "https://ollama.com/download/OllamaSetup.exe"
WIN = os.name == "nt"
FLAGS = getattr(subprocess, "CREATE_NO_WINDOW", 0)
GIB = 1024**3
PROMPT = "Hola, desde ahora te llamas Omni IA. Presentate en espanol y explicame brevemente tus capacidades."
BG, INK, ACC = "#eef1fb", "#233155", "#603fd1"
events = queue.Queue()
cancel = threading.Event()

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
            obj = json.load(r)
            if obj.get("error"):
                raise RuntimeError(obj["error"])
            return obj
        last = None
        for line in r:
            check()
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
    except (OSError,http.client.HTTPException):
        return None

def binary():
    if WIN:
        path = Path(os.environ["LOCALAPPDATA"])/"Programs"/"Ollama"/"ollama.exe"
        if path.is_file():
            return str(path)
    return shutil.which("ollama")

def install():
    if not WIN:
        webbrowser.open("https://ollama.com/download")
        raise RuntimeError("Instala Ollama desde su página oficial y vuelve a iniciar la prueba.")
    if not ask("Falta Ollama. ¿Descargar el instalador oficial de ollama.com y abrirlo?\n\nCompleta el asistente de Windows. Después se descargará Qwen (aprox. 3,3 GB)."):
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
            subprocess.Popen([exe,"serve"],env=env,stdin=subprocess.DEVNULL,
                stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL,creationflags=FLAGS)
        cancel.wait(1)
    raise RuntimeError("No responde la API local. Abre Ollama y pulsa Reintentar.")

def run():
    stage(1,"Revisando el equipo")
    log(platform.system()+" "+platform.release()+"  ·  "+(platform.processor() or platform.machine()))
    log(f"Hilos lógicos: {os.cpu_count()}  ·  Espacio libre en el perfil: {shutil.disk_usage(Path.home()).free/GIB:.1f} GiB")
    ram()
    v = connect()
    log(f"Ollama {v}  ·  API local disponible")
    stage(3,"Buscando "+MODEL)
    names = [m.get("name") or m.get("model") for m in api("tags")["models"]]
    if MODEL not in names:
        log("Descargando Qwen. El progreso corresponde a cada componente.")
        api("pull",{"model":MODEL,"stream":True},timeout=900,progress=True)
    else:
        log("Qwen ya está instalado. Se omite la descarga.")
    info = api("show",{"model":MODEL})
    d = info.get("details",{})
    log(f"{MODEL}  ·  {d.get('parameter_size','')}  ·  {d.get('quantization_level','')}")
    log("Capacidades: "+", ".join(info.get("capabilities",[])))
    if info.get("remote_host") or info.get("remote_model"):
        raise RuntimeError("El modelo apunta a un servicio remoto. Se omitió la prueba.")
    stage(4,"Ejecutando la prueba local de Omni IA")
    m = ram()
    if m and m[1]<4 and not ask("Hay menos de 4 GiB disponibles. El equipo podría ralentizarse. Puedes cerrar otras aplicaciones antes de seguir. ¿Ejecutar la prueba ahora?"):
        raise Cancelled()
    log("Contexto 2048  ·  Máximo 150 tokens  ·  Temperatura 0,7  ·  Razonamiento desactivado")
    r = api("generate",{"model":MODEL,"prompt":PROMPT,"stream":False,"think":False,
              "keep_alive":"5m","options":{"num_ctx":2048,"temperature":0.7,"num_predict":150}})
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
        if MODEL in (model.get("name"),model.get("model")):
            size = model.get("size",0)
            gpu = model.get("size_vram")
            log(f"Memoria del modelo: {size/1e9:.2f} GB  ·  Contexto: {model.get('context_length','—')}")
            if size and gpu is not None:
                log(f"Distribución de memoria: {100*(1-gpu/size):.0f}% CPU / {100*gpu/size:.0f}% GPU")
    ram()
    log("Prueba completada. La API queda disponible en http://127.0.0.1:11434")
    log("Referencia del Dell: 10,12 tokens/s y 20,45 s en la primera ejecución.")

def worker():
    try:
        run()
    except Cancelled:
        emit("finish","Prueba detenida",False)
    except Exception as exc:
        log("Error: "+str(exc))
        emit("finish","Revisa el registro y vuelve a intentarlo",False)
    else:
        emit("finish","Omni IA respondió correctamente",True)

class Window:
    def __init__(self,root):
        self.root=root
        self.busy=False
        root.title("Omni IA  |  Configuración local")
        root.configure(bg=BG)
        root.geometry("760x640")
        root.minsize(570,480)
        root.protocol("WM_DELETE_WINDOW",self.close)
        def label(parent,text,size=10,color=INK,bg=BG,bold=False):
            return tk.Label(parent,text=text,fg=color,bg=bg,font=("Segoe UI",size,"bold" if bold else "normal"),anchor="w")
        head=tk.Frame(root,bg=INK,padx=22,pady=15)
        head.pack(fill="x")
        label(head,"Omni IA",20,"white",INK,True).pack(side="left")
        label(head,"QWEN 3.5  /  4B     •     LOCAL",10,"#bcd8ff",INK,True).pack(side="right")
        main=tk.Frame(root,bg=BG,padx=20,pady=12)
        main.pack(fill="both",expand=True)
        self.state=label(main,"Preparar Ollama y probar Qwen",13,INK,BG,True)
        self.state.pack(fill="x")
        self.bar=ttk.Progressbar(main,maximum=100)
        self.bar.pack(fill="x",pady=(8,13))
        stats=tk.Frame(main,bg=BG)
        stats.pack(fill="x")
        self.values=[]
        for i,name in enumerate(("Tokens / segundo","Tiempo total","RAM disponible")):
            stats.columnconfigure(i,weight=1,uniform="card")
            card=tk.Frame(stats,bg="white",padx=12,pady=8)
            card.grid(row=0,column=i,sticky="ew",padx=(0 if i==0 else 5,0 if i==2 else 5))
            label(card,name,10,"#536183","white").pack(fill="x")
            val=label(card,"—",16,ACC,"white",True)
            val.pack(fill="x")
            self.values.append(val)
        foot=tk.Frame(main,bg=BG)
        foot.pack(side="bottom",fill="x",pady=(12,2))
        def button(text,cmd,color=INK):
            return tk.Button(foot,text=text,command=cmd,bg=color,fg="white",activebackground="#45527e",activeforeground="white",relief="flat",cursor="hand2",font=("Segoe UI",10,"bold"),padx=14,pady=9)
        self.startbtn=button("Preparar y probar",self.start,ACC)
        self.startbtn.pack(side="right")
        self.stopbtn=button("Detener",self.stop)
        self.stopbtn.pack(side="right",padx=8)
        self.stopbtn.config(state="disabled")
        self.savebtn=button("Guardar informe",self.save)
        self.savebtn.pack(side="left")
        self.savebtn.config(state="disabled")
        label(main,"Registro de la prueba",10,INK,BG,True).pack(fill="x",pady=(12,5))
        self.out=ScrolledText(main,wrap="word",height=6,font=("Segoe UI",11),bg="white",fg=INK,relief="flat",padx=12,pady=10)
        self.out.pack(fill="both",expand=True)
        self.write("Pulsa Preparar y probar. Si falta Ollama, se abrirá su instalador en Windows. Si falta Qwen, se descargará el modelo (aprox. 3,3 GB).\n\nSi ya tienes ambos, se reutilizarán. La prueba usa la API local. No se modifica la configuración permanente del modelo.")
        root.after(70,self.poll)
    def write(self,s,clear=False):
        self.out.config(state="normal")
        if clear:
            self.out.delete("1.0","end")
        self.out.insert("end",s+"\n")
        self.out.see("end")
        self.out.config(state="disabled")
    def start(self):
        if self.busy:
            return
        self.busy=True
        cancel.clear()
        self.startbtn.config(state="disabled")
        self.savebtn.config(state="disabled")
        self.stopbtn.config(state="normal")
        for v in self.values:
            v.config(text="—")
        self.write("Omni IA  ·  "+time.strftime("%Y-%m-%d %H:%M:%S"),True)
        threading.Thread(target=worker,daemon=True).start()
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
                self.startbtn.config(state="normal",text="Repetir prueba" if ok else "Reintentar")
                self.stopbtn.config(state="disabled")
                self.savebtn.config(state="normal")
        self.root.after(70,self.poll)

if __name__=="__main__":
    root=tk.Tk()
    Window(root)
    root.mainloop()
