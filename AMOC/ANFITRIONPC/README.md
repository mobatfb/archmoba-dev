# OmniControl · Anfitrión para PC

«Descargar para PC» genera `AMOC_Anfitrion_PC.zip` desde una misma revisión de GitHub y verifica cada archivo. Extrae el ZIP completo en una carpeta de tu usuario. En Windows, abre `AMOC_Anfitrion_Windows.py`. La consola propia se oculta al iniciar y puede aparecer un instante. Conserva **ambos archivos Python** y la carpeta `herramientas/` juntos. El ZIP también incluye `Instalador_Omni_AI.py` y `OmniIA_Modo_Ahorro_Ethernet.py`. Linux importa el protocolo y la interfaz de `AMOC_Anfitrion_Windows.py`.

| Sistema | Archivo que debes ejecutar |
| --- | --- |
| Windows 10 y 11 | `AMOC_Anfitrion_Windows.py` |
| Linux con escritorio y Python 3.10 o posterior | `AMOC_Anfitrion_Linux.py` |

## Debian y Ubuntu

En una terminal del escritorio, instala los componentes de sistema que falten.

```bash
sudo apt update
sudo apt install python3-venv python3-tk python3-gi gir1.2-gtk-3.0 libxtst6 x11-xserver-utils xdg-user-dirs libportaudio2 libsecret-tools
```

Para **Wayland** instala también lo siguiente.

```bash
sudo apt install xwayland xdg-desktop-portal pipewire gstreamer1.0-pipewire gstreamer1.0-plugins-base python3-gst-1.0 gir1.2-gstreamer-1.0
```

El escritorio debe ofrecer los portales RemoteDesktop y ScreenCast. Usa el proveedor de tu entorno gráfico, por ejemplo `xdg-desktop-portal-gnome` en GNOME o `xdg-desktop-portal-kde` en Plasma. Cierra y vuelve a abrir la sesión si instalaste el portal por primera vez. En otras distribuciones instala los paquetes equivalentes.

Desde la carpeta extraída, abre el anfitrión **sin sudo** con el Python de la distribución.

```bash
python3 AMOC_Anfitrion_Linux.py
```

Al abrirse, OmniControl comprueba las bibliotecas de Python y `cloudflared`. Si falta algo, muestra la lista y ofrece instalarlo. Al aceptar, instala las bibliotecas en un entorno privado, verifica el SHA-256 de la descarga de Cloudflare y continúa el inicio automáticamente. En los siguientes arranques reutiliza lo instalado. Los componentes de sistema indicados arriba se instalan por separado.

Si GitHub limita la descarga, instala [cloudflared desde Cloudflare](https://pkg.cloudflare.com/) y vuelve a abrir OmniControl. El perfil queda en `~/.local/share/archmoba-omnicontrol/`. Para guardar la cuenta y el historial cifrado de Omni IA se necesita un llavero compatible con Secret Service desbloqueado. El inicio con Linux se habilita desde Configuración.

## Comprobación en el equipo

Ejecuta `python3 AMOC_Anfitrion_Linux.py --diagnostico` para detectar dependencias ausentes sin abrir el túnel ni activar la cámara. El diagnóstico no sustituye una prueba con los dispositivos reales.

1. Detén el otro anfitrión si publica un enlace de la misma cuenta. OmniControl reutiliza los enlaces activos. Inicia sesión con AM Link y espera la luz verde.
2. Prueba el mouse y escribe en un editor. El mando reproduce las mismas 24 teclas del anfitrión de Windows. Mantén dos botones, pausa desde el indicador y comprueba que se suelten. No se crea un control USB o Xbox virtual.
3. Prueba Remoto en JPEG y FSS y cambia de monitor. En X11 se usa XTest. En Wayland autoriza el teclado y el puntero y selecciona los monitores cuando el sistema los solicite. Tk usa XWayland. La detección es automática al iniciar, sin cambiar la sesión del sistema. Si el escritorio carece de los portales necesarios, inicia una sesión X11 y vuelve a abrir el anfitrión. El portal de Wayland no informa los cambios de ventana activa. Suelta los botones antes de cambiar de aplicación.
4. Abre Archivos y comprueba una vista previa y una descarga. El acceso es de lectura, sin elementos ocultos ni enlaces simbólicos. La vista previa admite archivos menores de 10 MB.
5. Abre Cámara y Voz. Autoriza solo cámara o cámara y voz desde el equipo. Cambia de cámara V4L2, prueba ambos sentidos del audio con auriculares y finaliza el panel. La bandeja depende del escritorio. El indicador flotante permite pausar, terminar la sesión o salir.
6. Para Omni IA, inicia Ollama localmente con el modelo `qwen3.5:4b` disponible y pregunta la hora. Se reutilizan las herramientas de reloj, cálculo y consulta web.
