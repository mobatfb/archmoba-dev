# WATITA · Demo del viaje

Descarga [watita.html](./watita.html) con el botón de descarga de GitHub y ábrelo en el navegador. Es un solo archivo y funciona sin conexión. Si tienes toda la carpeta, abre [index.html](./index.html) para probar directamente los cambios de las fuentes.

## Probar el recorrido

1. Escribe un usuario o toca los dados. Pulsa **Crear mi perfil**.
2. En **Mi perfil**, inicia un viaje de 1, 3 o 6 horas. Pulsa **OK, grabar 5 s** para la cuenta atrás de tres segundos y la primera toma.
3. En **Nos vemos luego**, prueba **Intentar grabar**. La cámara queda bloqueada entre avisos. Usa **Demo · Adelantar al aviso** para saltar la espera.
4. Haz la segunda toma para descubrir la primera mezcla. Dale **Me gusta** y elige si compartirla en **Todo** o dejarla privada. Al compartir, el fotograma del segundo 3 pasa a ser tu avatar.
5. Al vencer el tiempo o cerrar el viaje, se detienen los avisos y aparece la última mezcla. Pulsa **Iniciar otro viaje** para empezar enseguida. Puedes completar varios viajes en un día, uno a la vez.

El reloj y los avisos se simulan en la página. Cada aviso dura tres minutos y permite una toma. La cámara y los clips se dibujan con Canvas. El perfil, las favoritas y las publicaciones de prueba se guardan en el navegador bajo la clave `watita-viaje-demo-1`. Si el navegador bloquea el almacenamiento local, solo duran mientras la página siga abierta. La demo no accede a la cámara, envía datos, crea cuentas reales ni consume servicios de IA.

## Dónde editar

| Para cambiar | Archivo |
| --- | --- |
| Estructura y carga de recursos | [index.html](./index.html) |
| Perfil, avisos, duración, reproducción y publicaciones | [src/app.js](./src/app.js) |
| Portal, cámara simulada y las cuatro escenas animadas | [src/escenas.js](./src/escenas.js) |
| Colores, tamaños y distribución móvil | [src/estilos.css](./src/estilos.css) |
| Emblema del proyecto | [assets/watita.png](./assets/watita.png) |
| Íconos de Lucide 1.17.0 y sus licencias | [assets/iconos.js](./assets/iconos.js) |

[original/watita-viaje.html](./original/watita-viaje.html) conserva exactamente el fragmento de la demo del chat, con su emblema integrado y la conexión al estado del chat. Se mantiene como referencia. La versión editable usa almacenamiento local e incluye los íconos para funcionar por su cuenta.

## Actualizar la copia portátil

Desde `WATITA/demo`, con Node.js y sin instalar paquetes, ejecuta estos comandos después de editar las fuentes.

```sh
node empaquetar.mjs
node empaquetar.mjs --check
```

Guarda los cambios de las fuentes y de `watita.html` en el mismo commit. El empaquetador deja intacto el original del chat y el [proyecto Android](../../apkbdev/projects/watita/).

## Pruebas opcionales

Las dependencias de esta sección solo se usan para las pruebas. Desde esta carpeta ejecuta lo siguiente con Node.js 22 o superior.

```sh
npm install --no-save --package-lock=false playwright @napi-rs/canvas
npx playwright install chromium
node tests/viaje.cjs
node tests/escenas.cjs escenas.png
```

[viaje.cjs](./tests/viaje.cjs) recorre ambas versiones sin red en perfiles aislados a 360 y 412 píxeles de ancho. Comprueba registro, pestañas, avisos, dos tomas, privacidad, publicación, avatar, cierres manuales y automáticos y viajes consecutivos. Si ya tienes Chromium instalado, puedes indicar su ejecutable con `CHROMIUM_PATH`.

[escenas.cjs](./tests/escenas.cjs) verifica que las cuatro mezclas sean diferentes y se animen. Al indicar una ruta de salida crea una lámina local con la portada, el portal, el bloqueo, la cámara y las mezclas.
