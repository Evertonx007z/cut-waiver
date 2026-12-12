package com.example.engine

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.example.model.CaptionStylePreset
import com.example.model.MediaType
import com.example.model.TimelineClip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.nio.ShortBuffer
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

@Serializable
data class OnnxModelStatus(
    val whisperDownloaded: Boolean = false,
    val whisperSizeMb: Float = 0f,
    val magicMaskDownloaded: Boolean = false,
    val magicMaskSizeMb: Float = 0f,
    val downloadedModelIds: Set<String> = emptySet(),
    val modelSizesMb: Map<String, Float> = emptyMap(),
    val activeTranscriptionModelId: String = "whisper_tiny_en"
)

data class TranscriptionModelSpec(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val approxSizeMb: Int,
    val multilingual: Boolean,
    val encoderUrls: List<String>,
    val decoderUrls: List<String>,
    val vocabUrls: List<String>,
    val expectedEncoderBytes: Long,
    val minEncoderBytes: Long,
    val expectedDecoderBytes: Long,
    val minDecoderBytes: Long
)

data class TranscriptionResult(
    val captions: List<TimelineClip>,
    val usedOnnx: Boolean,
    val errorMessage: String? = null
)

enum class OnnxModelBundle(val displayName: String, val approxSizeMb: Int) {
    WHISPER_TINY_INT8("Whisper-Tiny Speech Captions (FP16)", 48),
    MAGIC_MASK_U2NETP("Magic Subject Mask (U2Netp)", 5)
}

/**
 * On-Device ONNX Runtime engine with 4 selectable Whisper FP16/FP32 models & U2Netp matte:
 * - Whisper Tiny EN / Base EN / Tiny Multi / Base Multi (FP16 with FP32 mirrors — no unsupported ConvInteger(10) ops)
 * - Fast precomputed 201x400 trig tables for 80-bin Log-Mel Spectrograms + GPT-2 byte-level BPE UTF-8 decoding
 * - Sequential window chunking across full clip duration + full decoder past_key_values / use_cache_branch support
 * - U2Netp (~4.7MB) for Magic Subject foreground segmentation matte
 */
object OnnxSpeechAndMaskEngine {

    val WHISPER_MODELS: List<TranscriptionModelSpec> = listOf(
        TranscriptionModelSpec(
            id = "whisper_tiny_en",
            displayName = "Whisper Tiny EN (FP16)",
            subtitle = "English • Fastest & lightweight",
            approxSizeMb = 48,
            multilingual = false,
            encoderUrls = listOf(
                "https://huggingface.co/onnx-community/whisper-tiny.en/resolve/main/onnx/encoder_model_fp16.onnx",
                "https://huggingface.co/Xenova/whisper-tiny.en/resolve/main/onnx/encoder_model_fp16.onnx",
                "https://huggingface.co/onnx-community/whisper-tiny.en/resolve/main/onnx/encoder_model.onnx",
                "https://huggingface.co/Xenova/whisper-tiny.en/resolve/main/onnx/encoder_model.onnx"
            ),
            decoderUrls = listOf(
                "https://huggingface.co/onnx-community/whisper-tiny.en/resolve/main/onnx/decoder_model_fp16.onnx",
                "https://huggingface.co/Xenova/whisper-tiny.en/resolve/main/onnx/decoder_model_fp16.onnx",
                "https://huggingface.co/onnx-community/whisper-tiny.en/resolve/main/onnx/decoder_model.onnx",
                "https://huggingface.co/Xenova/whisper-tiny.en/resolve/main/onnx/decoder_model.onnx"
            ),
            vocabUrls = listOf(
                "https://huggingface.co/onnx-community/whisper-tiny.en/resolve/main/vocab.json",
                "https://huggingface.co/Xenova/whisper-tiny.en/resolve/main/vocab.json",
                "https://huggingface.co/onnx-community/whisper-tiny.en/resolve/main/tokenizer.json"
            ),
            expectedEncoderBytes = 16_500_000L,
            minEncoderBytes = 8_000_000L,
            expectedDecoderBytes = 58_000_000L,
            minDecoderBytes = 20_000_000L
        ),
        TranscriptionModelSpec(
            id = "whisper_base_en",
            displayName = "Whisper Base EN (FP16)",
            subtitle = "English • Higher accuracy",
            approxSizeMb = 92,
            multilingual = false,
            encoderUrls = listOf(
                "https://huggingface.co/onnx-community/whisper-base.en/resolve/main/onnx/encoder_model_fp16.onnx",
                "https://huggingface.co/Xenova/whisper-base.en/resolve/main/onnx/encoder_model_fp16.onnx",
                "https://huggingface.co/onnx-community/whisper-base.en/resolve/main/onnx/encoder_model.onnx",
                "https://huggingface.co/Xenova/whisper-base.en/resolve/main/onnx/encoder_model.onnx"
            ),
            decoderUrls = listOf(
                "https://huggingface.co/onnx-community/whisper-base.en/resolve/main/onnx/decoder_model_fp16.onnx",
                "https://huggingface.co/Xenova/whisper-base.en/resolve/main/onnx/decoder_model_fp16.onnx",
                "https://huggingface.co/onnx-community/whisper-base.en/resolve/main/onnx/decoder_model.onnx",
                "https://huggingface.co/Xenova/whisper-base.en/resolve/main/onnx/decoder_model.onnx"
            ),
            vocabUrls = listOf(
                "https://huggingface.co/onnx-community/whisper-base.en/resolve/main/vocab.json",
                "https://huggingface.co/Xenova/whisper-base.en/resolve/main/vocab.json",
                "https://huggingface.co/onnx-community/whisper-base.en/resolve/main/tokenizer.json"
            ),
            expectedEncoderBytes = 41_000_000L,
            minEncoderBytes = 18_000_000L,
            expectedDecoderBytes = 104_000_000L,
            minDecoderBytes = 40_000_000L
        ),
        TranscriptionModelSpec(
            id = "whisper_tiny_multi",
            displayName = "Whisper Tiny Multi (FP16)",
            subtitle = "99 Languages • Fast multilingual",
            approxSizeMb = 50,
            multilingual = true,
            encoderUrls = listOf(
                "https://huggingface.co/onnx-community/whisper-tiny/resolve/main/onnx/encoder_model_fp16.onnx",
                "https://huggingface.co/Xenova/whisper-tiny/resolve/main/onnx/encoder_model_fp16.onnx",
                "https://huggingface.co/onnx-community/whisper-tiny/resolve/main/onnx/encoder_model.onnx",
                "https://huggingface.co/Xenova/whisper-tiny/resolve/main/onnx/encoder_model.onnx"
            ),
            decoderUrls = listOf(
                "https://huggingface.co/onnx-community/whisper-tiny/resolve/main/onnx/decoder_model_fp16.onnx",
                "https://huggingface.co/Xenova/whisper-tiny/resolve/main/onnx/decoder_model_fp16.onnx",
                "https://huggingface.co/onnx-community/whisper-tiny/resolve/main/onnx/decoder_model.onnx",
                "https://huggingface.co/Xenova/whisper-tiny/resolve/main/onnx/decoder_model.onnx"
            ),
            vocabUrls = listOf(
                "https://huggingface.co/onnx-community/whisper-tiny/resolve/main/vocab.json",
                "https://huggingface.co/Xenova/whisper-tiny/resolve/main/vocab.json",
                "https://huggingface.co/onnx-community/whisper-tiny/resolve/main/tokenizer.json"
            ),
            expectedEncoderBytes = 16_500_000L,
            minEncoderBytes = 8_000_000L,
            expectedDecoderBytes = 60_000_000L,
            minDecoderBytes = 20_000_000L
        ),
        TranscriptionModelSpec(
            id = "whisper_base_multi",
            displayName = "Whisper Base Multi (FP16)",
            subtitle = "99 Languages • Accurate multilingual",
            approxSizeMb = 95,
            multilingual = true,
            encoderUrls = listOf(
                "https://huggingface.co/onnx-community/whisper-base/resolve/main/onnx/encoder_model_fp16.onnx",
                "https://huggingface.co/Xenova/whisper-base/resolve/main/onnx/encoder_model_fp16.onnx",
                "https://huggingface.co/onnx-community/whisper-base/resolve/main/onnx/encoder_model.onnx",
                "https://huggingface.co/Xenova/whisper-base/resolve/main/onnx/encoder_model.onnx"
            ),
            decoderUrls = listOf(
                "https://huggingface.co/onnx-community/whisper-base/resolve/main/onnx/decoder_model_fp16.onnx",
                "https://huggingface.co/Xenova/whisper-base/resolve/main/onnx/decoder_model_fp16.onnx",
                "https://huggingface.co/onnx-community/whisper-base/resolve/main/onnx/decoder_model.onnx",
                "https://huggingface.co/Xenova/whisper-base/resolve/main/onnx/decoder_model.onnx"
            ),
            vocabUrls = listOf(
                "https://huggingface.co/onnx-community/whisper-base/resolve/main/vocab.json",
                "https://huggingface.co/Xenova/whisper-base/resolve/main/vocab.json",
                "https://huggingface.co/onnx-community/whisper-base/resolve/main/tokenizer.json"
            ),
            expectedEncoderBytes = 41_000_000L,
            minEncoderBytes = 18_000_000L,
            expectedDecoderBytes = 108_000_000L,
            minDecoderBytes = 40_000_000L
        )
    )

    internal val WHISPER_ENCODER_URLS = WHISPER_MODELS.first().encoderUrls
    internal val WHISPER_DECODER_URLS = WHISPER_MODELS.first().decoderUrls
    internal val WHISPER_VOCAB_URLS = WHISPER_MODELS.first().vocabUrls

    internal val U2NETP_URLS = listOf(
        "https://huggingface.co/edgetools/u2netp/resolve/main/u2netp.onnx",
        "https://huggingface.co/skillsafe-ai/u2netp/resolve/main/u2netp.onnx",
        "https://huggingface.co/nfa04/u2netp-onnx/resolve/main/u2netp.onnx",
        "https://huggingface.co/fofr/comfyui/resolve/main/rembg/u2netp.onnx"
    )

    // Precomputed Whisper STFT / Mel tables (201 x 400) for fast spectrogram computation
    private const val N_FFT = 400
    private const val HOP_LENGTH = 160
    private const val N_MELS = 80
    private const val N_FREQS = N_FFT / 2 + 1 // 201
    private val HANN_WINDOW: FloatArray by lazy {
        FloatArray(N_FFT) { n -> (0.5 * (1.0 - cos((2.0 * PI * n) / N_FFT))).toFloat() }
    }
    private val MEL_FILTERBANK: FloatArray by lazy {
        buildMelFilterbank(16000, N_FFT, N_MELS)
    }
    private val COS_TABLE: FloatArray by lazy {
        FloatArray(N_FREQS * N_FFT).also { arr ->
            for (k in 0 until N_FREQS) {
                val w = -2.0 * PI * k / N_FFT
                val row = k * N_FFT
                for (n in 0 until N_FFT) {
                    arr[row + n] = cos(w * n).toFloat()
                }
            }
        }
    }
    private val SIN_TABLE: FloatArray by lazy {
        FloatArray(N_FREQS * N_FFT).also { arr ->
            for (k in 0 until N_FREQS) {
                val w = -2.0 * PI * k / N_FFT
                val row = k * N_FFT
                for (n in 0 until N_FFT) {
                    arr[row + n] = sin(w * n).toFloat()
                }
            }
        }
    }

    // GPT-2 byte-to-unicode table inverse for clean UTF-8 BPE decoding
    private val GPT2_UNICODE_TO_BYTE: Map<Char, Int> by lazy {
        val bs = ArrayList<Int>(256)
        for (b in 33..126) bs.add(b)
        for (b in 161..172) bs.add(b)
        for (b in 174..255) bs.add(b)
        val cs = ArrayList<Int>(bs)
        var n = 0
        for (b in 0..255) {
            if (b !in bs) {
                bs.add(b)
                cs.add(256 + n)
                n++
            }
        }
        val map = HashMap<Char, Int>(256)
        for (i in bs.indices) {
            map[cs[i].toChar()] = bs[i]
        }
        map
    }

    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun specForId(modelId: String?): TranscriptionModelSpec =
        WHISPER_MODELS.firstOrNull { it.id == modelId } ?: WHISPER_MODELS.first()

    private fun modelsDir(context: Context): File =
        File(context.filesDir, "onnx_models").apply { mkdirs() }

    private fun whisperModelDir(context: Context, modelId: String): File =
        File(File(modelsDir(context), "whisper"), modelId).apply { mkdirs() }

    private fun resolveModelFiles(context: Context, modelId: String): Triple<File, File, File> {
        val modelSubDir = whisperModelDir(context, modelId)
        val enc = File(modelSubDir, "encoder.onnx")
        val dec = File(modelSubDir, "decoder.onnx")
        val voc = File(modelSubDir, "vocab.json")
        if (enc.exists() && dec.exists() && voc.exists()) {
            return Triple(enc, dec, voc)
        }
        // Auto-purge legacy dynamic-INT8 models containing unsupported ConvInteger(10) ops
        val legacyEnc = File(modelSubDir, "encoder_int8.onnx")
        val legacyDec = File(modelSubDir, "decoder_int8.onnx")
        if (legacyEnc.exists() || legacyDec.exists()) {
            if (legacyEnc.exists() && isIncompatibleQuantizedOnnxFile(legacyEnc)) {
                legacyEnc.delete()
                legacyDec.delete()
            } else if (legacyEnc.exists() && legacyDec.exists() && voc.exists()) {
                return Triple(legacyEnc, legacyDec, voc)
            }
        }
        if (modelId == "whisper_tiny_en") {
            val rootDir = modelsDir(context)
            val lEnc = File(rootDir, "whisper_encoder_int8.onnx")
            val lDec = File(rootDir, "whisper_decoder_int8.onnx")
            val lVoc = File(rootDir, "whisper_vocab.json")
            if (lEnc.exists()) {
                if (isIncompatibleQuantizedOnnxFile(lEnc)) {
                    lEnc.delete()
                    lDec.delete()
                } else if (lDec.exists() && lVoc.exists()) {
                    return Triple(lEnc, lDec, lVoc)
                }
            }
        }
        return Triple(enc, dec, voc)
    }

    internal fun containsConvIntegerOp(bytes: ByteArray): Boolean {
        val marker = "ConvInteger".toByteArray(Charsets.US_ASCII)
        if (bytes.size < marker.size) return false
        outer@ for (i in 0..(bytes.size - marker.size)) {
            for (j in marker.indices) {
                if (bytes[i + j] != marker[j]) continue@outer
            }
            return true
        }
        return false
    }

    internal fun isIncompatibleQuantizedOnnxFile(file: File): Boolean {
        if (!file.exists() || file.length() <= 0L) return false
        return runCatching {
            val marker = "ConvInteger".toByteArray(Charsets.US_ASCII)
            file.inputStream().use { fis ->
                val buf = ByteArray(64 * 1024 + marker.size)
                var carry = 0
                while (true) {
                    val read = fis.read(buf, carry, buf.size - carry)
                    if (read <= 0) break
                    val limit = carry + read
                    outer@ for (i in 0..(limit - marker.size)) {
                        for (j in marker.indices) {
                            if (buf[i + j] != marker[j]) continue@outer
                        }
                        return@runCatching true
                    }
                    val keep = min(marker.size - 1, limit)
                    System.arraycopy(buf, limit - keep, buf, 0, keep)
                    carry = keep
                }
                false
            }
        }.getOrDefault(false)
    }

    fun getStatus(context: Context, activeModelId: String = "whisper_tiny_en"): OnnxModelStatus {
        val dir = modelsDir(context)
        val downloadedIds = LinkedHashSet<String>()
        val sizeMap = LinkedHashMap<String, Float>()

        for (spec in WHISPER_MODELS) {
            val (enc, dec, voc) = resolveModelFiles(context, spec.id)
            val ok = enc.exists() && enc.length() > 1_000_000L &&
                dec.exists() && dec.length() > 1_000_000L &&
                voc.exists() && voc.length() > 10_000L
            if (ok) {
                downloadedIds.add(spec.id)
                sizeMap[spec.id] = (enc.length() + dec.length() + voc.length()) / (1024f * 1024f)
            }
        }

        val resolvedActive = if (activeModelId in downloadedIds) activeModelId
        else downloadedIds.firstOrNull() ?: activeModelId

        val u2 = File(dir, "u2netp.onnx")
        val u2Ok = u2.exists() && u2.length() > 500_000L
        val mMb = (u2.length() / (1024f * 1024f))
        val activeMb = sizeMap[resolvedActive] ?: 0f

        return OnnxModelStatus(
            whisperDownloaded = downloadedIds.isNotEmpty(),
            whisperSizeMb = activeMb,
            magicMaskDownloaded = u2Ok,
            magicMaskSizeMb = if (u2Ok) mMb else 0f,
            downloadedModelIds = downloadedIds,
            modelSizesMb = sizeMap,
            activeTranscriptionModelId = resolvedActive
        )
    }

    private fun createSessionOptions(): OrtSession.SessionOptions =
        OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(2)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT)
        }

    private fun validateOnnxFile(file: File) {
        if (isIncompatibleQuantizedOnnxFile(file)) {
            error("Model uses ConvInteger op not supported on Android ONNX Runtime")
        }
        val env = OrtEnvironment.getEnvironment()
        createSessionOptions().use { opts ->
            env.createSession(file.absolutePath, opts).use { session ->
                check(session.inputNames.isNotEmpty() && session.outputNames.isNotEmpty()) {
                    "Empty ONNX graph in ${file.name}"
                }
            }
        }
    }

    suspend fun downloadTranscriptionModel(
        context: Context,
        modelId: String,
        onProgress: (Int, String) -> Unit
    ): Result<OnnxModelStatus> = withContext(Dispatchers.IO) {
        runCatching {
            val spec = specForId(modelId)
            val targetDir = whisperModelDir(context, spec.id)
            // Remove any prior incompatible ConvInteger files
            File(targetDir, "encoder_int8.onnx").delete()
            File(targetDir, "decoder_int8.onnx").delete()
            downloadWithMirrors(
                urls = spec.vocabUrls,
                dest = File(targetDir, "vocab.json"),
                expectedBytes = 836_000L,
                minBytes = 50_000L,
                requireJsonPrefix = true,
                validator = { f ->
                    check(loadWhisperVocab(f).size >= 1000) { "Vocabulary JSON missing tokens" }
                }
            ) { p ->
                onProgress((p * 0.06f).roundToInt(), "Downloading ${spec.displayName} vocabulary...")
            }
            downloadWithMirrors(
                urls = spec.encoderUrls,
                dest = File(targetDir, "encoder.onnx"),
                expectedBytes = spec.expectedEncoderBytes,
                minBytes = spec.minEncoderBytes,
                requireJsonPrefix = false,
                validator = { f ->
                    onProgress(35, "Verifying ${spec.displayName} encoder...")
                    validateOnnxFile(f)
                }
            ) { p ->
                onProgress(6 + (p * 0.29f).roundToInt(), "Downloading ${spec.displayName} encoder...")
            }
            downloadWithMirrors(
                urls = spec.decoderUrls,
                dest = File(targetDir, "decoder.onnx"),
                expectedBytes = spec.expectedDecoderBytes,
                minBytes = spec.minDecoderBytes,
                requireJsonPrefix = false,
                validator = { f ->
                    onProgress(98, "Verifying ${spec.displayName} decoder...")
                    validateOnnxFile(f)
                }
            ) { p ->
                onProgress(36 + (p * 0.62f).roundToInt(), "Downloading ${spec.displayName} decoder...")
            }
            getStatus(context, spec.id)
        }
    }

    suspend fun downloadModelBundle(
        context: Context,
        bundle: OnnxModelBundle,
        onProgress: (Int, String) -> Unit
    ): Result<OnnxModelStatus> = withContext(Dispatchers.IO) {
        when (bundle) {
            OnnxModelBundle.WHISPER_TINY_INT8 ->
                downloadTranscriptionModel(context, "whisper_tiny_en", onProgress)
            OnnxModelBundle.MAGIC_MASK_U2NETP -> runCatching {
                val dir = modelsDir(context)
                downloadWithMirrors(
                    urls = U2NETP_URLS,
                    dest = File(dir, "u2netp.onnx"),
                    expectedBytes = 4_700_000L,
                    minBytes = 1_500_000L,
                    requireJsonPrefix = false,
                    validator = { f -> validateOnnxFile(f) }
                ) { p ->
                    onProgress(p, "Downloading Magic Subject AI model (~4.7 MB)...")
                }
                getStatus(context)
            }
        }
    }

    fun deleteTranscriptionModel(context: Context, modelId: String, activeModelId: String = "whisper_tiny_en"): OnnxModelStatus {
        whisperModelDir(context, modelId).deleteRecursively()
        if (modelId == "whisper_tiny_en") {
            val root = modelsDir(context)
            File(root, "whisper_encoder_int8.onnx").delete()
            File(root, "whisper_decoder_int8.onnx").delete()
            File(root, "whisper_vocab.json").delete()
        }
        return getStatus(context, activeModelId)
    }

    fun deleteAllModels(context: Context): OnnxModelStatus {
        modelsDir(context).deleteRecursively()
        return getStatus(context)
    }

    private fun downloadWithMirrors(
        urls: List<String>,
        dest: File,
        expectedBytes: Long,
        minBytes: Long,
        requireJsonPrefix: Boolean,
        validator: (File) -> Unit = {},
        onPct: (Int) -> Unit
    ) {
        var lastError: Throwable? = null
        for (url in urls) {
            val attempt = runCatching {
                downloadSingleUrl(url, dest, expectedBytes, minBytes, requireJsonPrefix, validator, onPct)
            }
            if (attempt.isSuccess) return
            lastError = attempt.exceptionOrNull()
        }
        throw IllegalStateException(
            "Download failed for ${dest.name}: ${lastError?.message ?: "network unreachable"}",
            lastError
        )
    }

    private fun downloadSingleUrl(
        url: String,
        dest: File,
        expectedBytes: Long,
        minBytes: Long,
        requireJsonPrefix: Boolean,
        validator: (File) -> Unit,
        onPct: (Int) -> Unit
    ) {
        dest.parentFile?.mkdirs()
        val tmp = File(dest.parentFile, "${dest.name}.part")
        tmp.delete()
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "CutWeaver-Android/1.0")
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code} from ${Uri.parse(url).host ?: "mirror"}")
            val body = resp.body ?: error("Empty response body")
            val contentLen = body.contentLength()
            val denom = if (contentLen > 0L) contentLen else expectedBytes.coerceAtLeast(1L)
            var downloaded = 0L
            body.byteStream().use { input ->
                FileOutputStream(tmp).use { out ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read < 0) break
                        out.write(buf, 0, read)
                        downloaded += read
                        onPct(((downloaded * 100L) / denom).toInt().coerceIn(0, 99))
                    }
                }
            }
            if (tmp.length() < minBytes) {
                tmp.delete()
                error("Downloaded file too small ($downloaded bytes)")
            }
            val headBytes = tmp.inputStream().use { s ->
                ByteArray(64).let { b ->
                    val n = s.read(b).coerceAtLeast(0)
                    String(b, 0, n, Charsets.UTF_8).trimStart()
                }
            }
            if (headBytes.startsWith("<!DOCTYPE", ignoreCase = true) || headBytes.startsWith("<html", ignoreCase = true)) {
                tmp.delete()
                error("Mirror returned HTML instead of binary")
            }
            if (requireJsonPrefix && !headBytes.startsWith("{")) {
                tmp.delete()
                error("Invalid JSON header")
            }
            try {
                validator(tmp)
            } catch (t: Throwable) {
                tmp.delete()
                throw t
            }
            onPct(100)
        }
        if (dest.exists()) dest.delete()
        if (!tmp.renameTo(dest)) {
            tmp.copyTo(dest, overwrite = true)
            tmp.delete()
        }
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // WHISPER AUTO-CAPTIONS (ONNX Runtime + Fast Log-Mel + BPE UTF-8 Decoding)
    // ─────────────────────────────────────────────────────────────────────────────

    suspend fun generateAutoCaptions(
        context: Context,
        audioClips: List<TimelineClip>,
        targetTrackId: String,
        onStatus: (String) -> Unit
    ): Pair<List<TimelineClip>, Boolean> {
        val result = transcribeClips(
            context = context,
            audioClips = audioClips,
            targetTrackId = targetTrackId,
            modelId = getStatus(context).activeTranscriptionModelId,
            onProgress = { _, msg -> onStatus(msg) }
        )
        return result.captions to result.usedOnnx
    }

    suspend fun transcribeClips(
        context: Context,
        audioClips: List<TimelineClip>,
        targetTrackId: String,
        modelId: String = "whisper_tiny_en",
        onProgress: (Int, String) -> Unit
    ): TranscriptionResult = withContext(Dispatchers.Default) {
        val status = getStatus(context, modelId)
        val chosenId = if (modelId in status.downloadedModelIds) modelId
        else status.downloadedModelIds.firstOrNull()
            ?: return@withContext TranscriptionResult(
                captions = emptyList(),
                usedOnnx = false,
                errorMessage = "Download a Whisper AI model in Settings -> AI or pick one to download first."
            )

        val spec = specForId(chosenId)
        val (encFile, decFile, vocFile) = resolveModelFiles(context, spec.id)

        val envAttempt = runCatching { OrtEnvironment.getEnvironment() }
        val env = envAttempt.getOrNull()
            ?: return@withContext TranscriptionResult(
                emptyList(),
                false,
                "ONNX Runtime failed to initialize: ${envAttempt.exceptionOrNull()?.localizedMessage ?: "unknown error"}"
            )

        onProgress(5, "Loading ${spec.displayName}...")
        var encSession: OrtSession? = null
        var decSession: OrtSession? = null
        var loadError: String? = null
        val sessionOpts = createSessionOptions()
        try {
            val encAttempt = runCatching { env.createSession(encFile.absolutePath, sessionOpts) }
            encSession = encAttempt.getOrNull()
            if (encSession == null) {
                loadError = "Encoder load failed: ${encAttempt.exceptionOrNull()?.localizedMessage ?: "corrupt file"}"
            } else {
                val decAttempt = runCatching { env.createSession(decFile.absolutePath, sessionOpts) }
                decSession = decAttempt.getOrNull()
                if (decSession == null) {
                    loadError = "Decoder load failed: ${decAttempt.exceptionOrNull()?.localizedMessage ?: "corrupt file"}"
                }
            }
        } finally {
            runCatching { sessionOpts.close() }
        }
        val idToToken = loadWhisperVocab(vocFile)
        if (loadError == null && idToToken.isEmpty()) {
            loadError = "Vocabulary JSON failed to parse"
        }

        if (encSession == null || decSession == null || idToToken.isEmpty()) {
            runCatching { encSession?.close() }
            runCatching { decSession?.close() }
            val msg = loadError ?: "unknown"
            if (msg.contains("ConvInteger", ignoreCase = true) || msg.contains("ORT_NOT_IMPLEMENTED", ignoreCase = true)) {
                runCatching { encFile.delete(); decFile.delete() }
            }
            return@withContext TranscriptionResult(
                captions = emptyList(),
                usedOnnx = false,
                errorMessage = "Could not load ${spec.displayName}: $msg. Re-download the model to repair."
            )
        }

        val outClips = ArrayList<TimelineClip>()
        val sortedClips = audioClips.sortedBy { it.startTimeMs }
        val totalClips = sortedClips.size.coerceAtLeast(1)
        var lastDecodeError: String? = null

        try {
            sortedClips.forEachIndexed { clipIdx, clip ->
                val clipBasePct = 10 + ((clipIdx * 88f) / totalClips).roundToInt()
                onProgress(clipBasePct, "Extracting 16kHz audio (${clip.name})...")
                val mono16k = extractMono16kAudio(context, clip.uriString, clip.trimStartMs, clip.durationMs)
                if (mono16k.isEmpty()) {
                    lastDecodeError = "Could not extract audio samples from ${clip.name}."
                    return@forEachIndexed
                }

                val segments = detectSpeechSegmentsVad(mono16k, 16000)
                if (segments.isEmpty()) return@forEachIndexed

                segments.forEachIndexed { segIdx, (segStartMs, segEndMs) ->
                    val sIdx = ((segStartMs * 16000L) / 1000L).toInt().coerceIn(0, mono16k.lastIndex)
                    val eIdx = ((segEndMs * 16000L) / 1000L).toInt().coerceIn(sIdx + 160, mono16k.size)
                    val segSamples = mono16k.copyOfRange(sIdx, eIdx)

                    val segPct = (clipBasePct + (((segIdx + 1f) / segments.size.coerceAtLeast(1)) * (85f / totalClips))).roundToInt().coerceIn(10, 99)
                    onProgress(segPct, "Transcribing ${clip.name} (${formatShortSec(segStartMs)})...")

                    val (text, err) = runWhisperChunk(
                        env = env,
                        encSession = encSession,
                        decSession = decSession,
                        vocab = idToToken,
                        samples16k = segSamples,
                        multilingual = spec.multilingual
                    )
                    if (err != null) lastDecodeError = err
                    if (text.isBlank()) return@forEachIndexed

                    val timelineStart = clip.startTimeMs + segStartMs
                    val segDur = (segEndMs - segStartMs).coerceAtLeast(450L)
                    outClips.add(
                        TimelineClip(
                            id = UUID.randomUUID().toString(),
                            assetId = "cap-${outClips.size + 1}",
                            name = text.take(28),
                            uriString = "",
                            type = MediaType.CAPTION,
                            trackId = targetTrackId,
                            startTimeMs = timelineStart,
                            durationMs = segDur,
                            sourceDurationMs = segDur,
                            textContent = text,
                            textColorHex = 0xFFFFFFFF,
                            textStylePreset = CaptionStylePreset.KARAOKE_POP,
                            wordTimings = SrtParserAndFontEngine.computeWordTimings(text, segDur)
                        )
                    )
                }
            }
        } finally {
            runCatching { encSession.close() }
            runCatching { decSession.close() }
        }

        onProgress(100, "Completed ${outClips.size} captions")
        val errorNote = if (outClips.isEmpty()) {
            lastDecodeError ?: "No audible speech could be transcribed from the selected clip(s)."
        } else null
        TranscriptionResult(captions = outClips, usedOnnx = lastDecodeError == null || outClips.isNotEmpty(), errorMessage = errorNote)
    }

    internal fun floatToFloat16Bits(value: Float): Short {
        val bits = java.lang.Float.floatToRawIntBits(value)
        val sign = (bits ushr 16) and 0x8000
        var exp = ((bits ushr 23) and 0xFF) - 112
        val mant = bits and 0x7FFFFF
        if (exp <= 0) {
            if (exp < -10) return sign.toShort()
            val m = (mant or 0x800000) ushr (1 - exp)
            return (sign or ((m + 0x1000) ushr 13)).toShort()
        } else if (exp == 143) {
            if (mant == 0) return (sign or 0x7C00).toShort()
            val nan = (sign or 0x7C00 or (mant ushr 13))
            return (if (nan and 0x3FF == 0) nan or 1 else nan).toShort()
        }
        val rounded = mant + 0x1000
        if ((rounded and 0x800000) != 0) {
            exp++
            if (exp > 30) return (sign or 0x7C00).toShort()
            return (sign or (exp shl 10)).toShort()
        }
        if (exp > 30) return (sign or 0x7C00).toShort()
        return (sign or (exp shl 10) or (rounded ushr 13)).toShort()
    }

    internal fun float16BitsToFloat(bits16: Short): Float {
        val h = bits16.toInt() and 0xFFFF
        val sign = (h and 0x8000) shl 16
        val exp = (h ushr 10) and 0x1F
        var mant = h and 0x3FF
        return when (exp) {
            0 -> {
                if (mant == 0) java.lang.Float.intBitsToFloat(sign)
                else {
                    var e = 127 - 14
                    while ((mant and 0x400) == 0) {
                        mant = mant shl 1
                        e--
                    }
                    mant = mant and 0x3FF
                    java.lang.Float.intBitsToFloat(sign or (e shl 23) or (mant shl 13))
                }
            }
            31 -> {
                val mant32 = mant shl 13
                java.lang.Float.intBitsToFloat(sign or 0x7F800000 or mant32)
            }
            else -> {
                val exp32 = (exp + (127 - 15)) shl 23
                java.lang.Float.intBitsToFloat(sign or exp32 or (mant shl 13))
            }
        }
    }

    private fun createFloatOrFp16Tensor(
        env: OrtEnvironment,
        data: FloatArray,
        shape: LongArray,
        asFloat16: Boolean
    ): OnnxTensor {
        return if (asFloat16) {
            val bb = ByteBuffer.allocateDirect(data.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            val sb = bb.asShortBuffer()
            for (i in data.indices) sb.put(floatToFloat16Bits(data[i]))
            bb.rewind()
            OnnxTensor.createTensor(env, bb, shape, OnnxJavaType.FLOAT16)
        } else {
            OnnxTensor.createTensor(env, FloatBuffer.wrap(data), shape)
        }
    }

    private fun readTensorAsFloatArray(tensor: OnnxTensor): FloatArray {
        val elemCount = tensor.info.shape.fold(1L) { acc, v -> acc * v }.toInt().coerceAtLeast(0)
        return if (tensor.info.type == OnnxJavaType.FLOAT16) {
            val sb = tensor.byteBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            FloatArray(elemCount) { i -> float16BitsToFloat(sb.get(i)) }
        } else {
            val fb = tensor.floatBuffer
            FloatArray(elemCount) { i -> fb.get(i) }
        }
    }

    private fun runWhisperChunk(
        env: OrtEnvironment,
        encSession: OrtSession,
        decSession: OrtSession,
        vocab: Map<Long, String>,
        samples16k: FloatArray,
        multilingual: Boolean
    ): Pair<String, String?> {
        return try {
            val mel = computeWhisperMelSpectrogram(samples16k) // [80 * 3000]
            val encInputName = encSession.inputNames.firstOrNull() ?: "input_features"
            val encInputType = (encSession.inputInfo[encInputName]?.info as? TensorInfo)?.type
            val melTensor = createFloatOrFp16Tensor(
                env = env,
                data = mel,
                shape = longArrayOf(1L, 80L, 3000L),
                asFloat16 = encInputType == OnnxJavaType.FLOAT16
            )
            val encResult = encSession.run(mapOf(encInputName to melTensor))
            val encHiddenTensor = encResult[0] as OnnxTensor
            val encShape = encHiddenTensor.info.shape
            val encSeqLen = encShape.getOrNull(1)?.coerceAtLeast(1L) ?: 1500L

            val decInputInfo = decSession.inputInfo
            val staticAuxTensors = ArrayList<OnnxTensor>()
            val tokenIds = ArrayList<Long>(64)
            val eotToken: Long
            if (multilingual) {
                tokenIds.add(50258L)
                tokenIds.add(50259L)
                tokenIds.add(50359L)
                tokenIds.add(50363L)
                eotToken = 50257L
            } else {
                tokenIds.add(50257L)
                tokenIds.add(50358L)
                tokenIds.add(50362L)
                eotToken = 50256L
            }
            val promptLen = tokenIds.size

            val staticInputs = HashMap<String, OnnxTensor>()
            for ((name, nodeInfo) in decInputInfo) {
                if (name.contains("input_ids") || name == "decoder_input_ids" || name == "cache_position") continue
                val tInfo = nodeInfo.info as? TensorInfo ?: continue
                if (name == "encoder_hidden_states" || (name.contains("encoder") && !name.contains("mask"))) {
                    if (tInfo.type != encHiddenTensor.info.type) {
                        val converted = createFloatOrFp16Tensor(
                            env = env,
                            data = readTensorAsFloatArray(encHiddenTensor),
                            shape = encShape,
                            asFloat16 = tInfo.type == OnnxJavaType.FLOAT16
                        )
                        staticAuxTensors.add(converted)
                        staticInputs[name] = converted
                    } else {
                        staticInputs[name] = encHiddenTensor
                    }
                    continue
                }
                when {
                    name == "use_cache_branch" -> {
                        val boolBuf = ByteBuffer.allocateDirect(1).order(ByteOrder.nativeOrder())
                        boolBuf.put(0.toByte()).rewind()
                        val t = OnnxTensor.createTensor(env, boolBuf, longArrayOf(1L), OnnxJavaType.BOOL)
                        staticAuxTensors.add(t)
                        staticInputs[name] = t
                    }
                    name.contains("encoder_attention_mask") -> {
                        val ones = LongArray(encSeqLen.toInt()) { 1L }
                        val t = OnnxTensor.createTensor(env, LongBuffer.wrap(ones), longArrayOf(1L, encSeqLen))
                        staticAuxTensors.add(t)
                        staticInputs[name] = t
                    }
                    name.contains("past_key_values") -> {
                        val zeroTensor = createZeroKvTensor(env, tInfo, encSeqLen)
                        if (zeroTensor != null) {
                            staticAuxTensors.add(zeroTensor)
                            staticInputs[name] = zeroTensor
                        }
                    }
                }
            }

            val needsCachePos = "cache_position" in decSession.inputNames
            try {
                val maxDecodeSteps = 64
                for (step in 0 until maxDecodeSteps) {
                    val idsArr = tokenIds.toLongArray()
                    val idsTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(idsArr), longArrayOf(1L, idsArr.size.toLong()))
                    var cachePosTensor: OnnxTensor? = null
                    val decInputs = HashMap<String, OnnxTensor>(staticInputs)
                    for (name in decSession.inputNames) {
                        if (name.contains("input_ids") || name == "decoder_input_ids") {
                            decInputs[name] = idsTensor
                        }
                    }
                    if (needsCachePos) {
                        val posArr = LongArray(idsArr.size) { it.toLong() }
                        cachePosTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(posArr), longArrayOf(posArr.size.toLong()))
                        decInputs["cache_position"] = cachePosTensor
                    }

                    val decOut = decSession.run(decInputs)
                    val logitsTensor = decOut[0] as OnnxTensor
                    val shape = logitsTensor.info.shape
                    val vocabSize = shape.last().toInt()
                    val seqLen = shape[1].toInt()
                    val offset = (seqLen - 1) * vocabSize
                    var bestToken = eotToken
                    var bestVal = Float.NEGATIVE_INFINITY
                    if (logitsTensor.info.type == OnnxJavaType.FLOAT16) {
                        val sb: ShortBuffer = logitsTensor.byteBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        for (v in 0 until vocabSize) {
                            val score = float16BitsToFloat(sb.get(offset + v))
                            if (score > bestVal) {
                                bestVal = score
                                bestToken = v.toLong()
                            }
                        }
                    } else {
                        val flatLogits = logitsTensor.floatBuffer
                        for (v in 0 until vocabSize) {
                            val score = flatLogits.get(offset + v)
                            if (score > bestVal) {
                                bestVal = score
                                bestToken = v.toLong()
                            }
                        }
                    }
                    idsTensor.close()
                    cachePosTensor?.close()
                    decOut.close()

                    if (bestToken == eotToken) break
                    if (tokenIds.size >= promptLen + 4 &&
                        tokenIds.takeLast(4).all { it == bestToken }
                    ) break
                    tokenIds.add(bestToken)
                }
            } finally {
                staticAuxTensors.forEach { runCatching { it.close() } }
                runCatching { encResult.close() }
                runCatching { melTensor.close() }
            }

            val generatedIds = tokenIds.drop(promptLen)
            decodeBpeTokensToUtf8(generatedIds, vocab, eotToken) to null
        } catch (t: Throwable) {
            "" to (t.localizedMessage ?: t::class.java.simpleName)
        }
    }

    private fun createZeroKvTensor(env: OrtEnvironment, tInfo: TensorInfo, encSeqLen: Long): OnnxTensor? {
        val rawShape = tInfo.shape
        val dims = LongArray(rawShape.size) { i ->
            val d = rawShape[i]
            when {
                d > 0L -> d
                i == 0 -> 1L
                i == 2 && tInfo.shape.size >= 4 -> 0L
                else -> encSeqLen.coerceAtLeast(1L)
            }
        }
        val elemCount = dims.fold(1L) { acc, v -> acc * v }.toInt().coerceAtLeast(0)
        return runCatching {
            when (tInfo.type) {
                OnnxJavaType.FLOAT16 -> {
                    val buf = ByteBuffer.allocateDirect(elemCount * 2).order(ByteOrder.nativeOrder())
                    OnnxTensor.createTensor(env, buf, dims, OnnxJavaType.FLOAT16)
                }
                else -> {
                    val buf = ByteBuffer.allocateDirect(elemCount * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
                    OnnxTensor.createTensor(env, buf, dims)
                }
            }
        }.getOrNull()
    }

    private fun decodeBpeTokensToUtf8(ids: List<Long>, vocab: Map<Long, String>, eotToken: Long): String {
        val baos = ByteArrayOutputStream()
        for (id in ids) {
            if (id >= eotToken) continue
            val tok = vocab[id] ?: continue
            // Skip Whisper special tokens like <|...|>, <|0.00|>, etc.
            if (tok.startsWith("<|") && tok.endsWith("|>")) continue
            for (ch in tok) {
                val byteVal = GPT2_UNICODE_TO_BYTE[ch]
                if (byteVal != null) {
                    baos.write(byteVal)
                } else {
                    baos.write(ch.toString().toByteArray(Charsets.UTF_8))
                }
            }
        }
        return baos.toString(Charsets.UTF_8.name())
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /**
     * Fast Whisper 80-bin Log-Mel Spectrogram [80, 3000] from 16kHz mono float audio (30s padded/cropped).
     * Uses precomputed [COS_TABLE], [SIN_TABLE], [HANN_WINDOW], and [MEL_FILTERBANK].
     */
    fun computeWhisperMelSpectrogram(samples16k: FloatArray): FloatArray {
        val nFft = N_FFT
        val hop = HOP_LENGTH
        val nMels = N_MELS
        val targetFrames = 3000
        val targetSamples = 30 * 16000
        val padded = FloatArray(targetSamples)
        val copyN = min(samples16k.size, targetSamples)
        System.arraycopy(samples16k, 0, padded, 0, copyN)

        val hann = HANN_WINDOW
        val filterbank = MEL_FILTERBANK
        val cosTbl = COS_TABLE
        val sinTbl = SIN_TABLE
        val nFreqs = N_FREQS
        val mel = FloatArray(nMels * targetFrames)

        val pwr = FloatArray(nFreqs)
        val frameBuf = FloatArray(nFft)
        var maxLog = -1e9f

        for (frame in 0 until targetFrames) {
            val start = frame * hop
            var frameEnergy = 0f
            for (n in 0 until nFft) {
                val s = if (start + n < targetSamples) padded[start + n] * hann[n] else 0f
                frameBuf[n] = s
                frameEnergy += abs(s)
            }
            if (frameEnergy < 1e-5f) {
                for (m in 0 until nMels) {
                    val v = -10.0f
                    mel[m * targetFrames + frame] = v
                    if (v > maxLog) maxLog = v
                }
                continue
            }

            for (k in 0 until nFreqs) {
                var rAcc = 0f
                var iAcc = 0f
                val row = k * nFft
                for (n in 0 until nFft) {
                    val x = frameBuf[n]
                    rAcc += x * cosTbl[row + n]
                    iAcc += x * sinTbl[row + n]
                }
                pwr[k] = rAcc * rAcc + iAcc * iAcc
            }

            for (m in 0 until nMels) {
                val fbOff = m * nFreqs
                var energy = 1e-10f
                for (k in 0 until nFreqs) {
                    val w = filterbank[fbOff + k]
                    if (w > 0f) energy += pwr[k] * w
                }
                val logSpec = log10(energy.coerceAtLeast(1e-10f))
                mel[m * targetFrames + frame] = logSpec
                if (logSpec > maxLog) maxLog = logSpec
            }
        }

        val clampFloor = maxLog - 8.0f
        for (i in mel.indices) {
            val clamped = max(mel[i], clampFloor)
            mel[i] = (clamped + 4.0f) / 4.0f
        }
        return mel
    }

    private fun buildMelFilterbank(sampleRate: Int, nFft: Int, nMels: Int): FloatArray {
        val nFreqs = nFft / 2 + 1
        fun hzToMel(hz: Double) = 2595.0 * log10(1.0 + hz / 700.0)
        fun melToHz(m: Double) = 700.0 * (10.0.pow(m / 2595.0) - 1.0)
        val melMin = hzToMel(0.0)
        val melMax = hzToMel(sampleRate * 0.5)
        val mels = DoubleArray(nMels + 2) { i ->
            melMin + (melMax - melMin) * i / (nMels + 1)
        }
        val hzPoints = DoubleArray(nMels + 2) { i -> melToHz(mels[i]) }
        val bins = IntArray(nMels + 2) { i -> ((nFft + 1) * hzPoints[i] / sampleRate).toInt().coerceIn(0, nFreqs - 1) }

        val fb = FloatArray(nMels * nFreqs)
        for (m in 0 until nMels) {
            val left = bins[m]
            val center = bins[m + 1].coerceAtLeast(left + 1)
            val right = bins[m + 2].coerceAtLeast(center + 1)
            for (k in left until center) {
                fb[m * nFreqs + k] = ((k - left).toFloat() / (center - left).toFloat()).coerceIn(0f, 1f)
            }
            for (k in center..min(right, nFreqs - 1)) {
                fb[m * nFreqs + k] = ((right - k).toFloat() / (right - center).toFloat()).coerceIn(0f, 1f)
            }
        }
        return fb
    }

    private fun detectSpeechSegmentsVad(samples16k: FloatArray, sr: Int): List<Pair<Long, Long>> {
        val winSamples = sr / 10 // 100ms window
        val numWins = samples16k.size / winSamples
        if (numWins <= 0) return listOf(0L to ((samples16k.size * 1000L) / sr).coerceAtLeast(500L))

        val rmsList = FloatArray(numWins)
        for (w in 0 until numWins) {
            var sumSq = 0f
            val base = w * winSamples
            for (i in 0 until winSamples) {
                val s = samples16k[base + i]
                sumSq += s * s
            }
            rmsList[w] = sqrt(sumSq / winSamples)
        }
        val avgRms = rmsList.average().toFloat()
        val thresh = (avgRms * 0.40f).coerceIn(0.006f, 0.08f)

        val segments = ArrayList<Pair<Long, Long>>()
        var segStartWin = -1
        var silenceWins = 0

        for (w in 0 until numWins) {
            val voiced = rmsList[w] >= thresh
            if (voiced) {
                if (segStartWin < 0) segStartWin = w
                silenceWins = 0
            } else if (segStartWin >= 0) {
                silenceWins++
                val segLenMs = ((w - segStartWin) * 100L)
                if (silenceWins >= 4 || segLenMs >= 4500L) {
                    val endWin = (w - silenceWins + 1).coerceAtLeast(segStartWin + 4)
                    segments.add((segStartWin * 100L) to min(endWin * 100L, (samples16k.size * 1000L) / sr))
                    segStartWin = -1
                    silenceWins = 0
                }
            }
        }
        if (segStartWin >= 0) {
            segments.add((segStartWin * 100L) to ((samples16k.size * 1000L) / sr))
        }
        return if (segments.isEmpty()) {
            listOf(0L to min(4000L, (samples16k.size * 1000L) / sr).coerceAtLeast(500L))
        } else segments
    }

    internal fun extractMono16kAudio(
        context: Context,
        uriString: String,
        trimStartMs: Long,
        durationMs: Long
    ): FloatArray {
        if (uriString.isBlank()) return FloatArray(0)
        val uri = Uri.parse(uriString)
        val filePath = uri.path
        val localFile = filePath?.let { File(it) }?.takeIf { it.exists() && it.length() > 44L }
        val platformSamples = decodeMono16kWithExtractor(
            extractor = AudioDecoderSupport.openPlatformExtractor(localFile, uri, context),
            trimStartMs = trimStartMs,
            durationMs = durationMs
        )
        if (platformSamples.isNotEmpty()) return platformSamples
        return decodeMono16kWithExtractor(
            extractor = AudioDecoderSupport.openMedia3Extractor(localFile, uri, context),
            trimStartMs = trimStartMs,
            durationMs = durationMs
        )
    }

    private fun decodeMono16kWithExtractor(
        extractor: AudioContainerExtractor?,
        trimStartMs: Long,
        durationMs: Long
    ): FloatArray {
        if (extractor == null) return FloatArray(0)
        var codec: MediaCodec? = null
        return try {
            val (_, format) = AudioDecoderSupport.selectFirstAudioTrack(extractor) ?: return FloatArray(0)
            if (trimStartMs > 0L) extractor.seekTo(trimStartMs * 1000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

            val mime = format.getString(MediaFormat.KEY_MIME) ?: return FloatArray(0)
            var ch = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8) else 2
            var sr = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000) else 44100
            var pcmEnc = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N && format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                format.getInteger(MediaFormat.KEY_PCM_ENCODING)
            } else android.media.AudioFormat.ENCODING_PCM_16BIT

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val clampedDurMs = durationMs.coerceIn(200L, 900_000L)
            val maxSamples = (sr * 605).coerceAtLeast(16_000)
            var bufArr = FloatArray(((clampedDurMs / 1000.0) * sr).toInt().coerceIn(8192, maxSamples))
            var bufLen = 0
            val endUs = (trimStartMs + clampedDurMs) * 1000L
            val info = MediaCodec.BufferInfo()
            var inDone = false
            var outDone = false
            var idle = 0
            while (!outDone && bufLen < maxSamples && idle < 160) {
                var progressed = false
                if (!inDone) {
                    val idx = codec.dequeueInputBuffer(5_000L)
                    if (idx >= 0) {
                        val buf = codec.getInputBuffer(idx)
                        if (buf != null) {
                            val sz = extractor.readSampleData(buf, 0)
                            if (sz < 0 || extractor.sampleTime > endUs) {
                                codec.queueInputBuffer(idx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inDone = true
                            } else {
                                codec.queueInputBuffer(idx, 0, sz, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                            progressed = true
                        }
                    }
                }
                while (true) {
                    val outIdx = codec.dequeueOutputBuffer(info, if (progressed) 1_000L else 5_000L)
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val of = codec.outputFormat
                        if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) ch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
                        if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) sr = of.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N && of.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            pcmEnc = of.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                        progressed = true
                    } else if (outIdx >= 0) {
                        progressed = true
                        val ob = codec.getOutputBuffer(outIdx)
                        if (ob != null && info.size > 0 && info.presentationTimeUs >= (trimStartMs - 100L) * 1000L) {
                            ob.order(ByteOrder.LITTLE_ENDIAN)
                            val sampleBytes = AudioDecoderSupport.bytesPerSampleForEncoding(pcmEnc)
                            val frameBytes = sampleBytes * ch
                            val frames = (info.size / frameBytes).coerceAtLeast(0)
                            if (bufLen + frames > bufArr.size) {
                                val newCap = max(bufArr.size * 2, bufLen + frames).coerceAtMost(maxSamples)
                                bufArr = bufArr.copyOf(newCap)
                            }
                            val writable = frames.coerceAtMost(bufArr.size - bufLen)
                            for (f in 0 until writable) {
                                var acc = 0f
                                val baseOff = info.offset + f * frameBytes
                                for (c in 0 until ch) {
                                    acc += AudioDecoderSupport.readSampleNormalized(ob, baseOff + c * sampleBytes, pcmEnc)
                                }
                                bufArr[bufLen++] = acc / ch
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outDone = true
                            break
                        }
                    } else {
                        break
                    }
                }
                if (progressed) idle = 0 else idle++
            }

            if (bufLen == 0) return FloatArray(0)
            val ratio = sr.toDouble() / 16000.0
            val outLen = ((bufLen / ratio).toInt()).coerceIn(0, 16000 * 600)
            FloatArray(outLen) { i ->
                val p = i * ratio
                val i0 = p.toInt().coerceIn(0, bufLen - 1)
                val i1 = (i0 + 1).coerceAtMost(bufLen - 1)
                val frac = (p - i0).toFloat()
                bufArr[i0] + (bufArr[i1] - bufArr[i0]) * frac
            }
        } catch (_: Throwable) {
            FloatArray(0)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
    }

    internal fun loadWhisperVocab(file: File): Map<Long, String> {
        if (!file.exists()) return emptyMap()
        return runCatching {
            val root = Json.parseToJsonElement(file.readText()).jsonObject
            val map = HashMap<Long, String>(52_000)
            val modelObj = root["model"]?.jsonObject
            if (modelObj != null) {
                // HuggingFace tokenizer.json format
                val vocabObj = modelObj["vocab"]?.jsonObject
                if (vocabObj != null) {
                    for ((token, elem) in vocabObj) {
                        val id = elem.jsonPrimitive.longOrNull ?: elem.jsonPrimitive.intOrNull?.toLong() ?: continue
                        map[id] = token
                    }
                }
                val addedArr = root["added_tokens"]?.jsonArray
                if (addedArr != null) {
                    for (entry in addedArr) {
                        val obj = entry.jsonObject
                        val id = obj["id"]?.jsonPrimitive?.longOrNull ?: continue
                        val content = obj["content"]?.jsonPrimitive?.content ?: continue
                        map[id] = content
                    }
                }
            } else {
                // Standard vocab.json format
                for ((token, elem) in root) {
                    val id = elem.jsonPrimitive.longOrNull ?: elem.jsonPrimitive.intOrNull?.toLong() ?: continue
                    map[id] = token
                }
            }
            map
        }.getOrDefault(emptyMap())
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // MAGIC SUBJECT SEGMENTATION (U2Netp ONNX + Deterministic Saliency Fallback)
    // ─────────────────────────────────────────────────────────────────────────────

    fun computeMagicSubjectMatte(context: Context, bmp: Bitmap): FloatArray {
        val status = getStatus(context)
        if (!status.magicMaskDownloaded) {
            return fallbackSaliencyMatte(bmp)
        }
        val modelFile = File(modelsDir(context), "u2netp.onnx")
        return runCatching {
            val env = OrtEnvironment.getEnvironment()
            val session = env.createSession(modelFile.absolutePath)
            val inputSize = 320
            val resized = Bitmap.createScaledBitmap(bmp, inputSize, inputSize, true)
            val px = IntArray(inputSize * inputSize)
            resized.getPixels(px, 0, inputSize, 0, 0, inputSize, inputSize)
            if (resized !== bmp) resized.recycle()

            val nchw = FloatArray(3 * inputSize * inputSize)
            val planeSize = inputSize * inputSize
            val mean = floatArrayOf(0.485f, 0.456f, 0.406f)
            val std = floatArrayOf(0.229f, 0.224f, 0.225f)
            for (i in 0 until planeSize) {
                val c = px[i]
                nchw[i] = (((c ushr 16) and 0xFF) / 255f - mean[0]) / std[0]
                nchw[planeSize + i] = (((c ushr 8) and 0xFF) / 255f - mean[1]) / std[1]
                nchw[planeSize * 2 + i] = ((c and 0xFF) / 255f - mean[2]) / std[2]
            }

            val inputName = session.inputNames.firstOrNull() ?: "input.1"
            val inTensor = OnnxTensor.createTensor(
                env,
                FloatBuffer.wrap(nchw),
                longArrayOf(1L, 3L, inputSize.toLong(), inputSize.toLong())
            )
            val result = session.run(mapOf(inputName to inTensor))
            val outTensor = result[0] as OnnxTensor
            val fb = outTensor.floatBuffer
            val lowMask = FloatArray(planeSize)
            var minV = Float.MAX_VALUE
            var maxV = -Float.MAX_VALUE
            for (i in 0 until planeSize) {
                val raw = fb.get(i)
                val sig = (1.0 / (1.0 + exp(-raw.toDouble()))).toFloat()
                lowMask[i] = sig
                if (sig < minV) minV = sig
                if (sig > maxV) maxV = sig
            }
            val range = (maxV - minV).coerceAtLeast(1e-4f)
            for (i in lowMask.indices) {
                lowMask[i] = ((lowMask[i] - minV) / range).coerceIn(0f, 1f)
            }
            result.close()
            inTensor.close()
            session.close()

            upsampleBilinear(lowMask, inputSize, inputSize, bmp.width, bmp.height)
        }.getOrElse {
            fallbackSaliencyMatte(bmp)
        }
    }

    fun fallbackSaliencyMatte(bmp: Bitmap): FloatArray {
        val w = bmp.width.coerceAtLeast(1)
        val h = bmp.height.coerceAtLeast(1)
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)

        var bgR = 0f; var bgG = 0f; var bgB = 0f; var bgN = 0
        for (x in 0 until w step max(1, w / 24)) {
            val topC = px[x]
            val botC = px[(h - 1) * w + x]
            bgR += ((topC ushr 16) and 0xFF) + ((botC ushr 16) and 0xFF)
            bgG += ((topC ushr 8) and 0xFF) + ((botC ushr 8) and 0xFF)
            bgB += (topC and 0xFF) + (botC and 0xFF)
            bgN += 2
        }
        val mR = bgR / bgN.coerceAtLeast(1)
        val mG = bgG / bgN.coerceAtLeast(1)
        val mB = bgB / bgN.coerceAtLeast(1)

        val out = FloatArray(w * h)
        val cx = w * 0.5f
        val cy = h * 0.5f
        for (y in 0 until h) {
            val ny = (y - cy) / max(cy, 1f)
            val rowOff = y * w
            for (x in 0 until w) {
                val nx = (x - cx) / max(cx, 1f)
                val centerBias = (1f - hypot(nx, ny) * 0.65f).coerceIn(0.15f, 1f)
                val c = px[rowOff + x]
                val dr = ((c ushr 16) and 0xFF) - mR
                val dg = ((c ushr 8) and 0xFF) - mG
                val db = (c and 0xFF) - mB
                val colorDist = sqrt(dr * dr + dg * dg + db * db) / 255f
                val score = (colorDist * 1.4f + centerBias * 0.45f - 0.38f) * 2.2f
                out[rowOff + x] = score.coerceIn(0f, 1f)
            }
        }
        return out
    }

    private fun upsampleBilinear(src: FloatArray, sw: Int, sh: Int, dw: Int, dh: Int): FloatArray {
        val out = FloatArray(dw * dh)
        for (y in 0 until dh) {
            val sy = (y.toFloat() / max(dh - 1, 1)) * (sh - 1)
            val y0 = sy.toInt().coerceIn(0, sh - 1)
            val y1 = (y0 + 1).coerceAtMost(sh - 1)
            val fy = sy - y0
            val rowOff = y * dw
            for (x in 0 until dw) {
                val sx = (x.toFloat() / max(dw - 1, 1)) * (sw - 1)
                val x0 = sx.toInt().coerceIn(0, sw - 1)
                val x1 = (x0 + 1).coerceAtMost(sw - 1)
                val fx = sx - x0
                val v0 = src[y0 * sw + x0] + (src[y0 * sw + x1] - src[y0 * sw + x0]) * fx
                val v1 = src[y1 * sw + x0] + (src[y1 * sw + x1] - src[y1 * sw + x0]) * fx
                out[rowOff + x] = (v0 + (v1 - v0) * fy).coerceIn(0f, 1f)
            }
        }
        return out
    }

    private fun formatShortSec(ms: Long): String {
        val sec = ms / 1000.0
        return String.format("%.1fs", sec)
    }

    private fun Double.pow(expVal: Double): Double = java.lang.Math.pow(this, expVal)
}
