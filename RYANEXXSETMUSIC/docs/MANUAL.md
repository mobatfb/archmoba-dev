# Manual
1. Instala Python 3.10+ y FFmpeg con ffprobe en PATH.
2. Ejecuta python app.py en la carpeta del proyecto y abre http://127.0.0.1:8765.
3. Selecciona WAV, FLAC, MP3 u otro formato compatible. Recomendado: WAV sin limitación agresiva.
4. Elige perfil e intensidad. Auto y 65% son el punto de partida.
5. Descarga ZIP y compara a sonoridad igualada con el original. Revisa el reporte JSON.
6. Para preservar dinámica usa Studio o baja la intensidad. Para referencia propia: python master.py input/tema.wav --reference references/referencia.wav --format all.
La intensidad 0 omite la cadena EFX, pero mantiene normalización y control de pico. El proceso no recorta silencios; MP3 puede incluir padding propio del códec. No corrige distorsión existente. Las pruebas usan audio generado sintéticamente. GitHub Actions es para pruebas de desarrollo; no se envían masters privados al repo.
