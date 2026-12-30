# WATITA

Red social experimental de vídeos breves. La web es la fuente de la interfaz; la APK Android abre el cliente publicado mediante WebView.

- Grabación y recorte de galería: de 5 a 10 segundos. Los vídeos de demostración se conservan.
- Publicaciones: descripción de hasta 100 caracteres y cinco hashtags, miniatura y metadatos. El archivo y los comentarios se conservan en el hosting.
- Navegación: inicio, perfil, favoritos, búsqueda y enlaces compartidos.
- Autenticación: OTP **de demostración**. No verifica realmente la propiedad del correo. Los favoritos y la actividad local dependen del navegador/dispositivo; la edición y eliminación verifican la clave de propiedad de la publicación. No utilizar esta demo como autenticación de producción.
- El actualizador protegido `update.php` consume el manifiesto `version.json` de GitHub o consulta la API. No incluye `respaldo/`, ni datos de usuarios, ni archivos de almacenamiento.
- La APK se construye en el proyecto `apkbdev/projects/watita/`. Una actualización instalada debe tener la misma firma Android.
