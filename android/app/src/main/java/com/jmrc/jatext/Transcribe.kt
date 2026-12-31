package com.jmrc.jatext

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URL
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * On-device transcription of voice notes. The model is Moonshine tiny (English, MIT),
 * bundled in the app's assets by scripts/fetch-moonshine.mjs --android, and runs with
 * ONNX Runtime. Audio is never sent to a server.
 */
object VoiceTranscriber {
    const val INAUDIBLE = "(Inaudible)"
    const val SONGS = "(Songs)"

    private const val SAMPLE_RATE = 16_000
    private const val LAYERS = 6
    private const val KV_HEADS = 8
    private const val HEAD_DIM = 36
    private const val DECODER_START = 1
    private const val EOS = 2
    private const val SILENCE_RMS = 0.004

    private class Engine(
        val env: OrtEnvironment,
        val encoder: OrtSession,
        val decoder: OrtSession,
        val vocab: List<String>,
    )

    private val lock = Mutex()
    private var engine: Engine? = null

    /** Downloads, decodes and transcribes one voice note. Resolves to the text or a label. */
    suspend fun transcribe(context: Context, url: String): String = withContext(Dispatchers.IO) {
        lock.withLock {
            val app = context.applicationContext
            val file = File(app.cacheDir, "transcribe-${UUID.randomUUID()}.m4a")
            try {
                URL(url).openStream().use { input -> file.outputStream().use { input.copyTo(it) } }
                val pcm = decodeTo16k(file)
                if (pcm.isEmpty() || isSilent(pcm)) return@withLock INAUDIBLE
                val e = loadEngine(app)
                val tokens = generate(e, pcm)
                val text = detokenize(e.vocab, tokens).trim()
                when {
                    text.none { it.isLetterOrDigit() } -> INAUDIBLE
                    looksLikeMusic(text) -> SONGS
                    else -> text
                }
            } finally {
                file.delete()
            }
        }
    }

    private fun loadEngine(app: Context): Engine {
        engine?.let { return it }
        val env = OrtEnvironment.getEnvironment()
        val options = OrtSession.SessionOptions()
        val encBytes = app.assets.open("moonshine/encoder_model.onnx").use { it.readBytes() }
        val decBytes = app.assets.open("moonshine/decoder_model_merged.onnx").use { it.readBytes() }
        val vocab = app.assets.open("moonshine/vocab.txt").bufferedReader(Charsets.UTF_8).use { it.readText() }
            .split('\n')
        val built = Engine(
            env = env,
            encoder = env.createSession(encBytes, options),
            decoder = env.createSession(decBytes, options),
            vocab = vocab,
        )
        engine = built
        return built
    }

    /** Decodes the recording (AAC in MP4) to mono 16 kHz float samples. */
    private fun decodeTo16k(file: File): FloatArray {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    format = f
                    break
                }
            }
            val audio = format ?: throw IllegalStateException("No audio track")
            extractor.selectTrack(trackIndex)
            val codec = MediaCodec.createDecoderByType(audio.getString(MediaFormat.KEY_MIME)!!)
            codec.configure(audio, null, null, 0)
            codec.start()

            var sampleRate = audio.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = audio.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val mono = SampleBuf()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            try {
                while (!outputDone) {
                    if (!inputDone) {
                        val inIndex = codec.dequeueInputBuffer(10_000)
                        if (inIndex >= 0) {
                            val buf = codec.getInputBuffer(inIndex)!!
                            val size = extractor.readSampleData(buf, 0)
                            if (size < 0) {
                                codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                    val outIndex = codec.dequeueOutputBuffer(info, 10_000)
                    if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val f = codec.outputFormat
                        sampleRate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    } else if (outIndex >= 0) {
                        val buf = codec.getOutputBuffer(outIndex)
                        if (buf != null && info.size > 0) {
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            val pcm = buf.slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val frames = pcm.remaining() / channels
                            for (f in 0 until frames) {
                                var sum = 0f
                                for (c in 0 until channels) sum += pcm.get(f * channels + c)
                                mono.add(sum / channels / 32768f)
                            }
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                    }
                }
            } finally {
                codec.stop()
                codec.release()
            }
            return resample(mono.toArray(), sampleRate)
        } finally {
            extractor.release()
        }
    }

    /** Linear resampling to 16 kHz. */
    private fun resample(src: FloatArray, rate: Int): FloatArray {
        if (src.isEmpty() || rate == SAMPLE_RATE) return src
        val outLen = ((src.size.toLong() * SAMPLE_RATE) / rate).toInt()
        val out = FloatArray(outLen)
        val step = rate.toDouble() / SAMPLE_RATE
        val last = src.size - 1
        for (i in 0 until outLen) {
            val pos = i * step
            val idx = pos.toInt()
            val frac = (pos - idx).toFloat()
            val a = src[minOf(idx, last)]
            val b = src[minOf(idx + 1, last)]
            out[i] = a + (b - a) * frac
        }
        return out
    }

    private fun isSilent(pcm: FloatArray): Boolean {
        var sum = 0.0
        for (v in pcm) sum += v * v
        return Math.sqrt(sum / maxOf(1, pcm.size)) < SILENCE_RMS
    }

    /** Greedy decoding with the KV cache, the same loop as the web build. */
    private fun generate(e: Engine, pcm: FloatArray): List<Int> {
        val env = e.env
        val maxLen = (pcm.size.toDouble() / SAMPLE_RATE * 6).toInt()
        val tokens = ArrayList<Int>()
        tokens.add(DECODER_START)

        val audioTensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(pcm), longArrayOf(1, pcm.size.toLong()))
        var encoderHidden: OnnxTensor? = null
        var past = HashMap<String, OnnxTensor>()
        try {
            encoderHidden = e.encoder.run(mapOf("input_values" to audioTensor)).use { encOut ->
                copyTensor(env, encOut.get("last_hidden_state").get() as OnnxTensor)
            }
            for (i in 0 until LAYERS) for (a in listOf("decoder", "encoder")) for (b in listOf("key", "value")) {
                past["past_key_values.$i.$a.$b"] = OnnxTensor.createTensor(
                    env, FloatBuffer.allocate(0), longArrayOf(0, KV_HEADS.toLong(), 1, HEAD_DIM.toLong()),
                )
            }

            var inputIds = longArrayOf(DECODER_START.toLong())
            for (step in 0 until maxLen) {
                val idsTensor = OnnxTensor.createTensor(
                    env, LongBuffer.wrap(inputIds), longArrayOf(1, inputIds.size.toLong()),
                )
                val cacheTensor = OnnxTensor.createTensor(env, booleanArrayOf(step > 0))
                val inputs = HashMap<String, OnnxTensor>(past)
                inputs["input_ids"] = idsTensor
                inputs["encoder_hidden_states"] = encoderHidden!!
                inputs["use_cache_branch"] = cacheTensor

                val next = HashMap<String, OnnxTensor>()
                var nextToken = EOS
                try {
                    e.decoder.run(inputs).use { result ->
                        val logits = result.get("logits").get() as OnnxTensor
                        nextToken = argMax(logits.floatBuffer)
                        for (i in 0 until LAYERS) for (a in listOf("decoder", "encoder")) for (b in listOf("key", "value")) {
                            val pastName = "past_key_values.$i.$a.$b"
                            // Step 0 fills every cache. Later steps refresh only the decoder caches.
                            next[pastName] = if (step == 0 || a == "decoder") {
                                copyTensor(env, result.get("present.$i.$a.$b").get() as OnnxTensor)
                            } else {
                                past.getValue(pastName)
                            }
                        }
                    }
                } finally {
                    idsTensor.close()
                    cacheTensor.close()
                }
                // Replaced caches are freed; encoder caches are reused and stay alive.
                for ((name, t) in past) {
                    if (step == 0 || name.contains(".decoder.")) t.close()
                }
                past = next

                tokens.add(nextToken)
                if (nextToken == EOS) break
                inputIds = longArrayOf(nextToken.toLong())
            }
        } finally {
            audioTensor.close()
            encoderHidden?.close()
            past.values.forEach { it.close() }
        }
        return tokens
    }

    private fun argMax(values: FloatBuffer): Int {
        var best = 0
        var bestValue = Float.NEGATIVE_INFINITY
        for (i in 0 until values.limit()) {
            val v = values.get(i)
            if (v > bestValue) {
                bestValue = v
                best = i
            }
        }
        return best
    }

    private fun copyTensor(env: OrtEnvironment, t: OnnxTensor): OnnxTensor {
        val fb = t.floatBuffer.duplicate()
        val arr = FloatArray(fb.remaining())
        fb.get(arr)
        return OnnxTensor.createTensor(env, FloatBuffer.wrap(arr), t.info.shape)
    }

    /** Llama-style detokenizer: byte tokens, ▁ as space, no leading BOS or space. */
    private fun detokenize(vocab: List<String>, ids: List<Int>): String {
        val bytes = ByteArrayOutputStream()
        val start = if (ids.isNotEmpty() && ids[0] == DECODER_START) 1 else 0
        val space = vocab.getOrNull(29871) ?: "\u2581"
        for (i in start until ids.size) {
            if (ids[i] == EOS) break
            val piece = vocab.getOrNull(ids[i]) ?: continue
            if (piece.length == 6 && piece.startsWith("<0x") && piece.endsWith(">")) {
                bytes.write(piece.substring(3, 5).toInt(16))
            } else {
                bytes.write(piece.toByteArray(Charsets.UTF_8))
            }
        }
        var text = String(bytes.toByteArray(), Charsets.UTF_8).split(space).joinToString(" ")
        if (text.startsWith(" ")) text = text.substring(1)
        return text
    }

    /** A repeated phrase or a very small vocabulary: typical of music, not speech. */
    private fun looksLikeMusic(text: String): Boolean {
        val words = text.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.size < 8) return false
        if (words.toSet().size.toDouble() / words.size < 0.3) return true
        val counts = HashMap<String, Int>()
        for (i in 0 until words.size - 2) {
            val tri = words.subList(i, i + 3).joinToString(" ")
            val n = (counts[tri] ?: 0) + 1
            counts[tri] = n
            if (n >= 4) return true
        }
        return false
    }
}

/** Growable float list for decoded samples. */
private class SampleBuf {
    private var data = FloatArray(1 shl 16)
    private var size = 0

    fun add(v: Float) {
        if (size == data.size) data = data.copyOf(size * 2)
        data[size++] = v
    }

    fun toArray(): FloatArray = data.copyOf(size)
}

/** Saved transcripts, kept on this device per message. */
object Transcripts {
    private const val PREFS = "jatext-transcripts"
    private const val KEY = "all"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context): Map<String, String> = try {
        val json = JSONObject(prefs(context).getString(KEY, "{}") ?: "{}")
        val out = HashMap<String, String>()
        val keys = json.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            out[k] = json.optString(k)
        }
        out
    } catch (e: Exception) {
        emptyMap()
    }

    fun save(context: Context, messageId: String, text: String) {
        val p = prefs(context)
        val json = try {
            JSONObject(p.getString(KEY, "{}") ?: "{}")
        } catch (e: Exception) {
            JSONObject()
        }
        json.put(messageId, text)
        p.edit().putString(KEY, json.toString()).apply()
    }
}
