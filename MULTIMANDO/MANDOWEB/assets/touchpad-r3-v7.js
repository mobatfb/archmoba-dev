/* MULTIMANDO 7.0.8: joystick derecho (R3) sensible y orientacion correcta.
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
 // Los valores enviados al anfitrion son X positivo a la derecha y
 // Y positivo hacia ARRIBA. Corregir segun la rotacion visual del panel.
 // Cuando la pantalla es horizontal de forma fisica, mmRotate="none":
 // mover el dedo ABAJO debe producir Y negativo (antes iba al reves).
 function toGameAxes(dx,dy){
  const rot=document.documentElement.dataset.mmRotate;
  if(rot==="cw")return [dy,dx];
  if(rot==="ccw")return [-dy,-dx];
  return [dx,-dy];
 }
 // El cursor usa coordenadas locales del video; no coordenadas de pantalla.
 // Si giramos el shell 90 grados, rect.left/top es un rectangulo transformado.
 function toLocalPosition(clientX,clientY,rect){
  const rot=document.documentElement.dataset.mmRotate;
  if(rot==="cw")return [clientY-rect.top,rect.right-clientX];
  if(rot==="ccw")return [rect.bottom-clientY,clientX-rect.left];
  return [clientX-rect.left,clientY-rect.top];
 }
 function vector(dx,dy){
  const [x,y]=toGameAxes(dx,dy);
  const rect=surface.getBoundingClientRect();
  // Menor recorrido y respuesta progresiva. No afecta el L3 ni la cruceta.
  const range=Math.max(19,Math.min(rect.width,rect.height)*.12);
  const len=Math.hypot(x,y);
  if(len<=2)return [0,0];
  const amt=Math.min(1,Math.pow((len-2)/Math.max(1,range-2),.78));
  return [x/len*amt,y/len*amt];
 }
 function move(e){
  if(e.pointerId!==pointer)return;
  const dx=e.clientX-originX,dy=e.clientY-originY;
  maxTravel=Math.max(maxTravel,Math.hypot(dx,dy));
  const xy=vector(dx,dy);
  api()?.rightAxes?.(xy[0]*127,xy[1]*127);
  const rect=surface.getBoundingClientRect();
  const [x,y]=toLocalPosition(e.clientX,e.clientY,rect);
  cursor.style.left=x+"px";
  cursor.style.top=y+"px";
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
 // El girar/cambiar controles libera el panel en vez de dejar un gesto antiguo.
 window.addEventListener("mm-neutral",()=>stop(null,false));
 window.addEventListener("orientationchange",()=>stop(null,false));
 window.addEventListener("mm-r3-status",refresh);
 setInterval(refresh,700);
 refresh();
})();
