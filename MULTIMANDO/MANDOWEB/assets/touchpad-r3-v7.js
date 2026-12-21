/* MULTIMANDO 7.0.7: joystick derecho (R3) sobre video.
   Este script NO introduce entradas globales de mouse, ni modifica la transmisión.
   Habilita la interacción exclusivamente cuando el motor confirma dos sticks. */
(()=>{
 "use strict";
 const surface=document.getElementById("rightStickPad");
 const cursor=document.getElementById("rightStickCursor");
 const hint=document.getElementById("rightStickHint");
 if(!surface||!cursor)return;
 let pointer=null,originX=0,originY=0,started=0,maxTravel=0;
 const api=()=>window.MMGamepad;
 function available(){return !!(api()?.allowed?.()&&api()?.rightAvailable?.());}
 function refresh(){
  const ready=available();
  surface.classList.toggle("ready",ready);
  if(hint)hint.textContent=ready?"R3 · DESLIZA PARA APUNTAR · TOCA PARA PULSAR":
     (api()?.rightAvailable?.()?"R3 · ESPERANDO TURNO":"R3 · REQUIERE MOTOR DE 2 STICKS");
  if(!ready && pointer!==null)stop(null,false);
 }
 function vector(dx,dy){
  const rot=document.documentElement.dataset.mmRotate;
  let x=rot==="cw"?dy:rot==="ccw"?-dy:dx;
  let y=rot==="cw"?dx:rot==="ccw"?-dx:-dy;
  const rect=surface.getBoundingClientRect();
  const range=Math.max(30,Math.min(rect.width,rect.height)*.21);
  const len=Math.hypot(x,y);
  const amt=Math.min(1,len/range);
  return len>0?[x/len*amt,y/len*amt]:[0,0];
 }
 function move(e){
  if(e.pointerId!==pointer)return;
  const dx=e.clientX-originX,dy=e.clientY-originY;
  maxTravel=Math.max(maxTravel,Math.hypot(dx,dy));
  const xy=vector(dx,dy);
  api()?.rightAxes?.(xy[0]*127,xy[1]*127);
  const rect=surface.getBoundingClientRect();
  cursor.style.left=(e.clientX-rect.left)+"px";
  cursor.style.top=(e.clientY-rect.top)+"px";
 }
 function stop(e,tap){
  if(pointer===null||e&&e.pointerId!==pointer)return;
  const click=tap&&maxTravel<10&&performance.now()-started<250;
  pointer=null;surface.classList.remove("dragging");
  api()?.rightAxes?.(0,0,true);
  if(click && available()){
   api()?.press?.("r3");
   setTimeout(()=>api()?.lift?.("r3"),130);
  }
 }
 surface.addEventListener("pointerdown",e=>{
  if(!available()||pointer!==null)return;
  if(e.pointerType==="mouse"&&e.button!==0)return;
  e.preventDefault();pointer=e.pointerId;
  originX=e.clientX;originY=e.clientY;
  started=performance.now();maxTravel=0;
  try{surface.setPointerCapture(e.pointerId)}catch{}
  surface.classList.add("dragging");
  move(e);
 });
 surface.addEventListener("pointermove",e=>{if(e.pointerId!==pointer)return;e.preventDefault();move(e)});
 surface.addEventListener("pointerup",e=>{if(e.pointerId===pointer){e.preventDefault();move(e);stop(e,true)}});
 ["pointercancel","lostpointercapture"].forEach(k=>surface.addEventListener(k,e=>stop(e,false)));
 surface.addEventListener("contextmenu",e=>{if(available())e.preventDefault()});
 window.addEventListener("blur",()=>stop(null,false));
 document.addEventListener("visibilitychange",()=>{if(document.hidden)stop(null,false)});
 window.addEventListener("mm-r3-status",refresh);
 setInterval(refresh,700);
 refresh();
})();
