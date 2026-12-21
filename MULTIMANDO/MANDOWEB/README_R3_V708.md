# MULTIMANDO 7.0.8 — R3 horizontal y joysticks mas sensibles

Correccion WEB, compatible con anfitrion Python 2.4.8 y FUTUREO VJOY 0.8.6.

- Palanca izquierda: zona muerta del 3 % y potencia maxima con el 45 % del radio del joystick, curva progresiva.
- R3 sobre la transmision: zona muerta tactil minima y recorrido de aproximadamente 12 % del lado menor del monitor, minimo 19 px.
- Frecuencia de actualizacion para ejes izquierdo y derecho: a lo sumo una muestra cada 12 ms, sin exceder los limites del anfitrion.
- R3 sin giro: X positivo hacia la derecha y Y positivo hacia arriba; se corrige el signo vertical.
- R3 con giro CW/CCW: conversion de ejes desde pixeles fisicos a coordenadas locales; el cursor visual tambien sigue la transformacion inversa.
- R3 se centra y cancela el gesto ante giro, perdida de foco, salida o cambio de controles.
- Sin cambios en tiempo de turno, cola FIFO, nombre recordado, identificacion P1-P8, logotipo y transmisor.

## Instalacion en hosting

Respaldar los archivos existentes. Descomprimir el parche 7.0.8 sobre la carpeta
que contiene palanca.php. Mantener los demas assets existentes. Actualizar sin cache.

## Validacion

Test local en Node.js: 12 desplazamientos (4 direcciones x 3 rotaciones),
posicion del cursor para todos los giros, toque R3, liberacion segura al
girar, sensibilidad y centrado del joystick izquierdo.
Sintaxis de ambos archivos JavaScript y PHP verificada.

La validacion real en telefono Windows/Android + emulador queda pendiente
hasta instalar el parche en el hosting. El parche no sustituye el driver
virtual ni cambia el ejecutable Windows.
