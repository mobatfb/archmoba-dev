/* Regression tests with a simulated DOM, socket and physical gamepad.
   Run: node tests/test_mando_v7.cjs */
const assert=require("node:assert/strict");
const fs=require("node:fs"),vm=require("node:vm"),path=require("node:path");
const handlers=new Map(),byId=new Map(),socketFrames=[],frames=[],storage=new Map();
const classList=()=>({toggle(){},add(){},remove(){}});
function node(id=""){
 return {id,dataset:{},textContent:"",value:"",hidden:false,open:false,style:{},checked:true,classList:classList(),children:[],
 addEventListener(k,f){handlers.set(id+":"+k,f)},setAttribute(){},replaceChildren(...v){this.children=v},append(v){this.children.push(v)},appendChild(v){this.children.push(v)},add(v){this.children.push(v)},showModal(){this.open=true},close(){this.open=false;handlers.get(id+":close")?.()},closest(){return null}};
}
const ids=["nickname","autoRoom","directUrl","manualRoom","connectBtn","disconnectBtn","connectionPill","connectionText","connectionError","mySlot","myStatus","timeLeft","clockStatus","queueCount","myQueuePosition","feedback","roomId","connectionSource","turnDialog","turnCountdown","slotIndicator","joystick","joystickThumb","dpad","directionHint","modeHelp","queueDialog","queueKeepBtn","queueYieldBtn","queueResponseLeft","keyDialog","openKeys","closeKeys","saveKeys","resetKeys","keyGrid","keyMessage","turnClock","rotateLayout","fullScreen","gamepadDialog","padDevice","padMapping","padMessage","padDeadzone","padDeadValue","padSensitivity","padSensValue","padHideTouch","openGamepad","closeGamepad","padReset","padSave","gamepadStatus"];
ids.forEach(id=>byId.set(id,node(id)));
const slots=Array.from({length:8},(_,i)=>Object.assign(node("slot"+(i+1)),{dataset:{slot:String(i+1)}}));
const dialogNodes=["turnDialog","queueDialog","keyDialog","gamepadDialog"].map(id=>byId.get(id));
const doc={documentElement:node("root"),hidden:false,getElementById:id=>byId.get(id)||null,
 createElement:()=>node("button"+Math.random()),querySelectorAll:s=>s==="[data-slot]"?slots:[],querySelector:s=>s==="dialog[open]"?dialogNodes.find(x=>x.open):null,
 addEventListener:(k,f)=>handlers.set("doc:"+k,f)};
let sock;
class FakeSocket{static OPEN=1;constructor(){this.readyState=1;sock=this;}send(v){socketFrames.push(v)}close(){this.onclose?.()}}
let frame=0,gamepads=[],clock=1000000;
const context={document:doc,console,location:{href:"https://example.test/"},URL,WebSocket:FakeSocket,AbortSignal,Uint8Array,
 fetch:async()=>({ok:true,json:async()=>({url:"https://test.trycloudflare.com/"})}),
 navigator:{getGamepads:()=>gamepads},Option:class{constructor(text,value){this.text=text;this.value=value}},
 localStorage:{getItem:k=>storage.get(k),setItem:(k,v)=>storage.set(k,v)},sessionStorage:{getItem:k=>storage.get(k),setItem:(k,v)=>storage.set(k,v),removeItem:k=>storage.delete(k)},
 setInterval:f=>{frames.push(f);return frames.length},clearInterval(){},setTimeout(){return 1},clearTimeout(){},
 Date:{now:()=>clock},performance:{now:()=>clock},innerWidth:390,innerHeight:844,matchMedia:()=>({matches:true}),Event:class{constructor(type){this.type=type}},
 requestAnimationFrame:f=>{context.nextFrame=f},
 addEventListener:(k,f)=>handlers.set("win:"+k,f),dispatchEvent:e=>handlers.get("win:"+e.type)?.()};
context.window=context;
vm.createContext(context);
function script(name){vm.runInContext(fs.readFileSync(path.join(__dirname,"../assets/",name),"utf8"),context,{filename:name});}
const click=id=>handlers.get(id+":click")();
const message=data=>sock.onmessage({data:JSON.stringify(data)});
const poll=()=>{clock+=40;context.nextFrame()};
(async()=>{
 script("mando-v7.js");script("gamepad-v7.js");
 assert.equal(doc.documentElement.dataset.mmLayout,"vertical");click("rotateLayout");assert.equal(doc.documentElement.dataset.mmRotate,"cw");
 click("slot3");byId.get("nickname").value="Bryan";click("connectBtn");
 await new Promise(resolve=>setImmediate(resolve));sock.onopen();
 const hello=JSON.parse(socketFrames[0]);assert.equal(hello.preferred_slot,3);assert.equal(hello.layout_v7,true);
 message({type:"welcome",version:"2.4.7",continuous_timer:true,resume_token:"token",room_id:"demo"});
 message([3,0,0,600,0,0,7,4,3]);
 assert.equal(byId.get("timeLeft").textContent,"10:00");
 clock+=30000;frames[0](); // draw interval is first
 assert.equal(byId.get("timeLeft").textContent,"09:30");
 message([3,0,0,0,0,0,7,4,3]);assert.equal(byId.get("timeLeft").textContent,"∞");
 const buttons=Array.from({length:16},()=>({pressed:false,value:0}));
 const pad={id:"Simulated pad",index:0,mapping:"standard",axes:[0,0],buttons};
 gamepads=[pad];poll();poll();
 buttons[0].pressed=true;buttons[0].value=1;poll();assert(socketFrames.includes("a1"));
 buttons[0].pressed=false;buttons[0].value=0;poll();assert(socketFrames.includes("a0"));
 pad.axes[0]=1;poll();assert(socketFrames.some(v=>v instanceof Uint8Array&&v[0]===0xa1&&v[1]===127));
 pad.axes[0]=0;poll();
 click("openGamepad");assert(byId.get("gamepadDialog").open);
 const bind=byId.get("padMapping").children.find(b=>b.textContent.startsWith("A ·"));handlers.get(bind.id+":click")();
 poll();buttons[7].pressed=true;buttons[7].value=1;poll();
 assert(byId.get("padMapping").children.some(b=>b.textContent==="A · Botón 8"));
 click("padSave");assert(storage.get("multimando_gamepad_v7").includes('"button_a":"b:7"'));
 buttons[7].pressed=false;buttons[7].value=0;poll();poll();
 buttons[7].pressed=true;buttons[7].value=1;poll();assert.equal(socketFrames.at(-1),"a1");
 message([0,1,1,0,0,0,7,4,3]);assert.equal(byId.get("clockStatus").textContent,"COLA #1");
 const n=socketFrames.length;poll();assert.equal(socketFrames.length,n);
 console.log("OK: orientation, preferred slot, continuous timer, free turn, USB/Bluetooth mapping, axes, neutralization and FIFO state (simulated).");
})().catch(e=>{console.error(e);process.exitCode=1});
