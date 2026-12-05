# Relay opcional
Distribuye exclusivamente paquetes públicos cuyo manifiesto se verifica con la clave pública del proyecto. No requiere GitHub después de recibir un paquete válido. Un robot autorizado puede consultar o publicar el paquete firmado; conserva la versión más alta. Usar un servidor propio, proxy TLS y controles de tamaño, rate limit y acceso. No exponer directamente el servidor de desarrollo ni aceptar credenciales en URL. No se envían recuerdos ni identidad. El servidor sí puede conocer la IP de conexión.

```bash
python3 ROBOT/tools/export_package.py /tmp/robot-brain.json
python3 ROBOT/community/relay.py --key ROBOT/channel/public.pem --data /ruta/privada/relay-package.json --seed /tmp/robot-brain.json --port 8787
```
El proceso escucha en localhost. Configurar el proxy HTTPS hacia /package.json; autorizar su URL en el panel del robot. El proyecto no despliega automáticamente un servidor externo. Para compartir una fuente desde un robot, verificarla y activar la comunidad local. Las sugerencias nuevas requieren autorización antes de consultarse.