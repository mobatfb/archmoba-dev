# WATITA

Red social experimental de videos breves. La APK Android abre el cliente web publicado mediante WebView.

- Cámara: 3–10 segundos, objetivo de 1,25 Mbps. Galería: 5–10 segundos. Las publicaciones existentes se pueden recortar desde 3 segundos. El editor usa WebCodecs con un máximo de 1280 px, 1,6 Mbps de video y 96 kbps de audio.
- Publicaciones: descripción de hasta 100 caracteres y cinco hashtags, miniatura, metadatos y comentarios en hosting.
- Descubrimiento: inicio único automático que pondera hashtags de los likes y conserva aleatoriedad; búsqueda de videos, usuarios y hashtags populares; recuperación del último video.
- Interacciones: seguidores, respuestas a comentarios, favoritos, notificaciones dentro de la aplicación, likes acumulativos guardados en el servidor. Los contadores locales históricos no se importan.
- Moderación: denuncias y cuarentena reversible de publicaciones mediante admin.php, separado del acceso demo. Configurar WATITA_ADMIN_PASSWORD_HASH en el entorno privado de PHP con un hash de password_hash de una contraseña administrativa robusta. Sin ese valor, el panel está deshabilitado. No guardar credenciales en GitHub.
- Autenticación OTP de demostración: no verifica la propiedad del correo. No usar esta demo en producción. Para editar o eliminar una publicación se necesitan la sesión del autor y la clave del video guardada en el navegador donde se publicó.
- Los datos sociales se guardan en un JSON privado protegido por bloqueo y escritura atómica. Cada cuenta guarda por separado el último video reproducido. Las consultas periódicas usan la revisión del estado social para evitar reenviar los perfiles y el catálogo si nada cambió.
- El actualizador protegido update.php consume version.json. No incluye respaldo ni datos de usuarios. La actualización web no requiere recompilar la APK.
- Una denuncia oculta la publicación para esa cuenta. Dos denuncias pendientes de cuentas distintas retiran el video y la miniatura a almacenamiento privado. El autor lo puede consultar en Mis videos y moderación puede revisarlo o restaurarlo. Los enlaces ya descargados o almacenados por terceros no pueden revocarse retroactivamente.
