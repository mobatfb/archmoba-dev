/* Read-only camera indicator for the signed brain's existing video stream. */
(function(){
    "use strict";
    if(window.robotVisionStateSync){window.robotVisionStateSync();return;}
    const header=document.querySelector("header"),badge=document.getElementById("badge");
    if(!header||!badge)return;
    const icon=document.createElement("span");
    icon.id="robotVisionIndicator";
    icon.setAttribute("role","img");
    icon.style.cssText="position:absolute;left:16px;top:17px;width:22px;height:22px;display:grid;place-items:center;pointer-events:none;color:#8995a0";
    badge.style.marginLeft="29px";
    header.appendChild(icon);
    const photo='<path d="M3 7h4l2-3h6l2 3h4a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1H3a1 1 0 0 1-1-1V8a1 1 0 0 1 1-1Z"/><circle cx="12" cy="13.5" r="3.5"/>';
    const front='<path d="M3 8V5a2 2 0 0 1 2-2h3m8 0h3a2 2 0 0 1 2 2v3m0 8v3a2 2 0 0 1-2 2h-3m-8 0H5a2 2 0 0 1-2-2v-3"/><path d="M9 10h.01M15 10h.01M9 15q3 3 6 0"/>';
    const states={
        off:["Cámara apagada · sin visión","#8995a0",photo+'<path d="M2 2l20 20" stroke="#040910" stroke-width="5"/><path d="M2 2l20 20"/>'],
        front:["Cámara frontal activa","#4ade80",front],
        rear:["Cámara trasera activa","#4ade80",photo],
        unknown:["Cámara activa · orientación no identificada","#f4c86b",photo]
    };
    function facing(track){
        try{
            const value=track.getSettings?.().facingMode;
            if(value==="user")return "front";
            if(value==="environment")return "rear";
            if(value==="left"||value==="right")return "unknown";
            const caps=track.getCapabilities?.().facingMode;
            if(Array.isArray(caps)&&caps.length===1){
                if(caps[0]==="user")return "front";
                if(caps[0]==="environment")return "rear";
            }
            const label=String(track.label||"").toLowerCase();
            const a=/(?:^|[^a-z])(front|frontal|user|selfie)(?:[^a-z]|$)/.test(label);
            const b=/(?:^|[^a-z])(back|rear|trasera|environment)(?:[^a-z]|$)/.test(label);
            return a&&!b?"front":b&&!a?"rear":"unknown";
        }catch(e){return "unknown";}
    }
    function current(){
        if(document.hidden||typeof ident==="undefined"||!ident||typeof awake!=="boolean"||!awake||typeof stream==="undefined"||!stream)return "off";
        const pause=document.getElementById("pauseAll");
        if(pause&&pause.textContent.trim()==="Reanudar autonomía")return "off";
        const video=document.getElementById("camera");
        if(!video||video.srcObject!==stream||video.readyState<2||video.paused||!video.videoWidth)return "off";
        const track=stream.getVideoTracks().find(t=>t.readyState==="live"&&t.enabled&&!t.muted);
        return track?facing(track):"off";
    }
    let last=null;
    function sync(){
        let state="off";
        try{state=current();}catch(e){}
        if(last===state)return;last=state;
        const [label,color,shape]=states[state];
        icon.style.color=color;icon.setAttribute("aria-label",label);icon.title=label;
        icon.dataset.vision=state;
        icon.innerHTML='<svg xmlns="http://www.w3.org/2000/svg" width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">'+shape+'</svg>';
    }
    window.robotVisionStateSync=sync;
    // A general camera revocation also stops the separately authorized floating session.
    const cameraPermission=document.getElementById("allowCamera");
    if(cameraPermission&&typeof cameraPermission.addEventListener==="function")cameraPermission.addEventListener("change",()=>{if(!cameraPermission.checked&&typeof RobotHost!=="undefined"&&typeof RobotHost.revokeFloatingVision==="function")RobotHost.revokeFloatingVision();});
    const micPermission=document.getElementById("allowMic");
    if(micPermission&&typeof micPermission.addEventListener==="function")micPermission.addEventListener("change",()=>{if(!micPermission.checked&&typeof RobotHost!=="undefined"&&typeof RobotHost.revokeFloatingVoice==="function")RobotHost.revokeFloatingVoice();});
    const observer=new MutationObserver(sync);observer.observe(badge,{childList:true,characterData:true,subtree:true});
    const video=document.getElementById("camera");
    if(video)for(const e of ["playing","pause","emptied","loadeddata","ended","error"])video.addEventListener(e,sync);
    document.addEventListener("visibilitychange",sync);
    window.addEventListener("pagehide",()=>{last=null;icon.dataset.vision="off";icon.style.color=states.off[1];icon.setAttribute("aria-label",states.off[0]);icon.title=states.off[0];icon.innerHTML='<svg xmlns="http://www.w3.org/2000/svg" width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">'+states.off[2]+'</svg>';});
    setInterval(sync,500);sync();
})();
