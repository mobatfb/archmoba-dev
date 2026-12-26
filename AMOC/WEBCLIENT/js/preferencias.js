// Aplicar el tema antes del primer dibujo, sin esperar la consulta de AM Link.
(() => {
  const scope = new URL('.',location.href).pathname;
  const key = name => 'amoc.' + name + '.' + scope;
  function read(name) {
    try { return localStorage.getItem(key(name)) === '1'; } catch { return false; }
  }
  function save(name,value) {
    try { localStorage.setItem(key(name),value ? '1' : '0'); } catch {}
  }
  function theme(dark) {
    document.documentElement.classList.toggle('dark',dark);
    document.querySelector('meta[name="theme-color"]').content = dark ? '#14192e' : '#e4e9ff';
  }
  let dark = read('oscuro');
  theme(dark);

  document.addEventListener('DOMContentLoaded',() => {
    const appearance = document.getElementById('dark-mode');
    const vibration = document.getElementById('haptics');
    const supported = typeof navigator.vibrate === 'function';
    let enabled = supported && read('vibracion');
    const pressed = (button,state) => button.setAttribute('aria-pressed',String(state));
    pressed(appearance,dark);
    appearance.addEventListener('click',() => {
      dark = !dark;
      theme(dark);
      pressed(appearance,dark);
      save('oscuro',dark);
    });
    function unavailable() {
      enabled = false;
      vibration.disabled = true;
      pressed(vibration,false);
      vibration.querySelector('small').textContent = 'Vibración no disponible en este navegador.';
    }
    function pulse() {
      if (!enabled || document.hidden || navigator.userActivation?.hasBeenActive === false) return;
      try { if (!navigator.vibrate(20)) unavailable(); }
      catch { unavailable(); }
    }
    if (!supported) { unavailable(); return; }
    pressed(vibration,enabled);
    vibration.addEventListener('click',() => {
      enabled = !enabled;
      if (enabled) pulse();
      pressed(vibration,enabled);
      save('vibracion',enabled);
    });
    document.addEventListener('amoc:tap',pulse);
    // Las teclas y el mando pueden capturar el puntero y cancelar el clic.
    document.addEventListener('pointerdown',e => {
      if (e.button === 0 && e.target.closest('.board button:enabled')) pulse();
    },{capture:true,passive:true});
    // Esperar al clic en la lista desplazable para no vibrar al deslizar.
    document.addEventListener('click',e => {
      const button = e.target.closest('button:enabled,a[download]');
      if (!button || button === vibration || (e.detail && button.closest('.board'))) return;
      pulse();
    },true);
  });
})();
