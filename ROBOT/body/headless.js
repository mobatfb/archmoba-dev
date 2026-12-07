// FUTUREO initial local autonomy. ES5-compatible, deterministic, no network/Java.
// A description is evidence of a supported interface, not proof of physical behavior.
function step(input) {
  if (!input || input.event === "selftest") return {actions:[]};
  var prev = input.state && typeof input.state === "object" ? input.state : {};
  var state = {schema:1,devices:{},lastAttention:0}, actions = [];
  var now = Number(input.time) || 0;
  var old = prev.devices && typeof prev.devices === "object" ? prev.devices : {};
  var devices = input.devices && input.devices.inventory && input.devices.inventory.devices;
  if (!Array.isArray(devices)) devices = [];
  var result = input.devices && input.devices.result || {};
  for (var i=0;i<devices.length && i<16;i++) {
    var d = devices[i];
    if (!d || typeof d.id !== "string" || d.id.length > 120) continue;
    var key = "usb:" + d.id;
    var record = Object.prototype.hasOwnProperty.call(old,key) ? old[key] : {};
    if (!record || typeof record !== "object") record = {};
    var last = Math.max(0,Math.min(now,Number(record.lastRead)||0));
    var failures = Math.max(0,Math.min(5,Number(record.failures)||0));
    var acknowledged = Math.max(0,Number(record.acknowledged)||0);
    var confirmed = d.verified === true && d.approved === true && d.permission === true;
    var ops = confirmed && d.description && d.description.operations;
    var canRead = Array.isArray(ops) && ops.indexOf("sensor.read") >= 0;
    if (confirmed && result.device === d.id && result.operation === "sensor.read" && result.ok === true && result.pending !== true && Number(result.completedAt)>acknowledged) {
      acknowledged = Number(result.completedAt);failures=0;
    } else if (confirmed && result.device === d.id && result.ok === false && Number(result.completedAt)>acknowledged) {
      acknowledged=Number(result.completedAt);failures=Math.min(5,failures+1);
    }
    state.devices[key]={verified:confirmed,driver:typeof d.driver==="string"?d.driver.slice(0,40):"",lastRead:last,failures:failures,acknowledged:acknowledged};
    if (!actions.length && canRead && result.pending !== true && now-last >= Math.min(300000,30000*Math.pow(2,failures))) {
      actions.push({action:"device",id:d.id,operation:"sensor.read"});
      state.devices[key].lastRead=now;
    }
  }
  var e=input.events||{}, lastAttention=Math.max(0,Math.min(now,Number(prev.lastAttention)||0));
  if (!actions.length && now-lastAttention>=15000 && (Number(e["visual.motion"])>.08 || Number(e["sound.level"])>.20)) {
    actions.push({action:"curious",arg:""});lastAttention=now;
  }
  state.lastAttention=lastAttention;
  return {state:state,actions:actions};
}
