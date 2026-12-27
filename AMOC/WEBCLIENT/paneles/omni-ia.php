<?php if (!defined('AMOC_WEB')) { http_response_code(404); exit; } ?>
<section id="omni-ia" class="panel" aria-labelledby="ia-title" hidden>
  <header>
    <button class="square" data-go="inicio" aria-label="Volver al inicio"><svg aria-hidden="true" viewBox="0 0 24 24"><path d="M20 12H4m7-7-7 7 7 7"/></svg></button>
    <h1 id="ia-title" tabindex="-1">Omni IA</h1>
    <div class="ia-state"><i></i>Modo de prueba</div>
    <button class="square" id="ia-new" aria-label="Nuevo chat" title="Nuevo chat"><svg aria-hidden="true" viewBox="0 0 24 24"><path d="M12 5v14M5 12h14"/></svg></button>
    <button class="square" id="ia-menu" aria-label="Conversaciones" aria-haspopup="dialog" aria-controls="ia-drawer" aria-expanded="false"><svg aria-hidden="true" viewBox="0 0 24 24"><path d="M4 6h16M4 12h16M4 18h16"/></svg></button>
  </header>
  <div class="ia-surface">
    <div id="ia-chat" tabindex="0" aria-label="Chat">
      <div class="welcome">
        <div class="robot" aria-hidden="true">
          <div class="ear"></div><div class="ear right"></div>
          <div class="head"><div class="face"><div class="eye"></div><div class="eye"></div><div class="smile"></div></div></div><div class="spark">✦</div>
        </div>
        <h2>Hola, soy <span>Omni IA</span></h2>
        <p>¿Qué quieres hacer hoy?</p>
        <div class="suggestions">
          <button data-prompt="Crea un gamepad para mi celular."><svg aria-hidden="true" viewBox="0 0 24 24"><path d="M7 6h10q3 0 4 5l1 6q0 4-4 1l-3-3H9l-3 3q-4 3-4-1l1-6q1-5 4-5Z"/><path d="M6 11h4m-2-2v4m8-2h.1m2-2h.1"/></svg>Crear mando</button>
          <button data-prompt="Ayúdame a escribir un mensaje."><svg aria-hidden="true" viewBox="0 0 24 24"><path d="m4 16 12-12 4 4L8 20H4Zm9-9 4 4"/></svg>Redactar</button>
          <button data-prompt="Explícame qué puedes hacer."><svg aria-hidden="true" viewBox="0 0 24 24"><path d="M8 17c0-4-3-4-3-9a7 7 0 0 1 14 0c0 5-3 5-3 9ZM9 21h6"/></svg>Explorar</button>
        </div>
      </div>
      <div id="ia-messages" role="log" aria-label="Mensajes" aria-live="polite"></div>
    </div>
    <div id="ia-attachment" hidden>
      <span></span><button aria-label="Quitar adjunto">×</button>
    </div>
    <form id="ia-composer" autocomplete="off">
      <button type="button" class="square" id="ia-attach" aria-label="Seleccionar archivo local" title="Adjuntar archivo de prueba"><svg aria-hidden="true" viewBox="0 0 24 24"><path d="m20 12-8 8A6 6 0 0 1 4 12L14 2a4 4 0 0 1 6 6L10 18a2 2 0 0 1-3-3l9-9"/></svg></button>
      <input type="file" id="ia-file" hidden>
      <textarea id="ia-input" aria-label="Mensaje" placeholder="Escribe a Omni IA..." maxlength="8000" rows="1"></textarea>
      <button type="button" class="square" id="ia-mic" aria-label="Probar dictado simulado" title="Probar dictado simulado"><svg aria-hidden="true" viewBox="0 0 24 24"><rect x="9" y="2" width="6" height="13" rx="3"/><path d="M5 10v2a7 7 0 0 0 14 0v-2M12 19v3"/></svg></button>
      <button type="submit" class="square purple" id="ia-send" aria-label="Enviar"><svg aria-hidden="true" viewBox="0 0 24 24"><path d="M3 3 22 12 3 21l4-9Zm4 9h15"/></svg></button>
      <button type="button" class="square purple" id="ia-stop" aria-label="Detener respuesta" hidden><svg viewBox="0 0 24 24" aria-hidden="true"><rect x="6" y="6" width="12" height="12" rx="2" fill="currentColor"/></svg></button>
    </form>
    <div id="ia-toast" role="status" hidden></div>
  </div>
  <footer><b>✦ Qwen · Vista de prueba</b><span>Sin conexión a la IA</span></footer>
  <dialog id="ia-drawer" aria-labelledby="ia-heading">
    <div class="ia-sidebar">
      <h2 id="ia-heading">Omni IA <button id="ia-close" class="square" aria-label="Cerrar menú" autofocus>×</button></h2>
      <button class="purple" id="ia-fresh">＋ Nueva conversación</button>
      <h3>Conversaciones</h3>
      <div id="ia-history"></div>
      <p>Las respuestas y el dictado son simulados. Solo se usa el nombre de los adjuntos. Los chats se borran al recargar o cerrar sesión.</p>
    </div>
  </dialog>
  <template id="ia-pad">
    <div class="pad" role="group" aria-label="Mando de prueba">
      <div class="cross"><button aria-label="Arriba">↑</button><button aria-label="Izquierda">←</button><button aria-label="Derecha">→</button><button aria-label="Abajo">↓</button></div>
      <div class="cross actions"><button style="--c:#edb333">Y</button><button style="--c:#418df5">X</button><button style="--c:#ef5979">B</button><button style="--c:#27bb9a">A</button></div>
    </div>
    <div class="readout" role="status">Pulsa cualquier botón</div>
  </template>
</section>
