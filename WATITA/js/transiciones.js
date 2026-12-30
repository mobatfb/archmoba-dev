// Transiciones cortas de navegación: el fotograma anterior evita fundidos a negro.
function watitaSlide() {
  let running = null;
  function cancel() {
    if (!running) return;
    const state = running;
    running = null;
    state.animations.forEach(animation => animation.cancel());
    state.still.hidden = true;
  }
  function start(video, still, direction, centered = false) {
    cancel();
    if (!direction || still.hidden || !video.animate || matchMedia('(prefers-reduced-motion: reduce)').matches) {
      still.hidden = true;
      return;
    }
    const offset = direction === 'left' ? 100 : -100;
    const transform = x => centered ? 'translate(' + x + '%, -50%)' : 'translateX(' + x + '%)';
    const options = {duration:180,easing:'cubic-bezier(.2,.75,.3,1)',fill:'forwards'};
    const animations = [];
    try {
      animations.push(video.animate([{transform:transform(offset)},{transform:transform(0)}],options));
      animations.push(still.animate([{transform:transform(0)},{transform:transform(-offset)}],options));
      const state = running = {animations,still};
      animations[0].finished.then(() => { if (running === state) cancel(); }, () => {});
    } catch {
      animations.forEach(animation => animation.cancel());
      still.hidden = true;
    }
  }
  return {start,cancel,active:() => !!running};
}
