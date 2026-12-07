# Contraseña de respaldos administrada desde el repositorio — 1.5.0

El canal público ROBOT/channel/backup-password.properties define el mínimo de exportación y el de importación. El runtime consulta exclusivamente la URL HTTPS fija del proyecto al abrir el diálogo de exportación o importación. El límite no está compilado como constante nativa; la UI y el almacenamiento usan una instantánea de la misma política.

Para modificarlo, cambiar exportMinLength e importMinLength y aumentar revision. Los valores son enteros positivos de hasta 1024 y el mínimo de importación no puede exceder el de exportación. No aumentar el mínimo de importación por encima de la longitud de contraseñas de respaldos ya existentes. Se recomienda mantener contraseñas largas y únicas.

La configuración es texto declarativo validado, no ejecutable. La APK conserva cifrado AES-GCM de 256 bits, PBKDF2-HMAC-SHA256 de 310000 iteraciones, formato ROBOT1, entrada de clave oculta y protección contra sobrescribir identidad. No se guarda ni envía la contraseña. El archivo de política está autenticado por HTTPS y el origen GitHub fijo, no por una firma independiente del manifiesto cerebral. No se aceptan revisiones regresivas ni modificaciones de igual revisión respecto de la copia local.

Si la red o el archivo fallan, se usa la última política válida guardada en el almacenamiento privado. La primera operación en un teléfono sin caché exige conexión. No se modifica el cerebro firmado. Una instalación de la APK 1.5.0 es necesaria para habilitar este mecanismo; cambios posteriores de mínimos no requieren compilación ni reinstalación.
