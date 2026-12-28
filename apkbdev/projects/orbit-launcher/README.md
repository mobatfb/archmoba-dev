# COLIBRÍ v0.35.1 — instalación independiente

La edición **COLIBRÍ AM** usa `com.archmoba.colibri.am` y se instala como otra aplicación. Está compilada sin depuración y firmada para pruebas con los esquemas v1 y v2. No solicita permisos adicionales. Ábrela, concede el permiso de superposición y selecciona la carpeta de respaldo anterior o usa **Restaurar** para importar `COLIBRI-config.json`. Si hay dos ediciones, mantén activo un solo flotante.

El compilador genera también la variante habitual `com.archmoba.colibri`. Los certificados de prueba del equipo de compilación pueden variar entre ejecuciones. Para una actualización sobre una instalación existente, Android requiere una firma compatible.

# COLIBRÍ v0.35 — regreso del flotante al desbloquear

El botón aparece de inmediato al abrir COLIBRÍ por primera vez con el móvil desbloqueado y el permiso de superposición concedido. Al apagar o bloquear la pantalla, el servicio conserva la notificación, detiene los sensores y retira el flotante. El botón regresa plegado en su posición guardada dos segundos después de que Android confirme el desbloqueo. Encender la pantalla y quedarse en el PIN no inicia la espera. Si vuelves a bloquear el teléfono, se cancela el regreso pendiente.

El servicio sigue activo al retirar la tarea de recientes. Tras una pérdida del proceso o un reinicio del teléfono, solicita la recuperación si estaba activado y mantiene el permiso. Al recuperar el servicio con la pantalla ya desbloqueada, la espera empieza cuando el servicio vuelve a ejecutarse. El respaldo usa una alarma inexacta que no despierta el teléfono. Android puede retrasarla. La opción **Detener** desactiva la recuperación.

Mantén pulsado el colibrí y entra en **Batería** para gestionar la optimización, los permisos y el diagnóstico local. El diagnóstico registra cuánto tardó en volver a añadirse la ventana. Si el fabricante restringe la actividad en segundo plano, los tiempos pueden variar.

Para comprobar en el teléfono, bloquea con el panel abierto, enciende sin desbloquear y verifica que el botón siga oculto. Desbloquea y espera dos segundos. Repite bloqueando de nuevo antes de que termine la espera. Comprueba también el regreso al quitar la actividad de recientes y al reiniciar el móvil. La prueba de tiempos con reloj simulado está en `apkbdev/tests/UnlockGateTest.java`.

# COLIBRÍ v0.34 — iconos propios y carpeta permanente

- Desde Mis accesos, tocar ✎ en cualquier aplicación o enlace y seleccionar una imagen. Se copia como PNG de 96 × 96 con transparencia y sin depender de la URI original.
- Carpeta: permite elegir Documentos/COLIBRI, o Documentos para crear COLIBRI. Android usa el selector oficial SAF; no se pide acceso general al almacenamiento. Tras desinstalar, los archivos permanecen pero se revocan los permisos, por lo que hay que seleccionar la carpeta una vez al reinstalar.
- La selección de una carpeta con copias existentes restaura la copia válida más reciente. Si no existe ninguna se crea el respaldo. Las copias inválidas no se reemplazan automáticamente. Las escrituras alternan config.json y config.previous.json, con validación y conservación de la última copia legible.
- Se guarda lista y orden de accesos, enlaces, imágenes y posición. Formato 3 añade las imágenes PNG codificadas; conserva compatibilidad de lectura con respaldos v1 y v2. Los respaldos manuales también incluyen imágenes. No se guardan permisos del sistema, avisos ni registros de diagnóstico en la carpeta.
- Android Auto Backup puede recuperar preferencias e iconos si está habilitado y el sistema lo permite. No se promete restauración silenciosa después de desinstalar. La carpeta y las copias pueden contener enlaces privados: elegir un lugar de confianza.
- No se modifica el comportamiento del flotante ni se añaden permisos de almacenamiento.

# COLIBRÍ v0.33 — enlaces personalizados

- Mantener pulsado el colibrí → + Enlace. Nombre, URL http(s), icono web/carpeta/conversación. También se pueden recibir enlaces desde Compartir → COLIBRÍ; se requiere confirmación antes de guardar.
- Los enlaces conviven con las aplicaciones, se reordenan, editan y quitan. El enlace se abre con ACTION_VIEW y la resolución estándar de Android; puede abrir una app compatible o el navegador. No se leen los atajos privados del launcher ni se cambia el launcher predeterminado.
- Para un proyecto privado de ChatGPT, copiar su dirección desde el navegador con la sesión iniciada. No activar una opción de compartir públicamente ni inventar una dirección.
- Se conservan configuraciones anteriores. Los respaldos incluyen accesos y enlaces (formato 2 cuando hay enlaces; se leen formatos 1 y 2). Las direcciones pueden formar parte de copias de seguridad; evitar enlaces con credenciales o datos secretos.
- No hay nuevas dependencias ni permisos; se mantiene la base de v0.32 y no se cambia la recuperación al desbloquear.

# COLIBRÍ v0.32 — sondeo asíncrono y diagnóstico de latencia

- Los sondeos periódicos de energía, bloqueo y permiso de superposición se trasladan a un HandlerThread; no bloquean el hilo de entrada táctil. Se evita acumular sondeos y se descartan respuestas obsoletas.
- Se mide el tiempo transcurrido al entrar en dispatchTouchEvent **antes** de consultar el bloqueo, y se mide por separado esa consulta. También se registra el tiempo de sondeo, la entrega a la UI y la diferencia entre elapsedRealtime y uptime durante el bloqueo.
- El servicio solicita la presentación inmediata de su notificación en Android 12+. El usuario puede habilitarla en el menú Batería; no es requisito de Android para iniciar el servicio.
- Batería → Prueba de respuesta: wake lock parcial opcional, iniciado únicamente por el usuario, con límite de 120 s y liberación al detectar desbloqueo o al detener el servicio. Mantiene la CPU activa, no la pantalla; consume más energía durante el ensayo. En modo normal no se usa wake lock.
- Se conservan la ventana persistente, las comprobaciones de bloqueo y el diseño. Esta versión busca distinguir la latencia de entrega de entrada, de consulta del sistema y de reposo energético. No se garantiza eliminar la suspensión impuesta por un fabricante.

# COLIBRÍ v0.31 — respuesta rápida después del desbloqueo

- Conserva la ventana persistente de v0.30. El primer ACTION_DOWN autorizado no reconstruye la ventana ni reinicia sensores antes de entregar el gesto.
- La comprobación de reposo queda pendiente cada 750 ms de uptime (sin despertar la CPU); al encender la pantalla se verifica el desbloqueo de forma más frecuente. Se escuchan eventos protegidos de pantalla, cambios del display y visibilidad de ventana mediante APIs públicas de Android.
- La comprobación de bloqueo sigue siendo obligatoria para iniciar acciones. Los gestos que comienzan con el dispositivo bloqueado no se ejecutan después.
- Mantenimiento, avisos y sensores se reanudan fuera de la ruta inicial del toque. Los eventos de diagnóstico se guardan de forma asíncrona y registran la demora de entrega del primer toque y el tiempo de procesamiento del clic.
- No se incorpora wakelock, permisos adicionales ni mecanismos exclusivos de una marca. La latencia real depende también de la planificación de procesos del sistema; falta probar en hardware.

# COLIBRÍ v0.30 — ventana persistente durante el bloqueo

- A diferencia de v0.29, no se retira la ventana TYPE_APPLICATION_OVERLAY al apagar la pantalla. Se pliega la lista, se conserva el botón y su token de ventana, y se detienen los sensores.
- No se solicitan privilegios para mostrar sobre el bloqueo ni se abren aplicaciones mientras el dispositivo está bloqueado. La visibilidad de la ventana sobre la pantalla de bloqueo depende de Android/XOS; verificar en el dispositivo.
- Al desbloquear se reutiliza la ventana y se reanuda la rotación. Solo se reconstruye cuando se perdió la ventana, cambió la geometría o sigue oculta. Si la ejecución se retrasa, conservar el botón reduce la dependencia del broadcast de desbloqueo.
- El diagnóstico registra PID, estado del bloqueo, visibilidad y pérdida externa de ventana. La opción Batería incluye acceso directo al permiso de notificaciones, ajustes de aplicación y diagnóstico.
- Sin wakelocks, sin alarmas exactas, sin permisos de accesibilidad adicionales. No se promete eludir la suspensión del fabricante.
- Se conserva el diseño y la configuración existente.

# COLIBRÍ v0.29 — permanencia y diagnóstico

- Se conserva un chequeo interno pendiente aunque la pantalla esté apagada. Handler no mantiene despierto el procesador; al reanudar la ejecución se comprueba el estado del bloqueo. Se mantiene el sensor apagado mientras no se usa.
- Respaldo no despertador solicitado desde un minuto después del bloqueo; Android puede retrasarlo. Recuperación adicional cuando el servicio se destruye inesperadamente. No se ignora una detención explícita del usuario.
- Solicitud opcional de exclusión de la optimización de batería por medio del diálogo oficial de Android, con autorización expresa. El menú Batería permite abrir ajustes específicos de COLIBRÍ. Las restricciones de Infinix/XOS se gestionan manualmente.
- Batería → Diagnóstico → Copiar: historial local acotado de bloqueos, desbloqueos, creación/destrucción del servicio, recuperación de ventana y causas registradas por ApplicationExitInfo (Android 11+). No se envía información automáticamente.
- El resultado requiere comprobarse en un dispositivo real.

# COLIBRÍ v0.28 — recuperación después del bloqueo

- El servicio recuerda si el usuario lo activó y recupera el flotante tras el desbloqueo o la pérdida temporal del proceso. Se reconstruye la ventana al recibir USER_PRESENT; la comprobación rápida de desbloqueo se mantiene hasta 60 s mientras la pantalla está encendida.
- Una alarma inexacta ELAPSED_REALTIME no despertadora sirve como respaldo independiente del proceso: se solicita a los 3 min durante bloqueo y a los 15 min mientras está activo. Android puede aplazarla; no necesita alarmas exactas ni wakelock. En reposo se retiran la ventana y los sensores.
- Se intenta restablecer el servicio al reiniciar o actualizar el teléfono si el usuario lo había activado y no lo detuvo. La opción Detener de la notificación desactiva y cancela la recuperación. Se consulta ApplicationExitInfo para respetar detenciones explícitas del usuario.
- El menú incluye Batería y accesos a los ajustes de notificación del servicio. Android 13+ puede solicitar permiso de notificaciones al abrir el lanzador. El usuario decide si excluye la app de optimización de batería. No se promete recuperar después de forzar detención ni frente a bloqueos específicos del fabricante.
- Se conservan el diseño, el menú interactivo, el movimiento libre y el respaldo de v0.27.

# COLIBRÍ v0.27 — vidrio azul del flotante

El colibrí PNG transparente gira dentro de una esfera fija de vidrio azul con el mismo gradiente, borde cian y opacidad del fondo que los accesos añadidos. Se mantiene el brillo del ave al 100%, con margen de 8 dp para que pueda girar sin invadir el borde. No cambia el tamaño del botón, el icono de instalación ni el menú interactivo de v0.26.

# COLIBRÍ v0.26 — panel interactivo de accesos

- Mantener pulsado el colibrí, un acceso o tocar + abre una única pantalla de administración con buscador, lista de accesos seleccionados y aplicaciones disponibles.
- Añadir o quitar varios accesos sin salir. Arrastrar el control ≡ para ordenar en cualquier posición, con desplazamiento automático y resaltado del destino. Tocar ≡ ofrece alternativa Subir/Bajar.
- Los cambios se guardan en cada operación, incluida la actualización del respaldo vinculado. Se conservan accesos restaurados de apps no instaladas.
- Los botones Respaldar, Restaurar y Avisos permanecen disponibles; volver del selector de archivos o ajustes mantiene el panel abierto. Listo cierra el panel.
- No se modifica el PNG del flotante, la rotación ni la geometría libre de v0.25.

# COLIBRÍ v0.25 — ave flotante transparente

Solo el botón flotante usa el nuevo PNG sin fondo ni borde; el icono de instalación no cambia. El ave gira con el mismo sensor que los accesos, tanto plegada como desplegada, dentro de una zona táctil fija. Se conserva el arrastre libre, el respaldo y los círculos cian de las aplicaciones añadidas. El sensor se detiene al apagar la pantalla.

# COLIBRÍ v0.24 — posición libre y respaldo de preferencias

- El icono oficial conserva su imagen y tamaño de 56 dp, con el mismo borde circular cian de los accesos.
- Arrastre horizontal, vertical y diagonal por toda el área utilizable; guarda coordenadas relativas para cambios de orientación. Si está desplegado, se pliega durante el gesto y vuelve a desplegarse al terminar.
- Android Auto Backup incluye solo preferencias de accesos y posición. Su restauración depende del dispositivo, la cuenta, la firma y el respaldo del sistema. No conserva caché ni permisos.
- Pulsación prolongada sobre el colibrí: añadir app, guardar y vincular un archivo COLIBRI-config.json, restaurar un archivo o configurar avisos. Guardar el respaldo en Descargas permite conservarlo al desinstalar. El archivo vinculado se actualiza al cambiar accesos/orden/posición si el proveedor concede permiso persistente de escritura. Tras reinstalar, restaurar manualmente el archivo si Android no recupera la configuración; volver a conceder permisos de superposición y notificaciones. Solo guarda identificadores de apps y posición, no APKs, mensajes ni credenciales.

# COLIBRÍ v0.23 — icono flotante circular

El botón flotante oficial de 56 dp ahora tiene un contorno circular real. Conserva la imagen original, con un pequeño margen para proteger las alas y el pico, y todas las mejoras de plegado y recuperación de v0.22.

# COLIBRÍ v0.22 — botón plegable y recuperación del servicio

- El icono oficial permanece flotante; un toque despliega o pliega las aplicaciones guardadas, sin mover el ancla. El panel se abre hacia el lado vertical con más espacio.
- Arrastra el colibrí arriba o abajo para guardar la ubicación. Mantén pulsado el colibrí para añadir una aplicación. Se mantienen los menús de iconos, puntos verdes, giro y desplazamiento de listas.
- El sensor solo trabaja con el panel desplegado y se detiene al plegar o bloquear la pantalla.
- El servicio en primer plano conserva START_STICKY y no termina por un fallo temporal al agregar la ventana; verifica periódicamente su estado con pantalla activa, reintenta si desaparece y no se detiene al retirar la actividad de recientes.
- Al bloquear la pantalla se quita la ventana; al desbloquear se restaura el colibrí plegado. Se respeta el cierre explícito mediante la notificación y el permiso de superposición.
- Android o el fabricante pueden detener servicios incluso en primer plano. En caso de interrupciones, habilitar ejecución en segundo plano y batería sin restricciones para COLIBRÍ. No se puede garantizar la recuperación después de forzar detención.

Se conserva el identificador com.archmoba.colibri; la actualización mantiene las aplicaciones y preferencias si se instala con la misma firma.

# COLIBRÍ v0.21 — identificador Android propio

La aplicación usa `applicationId` y `namespace` **`com.archmoba.colibri`** y su código Java se organiza en el paquete `com.archmoba.colibri`. Se conserva el nombre visible **COLIBRÍ** y su icono del colibrí. Android tratará esta versión como una aplicación distinta de las ediciones anteriores; no se migran automáticamente la lista de iconos, la posición ni los permisos. Puede instalarse junto a la aplicación anterior.

# COLIBRÍ v0.20 — icono oficial y nombre de aplicación

Nombre visible: COLIBRÍ by ARCHMOBA. Icono visual: tercer concepto aprobado, colibrí azul eléctrico con halo, integrado como WebP optimizado 192x192 en res/drawable/colibri_icon.webp. En esta versión se conservaba el identificador anterior y todas las funciones previas (puntos verdes, giro, arrastre, reposo).

# Orbit Launcher v0.19 — Panel vertical ajustable

Nueva funcion: un tirador cian pequeno sobre el panel permite arrastrar el conjunto entero hacia arriba o abajo, sin desplazamiento horizontal. La ubicacion se guarda en preferencias y se restaura al volver del bloqueo y al reiniciar el servicio, ajustada a los limites de la pantalla. Los iconos conservan toque, pulsacion larga y desplazamiento interno para listas extensas. Se mantienen los circulos 55%, giro y avisos verdes.

# Orbit Launcher v0.18 — Reposo profundo durante bloqueo

Al apagar la pantalla, Orbit retira el dock flotante, detiene el sensor y no procesa notificaciones. Mantiene solamente el servicio en primer plano y un receptor de desbloqueo para volver a funcionar. No se puede apagar absolutamente todo y reactivarse de manera garantizada.

Al desbloquear (ACTION_USER_PRESENT), consulta una sola vez las notificaciones activas, conserva solo las posteriores al ultimo toque por aplicacion, reconstruye el dock y reactiva los sensores. Al tocar un icono desaparece su punto verde hasta una notificacion posterior. Mientras el telefono esta desbloqueado, los avisos nuevos siguen siendo instantaneos.

Se conserva el estilo de circulos glass con 55 % de opacidad, posicion derecha, + solo en lista vacia, menu Añadir/Subir/Bajar/Quitar, y giro suave con ahorro de bateria.

Importante: el acceso a notificaciones es opcional y sensible; Play Protect puede bloquear la instalacion de APKs de prueba. Android puede suspender servicios por politicas de ahorro de energia. El efecto del ahorro necesita mediciones en un dispositivo real.

## Correccion v0.18: restauracion al desbloquear

El dock ya no depende exclusivamente de ACTION_USER_PRESENT. Atiende tambien ACTION_SCREEN_ON y verifica con KeyguardManager que no aparezca sobre la pantalla de bloqueo. Realiza hasta 20 comprobaciones ligeras espaciadas 500 ms si el sistema todavia muestra bloqueo; al detectar desbloqueo reactiva los iconos y ejecuta un unico analisis de novedades. Cualquier apertura manual tambien reevalua el bloqueo. Mantiene el servicio en primer plano y los sensores apagados mientras la pantalla esta bloqueada. La restauracion depende de que Android mantenga vivo el servicio.
