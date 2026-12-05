/* Intrinsic-motivation experiment planner. No pretrained language or human emotion classifier.
   Each reward comes from measured novelty, prediction results or completion of a bounded internal task. */
(function(root,factory){const api=factory();if(typeof module!=="undefined"&&module.exports)module.exports=api;else root.RobotAutonomy=api;})(typeof globalThis!=="undefined"?globalThis:this,function(){
"use strict";
const clamp=(x,a=0,b=1)=>Math.min(b,Math.max(a,Number.isFinite(x)?x:a));
const copy=x=>JSON.parse(JSON.stringify(x));
const kinds=["inspect","listen","predict","associate","design","signal","review"];
function fresh(){return {schema:1,observations:0,episodes:[],stats:{},last:{},edges:{},predictions:{tested:0,hits:0,error:0},activity:"observe",designs:0,sounds:0,cycles:0};}
function distance(a,b){if(!a||!b||a.length!==b.length)return 1;return Math.sqrt(a.reduce((s,x,i)=>s+(x-b[i])**2,0)/a.length);}
function can(k,c){switch(k){case"inspect":return !!c.vision;case"listen":return !!c.audio;case"predict":return !!c.predictable;case"associate":return !!c.multimodal;case"design":return !!c.hasVisual;case"signal":return !!c.canSignal;case"review":return !!c.hasMemory;default:return false;}}
class Explorer {
 constructor(saved){this.s=saved&&saved.schema===1?Object.assign(fresh(),saved):fresh();this.s.episodes=Array.isArray(this.s.episodes)?this.s.episodes.slice(-80):[];this.s.stats=this.s.stats||{};this.s.last=this.s.last||{};this.s.edges=this.s.edges||{};this.s.predictions=this.s.predictions||fresh().predictions;}
 snapshot(){return copy(this.s);}
 choose(c,now=Date.now()){
  if(c.paused||c.hidden)return "paused";
  if((c.battery>=0&&c.battery<=8)||(c.temp>=430))return "rest";
  if(c.awakeMs>=12*60*1000||c.idleMs>=4*60*1000)return "rest";
  let best=null,score=-Infinity;
  for(const k of kinds){if(!can(k,c))continue;const x=this.s.stats[k]||{trials:0,mean:.35,last:0};
   if(x.last&&now-x.last<(k==="signal"?120000:k==="design"?60000:10000))continue;
   const novelty=k==="inspect"?clamp(c.visualNovelty):k==="listen"?clamp(c.audioNovelty):k==="predict"?clamp(this.s.predictions.error):k==="associate"?clamp(c.crossNovelty):0.15;
   const ucb=.28*Math.sqrt(Math.log(2+this.s.cycles)/(1+x.trials));
   const recency=clamp((now-(x.last||0))/180000)*.18;
   const s=x.mean+ucb+novelty*.4+recency+(x.trials===0?.23:0);
   if(s>score){score=s;best=k;}
  }
  return best||"observe";
 }
 complete(kind,reward,details,now=Date.now()){
  if(!kinds.includes(kind))return;
  const x=this.s.stats[kind]||{trials:0,mean:0,last:0};x.trials++;x.mean+= (clamp(reward)-x.mean)/x.trials;x.last=now;this.s.stats[kind]=x;this.s.cycles++;this.s.activity=kind;
  this.s.episodes.push({kind,reward:Math.round(clamp(reward)*100)/100,time:now,details:details||{}});if(this.s.episodes.length>80)this.s.episodes.shift();
 }
 predicted(modality){
  const old=this.s.last[modality];if(!old)return null;const key=modality+":"+old.id+">";let top=null,n=0,total=0;for(const [k,v] of Object.entries(this.s.edges)){if(k.startsWith(key)){total+=v;if(v>n){n=v;top=k.slice(key.length);}}}return top?{id:top,probability:n/total}:null;
 }
 observe(modality,id,novelty,now=Date.now()){
  if(!["vision","audio","sensor","touch"].includes(modality)||typeof id!=="string"||!/^c\d+$/.test(id))return null;
  // Test on the next observation BEFORE updating the transition table.
  const expected=this.predicted(modality),old=this.s.last[modality],p=this.s.predictions;
  if(expected&&old&&now-old.time<=60000){p.tested++;if(expected.id===id)p.hits++;p.error=.85*p.error+.15*(expected.id===id?0:1);}
  if(old&&now-old.time<=60000){const key=modality+":"+old.id+">"+id;if(Object.prototype.hasOwnProperty.call(this.s.edges,key)||Object.keys(this.s.edges).length<2048)this.s.edges[key]=Math.min(100000,(this.s.edges[key]||0)+1);}
  this.s.last[modality]={id,time:now,novelty:clamp(novelty,0,2)};this.s.observations++;
  return expected?{expected:expected.id,actual:id,hit:expected.id===id}:null;
 }
 createDesign(feature,serial){
  // Recombine low-resolution statistics into an abstract, symmetric graphic, not a photo.
  if(!Array.isArray(feature)||feature.length<24)return null;
  const v=feature.slice(0,88).map(x=>clamp(x)),h=(v.slice(0,24).reduce((s,x,i)=>s+x*(i+1),0)*41+serial*47)%360;
  const colors=[hsl(h,.70,.48),hsl((h+42)%360,.62,.65),hsl((h+185)%360,.72,.49)];
  let cells=new Array(576).fill(null);
  for(let y=0;y<24;y++)for(let x=0;x<24;x++){let xx=Math.abs(x-11.5)/11.5,yy=Math.abs(y-11.5)/11.5;let f=v[(Math.floor(xx*7)+8*Math.floor(yy*7)+24)%v.length];if(Math.hypot(xx,yy)<.91&&(Math.sin((xx+yy)*7+serial*.7)+f*2>.7))cells[y*24+x]=colors[Math.min(2,Math.floor(f*3))];}
  return {cells,x:serial%2?.76:.24,y:.64,size:.16};
 }
}
function hsl(h,s,l){const f=n=>{const k=(n+h/30)%12,a=s*Math.min(l,1-l);return Math.round(255*(l-a*Math.max(-1,Math.min(k-3,9-k,1)))).toString(16).padStart(2,"0");};return "#"+f(0)+f(8)+f(4);}
return {Explorer,distance,clamp};
});
