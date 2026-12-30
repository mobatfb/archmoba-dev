<?php defined('WATITA_VIEW') || exit; ?>
<dialog id="profile" aria-labelledby="profileTitle">
  <header><span>WATITA <small>DEMO</small></span><button id="closeProfile" aria-label="Cerrar"><span>×</span><svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m11 5-7 7 7 7M4 12h16"/></svg></button>
    <strong id="profileHeading">Mi perfil</strong><button id="logout" title="Cerrar sesión" aria-label="Cerrar sesión"><svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M10 4H4v16h6M9 12h12m-5-5 5 5-5 5"/></svg></button></header>
  <h1 id="profileTitle" tabindex="-1"></h1>
  <section id="signIn" hidden>
    <img src="assets/watita.webp" alt="" width="90" height="90">
    <p id="loginReason"></p>
    <form id="otpEmailForm">
      <label for="otpEmail">Correo electrónico</label>
      <input id="otpEmail" type="email" autocomplete="email" placeholder="tu@correo.com" maxlength="254" required>
      <button type="submit" id="otpSend">Generar código</button>
    </form>
    <form id="otpCodeForm" hidden>
      <span id="otpAddress"></span>
      <div id="otpDemoCode" aria-live="polite"></div>
      <small>Código de demostración</small>
      <label for="otpCode">Código de 6 dígitos</label>
      <input id="otpCode" type="text" autocomplete="one-time-code" inputmode="numeric" pattern="[0-9]{6}" maxlength="6" placeholder="000000" required>
      <small id="otpRemaining"></small>
      <button type="submit" id="otpVerify">Ingresar</button>
      <button type="button" id="otpResend">Nuevo código</button>
      <button type="button" id="otpChangeEmail">Cambiar correo</button>
    </form>
    <p id="otpStatus" role="status" hidden></p>
    <p class="sub">Modo demo: el código se muestra aquí, no se envía por correo.</p>
  </section>
  <section id="myProfile" hidden>
    <div class="identity">
      <div class="details"><button id="profileName" title="Editar perfil"><span></span><svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 20h9M16.5 3.5a2.1 2.1 0 0 1 3 3L8 18l-4 1 1-4z"/></svg></button><span id="handle"></span>
        <div class="profileStats">
          <button id="following"><b></b>Siguiendo</button>
          <button id="followers"><b></b>Seguidores</button>
          <div><b id="postLikes">0</b>Me gusta</div>
        </div>
      </div>
      <button id="profilePhoto" aria-label="Cambiar foto de perfil"><b class="avatar"></b><span>+</span></button>
      <input id="selectPhoto" type="file" accept="image/jpeg,image/webp,image/png" hidden>
    </div>
    <button id="blockedPeople" type="button">Usuarios bloqueados</button>
    <nav aria-label="Mi perfil">
      <button><svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M4 4h16v16H4zM4 9h16M4 15h16M9 4v16M15 4v16"/></svg>Mis videos</button>
      <button><svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M6 4a1 1 0 0 1 1-1h10a1 1 0 0 1 1 1v17l-6-4-6 4z"/></svg>Favoritos</button>
      <button><svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M5 10a7 7 0 0 1 14 0c0 4 2 5 2 7H3c0-2 2-3 2-7M9 20q3 3 6 0"/></svg>Actividad</button>
    </nav>
    <div id="profileItems"></div>
    <dialog id="profileSheet" aria-labelledby="sheetTitle">
      <button id="dismissSheet" aria-label="Cerrar">×</button><h2 id="sheetTitle"></h2>
      <form id="editForm" hidden>
        <button id="changeProfilePhoto" type="button"><span class="editAvatar"></span><span>Cambiar foto</span></button>
        <label>Nombre<input id="displayName" maxlength="30" required></label>
        <label>Nombre de usuario<input id="userName" maxlength="30" pattern="[A-Za-z0-9._]+" required autocomplete="off"></label>
        <small>Letras, números, puntos y guiones bajos.</small><button>Guardar</button>
      </form>
      <dialog id="photoCropDialog" aria-labelledby="photoCropTitle">
        <h2 id="photoCropTitle">Ajustar foto</h2>
        <p>Arrastra la imagen y ajusta el zoom.</p>
        <div id="photoCropFrame"><canvas id="photoCropCanvas" width="240" height="240" aria-label="Vista previa de la foto"></canvas></div>
        <label for="photoCropZoom">Zoom</label>
        <input id="photoCropZoom" type="range" min="1" max="4" step="0.01" value="1">
        <div class="cropActions"><button type="button" id="photoCropCancel">Cancelar</button><button type="button" id="photoCropApply">Usar foto</button></div>
      </dialog>
      <small id="photoError" role="status" hidden></small>
      <div id="contactList" hidden></div>
      <button id="findPeople">Buscar personas</button>
    </dialog>
  </section>
  <small id="storageWarning" hidden>Sin almacenamiento disponible. Este perfil solo durará hasta que recargues.</small>
</dialog>
