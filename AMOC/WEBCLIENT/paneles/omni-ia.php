<?php if (!defined('AMOC_WEB')) { http_response_code(404); exit; } ?>
<section id="omni-ia" class="panel" aria-labelledby="ia-title" hidden>
  <header>
    <button class="square" data-go="inicio" aria-label="Volver al inicio"><svg aria-hidden="true" viewBox="0 0 24 24"><path d="M20 12H4m7-7-7 7 7 7"/></svg></button>
    <h1 id="ia-title" tabindex="-1">Omni IA</h1>
    <button type="button" class="ia-state" id="ia-state" data-connect aria-live="polite"><i></i><span>Conectando…</span></button>
    <button class="square" id="ia-new" aria-label="Nuevo chat" title="Nuevo chat"><svg aria-hidden="true" viewBox="0 0 24 24"><path d="M12 5v14M5 12h14"/></svg></button>
    <button class="square" id="ia-menu" aria-label="Mis conversaciones" title="Mis conversaciones" aria-haspopup="dialog" aria-controls="ia-drawer" aria-expanded="false"><svg aria-hidden="true" viewBox="0 0 24 24"><path d="M4 6h16M4 12h16M4 18h16"/></svg></button>
  </header>
  <div class="ia-surface">
    <div id="ia-chat" tabindex="0" aria-label="Chat">
      <div class="welcome">
        <div class="robot" aria-hidden="true">
          <div class="ear"></div><div class="ear right"></div>
          <div class="head"><div class="face"><div class="eye"></div><div class="eye"></div><div class="smile"></div></div></div><div class="spark">✦</div>
        </div>
        <h2>Hola, soy <span>Omni IA</span></h2>
        <p>Escribe un mensaje o abre tus conversaciones desde el menú.</p>
        <div class="suggestions" id="ia-suggestions" aria-label="Sugerencias de Omni IA"></div>
      </div>
      <button type="button" id="ia-previous" hidden>Ver mensajes anteriores</button>
      <div id="ia-messages" role="log" aria-label="Mensajes" aria-live="polite"></div>
    </div>
    <div id="ia-alert" role="status" hidden></div>
    <form id="ia-composer" autocomplete="off" method="post">
      <textarea id="ia-input" aria-label="Mensaje" placeholder="Escribe a Omni IA…" maxlength="4000" rows="1" autocomplete="off" spellcheck="false" autocorrect="off" autocapitalize="off" data-lpignore="true" data-1p-ignore="true" disabled></textarea>
      <button type="submit" class="square purple" id="ia-send" aria-label="Enviar"><svg aria-hidden="true" viewBox="0 0 24 24"><path d="M3 3 22 12 3 21l4-9Zm4 9h15"/></svg></button>
      <button type="button" class="square purple" id="ia-stop" aria-label="Detener respuesta" hidden><svg viewBox="0 0 24 24" aria-hidden="true"><rect x="6" y="6" width="12" height="12" rx="2" fill="currentColor"/></svg></button>
      <button type="button" class="square purple" id="ia-skip" aria-label="Mostrar la respuesta completa" hidden>Ver todo</button>
    </form>
    <div id="ia-toast" role="status" hidden></div>
  </div>
  <footer>
    <button type="button" id="ia-model" aria-haspopup="dialog" aria-controls="ia-models" disabled>
      <span aria-hidden="true">✦</span><b id="ia-model-name">Modelo</b>
      <svg aria-hidden="true" viewBox="0 0 24 24"><path d="m6 9 6 6 6-6"/></svg>
    </button>
    <span id="ia-memory-status">Historial en la PC</span>
  </footer>
  <dialog id="ia-models" aria-labelledby="ia-model-title">
    <div class="ia-model-head">
      <h2 id="ia-model-title">Elegir modelo</h2>
      <button type="button" class="square" id="ia-model-refresh" title="Actualizar lista" aria-label="Actualizar lista">
        <svg aria-hidden="true" viewBox="0 0 24 24"><path d="M20 10a8 8 0 1 0-1 6M20 4v6h-6"/></svg>
      </button>
      <button type="button" class="square" id="ia-model-close" aria-label="Cerrar" autofocus>×</button>
    </div>
    <p>Ollama en tu PC · Se recordará tu elección.</p>
    <div id="ia-model-list"></div>
    <p id="ia-model-feedback" role="status" hidden></p>
  </dialog>
  <dialog id="ia-drawer" aria-labelledby="ia-heading">
    <div class="ia-sidebar">
      <h2 id="ia-heading">Omni IA <button id="ia-close" class="square" aria-label="Cerrar menú" autofocus>×</button></h2>
      <button class="purple" id="ia-fresh">＋ Nueva conversación</button>
      <div class="ia-memory">
        <button id="ia-memory" type="button" role="switch" aria-checked="false" aria-describedby="ia-memory-help">Memoria entre chats<i aria-hidden="true"></i></button>
        <p id="ia-memory-help">Usa mensajes tuyos de otros chats de esta cuenta para personalizar las respuestas. Se guarda solo en la PC.</p>
        <button id="ia-forget" type="button">Olvidar lo anterior</button>
      </div>
      <h3>Mis conversaciones</h3>
      <div id="ia-history"></div>
      <p>Tus chats se guardan por cuenta en la PC anfitriona. Puedes retomarlos desde otro dispositivo conectado a la misma PC. Los borradores se descartan al salir.</p>
    </div>
  </dialog>
</section>
