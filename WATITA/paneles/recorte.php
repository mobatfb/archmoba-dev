<?php defined('WATITA_VIEW') || exit; ?>
<input type="file" accept="video/*" id="localVideo" hidden>
<section id="trimPanel" aria-label="Editor de video" hidden>
  <header><button id="trimClose" aria-label="Cerrar editor">×</button><strong>Recortar video</strong><button id="trimChange">Cambiar</button></header>
  <div class="trimStage"><video id="trimVideo" poster="data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7" playsinline preload="auto" disablepictureinpicture></video>
    <div id="trimStatus" role="status" hidden></div>
  </div>
  <div id="trimTools">
    <div class="trimTimes"><output id="trimFrom"></output><b id="trimLength"></b><output id="trimTo"></output></div>
    <div id="trimTrack"><div id="trimRegion"></div><i id="trimCursor"></i></div>
    <div class="trimRow"><label for="trimStart">Inicio</label><button data-delta="-1" aria-label="Retroceder una décima">−</button>
      <input id="trimStart" type="range" min="0" step="1" value="0"><button data-delta="1" aria-label="Avanzar una décima">+</button>
    </div>
    <div class="trimRow"><label for="trimDuration">Duración</label><span>5 s</span><input id="trimDuration" type="range" min="50" max="100" value="50" step="1"><span>10 s</span></div>
    <div class="trimActions"><button id="trimPlay">Ver recorte</button><button id="trimApply">Usar recorte</button></div>
  </div>
</section>
