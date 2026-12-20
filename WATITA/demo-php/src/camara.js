// Una toma silenciosa y privada. Nada se envía antes de completar los cinco segundos.
const Camara = (() => {
  let stream = null, grabador = null, fin = 0;
  const soporta = () => !!(window.isSecureContext && navigator.mediaDevices?.getUserMedia && window.MediaRecorder);
  function parar() {
    clearTimeout(fin);
    if (grabador && grabador.state !== 'inactive') grabador.stop();
    stream?.getTracks().forEach(t => t.stop());
    stream = grabador = null;
  }
  async function abrir(elemento) {
    if (!soporta()) throw new Error('La cámara requiere HTTPS y un navegador compatible.');
    const fuente = await navigator.mediaDevices.getUserMedia({
      audio: false,
      video: {
        facingMode: { ideal: 'environment' }, width: { ideal: 720 },
        height: { ideal: 1280 }, frameRate: { ideal: 24, max: 30 }
      }
    });
    if (!elemento.isConnected || document.hidden) {
      fuente.getTracks().forEach(t => t.stop());
      throw new Error('Cámara cerrada.');
    }
    stream = fuente;
    elemento.srcObject = fuente;
    elemento.muted = true;
    await elemento.play();
  }
  function grabar() {
    return new Promise((resolve, reject) => {
      const tipos = ['video/webm;codecs=vp8', 'video/webm', 'video/mp4'];
      const mimeType = tipos.find(t => MediaRecorder.isTypeSupported(t));
      const opciones = { videoBitsPerSecond: 1100000 };
      if (mimeType) opciones.mimeType = mimeType;
      const rec = grabador = new MediaRecorder(stream, opciones);
      const partes = [];
      let completo = false;
      rec.ondataavailable = ({data}) => { if (data.size) partes.push(data); };
      rec.onerror = () => reject(new Error('El navegador interrumpió la grabación.'));
      rec.onstop = () => {
        if (!completo || !partes.length) return reject(new Error('Toma interrumpida. Conservas el turno.'));
        resolve(new Blob(partes, { type: partes[0].type || rec.mimeType }));
      };
      rec.start();
      fin = setTimeout(() => {
        if (rec.state === 'recording') {
          completo = true;
          rec.stop();
        }
      }, 5000);
    });
  }
  return { abrir, grabar, parar, soporta };
})();
