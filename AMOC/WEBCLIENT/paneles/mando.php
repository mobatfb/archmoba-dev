<?php if (!defined('AMOC_WEB')) { http_response_code(404); exit; } ?>
<section id="mando" class="panel board" aria-label="Mando" hidden>
  <?php headPanel('Mando'); ?>
  <button id="profile-button" class="clay small" data-go="perfiles"><span>Perfiles</span><b>⌄</b></button>
  <button id="expand" class="clay small" title="Pantalla completa (F11)" aria-label="Pantalla completa">
    <svg viewBox="0 0 28 28" width="28" height="28" aria-hidden="true">
      <path d="M5 11V5h6M17 5h6v6M5 17v6h6M17 23h6v-6"/>
    </svg>
  </button>
  <?php
    foreach ([
    ['L1', 45, 82, 'violeta', 0, 78, 61, 5],
    ['L2', 137, 82, 'violeta', 61, 78, 61, 5],
    ['R1', 585, 82, 'cielo', 0, 78, 61, 5],
    ['R2', 677, 82, 'cielo', 61, 78, 61, 5],
    ['select', 312, 181, 'perla', 86, 74, 42, 4],
    ['start', 414, 181, 'perla', 128, 74, 42, 4],
    ['L3', 46, 369, 'perla', 0, 66, 43, 4],
    ['R3', 688, 369, 'perla', 43, 66, 43, 4],
    ['arriba', 107, 161, 'cruceta', 0, 56, 90, 4],
    ['izquierda', 47, 221, 'cruceta', 90, 84, 62, 4],
    ['derecha', 139, 221, 'cruceta', 152, 84, 62, 4],
    ['abajo', 107, 253, 'cruceta', 214, 56, 90, 4],
    ['Y', 632, 157, 'color', 0, 66, 73, 5],
    ['X', 571, 218, 'cielo', 122, 66, 73, 5],
    ['B', 693, 218, 'color', 73, 66, 73, 5],
    ['A', 632, 279, 'color', 146, 66, 73, 5],
    ] as [$key, $x, $y, $sheet, $row, $w, $h, $travel]): ?>
    <button aria-label="<?= $key ?>" class="game-key lift" data-control="<?= $key ?>"
            style="left:<?= $x ?>px;top:<?= $y ?>px;width:<?= $w ?>px;height:<?= $h ?>px;--travel:<?= $travel ?>px;--sheet:var(--img-<?= $sheet ?>);--row:-<?= $row ?>px"></button>
  <?php endforeach ?>
  <span class="select-label">SELECT</span><span class="start-label">START</span>
  <?php padButton('bajar', 252, 82); padButton('subir', 356, 82); padButton('silencio', 460, 82); ?>
  <div class="stick left" data-stick="0" aria-label="Palanca izquierda" role="application"><i></i></div>
  <div class="stick right" data-stick="1" aria-label="Palanca derecha" role="application"><i></i></div>
</section>
