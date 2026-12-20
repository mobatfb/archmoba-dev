// Solo atiende los clics de los avisos creados por esta instalación de WATITA.
self.addEventListener('notificationclick', event => {
  const { data, tag } = event.notification;
  event.notification.close();
  const social = tag === 'watita-actividad' && data?.cuenta;
  if (!social && (tag !== 'watita-toma' || !data?.id || data.vence <= Date.now())) return;
  event.waitUntil((async () => {
    const base = new URL('../', self.location.href);
    const ventanas = await self.clients.matchAll({ type: 'window', includeUncontrolled: true });
    for (const ventana of ventanas) {
      const url = new URL(ventana.url);
      if (url.origin !== base.origin ||
          ![base.pathname, base.pathname + 'index.php'].includes(url.pathname)) continue;
      await ventana.focus();
      ventana.postMessage(social ? {type: 'actividad-watita', cuenta: data.cuenta}
        : {type: 'aviso-watita', id: data.id});
      return;
    }
    if (social) base.hash = 'actividad-' + data.cuenta;
    await self.clients.openWindow(base.href);
  })());
});
