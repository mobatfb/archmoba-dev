<?php if (!defined('AMOC_WEB')) { http_response_code(404); exit; } ?>
<section id="remoto" class="panel board" aria-label="Control remoto" hidden>
  <?php headPanel('Control remoto', orientation: true); ?>
  <div class="remote-tools">
    <button type="button" id="remote-fss" class="clay" aria-pressed="false" aria-label="FUTUREO SMART STREAM"
            title="JPEG original activo · Activar FSS Equilibrado">
      <span aria-hidden="true"></span>FSS
    </button>
    <button id="remote-monitor" class="clay" type="button" aria-label="Cambiar pantalla" title="Cambiar pantalla" disabled>
      <svg viewBox="0 0 24 24" aria-hidden="true"><rect x="3" y="4" width="18" height="13" rx="2"/><path d="M8 21h8m-4-4v4M7 10h10m-3-3 3 3-3 3"/></svg>
    </button>
    <button id="remote-mode" class="clay primary" title="Cambiar entre mando, mouse y teclado">
      <span>Modo · Mouse</span>
      <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M3 11a9 9 0 0 1 15-6l3 3m0-6v6h-6M21 13a9 9 0 0 1-15 6l-3-3m0 6v-6h6"/></svg>
    </button>
  </div>
  <div class="remote-desk">
    <div class="remote-side">
      <div class="remote-game" data-remote="mando" hidden>
        <div class="remote-row">
          <button class="clay primary" data-control="L1">L1</button>
          <button class="clay primary" data-control="L2">L2</button>
        </div>
        <div class="remote-cross">
          <?php foreach ([
              ['arriba', 0, 56, 90, 51, 0], ['izquierda', 90, 84, 62, 0, 51],
              ['derecha', 152, 84, 62, 78, 51], ['abajo', 214, 56, 90, 51, 78]
          ] as [$dir, $row, $width, $height, $x, $y]): ?>
            <button data-control="<?= $dir ?>" aria-label="<?= ucfirst($dir) ?>" class="remote-piece"
                    style="left:<?= $x ?>px;top:<?= $y ?>px;width:<?= $width * .85 ?>px;height:<?= $height * .85 ?>px">
              <i style="width:<?= $width ?>px;height:<?= $height ?>px;background:var(--img-cruceta) 0 -<?= $row ?>px"></i>
            </button>
          <?php endforeach ?>
        </div>
        <div class="remote-row remote-sticks">
          <button class="clay" data-control="L3">L3</button>
          <div class="remote-stick" data-stick="0" aria-label="Palanca izquierda" role="application"><i></i></div>
        </div>
      </div>
      <div id="remote-pad" data-remote="mouse" aria-label="Panel táctil">
        <svg viewBox="0 0 48 48" aria-hidden="true"><rect x="10" y="4" width="28" height="40" rx="14"/><path d="M24 12v7"/></svg>
        <strong>Panel táctil</strong><i hidden></i>
      </div>
      <div class="remote-keys" data-remote="teclado" hidden>
        <button class="clay" data-key="Esc">Esc</button>
        <button class="clay primary" data-key="↑" aria-label="Arriba">↑</button>
        <button class="clay" data-key="⌫" aria-label="Retroceso">⌫</button>
        <button class="clay primary" data-key="←" aria-label="Izquierda">←</button>
        <button class="clay primary" data-key="↓" aria-label="Abajo">↓</button>
        <button class="clay primary" data-key="→" aria-label="Derecha">→</button>
        <button class="clay" data-key="c" data-ctrl>Ctrl+C</button>
        <button class="clay" data-key="v" data-ctrl>Ctrl+V</button>
        <button class="clay" data-key="x" data-ctrl>Ctrl+X</button>
        <button class="clay primary" data-key="⊞" aria-label="Windows">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" stroke="none" d="M2 2h9v9H2zm11 0h9v9h-9zM2 13h9v9H2zm11 0h9v9h-9z"/></svg>
        </button>
        <button class="clay remote-blue" data-key="↵">Enter ↵</button>
        <button class="clay" data-key="Espacio">Espacio</button>
      </div>
      <div class="remote-row remote-audio" aria-label="Volumen">
        <?php foreach (['bajar'=>'Bajar volumen','subir'=>'Subir volumen','silencio'=>'Silenciar'] as $name=>$label): ?>
          <button class="clay" data-action="<?= $name ?>" title="<?= $label ?>" aria-label="<?= $label ?>"><i class="symbol <?= $name ?>"></i></button>
        <?php endforeach ?>
      </div>
    </div>
    <div id="remote-screen">
      <canvas aria-label="Pantalla principal del equipo" hidden></canvas>
      <div id="remote-zoom" aria-label="Zoom de la pantalla">
        <button type="button" class="clay" id="remote-zoom-out" aria-label="Alejar" title="Alejar" disabled>−</button>
        <button type="button" class="clay" id="remote-zoom-in" aria-label="Acercar" title="Acercar" disabled>+</button>
      </div>
      <div id="remote-wait">
        <svg viewBox="0 0 48 48" aria-hidden="true"><rect x="4" y="7" width="40" height="28" rx="5"/><path d="M16 42h16m-8-7v7"/></svg>
        <p role="status">Conectar AM Link</p>
      </div>
    </div>
    <div class="remote-side">
      <div class="remote-game" data-remote="mando" hidden>
        <div class="remote-row">
          <button class="clay remote-blue" data-control="R1">R1</button>
          <button class="clay remote-blue" data-control="R2">R2</button>
        </div>
        <div class="remote-diamond">
          <?php foreach ([
              ['Y','color',0,49,0], ['X','cielo',122,0,46],
              ['B','color',73,98,46], ['A','color',146,49,92]
          ] as [$letter,$sheet,$row,$x,$y]): ?>
            <button class="remote-piece" aria-label="<?= $letter ?>" data-control="<?= $letter ?>"
                    style="left:<?= $x ?>px;top:<?= $y ?>px">
              <i style="background:var(--img-<?= $sheet ?>) 0 -<?= $row ?>px"></i>
            </button>
          <?php endforeach ?>
        </div>
        <div class="remote-row remote-sticks">
          <div class="remote-stick" data-stick="1" aria-label="Palanca derecha" role="application"><i></i></div>
          <button class="clay" data-control="R3">R3</button>
        </div>
      </div>
      <div class="remote-row remote-start" data-remote="mando" hidden>
        <button class="clay" data-control="select">SELECT</button>
        <button class="clay" data-control="start">START</button>
      </div>
      <div class="remote-mouse" data-remote="mouse">
        <button class="clay primary" data-action="izquierdo">Izquierdo</button>
        <button class="clay remote-blue" data-action="derecho">Derecho</button>
        <div class="remote-row">
          <button class="clay" data-action="arriba" aria-label="Desplazar arriba"><i class="symbol arriba"></i></button>
          <button class="clay" data-action="abajo" aria-label="Desplazar abajo"><i class="symbol abajo"></i></button>
        </div>
      </div>
      <div class="remote-row remote-speed" data-remote="mouse">
        <button class="clay" aria-label="Disminuir sensibilidad">−</button>
        <strong>60 %</strong>
        <button class="clay" aria-label="Aumentar sensibilidad">+</button>
      </div>
      <textarea id="remote-text" data-remote="teclado" aria-label="Texto para el equipo" placeholder="Escribe aquí…" maxlength="2048" autocomplete="off" spellcheck="false" hidden></textarea>
      <button id="remote-send" class="clay primary" data-remote="teclado" hidden disabled>Enviar</button>
    </div>
  </div>
</section>
