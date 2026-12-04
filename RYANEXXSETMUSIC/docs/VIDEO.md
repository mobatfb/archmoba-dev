# Video lírico reactivo — RYANEXXSETMUSIC

El motor genera cada fotograma a partir del máster de la canción, no de una animación repetida.
72 bandas logarítmicas, FFT de 8192/2048 muestras, potencia estéreo independiente,
refuerzo de graves y transientes (flujo espectral), normalización por percentiles,
ataque de 12 ms, caída de 85 ms y puerta de silencio. Las bandas vecinas de graves
pueden compartir resolución FFT. La detección de transientes no separa instrumentos.
La animación base se repite; el espectro se calcula para toda la duración del audio.

## Uso local

Desde RYANEXXSETMUSIC, con Python, NumPy, Pillow y FFmpeg con libass/libx264
y ffprobe disponibles en PATH:

```sh
python -m engine.video.render --master "MASTER.wav" --template "RYANEXX_PLANTILLA_ANIMADA_HD.mp4" --lyrics "LETRA.srt" --title "ACONTECIMIENTOS" --output "ACONTECIMIENTOS_FINAL.mp4"
```

O desde la sesión, sin remezclar ni remasterizar:

```sh
python scripts/render_rxxmprj.py projects/ACONTECIMIENTOSV/ACONTECIMIENTOSV.rxxmprj --render-video --master-audio "MASTER.wav" --template "RYANEXX_PLANTILLA_ANIMADA_HD.mp4" --lyrics "LETRA.srt" --video-output "ACONTECIMIENTOS_FINAL.mp4" --title "ACONTECIMIENTOS"
```

Se pueden definir rutas relativas al proyecto en la propiedad video_render del
manifiesto: master, template, lyrics, output, title, bass y transient. Las rutas
indicadas en CLI prevalecen y son relativas al directorio de trabajo.
Sin --render-video, el comando conserva su comportamiento de audio.
El diseño usa la plantilla cuadrada RYANEXX con título centrado y espectro debajo de la letra.
El MP4 es H.264 1080x1080, 30 FPS, AAC 320 kbps a 48 kHz. No hay DSP sobre el máster
durante la exportación, aunque AAC es una codificación con pérdida. Se comprueba la
duración de ambas pistas y se sustituye el archivo final solo tras validar.
Revisar tipografía y sincronización de la letra antes de publicar.
Para canciones muy largas el análisis PCM completo puede requerir mucha RAM.
El repositorio es público: suministrar los tres archivos localmente; no publicar
música inédita ni material sin derechos de redistribución.

Pruebas: python -m unittest discover -s tests -p test_reactive_video.py -v
