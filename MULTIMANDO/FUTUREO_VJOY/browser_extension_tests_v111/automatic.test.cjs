"use strict";
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");
const assert = require("node:assert/strict");

const folder = path.join(__dirname, "..", "browser_extension_v111");
const read = (name) => fs.readFileSync(path.join(folder,name),"utf8");
const manifest = JSON.parse(read("manifest.json"));

assert.equal(manifest.manifest_version,3);
assert.equal(manifest.version,"1.1.1");
assert.equal(manifest.host_permissions[0],"http://127.0.0.1/*");
assert.equal(manifest.permissions?.length || 0,0,"No account, tabs or storage permissions");
assert.equal(manifest.content_scripts[0].world,"MAIN");
assert.equal(manifest.content_scripts[0].run_at,"document_start");
assert.equal(manifest.content_scripts[1].world,"ISOLATED");

for (const name of ["background.js","content.js","popup.js"]) {
  const code = read(name);
  assert.equal(/bridgeToken|allowedSites|FUTUREO_ENABLED|CLAVE WEB/.test(code),false,
    "No pairing or per-site toggles in " + name);
}


// Source-level contract: Windows browser snapshot must include the R3 axes
// independently of the HID device output.
const parent=path.join(__dirname,"..","host_bridge_v087","FutureoForm.cs");
const hostCode=fs.readFileSync(parent,"utf8");
assert.match(hostCode,/Math\.Clamp\(\(p\.RX - \.5f\) \* 2f/);
assert.match(hostCode,/Math\.Clamp\(\(p\.RY - \.5f\) \* 2f/);
assert.match(hostCode,/right_stick = true/);
assert.match(hostCode,/\.AddStick\("Right", bits: 16\)/);

// Test the gamepad facade exactly as a game page would see it.
const listeners = new Map();
const events = [];
function Navigator() {}
Navigator.prototype.getGamepads = function () { return [null]; };
function Gamepad() {}
const navigator = new Navigator();
class Event { constructor(type) { this.type=type; } }
const windowMain = {
  addEventListener:(name,listener)=>listeners.set(name,listener),
  setInterval:()=>1,
  dispatchEvent:(e)=>events.push(e)
};
const main = vm.createContext({
  window:windowMain,navigator,Navigator,Gamepad,Event,
  document:{readyState:"complete",permissionsPolicy:{allowsFeature:()=>true}},
  performance:{now:()=>150.5},console,Date,Math,Map,Set,Object,Array,Number
});
vm.runInContext(read("page-shim.js"),main,{filename:"page-shim.js"});
assert.equal(navigator.getGamepads().filter(Boolean).length,0);
const send= listeners.get("message");
const buttons=Array(16).fill(0);
buttons[3]=1; // A
buttons[4]=1; // B
buttons[9]=1; // R3, native right-stick click
send({source:windowMain,data:{channel:"FUTUREO_BRIDGE_SNAPSHOT_V1",pads:[
  {slot:1,name:"FUTUREO_VJOY1",buttons,axes:[.8,-.5,.65,-.85],hat:2},
  {slot:2,name:"FUTUREO_VJOY2",buttons:Array(16).fill(0),axes:[0,0],hat:0}
]}});
let pads=Array.from(navigator.getGamepads()).filter(Boolean);
assert.equal(pads.length,2);
assert.equal(pads[0].mapping,"standard");
assert.equal(pads[0].buttons.length,20);
assert.equal(pads[0].buttons[0].pressed,true);
assert.equal(pads[0].buttons[1].pressed,true);
assert.equal(pads[0].buttons[12].pressed,true);
assert.equal(pads[0].buttons[15].pressed,true);
assert.equal(pads[0].axes[0],.8);
assert.equal(pads[0].axes[1],-.5);
assert.equal(pads[0].axes[2],.65,"Right X reaches browser");
assert.equal(pads[0].axes[3],-.85,"Right Y reaches browser");
assert.equal(pads[0].buttons[11].pressed,true,"R3 is standard Gamepad button 11");
assert.equal(pads[1].axes.length,4);
assert.equal(pads[1].axes[2],0);
assert.equal(pads[1].axes[3],0);
assert.equal(events.filter(e=>e.type==="gamepadconnected").length,2);
// Compatibility with FUTUREO v0.8.6, whose snapshot contained only X/Y.
// Never leave a stale right-stick direction from a previous four-axis frame.
send({source:windowMain,data:{channel:"FUTUREO_BRIDGE_SNAPSHOT_V1",pads:[
  {slot:1,name:"FUTUREO_VJOY1",buttons:Array(16).fill(0),axes:[-.4,.2],hat:0}
]}});
pads=Array.from(navigator.getGamepads()).filter(Boolean);
assert.equal(pads[0].axes[0],-.4);
assert.equal(pads[0].axes[1],.2);
assert.equal(pads[0].axes[2],0);
assert.equal(pads[0].axes[3],0);
assert.equal(pads[0].buttons[11].pressed,false);
// Right-stick axes must support all signed directions without applying
// a second orientation transform in Chrome/Edge.
send({source:windowMain,data:{channel:"FUTUREO_BRIDGE_SNAPSHOT_V1",pads:[
  {slot:1,name:"FUTUREO_VJOY1",buttons,axes:[0,0,-1,1],hat:0}
]}});
pads=Array.from(navigator.getGamepads()).filter(Boolean);
assert.equal(pads[0].axes[2],-1);
assert.equal(pads[0].axes[3],1);
assert.equal(pads[0].buttons[11].pressed,true);
send({source:windowMain,data:{channel:"FUTUREO_BRIDGE_SNAPSHOT_V1",pads:[]}});
assert.equal(Array.from(navigator.getGamepads()).filter(Boolean).length,0);

// Test the isolated content script starts polling IMMEDIATELY without pairing.
let polls = 0;
const transferred=[];
vm.runInNewContext(read("content.js"),{
  chrome:{runtime:{
    sendMessage:(message,callback)=>{
      assert.equal(message.type,"FUTUREO_POLL");
      polls++;
      callback({ok:true,pads:[{slot:1,name:"FUTUREO_VJOY1",buttons,axes:[0,0],hat:0}]});
    },
    lastError:null
  }},
  window:{
    postMessage:(value)=>transferred.push(value),
    setInterval:()=>1
  },
  Date,Array,console
},{filename:"content.js"});
assert.equal(polls,1,"Page must connect without any user action");
assert.equal(transferred[0].pads[0].name,"FUTUREO_VJOY1");

// Test extension worker uses localhost without secret headers.
let handler;
const fetched=[];
const chrome={
  runtime:{onMessage:{addListener:(callback)=>{handler=callback;}}}
};
const background=vm.createContext({
  chrome,console,Date,Math,Array,Set,Number,Promise,
  AbortController,
  setTimeout,clearTimeout,
  fetch:async (url,options)=>{
    fetched.push({url,options});
    return {ok:true,status:200,json:async ()=>({
      timestamp:200,right_stick:true,pads:[{slot:1,buttons,axes:[.2,-.2,.4,-.9],hat:7}]
    })};
  }
});
vm.runInContext(read("background.js"),background,{filename:"background.js"});

function ask(type) {
  return new Promise((resolve,reject)=>{
    const value=handler({type}, {tab:{id:1}},resolve);
    if(!value) reject(new Error("Background not handling "+type));
    setTimeout(()=>reject(new Error("Timeout waiting worker")),2500);
  });
}
(async()=>{
  const result=await ask("FUTUREO_POLL");
  assert.equal(result.ok,true);
  assert.equal(result.pads[0].name,"FUTUREO_VJOY1");
  assert.equal(result.right_stick,true);
  assert.equal(result.pads[0].axes.length,4);
  assert.equal(result.pads[0].axes[2],.4);
  assert.equal(result.pads[0].axes[3],-.9);
  assert.equal(fetched[0].url,"http://127.0.0.1:38471/state");
  assert.equal(fetched[0].options.headers,undefined,"No key needed");
  const diag=await ask("FUTUREO_DIAGNOSTIC");
  assert.equal(diag.ok,true);
  assert.equal(diag.right_stick,true);
  assert.equal(diag.pads[0].axes[2],.4);
  console.log("OK: zero setup, MV3 localhost permission, automatic frame poll, standard mapping, D-pad, 4 axes and R3 button 11.");
})().catch((err)=>{console.error(err);process.exitCode=1;});
