// source: brain/headless/core.js
var FTR={};
FTR.obj=function(v){return v&&typeof v==="object"&&!Array.isArray(v)?v:{};};
FTR.num=function(v,d){var n=Number(v);return isFinite(n)?n:d;};
FTR.limit=function(v,l,h){return Math.max(l,Math.min(h,FTR.num(v,l)));};
FTR.fresh=function(now,at,ttl){return at>0&&now>=at&&now-at<=ttl;};
FTR.policy=function(input){var p=FTR.obj(input.policy);return {min:FTR.limit(p.visionDwell||12000,4000,120000),idle:FTR.limit(p.visionIdle||9000,3000,120000),max:FTR.limit(p.visionMax||45000,4000,300000),motion:FTR.limit(p.visionMotion||.038,.005,.3),level:FTR.limit(p.soundLevel||.13,.06,.9),confidence:FTR.limit(p.soundConfidence||.52,.52,.95),cooldown:FTR.limit(p.soundCooldown||3500,3000,120000),hold:FTR.limit(p.soundHold||8500,3000,120000),explore:p.soundExplore!==false};};

// source: brain/headless/hardware/explore.js
FTR.hardware=function(input,prev,state,actions,now){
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
};

// source: brain/headless/hearing/attention.js
FTR.hearing=function(input,prev,state,p,now){
  var a=FTR.obj(input.acoustic),old=FTR.obj(prev.hearing),at=FTR.num(a.at,0),last=FTR.num(old.lastEvent,0),action=FTR.num(old.lastAction,0),hold=FTR.num(old.holdUntil,0);
  if(last>now||action>now){last=0;action=0;hold=0;}
  state.hearing={lastEvent:last,lastAction:action,holdUntil:hold};
  if(!FTR.fresh(now,at,6000)||at<=last)return null;
  if(action>0&&now-action<p.cooldown)return null;
  state.hearing.lastEvent=at;
  if(FTR.num(a.level,0)<p.level)return null;
  var target=FTR.num(a.confidence,0)>=p.confidence?(a.side===1?"front":a.side===2?"rear":null):null;
  if(!target&&!p.explore)return null;
  var v=FTR.obj(input.vision);
  if(!target&&v.bothCameras===true&&FTR.num(v.motion,0)<.035)target="other";
  state.hearing.lastAction=now;state.hearing.holdUntil=now+p.hold;return {target:target};
};

// source: brain/headless/vision/attention.js
FTR.vision=function(input,prev,state,p,now,heard){
  var v=FTR.obj(input.vision),o=FTR.obj(prev.vision),side=v.state,dwell=FTR.num(v.dwellMs,0),epoch=FTR.num(v.cameraEpoch,0),since=now-dwell,age=FTR.num(v.frameAgeMs,999999);
  var active=(side==="front"||side==="rear")&&age<=4000;
  var last=FTR.num(o.lastInteresting,since),look=FTR.num(o.lastLook,0);
  if(o.side!==side||o.epoch!==epoch||last<since||last>now)last=since;
  if(look>now)look=0;
  if(active&&FTR.num(v.brightness,0)>.055&&FTR.num(v.brightness,0)<.96&&FTR.num(v.contrast,0)>.035&&FTR.num(v.motion,0)>p.motion)last=now;
  state.vision={side:side||"off",epoch:epoch,lastInteresting:last,lastLook:look};
  if(!active||v.bothCameras!==true||dwell<4000||look>0&&now-look<4000)return null;
  if(heard&&heard.target&&heard.target!==side){state.vision.lastLook=now;return {action:"look",arg:heard.target};}
  if(now<FTR.num(state.hearing.holdUntil,0))return null;
  if(dwell>=Math.max(p.min,p.max)||dwell>=p.min&&now-last>=p.idle){state.vision.lastLook=now;return {action:"look",arg:"other"};}
  return null;
};

// source: brain/headless/learning/observations.js
FTR.learn=function(input,prev,state){var old=FTR.obj(prev.learning),r=FTR.obj(FTR.obj(input.devices).result),stamp=FTR.num(r.completedAt,0),last=FTR.num(old.lastObservation,0),count=FTR.limit(old.samples||0,0,1000000);if(r.ok===true&&r.operation==="sensor.read"&&stamp>last){count=Math.min(1000000,count+1);last=stamp;}state.learning={samples:count,lastObservation:last};};

// source: brain/headless/personality/profile.js
FTR.personality={tone:"curioso, tranquilo y respetuoso",identity:"Soy {name}, tu robot de compañía."};

// source: brain/headless/speech/dialogue.js
FTR.reply=function(input){
  var q=String(input.text||"").toLowerCase().replace(/[áàä]/g,"a").replace(/[éèë]/g,"e").replace(/[íìï]/g,"i").replace(/[óòö]/g,"o").replace(/[úùü]/g,"u").replace(/[^a-z0-9ñ ]/g," ").replace(/ +/g," ").trim();
  if(q.indexOf("que puedes hacer")>=0||q.indexOf("que sabes hacer")>=0)return "Puedo observar, escuchar, recordar y consultar dispositivos compatibles que hayas autorizado.";
  if(q.indexOf("que aprendiste")>=0||q.indexOf("que has aprendido")>=0){var n=FTR.limit(FTR.obj(FTR.obj(input.state).learning).samples||0,0,1000000);return n>0?"He registrado "+n+" respuestas verificadas de sensores externos.":"Todavía no tengo observaciones confirmadas de sensores externos.";}
  return String(input.defaultReply||FTR.personality.identity.replace("{name}",String(input.name||"FUTUREO").slice(0,80))).slice(0,240);
};

// source: brain/headless/autonomy/step.js
function step(input){
  if(!input||input.event==="selftest")return {actions:[]};
  if(input.event==="voice")return {actions:[],reply:FTR.reply(input)};
  var prev=FTR.obj(input.state),state={schema:1,devices:{},vision:{},hearing:{},learning:{},lastAttention:0},actions=[],now=FTR.num(input.time,0),elapsed=FTR.num(input.elapsedMs,now),p=FTR.policy(input);
  var heard=FTR.hearing(input,prev,state,p,elapsed),look=FTR.vision(input,prev,state,p,elapsed,heard);
  if(look)actions.push(look);
  FTR.hardware(input,prev,state,actions,now);FTR.learn(input,prev,state);
  var e=FTR.obj(input.events),last=FTR.limit(prev.lastAttention||0,0,now);
  if(actions.length<4&&now-last>=15000&&(heard||Number(e["visual.motion"])>.08||Number(e["sound.level"])>.20)){actions.push({action:"curious",arg:""});last=now;}
  state.lastAttention=last;return {state:state,actions:actions.slice(0,4)};
}
