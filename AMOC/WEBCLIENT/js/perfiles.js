import { $ } from './pulsaciones.js';

const storageKey = 'amoc.mando.v1.' + new URL('.',location.href).pathname;
const directions = ['arriba','izquierda','abajo','derecha'];
export const controls = [
  ...directions.map(d => 'stick_l_' + d),...directions.map(d => 'stick_r_' + d),...directions,
  'A','B','X','Y','L1','L2','L3','R1','R2','R3','start','select'
];
const keys = ['W','A','S','D','I','J','K','L','Arriba','Izquierda','Abajo','Derecha',
              'Espacio','X','R','E','Q','Z','C','F','G','V','Enter','Esc'];
const base = 'Predeterminado';
function defaults(name = base) { return {name,zone:18,keys:[...keys]}; }
const options = [...keys,'Sin tecla'];
const valid = row => typeof row?.name === 'string' && row.name.trim() && row.name.length <= 32
  && Number.isInteger(row.zone) && row.zone >= 0 && row.zone <= 60
  && Array.isArray(row.keys) && row.keys.length === keys.length && row.keys.every(k => options.includes(k));

export function profiles(back) {
  const list = $('#profile'), zone = $('#zone'), message = $('#profile-message');
  let data = {active:0,rows:[defaults()]}, draft, current, warning = '';
  try {
    const raw = localStorage.getItem(storageKey);
    if (raw) {
      const saved = JSON.parse(raw);
      if (!saved.rows.every(valid) || saved.rows[0].name !== base || !Number.isInteger(saved.active)
          || !saved.rows[saved.active]) throw new Error();
      data = saved;
    }
  } catch { warning = 'No se pudieron leer los perfiles. Se usará el predeterminado.'; }
  function title() { $('#profile-button span').textContent = 'Perfiles · ' + data.rows[data.active].name; }
  title();
  const fields = controls.map((control,i) => {
    const label = document.createElement('label');
    const name = control.replace('stick_l_','Palanca I · ').replace('stick_r_','Palanca D · ');
    label.textContent = i >= 8 && i < 12 ? 'Cruz · ' + name : name.charAt(0).toUpperCase() + name.slice(1);
    const field = document.createElement('select');
    options.forEach(k => field.add(new Option(k,k)));
    field.onchange = () => { draft[current].keys[i] = field.value; };
    label.append(field);
    $('#mapping').append(label);
    return field;
  });
  function show(index) {
    current = index;
    list.replaceChildren(...draft.map((v,i) => new Option(v.name,String(i))));
    list.selectedIndex = index;
    $('#remove').disabled = !index;
    zone.value = draft[index].zone;
    $('#percent').value = zone.value + '%';
    fields.forEach((field,i) => { field.value = draft[index].keys[i]; });
    message.textContent = warning || 'Volver descarta los cambios sin guardar.';
  }
  list.onchange = () => show(list.selectedIndex);
  zone.oninput = () => {
    draft[current].zone = Number(zone.value);
    $('#percent').value = zone.value + '%';
  };
  $('#create').onclick = () => {
    const name = prompt('Nombre del nuevo perfil')?.trim();
    if (name === undefined) return;
    if (!name || name.length > 32 || draft.some(row => row.name.toLowerCase() === name.toLowerCase())) {
      message.textContent = 'Usa un nombre distinto de 1 a 32 caracteres.';
      return;
    }
    draft.push({...draft[current],name,keys:[...draft[current].keys]});
    show(draft.length-1);
  };
  $('#remove').onclick = () => {
    if (!current) return;
    draft.splice(current,1);
    show(0);
    message.textContent = 'Perfil quitado. Guarda para confirmar.';
  };
  $('#reset').onclick = () => { draft[current] = defaults(draft[current].name); show(current); };
  $('#save').onclick = () => {
    const next = {active:current,rows:draft};
    try { localStorage.setItem(storageKey,JSON.stringify(next)); }
    catch { message.textContent = 'Habilita el almacenamiento del navegador para guardar.'; return; }
    data = next;
    warning = '';
    title();
    back();
  };
  return {
    edit() { draft = data.rows.map(row => ({...row,keys:[...row.keys]})); show(data.active); },
    zone() { return data.rows[data.active].zone; },
    bit(control) {
      const index = keys.indexOf(data.rows[data.active].keys[controls.indexOf(control)]);
      return index < 0 ? 0 : 1 << index;
    }
  };
}
