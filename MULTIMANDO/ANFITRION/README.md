## Nuevo anfitrion FUTUREO v2.0.0 (1..8 jugadores sin cerrar sala)

[Descargar PY adaptado a FUTUREO](MULTIMANDO_FUTUREO_Anfitrion_v2_0_0.py)

[Manual de instalacion y capacidad EN VIVO](README_FUTUREO_V2.md)

El anfitrion usa el puente local de FUTUREO VJOY v0.8.4 (puerto 38472).
Eliminamos la dependencia pyvjoystick/vJoy clasico del ejecutable nuevo.
Se mantienen turnos, WebSocket, Cloudflare, mando fisico CONTROLADO, cola
FIFO y temporizadores. **Cambiar de 1 a 8 jugadores:** selecciona la nueva
cantidad con la sala abierta y pulsa **APLICAR EN VIVO**. Los primeros
puestos siguen activos, los mandos extra se crean o retiran y los jugadores
desplazados pasan a la cola conservando su tiempo restante.

[Paquete EXE FUTUREO + PY anfitrion + extension](../FUTUREO_VJOY/instalador_windows/FUTUREO_VJOY_ANFITRION_PACK_v0_8_4.zip).

# MULTIMANDO — ANFITRIONES POR TIPO DE CONTROL

Esta carpeta contiene **dos variantes independientes** del anfitrion. Se han guardado las versiones originales, sin cambios en la logica de sus archivos Python.

| Archivo | Version | Motor virtual | Mandos |
| --- | --- | --- | --- |
| [MULTIMANDO_VXBOX_Anfitrion_v1_5_3.py](MULTIMANDO_VXBOX_Anfitrion_v1_5_3.py) | **VXBOX v1.5.3** | vgamepad + ViGEmBus (XInput / Xbox) | 2 |
| [MULTIMANDO_VJOY_Anfitrion_v1_8_1.py](MULTIMANDO_VJOY_Anfitrion_v1_8_1.py) | **VJOY v1.8.1** | pyvjoystick + vJoy (HID / DirectInput) | 1 a 8 |

## VXBOX (version anterior a MULTI 8)

Ejecutar en Windows:

```powershell
py -m pip install websockets vgamepad
py MULTIMANDO_VXBOX_Anfitrion_v1_5_3.py
```

Requiere el driver ViGEmBus disponible y una web compatible con esta version anterior. **No se debe asumir que la web v6.2.0 conserva compatibilidad con VXBOX v1.5.3.**

## VJOY (version MULTI 8)

Ejecutar en Windows:

```powershell
py MULTIMANDO_VJOY_Anfitrion_v1_8_1.py
```

Usa los dispositivos vJoy configurados en Windows y es la variante destinada a **MANDOWEB v6.2.0**. Los instaladores o dependencias adicionales se gestionan conforme al propio programa.

## Importante

- **VXBOX** y **VJOY** son nombres de las copias Python, no modificaciones del driver del sistema.
- No ejecutar los dos anfitriones a la vez atendiendo a la misma sala web.
- FUTUREO VJOY (driver nuevo experimental) es otro proyecto, en `../FUTUREO_VJOY/`, y no sustituye estas variantes.
- Solo se renombraron y guardaron los dos archivos. No se modifico su codigo fuente.

## FUTUREO v2.4.7 — turnos continuos
[Descargar anfitrión v2.4.7](MULTIMANDO_FUTUREO_Anfitrion_v2_4_7.py). Usa MANDOWEB 7.0.0 para mostrar el tiempo restante, los puestos y el turno libre. La regla de pausa sin cola de versiones previas se sustituye por cuenta descendente continua tras activación, sin expulsión al llegar a cero mientras nadie espera. Conserva los drivers y dependencias anteriores.
