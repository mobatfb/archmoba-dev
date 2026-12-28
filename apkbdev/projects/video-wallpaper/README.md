# Video Fondo

Fondo animado Android que permite elegir un MP4 local, previsualizarlo sin sonido y aplicarlo en bucle mediante el selector de Android. El video se copia al almacenamiento privado de la app; no necesita permiso general de archivos ni conexión a Internet. Cambiar de video actualiza el fondo activo. Se pausa cuando no es visible.

Al aplicar, Android muestra las opciones de pantalla de inicio y, si el dispositivo lo admite, inicio y bloqueo. El soporte de pantalla de bloqueo y el comportamiento del bucle dependen del fabricante, el códec del video y la versión de Android. La vista previa puede diferir del recorte del fondo.

Compilar: `python3 apkbdev/tools/build_apk.py --project video-wallpaper`. El APK debug es para pruebas.

Desde la versión 1.1 los controles permiten zoom de 1x a 3x y desplazamiento horizontal y vertical. El encuadre se guarda en el dispositivo y se aplica tanto a la vista previa como al fondo. La opción Centrar restablece los tres controles. En algunos lanzadores la superficie del fondo puede tener otra proporción a la pantalla física, por lo que el recorte puede variar.
