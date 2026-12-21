# FUTUREO VJOY 0.8.7 — extensión Chrome/Edge y R3 completo

Esta versión conserva el descriptor de dos sticks de 0.8.6. La corrección
se aplica al puente 127.0.0.1:38471/state, que antes publicaba solo X/Y.

## Datos expuestos a la extensión
- `axes[0]`: stick izquierdo X, derecha positivo.
- `axes[1]`: stick izquierdo Y, abajo positivo.
- `axes[2]`: stick derecho X, derecha positivo.
- `axes[3]`: stick derecho Y, abajo positivo.
- `buttons[9]`: clic del joystick derecho (R3). La extensión lo convierte
  en el botón estándar de Gamepad API número 11, índice 11.
- `right_stick: true`: indica al popup que el motor expone cuatro ejes.

El puente HTTP hacia el navegador permanece limitado a 127.0.0.1. No se
añadieron contraseñas, accesos remotos ni permisos nuevos a Chrome/Edge.

## Compilación
El flujo de GitHub Actions ubicado en
`.github/workflows/futureo-vjoy-r3-browser-v087.yml` compila el EXE
Windows x64 con .NET 10 e HIDMaestro v2.3.0 verificado por SHA256.
No sustituir el EXE 0.8.6 antes de probar la versión 0.8.7.
