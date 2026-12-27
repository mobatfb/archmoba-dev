# AMOC · Cliente web

## Instalación en cPanel

1. Usa un dominio o subdominio con certificado SSL y PHP 8.1 o posterior. Activa cURL y las sesiones de PHP.
2. Sube el contenido actualizado de `AMOC/WEBCLIENT/` a la carpeta pública del sitio, por ejemplo `public_html/amoc/`. Conserva las subcarpetas y deja `index.php` en la raíz del cliente. Actualiza el PHP, los scripts y las hojas de estilo juntos.
3. Abre la carpeta con HTTPS desde un navegador actualizado. En el PC inicia `AMOC_Anfitrion_Windows.py` y publica su enlace de AM Link.
4. Ingresa tu usuario y contraseña de AM Link y pulsa **Continuar**. Con **Recordar cuenta**, la próxima vez verás solo el indicador de carga mientras se valida el acceso. Si falla, podrás volver a ingresar los datos. Abre un panel. **Conectado** indica que el anfitrión confirmó la sesión del control.

La instalación funciona sin base de datos, Composer, Node ni servicios residentes en cPanel. El hosting necesita salida HTTPS hacia `raw.githubusercontent.com`, `api.github.com`, `api.isupol.edu.ec` y el subdominio de `trycloudflare.com` devuelto por AM Link. La latencia y los límites de solicitudes del hosting influyen especialmente en el mando.

## Uso

Inicio y Archivos se adaptan al espacio disponible. El botón de giro junto a Actualizar permite fijar la orientación de ambos en este navegador. También está disponible dentro de Archivos. El mouse, teclado, mando y control remoto conservan su orientación horizontal.

### Archivos remotos

1. Actualiza el cliente PHP y el anfitrión de Windows a la vez. Para Archivos se necesita `cryptography` en el Python del anfitrión (`py -m pip install cryptography` si aún no está instalado).
2. El anfitrión detecta las ubicaciones habituales del usuario y las unidades locales disponibles automáticamente. Al usar Archivos, la cuenta conectada puede explorar y descargar el contenido accesible para el usuario que ejecuta el anfitrión.
3. En la web, abre **Archivos**. Toca las carpetas para entrar. Abre las acciones de un archivo con doble clic, doble toque, pulsación de 550 ms o los tres puntos. En horizontal puedes recorrer la ruta, usar la barra lateral y ordenar por nombre, modificación, tipo o tamaño. En vertical usa el desplegable y las flechas. La búsqueda filtra la carpeta cargada. Si contiene más de 256 elementos, pulsa **Ver más** para ampliar los resultados.
4. **Visualizar** abre una ventana flotante para archivos de menos de 10 000 000 bytes. Admite imágenes, texto y código, PDF y multimedia compatibles con el navegador. En navegadores con descompresión compatible se muestra texto de DOCX, XLSX y PPTX, sin ejecutar macros. Los ZIP muestran sus entradas. El texto puede aparecer recortado. Los formatos no admitidos se pueden descargar.
5. **Descargar** y **Propiedades** no tienen el límite de la vista previa. Los datos se transfieren cifrados en bloques de hasta 1 MiB. Los navegadores con selector de guardado pueden escribir archivos grandes directamente en disco. Los demás necesitan memoria suficiente y soporte para descargas desde URL blob. En un WebView que no admite estas descargas, usa el navegador.
6. La pausa detiene las consultas. El cliente lee los archivos sin modificarlos, no sigue enlaces ni puntos de unión, omite archivos ocultos y del sistema y no descarga archivos con enlaces físicos múltiples.

### Controles

- **Inicio** permite actualizar el enlace con la flecha circular o F5. Si no guardaste la cuenta, vuelve a ingresar la contraseña. Toca el estado de la conexión para abrir Configuración y olvidar la cuenta.
- **Opciones** reúne pantalla completa (F11), mostrar u ocultar nombres, tema oscuro, vibración, descargas para Android y PC y cierre de sesión. Las descargas provienen de `AMOC/OmniControl.apk` y `AMOC/ANFITRIONPC/AMOC_Anfitrion_Windows.py` en GitHub.
- El navegador recuerda el tema y la vibración por dispositivo. Ambos empiezan desactivados. La vibración utiliza `navigator.vibrate(20)` al activar la opción, pulsar botones o hacer clic con el panel táctil. Depende del soporte del navegador o WebView y de los ajustes del teléfono. No se activa al arrastrar.
- **Cerrar sesión** desconecta el enlace y elimina el acceso automático de este navegador. Para volver a entrar, escribe tus credenciales.
- **Mouse** admite desplazamiento relativo, toque para clic izquierdo, pulsación de 550 ms para clic derecho, rueda y volumen. También acepta flechas, espacio, Intro, tecla de menú, Re Pág, Av Pág, +, − y M.
- **Teclado** envía solo los botones del panel. Usa ABC o Mayús para alternar entre mayúsculas y minúsculas, #+= para símbolos y 123 para el panel numérico. Ctrl y Alt se aplican a la siguiente tecla. Esc actúa en el PC y la flecha del encabezado vuelve al menú.
- **Mando** admite varias pulsaciones simultáneas, diagonales, dos palancas y pantalla completa con F11. En vertical gira el panel. En Perfiles puedes cambiar las 24 asignaciones y la zona muerta. **Guardar y usar** conserva los cambios en ese navegador.
- **Control remoto** comienza mostrando la pantalla principal entre dos columnas de controles. El botón junto a FSS cambia a la siguiente pantalla conectada, tanto en JPEG como en FSS. El cursor y los clics sobre la imagen se aplican a la pantalla mostrada. El botón **Modo** alterna entre Mando, Mouse y Teclado sin volver a abrir la sesión.
- Cuando ocultas la página, el cliente libera los controles. Al volver, toca el estado para reanudar. Si cambia el túnel, vuelve a consultar AM Link.

## Control remoto de Windows

1. En Windows, usa la versión de `AMOC_Anfitrion_Windows.py` que acompaña a este cliente. Para usar la captura MSS de FUTUREO, instala `py -m pip install Pillow cryptography mss` en el mismo Python del anfitrión. Si ya tienes Pillow y cryptography, basta con `py -m pip install mss`. Sin MSS la captura usa Pillow con el mismo codificador SMART. Reinicia el anfitrión. Mouse, teclado y mando independientes funcionan sin estas dependencias.
2. Una vez conectado AM Link, entra en **Control remoto**. La sesión se abre directamente con la cuenta AM Link.
3. El indicador del anfitrión y su menú contextual permiten pausar, reanudar y finalizar la sesión. Al pausar se oculta la imagen y se liberan las teclas. Al volver al menú, ocultar la página o terminar la sesión, puedes volver a conectarte desde el panel.
4. En **Mando** se usa el perfil activo. En **Mouse**, desliza en el panel táctil o toca un punto de la pantalla. Una pulsación larga hace clic derecho. Los botones de sensibilidad van de 10 a 100 %. En **Teclado**, enfoca primero el destino en la PC, escribe hasta 2048 caracteres y pulsa **Enviar**. Ctrl+C, Ctrl+V y Ctrl+X usan el portapapeles de Windows. El volumen se controla abajo a la izquierda en los tres modos.

### Botón FSS

El botón **FSS** junto a **Modo** cambia la transmisión sin cerrar la sesión activa. Al entrar en Control remoto se abre Mouse con FSS desactivado (botón gris). Los botones + y − de la pantalla ofrecen zoom de 1× a 4×. Arrastra la imagen ampliada para recorrerla. En modo Mouse el toque sigue apuntando a la posición correspondiente del escritorio. Ambos modos muestran el monitor principal con el puntero, sin audio, y conservan las proporciones de la imagen.

| Botón | Transmisión | Tamaño máximo | FPS objetivo | Calidad JPEG |
| --- | --- | --- | --- | --- |
| Verde | FUTUREO SMART STREAM · Equilibrado | 480 × 270 | 15 | 50 |
| Gris | JPEG original | 960 × 600 | 8 | 64 |

Equilibrado es el único perfil de FSS. El modo original muestra más detalle y omite los JPEG repetidos dentro de la ráfaga.

Con FSS, el anfitrión genera paquetes FS30 con una imagen base y hasta 256 colores. Renueva la base cada 3 segundos, al cambiar de dimensiones, al reanudar o si el navegador pierde la referencia. Entre bases, compara mosaicos de 16 × 16 y elige el paquete más pequeño entre píxeles RGB, índices de paleta y región JPEG. Si no hay ahorro, manda una base nueva. Si la captura coincide con la base, solo manda la cabecera. Cada cambio se aplica directamente sobre la base, sin depender de que hayan llegado los cambios anteriores.

Actualiza juntos el anfitrión y la carpeta web, incluido `js/smart.js`. AMOC transporta los paquetes por el canal HTTPS autenticado del cliente web. Las imágenes y los eventos de este modo se cifran con AES-GCM y claves separadas por sesión. No se guardan capturas en disco. La velocidad depende del equipo, el enlace y el hosting. PHP libera la sesión antes de transmitir. Si el intermediario retiene la salida, el navegador cambia a peticiones de un paquete por vez y, en FSS, conserva la referencia de la base. En ese caso la latencia limita los FPS. Los escritorios seguros y algunas ventanas con permisos elevados pueden bloquear la captura o las entradas.

### Comprobación después de actualizar

- Abre Control remoto y comprueba que se conecte directamente y el indicador del anfitrión muestre la sesión.
- Comprueba que el botón FSS esté gris y se muestre el modo Mouse al entrar. Pulsa **FSS** para activar SMART Equilibrado (verde) y vuelve a pulsarlo para regresar a JPEG original sin interrumpir la sesión.
- Abre el Bloc de notas, toca el área de edición en modo Mouse y envía texto con tildes desde Teclado. Prueba las flechas y el cambio de modo. Comprueba que el movimiento coincida con la imagen al girar el teléfono.
- Mantén una dirección del mando mientras pausas desde la PC. Comprueba que se suelte, desaparezca la imagen y no se aplique ninguna acción durante la pausa. Reanuda y selecciona **Finalizar sesión de control** en el menú contextual del indicador. Comprueba que la sesión se cierre.

## Privacidad y mantenimiento

Usa un hosting de confianza, preferiblemente un subdominio propio para este cliente. La contraseña pasa por PHP al consultar AM Link. La sesión PHP guarda el destino validado y datos de sesión. Las firmas y la comprobación del anfitrión se hacen en el navegador. **Recordar cuenta** guarda el acceso cifrado con una clave local de Web Crypto en IndexedDB. Evita esta opción en equipos compartidos. **Olvidar cuenta** borra el acceso de este navegador y cierra el enlace.

La configuración se lee de `config/amoc.json` en la rama principal del repositorio. Si cambia el servidor de AM Link, revisa el destino antes de actualizar `API_ALLOWLIST` en `php/config.php`. El servidor solo acepta el túnel publicado por AM Link y las rutas fijas de `canal.php`.

Los paneles se encuentran en `paneles/`, la comunicación PHP en `php/`, `cuenta.php` y `canal.php`, los eventos y el protocolo en `js/`. Las láminas del cliente Python están integradas en `assets/arte-003b.css` y el diseño en `assets/cliente-003b.css` y `assets/remoto.css`.

## Descargas en WebView

Los enlaces terminan en `OmniControl.apk` y `AMOC_Anfitrion_Windows.py`. Si la app fija el nombre al guardar, usa el último segmento de la URL sin añadir extensiones. Android puede numerar las copias repetidas.

Si el hosting no admite rutas adicionales tras un archivo PHP (`PATH_INFO`) y las descargas devuelven 404, añade estas reglas antes de las demás en el `.htaccess` de la carpeta del cliente web:

```apache
RewriteEngine On
RewriteRule ^descargar\.php/OmniControl\.apk$ descargar.php?archivo=apk [L]
RewriteRule ^descargar\.php/AMOC_Anfitrion_Windows\.py$ descargar.php?archivo=anfitrion [L]
```
