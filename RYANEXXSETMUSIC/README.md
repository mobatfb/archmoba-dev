# RYANEXXSETMUSIC
Motor modular de masterización automática v0.1.0. Python 3.10+ y FFmpeg 6+ (con ffprobe, libmp3lame y los filtros indicados). No requiere librerías Python externas ni plugins comerciales.

## Inicio rápido
Desde esta carpeta:
- Windows: instalar FFmpeg y añadirlo al PATH. Ejecutar `python app.py`.
- Ubuntu/Debian: `sudo apt install ffmpeg python3`; ejecutar `python3 app.py`.
- Abrir http://127.0.0.1:8765, seleccionar audio, perfil, intensidad y formato. Descargar ZIP con master y reporte JSON.
- CLI: `python master.py "input/cancion.wav" -o output --profile auto --format all`
- Pruebas: `python -m unittest discover -s tests -v`

## Qué hace
Analiza LUFS, LRA, pico verdadero y energía relativa de tres bandas; adapta ecualización, aplica compresión global y multibanda moderada, excitación armónica, de-esser, saturación y anchura estéreo según perfil. Normaliza con dos pasadas EBU R128 y verifica el resultado exportado, corrigiendo el pico si es necesario. Mantiene canales mono/estéreo y duración decodificada con relleno/recorte a la cantidad original de muestras a la frecuencia de salida. Exporta WAV 24-bit, FLAC 24-bit y MP3 320 kbps. No añade fades ni corta silencios deliberadamente. Guarda parámetros, métricas antes/después y advertencias.

Los objetivos LUFS son configurables, no garantías: pueden quedar por debajo por el techo de pico o material extremo. No reemplaza la escucha crítica, ni reconstruye una mezcla recortada. No es un modelo de IA entrenado: utiliza reglas adaptativas DSP. Los perfiles y bandas son orientativos; revisar especialmente voces, graves y compatibilidad mono. La función de referencia espectral es opcional por CLI (`--reference archivo.wav`), no clona una canción.

## GitHub
El repositorio es público. No subir música inédita, archivos personales ni claves. input/ y output/ ignoran audios; para pruebas de desarrollo usar muestras sintéticas o públicas con autorización. GitHub Actions valida el motor y genera un ejemplo sintético descargable como artefacto. Se ofrece un despacho manual para procesar una muestra autorizada del repo (no un servicio comercial alojado). Para uso real ejecutar la app localmente o en infraestructura propia. La interfaz escucha solamente en localhost. No hay ningún envío automático de archivos por Internet.

## Directorios
- engine/: análisis, DSP, normalización, exportación y orquestación.
- effects/: módulos de filtros independientes.
- presets/: parámetros por estilo.
- plugins/: contrato para añadir efectos propios.
- web/: interfaz local de carga y descarga.
- references/: referencias privadas locales.
- input/ y output/: audios locales.
- tests/: pruebas de integración con tonos sintéticos.
- scripts/: iniciadores y generación de muestra.
- docs/: manual y arquitectura.
