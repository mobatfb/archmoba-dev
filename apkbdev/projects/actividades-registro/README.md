# Registro de Actividades · v1.0.0

Proyecto Android nativo independiente del kit APKBDEV.
Identificador: `com.archmoba.actividadesregistro`.

## Funciones iniciales

- Crear, consultar, editar y eliminar actividades (fecha, título, descripción).
- Listar por fecha, filtrar actividades del día y buscar texto.
- Compartir el listado visible como texto con el selector de Android.
- Guardar los registros en una base SQLite privada del dispositivo.

No hay cuentas, conexión de red ni permisos de almacenamiento. La desinstalación o el borrado de datos de la aplicación elimina los registros locales. Compartir el listado es una exportación de texto, no una copia de seguridad restaurable.

## Compilación

Desde la raíz del repositorio, con el entorno APKBDEV preparado:

```bash
python3 apkbdev/tools/build_apk.py --project actividades-registro
```

Resultado: `apkbdev/dist/actividades-registro/actividades-registro-debug.apk`.

También se puede ejecutar el workflow **APKBDEV - Android APK Builder** seleccionando `actividades-registro`. La APK debug es para pruebas; para una distribución estable se necesita firma de producción.

Java 17, Gradle 8.7, AGP 8.5.2, compile SDK 35, min SDK 26, target SDK 33, según la plantilla APKBDEV.

## Pruebas manuales sugeridas

1. Crear actividades con fecha de hoy y otra fecha.
2. Cerrar y volver a abrir: deben conservarse.
3. Editar título, fecha y descripción; buscar por texto.
4. Alternar filtro de hoy y todas; compartir solo los resultados visibles.
5. Confirmar y cancelar eliminación; comprobar que solo se elimina el registro elegido.
