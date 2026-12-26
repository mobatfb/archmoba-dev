// Vista de texto de Office y listado ZIP. Nunca se ejecuta ni se inserta
// HTML procedente del documento. Limitar también el tamaño descomprimido.
export async function documentText(type,blob) {
  const data = new Uint8Array(await blob.arrayBuffer()), view = new DataView(data.buffer);
  const word = n => view.getUint16(n,true), dword = n => view.getUint32(n,true);
  const requireValid = ok => { if (!ok) throw new Error('Documento protegido, incompleto o no compatible.'); };
  let end = data.length - 22, budget = 6000000;
  while (end >= Math.max(0,data.length-65557) && dword(end) !== 0x06054b50) end--;
  requireValid(end >= Math.max(0,data.length-65557) && end+22+word(end+20)===data.length);
  const entries = new Map(), decode = new TextDecoder();
  let at = dword(end+16);
  const count = word(end+10);
  requireValid(count <= 10000);
  for (let i=0;i<count;i++) {
    requireValid(at+46 <= end && dword(at) === 0x02014b50);
    const n = word(at+28);
    requireValid(n <= 4096 && at+46+n <= end);
    const name = decode.decode(data.subarray(at+46,at+46+n));
    entries.set(name,{method:word(at+10),size:dword(at+24),length:dword(at+20),start:dword(at+42),flags:word(at+8)});
    at += 46+n+word(at+30)+word(at+32);
  }
  if (type==='zip') return Array.from(entries.keys()).join('\n') || 'Archivo ZIP vacío.';
  async function xml(name) {
    const item = entries.get(name);
    requireValid(item && !(item.flags & 1) && item.start+30<=end && dword(item.start)===0x04034b50);
    const start = item.start+30+word(item.start+26)+word(item.start+28);
    requireValid(start+item.length<=end && [0,8].includes(item.method));
    if (item.size>budget) throw new Error('El contenido descomprimido es demasiado grande para la vista previa.');
    let stream = blob.slice(start,start+item.length).stream();
    if (item.method===8) {
      try { stream = stream.pipeThrough(new DecompressionStream('deflate-raw')); }
      catch { throw new Error('Este navegador no puede previsualizar documentos de Office.'); }
    }
    const reader = stream.getReader(), out = new Uint8Array(item.size);
    let written = 0;
    for (;;) {
      const {done,value} = await reader.read();
      if (done) break;
      if (written+value.length>item.size) { await reader.cancel(); requireValid(false); }
      out.set(value,written);
      written += value.length;
    }
    budget -= written;
    const src = decode.decode(out);
    requireValid(written===item.size && !/<!DOCTYPE|<!ENTITY/i.test(src));
    const doc = new DOMParser().parseFromString(src,'application/xml');
    requireValid(!doc.querySelector('parsererror'));
    return doc;
  }
  const nodes = (doc,tag) => Array.from(doc.getElementsByTagNameNS('*',tag));
  const text = el => nodes(el,'t').map(t=>t.textContent).join('');
  const paragraphs = doc => nodes(doc,'p').map(text).join('\n');
  const trim = s => s.length>200000 ? s.slice(0,200000)+'\n… Vista parcial.' : s || 'Sin texto visible.';
  if (type==='docx') return trim(paragraphs(await xml('word/document.xml')));
  const slides = type==='pptx';
  const match = slides ? /^ppt\/slides\/slide\d+\.xml$/ : /^xl\/worksheets\/sheet\d+\.xml$/;
  const files = Array.from(entries.keys()).filter(n=>match.test(n)).sort((a,b)=>a.localeCompare(b,'es',{numeric:true}));
  requireValid(files.length);
  const shared = !slides && entries.has('xl/sharedStrings.xml') ? nodes(await xml('xl/sharedStrings.xml'),'si').map(text) : [];
  let body = '';
  for (const [i,name] of files.entries()) {
    if (body.length>200000 || i>=50) { body += '\n… Vista parcial.'; break; }
    const doc = await xml(name);
    body += (slides?'Diapositiva ':'Hoja ')+(i+1)+'\n\n';
    if (slides) body += paragraphs(doc);
    else for (const row of nodes(doc,'row')) {
      const cells = nodes(row,'c').map(cell=>{
        const v = nodes(cell,'v')[0]?.textContent || '';
        const t = cell.getAttribute('t');
        const value = t==='s' ? shared[Number(v)] || '' : t==='inlineStr' ? text(cell) : v;
        return (cell.getAttribute('r') || '')+'  '+value.slice(0,2000);
      });
      for (const cell of cells) { body+=cell+'\t'; if (body.length>200000) break; }
      body+='\n';
      if (body.length>200000) break;
    }
    body+='\n\n';
  }
  return trim(body);
}
