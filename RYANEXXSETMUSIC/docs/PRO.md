# RYANEXXSETMUSIC PRO 0.2.0

Instalación: Python 3.10+, `python -m pip install -r requirements.txt`, FFmpeg con ffprobe y libmp3lame. Para activar pitch, comprueba `ffmpeg -filters` y busca rubberband.

## Ajustes
- Spectral De-Noise: denoise_db y noise_floor; por defecto solo voz.
- Parallel Compression: parallel_mix; mezcla seca y comprimida.
- Analog Saturation: saturation_db; waveshaper con sobremuestreo, no modelado de hardware.
- Transient Shaper: transient; envolventes rápida/lenta con ganancia acotada.
- Dynamic Unmasking: unmask; reducción de banda 300–4500 Hz de la base accionada por la voz, solo renderer PRO de dos pistas.
- Stereo M/S EQ: mid_db y side_db; omitido en mono.
- Oversampling Clipper: clipper; sobremuestreo interno 4x.
- True Peak Limiter: sobremuestreo 4x, ganancia fija medida y validación posterior a codificación.
- Pitch Correction: modos off, recommended, soft, natural, aggressive y robotic. Detección monofónica heurística, key auto/cromática/mayor/menor. No equivale a Auto-Tune comercial. El modo recommended reduce su intervención si la tonalidad es incierta.
- Reference Matching: reference_strength; seis bandas con EQ limitada, requiere referencia suministrada.
- Silence Guard: silence_guard; compara fuentes alineadas y máster, conserva duración y atenúa silencios anormales de más de 0.6 s después de un margen de 0.35 s. Puede reducir reverberaciones largas; revisión auditiva recomendada.

## Proyectos
```sh
python scripts/render_pro.py projects/NOMBRE/NOMBRE.rxxmprj --pitch recommended --key A:min
python scripts/render_pro.py projects/NOMBRE/NOMBRE_PRO.rxxmprj
```
El renderer conserva el proyecto original, comprueba SHA-256, registra filtros y parámetros PRO, crea exportaciones separadas y guarda la sesión PRO. No altera el tempo ni alinea por BPM. Mantiene la posición temporal original t=0 de ambas pistas; solo admite sesiones de dos pistas sin offsets. La tonalidad auto se infiere de la voz, no de la instrumental. Para reproducir la sesión PRO se recalculan las mediciones a partir de los originales y la configuración registrada; pequeñas variaciones por versión de FFmpeg son posibles.

Ejemplo de archivo de overrides para render_pro.py:
```json
{"vocal":{"denoise_db":4,"parallel_mix":0.22},"beat":{"transient":0.5},"mix":{"unmask":0.45,"silence_guard":true}}
```
La CLI de pista aislada acepta un objeto plano de parámetros, ver presets/pro_fx_example.json. Los valores objetivo LUFS no son garantía. Si faltan originales, no es posible renderizar. Nunca se sobrescriben los originales ni se publican automáticamente.
