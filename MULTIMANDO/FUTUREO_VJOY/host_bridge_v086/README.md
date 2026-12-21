# FUTUREO VJOY 0.8.6 — dos joysticks
Esta es la **fuente** del motor Windows 2-stick (no un ejecutable compilado).
Cambia el descriptor HID para exponer X/Y izquierdo, Z/Rz derecho y 16 botones,
incluidos los botones fisicos L3 y R3. Puente HTTP acepta 2 ejes antiguos o
4 ejes nuevos e informa right_stick=true en GET /health.

## Compilar en Windows
- Instalar SDK .NET 10 compatible con Windows y x64.
- Colocar HIDMaestro.Core.dll compatible junto al proyecto (el archivo de terceros
  debe obtenerse de su fuente autorizada; no esta incluido en el repositorio).
- Cerrar la version anterior de FUTUREO y todos los juegos que usen esos mandos.
- Ejecutar: dotnet publish FUTUREO_VJOY_PORTABLE.csproj -c Release
- Sustituir el ejecutable unicamente tras respaldar el anterior.

## Compatibilidad
Usar conjuntamente con el anfitrion Python 2.4.8 y MANDOWEB 7.0.7.
El Python antiguo puede seguir funcionando porque el puente acepta 2 ejes.
No confundir la pulsacion R3 (boton 10 de la lista, indice 9) con los dos ejes
de movimiento del stick derecho. Los cambios de descriptor pueden requerir
recrear los mandos virtuales y reasignarlos en el emulador.
No se han hecho pruebas de compilacion/ejecucion en Windows desde este entorno.
