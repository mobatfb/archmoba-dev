# WATITA

Aplicación Android nativa en Java con el identificador `com.archmoba.watita`.
La pantalla inicial muestra el emblema y la versión de la app. Funciona sin
conexión y no solicita permisos.

## Compilar

Desde la raíz del repositorio con el [entorno de APKBDEV](../../docs/ENTORNO.md) preparado, ejecuta

```sh
python3 apkbdev/tools/build_apk.py --project watita
```

El archivo se genera en `apkbdev/dist/watita/watita-debug.apk`.
En GitHub Actions selecciona **APKBDEV - Android APK Builder** y escribe
`watita` en el campo `project` para iniciar una compilación manual.

## Identidad visual

Las dos imágenes de [WATITA](../../../WATITA/) se incluyen por separado en
[`drawable-nodpi`](app/src/main/res/drawable-nodpi/) para que el proyecto sea
autónomo. Si cambia el diseño, actualiza la copia correspondiente.

| Original | Recurso | Uso |
| --- | --- | --- |
| `capa-2-vidrio.png` | `watita_vidrio.png` | Reflejos en modo Trama sobre el fondo de inicio |
| `capa-3-icono.png` | `watita_emblema.png` | Emblema de inicio e ícono adaptable de Android |
