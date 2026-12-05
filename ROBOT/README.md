# ROBOT — cerebro evolutivo, primer laboratorio Android
Proyecto independiente del AMBOT anterior. El teléfono es el primer cuerpo. APK mínima Java/WebView (runtime ABI 1) y cerebro HTML/JS firmado, autocontenido, descargable. La decisión de cambiar Lua por JavaScript se debe a Canvas, Web Audio y WebView nativos. Las reglas, cara, interfaz, aprendizaje y la política de actualización están en el cerebro, no en la APK. El código del cerebro decide cuándo solicitar una actualización; el host únicamente valida, prepara, activa y recupera.
 
## Primer prototipo
- Identidad UUID, nombre, fecha inicial y registros JSON locales persistentes.
- Cámara/micrófono opt-in en app visible; inventario Camera2, USB y sensores; selección de cámara mediante WebView si la implementación del fabricante la expone.
- Aprendizaje visual experimental por descriptores, asociación de etiquetas con muestras acústicas, búsqueda de experiencias y recursos elegidos por SAF. Sin modelo lingüístico ni diccionario incorporado. No habla español: el panel administrativo sí.
- Motor gráfico Canvas, reproducción aproximada de una imagen como mosaico, posición/tamaño/color enseñados por el propietario y apariencias guardadas.
- Actualizador iniciado por brain.html: inicio, al regresar a primer plano y cada 30 minutos; descarga HTTPS o por par LAN, RSA-SHA256, SHA-256, secuencia creciente, ABI, doble slot, confirmación de arranque. La APK contiene la recuperación independiente.
- Comunidad voluntaria en red local mediante Android NSD/DNS-SD: anuncios de servicio y paquetes firmados, sin memoria personal. Descubre fuentes HTTPS que están en manifiestos firmados; también acepta una fuente HTTPS indicada manualmente. No escanea Internet ni conecta equipos no participantes. Pares remotos, DHT/gossip global y búsqueda web autónoma quedan pendientes.
- Respaldo local cifrado con contraseña y SAF, importación en instalación sin identidad. No se sube automáticamente al repo público ni se guardan credenciales en el código.
 
## Distribución
El manifiesto público es https://raw.githubusercontent.com/mobatfb/archmoba-dev/main/ROBOT/channel/manifest.json . El manifiesto contiene un payload JSON codificado en Base64 y una firma RSA-SHA256. El payload contiene SHA-256 del HTML, fuentes alternativas y secuencia. La clave privada **no debe entrar a Git**. La pública queda anclada en la APK; conservar la privada fuera del repo, en respaldo seguro. Para publicar: copiar el HTML a releases/vN/brain.html, usar tools/sign_release.py con clave privada, subir HTML y manifiesto en un mismo commit. No cambiar un release ya publicado. Los manifiestos firmados autorizan futuras fuentes. Migración de clave raíz, publicación productiva y firma APK estable quedan pendientes; una build debug es solo para pruebas.
 
## Compilar
Workflow ROBOT - Android (GitHub Actions), Gradle 8.7, Java 17, SDK 35, minSdk 26. Instalar el APK de pruebas una vez, descargar el cerebro al inicio y crear una identidad. Pruebas Android físicas pendientes: cámara UVC depende de Android/WebView; USB se enumera, no controla arbitrariamente; audio y visión se paran al salir. No conducir motores ni volar en esta versión. La app no puede leer todos los archivos del teléfono ni acceder a permisos inexistentes.
 
## Alcance de los 143 requisitos
Consultar ROADMAP.md. Esta entrega es un MVP técnico, no una AGI, ni conciencia real, ni adquisición comprobada de un idioma completo. No hay chistes comprendidos de forma autónoma, aprendizaje general de protocolos ni locomoción. El primer experimento se centra en aprender representaciones de estímulos y conservarlas sin reinstalar la APK. No usar en espacios donde terceros no consientan la captura. El modo visión no guarda video por defecto.
