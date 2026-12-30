# WATITA para Android

WebView de la [web oficial](https://isupol.edu.ec/bpdevtest/watita/), versión 0.2.4.
El contenido y las funciones de WATITA se cargan desde el hosting.
La APK añade acceso a la cámara, selección de video y foto, menú nativo
para compartir, recepción de enlaces individuales y navegación Atrás de Android.
No incluye una pantalla de bienvenida propia.

## Compilar

Desde la raíz del repositorio con el entorno APKBDEV:

```sh
python3 apkbdev/tools/build_apk.py --project watita
```

La compilación automática en GitHub Actions publica una Release de prueba.
El archivo local se genera en `apkbdev/dist/watita/watita-debug.apk`.
Para una actualización Android sin pérdida de datos se necesita la misma firma
que la APK instalada. Las builds debug no constituyen una firma de producción.
