<?php defined('WATITA_VIEW') || exit; ?>
<dialog id="feedComments" aria-labelledby="feedCommentsTitle">
  <header><strong id="feedCommentsTitle">Comentarios</strong><button id="closeComments" type="button" aria-label="Cerrar comentarios">×</button></header>
  <div id="commentList" aria-live="polite"></div>
  <p id="commentStatus" role="status" hidden></p>
  <div id="replyContext" hidden><span id="replyName"></span><button id="cancelReply" type="button" aria-label="Cancelar respuesta">×</button></div>
  <form id="commentForm">
    <span id="commentComposerAvatar" class="commentAvatar" aria-hidden="true"></span>
    <textarea id="commentText" maxlength="200" rows="2" placeholder="Añade un comentario" aria-label="Comentario" required></textarea>
    <button id="sendComment" type="submit">Enviar</button>
  </form>
  <button id="commentLogin" type="button" hidden>Inicia sesión para comentar</button>
</dialog>
