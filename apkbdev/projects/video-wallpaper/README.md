# Video Fondo

Fondo animado Android que permite elegir un MP4 local, previsualizarlo sin sonido y aplicarlo en bucle mediante el selector de Android. El video se copia al almacenamiento privado de la app; no necesita permiso general de archivos ni conexión a Internet. Cambiar de video actualiza el fondo activo. Se pausa cuando no es visible.

Al aplicar, Android muestra las opciones de pantalla de inicio y, si el dispositivo lo admite, inicio y bloqueo. El soporte de pantalla de bloqueo y el comportamiento del bucle dependen del fabricante, el códec del video y la versión de Android. La vista previa puede diferir del recorte del fondo.

Compilar: `python3 apkbdev/tools/build_apk.py --project video-wallpaper`. El APK debug es para pruebas.
