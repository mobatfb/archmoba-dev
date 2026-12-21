# MULTIMANDO 7.0.7 — tactil mejorado y R3
- Palanca tactil izquierda: zona muerta 6%, recorrido util reducido y
  refresco de ejes cada ~20 ms (maximo), siempre centrado al soltar.
- La pantalla en directo puede utilizarse como touchpad del stick derecho:
  arrastrar = ejes RX/RY, toque breve = pulsacion R3.
- No funciona como cursor global de Windows; son ejes de mando virtual.
- La zona tactil R3 solo se activa con turno asignado y cuando el servidor
  anuncia que el motor de Windows admite dos sticks.
- Se conserva la retransmision publica de solo lectura para espectadores.

## Instalar
1. Respaldar hosting. Descomprimir ZIP MANDOWEB 7.0.7 en la misma carpeta
   donde esta palanca.php (archivos en raiz, sin carpeta contenedora).
2. En PC, detener anfitrion 2.4.7 y ejecutar PY 2.4.8.
3. Para tener movimiento R3 **real**, compilar e instalar el motor Windows
   FUTUREO VJOY 0.8.6 a partir de FUTUREO_VJOY/host_bridge_v086.
   El codigo se publico, pero no se genero un EXE en este entorno.
   La fuente depende de .NET 10 y HIDMaestro.Core.dll compatible.
4. Es posible que el emulador deba reasignarse porque cambia el descriptor
   del mando virtual a dos joysticks.

Con el motor viejo 0.8.4, la palanca izquierda mejorada funciona, pero el
monitor no manda R3 y muestra el mensaje 'REQUIERE MOTOR DE 2 STICKS'.
No se modificaron tiempos de 10 minutos, FIFO ni P1-P8.
