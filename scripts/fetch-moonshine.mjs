// Bundles the offline speech model (Moonshine tiny, English, MIT) for the apps.
//
//   node scripts/fetch-moonshine.mjs            web: public/models/moonshine + public/ort (prebuild)
//   node scripts/fetch-moonshine.mjs --android  Android: app assets moonshine/ (run in CI before Gradle)
//
// The files come from the npm registry at build time and are not committed to git.
import { execFileSync } from "node:child_process";
import { copyFileSync, existsSync, mkdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const ANDROID = process.argv.includes("--android");
const WEB_MODEL_DIR = join(root, "public", "models", "moonshine");
const ANDROID_ASSET_DIR = join(root, "android", "app", "src", "main", "assets", "moonshine");
const ORT_DIR = join(root, "public", "ort");
const TMP = join(root, ".tmp-moonshine");
const MOONSHINE_TGZ = "https://registry.npmjs.org/@moonshine-ai/moonshine-js/-/moonshine-js-0.1.29.tgz";
// The tokenizer's vocabulary ships inside this package; the Android app needs it as a plain file.
const LLAMA_TOKENIZER_TGZ = "https://registry.npmjs.org/llama-tokenizer-js/-/llama-tokenizer-js-1.2.2.tgz";
const MODEL_FILES = ["encoder_model.onnx", "decoder_model_merged.onnx"];
const SRC_PREFIX = "package/dist/model/tiny/quantized";

function download(url, dest) {
  execFileSync("curl", ["-fsSL", url, "-o", dest], { stdio: "inherit" });
}

// Downloads the model once into TMP and returns the directory holding the ONNX files.
function fetchModel() {
  const modelDir = join(TMP, "model");
  if (MODEL_FILES.every((f) => existsSync(join(modelDir, f)))) return modelDir;
  mkdirSync(TMP, { recursive: true });
  download(MOONSHINE_TGZ, join(TMP, "moonshine.tgz"));
  execFileSync("tar", ["-xzf", join(TMP, "moonshine.tgz"), "-C", TMP, SRC_PREFIX], { stdio: "inherit" });
  mkdirSync(modelDir, { recursive: true });
  for (const f of MODEL_FILES) copyFileSync(join(TMP, SRC_PREFIX, f), join(modelDir, f));
  return modelDir;
}

if (ANDROID) {
  const modelDir = fetchModel();
  mkdirSync(ANDROID_ASSET_DIR, { recursive: true });
  for (const f of MODEL_FILES) copyFileSync(join(modelDir, f), join(ANDROID_ASSET_DIR, f));

  // Vocabulary: the package stores it as base64 UTF-8 text, one token per line.
  download(LLAMA_TOKENIZER_TGZ, join(TMP, "llama.tgz"));
  execFileSync("tar", ["-xzf", join(TMP, "llama.tgz"), "-C", TMP, "package/llama-tokenizer.js"], { stdio: "inherit" });
  const src = readFileSync(join(TMP, "package", "llama-tokenizer.js"), "utf8");
  const match = src.match(/const llama_vocab_base64 = "([A-Za-z0-9+/=]+)"/);
  if (!match) throw new Error("vocabulary not found in llama-tokenizer-js");
  const vocab = Buffer.from(match[1], "base64");
  if (vocab.toString("utf8").split("\n").length !== 32000) throw new Error("unexpected vocabulary size");
  writeFileSync(join(ANDROID_ASSET_DIR, "vocab.txt"), vocab);

  rmSync(TMP, { recursive: true, force: true });
  console.log("moonshine model and vocabulary bundled into android assets");
} else {
  if (!MODEL_FILES.every((f) => existsSync(join(WEB_MODEL_DIR, f)))) {
    const modelDir = fetchModel();
    mkdirSync(WEB_MODEL_DIR, { recursive: true });
    for (const f of MODEL_FILES) copyFileSync(join(modelDir, f), join(WEB_MODEL_DIR, f));
    console.log("moonshine model bundled into public/models/moonshine");
  }

  // onnxruntime-web UMD build and its WASM. The page loads ort.min.js with a script tag;
  // bundling the ES build through webpack fails on its import.meta usage.
  const ortSrc = join(root, "node_modules", "onnxruntime-web", "dist");
  mkdirSync(ORT_DIR, { recursive: true });
  for (const f of ["ort.min.js", "ort-wasm-simd-threaded.wasm", "ort-wasm-simd-threaded.mjs"]) {
    copyFileSync(join(ortSrc, f), join(ORT_DIR, f));
  }
  rmSync(TMP, { recursive: true, force: true });
  console.log("onnxruntime-web wasm copied into public/ort");
}
