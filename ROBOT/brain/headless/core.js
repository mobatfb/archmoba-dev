var FTR={};
FTR.obj=function(v){return v&&typeof v==="object"&&!Array.isArray(v)?v:{};};
FTR.num=function(v,d){var n=Number(v);return isFinite(n)?n:d;};
FTR.limit=function(v,l,h){return Math.max(l,Math.min(h,FTR.num(v,l)));};
FTR.fresh=function(now,at,ttl){return at>0&&now>=at&&now-at<=ttl;};
FTR.policy=function(input){var p=FTR.obj(input.policy);return {min:FTR.limit(p.visionDwell||12000,4000,120000),idle:FTR.limit(p.visionIdle||9000,3000,120000),max:FTR.limit(p.visionMax||45000,4000,300000),motion:FTR.limit(p.visionMotion||.038,.005,.3),level:FTR.limit(p.soundLevel||.13,.06,.9),confidence:FTR.limit(p.soundConfidence||.52,.52,.95),cooldown:FTR.limit(p.soundCooldown||3500,3000,120000),hold:FTR.limit(p.soundHold||8500,3000,120000),explore:p.soundExplore!==false};};
