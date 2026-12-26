import { $, command, releaseKeys, press } from './pulsaciones.js';

const letters = 'abcdefghijklmnopqrstuvwxyzñáéíóúü';
export const alphabet = [...(letters + letters.toUpperCase() + '0123456789@#€%&*+-=/¿?¡!()[]{}:,.'),
  'Esc','⌫','Espacio','↵','←','↑','↓','→','⊞'];
const layouts = {
  ABC:['qwertyuiop','asdfghjklñ','⇧zxcvbnm⌫'],
  '#+=':['@#€%&*+-=/','áéíóúü¿?¡!','⇧()[]{}:⌫'],
  '123':['789÷','456×','123−','0.⌫+']
};
const top = ['Esc','bajar','subir','silencio','ABC','#+=','123'];
const bottom = ['Ctrl','⊞','Alt',',','Espacio','.','←','↑','↓','→','↵'];
const audio = {bajar:'Bajar volumen',subir:'Subir volumen',silencio:'Silenciar'};
const icons = {'⊞':'windows','↵':'enter','⌫':'delete','⇧':'shift','←':'arrow','→':'arrow','↑':'arrow','↓':'arrow'};
const names = {'⊞':'Windows','↵':'Enter','⌫':'Retroceso','⇧':'Mayúsculas','←':'Izquierda','→':'Derecha','↑':'Arriba','↓':'Abajo'};
const repeatable = ['⌫','Espacio','←','↑','↓','→','bajar','subir'];
const modifiers = {Ctrl:1,Alt:2};
const same = (count,width) => Array(count).fill(width);

export function keyboard(send) {
  let layout = 'ABC', upper = false, mods = 0, portrait = false;
  const keys = $('#keys'), template = $('#keycap');
  const label = k => k === 'ABC' && layout === k && upper ? 'abc' : upper && k.length === 1 ? k.toUpperCase() : k;

  function activate(key) {
    if (Object.hasOwn(layouts,key)) {
      if (key === 'ABC' && layout === key) upper = !upper;
      layout = key;
    } else if (key === '⇧') upper = !upper;
    else if (modifiers[key]) mods ^= modifiers[key];
    else {
      const name = ({'×':'*','÷':'/','−':'-'})[key] || label(key);
      const index = alphabet.indexOf(name);
      if (!audio[key] && index === -1) return false;
      const ok = send(audio[key] ? command(key) : Uint8Array.of(0x19,mods,index));
      if (!mods) return ok;
      mods = 0;
    }
    render();
  }

  function row(list,widths,fixed) {
    const row = document.createElement('div');
    row.className = 'key-row';
    Array.from(list).forEach((k,i) => {
      const slot = document.createElement('div');
      slot.className = 'slot';
      slot.style.width = widths[i] + 'px';
      const btn = template.content.firstElementChild.cloneNode(true);
      const width = fixed || widths[i] - (portrait ? 5 : 8);
      btn.style.width = width + 'px';
      btn.style.setProperty('--edge',Math.min(22, Math.floor(width/2)) + 'px');
      const blue = k === '↵' || (k === '⇧' && upper) || (mods & modifiers[k]) || (layout === '123' && ['÷','×','−','+'].includes(k));
      const violet = k === layout || ['⇧','⌫','⊞'].includes(k);
      if (k.length > 1) btn.classList.add('function');
      if (blue || violet || k === 'silencio') btn.classList.add(blue ? 'blue' : violet ? 'violet' : 'pink');
      if (modifiers[k] || k === '⇧' || Object.hasOwn(layouts,k)) btn.setAttribute('aria-pressed',String(!!(blue || k === layout)));
      const face = btn.querySelector('.cap span');
      if (audio[k]) face.className = 'symbol ' + k;
      else if (icons[k]) {
        const svg = document.createElementNS('http://www.w3.org/2000/svg','svg');
        const use = document.createElementNS(svg.namespaceURI,'use');
        use.setAttribute('href','#' + icons[k]);
        svg.append(use);
        svg.style.transform = 'rotate(' + ({'↑':-90,'←':180,'↓':90}[k] || 0) + 'deg)';
        face.append(svg);
      } else face.textContent = label(k);
      btn.setAttribute('aria-label',audio[k] || names[k] || label(k));
      const repeat = !mods && repeatable.includes(k) ? (audio[k] ? 145 : 85) : 0;
      press(btn,() => activate(k),repeat);
      slot.append(btn);
      row.append(slot);
    });
    keys.append(row);
  }

  function render() {
    releaseKeys();
    keys.replaceChildren();
    keys.classList.toggle('numeric',layout === '123');
    if (portrait) {
      row(top.slice(0,4),same(4,110),88);
      row(top.slice(4),same(3,146),131);
    } else row(top,[105,106,106,106,106,106,105],88);
    const rows = layouts[layout];
    if (layout === '123') {
      for (const line of rows) row(line,same(4,106),88);
      return;
    }
    for (const line of rows.slice(0,2)) row(line,same(10,portrait ? 44 : 74));
    const step = portrait ? 44 : 74;
    row(rows[2],[step*1.5,...same(7,step),step*1.5]);
    if (portrait) {
      row(bottom.slice(0,6),[68,62,62,53,142,53]);
      row(bottom.slice(6),[72,72,72,72,152]);
    } else row(bottom,[61,61,61,46,150,46,54,54,54,54,99]);
  }

  return {
    resize(vertical) { if (!keys.childElementCount || vertical !== portrait) { portrait = vertical; render(); } },
    reset() { if (mods) { mods = 0; render(); } }
  };
}
