// Bundles the offline speech model (Moonshine tiny, English, MIT) and the ONNX Runtime
// WebAssembly files into public/, so transcription works without a network connection.
// The files come from the npm registry at build time and are not committed to git.
import { execFileSync } from "node:child_process";
import { copyFileSync, existsSync, mkdirSync, rmSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const MODEL_DIR = join(root, "public", "models", "moonshine");
const ORT_DIR = join(root, "public", "ort");
const TGZ_URL = "https://registry.npmjs.org/@moonshine-ai/moonshine-js/-/moonshine-js-0.1.29.tgz";
const MODEL_FILES = ["encoder_model.onnx", "decoder_model_merged.onnx"];
const SRC_PREFIX = "package/dist/model/tiny/quantized";

if (!MODEL_FILES.every((f) => existsSync(join(MODEL_DIR, f)))) {
  const tmp = join(root, ".tmp-moonshine");
  mkdirSync(tmp, { recursive: true });
  execFileSync("curl", ["-fsSL", TGZ_URL, "-o", join(tmp, "moonshine.tgz")], { stdio: "inherit" });
  execFileSync("tar", ["-xzf", join(tmp, "moonshine.tgz"), "-C", tmp, SRC_PREFIX], { stdio: "inherit" });
  mkdirSync(MODEL_DIR, { recursive: true });
  for (const f of MODEL_FILES) copyFileSync(join(tmp, SRC_PREFIX, f), join(MODEL_DIR, f));
  rmSync(tmp, { recursive: true, force: true });
  console.log("moonshine model bundled into public/models/moonshine");
}

// onnxruntime-web: the single-thread WASM build needs no cross-origin isolation headers.
// The UMD script (ort.min.js) is loaded with a <script> tag at runtime. Bundling the ES
// build through webpack fails on its import.meta usage.
const ortSrc = join(root, "node_modules", "onnxruntime-web", "dist");
mkdirSync(ORT_DIR, { recursive: true });
for (const f of ["ort.min.js", "ort-wasm-simd-threaded.wasm", "ort-wasm-simd-threaded.mjs"]) {
  copyFileSync(join(ortSrc, f), join(ORT_DIR, f));
}
console.log("onnxruntime-web wasm copied into public/ort");
