<?php
declare(strict_types=1);

function orientationButton(): void
{
    ?>
    <button class="clay orientation" type="button" title="Cambiar orientación" aria-label="Cambiar orientación">
      <svg width="24" height="24" viewBox="0 0 24 24" aria-hidden="true"><rect x="7" y="4" width="10" height="16" rx="2" transform="rotate(-40 12 12)"/><path d="M14 2a9 9 0 0 1 8 8l-3-2m-9 14a9 9 0 0 1-8-8l3 2"/></svg>
    </button>
    <?php
}

function headPanel(string $title, string $back = 'inicio', bool $status = true, bool $orientation = false): void
{
    ?>
    <header class="bar">
      <button class="back lift" data-go="<?= $back ?>" aria-label="Volver" title="Volver"><i class="symbol volver"></i></button>
      <h1 tabindex="-1"><?= htmlspecialchars($title) ?></h1>
      <?php if ($status): ?>
        <button class="status" data-connect title="Conexión de AM Link">Conectar AM Link</button>
      <?php endif ?>
      <?php if ($orientation) orientationButton(); ?>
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
