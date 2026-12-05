const assert=require("node:assert/strict"),fs=require("node:fs"),vm=require("node:vm");
const source=fs.readFileSync("ROBOT/android/app/src/main/assets/face-state.js","utf8");
let observer, timer, calls=[], renderCalls=[];
const badge={textContent:"Robot · ACTIVO"},pause={textContent:"Pausar actividad y sentidos"};
const sandbox={
    RobotHost:{reportBrainFace(s,p){calls.push([s,p]);return true;}},
    document:{getElementById(id){return id==="badge"?badge:id==="pauseAll"?pause:null;},createElement(){return {getContext(){return {};},toDataURL(){return "data:image/png;base64,rest-png";}};},addEventListener(){}},
    MutationObserver:class{constructor(fn){observer=fn;}observe(){}},
    setInterval(fn){timer=fn;},addEventListener(){},renderRobotFace(g,w,h,closed,isAwake){renderCalls.push([w,h,closed,isAwake]);}
};
sandbox.window=sandbox;vm.createContext(sandbox);vm.runInContext("let ident={name:'Robot'},awake=true;",sandbox);vm.runInContext(source,sandbox);
assert.deepEqual(calls,[["awake",""]]);timer();assert.equal(calls.length,1);
vm.runInContext("awake=false",sandbox);observer();assert.deepEqual(calls.at(-1),["rest","rest-png"]);assert.deepEqual(renderCalls.at(-1),[256,256,true,false]);
timer();assert.equal(calls.length,2);vm.runInContext("awake=true",sandbox);observer();assert.deepEqual(calls.at(-1),["awake",""]);
pause.textContent="Reanudar autonomía";observer();assert.deepEqual(calls.at(-1),["paused",""]);
vm.runInContext("ident=null",sandbox);observer();assert.deepEqual(calls.at(-1),["unknown",""]);
console.log("Face-state synchronization OK");
