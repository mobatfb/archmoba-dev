# Trazabilidad de los 143 requisitos (base)
Estados: **base** = existe código que implementa una parte concreta; **contrato** = punto de extensión o simulación, no función física; **investigación** = no resuelto. Las pruebas de CI no sustituyen pruebas en teléfonos.
| Puntos originales | Base incluida y límites |
|---|---|
| 1-16 | Host ABI 2, cargador, firma, módulos, selección de versión por el cerebro, copia local, recuperación, fuentes manuales/firmadas. Paquete completo, no delta; compatibilidad ABI 1 separada. |
| 17-30 | Identidad, memoria, prototipos incrementales, asociaciones, transiciones, curiosidad métrica, objetivos simples, exploración y refuerzo. Razonamiento general, personalidad emergente, iniciativa ilimitada y conciencia: investigación. |
| 31-43 | Registros, conceptos, habilidades de demostración, asociaciones, preferencias, perfil corporal, creaciones y respaldo local cifrado. Memoria espacial/social avanzada y respaldo remoto privado pendiente. |
| 44-55 | Inventario de cámaras, USB, sensores, audio, Bluetooth emparejado con permiso; lectura de sensores. Selección cámara WebView. UVC directa, protocolos Arduino/ESP32 y actuadores: contratos pendientes de drivers. |
| 56-65 | Cámara/micrófono con consentimiento, descriptores y agrupación, cambio visual, asociaciones multimodales por proximidad temporal. No reconocimiento general de objetos. |
| 66-76 | Tonos y patrones acústicos, etiquetas enseñadas, léxico adquirido y consulta de asociaciones. Habla espontánea, gramática, chistes y comprensión libre: investigación. |
| 77-86 | Exploración SAF autorizada, índice de texto, búsqueda y recreación visual en mosaico, creaciones guardadas. Investigación web y generación creativa general pendientes. |
| 87-96 | Canvas, color, tamaño, forma, parpadeo, decoración, preferencias de apariencia, ensayo y refuerzo. No interpretación autónoma de órdenes lingüísticas complejas. |
| 97-106 | Batería, temperatura, descanso, reanudación autorizada, umbrales de energía, señales de ayuda. Recarga física y activación en segundo plano pendientes. |
| 107-117 | Identidades separadas, NSD y transferencia de paquetes, fuentes firmadas y sugerencias públicas, relay opcional. P2P global directo, Bluetooth/Wi-Fi Direct y habilidades compartidas pendientes. |
| 118-126 | Cuerpo Android real como plataforma; perfiles, recursos, calibración y simulación de movimiento para otros cuerpos. Sin actuadores físicos. |
| 127-135 | Permisos, firma, hash, límites de versión, almacenamiento privado, exportación cifrada y red voluntaria; auditoría, rotación de claves y seguridad física pendientes. |
| 136-143 | Descubrimiento de pares LAN, consulta de fuentes conocidas y firmadas, registro de sugerencias verificables, selección por versión/latencia, propagación de paquetes y sugerencias, relay opcional. No búsqueda ilimitada de fuentes web ni red mundial autónoma desplegada. |

## Autonomía 3.0.0 — avance de los requisitos 22–29, 56–65, 87–105
El planificador selecciona experimentos perceptivos según novedad, historial y error de predicción. La adquisición de patrones, asociaciones, revisión de memoria, generación gráfica, descanso y activación de versiones firmadas se ejecutan automáticamente dentro de una sesión autorizada. No requiere etiquetar manualmente cada ejemplo. Es una base de autonomía limitada: no adquiere todavía un idioma completo, no identifica objetos de forma semántica, no controla actuadores físicos, no opera con los sentidos fuera de la app visible. La validación física se realiza en el teléfono.

Runtime 1.2.0: puente de icono dinámico a partir del mismo renderizador del rostro (requisitos 87–96). Requiere prueba en launcher físico. Icono de paquete fijo separado; no GIF en cajón.

Runtime 1.3.0: servicio flotante arrastrable sobre otras apps, sincronizado con el rostro firmado, posición relativa persistente, gestión explícita del permiso de superposición y restauración autorizada después de reinicio. No se amplía la captura sensorial en segundo plano.
