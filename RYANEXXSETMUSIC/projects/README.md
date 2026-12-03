# Proyectos RYANEXXSETMUSIC

Cada canción tiene su propia carpeta y un archivo `.rxxmprj` en JSON UTF-8. Este contiene la versión de la sesión, pistas y hashes SHA-256 de originales, alineación, filtros, ganancias, cadena de mezcla y masterización, formatos y mediciones de salida. Los originales permanecen intactos y las exportaciones son reemplazables.

```text
projects/NOMBRE/
  NOMBRE.rxxmprj
  originals/
  exports/
  reports/
```

Para reconstruir una sesión de voz + instrumental con Python 3 y FFmpeg 7 o posterior, desde la raíz de RYANEXXSETMUSIC:

```sh
python scripts/render_rxxmprj.py projects/NOMBRE/NOMBRE.rxxmprj
```

El renderer verifica los hashes de entrada y reproduce los parámetros guardados. Con `--measure` vuelve a medir y actualiza los parámetros y las mediciones del proyecto. Solo ejecutar proyectos de confianza: las cadenas de filtros se interpretan por FFmpeg. Los resultados pueden variar mínimamente con la versión de FFmpeg.

Los originales se publican únicamente cuando el titular autoriza explícitamente la publicación. Antes de publicar pistas de terceros, verificar su licencia de redistribución. El repositorio es público. Una licencia de uso musical no implica necesariamente permiso para redistribuir la instrumental aislada.
