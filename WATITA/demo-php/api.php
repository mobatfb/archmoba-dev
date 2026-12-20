<?php
declare(strict_types=1);
ini_set('display_errors', '0');
header('Cache-Control: private, no-store');
header('X-Content-Type-Options: nosniff');
header('Cross-Origin-Resource-Policy: same-origin');
header("Content-Security-Policy: default-src 'none'; frame-ancestors 'none'");
require __DIR__ . '/src/almacen.php';
require __DIR__ . '/src/creadores.php';
require __DIR__ . '/src/viajes.php';
require __DIR__ . '/src/cuentas.php';
require __DIR__ . '/src/comunidad.php';
require __DIR__ . '/src/notificaciones.php';

try {
    $metodo = $_SERVER['REQUEST_METHOD'];
    if (in_array($metodo, ['GET', 'HEAD'], true) && isset($_GET['muestra'])) {
        $id = $_GET['muestra'];
        comprobar(is_string($id) && isset(MUESTRAS[$id]['media']), 'Muestra no disponible.', 404);
        header('Cache-Control: private, max-age=86400');
        servirFragmento(__DIR__ . '/assets/' . MUESTRAS[$id]['media'] . '.mp4', 'mp4');
    }
    $config = require __DIR__ . '/config.php';
    $token = identidad();
    comprobar($token !== null, 'Activa las cookies y vuelve a cargar la demo.', 401);
    $raiz = almacen($config);
    $base = carpetaCuenta($raiz, $token, 'antes');
    $cuentas = cuentasDePrueba($base);
    if (in_array($metodo, ['GET', 'HEAD'], true)) {
        $actual = seleccionActual($base);
        if (isset($_GET['publicacion'])) {
            comprobar(isset($cuentas[$actual]) && ($_GET['cuenta'] ?? '') === $actual
                && is_string($_GET['publicacion']), 'Recurso no disponible.', 404);
            servirPublicacion($raiz, $_GET['publicacion']);
        }
        $clave = $_GET['clip'] ?? null;
        comprobar(isset($cuentas[$actual]) && ($_GET['cuenta'] ?? '') === $actual && is_string($clave),
            'Recurso no disponible.', 404);
        $dir = carpetaCuenta($raiz, $token, $actual);
        $p = leerPerfil($dir . '/perfil.json');
        actualizar($p);
        servirVideo($dir, $p, $clave);
    }

    comprobar($metodo === 'POST', 'Método no disponible.', 405);
    comprobar(($_SERVER['HTTP_X_WATITA'] ?? '') === 'demo-php'
        && in_array($_SERVER['HTTP_SEC_FETCH_SITE'] ?? 'same-origin', ['same-origin','none'], true),
        'Abre la demo en su propia página.', 403);
    $accion = $_POST['accion'] ?? '';
    comprobar(is_string($accion) && $accion !== '', 'El hosting no recibió la solicitud. Revisa post_max_size.', 413);
    if ($accion === 'leer' && !is_file($base . '/seleccion.json')) pantallaDeAcceso($cuentas);

    $control = bloqueo(carpeta($base) . '/seleccion.lock');
    $actual = seleccionActual($base);
    if (!isset($cuentas[$actual])) $actual = '';
    $entrada = $accion === 'elegir';
    if ($entrada) {
        $id = $_POST['id'] ?? '';
        comprobar(is_string($id) && isset($cuentas[$id]), 'Selecciona una cuenta de prueba válida.');
        comprobar($actual === '' || $actual === $id, 'Hay otra cuenta activa. Vuelve a cargar la página.', 409);
        $actual = $id;
    } elseif ($actual === '') {
        if ($accion === 'leer' || $accion === 'salir') pantallaDeAcceso($cuentas);
        throw new Aviso('Selecciona una cuenta de prueba para continuar.', 401);
    } elseif ($accion !== 'leer' || ($_POST['cuenta'] ?? '') !== '') {
        comprobar(($_POST['cuenta'] ?? '') === $actual, 'Cambiaste de cuenta. Vuelve a cargar la página.', 409);
    }

    if ($accion === 'salir') {
        guardarPerfil($base . '/seleccion.json', ['cuenta' => '']);
        pantallaDeAcceso($cuentas);
    }
    $dir = carpetaCuenta($raiz, $token, $actual);
    if ($accion === 'avisos' || $accion === 'leidas') {
        $b = $accion === 'leidas'
            ? marcarLeidas($dir, (int)($_POST['hasta'] ?? 0))
            : leerBandeja($dir);
        $cambio = ($_POST['version'] ?? '') !== (string)$b['version'];
        $datos = ['cuenta' => $actual, 'bandeja' => $cambio ? $b : null];
        if ($cambio && $accion === 'avisos') {
            $red = comunidad($raiz, leerPerfil($dir . '/perfil.json'));
            $datos['seguidores'] = $red['seguidores'];
            $datos['totales'] = [];
            foreach ($red['posts'] as $clave => $post) {
                if (str_starts_with($clave, 'm')) $datos['totales'][$clave] = $post['likes'];
            }
        }
        respuesta($datos);
    }
    $archivo = $dir . '/perfil.json';
    $lock = bloqueo(carpeta($dir) . '/viaje.lock');
    $p = leerPerfil($archivo);
    if ($entrada) {
        if ($p['name'] === '') {
            $p['name'] = $cuentas[$actual]['alias'];
            $p['rev']++;
            guardarPerfil($archivo, $p);
        }
        guardarPerfil($base . '/seleccion.json', ['cuenta' => $actual]);
        $accion = 'leer';
    }
    comprobar($p['name'] !== '', 'No se encontró el perfil de prueba.', 409);
    $anterior = $p;
    actualizar($p);
    $nuevoVideo = null;
    $externa = false;
    if ($accion !== 'leer') {
        comprobar(($_POST['rev'] ?? '') === (string)$p['rev'],
            'Tu viaje cambió en otra pestaña. Recarga para continuar.', 409);
        $idSocial = $_POST['id'] ?? '';
        $externa = is_string($idSocial) && (
            ($accion === 'favorita' && str_starts_with($idSocial, 'v')) ||
            ($accion === 'seguir' && str_starts_with($idSocial, 'u'))
        );
        modificar($p, $accion, $_POST, $externa ? comunidad($raiz, $p) : []);
        // Una página antigua que promete visibilidad privada nunca publica por accidente.
        $publicar = $accion === 'compartir' && ($_POST['alcance'] ?? '') === 'todo';
        if ($publicar || $externa) registrarParticipante($raiz, $dir, $p);
        if ($publicar) publicarMezcla($p, $idSocial);
        if ($accion === 'toma' && $_POST['modo'] === 'camara') {
            $key = 'm' . (array_sum(array_column($p['trips'], 'count')) - 1);
            $ext = recibirVideo($key, $dir, $raiz, (int)$config['espacio_mb']);
            $p['clips'][$key] = $ext;
            $nuevoVideo = "$dir/$key.$ext";
        }
    }
    if ($anterior !== $p) {
        $p['rev']++;
        try {
            guardarPerfil($archivo, $p);
        } catch (Throwable $e) {
            if ($nuevoVideo !== null) @unlink($nuevoVideo);
            throw $e;
        }
        if ($externa) {
            try {
                notificarReaccion($raiz, $anterior, $p, $accion, $idSocial);
            } catch (Throwable $e) {
                // La reacción ya se guardó. Repetirla podría quitar el Me gusta.
                error_log('WATITA: no se pudo guardar el aviso. ' . $e->getMessage());
            }
        }
    }
    $respuesta = ['estado' => $p, 'ahora' => ahora($p), 'cuenta' => $actual, 'correo' => $cuentas[$actual]['correo']];
    if (in_array($accion, ['leer', 'compartir', 'favorita', 'seguir'], true)) {
        $respuesta['comunidad'] = comunidad($raiz, $p);
    }
    fclose($lock);
    if ($accion === 'leer') {
        $respuesta['bandeja'] = leerBandeja($dir);
        $respuesta['creadores'] = CREADORES;
        $respuesta['muestras'] = MUESTRAS;
    }
    respuesta($respuesta);
} catch (Aviso $e) {
    respuesta(['error' => $e->getMessage()], $e->getCode());
} catch (Throwable $e) {
    error_log('WATITA demo: ' . $e->getMessage());
    respuesta(['error' => 'No se pudo abrir o guardar la prueba. Revisa los permisos y el registro de PHP.'], 500);
}
