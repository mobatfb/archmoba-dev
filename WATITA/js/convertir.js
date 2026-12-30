// Solo se carga al recortar. La fuente se lee por fragmentos desde el dispositivo.
import { Input, ALL_FORMATS, BlobSource, Conversion, Output, BufferTarget,
  Mp4OutputFormat, WebMOutputFormat } from './mediabunny-1.27.0.js';

function duration(blob, signal) {
  signal.throwIfAborted();
  const video = document.createElement('video');
  const url = URL.createObjectURL(blob);
  video.preload = 'metadata';
  return new Promise((resolve, reject) => {
    const abort = () => { clear(); reject(Error('cancelado')); };
    const timer = setTimeout(abort, 12000);
    const clear = () => {
      clearTimeout(timer);
      signal.removeEventListener('abort', abort);
      video.onloadedmetadata = video.onerror = null;
      video.removeAttribute('src');
      video.load();
      URL.revokeObjectURL(url);
    };
    video.onloadedmetadata = () => { const n = video.duration; clear(); resolve(n); };
    video.onerror = () => { clear(); reject(Error('formato')); };
    signal.addEventListener('abort', abort, {once:true});
    video.src = url;
  });
}

export async function recortar(file, start, length, signal, progress, requiredFormat = '') {
  const blob = await encode(file, start, length, signal, progress, 0, requiredFormat);
  const n = await duration(blob, signal);
  // Los contenedores expresan la duración con la precisión de sus fotogramas.
  const withinRange = value => Number.isFinite(value) && Math.round(value * 10) / 10 >= (requiredFormat ? 3 : 5) && Math.round(value * 10) / 10 <= 10;
  if (withinRange(n) && Math.abs(length - n) < .12) return blob;
  // Algunos codificadores agregan un paquete de audio al final.
  if (n > 10 && n <= 10.15) {
    const fixed = await encode(file, start, length, signal, progress, n - 10 + .025, requiredFormat);
    const actual = await duration(fixed, signal);
    if (withinRange(actual) && Math.abs(length - actual) < .18) return fixed;
  }
  throw Error('duration');
}

async function encode(file, start, length, signal, progress, margin, requiredFormat) {
  if (length < (requiredFormat ? 3 : 5) || length > 10 || start < 0) throw Error('intervalo');
  const input = new Input({formats: ALL_FORMATS, source: new BlobSource(file)});
  try {
    const video = await input.getPrimaryVideoTrack();
    const audio = await input.getPrimaryAudioTrack();
    if (!video) throw Error('video');
    // En algunas grabaciones MP4 de MediaRecorder, VP9 llega sin nivel (00).
    // WebCodecs puede rechazar ese descriptor aunque el mismo video se reproduzca.
    const config = await video.getDecoderConfig();
    if (config?.codec.startsWith('vp09.00.00.08') && config.codedWidth * config.codedHeight <= 1280 * 720 &&
        typeof VideoDecoder !== 'undefined' && !await video.canDecode()) {
      const codec = config.codec.replace('vp09.00.00.', 'vp09.00.31.');
      const support = await VideoDecoder.isConfigSupported({...config, codec});
      if (support.supported) config.codec = codec;
    }
    const scale = Math.min(1, 1280 / Math.max(video.displayWidth, video.displayHeight));
    const even = x => Math.max(2, 2 * Math.round(x * scale / 2));
    // Algunas cámaras de Chromium generan MP4 con VP9 y no disponen de codificador AVC.
    const codecs = requiredFormat === 'mp4' ? ['avc', 'vp9'] : requiredFormat === 'webm' ? ['vp8'] : ['avc', 'vp8'];
    for (const codec of codecs) {
      const mp4 = codec !== 'vp8';
      signal.throwIfAborted();
      const target = new BufferTarget();
      const output = new Output({target, format: mp4 ? new Mp4OutputFormat() : new WebMOutputFormat()});
      let conversion;
      try { conversion = await Conversion.init({
        input, output, tags: {}, showWarnings: false,
        trim: {start:Math.max(0.000001, start), end: start + length - margin - (length > 5 && audio && !mp4 ? .025 : 0)},
        video: track => track !== video ? {discard:true} : {
          codec, bitrate: 1600000, frameRate: 30,
          width: even(video.displayWidth), height: even(video.displayHeight),
          fit:'contain', allowRotationMetadata:false, forceTranscode:true
        },
        audio: track => track !== audio ? {discard:true} : {
          codec: mp4 ? 'aac' : 'opus', sampleRate:48000,
          numberOfChannels:Math.min(2, audio.numberOfChannels), bitrate:96000, forceTranscode:true
        }
      }); } catch (error) {
        signal.throwIfAborted();
        if (codec === codecs[codecs.length - 1]) throw error;
        continue;
      }
      if (!conversion.isValid || !conversion.utilizedTracks.includes(video) ||
          (audio && !conversion.utilizedTracks.includes(audio))) continue;
      signal.throwIfAborted();
      const cancel = () => conversion.cancel().catch(() => {});
      signal.addEventListener('abort', cancel, {once:true});
      conversion.onProgress = progress;
      try {
        await conversion.execute();
        signal.throwIfAborted();
        return new Blob([target.buffer], {type:mp4 ? 'video/mp4' : 'video/webm'});
      } catch (error) {
        signal.throwIfAborted();
        if (codec === codecs[codecs.length - 1]) throw error;
        await conversion.cancel().catch(() => {});
      } finally { signal.removeEventListener('abort', cancel); }
    }
    throw Error('codec');
  } finally { input.dispose(); }
}
