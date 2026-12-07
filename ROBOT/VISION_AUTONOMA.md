# Visión autónoma flotante (runtime 1.4.6)
 
- Tras una autorización explícita inicial, se guarda la preferencia; se prepara el servicio de cámara al abrir ROBOT y arranca automáticamente al pasar a otras apps. No hay selección manual por sesión.
- La cámara trasera es la primera opción; si no existe se usa la frontal. Se usa una cámara a la vez: compatibilidad, batería y ausencia de garantía de captura concurrente.
- Cada 500 ms se examina una cuadrícula de 12 x 12 luminancias en memoria. Contraste, luz y cambio local (descontando la exposición global) sirven como atención heurística; no es detección semántica ni reconocimiento de identidad.
- Mínimo 12 s por cámara; si no hay estímulo útil durante 9 s cambia al otro lado, y como máximo explora el otro lado después de 45 s. Ante cámaras ocupadas reintenta y alterna con espera creciente. El indicador verde exige una imagen real reciente.
- Pantalla bloqueada, descanso, pausa o aplicación principal visible: se libera la captura nativa. En la app principal se conserva el cerebro firmado y su propio sistema de visión. Al volver a otras apps se retoma sin tocar el menú. El servicio se mantiene en primer plano con notificación, no se inicia automáticamente desde el arranque del teléfono.
- Desactivar desde la notificación, el menú de visión o revocar la cámara en el panel principal apaga la autorización automática. Si el sistema mata el servicio, se prepara de nuevo al abrir ROBOT, únicamente si sigue autorizado. No se guarda ni transmite ningún fotograma.
- El puente nativo ofrece un resumen de estado, cambios y métricas de atención; no incorpora aprendizaje semántico de los fotogramas al cerebro firmado. Prueba física pendiente.
