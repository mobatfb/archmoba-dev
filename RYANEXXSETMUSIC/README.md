# RYANEXXSETMUSIC
Motor modular de masterización automática v0.3.0 AUTONOMOUS STUDIO. Python 3.10+, NumPy y FFmpeg con ffprobe y libmp3lame; para afinación, FFmpeg compilado con rubberband. No requiere plugins comerciales.

## Inicio rápido
Desde esta carpeta, instalar primero las dependencias con `python -m pip install -r requirements.txt`:
- Windows: instalar FFmpeg y añadirlo al PATH. Ejecutar `python app.py`.
- Ubuntu/Debian: `sudo apt install ffmpeg python3`; ejecutar `python3 app.py`.
- Abrir http://127.0.0.1:8765, seleccionar audio, perfil, intensidad y formato. Descargar ZIP con master y reporte JSON.
- CLI: `python master.py "input/cancion.wav" -o output --profile auto --format all`
- Pruebas: `python -m unittest discover -s tests -v`

## Qué hace
Analiza LUFS, LRA, pico verdadero y energía relativa de tres bandas; adapta ecualización, aplica compresión global y multibanda moderada, excitación armónica, de-esser, saturación y anchura estéreo según perfil. Mide LUFS EBU R128, aplica ganancia fija limitada, limitador a 4x, Silence Guard y verifica cada formato exportado. Mantiene canales mono/estéreo y duración decodificada con relleno/recorte a la cantidad original de muestras a la frecuencia de salida. Exporta WAV 24-bit, FLAC 24-bit y MP3 320 kbps. No recorta la duración. Silence Guard atenúa únicamente zonas de silencio prolongado tras un margen de preservación de colas. Guarda parámetros, métricas antes/después y advertencias.

Los objetivos LUFS son configurables, no garantías: pueden quedar por debajo por el techo de pico o material extremo. No reemplaza la escucha crítica, ni reconstruye una mezcla recortada. No es un modelo de IA entrenado: utiliza reglas adaptativas DSP. Los perfiles y bandas son orientativos; revisar especialmente voces, graves y compatibilidad mono. Reference Matching de seis bandas es opcional por CLI (`--reference archivo.wav`), no clona una canción.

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

## PRO 0.2.0

Nuevos módulos en `effects/pro/`: FFT denoise, compresión paralela, saturación tipo analógica, transient shaper, unmasking por banda, M/S EQ, clipper 4x, limitador 4x, corrección de afinación, referencia de seis bandas y Silence Guard.

Afinación opcional, solo voz monofónica: `python master.py input/voz.wav --source-type vocal --pitch recommended --key auto`. Modos: off, recommended, soft, natural, aggressive, robotic. Es una aproximación DSP; auto detecta notas y tonalidad de la voz con heurísticas, no analiza la tonalidad de la pista de acompañamiento. Si conoces la tonalidad usa `--key A:min` o `--key C:maj`. Revisa manualmente el resultado en rap hablado. La interfaz local permite elegir tipo de audio, modo y tonalidad.

Para sesión de voz e instrumental: `python scripts/render_pro.py projects/ACONTECIMIENTOSV/ACONTECIMIENTOSV.rxxmprj --pitch recommended --key auto`. Requiere originales con los hashes del proyecto. Renderiza a exports/pro y guarda un .rxxmprj PRO adicional, sin modificar la versión 1.0.0. Usa `--fx-config` para sobreescribir parámetros: ver docs/PRO.md. Para una sesión aislada el informe JSON registra parámetros y mediciones. GitHub Actions es solo para pruebas de desarrollo.

## Autonomous production

`python auto.py voz.wav instrumental.mp3` creates a versioned `.rxxmprj` project and complete WAV/FLAC/MP3 release package. Use `python app.py` and visit http://127.0.0.1:8765/auto for the two-file local interface. Full manual: [docs/AUTONOMOUS.md](docs/AUTONOMOUS.md). Optional pretrained models are not bundled; automatic analysis is heuristic. Technical QC is not artistic release approval.

## Intelligent Studio 0.5.0

See [Neural setup](docs/NEURAL.md), [offline visualizer](docs/VISUALIZER.md) and [intelligent production](docs/INTELLIGENT.md). Named support vocals: `python auto.py voz.wav pista.mp3 apoyo.wav apoyo2.wav`. Each ZIP includes a standalone HTML viewer with measured waveform data. Neural weights are not bundled.

## Automatic lyrics (0.5.1)

Every autonomous project now includes `LETRA.txt`, lyric status and an offline lyric panel in the HTML viewer. Install the local ASR model using `python setup_neural.py --models whisper --accept-model-terms`. Existing lyrics are preserved. See [docs/LYRICS.md](docs/LYRICS.md).

## Official artwork (0.5.2)

All WAV/MP3/FLAC exports carry the default studio cover, without audio re-encoding. Each autonomous project and offline viewer includes COVER.jpg. See [docs/COVER.md](docs/COVER.md).

## Reactive lyric video (0.5.3)

Generate an MP4 from an existing master, animated template and synchronized SRT. The frame-synchronous spectrum uses actual stereo audio and accentuates bass and transients; see [docs/VIDEO.md](docs/VIDEO.md). The existing audio render is unchanged.

## Adaptive vocal balance (0.5.4)

New autonomous productions automatically evaluate vocal-to-effective-beat RMS, section dominance and 300–4500 Hz presence; bounded vocal bus correction and candidate ranking prioritize balanced rap/hip-hop mixes without changing the performance. See [docs/VOCAL_BALANCE.md](docs/VOCAL_BALANCE.md).

## Standalone lyric extraction (0.5.5)

Run `python letra.py "voz.wav" --language es` to extract TXT, LRC and SRT without a beat or a new master. Install local Whisper first; `--output` selects the output directory. Prior artist corrections are preserved and missing recognition produces a pending status, not invented text. See [docs/LYRICS.md](docs/LYRICS.md).
