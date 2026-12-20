<?php
declare(strict_types=1);

// Estos autores son ficticios. Sus fichas nunca leen las cuentas del navegador.
const CREADORES = [
    'watita' => [
        'name' => 'WATITA', 'cover' => 'p3', 'fans' => 2486,
        'bio' => 'Cinco segundos de tu día. ¿Qué hay al otro lado del portal?',
    ],
    'luna.ec' => [
        'name' => 'Luna Vega', 'cover' => 'p4', 'fans' => 628,
        'bio' => 'Subo a la laguna antes del amanecer. A veces el cielo se mete en el agua.',
    ],
    'celin' => [
        'name' => 'Celin Cruz', 'cover' => 'p5', 'fans' => 913,
        'bio' => 'Juego de nueve en la cancha del barrio. Aquí hasta los goles tienen otra vida.',
    ],
    'maria.ec' => [
        'name' => 'María Sol', 'cover' => 'p6', 'fans' => 372,
        'bio' => 'Quito desde la ventana. Si el taxi despega, yo sigo grabando.',
    ],
];

// Se mantienen las claves p0–p3 de la versión anterior para conservar las favoritas.
// «media» identifica un MP4 local. «v» identifica una animación de escenas.js.
const MUESTRAS = [
    'p3'  => ['owner' => 'watita',   'media' => 'cielo',  'title' => 'Ballenas del cielo',    'likes' => 827],
    'p0'  => ['owner' => 'luna.ec',  'v' => 1,            'title' => 'La laguna al revés',    'likes' => 147],
    'p1'  => ['owner' => 'celin',    'v' => 2,            'title' => 'Un cable hasta Saturno','likes' => 96],
    'p2'  => ['owner' => 'maria.ec', 'v' => 3,            'title' => 'El último vagón',        'likes' => 88],
    'p5'  => ['owner' => 'celin',    'media' => 'jaguar', 'title' => 'El gol del jaguar',     'likes' => 506],
    'p4'  => ['owner' => 'luna.ec',  'v' => 5,            'title' => 'Medusas de luz',         'likes' => 264],
    'p6'  => ['owner' => 'maria.ec', 'media' => 'taxi',   'title' => 'Taxi volador',           'likes' => 219],
    'p7'  => ['owner' => 'watita',   'v' => 4,            'title' => 'Eclipse en Quito',       'likes' => 312],
    'p8'  => ['owner' => 'luna.ec',  'v' => 7,            'title' => 'Noche de faroles',       'likes' => 184],
    'p9'  => ['owner' => 'celin',    'v' => 8,            'title' => 'Penal a la luna',        'likes' => 213],
    'p10' => ['owner' => 'watita',   'v' => 6,            'title' => 'Vuelo de papel',         'likes' => 495],
    'p11' => ['owner' => 'maria.ec', 'v' => 0,            'title' => 'La calle del sol',       'likes' => 126],
];
