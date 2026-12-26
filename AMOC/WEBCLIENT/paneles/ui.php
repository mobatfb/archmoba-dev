<?php
declare(strict_types=1);

function headPanel(string $title, string $back = 'inicio', bool $status = true): void
{
    ?>
    <header class="bar">
      <button class="back lift" data-go="<?= $back ?>" aria-label="Volver" title="Volver"><i class="symbol volver"></i></button>
      <h1 tabindex="-1"><?= htmlspecialchars($title) ?></h1>
      <?php if ($status): ?>
        <button class="status" data-connect title="Conexión de AM Link">Conectar AM Link</button>
      <?php endif ?>
    </header>
    <?php
}

function padButton(string $key, int $x, int $y): void
{
    $names = ['silencio'=>'Silenciar','subir'=>'Subir volumen','bajar'=>'Bajar volumen',
              'arriba'=>'Desplazar arriba','abajo'=>'Desplazar abajo','izquierdo'=>'Izquierdo','derecho'=>'Derecho'];
    $click = in_array($key, ['izquierdo','derecho'], true);
    ?>
    <button class="pad-key lift <?= $key ?>" data-action="<?= $key ?>" style="left:<?= $x ?>px;top:<?= $y ?>px"
            aria-label="<?= $names[$key] ?>" title="<?= $names[$key] ?>">
      <?php if ($click): ?><span><?= $names[$key] ?></span>
      <?php else: ?><i class="symbol <?= $key ?>"></i><?php endif ?>
    </button>
    <?php
}

function fullscreenButton(bool $menu = false): void
{
    ?>
  <button type="button" data-fullscreen aria-pressed="false" class="<?= $menu ? 'screen lift' : 'clay small' ?>" title="Pantalla completa (F11)" aria-label="Pantalla completa">
    <svg viewBox="0 0 28 28" width="28" height="28" aria-hidden="true">
      <path d="M5 11V5h6M17 5h6v6M5 17v6h6M17 23h6v-6"/>
    </svg>
  </button>
    <?php
}
