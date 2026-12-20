# MANDOWEB 7.0.0 — diseño adaptable y turnos continuos
## Instalación
1. Respalda tu instalación MANDOWEB actual.
2. Extrae el parche web en la misma carpeta que contiene `palanca.php`. Reemplaza el archivo y conserva las carpetas internas.
3. En la PC anfitriona cierra el Python anterior y ejecuta `MULTIMANDO_FUTUREO_Anfitrion_v2_4_7.py`, en la misma carpeta donde ejecutabas v2.4.6. Conserva el controlador FUTUREO VJOY, preferencias y dependencias actuales.
4. Abre MANDOWEB por HTTPS y prueba con un nombre. Los botones 1–8 son los puestos reales de mando; toca uno antes de conectar para preferirlo o vuelve a tocarlo para quitar la preferencia. Si no está libre, se asigna el siguiente puesto remoto disponible, respetando la cola FIFO global. AUTO sigue siendo detección automática de la URL de la sala.
5. El icono de teléfono cambia el diseño vertical/horizontal sin reiniciar el turno ni el socket. En un móvil también se adapta a la orientación física. Pantalla completa depende de las capacidades del navegador.
6. El icono de mando permite detectar un dispositivo USB o Bluetooth que exponga Gamepad API; selecciona una acción, suelta controles y presiona el botón/mueve el eje. Guarda el perfil local, zona muerta y sensibilidad. El icono de teclado conserva el remapeo de teclas. Puedes ocultar los controles virtuales desde el diálogo del mando.
## Turnos
- El anfitrión conserva el orden FIFO global y la capacidad de 1 a 8.
- Avance de bienvenida de 3 segundos y margen de activación de 10 segundos. Si hay cola, un jugador que no se activa cede su puesto; si no la hay, el reloj arranca después del margen incluso sin pulsaciones.
- 600 segundos por turno incluso sin cola. A treinta segundos el contador advierte. Al llegar a cero sin espera, sigue jugando en turno libre (∞). Si hay espera, se cede el puesto al primer jugador de la cola y el anterior pasa al final. El host neutraliza entradas al reasignar.
- Recargar durante el plazo de reserva de la sesión intenta recuperar el mismo turno mediante su token de sesión. No se usa la hora local como autoridad.
## Compatibilidad
El nuevo cliente parte del código de rescate existente, que es legible y no requiere la frase del JavaScript cifrado. No se modifica `control.php`, `private/palanca.enc`, la frase privada, los endpoints de sala ni el reproductor de streaming. La página v7 carga exclusivamente el cliente nuevo para evitar duplicación de entradas. No se suben frases privadas al repositorio ni a los parches. El anfitrión negocia estado compacto de 9 campos con el nuevo cliente y mantiene 6 campos para clientes antiguos. Un anfitrión previo conserva su política de reloj pausado y no informa ocupación global, por lo que es necesario actualizar ambos.
## Comprobaciones
`node tests/test_mando_v7.cjs`: simulación de estado, orientación, mando físico, remapeo, cuenta y neutralización.
`python MULTIMANDO_FUTUREO_Anfitrion_v2_4_7.py --selftest`: pruebas del árbitro, FIFO, capacidad, recuperación y streaming sin driver real.
La prueba en dispositivos reales, hosting PHP y transmisión en vivo debe ejecutarse después de instalar; el entorno de desarrollo no contiene PHP operativo ni un navegador ejecutable.

## Ajustes 7.0.1, 7.0.2 y 7.0.3
- Primera linea horizontal: MULTIMANDO, nombre, AUTO, CONECTAR, SALIR, reloj e iconos.
- Segunda linea horizontal: los mandos 1 a 8.
- SELECT y PAUSA visibles en vertical y horizontal. PAUSA conserva la accion START.
- Giro virtual centrado con origen en el borde visible, sin desplazar el mando fuera de la pantalla.
- Ajuste de desplazamientos antiguos de palanca y botones en celulares.
- Para instalar, reemplaza los archivos del parche en la raiz de MANDOWEB, sin carpeta contenedora.
