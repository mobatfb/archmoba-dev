/* Native host telemetry for the verified local brain; reads state, never changes it. */
(function(){
    "use strict";
    if(window.robotFaceStateSync){window.robotFaceStateSync();return;}
    if(typeof RobotHost==="undefined"||typeof RobotHost.reportBrainFace!=="function")return;
    let previous=null;
    function state(){
        if(typeof ident==="undefined"||!ident||typeof awake!=="boolean")return "unknown";
        if(!awake)return "rest";
        const pause=document.getElementById("pauseAll");
        if(pause&&pause.textContent.trim()==="Reanudar autonomía")return "paused";
        return "awake";
    }
    function sync(){
        try{
            const s=state();
            if(s===previous)return;
            let png="";
            if(s==="rest"&&typeof renderRobotFace==="function"){
                try{
                    const canvas=document.createElement("canvas");canvas.width=canvas.height=256;
                    renderRobotFace(canvas.getContext("2d"),256,256,true,false);
                    png=canvas.toDataURL("image/png").split(",")[1]||"";
                }catch(e){}
            }
            if(RobotHost.reportBrainFace(s,png))previous=s;
        }catch(e){}
    }
    window.robotFaceStateSync=sync;
    const badge=document.getElementById("badge"),pause=document.getElementById("pauseAll");
    const observer=new MutationObserver(sync);
    for(const el of [badge,pause])if(el)observer.observe(el,{childList:true,characterData:true,subtree:true});
    document.addEventListener("visibilitychange",sync);window.addEventListener("pagehide",sync);
    setInterval(sync,1500);sync();
})();
