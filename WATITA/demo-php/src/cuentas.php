<?php
declare(strict_types=1);

// Simulador local. La interfaz solo permite seleccionar estos identificadores.
// No se aceptan correos escritos por el usuario ni credenciales reales.
function cuentasDePrueba(string $base): array {
    // El hosting puede personalizar la dirección sin guardarla en el repositorio.
    $correoBryan = getenv('WATITA_CORREO_BRYAN') ?: 'bryan.paredes@example.com';
    $cuentas = [
        'bryan' => ['nombre' => 'Bryan Paredes', 'alias' => 'bryan.paredes', 'correo' => $correoBryan, 'iniciales' => 'BP'],
        'sol'   => ['nombre' => 'Sol Andrade', 'alias' => 'sol.andrade', 'correo' => 'sol.andrade@example.com', 'iniciales' => 'SA'],
        'nico'  => ['nombre' => 'Nico Rivera', 'alias' => 'nico.rivera', 'correo' => 'nico.rivera@example.com', 'iniciales' => 'NR'],
        'ana'   => ['nombre' => 'Ana Vega', 'alias' => 'ana.vega', 'correo' => 'ana.vega@example.com', 'iniciales' => 'AV'],
    ];
    if (is_file($base . '/perfil.json')) {
        // Mantiene intactos el alias, las tomas y los viajes de la primera versión.
        $cuentas = ['antes' => ['nombre' => 'Mi perfil anterior', 'alias' => 'anterior',
            'correo' => 'anterior@example.com', 'iniciales' => 'WA']] + $cuentas;
    }
    return $cuentas;
}

function pantallaDeAcceso(array $cuentas): void {
    respuesta([
        'estado' => ['name' => '', 'rev' => 0, 'trips' => [], 'likes' => [], 'shared' => [], 'clips' => []],
        'ahora' => 75600, 'cuentas' => $cuentas, 'cuenta' => '', 'correo' => ''
    ]);
}

function seleccionActual(string $base): string {
    $ruta = $base . '/seleccion.json';
    if (!is_file($ruta)) return '';
    $info = json_decode(file_get_contents($ruta), true, 8, JSON_THROW_ON_ERROR);
    return is_string($info['cuenta'] ?? null) ? $info['cuenta'] : '';
}

function carpetaCuenta(string $raiz, string $navegador, string $cuenta): string {
    $grupo = $cuenta === 'antes' ? $navegador : $navegador . ':demo:' . $cuenta;
    return $raiz . '/' . hash('sha256', $grupo);
}
