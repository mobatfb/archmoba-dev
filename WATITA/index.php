<?php
declare(strict_types=1);
define('OMNICAM_INDEX',true);
require __DIR__.'/guardador.php';
header('Cache-Control: private, no-store');
header('X-Content-Type-Options: nosniff');
header('Referrer-Policy: no-referrer');
header('X-Robots-Tag: noindex, nofollow, noarchive');
header("Content-Security-Policy: default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; media-src 'self'; frame-ancestors 'none'; base-uri 'none'");
?>
<!doctype html>
<html lang="es"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>OmniCam</title><meta name="robots" content="noindex,nofollow,noarchive">
<style>
*{box-sizing:border-box}body{margin:0;background:#101923;color:#eaf0f7;font:15px system-ui,sans-serif}main{max-width:1100px;padding:24px;margin:auto}header{display:flex;align-items:center;justify-content:space-between;gap:12px;margin-bottom:24px}h1{margin:0;font-size:26px;letter-spacing:-1px}h2{font-size:18px;margin:0 0 12px}small,.muted{color:#a0afbf}.panel{background:#192633;border:1px solid #304050;border-radius:18px;padding:18px;margin-bottom:20px}.player{background:#080d13;overflow:hidden;border-radius:12px;aspect-ratio:16/9;display:grid;place-items:center}video{width:100%;height:100%;object-fit:contain}.line{display:flex;align-items:center;gap:10px;flex-wrap:wrap;margin:14px 0}.status{display:flex;gap:8px;align-items:center;font-weight:600}.dot{width:10px;height:10px;border-radius:50%;background:#8291a0}.dot.live{background:#ff5262;box-shadow:0 0 10px #ff5262}.dot.ready{background:#74d6a1}button,select,a.btn{background:#25394a;border:1px solid #40576a;border-radius:9px;color:#eaf0f7;padding:9px 13px;font:inherit;cursor:pointer;text-decoration:none}button:hover,a.btn:hover{background:#34516a}.primary{background:#2367bc;border-color:#3d87dc}.row{display:flex;gap:10px;align-items:center;padding:12px 0;border-bottom:1px solid #304050}.row .name{flex:1}.history{max-height:480px;overflow:auto}.grid{display:grid;grid-template-columns:repeat(3,1fr);gap:10px}.metric{background:#111e2a;border-radius:10px;padding:11px}.metric strong{display:block;margin-top:6px;font-size:18px}#notice{min-height:20px} @media(max-width:600px){main{padding:12px}.grid{grid-template-columns:1fr 1fr}.row{flex-wrap:wrap}.panel{padding:12px}}
</style></head><body><main>
<header><h1>OmniCam</h1><div class="status"><span class="dot" id="dot"></span><span id="status">Conectando…</span></div></header>
<section class="panel"><h2 id="mode">Vista en directo</h2><div class="player"><video id="video" playsinline controls muted preload="auto"></video></div>
<div class="line"><button id="live" class="primary">Ver en directo</button><button id="audio">Activar audio</button><label for="quality">Calidad</label><select id="quality" disabled><option value="baja">Baja</option><option value="normal" selected>Normal</option><option value="alta">Alta</option></select></div>
<div class="grid"><div class="metric"><small>Última señal</small><strong id="heartbeat">—</strong></div><div class="metric"><small>Segmentos pendientes</small><strong id="queue">—</strong></div><div class="metric"><small>Espacio libre (operador)</small><strong id="space">—</strong></div></div>
<p class="muted" id="notice">La transmisión requiere que se inicie la grabación en la laptop.</p></section>
<section class="panel"><div class="line" style="justify-content:space-between;margin-top:0"><h2>Grabaciones</h2><button id="refresh">Actualizar</button></div><div id="history" class="history muted">Cargando…</div></section>
</main><script>
const $=id=>document.getElementById(id), v=$('video'), api='guardador.php?action=';
const control=new URLSearchParams(location.hash.slice(1)).get('control')||'';
$('quality').disabled=!control;
let live=true, list=[], last='', busy=false, initialized=false, histBusy=false;
function date(t){return t?new Date(t*1000).toLocaleString('es-EC',{timeZone:'America/Guayaquil'}):'—'}
async function json(url,opts){let r=await fetch(url,{cache:'no-store',...opts});if(!r.ok)throw new Error('HTTP '+r.status);return r.json()}
function advance(force=false){
 if(!live||!list.length)return;
 if(!force&&!v.ended&&v.getAttribute('src'))return;
 let index=list.findIndex(x=>x.name===last);
 let next=index>=0?list[index+1]:list[Math.max(0,list.length-2)];
 if(!next)return;
 last=next.name; v.src=next.url; v.play().catch(()=>{$('notice').textContent='Pulse reproducir para iniciar el directo.'});
}
v.addEventListener('ended',()=>advance(true));
v.addEventListener('error',()=>{if(live){v.removeAttribute('src');v.load();}});
$('live').onclick=()=>{live=true;last='';v.pause();v.removeAttribute('src');v.load();$('mode').textContent='Vista en directo';advance(true)};
$('audio').onclick=()=>{v.muted=!v.muted;$('audio').textContent=v.muted?'Activar audio':'Silenciar audio';if(v.paused&&v.src)v.play().catch(()=>{})};
$('quality').onchange=async()=>{try{await json(api+'quality&quality='+encodeURIComponent($('quality').value),{method:'POST',headers:{'X-Omnicam':'1','X-Omnicam-Key':control}});$('notice').textContent='Nueva calidad enviada a la laptop.'}catch(e){$('notice').textContent='No se pudo cambiar la calidad: '+e.message}};
async function poll(){
 if(busy)return;busy=true;
 try{
  let s=await json(api+'status',control?{headers:{'X-Omnicam-Key':control}}:{});
  $('status').textContent=s.online?(s.recording?'Grabando':'Conectada · detenida'):'Sin conexión';
  $('dot').className='dot'+(s.online?(s.recording?' live':' ready'):'');
  $('heartbeat').textContent=date(s.time);
  $('queue').textContent=s.queue??'—';
  $('space').textContent=typeof s.free_bytes==='number'?(s.free_bytes/1e9).toFixed(1)+' GB':'—';
  if(!initialized||!control){$('quality').value=s.desired_quality;initialized=true}
  list=s.segments||[];
  if(live)advance();
  if(!s.online)$('notice').textContent='Esperando señal de la laptop. Las grabaciones guardadas siguen disponibles.';
  else if(s.recording)$('notice').textContent='Grabación autorizada hasta '+date(s.deadline)+'. Directo con retardo de varios segundos.';
  else $('notice').textContent='Grabación detenida en la laptop.';
 }catch(e){$('status').textContent='Error de conexión';$('dot').className='dot';$('notice').textContent=e.message}
 finally{busy=false}
}
async function history(){
 if(histBusy)return;histBusy=true;
 try{
  let {files}=await json(api+'history'); let panel=$('history');panel.replaceChildren();
  if(!files.length){panel.textContent='Aún no hay grabaciones consolidadas.';return}
  for(let f of files){
   let row=document.createElement('div');row.className='row';
   let name=document.createElement('div');name.className='name';name.textContent=date(f.timestamp)+' · '+(f.bytes/1e6).toFixed(1)+' MB';row.append(name);
   let play=document.createElement('button');play.textContent='Reproducir';play.onclick=()=>{live=false;v.pause();$('mode').textContent='Grabación · '+date(f.timestamp);v.src=f.url;v.play().catch(()=>{});window.scrollTo({top:0,behavior:'smooth'})};row.append(play);
   let download=document.createElement('a');download.className='btn';download.textContent='Descargar';download.href=f.url+'&download=1';row.append(download);panel.append(row);
  }
 }catch(e){$('history').textContent='No se pudo cargar: '+e.message}
 finally{histBusy=false}
}
$('refresh').onclick=history;poll();history();setInterval(poll,2000);setInterval(history,60000);
</script></body></html>
