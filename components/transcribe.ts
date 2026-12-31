// On-device transcription of voice notes. The model is Moonshine tiny (English, MIT),
// bundled into public/models/moonshine by scripts/fetch-moonshine.mjs, and runs in the
// browser with ONNX Runtime Web. Nothing is sent to a server.

const MODEL_BASE = "/models/moonshine";
const ORT_BASE = "/ort/";
const SAMPLE_RATE = 16000;
const NUM_LAYERS = 6;
const NUM_KV_HEADS = 8;
const HEAD_DIM = 36;
const DECODER_START = 1;
const EOS = 2;
const SILENCE_RMS = 0.004;

export const INAUDIBLE = "(Inaudible)";
export const SONGS = "(Songs)";

type Engine = {
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  ort: any;
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  enc: any;
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  dec: any;
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  tokenizer: any;
};

let engine: Promise<Engine> | null = null;

// Loads the bundled UMD build of ONNX Runtime Web from /ort/ once, outside webpack.
// eslint-disable-next-line @typescript-eslint/no-explicit-any
function loadOrtScript(): Promise<any> {
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  const existing = (window as any).ort;
  if (existing) return Promise.resolve(existing);
  return new Promise((resolve, reject) => {
    const script = document.createElement("script");
    script.src = `${ORT_BASE}ort.min.js`;
    script.async = true;
    script.onload = () => {
      // eslint-disable-next-line @typescript-eslint/no-explicit-any
      const ort = (window as any).ort;
      if (ort) resolve(ort);
      else reject(new Error("ONNX Runtime did not load"));
    };
    script.onerror = () => reject(new Error("ONNX Runtime failed to load"));
    document.head.appendChild(script);
  });
}

function loadEngine(): Promise<Engine> {
  if (!engine) {
    engine = (async () => {
      const ort = await loadOrtScript();
      ort.env.wasm.wasmPaths = ORT_BASE;
      ort.env.wasm.numThreads = 1;
      const opts = { executionProviders: ["wasm"] };
      const [enc, dec] = await Promise.all([
        ort.InferenceSession.create(`${MODEL_BASE}/encoder_model.onnx`, opts),
        ort.InferenceSession.create(`${MODEL_BASE}/decoder_model_merged.onnx`, opts),
      ]);
      const tokenizerModule = await import("llama-tokenizer-js");
      const tokenizer = tokenizerModule.default ?? tokenizerModule;
      return { ort, enc, dec, tokenizer };
    })().catch((e) => {
      engine = null;
      throw e;
    });
  }
  return engine;
}

/** Decodes any browser-playable audio and returns mono 16 kHz samples. */
async function decodeTo16k(blob: Blob): Promise<Float32Array> {
  const ctx = new AudioContext();
  let buffer: AudioBuffer;
  try {
    buffer = await ctx.decodeAudioData(await blob.arrayBuffer());
  } finally {
    void ctx.close();
  }
  const frames = Math.max(1, Math.ceil(buffer.duration * SAMPLE_RATE));
  // Down-mixes to mono and resamples in one step.
  const offline = new OfflineAudioContext(1, frames, SAMPLE_RATE);
  const source = offline.createBufferSource();
  source.buffer = buffer;
  source.connect(offline.destination);
  source.start();
  const rendered = await offline.startRendering();
  return rendered.getChannelData(0);
}

function isSilent(pcm: Float32Array): boolean {
  let sum = 0;
  for (let i = 0; i < pcm.length; i++) sum += pcm[i] * pcm[i];
  return Math.sqrt(sum / Math.max(1, pcm.length)) < SILENCE_RMS;
}

function argMax(values: Float32Array): number {
  let best = 0;
  let bestValue = -Infinity;
  for (let i = 0; i < values.length; i++) {
    if (values[i] > bestValue) {
      bestValue = values[i];
      best = i;
    }
  }
  return best;
}

/** Greedy decoding with the KV cache, the same loop Moonshine uses. */
async function generateTokens(e: Engine, pcm: Float32Array): Promise<number[]> {
  const { ort, enc, dec } = e;
  const maxLen = Math.trunc((pcm.length / SAMPLE_RATE) * 6);
  const encOut = await enc.run({
    input_values: new ort.Tensor("float32", pcm, [1, pcm.length]),
  });
  const hidden = encOut.last_hidden_state;

  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  let past: Record<string, any> = {};
  for (let i = 0; i < NUM_LAYERS; i++) {
    for (const a of ["decoder", "encoder"]) {
      for (const b of ["key", "value"]) {
        past[`past_key_values.${i}.${a}.${b}`] = new ort.Tensor(
          "float32",
          new Float32Array(0),
          [0, NUM_KV_HEADS, 1, HEAD_DIM]
        );
      }
    }
  }

  const tokens: number[] = [DECODER_START];
  let inputIds: number[] = [DECODER_START];
  for (let step = 0; step < maxLen; step++) {
    const out = await dec.run({
      input_ids: new ort.Tensor(
        "int64",
        BigInt64Array.from(inputIds.map((id) => BigInt(id))),
        [1, inputIds.length]
      ),
      encoder_hidden_states: hidden,
      use_cache_branch: new ort.Tensor("bool", [step > 0], [1]),
      ...past,
    });
    const next = argMax(out.logits.data as Float32Array);
    tokens.push(next);
    if (next === EOS) break;
    inputIds = [next];

    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    const present: any[] = Object.entries(out)
      .filter(([k]) => k.includes("present"))
      .map(([, v]) => v);
    // Step 0 fills every cache; later steps only refresh the decoder caches.
    Object.keys(past).forEach((k, idx) => {
      if (step === 0 || k.includes("decoder")) past[k] = present[idx];
    });
  }
  return tokens;
}

/** A repeated phrase or a very small vocabulary: typical of music, not speech. */
function looksLikeMusic(text: string): boolean {
  const words = text.toLowerCase().split(/\s+/).filter(Boolean);
  if (words.length < 8) return false;
  const unique = new Set(words).size;
  if (unique / words.length < 0.3) return true;
  const counts = new Map<string, number>();
  for (let i = 0; i + 2 < words.length; i++) {
    const tri = words.slice(i, i + 3).join(" ");
    const n = (counts.get(tri) ?? 0) + 1;
    counts.set(tri, n);
    if (n >= 4) return true;
  }
  return false;
}

/** Transcribes a recorded voice note on this device. Resolves to the text or a label. */
export async function transcribeVoiceNote(blob: Blob): Promise<string> {
  const pcm = await decodeTo16k(blob);
  if (pcm.length === 0 || isSilent(pcm)) return INAUDIBLE;
  const e = await loadEngine();
  const tokens = await generateTokens(e, pcm);
  const text = String(e.tokenizer.decode(tokens.slice(0, -1))).trim();
  if (!text || /^[\W_]*$/.test(text)) return INAUDIBLE;
  if (looksLikeMusic(text)) return SONGS;
  return text;
}
