# ROBOT — companion experimental, base 1.1.0 / brain 3.0.0-autonomia

## Primer arranque
La APK es un ejecutor Android (ABI 2), no contiene el rostro ni las reglas cognitivas. Descarga, verifica y carga el paquete firmado del canal ABI 2. El cerebro solicita sondeos y elige la versión que activa; el host verifica firmas, conserva la copia anterior y protege los permisos y datos. Identidad y estado cognitivo se guardan en el espacio privado de Android. Conservar la APK instalada y actualizar el cerebro, no reinstalar la APK con cada cambio.

- Canal ABI 2: https://raw.githubusercontent.com/mobatfb/archmoba-dev/main/ROBOT/channel/manifest-v2.json
- Canal legado ABI 1: https://raw.githubusercontent.com/mobatfb/archmoba-dev/main/ROBOT/channel/manifest.json
- Instalar únicamente el APK 1.1.0 de esta base para usar los cerebros ABI 2. La APK 1.0.0 experimental no puede cargar ABI 2.
- Activar cámara, micrófono y aprendizaje desde el panel. El micrófono exige consentimiento de sesión. No se almacenan videos ni audios crudos automáticamente. El panel administrativo en español no implica que el robot conozca un idioma.
- Memoria: exportar un respaldo cifrado y restaurarlo en una instalación sin identidad. No publicar memorias privadas en este repositorio público.

## Módulos
- brain/base.html: rostro Canvas, panel, recursos, memoria y percepción.
- brain/cognition.js: aprendizaje incremental de prototipos, asociaciones, secuencias, habilidades demostradas, preferencias, objetivos, retroalimentación y léxico adquirido.
- brain/platform.js: priorización de fuentes, candidatos, inventario, contratos y simulación de cuerpos.
- brain/extension.html: integración de aprendizaje autorizado, decisiones y actualización.
- android: host WebView, almacenamiento, firma, NSD local, sensores, inventario USB/Bluetooth y mecanismos de recuperación.
- community/relay.py: servidor opcional de intercambio de paquetes públicos firmados por HTTPS (requiere despliegue y TLS).
- releases: paquetes inmutables verificados y reproducibles.

## Comunidad y continuidad
Activar la comunidad voluntariamente en la misma red local. Un robot puede transferir el paquete firmado y los manifiestos autorizados, incluso sin conexión al repositorio. También puede compartir URL públicas verificadas como sugerencias; el receptor debe autorizar una fuente nueva no firmada antes de consultarla. No se comparte identidad, memoria ni archivos personales. Las direcciones firmadas pueden incorporarse automáticamente. No existe escaneo autónomo de Internet ni una DHT mundial desplegada. Para comunicación entre redes se ofrece un relay opcional: desplegar detrás de HTTPS, configurar límites y autorizarlo en el panel. Consulte community/README.md.

## Compilación y pruebas
Gradle 8.7, Java 17, SDK 35. El workflow ROBOT - Android compila el APK debug, verifica ambas firmas y reproduce el paquete, ejecuta pruebas cognitivas y de relay, verifica sintaxis de scripts y genera el paquete offline. Descargar el artefacto de la ejecución exitosa. El APK debug es para pruebas, no una edición de producción: para instalación duradera y futuras actualizaciones nativas se necesita una firma Android estable bajo custodia del propietario.

## Publicar un cerebro nuevo
Cambiar los módulos. Generar un nuevo directorio releases/vN sin reescribir el publicado. Incrementar secuencia, comprobar compatibilidad ABI y firmar con la clave privada fuera del repositorio:
```bash
python3 ROBOT/tools/build_brain.py --output ROBOT/releases/v4/brain.html
python3 ROBOT/tools/sign_release.py --brain ROBOT/releases/v4/brain.html --key /ruta/privada/robot-signing-private.pem --abi 2 --sequence 4 --version 3.1.0-lab --brain-url https://raw.githubusercontent.com/mobatfb/archmoba-dev/main/ROBOT/releases/v4/brain.html --source https://raw.githubusercontent.com/mobatfb/archmoba-dev/main/ROBOT/channel/manifest-v2.json --output ROBOT/channel/manifest-v2.json
python3 ROBOT/tools/verify_release.py
```
Actualizar la comprobación reproducible del workflow para la versión nueva. Publicar paquete y manifiesto en un mismo commit. No guardar la clave privada en Git. Su custodia duradera debe establecerse antes de distribuir la APK definitiva. La firma protege autenticidad e integridad; no garantiza ausencia de errores. Rotación/revocación de raíz pendiente.

## Alcance
Base funcional de laboratorio, no inteligencia general ni conciencia real. El aprendizaje de un idioma completo desde cero no está resuelto. Los cuerpos terrestres, aéreos y acuáticos son contratos y simulaciones, no actuadores reales. Bluetooth inventario, USB inventario, no control universal. El relay y las pruebas físicas de cámara, sensores, redes y actualizaciones en Android requieren validación real. Ver ROADMAP.md.

## Autonomía 3.0.0
El rostro no tiene botones de aprendizaje. El propietario autoriza una vez la cámara, la escucha y, opcionalmente, sonidos breves. Mantener pulsado el nombre 0,75 s abre el sistema de privacidad/pausa/diagnóstico. El cerebro muestrea y agrupa estímulos, elige pruebas según novedad, experiencia y error predictivo, revisa memoria, genera motivos abstractos a partir de estadísticas visuales, prueba coincidencias temporales y registra resultados sin etiquetas humanas. No atribuye emociones ni causalidad. Con permisos y app visible, reanuda sentidos tras descanso, pausa por batería/temperatura y conserva estado. Actualiza automáticamente paquetes firmados tras un punto seguro y guardado exitoso. AudioContext puede requerir un toque del propietario al abrir la app por reglas WebView. No hay escucha en segundo plano, reconocimiento semántico ni comprensión lingüística general. Los botones antiguos de enseñanza se ocultan, sin borrar recuerdos. El salto desde cerebro 2 puede requerir una última búsqueda y descanso para activar el paquete conforme a la política instalada previamente. No reinstalar la APK ABI 2.

## Icono vivo (Runtime 1.2.0)
El cerebro dibuja un PNG cuadrado de su apariencia mediante el mismo renderizador del rostro. La APK no contiene diseños de accesorios: solo valida el PNG, lo conserva localmente y usa ShortcutManager para publicar/actualizar un acceso directo dinámico con el nombre de la identidad. Mantener presionado el nombre, abrir Cuerpo y pulsar Añadir icono del robot al escritorio una sola vez. Confirmar la solicitud del launcher. Los cambios posteriores de apariencia se sincronizan automáticamente con reintentos limitados; no se publican parpadeos o cambios transitorios. No se modifica el icono estático del cajón ni se obliga al launcher a admitir accesos directos. Android puede limitar la frecuencia. Los Runtime 1.1.0 siguen ejecutando el cerebro 3.0 sin esta capacidad. IMPORTANTE: los APK debug de runners distintos pueden tener certificados distintos. Antes de actualizar, exportar el respaldo cifrado de la identidad y comprobar que es accesible; nunca desinstalar hasta tenerlo. Si Android rechaza la actualización por firma, restaurar el respaldo en una instalación limpia. Para producción configurar una firma Android estable custodiada por el propietario.

## Rostro flotante (Runtime 1.3.0)
El servicio nativo `FloatingFaceService` muestra el PNG privado generado por el mismo renderizador del cerebro 3.0. El propietario acepta una vez la función y el permiso Android Mostrar sobre otras aplicaciones. La burbuja puede arrastrarse libremente, recuerda coordenadas relativas al tamaño de pantalla y se abre con un toque. Se oculta cuando la actividad del robot está visible, al bloquear la pantalla y en pantallas protegidas por Android. No escucha, graba, usa sensores ni ejecuta el cerebro en el servicio de fondo. Se intenta recuperar tras reiniciar o actualizar el paquete solo si estaba autorizada; el sistema/fabricante puede detener o impedir el servicio. Una notificación de servicio permite desactivarla cuando Android muestra notificaciones; también Atrás > Rostro flotante permite desactivarla o volver a habilitarla. La imagen se sincroniza incluso cuando el launcher no admite accesos directos. No cambia el cerebro firmado, no toca COLIBRÍ, no modifica la identidad ni la memoria. Validación física pendiente. Antes de instalar otro APK debug comprobar respaldo cifrado y compatibilidad de certificado Android.


## Rostro animado, voz y conciencia (Runtime 1.4.0)
El rostro flotante usa la imagen privada del cerebro firmado con carcasa brillante, borde cian, parpadeos y estados nativos. Un microchip en la esquina inferior derecha del rostro y de la actividad abre un menú flotante con Exportar conciencia, Importar conciencia y Voz y micrófono. Exporta el respaldo cifrado existente ROBOT1 (identidad, recuerdos, índice local y estado cognitivo; AES-GCM, PBKDF2, contraseña mínima de 12 caracteres). Importación solo en instalación sin identidad para evitar sobrescrituras; no desinstalar sin comprobar el respaldo. No se modifican paquetes de cerebro firmados ni la identidad actual.
Voz: verde = reconocimiento preparado o voz detectada; amarillo = preparando o pausa; violeta = procesamiento; cian = hablando; gris tachado = apagado; naranja = error. La notificación informa del estado real y permite apagar el micrófono. Chip > Voz y micrófono: autoriza una sesión desde la actividad visible, después ve a Inicio. Local Android 12+ si hay reconocedor local instalado, hasta cinco minutos, responde al nombre o FUTUREO, con pausas y reintentos limitados. Alternativa explícita: una consulta con reconocedor del sistema que puede usar Internet. Requiere voz TTS española local instalada. Respuestas por reglas básicas, no comprensión general ni aprendizaje lingüístico nuevo; no persiste audio/transcripciones. Se cancela al bloquear la pantalla, volver a la actividad, finalizar sesión o apagar voz; no se reactiva en el arranque. No se ejecuta el cerebro firmado en el servicio de fondo. Compatibilidad real de Android y fabricante pendiente de prueba. Verificar respaldo cifrado y firma del APK antes de actualizar.

## Flotante de solo apertura (Runtime 1.4.1)
El rostro flotante conserva animación, marco luminoso e indicadores reales de voz, pero no muestra el chip ni ofrece menús, pulsación larga o arrastre. Conserva la última posición guardada, limitada a la pantalla. Su única acción táctil es abrir la aplicación completa. El microchip y el menú de exportación/importación cifrada y voz permanecen exclusivamente dentro de la actividad. No se cambian identidad, cerebro firmado ni permisos de voz.

## Arrastre restaurado (Runtime 1.4.2)
El flotante conserva el diseño limpio de 1.4.1. Un toque abre la aplicación completa y arrastrar mueve la burbuja sin abrir la aplicación; recuerda su posición. Sin chip ni menú externo, sin acciones de pulsación larga. El chip permanece dentro de la aplicación. No cambia el cerebro firmado ni la memoria.

## Estado compartido del rostro (Runtime 1.4.3)
El host observa el estado real del cerebro firmado (activo, descanso, pausa o desconocido). El flotante usa un render de ojos cerrados generado por el mismo cerebro cuando descansa, independiente del icono de launcher. No inventa un despertar durante la suspensión del WebView: conserva el último estado confirmado y se actualiza al reanudar. Antes de recibir estado muestra una expresión neutra. Las sesiones de voz se detienen al entrar en descanso/pausa y no se reanudan automáticamente. Se conserva el toque para abrir, arrastre y posición, y chip solo dentro de la aplicación. El observador local lee el estado; no cambia ni vuelve a firmar el cerebro ni modifica la identidad. La prueba física sigue pendiente.

## Indicador de visión (Runtime 1.4.4)
Un único glifo de visión, no interactivo, se ubica arriba a la izquierda (el indicador de voz permanece a la derecha del flotante). En la actividad: rostro enmarcado verde = cámara frontal, cámara fotográfica verde = trasera, cámara gris tachada = sin vídeo activo, cámara ámbar = vídeo activo pero orientación no identificada. Se consulta la pista real de vídeo del cerebro firmado, no su permiso ni la cámara solicitada; no se presenta orientación inferida si es ambigua. El flotante muestra cámara tachada porque no abre cámara en segundo plano. No se agregan permisos, captura de fondo ni reconocimiento de identidad; no se modifican memoria, cerebro firmado ni gestos. La compatibilidad de etiquetas de cámaras requiere prueba en Android real.
