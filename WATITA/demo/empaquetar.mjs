// Empaqueta la versión editable para abrirla como un solo archivo en el teléfono.
import { readFileSync, writeFileSync } from 'node:fs';
const local = (ruta) => new URL(ruta, import.meta.url);
const leer = (ruta) => readFileSync(local(ruta), 'utf8');
const codigo = [];
const documento = leer('index.html')
  .replace(
    /<link rel="stylesheet" href="([^"]+)"\s*\/?>/g,
    (_, ruta) => '<style>\n' + leer(ruta) + '\n</style>',
  )
  .replace(/<script defer src="([^"]+)"><\/script>/g, (_, ruta) => {
    // Al quitar "src", "defer" deja de funcionar. Ejecutar después del contenido.
    codigo.push('<script>\n' + leer(ruta).replace(/<\/script/gi, '<\\/script') + '\n</script>');
    return '';
  })
  .replace(
    /src="(assets\/[^"]+\.png)"/g,
    (_, ruta) => 'src="data:image/png;base64,' + readFileSync(local(ruta)).toString('base64') + '"',
  )
  .replace('</body>', () => codigo.join('\n') + '\n</body>');

if (!codigo.length || /(?:src|href)="(?:src|assets)\//.test(documento)) {
  throw new Error('Quedaron recursos sin incluir. Revisa los enlaces de index.html.');
}

if (process.argv.includes('--check')) {
  if (leer('watita.html') !== documento) throw new Error('Regenera watita.html con node empaquetar.mjs');
  console.log('La copia portátil está al día.');
} else {
  writeFileSync(local('watita.html'), documento);
  console.log('Se generó watita.html.');
}
