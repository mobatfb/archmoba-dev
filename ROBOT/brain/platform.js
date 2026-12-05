/* Portable base interfaces. No arbitrary network or actuator execution. */
(function(root,factory){const api=factory();if(typeof module!=="undefined"&&module.exports)module.exports=api;else root.RobotPlatform=api;})(typeof globalThis!=="undefined"?globalThis:this,function(){
"use strict";
function prioritizeSources(sources,health){
 const score=u=>{const s=health&&health[u];if(!s)return 1e6;if(!s.ok)return 2e6;return Math.max(0,Math.min(60000,Number(s.latency)||0));};
 return [...new Set(Array.isArray(sources)?sources:[])].filter(u=>typeof u==="string"&&u.startsWith("https://")).sort((a,b)=>score(a)-score(b)).slice(0,16);
}
function selectCandidate(list,current){return (Array.isArray(list)?list:[]).filter(x=>x&&typeof x.id==="string"&&Number.isInteger(x.sequence)&&x.sequence>current).slice().sort((a,b)=>b.sequence-a.sequence||(a.latency||0)-(b.latency||0))[0]||null;}
const bodyTypes=Object.freeze(["android","terrestrial","aerial","aquatic","custom"]);
const safeModes=Object.freeze(["simulation","read-only"]);
class Body {
 constructor(profile){this.profile={schema:1,kind:bodyTypes.includes(profile?.kind)?profile.kind:"android",mode:safeModes.includes(profile?.mode)?profile.mode:"read-only",resources:[],calibration:{}};this.pose={x:0,y:0,z:0,heading:0};}
 discover(inventory){const rows=[];for(const k of ["cameras","usb","sensors","audio"]){for(const [i,d] of (Array.isArray(inventory?.[k])?inventory[k]:[]).entries())rows.push({id:k+":"+i,type:k,descriptor:d,mode:"read-only"});}this.profile.resources=rows.slice(0,256);return rows;}
 calibrate(key,values){if(typeof key!=="string"||!key||key.length>80||["__proto__","constructor","prototype"].includes(key)||!Array.isArray(values)||!values.every(Number.isFinite)||values.length>64)return false;this.profile.calibration[key]=values.slice();return true;}
 // Future real drivers must implement a native safety controller, owner grant and independent stop.
 // This method deliberately cannot move any physical actuator.
 simulate(action,value){if(this.profile.mode!=="simulation"||this.profile.kind==="android")return {ok:false,reason:"No actuator driver"};const v=Number(value);if(!Number.isFinite(v)||Math.abs(v)>1)return {ok:false,reason:"Out of simulation bounds"};switch(action){case"forward":this.pose.x+=v*Math.cos(this.pose.heading);this.pose.y+=v*Math.sin(this.pose.heading);break;case"turn":this.pose.heading+=v;break;case"altitude":if(!["aerial","aquatic"].includes(this.profile.kind))return {ok:false,reason:"No vertical capability"};this.pose.z+=v;break;case"stop":break;default:return {ok:false,reason:"Unsupported capability"};}return {ok:true,pose:{...this.pose}};}
}
function normalizeSensor(value){return Math.max(0,Math.min(1,.5+Math.atan(Number(value)||0)/Math.PI));}
function sensorVector(inventory){const entries=Object.entries(inventory||{}).sort(([a],[b])=>a.localeCompare(b));let v=[];for(const [,d] of entries)if(Array.isArray(d.values))v.push(...d.values.map(normalizeSensor));return v.slice(0,128);}
function compareFiles(items,query){const q=String(query||"").trim().toLowerCase();return (Array.isArray(items)?items:[]).filter(f=>[f.name,f.mime,f.preview].some(s=>String(s||"").toLowerCase().includes(q)));}
return {prioritizeSources,selectCandidate,Body,bodyTypes,sensorVector,compareFiles};
});
