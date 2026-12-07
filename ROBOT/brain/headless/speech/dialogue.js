FTR.reply=function(input){
  var q=String(input.text||"").toLowerCase().replace(/[áàä]/g,"a").replace(/[éèë]/g,"e").replace(/[íìï]/g,"i").replace(/[óòö]/g,"o").replace(/[úùü]/g,"u").replace(/[^a-z0-9ñ ]/g," ").replace(/ +/g," ").trim();
  if(q.indexOf("que puedes hacer")>=0||q.indexOf("que sabes hacer")>=0)return "Puedo observar, escuchar, recordar y consultar dispositivos compatibles que hayas autorizado.";
  if(q.indexOf("que aprendiste")>=0||q.indexOf("que has aprendido")>=0){var n=FTR.limit(FTR.obj(FTR.obj(input.state).learning).samples||0,0,1000000);return n>0?"He registrado "+n+" respuestas verificadas de sensores externos.":"Todavía no tengo observaciones confirmadas de sensores externos.";}
  return String(input.defaultReply||FTR.personality.identity.replace("{name}",String(input.name||"FUTUREO").slice(0,80))).slice(0,240);
};
