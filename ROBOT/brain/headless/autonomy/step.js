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
