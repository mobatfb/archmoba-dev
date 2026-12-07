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
