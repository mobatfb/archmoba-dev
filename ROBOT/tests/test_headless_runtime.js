const assert=require("node:assert/strict"),fs=require("node:fs"),vm=require("node:vm"),path=require("node:path");
const context=vm.createContext({});vm.runInContext(fs.readFileSync(path.join(__dirname,"../body/headless.js"),"utf8"),context);
function step(input){return JSON.parse(JSON.stringify(context.step(input)));}
const device={id:"/dev/bus/usb/001/002",driver:"usb-2341-0043",verified:true,approved:true,permission:true,description:{operations:["sensor.read","indicator.set","motor.raw"]}};
const make=(d,state={},result={})=>({event:"tick",time:1000000,state,devices:{inventory:{devices:[d]},result}});
assert.deepEqual(step({event:"selftest"}).actions,[]);
assert.deepEqual(step(make({...device,verified:false})).actions,[]);
assert.deepEqual(step(make({...device,approved:false})).actions,[]);
assert.deepEqual(step(make({...device,permission:false})).actions,[]);
const first=step(make(device));assert.deepEqual(first.actions,[{action:"device",id:device.id,operation:"sensor.read"}]);
assert.deepEqual(step(make(device,first.state)).actions,[]);
assert.deepEqual(step(make({...device,description:{operations:["indicator.set"]}})).actions,[]);
assert.deepEqual(step(make(device,{}, {pending:true})).actions,[]);
assert.deepEqual(step(make({...device,id:"__proto__"})).actions,[{action:"device",id:"__proto__",operation:"sensor.read"}]);
assert.equal(step({event:"tick",time:1000000,events:{"visual.motion":.2}}).actions[0].action,"curious");
console.log("Headless autonomy: 10 checks passed");
