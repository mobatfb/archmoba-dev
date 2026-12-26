// FUTUREO SMART STREAM v3 · Equilibrado. La base se conserva sin alteraciones.
// Cada actualización describe el estado completo respecto a esa base.
export const FPS = 15;
export const BURST = 3 * FPS;
export const MAX_PACKET = 32 + 2 + 256 * 3 + 180000;
const FULL = 0, RGB = 1, PALETTE = 2, REGION = 3, HOLD = 4;
const FS30 = 0x46533330;
function check(ok) {
  if (!ok) throw new Error('Paquete FUTUREO SMART STREAM no válido');
}

async function jpeg(data, width, height) {
  check(data.length > 2 && data.length <= 180000 && data[0] === 255 && data[1] === 216);
  const bitmap = await createImageBitmap(new Blob([data],{type:'image/jpeg'}));
  if (bitmap.width !== width || bitmap.height !== height) {
    bitmap.close();
    throw new Error('Tamaño JPEG incorrecto');
  }
  return bitmap;
}

export function smartDecoder() {
  const base = document.createElement('canvas'), frame = document.createElement('canvas');
  const source = base.getContext('2d',{alpha:false,willReadFrequently:true});
  const output = frame.getContext('2d',{alpha:false});
  let baseId = 0, palette, original, pixels;
  function reset() {
    baseId = 0;
    original = pixels = palette = null;
    frame.width = base.width = 0;
  }
  async function decode(bytes, present, signal) {
    const header = new DataView(bytes);
    check(bytes.byteLength >= 32 && bytes.byteLength <= MAX_PACKET && header.getUint32(0) === FS30);
    const kind = header.getUint8(4), flags = header.getUint8(5);
    const width = header.getUint16(6), height = header.getUint16(8);
    const seq = header.getUint32(10), ref = header.getUint32(14);
    const fps = header.getUint16(28), count = header.getUint16(30);
    check(flags === 2 && kind <= HOLD && fps === FPS && seq && ref);
    check(width > 0 && width <= 480 && height > 0 && height <= 270);
    const data = new Uint8Array(bytes,32);
    if (kind === FULL) {
      check(ref === seq && count > 0 && count <= 256 && data.length > 2 + 3*count);
      check(header.getUint16(32) === count);
      const end = 2 + 3*count;
      const bitmap = await jpeg(data.subarray(end),width,height);
      try {
        if (signal.aborted) return;
        if (base.width !== width || base.height !== height) {
          base.width = frame.width = width;
          base.height = frame.height = height;
        }
        source.drawImage(bitmap,0,0);
        palette = data.slice(2,end);
        original = pixels = null;
        baseId = seq;
        return present ? base : null;
      } finally {
        bitmap.close();
      }
    }
    // Si una lectura contiene varios paquetes, basta la última actualización,
    // pero antes hay que conservar todos los cambios de base.
    if (!present) return null;
    check(ref === baseId && width === base.width && height === base.height);
    if (kind === HOLD) {
      check(count === 0 && !data.length);
      return base;
    }
    if (kind === REGION) {
      check(count === 1 && data.length > 8);
      const x = header.getUint16(32), y = header.getUint16(34);
      const w = header.getUint16(36), h = header.getUint16(38);
      check(w > 0 && h > 0 && x+w <= width && y+h <= height);
      const bitmap = await jpeg(data.subarray(8),w,h);
      try {
        if (signal.aborted) return;
        output.drawImage(base,0,0);
        output.drawImage(bitmap,x,y);
        return frame;
      } finally {
        bitmap.close();
      }
    }
    const length = width*height, address = length <= 65535 ? 2 : 3;
    check((kind === PALETTE || kind === RGB) && count > 0 && count <= 7000);
    check(data.length === count * (address + (kind === RGB ? 3 : 1)));
    if (!original) {
      original = source.getImageData(0,0,width,height).data;
      pixels = output.createImageData(width,height);
    }
    const rgba = pixels.data;
    rgba.set(original);
    for (let i = 0; i < data.length;) {
      let pos = data[i++] * 256 + data[i++];
      if (address === 3) pos = pos * 256 + data[i++];
      check(pos < length);
      const dest = pos * 4;
      if (kind === RGB) {
        rgba[dest] = data[i++];
        rgba[dest+1] = data[i++];
        rgba[dest+2] = data[i++];
      } else {
        const p = data[i++] * 3;
        check(p+2 < palette.length);
        rgba[dest] = palette[p];
        rgba[dest+1] = palette[p+1];
        rgba[dest+2] = palette[p+2];
      }
    }
    output.putImageData(pixels,0,0);
    return frame;
  }
  return {decode,reset,get baseId() { return baseId; }};
}
