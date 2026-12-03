# ACONTECIMIENTOSV — sesión 1.0.0

Mezcla de voz de rap e instrumental Hardcore Rules. El proyecto conserva los dos originales y todos los parámetros DSP en el archivo `.rxxmprj`. Se mantuvo el inicio de ambas pistas en t=0, sin alterar el tempo; la sincronización musical debe validarse escuchando la mezcla. Se reprocesó la voz desde el WAV original para evitar duplicar efectos destructivos de exportaciones anteriores.

Desde la raíz RYANEXXSETMUSIC:

```sh
python scripts/render_rxxmprj.py projects/ACONTECIMIENTOSV/ACONTECIMIENTOSV.rxxmprj
```

## Publicación de originales

En un clon autorizado del repositorio, extraer los dos originales de la sesión en esta carpeta. Una vez verificado el permiso de redistribución de la instrumental, ejecutar desde la raíz del repositorio:

```sh
git add -- RYANEXXSETMUSIC/projects/ACONTECIMIENTOSV/originals/
git commit -m "music: add ACONTECIMIENTOSV original tracks"
git push origin main
```

El WAV supera el límite de carga individual de la interfaz web de GitHub; usar Git autenticado. El archivo de proyecto contiene hashes para verificar que son los mismos originales.
