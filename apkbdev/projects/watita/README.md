# WATITA

La aplicación abre [WATITA](https://isupol.edu.ec/bpdevtest/watita/) en Android WebView. Requiere conexión y solicita permiso de cámara al grabar. La URL está definida en `MainActivity.HOME`. Las actualizaciones de la web se reciben desde el hosting.

## Compilar

Desde la raíz del repositorio con el [entorno de APKBDEV](../../docs/ENTORNO.md) preparado, ejecuta

```sh
python3 apkbdev/tools/build_apk.py --project watita
```

El archivo se genera en `apkbdev/dist/watita/watita-debug.apk`.
En GitHub Actions selecciona **APKBDEV - Android APK Builder** y escribe
`watita` en el campo `project` para iniciar una compilación manual.

