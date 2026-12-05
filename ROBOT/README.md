# ROBOT — companion experimental, base 1.1.0 / brain 2.0.0-lab

## Primer arranque
La APK es un ejecutor Android (ABI 2), no contiene el rostro ni las reglas cognitivas. Descarga, verifica y carga el paquete firmado del canal ABI 2. El cerebro solicita sondeos y elige la versión que activa; el host verifica firmas, conserva la copia anterior y protege los permisos y datos. Identidad y estado cognitivo se guardan en el espacio privado de Android. Conservar la APK instalada y actualizar el cerebro, no reinstalar la APK con cada cambio.

- Canal ABI 2: https://raw.githubusercontent.com/mobatfb/archmoba-dev/main/ROBOT/channel/manifest-v2.json
- Canal legado ABI 1: https://raw.githubusercontent.com/mobatfb/archmoba-dev/main/ROBOT/channel/manifest.json
- Instalar únicamente el APK 1.1.0 de esta base para usar el cerebro 2.0.0. La APK 1.0.0 experimental no puede cargar ABI 2.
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
python3 ROBOT/tools/build_brain.py --output ROBOT/releases/v3/brain.html
python3 ROBOT/tools/sign_release.py --brain ROBOT/releases/v3/brain.html --key /ruta/privada/robot-signing-private.pem --abi 2 --sequence 3 --version 2.1.0-lab --brain-url https://raw.githubusercontent.com/mobatfb/archmoba-dev/main/ROBOT/releases/v3/brain.html --source https://raw.githubusercontent.com/mobatfb/archmoba-dev/main/ROBOT/channel/manifest-v2.json --output ROBOT/channel/manifest-v2.json
python3 ROBOT/tools/verify_release.py
```
Actualizar la comprobación reproducible del workflow para la versión nueva. Publicar paquete y manifiesto en un mismo commit. No guardar la clave privada en Git. Su custodia duradera debe establecerse antes de distribuir la APK definitiva. La firma protege autenticidad e integridad; no garantiza ausencia de errores. Rotación/revocación de raíz pendiente.

## Alcance
Base funcional de laboratorio, no inteligencia general ni conciencia real. El aprendizaje de un idioma completo desde cero no está resuelto. Los cuerpos terrestres, aéreos y acuáticos son contratos y simulaciones, no actuadores reales. Bluetooth inventario, USB inventario, no control universal. El relay y las pruebas físicas de cámara, sensores, redes y actualizaciones en Android requieren validación real. Ver ROADMAP.md.
