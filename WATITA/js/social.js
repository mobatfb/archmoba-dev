function setupWatitaSocial(initial, token, initialAccount) {
  let state=initial||{},account=initialAccount?.id||'',seenTimer,lastSeen;
  const callbacks=[],notify=()=>callbacks.forEach(fn=>fn(state));
  async function request(action,data={},actor=account,keepalive=false){
    const body=new FormData();for(const [k,v] of Object.entries({action,actor,...data}))body.append(k,v);
    const response=await fetch('index.php',{method:'POST',credentials:'same-origin',headers:{'X-Watita-Token':token,'Accept':'application/json'},body,keepalive});
    const result=await response.json();if(!response.ok||!result.ok)throw Error(result.error||'No se pudo completar la acción.');
    if(result.state&&actor===account){state=result.state;notify();}return result;
  }
  const refresh=()=>request('social_snapshot');
  function flush(){const item=lastSeen;lastSeen=null;if(item)request('social_seen',{clip:item.clip},item.actor,true).catch(()=>{});}
  window.addEventListener('pagehide',flush);
  window.addEventListener('online',()=>refresh().catch(()=>{}));
  setInterval(()=>{if(!document.hidden&&account)refresh().catch(()=>{});},20000);
  return {get state(){return state;},get account(){return account;},onChange(fn){callbacks.push(fn);},request,refresh,
    setAccount(id){if(account!==id){clearTimeout(seenTimer);lastSeen=null;account=id||'';state={...state,following:[],followers:[],notifications:[],favorites:[],blocked:[],interests:{},last:''};notify();}return refresh();},
    seen(clip){if(!account||!clip)return;lastSeen={clip,actor:account};clearTimeout(seenTimer);seenTimer=setTimeout(flush,700);},
    randomBatch(){return Array.from(crypto.getRandomValues(new Uint8Array(16)),x=>x.toString(16).padStart(2,'0')).join('');}
  };
}