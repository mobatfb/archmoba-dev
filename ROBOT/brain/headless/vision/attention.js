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
