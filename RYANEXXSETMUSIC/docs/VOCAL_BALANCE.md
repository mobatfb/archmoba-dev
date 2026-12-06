# Balance vocal permanente (0.5.4)

En nuevas producciones autónomas multipista se mide el bus vocal completo y la instrumental efectiva después del ducking. El motor usa ventanas de 500 ms con actividad simultánea; excluye pausas, silencios y finales a capela. Evalúa RMS global, mediana, percentil 90 y presencia de 300 a 4500 Hz. No es una medición de inteligibilidad perceptual ni una separación de instrumentos.

Objetivos heurísticos iniciales, no estándares universales:
- Rap/hablado: objetivo -0.5 dB, límite preferido +0.5 dB.
- Melódico: objetivo +0.5 dB, límite preferido +1.5 dB.
- Evitar voz demasiado baja: referencia -3 dB.
- Presencia: alerta +8.5 dB rap / +9.5 dB melódico; corrección secundaria limitada.
- Pasajes prominentes: percentil 90 por encima de +4.5/+5.5 dB.

Se ensayan diferentes balances y ducking moderado (máximo 0.45). Se permiten hasta dos correcciones, con reducción total del bus vocal limitada a 5 dB; se preserva la proporción entre voz y apoyos durante ese ajuste. Se vuelve a medir la instrumental después de cada corrección, y la puntuación penaliza dominancia y voz enterrada. No fuerza ganancia si el beat o la voz no se pueden medir. Las alertas quedan registradas sin bloquear una producción artísticamente válida. La evaluación se hace antes del procesamiento del bus de master; no afirma separar las voces desde el WAV final.

`QUALITY_REPORT.json` y el manifiesto registran `vocal_balance`: política, métricas iniciales y finales, ajustes, advertencias y puntuación de cada candidato. No se alteran originales ni se recorta la duración. Para preservar el replay de proyectos previos, candidatos guardados sin `balance_policy` conservan el camino de mezcla antiguo; crear una nueva producción para usar esta política. El mastering de un único archivo mezclado no puede cambiar el balance de stems de forma equivalente.

Pruebas: `python -m unittest discover -s tests -p test_vocal_balance.py -v`.
