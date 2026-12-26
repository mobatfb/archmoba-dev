# AMOC · Cliente web

## Instalación en cPanel

1. Usa un dominio o subdominio con certificado SSL y PHP 8.1 o posterior. Activa cURL y las sesiones de PHP.
2. Sube [002_AMOC_WEBCLIENT_cPanel.zip](./002_AMOC_WEBCLIENT_cPanel.zip) al directorio de ese sitio o a una carpeta vacía como `public_html/amoc/`. Extrae allí y retira el ZIP del hosting. El archivo `index.php` ya va en la raíz del paquete.
3. Abre la carpeta con HTTPS desde un navegador actualizado. En el PC inicia `AMOC_Anfitrion.py` y publica su enlace de AM Link.
4. Pulsa el engranaje, escribe la misma cuenta y pulsa **Consultar enlace**. Vuelve con la flecha y abre un panel. **Conectado** indica que el anfitrión confirmó la sesión del control.

La instalación funciona sin base de datos, Composer, Node ni servicios residentes en cPanel. El hosting necesita salida HTTPS hacia `raw.githubusercontent.com`, `api.github.com`, `api.isupol.edu.ec` y el subdominio de `trycloudflare.com` devuelto por AM Link. La latencia y los límites de solicitudes del hosting influyen especialmente en el mando.

## Uso

Inicio y Configuración se muestran en vertical. Mouse, Teclado, Mando, Perfiles y Control remoto se muestran en horizontal. En Inicio, el botón entre Actualizar y Configuración activa o desactiva la pantalla completa. Se conserva al cambiar de panel y también puedes alternarla con F11. El bloqueo de orientación y la pantalla completa dependen del navegador. Cuando el teléfono permanece en vertical, los controles giran dentro de la página.

- **Inicio** permite actualizar el enlace con la flecha circular o F5. Si no guardaste la cuenta, vuelve a ingresar la contraseña. La opción de mostrar los nombres está en Configuración.
- **Mouse** admite desplazamiento relativo, toque para clic izquierdo, pulsación de 550 ms para clic derecho, rueda y volumen. También acepta flechas, espacio, Intro, tecla de menú, Re Pág, Av Pág, +, − y M.
- **Teclado** envía solo los botones del panel. Usa ABC o Mayús para alternar entre mayúsculas y minúsculas, #+= para símbolos y 123 para el panel numérico. Ctrl y Alt se aplican a la siguiente tecla. Esc actúa en el PC y la flecha del encabezado vuelve al menú.
- **Mando** admite varias pulsaciones simultáneas, diagonales, dos palancas y pantalla completa con F11. En Perfiles puedes cambiar las 24 asignaciones y la zona muerta. **Guardar y usar** conserva los cambios en ese navegador.
- **Control remoto** comunica el modo 04 y da acceso a los paneles. El anfitrión de esta versión no transmite imagen de escritorio.
- Cuando ocultas la página, el cliente libera los controles. Al volver, toca el estado para reanudar. Si cambia el túnel, vuelve a consultar AM Link.

## Privacidad y mantenimiento

Usa un hosting de confianza, preferiblemente un subdominio propio para este cliente. La contraseña pasa por PHP al consultar AM Link. La sesión PHP guarda el destino validado y datos de sesión. Las firmas y la comprobación del anfitrión se hacen en el navegador. **Recordar cuenta** guarda el acceso cifrado con una clave local de Web Crypto en IndexedDB. Evita esta opción en equipos compartidos. **Olvidar cuenta** borra el acceso de este navegador y cierra el enlace.

La configuración se lee de `config/amoc.json` en la rama principal del repositorio. Si cambia el servidor de AM Link, revisa el destino antes de actualizar `API_ALLOWLIST` en `php/config.php`. El servidor solo acepta el túnel publicado por AM Link y las rutas fijas de `canal.php`.

Los paneles se encuentran en `paneles/`, la comunicación PHP en `php/`, `cuenta.php` y `canal.php`, los eventos y el protocolo en `js/`. Las láminas del cliente Python están integradas en `assets/arte.css` y el diseño en `assets/cliente.css`.
