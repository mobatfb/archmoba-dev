<?php defined('WATITA_VIEW') || exit; ?>
<dialog id="searchView" aria-label="Buscar videos">
  <header>
    <button id="closeSearch" type="button" aria-label="Volver"><svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m11 5-7 7 7 7M4 12h16"/></svg></button>
    <form id="searchForm" role="search">
      <svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" aria-hidden="true"><circle cx="10.5" cy="10.5" r="6.5"/><path d="m16 16 4.5 4.5"/></svg>
      <input id="searchInput" type="search" autocomplete="off" maxlength="100" placeholder="Buscar videos, usuarios o #hashtags" aria-label="Buscar videos o hashtags">
      <button id="clearSearch" type="button" aria-label="Limpiar búsqueda" hidden>×</button>
    </form>
  </header>
  <div id="searchTags" aria-label="Hashtags relacionados" hidden></div>
  <div id="searchPeople" aria-label="Usuarios encontrados" hidden></div>
  <div id="searchGrid" aria-live="polite"></div>
  <button id="searchMore" type="button" hidden>Ver más</button>
</dialog>
