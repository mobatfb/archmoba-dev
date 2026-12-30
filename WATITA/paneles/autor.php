<?php defined('WATITA_VIEW') || exit; ?>
<dialog id="authorProfile" aria-labelledby="authorName">
  <header><button type="button" id="closeAuthorProfile" aria-label="Volver"><svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m11 5-7 7 7 7M4 12h16"/></svg></button><strong>Perfil</strong></header>
  <div class="authorIdentity"><div id="authorAvatar"></div><div><h2 id="authorName"></h2><span id="authorHandle"></span><p id="authorSocialStats"></p><span id="authorCount"></span></div></div>
  <div class="authorSocialActions"><button id="authorFollow" type="button" hidden>Seguir</button><button id="authorBlock" type="button" hidden>Bloquear</button></div><h3>Videos</h3><div id="authorVideos"></div>
</dialog>
