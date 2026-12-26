// PCM mono a 16 kHz, bloques de 40 ms. No se devuelve sonido al micrófono.
class Voz extends AudioWorkletProcessor {
  constructor() {
    super();
    this.block = new Int16Array(640);
    this.pos = this.phase = this.sum = this.count = 0;
  }
  process(inputs) {
    const samples = inputs[0]?.[0];
    if (!samples) return true;
    for (const value of samples) {
      this.sum += value;
      this.count++;
      this.phase += 16000;
      if (this.phase < sampleRate) continue;
      this.phase -= sampleRate;
      this.block[this.pos++] = Math.round(Math.max(-1,Math.min(1,this.sum / this.count)) * 32767);
      this.sum = this.count = 0;
      if (this.pos === this.block.length) {
        this.port.postMessage(this.block,[this.block.buffer]);
        this.block = new Int16Array(640);
        this.pos = 0;
      }
    }
    return true;
  }
}
registerProcessor('amoc-voz',Voz);
