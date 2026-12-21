# FUTUREO Gamepad Bridge v1.1.1 — R3 + stick derecho

La extensión Chrome/Edge toma el estado del puente local FUTUREO VJOY
en `http://127.0.0.1:38471/state` y lo expone a los juegos web mediante
`navigator.getGamepads()`.

## Mapeo estándar
- `axes[0]` y `axes[1]`: stick izquierdo, X/Y.
- `axes[2]` y `axes[3]`: stick derecho, X/Y.
- `buttons[10]`: pulsación del stick izquierdo (L3).
- `buttons[11]`: pulsación del stick derecho (R3).
- `buttons[8]` y `buttons[9]`: SELECT / START.
- Los 8 controles, la cruceta y sus botones se mantienen sin cambios.

## Instalación en Google Chrome / Microsoft Edge
1. Cerrar juegos y desactivar o quitar la extensión anterior v1.1.0;
   ambas no deben ejecutarse a la vez.
2. Extraer `FUTUREO_Gamepad_Bridge_v1_1_1_R3_Chrome_Edge.zip`
   a una carpeta en la PC. No cargar el ZIP directamente.
3. Abrir `chrome://extensions` o `edge://extensions`.
4. Activar Modo desarrollador y elegir «Cargar descomprimida».
5. Seleccionar la carpeta extraída que contiene `manifest.json`.
6. Ejecutar FUTUREO VJOY 0.8.7 y el anfitrión MULTIMANDO 2.4.8.
7. Recargar el juego web, abrir el icono de extensión y comprobar
   «L3/R3 ACTIVOS». Se puede verificar en un Gamepad Tester.

## Retrocompatibilidad
Con un motor anterior que publique solo dos ejes, la extensión deja
los ejes 2 y 3 en 0 (neutros) y lo advierte en el popup.
La extensión no modifica los controladores HID de Windows. No sirve
para juegos de Windows nativos que usan DirectInput/XInput fuera del navegador.

No se añadieron permisos nuevos ni acceso remoto. El puerto 38471
solo acepta conexiones en localhost.
