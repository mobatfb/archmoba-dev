# WATITA · Plan de desarrollo

**Graba cinco segundos. La próxima vez que grabes, descubrirás en qué se convirtió el momento anterior.**

WATITA mezcla escenas de una misma aventura. La primera toma presenta el mundo, las siguientes lo transforman y el cierre reúne la historia. La hipótesis es que la curiosidad por ver el resultado hará que la persona vuelva cuando reciba el siguiente aviso.

**Siguiente entrega propuesta · 0.2.0**

Probar una sesión privada de tres tomas en Android. Empezar con un efecto local y un botón de prueba para adelantar el siguiente aviso. Después, medir cuántas personas vuelven por iniciativa propia con los avisos reales.

## Lo que ya está hecho

Base verificada el 18 de diciembre de 2026 en [`eb55c1f`](https://github.com/mobatfb/archmoba-dev/commit/eb55c1fb5f034865fbc36166a149a3796525acba).

- [x] **B1** Crear el [proyecto Android en APKBDEV](../apkbdev/projects/watita/) con Java y el identificador `com.archmoba.watita`.
- [x] **B2** Integrar el [emblema](./capa-3-icono.png), el [vidrio](./capa-2-vidrio.png) y el ícono adaptable.
- [x] **B3** Mostrar el logo y la versión en la [pantalla inicial](../apkbdev/projects/watita/app/src/main/res/layout/activity_main.xml).
- [x] **B4** Automatizar la [compilación 66](https://github.com/mobatfb/archmoba-dev/actions/runs/50306807786) y publicar la [APK de prueba 0.1.0](https://github.com/mobatfb/archmoba-dev/releases/tag/apkbdev-watita-run-66).

La versión 0.1.0 aún no solicita permisos. Falta probarla en un teléfono. Para cerrar una tarea, marcar su casilla y añadir la versión o la prueba que la confirma.

## Cómo se vive una sesión

La duración elegida de **1, 3 o 6 horas** define el período en que llegan los avisos. Solo hay un viaje activo por cuenta. Al vencer el tiempo o terminarlo antes, la persona puede iniciar otro inmediatamente. Se conservan el historial y las mezclas.

| Momento | Lo que hace la persona | Lo que hace WATITA |
| --- | --- | --- |
| Inicio | Elige cuánto durará la aventura. | Muestra «Mantente pendiente» y pide la primera toma con «GRABA». |
| Toma A | Pulsa **OK**, enfoca y graba 5 s tras el conteo **3, 2, 1**. | Empieza la mezcla A como presentación. Dice «Nos vemos luego» y reserva el resultado. |
| Toma B | Acepta el aviso y graba otra situación. | Empieza a mezclar B y revela A. Ofrece **Me gusta** y, si hay un voto positivo, pregunta si quiere compartir A. |
| Toma C | Acepta otro aviso y graba. | Inicia C y revela B. Si la persona omite el aviso, conserva el turno. |
| Cierre | Pulsa **Cerrar aventura** o deja que se cumpla el tiempo. | Detiene los avisos, revela la última mezcla y ofrece iniciar otro viaje o ver la historia completa. |

**Ejemplo creativo.** En una calle se abre un portal verde. Unas cajas flotan sobre un río que aparece en el asfalto. Al final las cajas se ensamblan en un vehículo y el portal se cierra detrás de él. El lugar y la paleta conectan las tres escenas, aunque el giro del medio se elija al azar.

## 1. Probar la primera aventura en el teléfono

- [ ] **1.1** Instalar la APK actual y revisar apertura, ícono y pantalla en un Android real.
- [ ] **1.2** Crear una sesión, elegir su duración, mostrar el estado **ACTIVA** y recuperar el avance al reabrir la app.
- [ ] **1.3** Al pulsar **OK**, pedir permiso si hace falta y abrir solo la cámara trasera. Mostrar el conteo con opción de cancelar y detener la grabación a los 5 s.
- [ ] **1.4** Guardar cada toma en privado con su orden. Si se cancela, falla la cámara o se agota el espacio, conservar el turno y el resultado anterior.
- [ ] **1.5** Aplicar un primer efecto local de portal verde, ocultar la mezcla actual, mostrar la anterior y guardar el voto local. Simular el siguiente aviso para probar sin esperar.
- [ ] **1.6** Resolver el cierre con cero, una o varias tomas. Mostrar el último resultado disponible y conservar los pendientes hasta que estén listos.

**Prueba de salida.** Grabar A, cerrar y reabrir la app, grabar B y ver A. Cancelar C y comprobar que B sigue oculto. Completar C, ver B y cerrar para descubrir C. Repetir con una sola toma y en modo avión. Nada se publica.

## 2. Hacer que los avisos funcionen durante la noche

- [ ] **2.1** Permitir empezar ahora o programar la sesión. Solicitar permiso para avisos y mantener el acceso a la aventura desde la app si se rechaza.
- [ ] **2.2** Distribuir recordatorios con intervalos variables dentro de la duración elegida. Evitar duplicados si se ignora un aviso, se reinicia el móvil o se toca **OK** dos veces.
- [ ] **2.3** Mostrar el aviso de sesión activa con la acción **Cerrar aventura** mientras el teléfono permita notificaciones. Al vencer el tiempo o cerrar antes, cancelar los avisos de esa sesión y habilitar **Iniciar otro viaje** en ese momento.

**Prueba de salida.** Con el teléfono bloqueado llega un aviso. La cámara solo se abre con una acción de la persona. Tras cerrar, ningún aviso viejo reactiva la sesión. Probar dos viajes seguidos, tanto después de un cierre manual como al vencer el tiempo.

## 3. Transformar momentos y contar una historia

- [ ] **3.1** Diseñar la presentación, el giro y el desenlace de un universo visual. Mantener el estilo y un elemento recurrente en cada sesión. Variar la parte central al azar sin repetir escenas.
- [ ] **3.2** Probar con clips autorizados si un modelo de video puede transformar la acción original durante 5 s. Comparar con el efecto local usando las mismas tomas.
- [ ] **3.3** Iniciar el proceso al guardar cada toma y volver de inmediato a «Nos vemos luego». Si la IA tarda o no hay red, revelar el efecto local al llegar el turno. Fijar la versión que se mostró para que coincida con la que recibe el voto.
- [ ] **3.4** Preparar el montaje final en orden, con apertura y cierre incluso si se termina antes de tiempo. Permitir volver a verlo en privado.

**Prueba de salida.** Comparar el porcentaje de sesiones que llegan a la segunda toma, la proporción de mezclas listas al volver y el costo por sesión. Si el efecto local basta para que las personas regresen, reservar la IA para los giros que aporten una diferencia visible.

## 4. Crear el perfil y guardar las sesiones

- [ ] **4.1** Tras el primer uso, pedir únicamente el nombre visible. Asignar una identidad interna independiente del nombre y definir cómo recuperar el acceso al cambiar de teléfono.
- [ ] **4.2** Crear una ficha privada por sesión y sincronizarla al recuperar conexión. Separar originales, mezclas y publicaciones. Explicar y autorizar cualquier procesamiento externo antes de enviar video.
- [ ] **4.3** Preparar el servicio de cuentas, sesiones, votos y publicaciones. Probar con dos cuentas que una no pueda ver los borradores de la otra.

## 5. Aprender de los «Me gusta»

- [ ] **5.1** Asociar cada resultado a una instrucción creativa (*prompt*), su versión, su estilo y su etapa. Un voto positivo valida esa combinación para su reutilización con otras personas. Omitir el voto deja la valoración pendiente.
- [ ] **5.2** Seleccionar en ciclos de tres. Primero dos instrucciones validadas por otras personas y luego una nueva generada automáticamente. Respetar el estilo y la etapa de la historia en las tres.
- [ ] **5.3** Mientras falten votos, usar ejemplos revisados a mano en los dos primeros lugares y distinguirlos de los validados por la comunidad. Evitar votos duplicados y reutilizar solo instrucciones sin datos personales.
- [ ] **5.4** Versionar en GitHub las plantillas, el generador y ejemplos de prueba. Guardar votos y resultados en el servicio de la app, fuera del repositorio público. Comprobar repeticiones y calidad antes de ampliar.

**Escala propuesta.** Hasta 10 estilos con 10.000 instrucciones por estilo dan 100.000 combinaciones base. Con 50 variaciones compatibles por combinación se llegaría a 5 millones de posibilidades teóricas. Generarlas a demanda permite medir cuántas son distintas, funcionan y reciben votos reales.

**Prueba de salida.** Con seis tomas y suficientes votos de otras personas, comprobar el orden *validada, validada, nueva* dos veces. Repetir sin votos y confirmar que los ejemplos iniciales se identifican como tales.

## 6. Compartir y navegar en Android y web

- [ ] **6.1** Después de **Me gusta**, ofrecer **Compartir** o **Guardar en privado**. Mostrar una vista previa y pedir confirmación. Actualizar la misma sesión pública solo con clips autorizados, en formato vertical.
- [ ] **6.2** Usar como avatar el fotograma del segundo 3 del último video compartido de 5 s. Antes de la primera publicación, mostrar el emblema. Al retirar un video, recalcular el avatar.
- [ ] **6.3** Mostrar avatares circulares con borde verde fosforescente y pestañas fijas **Todo**, **Mi perfil**, **Favoritas** y **Actividad**. Separar lo compartido de los «Me gusta» dados.
- [ ] **6.4** En Android, añadir el botón flotante **+** para acceder a la cámara y al conteo. En el navegador, mantener las pestañas sin el botón flotante.
- [ ] **6.5** Antes de abrir el contenido al público, implementar retirada de publicaciones, eliminación de datos y cuenta, reglas de comunidad, denuncias, bloqueo y moderación.

**Prueba de salida.** Dar «Me gusta» a A y guardarlo en privado. Compartir solo B. Desde otra cuenta, comprobar en la app y la web que únicamente se ve B y que el avatar procede de su segundo 3. Retirar B y comprobar que desaparece también del avatar.

## Decisiones abiertas

| Tema | Propuesta para la primera prueba |
| --- | --- |
| Resultado irrepetible | Una mezcla por toma, sin repetir el sorteo ni reemplazarla después de verla. Conservar la opción de retirar y borrar contenido por privacidad. Falta decidir el alcance de la regla original de no borrar. |
| Visibilidad de la sesión | Registrar todas las sesiones en privado. Hacer visible la ficha al compartir el primer clip. Queda por decidir si se quiere mostrar una ficha pública vacía desde el inicio. |
| Frecuencia de avisos | Probar el ritmo de la demo, que ofrece tres avisos en una hora y cuatro en los viajes de tres o seis horas. El primero llega al iniciar. |
| Navegación y sonido | Ordenar **Todo** primero y abrir **Mi perfil** por defecto. Para el prototipo, grabar sin audio. Confirmar ambos detalles antes de la siguiente etapa. |

## Referencias de implementación

- Android ofrece [CameraX para grabar](https://developer.android.com/media/camera/camerax/video-capture) y [Media3 para aplicar efectos locales](https://developer.android.com/media/media3/transformer). Medir la generación con IA por separado.
- Android permite al usuario [rechazar notificaciones](https://developer.android.com/develop/ui/compose/notifications/notification-permission) y puede [diferir avisos programados](https://developer.android.com/develop/background-work/services/alarms).
- GitHub recomienda [almacenar fuera de Git los archivos generados a gran escala](https://docs.github.com/en/repositories/creating-and-managing-repositories/repository-limits).
- Si se distribuye en Google Play, revisar [eliminación de cuentas](https://support.google.com/googleplay/android-developer/answer/13327111) y [contenido generado por usuarios](https://support.google.com/googleplay/android-developer/answer/9876937).
