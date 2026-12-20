/* Physical gamepad mapping. No controller data leaves the browser except normal game inputs. */
(()=>{
"use strict";
const input=window.MMGamepad;if(!input)return;
const el=id=>document.getElementById(id);
const dialog=el("gamepadDialog"),device=el("padDevice"),grid=el("padMapping");
if(!dialog||!device||!grid)return;
const actions={iz:"Izquierda",de:"Derecha",ar:"Arriba",ab:"Abajo",button_a:"A",button_b:"B",button_x:"X",button_y:"Y",button_lb:"L",button_rb:"R",select:"SELECT",start:"START"};
const directions=["iz","de","ar","ab"];
const defaults=()=>({bindings:{iz:"a:0:-1",de:"a:0:1",ar:"a:1:-1",ab:"a:1:1",button_a:"b:0",button_b:"b:1",button_x:"b:2",button_y:"b:3",button_lb:"b:4",button_rb:"b:5",select:"b:8",start:"b:9"},dead:17,sensitivity:100});
const store="multimando_gamepad_v7";
let profiles={};try{profiles=JSON.parse(localStorage.getItem(store)||"{}")||{};}catch{}
let selected=null,id="",profile=defaults(),capture=null,ready=false,neutralRequired=true,previous=new Set(),lastAxes=[0,0],lastList="",hide=false;
const say=t=>el("padMessage").textContent=t;
const pads=()=>{try{return Array.from(navigator.getGamepads?.()||[]).filter(Boolean)}catch{return []}};
function bindingValid(v){return typeof v==="string"&&/^(b:\d{1,3}|a:\d{1,3}:-?1)$/.test(v)}
function load(p){
 const d=defaults(),saved=profiles[p.id];
 if(saved&&typeof saved==="object"){
  for(const k of Object.keys(actions))if(bindingValid(saved.bindings?.[k]))d.bindings[k]=saved.bindings[k];
  d.dead=Math.min(40,Math.max(0,Number(saved.dead)||0));
  d.sensitivity=Math.min(200,Math.max(25,Number(saved.sensitivity)||100));
 }
 return d;
}
function label(v){const [type,n,sign]=v.split(":");return type==="b"?"Botón "+(Number(n)+1):"Eje "+(Number(n)+1)+(sign==="1"?" +":" −")}
function render(){
 grid.replaceChildren();
 for(const [code,name] of Object.entries(actions)){
  const b=document.createElement("button");b.type="button";b.textContent=name+" · "+label(profile.bindings[code]);
  b.classList.toggle("listening",capture===code);
  b.addEventListener("click",()=>{capture=code;ready=false;render();say("Suelta todos los botones y luego presiona o mueve "+name+".")});grid.append(b);
 }
 el("padDeadzone").value=profile.dead;el("padDeadValue").value=profile.dead+"%";
 el("padSensitivity").value=profile.sensitivity;el("padSensValue").value=profile.sensitivity+"%";
 el("padHideTouch").checked=hide;
}
function clear(){
 for(const a of previous)input.lift(a);
 previous.clear();
 if(lastAxes[0]||lastAxes[1])input.axes(0,0,true);
 lastAxes=[0,0];neutralRequired=true;
}
window.addEventListener("mm-axis-neutral",()=>{lastAxes=[0,0]});
window.addEventListener("mm-neutral",()=>{previous.clear();lastAxes=[0,0];neutralRequired=true;});
function choose(p){
 clear();selected=p?.index??null;id=p?.id||"";profile=p?load(p):defaults();capture=null;ready=false;render();
 say(p?"Mando detectado: "+p.id:"Conecta un mando y pulsa un botón para detectarlo.");
}
function refresh(list){
 const signature=list.map(p=>p.index+":"+p.id).join("|");
 if(signature===lastList)return;lastList=signature;
 const old=list.find(p=>p.index===selected&&p.id===id);
 device.replaceChildren(new Option(list.length?"Selecciona un mando":"Sin mando detectado",""));
 for(const p of list)device.add(new Option(p.id,String(p.index)));
 if(!old)choose(list[0]);device.value=selected===null?"":String(selected);
 const status=el("gamepadStatus");if(status)status.textContent=list.length?"MANDO FÍSICO":"TECLADO · TÁCTIL";
}
function power(p,v){
 const [type,n,sign]=v.split(":");const i=Number(n);
 if(type==="b")return Math.max(p.buttons[i]?.pressed?1:0,p.buttons[i]?.value||0);
 return Math.max(0,(p.axes[i]||0)*Number(sign));
}
function neutral(p){return p.buttons.every(b=>!b.pressed&&b.value<.25)&&p.axes.every(a=>Math.abs(a)<Math.max(.23,profile.dead/100));}
function learn(p){
 if(!capture)return;
 if(!ready){if(neutral(p))ready=true;return;}
 const b=p.buttons.findIndex(x=>x.pressed||x.value>.65);
 const a=p.axes.findIndex(x=>Math.abs(x)>.7);
 if(b<0&&a<0)return;
 profile.bindings[capture]=b>=0?"b:"+b:"a:"+a+":"+(p.axes[a]>0?1:-1);
 capture=null;ready=false;render();say("Asignación aprendida. Selecciona otra o pulsa GUARDAR.");
}
function direction(p,code){
 let v=power(p,profile.bindings[code]);
 const standard={iz:14,de:15,ar:12,ab:13};
 if(p.mapping==="standard"&&profile.bindings[code]===defaults().bindings[code])v=Math.max(v,p.buttons[standard[code]]?.pressed?1:0);
 return v;
}
function poll(){
 const list=pads();refresh(list);
 const p=list.find(g=>g.index===selected&&g.id===id);
 if(!p||document.hidden){clear();requestAnimationFrame(poll);return;}
 if(dialog.open){clear();learn(p);requestAnimationFrame(poll);return;}
 if(!input.allowed()){clear();requestAnimationFrame(poll);return;}
 if(neutralRequired){if(neutral(p))neutralRequired=false;requestAnimationFrame(poll);return;}
 const wanted=new Set();
 for(const a of Object.keys(actions))if(!directions.includes(a)&&power(p,profile.bindings[a])>.55)wanted.add(a);
 let x=direction(p,"de")-direction(p,"iz"),y=direction(p,"ar")-direction(p,"ab");
 const len=Math.hypot(x,y),dead=profile.dead/100;
 if(len<=dead){x=0;y=0;}else{const scale=Math.min(1,(len-dead)/(1-dead)*profile.sensitivity/100)/len;x*=scale;y*=scale;}
 if(input.mode()==="analog"){
  const next=[Math.round(x*127),Math.round(y*127)];
  if(!input.touchActive()&&(next[0]!==lastAxes[0]||next[1]!==lastAxes[1])){if(input.axes(...next))lastAxes=next;}
 }else{
  if(x>.35)wanted.add("de");if(x<-.35)wanted.add("iz");
  if(y>.35)wanted.add("ar");if(y<-.35)wanted.add("ab");
 }
 for(const a of previous)if(!wanted.has(a))input.lift(a);
 for(const a of wanted)if(!previous.has(a))input.press(a);
 previous=wanted;
 requestAnimationFrame(poll);
}
device.addEventListener("change",()=>choose(pads().find(p=>String(p.index)===device.value)));
el("openGamepad").addEventListener("click",()=>{input.release();refresh(pads());render();dialog.showModal();if(!id)say("Conecta un mando USB o Bluetooth y pulsa un botón.");});
el("closeGamepad").addEventListener("click",()=>dialog.close());
dialog.addEventListener("close",()=>{capture=null;input.release();});
el("padReset").addEventListener("click",()=>{profile=defaults();capture=null;render();say("Perfil estándar restaurado. Guarda para conservarlo.");});
el("padDeadzone").addEventListener("input",e=>{profile.dead=Number(e.target.value);el("padDeadValue").value=profile.dead+"%"});
el("padSensitivity").addEventListener("input",e=>{profile.sensitivity=Number(e.target.value);el("padSensValue").value=profile.sensitivity+"%"});
el("padHideTouch").addEventListener("change",e=>{hide=e.target.checked;input.release();document.documentElement.classList.toggle("mm-hide-touch",hide);});
el("padSave").addEventListener("click",()=>{if(id){profiles[id]=profile;try{localStorage.setItem(store,JSON.stringify(profiles))}catch{}}dialog.close()});
requestAnimationFrame(poll);
})();
