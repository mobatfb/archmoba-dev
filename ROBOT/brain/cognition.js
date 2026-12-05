/* Brain core: learned prototypes, multimodal associations, policy and memory.
   No vocabulary or pretrained language model. Labels are acquired from examples. */
(function(root,factory){const api=factory();if(typeof module!=="undefined"&&module.exports)module.exports=api;else root.RobotCognition=api;})(typeof globalThis!=="undefined"?globalThis:this,function(){
"use strict";
const clamp=(v,a,b)=>Math.min(b,Math.max(a,v));
const has=(o,k)=>Object.prototype.hasOwnProperty.call(o,k);
const safeKey=k=>!["__proto__","constructor","prototype"].includes(String(k));
function vector(v){return Array.isArray(v)&&v.length>0&&v.length<=512&&v.every(Number.isFinite)?v.map(x=>clamp(x,0,1)):null;}
function distance(a,b){if(!a||!b||a.length!==b.length)return Infinity;return Math.sqrt(a.reduce((s,x,i)=>s+(x-b[i])**2,0)/a.length);}
function initial(){return {schema:1,next:1,concepts:[],links:{},skills:[],preferences:{},policy:{},transitions:{},body:{},events:0,curiosity:0,previous:"",goals:[],settings:{autonomy:false,vision:false,audio:false},appearance:{},lastAction:""};}
class Brain {
 constructor(raw){this.s=raw&&raw.schema===1&&Array.isArray(raw.concepts)?Object.assign(initial(),raw):initial();}
 snapshot(){return JSON.parse(JSON.stringify(this.s));}
 observe(modality,input,label="",stamp=Date.now()){
  const v=vector(input);if(!v||!["vision","audio","touch","sensor"].includes(modality))return null;
  let best=null,d=Infinity;for(const c of this.s.concepts){if(c.modality===modality){let n=distance(c.mean,v);if(n<d){d=n;best=c;}}}
  const threshold=modality==="audio"?.17:.14;
  const novelty=Number.isFinite(d)?clamp(d/threshold,0,2):2;
  if(!best||d>threshold){
   if(this.s.concepts.length>=256){const same=this.s.concepts.filter(c=>c.modality===modality&&c.mean.length===v.length);if(!same.length)return null;best=same.sort((a,b)=>distance(a.mean,v)-distance(b.mean,v))[0];d=distance(best.mean,v);}
   else {best={id:"c"+this.s.next++,modality,mean:v.slice(),count:0,labels:{},first:stamp,last:stamp,variance:0};this.s.concepts.push(best);}
  }
  const rate=1/Math.min(best.count+1,40);best.mean=best.mean.map((x,i)=>x+(v[i]-x)*rate);best.count++;best.last=stamp;best.variance=.9*best.variance+.1*(Number.isFinite(d)?d:0);
  label=String(label).trim().slice(0,100);if(label&&safeKey(label)){if(Object.keys(best.labels).length<20||has(best.labels,label))best.labels[label]=(best.labels[label]||0)+1;}
  this.s.events++;this.s.curiosity=.85*this.s.curiosity+.15*novelty;
  if(this.s.previous&&this.s.previous!==best.id){const key=this.s.previous+">"+best.id;if(Object.keys(this.s.transitions).length<2048||has(this.s.transitions,key))this.s.transitions[key]=(this.s.transitions[key]||0)+1;}
  this.s.previous=best.id;
  return {id:best.id,novelty,known:best.count>1,label:this.label(best),count:best.count};
 }
 label(c){const pair=Object.entries(c.labels||{}).sort((a,b)=>b[1]-a[1])[0];return pair?pair[0]:"";}
 recognize(modality,input){const v=vector(input);if(!v)return null;const list=this.s.concepts.filter(c=>c.modality===modality).map(c=>({c,d:distance(c.mean,v)})).sort((a,b)=>a.d-b.d);if(!list.length||list[0].d>(modality==="audio"?.19:.16))return null;const {c,d}=list[0];return{id:c.id,label:this.label(c),distance:d,count:c.count};}
 connect(a,b,weight=1){if(!a||!b||a===b||!this.s.concepts.some(c=>c.id===a)||!this.s.concepts.some(c=>c.id===b))return false;const key=[a,b].sort().join(":");if(!has(this.s.links,key)&&Object.keys(this.s.links).length>=2048)return false;this.s.links[key]=clamp((this.s.links[key]||0)+weight,0,100);return true;}
 related(id){return Object.entries(this.s.links).filter(([k])=>k.split(":").includes(id)).map(([k,w])=>({id:k.split(":").find(x=>x!==id),weight:w})).sort((a,b)=>b.weight-a.weight);}
 predict(id){const r=Object.entries(this.s.transitions).filter(([k])=>k.startsWith(id+">")).map(([k,n])=>({id:k.split(">")[1],count:n})).sort((a,b)=>b.count-a.count);const sum=r.reduce((s,x)=>s+x.count,0);return r.slice(0,5).map(x=>({...x,probability:x.count/sum}));}
 teachSkill(label,stimulus,steps){label=String(label).trim().slice(0,100);if(!label||!Array.isArray(steps)||!steps.length||steps.length>20)return false;let clean=steps.map(s=>({kind:String(s.kind),value:s.value}));if(clean.some(s=>!["appearance","tone","rest"].includes(s.kind)))return false;let old=this.s.skills.find(s=>s.label===label);if(old){old.steps=clean;old.stimulus=stimulus;old.trials++;}else if(this.s.skills.length<100)this.s.skills.push({label,stimulus,steps:clean,trials:1,reward:0});else return false;return true;}
 feedback(label,value){const a=String(label).slice(0,100),r=clamp(Number(value)||0,-1,1);if(!safeKey(a))return;if(!has(this.s.preferences,a)&&Object.keys(this.s.preferences).length>=128)return;const old=this.s.preferences[a]||{count:0,value:0};old.count++;old.value+=(r-old.value)/old.count;this.s.preferences[a]=old;let skill=this.s.skills.find(x=>x.label===a);if(skill)skill.reward=old.value;}
 choose(context,actions,random=Math.random){if(!Array.isArray(actions)||!actions.length)return null;const key=String(context).slice(0,120);let map=this.s.policy[key]||{};const epsilon=.16;if(random()<epsilon)return actions[Math.floor(random()*actions.length)%actions.length];return actions.slice().sort((a,b)=>((map[b]||0)+(this.s.preferences[b]?.value||0))-((map[a]||0)+(this.s.preferences[a]?.value||0)))[0];}
 reward(context,action,value){context=String(context).slice(0,120);action=String(action).slice(0,80);if(!safeKey(context)||!safeKey(action))return;if(!has(this.s.policy,context)&&Object.keys(this.s.policy).length>=256)return;let map=this.s.policy[context]||(this.s.policy[context]={});map[action]=.8*(map[action]||0)+.2*clamp(Number(value)||0,-1,1);}
 body(profile){if(profile&&typeof profile==="object")this.s.body=JSON.parse(JSON.stringify(profile));}
 plan(label){let skill=this.s.skills.filter(s=>s.label.toLowerCase()===String(label).trim().toLowerCase()).sort((a,b)=>b.reward-a.reward)[0];return skill?JSON.parse(JSON.stringify(skill.steps)):[];}
}
// Base abstractions: goals, learned lexical associations and explainable relations.
Brain.prototype.goal=function(kind,priority=0.5){if(!["explore","rest","seek-help","practice","remember","review-body"].includes(kind))return false;const existing=this.s.goals.find(g=>g.kind===kind);if(existing)existing.priority=clamp(priority,0,1);else if(this.s.goals.length<16)this.s.goals.push({kind,priority:clamp(priority,0,1),time:Date.now()});return true;};
Brain.prototype.nextGoal=function(){return this.s.goals.slice().sort((a,b)=>b.priority-a.priority)[0]||null;};
Brain.prototype.finishGoal=function(kind){this.s.goals=this.s.goals.filter(g=>g.kind!==kind);};
Brain.prototype.lexicon=function(){return this.s.concepts.flatMap(c=>Object.entries(c.labels||{}).map(([word,count])=>({word,concept:c.id,modality:c.modality,count}))).sort((a,b)=>b.count-a.count);};
Brain.prototype.lookup=function(word){return this.lexicon().filter(x=>x.word.toLowerCase()===String(word).trim().toLowerCase());};
Brain.prototype.reinterpret=function(id){const c=this.s.concepts.find(x=>x.id===id);if(!c)return null;return{concept:id,label:this.label(c),relations:this.related(id).map(r=>{const other=this.s.concepts.find(x=>x.id===r.id);return {...r,label:other?this.label(other):""}}),prediction:this.predict(id)};};
return {Brain,distance,vector,initial};
});
