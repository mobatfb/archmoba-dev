// Contadores compartidos por el inicio, el visor y las miniaturas.
function setupViews(initial, token) {
  const counts = new Map(Object.entries(initial || {}));
  const count = clip => Number(counts.get(clip)) || 0;
  function bind(label, clip) {
    if (!label || !clip) return;
    label.dataset.viewClip = clip;
    label.textContent = count(clip).toLocaleString('es-EC');
    label.setAttribute('aria-label', count(clip) + ' visualizaciones');
    label.title = count(clip) + ' visualizaciones';
  }
  function render(clip) {
    for (const label of document.querySelectorAll('[data-view-clip]'))
      if (label.dataset.viewClip === clip) bind(label, clip);
  }
  function record(clip) {
    if (!clip) return;
    counts.set(clip, count(clip) + 1);
    render(clip);
    const body = new FormData();
    body.append('action', 'view');
    body.append('clip', clip);
    fetch('index.php', {method:'POST', credentials:'same-origin', keepalive:true,
      headers:{'X-Watita-Token':token,'Accept':'application/json'}, body})
      .then(response => response.ok ? response.json() : null)
      .then(result => {
        if (Number.isSafeInteger(result?.count)) {
          counts.set(clip, Math.max(count(clip), result.count));
          render(clip);
        }
      }).catch(() => {});
  }
  return {bind, record};
}
