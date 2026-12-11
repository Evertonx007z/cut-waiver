package com.example.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.ImageFormat
import android.graphics.PixelFormat
import android.media.ImageReader
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.LruCache
import androidx.annotation.OptIn
import androidx.core.graphics.withClip
import androidx.core.graphics.withSave
import androidx.media3.common.C
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.MediaFormatUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.Presentation
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.muxer.BufferInfo
import androidx.media3.muxer.Muxer
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.InAppMp4Muxer
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.example.model.AppSettings
import com.example.model.AudioTransitionType
import com.example.model.ClipTransform
import com.example.model.ColorGrade
import com.example.model.EffectType
import com.example.model.ExportSettings
import com.example.model.ExportStatus
import com.example.model.GradenProject
import com.example.model.MaskScope
import com.example.model.MaskType
import com.example.model.MasterPlatformTarget
import com.example.model.MediaAsset
import com.example.model.MediaType
import com.example.model.PreviewQualityRatio
import com.example.model.ResolutionPreset
import com.example.model.TimelineClip
import com.example.model.TimelineTrack
import com.example.model.TrackCategory
import com.example.model.VideoCodecOption
import com.example.model.WheelGrade
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

object MediaPipeline {

    const val PROJECT_EXTENSION = "cwaiver"

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /**
     * Exact frame grabber for precise frame extraction - decodes exact frames rather than keyframes.
     * Keeps decoder open across seeks for efficiency when extracting multiple frames from the same file.
     */
    @Volatile
    private var exactFrameGrabber: ExactFrameGrabber? = null

    private fun getExactFrameGrabber(context: Context): ExactFrameGrabber = synchronized(this) {
        exactFrameGrabber ?: ExactFrameGrabber(context).also { exactFrameGrabber = it }
    }

    /**
     * Low-priority dedicated dispatcher for video frame decoding & pre-fetching so
     * visual rendering NEVER starves the URGENT_AUDIO master clock thread.
     */
    val videoRenderDispatcher: CoroutineDispatcher = Executors.newFixedThreadPool(2) { r ->
        Thread({
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
            r.run()
        }, "CutWaiver-VideoRender")
    }.asCoroutineDispatcher()

    /**
     * Byte-weighted frame cache scaled between 12 MB and 48 MB depending on heap budget
     * so low-end devices stay stable across 1,000+ 4K clips.
     */
    private val frameCacheMaxKb: Int = ((Runtime.getRuntime().maxMemory() / 1024L) / 8L)
        .toInt()
        .coerceIn(12 * 1024, 48 * 1024)

    private val frameCache = object : LruCache<String, Bitmap>(frameCacheMaxKb) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)

        override fun entryRemoved(evicted: Boolean, key: String?, oldValue: Bitmap?, newValue: Bitmap?) = Unit
    }

    private const val MAX_OPEN_RETRIEVERS = 6
    private val retrieverLock = Any()
    private val retrieverPool = object : LinkedHashMap<String, MediaMetadataRetriever>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MediaMetadataRetriever>?): Boolean {
            if (size > MAX_OPEN_RETRIEVERS && eldest != null) {
                runCatching { eldest.value.release() }
                return true
            }
            return false
        }
    }

    private fun getRetriever(path: String): MediaMetadataRetriever? = synchronized(retrieverLock) {
        retrieverPool[path] ?: runCatching {
            MediaMetadataRetriever().apply { setDataSource(path) }
        }.getOrNull()?.also { retrieverPool[path] = it }
    }

    /**
     * Hardware-accelerated sequential video frame decoder pool (Extractor + MediaCodec -> ImageReader YUV_420_888).
     * Avoids full-GOP software re-seeks on forward playback by stepping frames directly from the active decoder.
     */
    private class FastSequentialVideoDecoder(private val path: String) {
        private var extractor: MediaExtractor? = null
        private var codec: MediaCodec? = null
        private var imageReader: ImageReader? = null
        private var outW = 0
        private var outH = 0
        private var rotationDeg = 0
        private var lastDecodedUs = Long.MIN_VALUE
        private var eosReached = false

        @Synchronized
        fun decodeFrameAt(targetUs: Long, reqW: Int, reqH: Int): Bitmap? {
            // Wrap entire decode logic in try-catch to avoid native crashes
            return try {
                if (!ensureInit()) return null
                val ext = extractor ?: return null
                val dec = codec ?: return null
                val reader = imageReader ?: return null

                val deltaUs = targetUs - lastDecodedUs
                val needsSeek = lastDecodedUs == Long.MIN_VALUE || deltaUs < -40_000L || deltaUs > 750_000L || eosReached
                if (needsSeek) {
                    runCatching { dec.flush() }
                    ext.seekTo(targetUs.coerceAtLeast(0L), MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                    eosReached = false
                    lastDecodedUs = Long.MIN_VALUE
                }

                val info = MediaCodec.BufferInfo()
                var latestBmp: Bitmap? = null
                var inputDone = eosReached
                var tries = 0

                while (tries++ < 90) {
                    if (!inputDone) {
                        val inIdx = dec.dequeueInputBuffer(4_000L)
                        if (inIdx >= 0) {
                            val buf = dec.getInputBuffer(inIdx)
                            if (buf != null) {
                                val sz = ext.readSampleData(buf, 0)
                                if (sz < 0) {
                                    dec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    inputDone = true
                                } else {
                                    dec.queueInputBuffer(inIdx, 0, sz, ext.sampleTime, 0)
                                    ext.advance()
                                }
                            }
                        }
                    }

                    val outIdx = dec.dequeueOutputBuffer(info, 6_000L)
                    if (outIdx >= 0) {
                        val ptsUs = info.presentationTimeUs
                        val isEos = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        val isDesired = ptsUs >= targetUs - 20_000L || (isEos && info.size > 0)
                        try {
                            dec.releaseOutputBuffer(outIdx, isDesired)
                        } catch (e: Exception) {
                            // Ignore release errors on problematic frames
                        }
                        if (isDesired) {
                            var img = runCatching { reader.acquireLatestImage() }.getOrNull()
                            if (img == null) {
                                var waitTry = 0
                                while (img == null && waitTry++ < 3) {
                                    runCatching { Thread.sleep(1L) }
                                    img = runCatching { reader.acquireLatestImage() }.getOrNull()
                                }
                            }
                            if (img != null) {
                                latestBmp?.recycle()
                                try {
                                    latestBmp = imageToScaledBitmap(img, reqW, reqH, rotationDeg)
                                } catch (e: Exception) {
                                    android.util.Log.w("FastSequentialVideoDecoder", "imageToScaledBitmap failed: ${e.javaClass.simpleName}: ${e.message}")
                                }
                                img.close()
                            }
                            lastDecodedUs = ptsUs
                            if (isEos) {
                                eosReached = true
                            }
                            if (latestBmp != null) return latestBmp
                        }
                        if (isEos) {
                            eosReached = true
                            break
                        }
                    } else if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER && inputDone) {
                        break
                    }
                }
                return latestBmp
            } catch (e: Exception) {
                // Log and return null rather than crashing
                android.util.Log.w("FastSequentialVideoDecoder", "Decode failed: ${e.javaClass.simpleName}: ${e.message}")
                close()
                return null
            }
        }

        private fun ensureInit(): Boolean {
            if (codec != null && imageReader != null) return true
            return runCatching {
                val ext = MediaExtractor().apply { setDataSource(path) }
                var vIdx = -1
                var vFmt: MediaFormat? = null
                for (i in 0 until ext.trackCount) {
                    val f = ext.getTrackFormat(i)
                    val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                    if (mime.startsWith("video/")) {
                        vIdx = i; vFmt = f; break
                    }
                }
                if (vIdx < 0 || vFmt == null) {
                    ext.release()
                    return@runCatching false
                }
                ext.selectTrack(vIdx)
                val srcW = vFmt.getInteger(MediaFormat.KEY_WIDTH).coerceAtLeast(16)
                val srcH = vFmt.getInteger(MediaFormat.KEY_HEIGHT).coerceAtLeast(16)
                rotationDeg = if (vFmt.containsKey(MediaFormat.KEY_ROTATION)) {
                    vFmt.getInteger(MediaFormat.KEY_ROTATION)
                } else 0
                outW = srcW
                outH = srcH
                // MediaCodec video decoders produce 0x23 (YUV_420_888) buffers onto ImageReader surfaces
                val reader = runCatching {
                    ImageReader.newInstance(srcW, srcH, ImageFormat.YUV_420_888, 2)
                }.getOrNull() ?: return@runCatching false
                val mime = vFmt.getString(MediaFormat.KEY_MIME) ?: "video/avc"
                val dec = runCatching {
                    MediaCodec.createDecoderByType(mime)
                }.getOrNull() ?: return@runCatching false
                try {
                    dec.configure(vFmt, reader.surface, null, 0)
                    dec.start()
                } catch (e: Exception) {
                    runCatching { dec.release() }
                    runCatching { reader.close() }
                    ext.release()
                    return@runCatching false
                }
                extractor = ext
                imageReader = reader
                codec = dec
                true
            }.getOrElse {
                close()
                false
            }
        }

        @Synchronized
        fun close() {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { imageReader?.close() }
            runCatching { extractor?.release() }
            codec = null
            imageReader = null
            extractor = null
        }
    }

    private const val MAX_SEQUENTIAL_DECODERS = 4
    private val seqDecoderLock = Any()
    private val seqDecoderFailCounts = ConcurrentHashMap<String, Int>()
    private val seqDecoderPool = object : LinkedHashMap<String, FastSequentialVideoDecoder>(6, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FastSequentialVideoDecoder>?): Boolean {
            if (size > MAX_SEQUENTIAL_DECODERS && eldest != null) {
                eldest.value.close()
                return true
            }
            return false
        }
    }

    private fun decodeWithFastSequential(path: String, timeUs: Long, reqW: Int, reqH: Int): Bitmap? {
        // Disabled: ImageReader.getPlanes() has caused a reproducible JNI abort on the target
        // Android 14 device. Callers use MediaMetadataRetriever as the safe fallback.
        return null
        @Suppress("UNREACHABLE_CODE")
        val fails = seqDecoderFailCounts[path] ?: 0
        if (fails >= 4) return null
        val dec = synchronized(seqDecoderLock) {
            seqDecoderPool[path] ?: FastSequentialVideoDecoder(path).also { seqDecoderPool[path] = it }
        }
        val bmp = runCatching {
            dec.decodeFrameAt(timeUs, reqW, reqH)
        }.getOrNull()
        if (bmp == null) {
            seqDecoderFailCounts[path] = fails + 1
            synchronized(seqDecoderLock) {
                seqDecoderPool.remove(path)?.close()
            }
        } else {
            seqDecoderFailCounts.remove(path)
        }
        return bmp
    }

    fun resetDecoderCooldown(path: String? = null) {
        if (path == null) seqDecoderFailCounts.clear() else seqDecoderFailCounts.remove(path)
    }

    private fun projectsDir(context: Context): File =
        File(context.filesDir, "graden_projects").apply { mkdirs() }

    private fun thumbsDir(context: Context): File =
        File(context.filesDir, "graden_thumbs").apply { mkdirs() }

    private fun mediaDir(context: Context): File =
        File(context.filesDir, "graden_media").apply { mkdirs() }

    private fun proxyDir(context: Context): File =
        File(context.filesDir, "graden_proxies").apply { mkdirs() }

    fun serializeProjectJson(project: GradenProject): String =
        json.encodeToString(project)

    fun deserializeProjectJson(rawJson: String): GradenProject? =
        runCatching {
            val migrated = rawJson
                .replace("\"type\": \"GRAPHICS\"", "\"type\": \"SHAPE\"")
                .replace("\"type\":\"GRAPHICS\"", "\"type\":\"SHAPE\"")
                .replace("\"category\": \"GRAPHICS\"", "\"category\": \"SHAPE\"")
                .replace("\"category\":\"GRAPHICS\"", "\"category\":\"SHAPE\"")
            json.decodeFromString<GradenProject>(migrated)
        }.getOrNull()

    fun loadSettings(context: Context): AppSettings {
        val file = File(context.filesDir, "app_settings.json")
        if (!file.exists()) return AppSettings()
        return runCatching { json.decodeFromString<AppSettings>(file.readText()) }
            .getOrDefault(AppSettings())
    }

    fun saveSettings(context: Context, settings: AppSettings) {
        runCatching {
            File(context.filesDir, "app_settings.json").writeText(json.encodeToString(settings))
        }
    }

    fun resolveTreeDisplayName(context: Context, treeUri: Uri): String {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        if (!docId.isNullOrBlank()) {
            val cleaned = docId.substringAfter(':', docId).trim('/')
            if (cleaned.isNotBlank()) return cleaned
        }
        return queryDisplayName(context, treeUri) ?: "Selected Folder"
    }

    private fun writeTextToTree(
        context: Context,
        treeUriStr: String,
        fileName: String,
        mimeType: String,
        content: String
    ): Uri? {
        return runCatching {
            val treeUri = Uri.parse(treeUriStr)
            val parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
            val docUri = DocumentsContract.createDocument(context.contentResolver, parentUri, mimeType, fileName)
                ?: return null
            context.contentResolver.openOutputStream(docUri, "wt")?.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
            }
            docUri
        }.getOrNull()
    }

    private fun copyFileToTree(
        context: Context,
        treeUriStr: String,
        file: File,
        mimeType: String
    ): Uri? {
        if (!file.exists()) return null
        return runCatching {
            val treeUri = Uri.parse(treeUriStr)
            val parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
            val docUri = DocumentsContract.createDocument(context.contentResolver, parentUri, mimeType, file.name)
                ?: return null
            context.contentResolver.openOutputStream(docUri)?.use { out ->
                file.inputStream().use { it.copyTo(out) }
            }
            docUri
        }.getOrNull()
    }

    fun saveProject(context: Context, project: GradenProject): File {
        val serialized = serializeProjectJson(project)
        val dir = projectsDir(context)
        val file = File(dir, "${project.id}.$PROJECT_EXTENSION")
        file.writeText(serialized)
        File(dir, "${project.id}.graden").takeIf { it.exists() }?.delete()
        val settings = loadSettings(context)
        val customTree = settings.customProjectsTreeUri
        if (!customTree.isNullOrBlank()) {
            val safeName = project.name.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { project.id }
            writeTextToTree(context, customTree, "${safeName}.$PROJECT_EXTENSION", "application/json", serialized)
        }
        return file
    }

    fun loadAllProjects(context: Context): List<GradenProject> {
        val files = projectsDir(context)
            .listFiles { f -> f.extension == PROJECT_EXTENSION || f.extension == "graden" }
            ?.sortedBy { if (it.extension == PROJECT_EXTENSION) 0 else 1 }
            ?: return emptyList()
        val dedup = LinkedHashMap<String, GradenProject>()
        for (file in files) {
            val parsed = deserializeProjectJson(file.readText()) ?: continue
            if (!dedup.containsKey(parsed.id)) {
                dedup[parsed.id] = parsed
            }
        }
        return dedup.values.sortedByDescending { it.updatedAtMs }
    }

    suspend fun importProjectFromUri(context: Context, uri: Uri): GradenProject? = withContext(Dispatchers.IO) {
        val raw = runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull() ?: return@withContext null
        val decoded = deserializeProjectJson(raw) ?: return@withContext null
        val existingIds = loadAllProjects(context).map { it.id }.toSet()
        val imported = decoded.copy(
            id = if (decoded.id in existingIds) UUID.randomUUID().toString() else decoded.id,
            updatedAtMs = System.currentTimeMillis()
        )
        saveProject(context, imported)
        imported
    }

    fun deleteProject(context: Context, projectId: String) {
        val dir = projectsDir(context)
        File(dir, "$projectId.$PROJECT_EXTENSION").delete()
        File(dir, "$projectId.graden").delete()
    }

    fun detectHardwareEncoderName(isHevc: Boolean): Pair<Boolean, String> {
        val mime = if (isHevc) MediaFormat.MIMETYPE_VIDEO_HEVC else MediaFormat.MIMETYPE_VIDEO_AVC
        return try {
            val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            val encoders = list.codecInfos.filter { it.isEncoder && it.supportedTypes.any { t -> t.equals(mime, true) } }
            val hw = encoders.firstOrNull {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) it.isHardwareAccelerated
                else !it.name.contains("google", ignoreCase = true)
            }
            if (hw != null) {
                val brand = when {
                    hw.name.contains("qcom", true) || hw.name.contains("qti", true) -> "Qualcomm"
                    hw.name.contains("exynos", true) || hw.name.contains("sec", true) -> "Exynos"
                    hw.name.contains("mtk", true) -> "MediaTek"
                    hw.name.contains("c2.android", true) -> "Android"
                    else -> hw.name.substringAfter('.').replaceFirstChar { it.uppercase() }
                }
                true to brand
            } else {
                val sw = encoders.firstOrNull()
                false to (sw?.name?.substringAfter('.') ?: "Software")
            }
        } catch (_: Throwable) {
            false to "Android Codec"
        }
    }

    suspend fun importMediaUri(
        context: Context,
        uri: Uri,
        forcedType: MediaType? = null,
        appSettings: AppSettings = loadSettings(context)
    ): MediaAsset? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: ""
        val displayHint = queryDisplayName(context, uri)
        val extHint = displayHint?.substringAfterLast('.', "")?.lowercase().orEmpty()
        val type = forcedType ?: when {
            mime.startsWith("video") || extHint in setOf("mp4", "mov", "mkv", "webm", "m4v", "3gp") -> MediaType.VIDEO
            mime.startsWith("audio") || extHint in setOf("mp3", "wav", "m4a", "aac", "ogg", "flac", "opus") -> MediaType.AUDIO
            else -> MediaType.IMAGE
        }

        val displayName = displayHint
            ?: when (type) {
                MediaType.VIDEO -> "clip_${System.currentTimeMillis() % 10000}.mp4"
                MediaType.AUDIO -> "audio_${System.currentTimeMillis() % 10000}.m4a"
                MediaType.IMAGE -> "still_${System.currentTimeMillis() % 10000}.jpg"
                MediaType.SHAPE -> "shape_${System.currentTimeMillis() % 10000}.png"
                MediaType.TEXT -> "Title"
                MediaType.CAPTION -> "Caption"
            }

        val ext = displayName.substringAfterLast('.', when (type) {
            MediaType.VIDEO -> "mp4"
            MediaType.AUDIO -> "m4a"
            MediaType.SHAPE -> "png"
            else -> "jpg"
        })
        val assetId = UUID.randomUUID().toString()
        var destFile = File(mediaDir(context), "$assetId.$ext")

        runCatching {
            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            }
        }.onFailure { return@withContext null }

        if (type == MediaType.VIDEO && appSettings.convertMediaToEditFriendly) {
            val editFriendlyFile = File(mediaDir(context), "${assetId}_edit.mp4")
            if (transcodeToEditFriendlyMp4(destFile, editFriendlyFile, appSettings.editFriendlyMaxLongEdge)) {
                destFile.delete()
                destFile = editFriendlyFile
            } else {
                editFriendlyFile.delete()
            }
        }

        var durationMs = if (type == MediaType.IMAGE) {
            appSettings.defaultImageDurationMs.coerceIn(500L, 120_000L)
        } else 5000L
        var width = 1920
        var height = 1080
        var hasAudio = false
        var thumbPath: String? = null
        var proxyPath: String? = null

        if (type == MediaType.VIDEO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(destFile.absolutePath)
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()?.coerceAtLeast(500L) ?: 5000L
                width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    ?.toIntOrNull() ?: 1920
                height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    ?.toIntOrNull() ?: 1080
                hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
                    ?.equals("yes", ignoreCase = true) == true
                val bmp = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                if (bmp != null) {
                    val thumbFile = File(thumbsDir(context), "${assetId}_0.jpg")
                    saveScaledJpeg(bmp, thumbFile, 200)
                    thumbPath = thumbFile.absolutePath
                    val proxyFile = File(proxyDir(context), "${assetId}_proxy.jpg")
                    saveScaledJpeg(bmp, proxyFile, 420)
                    proxyPath = proxyFile.absolutePath
                    bmp.recycle()
                }
            } catch (_: Throwable) {
            } finally {
                runCatching { retriever.release() }
            }
        } else if (type == MediaType.AUDIO) {
            hasAudio = true
            var probedDur: Long? = null
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(destFile.absolutePath)
                probedDur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()?.takeIf { it > 0L }
            } catch (_: Throwable) {
            } finally {
                runCatching { retriever.release() }
            }
            durationMs = (probedDur
                ?: AudioDecoderSupport.probeAudioDurationMs(destFile, Uri.fromFile(destFile), context)
                ?: 15000L).coerceAtLeast(500L)
        } else if (type == MediaType.IMAGE || type == MediaType.SHAPE) {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(destFile.absolutePath, opts)
            if (opts.outWidth > 0) width = opts.outWidth
            if (opts.outHeight > 0) height = opts.outHeight
            val bmp = decodeScaledBitmap(destFile.absolutePath, 420, 420)
            if (bmp != null) {
                val thumbFile = File(thumbsDir(context), "${assetId}_0.jpg")
                saveScaledJpeg(bmp, thumbFile, 200)
                thumbPath = thumbFile.absolutePath
                val proxyFile = File(proxyDir(context), "${assetId}_proxy.jpg")
                saveScaledJpeg(bmp, proxyFile, 420)
                proxyPath = proxyFile.absolutePath
                bmp.recycle()
            }
        }

        val localUriStr = Uri.fromFile(destFile).toString()
        val waveformPeaks = if (hasAudio) {
            AudioWaveformExtractor.extractPeaks(localUriStr, durationMs, context = context)
        } else {
            emptyList()
        }

        MediaAsset(
            id = assetId,
            name = displayName,
            uriString = localUriStr,
            type = type,
            durationMs = durationMs,
            width = width,
            height = height,
            hasAudio = hasAudio,
            thumbnailPath = thumbPath,
            proxyPath = proxyPath,
            waveformPeaks = waveformPeaks
        )
    }

    /**
     * Generates a lightweight short-GOP (1s I-frame) H.264 proxy MP4 for smooth timeline scrubbing & playback.
     */
    suspend fun generateProxyVideoMp4(
        context: Context,
        asset: MediaAsset,
        proxyRatio: PreviewQualityRatio = PreviewQualityRatio.RATIO_1_4
    ): String? = withContext(videoRenderDispatcher) {
        if (asset.type != MediaType.VIDEO) return@withContext null
        val srcPath = Uri.parse(asset.uriString).path ?: return@withContext null
        val srcFile = File(srcPath)
        if (!srcFile.exists()) return@withContext null

        val targetEdge = proxyRatio.maxLongEdgePx.coerceIn(320, 720)
        if (maxOf(asset.width, asset.height) <= targetEdge + 64) {
            // Source is already compact; avoid redundant re-encode
            return@withContext null
        }
        val dstFile = File(proxyDir(context), "${asset.id}_proxy_${targetEdge}.mp4")
        if (dstFile.exists() && dstFile.length() > 4096L) {
            return@withContext Uri.fromFile(dstFile).toString()
        }
        val tmpFile = File(dstFile.parentFile, "${dstFile.nameWithoutExtension}.partial.mp4")
        runCatching { tmpFile.delete() }
        val outH = ((targetEdge * asset.height.coerceAtLeast(1).toFloat() / asset.width.coerceAtLeast(1)).toInt() / 2 * 2).coerceAtLeast(2)
        val outW = (targetEdge / 2 * 2).coerceAtLeast(2)
        val encoder = DefaultEncoderFactory.Builder(context)
            .setRequestedVideoEncoderSettings(
                VideoEncoderSettings.Builder()
                    .setBitrate((outW * outH * 4).coerceIn(500_000, 6_000_000))
                    .setiFrameIntervalSeconds(1f)
                    .build()
            )
            .setEnableFallback(true)
            .build()
        val edited = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(srcFile)))
            .setEffects(Effects(emptyList(), listOf(Presentation.createForHeight(outH))))
            .build()
        val composition = Composition.Builder(EditedMediaItemSequence.Builder(edited).build()).build()
        suspendCancellableCoroutine { continuation ->
            val transformer = Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setEncoderFactory(encoder)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        val success = tmpFile.exists() && tmpFile.length() > 4096L &&
                            runCatching { tmpFile.renameTo(dstFile) }.getOrDefault(false)
                        if (continuation.isActive) continuation.resume(if (success) Uri.fromFile(dstFile).toString() else null)
                    }

                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        runCatching { tmpFile.delete() }
                        if (continuation.isActive) continuation.resume(null)
                    }
                })
                .build()
            continuation.invokeOnCancellation { runCatching { transformer.cancel() }; runCatching { tmpFile.delete() } }
            runCatching { transformer.start(composition, tmpFile.absolutePath) }
                .onFailure { runCatching { tmpFile.delete() }; if (continuation.isActive) continuation.resume(null) }
        }
    }

    /**
     * Converts high-compression/B-frame mobile videos into short-GOP (1s I-frame interval) H.264 AVC MP4
     * with audio passthrough for instant timeline scrubbing and zero-stall multi-stream playback.
     */
    @OptIn(UnstableApi::class)
    private fun transcodeToEditFriendlyMp4(srcFile: File, dstFile: File, maxLongEdge: Int): Boolean {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        var encoder: MediaCodec? = null
        var imageReader: ImageReader? = null
        var muxer: Muxer? = null
        var muxerState = MuxerLifecycleState()
        return runCatching {
            extractor.setDataSource(srcFile.absolutePath)
            var vTrack = -1
            var aTrack = -1
            var vFmt: MediaFormat? = null
            var aFmt: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val m = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (m.startsWith("video/") && vTrack < 0) {
                    vTrack = i; vFmt = f
                } else if (m.startsWith("audio/") && aTrack < 0) {
                    aTrack = i; aFmt = f
                }
            }
            if (vTrack < 0 || vFmt == null) return false

            val srcW = vFmt.getInteger(MediaFormat.KEY_WIDTH).coerceAtLeast(16)
            val srcH = vFmt.getInteger(MediaFormat.KEY_HEIGHT).coerceAtLeast(16)
            val rotationDeg = if (vFmt.containsKey(MediaFormat.KEY_ROTATION)) vFmt.getInteger(MediaFormat.KEY_ROTATION) else 0
            val fps = if (vFmt.containsKey(MediaFormat.KEY_FRAME_RATE)) vFmt.getInteger(MediaFormat.KEY_FRAME_RATE).coerceIn(15, 60) else 30
            val scale = if (maxLongEdge > 0 && maxOf(srcW, srcH) > maxLongEdge) {
                maxLongEdge.toFloat() / maxOf(srcW, srcH).toFloat()
            } else 1f
            // Round to even macroblock dimensions preserving exact source aspect ratio & rotation
            val dstW = (((srcW * scale).toInt() + 1) and 1.inv()).coerceAtLeast(32)
            val dstH = (((srcH * scale).toInt() + 1) and 1.inv()).coerceAtLeast(32)

            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            val colorFmt = pickAvcEncoderAndColorFormat(encoder!!)
            val encFmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, dstW, dstH).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, colorFmt)
                setInteger(MediaFormat.KEY_BIT_RATE, (dstW * dstH * 5).coerceIn(2_000_000, 14_000_000))
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1) // 1s keyframe interval for snappy edit scrubbing
                if (rotationDeg != 0) {
                    setInteger(MediaFormat.KEY_ROTATION, rotationDeg)
                }
            }
            encoder!!.configure(encFmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder!!.start()

            val inputFmt = runCatching { encoder!!.inputFormat }.getOrNull()
            val stride = inputFmt?.takeIf { it.containsKey(MediaFormat.KEY_STRIDE) }?.getInteger(MediaFormat.KEY_STRIDE)?.coerceAtLeast(dstW) ?: dstW
            val sliceH = inputFmt?.takeIf { it.containsKey(MediaFormat.KEY_SLICE_HEIGHT) }?.getInteger(MediaFormat.KEY_SLICE_HEIGHT)?.coerceAtLeast(dstH) ?: dstH

            imageReader = ImageReader.newInstance(srcW, srcH, ImageFormat.YUV_420_888, 2)
            decoder = MediaCodec.createDecoderByType(vFmt.getString(MediaFormat.KEY_MIME) ?: MediaFormat.MIMETYPE_VIDEO_AVC)
            decoder!!.configure(vFmt, imageReader!!.surface, null, 0)
            decoder!!.start()
            extractor.selectTrack(vTrack)

            muxer = InAppMp4Muxer.Factory().create(dstFile.absolutePath)
            var outVTrack = -1
            var outATrack = -1
            if (aTrack >= 0 && aFmt != null) {
                outATrack = runCatching {
                    muxer!!.addTrack(MediaFormatUtil.createFormatFromMediaFormat(aFmt!!))
                }.getOrDefault(-1)
            }

            val decInfo = MediaCodec.BufferInfo()
            val encInfo = MediaCodec.BufferInfo()
            val argb = IntArray(dstW * dstH)
            var decInDone = false
            var decOutDone = false
            var encOutDone = false
            var safety = 0

            while (!encOutDone && safety++ < 25_000) {
                if (!decInDone) {
                    val idx = decoder!!.dequeueInputBuffer(5_000L)
                    if (idx >= 0) {
                        val b = decoder!!.getInputBuffer(idx)
                        if (b != null) {
                            val sz = extractor.readSampleData(b, 0)
                            if (sz < 0) {
                                decoder!!.queueInputBuffer(idx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                decInDone = true
                            } else {
                                decoder!!.queueInputBuffer(idx, 0, sz, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                if (!decOutDone) {
                    val outIdx = decoder!!.dequeueOutputBuffer(decInfo, 5_000L)
                    if (outIdx >= 0) {
                        val ptsUs = decInfo.presentationTimeUs
                        val eos = (decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        val shouldRender = !eos || decInfo.size > 0
                        decoder!!.releaseOutputBuffer(outIdx, shouldRender)
                        var img = if (shouldRender) runCatching { imageReader!!.acquireLatestImage() }.getOrNull() else null
                        if (shouldRender && img == null) {
                            var waitTry = 0
                            while (img == null && waitTry++ < 3) {
                                runCatching { Thread.sleep(1L) }
                                img = runCatching { imageReader!!.acquireLatestImage() }.getOrNull()
                            }
                        }
                        if (img != null) {
                            val converted = runCatching {
                                imageToArgbArray(img!!, argb, dstW, dstH)
                            }.getOrDefault(false)
                            img!!.close()

                            if (converted) {
                                val encInIdx = encoder!!.dequeueInputBuffer(10_000L)
                                if (encInIdx >= 0) {
                                    val queued = if (colorFmt == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible) {
                                        writeFlexibleImageToCodec(encoder!!, encInIdx, argb, dstW, dstH)
                                    } else {
                                        val eb = encoder!!.getInputBuffer(encInIdx)
                                        if (eb != null) argbToYuv420(argb, dstW, dstH, stride, sliceH, colorFmt == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar, eb) else 0
                                    }
                                    if (queued > 0) encoder!!.queueInputBuffer(encInIdx, 0, queued, ptsUs, 0)
                                }
                            }
                        }
                        if (eos) {
                            decOutDone = true
                            val encInIdx = encoder!!.dequeueInputBuffer(10_000L)
                            if (encInIdx >= 0) {
                                encoder!!.queueInputBuffer(encInIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            }
                        }
                    }
                }

                while (true) {
                    val status = encoder!!.dequeueOutputBuffer(encInfo, 5_000L)
                    if (status == MediaCodec.INFO_TRY_AGAIN_LATER) break
                    else if (status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        if (outVTrack < 0) {
                            outVTrack = muxer!!.addTrack(MediaFormatUtil.createFormatFromMediaFormat(encoder!!.outputFormat))
                            muxerState = muxerState.copy(started = true)
                        }
                    } else if (status >= 0) {
                        val encBuf = encoder!!.getOutputBuffer(status)
                        if (encBuf != null && encInfo.size > 0 && outVTrack >= 0) {
                            if ((encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                                val copy = ByteBuffer.allocateDirect(encInfo.size)
                                encBuf.position(encInfo.offset)
                                encBuf.limit(encInfo.offset + encInfo.size)
                                copy.put(encBuf)
                                copy.flip()
                                val cFlags = if ((encInfo.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0) C.BUFFER_FLAG_KEY_FRAME else 0
                                muxer!!.writeSampleData(outVTrack, copy, BufferInfo(encInfo.presentationTimeUs, encInfo.size, cFlags))
                                muxerState = muxerState.copy(samplesWritten = muxerState.samplesWritten + 1)
                            }
                        }
                        encoder!!.releaseOutputBuffer(status, false)
                        if ((encInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            encOutDone = true
                            break
                        }
                    }
                }
            }

            // Copy audio samples cleanly if source had an audio track
            if (muxerState.samplesWritten > 0 && outATrack >= 0 && aTrack >= 0) {
                extractor.unselectTrack(vTrack)
                extractor.selectTrack(aTrack)
                extractor.seekTo(0L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                val aBuf = ByteBuffer.allocateDirect(256 * 1024)
                while (true) {
                    aBuf.clear()
                    val sz = extractor.readSampleData(aBuf, 0)
                    if (sz < 0) break
                    val copy = ByteBuffer.allocateDirect(sz)
                    aBuf.limit(sz)
                    copy.put(aBuf)
                    copy.flip()
                    val cFlags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) C.BUFFER_FLAG_KEY_FRAME else 0
                    muxer!!.writeSampleData(outATrack, copy, BufferInfo(extractor.sampleTime, sz, cFlags))
                    extractor.advance()
                }
            }

            if (muxerState.samplesWritten > 0) {
                muxer!!.close()
                muxerState = muxerState.copy(stopped = true)
            }
            muxerState.stopped && dstFile.exists() && dstFile.length() > 4096L
        }.getOrElse {
            false
        }.also { ok ->
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            runCatching { imageReader?.close() }
            runCatching { extractor.release() }
            if (muxer != null && !muxerState.stopped) {
                runCatching { muxer!!.close() }
            }
            if (!ok) {
                runCatching { dstFile.delete() }
            }
        }
    }

    suspend fun extractClipFilmstrip(
        context: Context,
        clip: TimelineClip,
        frameCount: Int = 5
    ): List<String> = withContext(Dispatchers.IO) {
        if (clip.type == MediaType.TEXT || clip.type == MediaType.CAPTION || clip.type == MediaType.AUDIO) {
            return@withContext emptyList()
        }
        val filePath = Uri.parse(clip.uriString).path ?: return@withContext emptyList()
        if (!File(filePath).exists()) return@withContext emptyList()

        val result = mutableListOf<String>()
        if (clip.type == MediaType.IMAGE || clip.type == MediaType.SHAPE) {
            val thumbFile = File(thumbsDir(context), "${clip.id}_0.jpg")
            if (!thumbFile.exists()) {
                decodeScaledBitmap(filePath, 200, 140)?.let { bmp ->
                    saveScaledJpeg(bmp, thumbFile, 160)
                    bmp.recycle()
                }
            }
            if (thumbFile.exists()) result.add(thumbFile.absolutePath)
            return@withContext result
        }

        val grabber = ExactFrameGrabber(context)
        val visibleSpanMs = (clip.durationMs.toFloat() * clip.speed.coerceIn(0.25f, 3f))
            .toLong()
            .coerceIn(200L, (clip.sourceDurationMs - clip.trimStartMs).coerceAtLeast(200L))
        for (i in 0 until frameCount) {
            val outFile = File(thumbsDir(context), "${clip.id}_${clip.trimStartMs}_${clip.durationMs}_$i.jpg")
            if (outFile.exists()) {
                result.add(outFile.absolutePath)
                continue
            }
            val timeMs = (clip.trimStartMs + (i * visibleSpanMs) / frameCount.coerceAtLeast(1))
                .coerceIn(0L, clip.sourceDurationMs.coerceAtLeast(1L))
            val timeUs = timeMs * 1000L
            val frame = runCatching {
                grabber.grab(filePath, timeUs, 180, 120) { false }
            }.getOrNull()
            // Do not fall back to the ImageReader decoder here. Some Android 14 vendor codecs
            // return invalid YUV plane buffers and Image.getPlanes() aborts the process in JNI.
            val fallbackFrame = if (frame == null) {
                runCatching {
                    val retriever = MediaMetadataRetriever().apply { setDataSource(filePath) }
                    try {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                            retriever.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST, 180, 120)
                        } else {
                            retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                        }
                    } finally {
                        retriever.release()
                    }
                }.getOrNull()
            } else frame
            if (fallbackFrame != null) {
                saveScaledJpeg(fallbackFrame, outFile, 160)
                fallbackFrame.recycle()
                result.add(outFile.absolutePath)
            }
        }
        grabber.release()
        result
    }

    private val baseLayerLock = Any()
    private var cachedBaseKey: String = ""
    private var cachedBaseBitmap: Bitmap? = null

    private fun computeBaseLayerSignature(
        tracks: List<TimelineTrack>,
        clipsByTrack: Map<String, List<TimelineClip>>,
        playheadMs: Long,
        outW: Int,
        outH: Int,
        fastPlaybackMode: Boolean,
        decodeProxyMode: Boolean,
        bypassGradeForClipId: String?
    ): String {
        val sb = StringBuilder(128)
        val bucketMs = if (fastPlaybackMode) (playheadMs / 33L) * 33L else playheadMs
        sb.append(bucketMs).append('#').append(outW).append('x').append(outH)
            .append('#').append(fastPlaybackMode).append('#').append(decodeProxyMode)
            .append('#').append(bypassGradeForClipId.orEmpty())
        for (tr in tracks) {
            val active = clipsByTrack[tr.id]?.filter { playheadMs >= it.startTimeMs && playheadMs < it.endTimeMs }.orEmpty()
            for (c in active) {
                sb.append('|').append(c.id).append(':').append(c.trimStartMs).append(':')
                    .append(c.durationMs).append(':').append(c.transform.hashCode()).append(':')
                    .append(c.colorGrade.hashCode()).append(':').append(c.effects.hashCode()).append(':')
                    .append(c.masks.hashCode()).append(':').append(c.keyframes.hashCode()).append(':')
                    .append(c.transitionIn?.hashCode() ?: 0).append(':').append(c.transitionOut?.hashCode() ?: 0)
                    .append(':').append(c.chromaKeyColorHex)
            }
        }
        return sb.toString()
    }

    /**
     * 5-Tier Composite Preview Renderer running on low-priority [videoRenderDispatcher]:
     * - Scales dynamically: crisp 1:1 when paused, [proxyRatio]/[previewRatio] during playback
     * - Incremental Base-Layer caching: editing/moving overlays skips re-decoding/shading lower video tracks
     * - GPU Composition Pipeline ([GpuPreviewCompositor]) for Visual FX, Color Grading, Masks & all 18 GLTransitions
     * - Safe CPU software fallback on headless/JVM test environments
     */
    suspend fun renderCompositeFrame(
        context: Context,
        project: GradenProject,
        playheadMs: Long,
        bypassGradeForClipId: String? = null,
        fastPlaybackMode: Boolean = false,
        previewRatio: PreviewQualityRatio = PreviewQualityRatio.RATIO_1_2,
        proxyRatio: PreviewQualityRatio = PreviewQualityRatio.RATIO_1_4
    ): Bitmap = withContext(videoRenderDispatcher) {
        val activeRatio = if (!fastPlaybackMode) {
            PreviewQualityRatio.RATIO_1_1
        } else if (project.proxyEnabled) {
            proxyRatio
        } else {
            previewRatio
        }
        val targetLongEdge = if (!fastPlaybackMode) {
            maxOf(project.width, project.height).coerceIn(720, 1440)
        } else {
            (activeRatio.maxLongEdgePx * 0.78f).toInt().coerceIn(200, 960)
        }
        val decodeProxyMode = fastPlaybackMode && project.proxyEnabled

        val aspect = project.width.coerceAtLeast(1).toFloat() / project.height.coerceAtLeast(1).toFloat()
        val (outW, outH) = if (aspect >= 1f) {
            targetLongEdge to (targetLongEdge / aspect).toInt().coerceAtLeast(120)
        } else {
            (targetLongEdge * aspect).toInt().coerceAtLeast(120) to targetLongEdge
        }

        val trackOrder = project.tracks
            .filter { !it.isAudio && it.isVisible }
            .reversed()
        val clipsByTrack = TimelineEngine.indexClipsByTrackSorted(project.clips)

        // Split tracks into base (VIDEO) vs trailing pure overlay tracks (TEXT/SHAPE) for incremental layer reuse
        val firstOverlayIdx = trackOrder.indexOfLast { it.category == TrackCategory.VIDEO }
            .let { lastVideoIdx -> if (lastVideoIdx >= 0) lastVideoIdx + 1 else 0 }
        val baseTracks = trackOrder.subList(0, firstOverlayIdx)
        val overlayTracks = trackOrder.subList(firstOverlayIdx, trackOrder.size)

        val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)

        if (baseTracks.isNotEmpty() && overlayTracks.isNotEmpty()) {
            val baseKey = computeBaseLayerSignature(
                tracks = baseTracks,
                clipsByTrack = clipsByTrack,
                playheadMs = playheadMs,
                outW = outW,
                outH = outH,
                fastPlaybackMode = fastPlaybackMode,
                decodeProxyMode = decodeProxyMode,
                bypassGradeForClipId = bypassGradeForClipId
            )
            val cachedBase = synchronized(baseLayerLock) {
                if (cachedBaseKey == baseKey) cachedBaseBitmap?.takeIf { !it.isRecycled && it.width == outW && it.height == outH } else null
            }
            if (cachedBase != null) {
                canvas.drawBitmap(cachedBase, 0f, 0f, null)
            } else {
                canvas.drawColor(Color.rgb(12, 12, 14))
                renderTrackListToCanvas(
                    context = context,
                    canvas = canvas,
                    tracks = baseTracks,
                    clipsByTrack = clipsByTrack,
                    playheadMs = playheadMs,
                    outW = outW,
                    outH = outH,
                    decodeProxyMode = decodeProxyMode,
                    bypassGradeForClipId = bypassGradeForClipId,
                    fastPlaybackMode = fastPlaybackMode
                )
                val snapshot = output.copy(Bitmap.Config.ARGB_8888, false)
                synchronized(baseLayerLock) {
                    cachedBaseBitmap?.takeIf { !it.isRecycled }?.recycle()
                    cachedBaseKey = baseKey
                    cachedBaseBitmap = snapshot
                }
            }
            renderTrackListToCanvas(
                context = context,
                canvas = canvas,
                tracks = overlayTracks,
                clipsByTrack = clipsByTrack,
                playheadMs = playheadMs,
                outW = outW,
                outH = outH,
                decodeProxyMode = decodeProxyMode,
                bypassGradeForClipId = bypassGradeForClipId,
                fastPlaybackMode = fastPlaybackMode
            )
        } else {
            canvas.drawColor(Color.rgb(12, 12, 14))
            renderTrackListToCanvas(
                context = context,
                canvas = canvas,
                tracks = trackOrder,
                clipsByTrack = clipsByTrack,
                playheadMs = playheadMs,
                outW = outW,
                outH = outH,
                decodeProxyMode = decodeProxyMode,
                bypassGradeForClipId = bypassGradeForClipId,
                fastPlaybackMode = fastPlaybackMode
            )
        }
        output
    }

    private fun renderTrackListToCanvas(
        context: Context,
        canvas: Canvas,
        tracks: List<TimelineTrack>,
        clipsByTrack: Map<String, List<TimelineClip>>,
        playheadMs: Long,
        outW: Int,
        outH: Int,
        decodeProxyMode: Boolean,
        bypassGradeForClipId: String?,
        fastPlaybackMode: Boolean
    ) {
        for (track in tracks) {
            val trackClipsSorted = clipsByTrack[track.id] ?: continue
            val activeClips = trackClipsSorted.filter {
                playheadMs >= it.startTimeMs && playheadMs < it.endTimeMs
            }
            for (clip in activeClips) {
                val evaluatedTransform = evaluateEffectsAndTransform(clip, playheadMs)
                if (evaluatedTransform.opacity <= 0.01f) continue

                val trInProgress = GLTransitionEngine.evaluateInProgress(clip, playheadMs)
                val trIn = clip.transitionIn
                val trOutProgress = GLTransitionEngine.evaluateOutProgress(clip, playheadMs)
                val trOut = clip.transitionOut

                if (trInProgress != null && trIn != null) {
                    val toCanvasBmp = renderSingleClipToCanvas(
                        context = context,
                        clip = clip,
                        playheadMs = playheadMs,
                        outW = outW,
                        outH = outH,
                        proxyEnabled = decodeProxyMode,
                        bypassGradeForClipId = bypassGradeForClipId,
                        fastPlaybackMode = fastPlaybackMode
                    ) ?: continue

                    val prevClip = trackClipsSorted.lastOrNull { it.endTimeMs <= clip.startTimeMs }
                    val fromCanvasBmp = if (prevClip != null) {
                        val tailMs = (prevClip.endTimeMs - 33L).coerceAtLeast(prevClip.startTimeMs)
                        renderSingleClipToCanvas(
                            context = context,
                            clip = prevClip,
                            playheadMs = tailMs,
                            outW = outW,
                            outH = outH,
                            proxyEnabled = decodeProxyMode,
                            bypassGradeForClipId = bypassGradeForClipId,
                            fastPlaybackMode = fastPlaybackMode
                        )
                    } else null

                    val blended = GpuPreviewCompositor.blendTransitionGpu(
                        fromBmp = fromCanvasBmp,
                        toBmp = toCanvasBmp,
                        transition = trIn,
                        progress = trInProgress
                    ) ?: GLTransitionEngine.blendFrames(
                        fromBmp = fromCanvasBmp,
                        toBmp = toCanvasBmp,
                        transition = trIn,
                        progress = trInProgress
                    )
                    canvas.drawBitmap(blended, 0f, 0f, null)
                    if (!GpuPreviewCompositor.ownsBitmap(blended)) blended.recycle()
                    toCanvasBmp.recycle()
                    fromCanvasBmp?.recycle()
                } else if (trOutProgress != null && trOut != null) {
                    val fromCanvasBmp = renderSingleClipToCanvas(
                        context = context,
                        clip = clip,
                        playheadMs = playheadMs,
                        outW = outW,
                        outH = outH,
                        proxyEnabled = decodeProxyMode,
                        bypassGradeForClipId = bypassGradeForClipId,
                        fastPlaybackMode = fastPlaybackMode
                    ) ?: continue

                    val nextClip = trackClipsSorted.firstOrNull { it.startTimeMs >= clip.endTimeMs }
                    val toCanvasBmp = if (nextClip != null) {
                        renderSingleClipToCanvas(
                            context = context,
                            clip = nextClip,
                            playheadMs = nextClip.startTimeMs,
                            outW = outW,
                            outH = outH,
                            proxyEnabled = decodeProxyMode,
                            bypassGradeForClipId = bypassGradeForClipId,
                            fastPlaybackMode = fastPlaybackMode
                        )
                    } else null

                    val safeToBmp = toCanvasBmp ?: Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888).apply {
                        eraseColor(Color.rgb(12, 12, 14))
                    }
                    val blended = GpuPreviewCompositor.blendTransitionGpu(
                        fromBmp = fromCanvasBmp,
                        toBmp = safeToBmp,
                        transition = trOut,
                        progress = trOutProgress
                    ) ?: GLTransitionEngine.blendFrames(
                        fromBmp = fromCanvasBmp,
                        toBmp = safeToBmp,
                        transition = trOut,
                        progress = trOutProgress
                    )
                    canvas.drawBitmap(blended, 0f, 0f, null)
                    if (!GpuPreviewCompositor.ownsBitmap(blended)) blended.recycle()
                    fromCanvasBmp.recycle()
                    safeToBmp.recycle()
                } else {
                    drawClipOntoCanvas(
                        context = context,
                        canvas = canvas,
                        clip = clip,
                        playheadMs = playheadMs,
                        outW = outW,
                        outH = outH,
                        proxyEnabled = decodeProxyMode,
                        bypassGradeForClipId = bypassGradeForClipId,
                        fastPlaybackMode = fastPlaybackMode
                    )
                }
            }
        }
    }

    private fun evaluateEffectsAndTransform(clip: TimelineClip, playheadMs: Long): ClipTransform {
        val clipLocalTimelineMs = (playheadMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
        var evaluatedTransform = TransformMath.evaluateAt(clip, playheadMs)
        var zoomDriftAmt = 0f
        for (effect in clip.effects) {
            if (effect.enabled && effect.type == EffectType.ZOOM_DRIFT &&
                clipLocalTimelineMs in effect.rangeStartMs..effect.rangeEndMs
            ) {
                zoomDriftAmt = maxOf(zoomDriftAmt, TransformMath.evaluateEffectIntensity(effect, clipLocalTimelineMs))
            }
        }
        if (zoomDriftAmt > 0f) {
            evaluatedTransform = evaluatedTransform.copy(
                scale = (evaluatedTransform.scale * (1f + zoomDriftAmt * 0.35f)).coerceIn(0.15f, 4.5f)
            )
        }
        return evaluatedTransform
    }

    private fun renderSingleClipToCanvas(
        context: Context,
        clip: TimelineClip,
        playheadMs: Long,
        outW: Int,
        outH: Int,
        proxyEnabled: Boolean,
        bypassGradeForClipId: String?,
        fastPlaybackMode: Boolean
    ): Bitmap? {
        val temp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val c = Canvas(temp)
        val drew = drawClipOntoCanvas(context, c, clip, playheadMs, outW, outH, proxyEnabled, bypassGradeForClipId, fastPlaybackMode)
        return if (drew) temp else {
            temp.recycle()
            null
        }
    }

    data class VisibleScissorBounds(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int
    ) {
        val width: Int get() = right - left
        val height: Int get() = bottom - top
    }

    /**
     * Computes conservative visible bounding rectangle in clip bitmap pixels inside the project viewport
     * [0..canvasW, 0..canvasH], or null if the transformed clip falls completely outside the viewport.
     */
    internal fun computeVisibleScissorBounds(
        bmpW: Int,
        bmpH: Int,
        transform: ClipTransform,
        canvasW: Int,
        canvasH: Int,
        padPx: Int = 12
    ): VisibleScissorBounds? {
        if (bmpW <= 0 || bmpH <= 0 || canvasW <= 0 || canvasH <= 0) return null
        val fitScale = minOf(canvasW.toFloat() / bmpW, canvasH.toFloat() / bmpH)
        val totalScale = (fitScale * transform.scale).coerceAtLeast(0.001f)
        val cx = canvasW * (0.5f + transform.offsetX)
        val cy = canvasH * (0.5f + transform.offsetY)
        val rad = Math.toRadians(transform.rotationDeg.toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()

        // Quick rotated AABB check against viewport [0..canvasW, 0..canvasH]
        val hw = (bmpW * totalScale) * 0.5f
        val hh = (bmpH * totalScale) * 0.5f
        val aabbHalfW = hw * abs(cosA) + hh * abs(sinA)
        val aabbHalfH = hw * abs(sinA) + hh * abs(cosA)
        if (cx + aabbHalfW < 0f || cx - aabbHalfW > canvasW || cy + aabbHalfH < 0f || cy - aabbHalfH > canvasH) {
            return null
        }

        // Map the 4 viewport corners back into local bitmap pixel space (with inverse rotation & scale)
        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        val cornersX = floatArrayOf(0f, canvasW.toFloat(), 0f, canvasW.toFloat())
        val cornersY = floatArrayOf(0f, 0f, canvasH.toFloat(), canvasH.toFloat())
        for (i in 0..3) {
            val dx = cornersX[i] - cx
            val dy = cornersY[i] - cy
            val rx = dx * cosA + dy * sinA
            val ry = -dx * sinA + dy * cosA
            val bx = rx / totalScale + bmpW * 0.5f
            val by = ry / totalScale + bmpH * 0.5f
            if (bx < minX) minX = bx
            if (bx > maxX) maxX = bx
            if (by < minY) minY = by
            if (by > maxY) maxY = by
        }
        val left = (minX.toInt() - padPx).coerceIn(0, bmpW - 1)
        val top = (minY.toInt() - padPx).coerceIn(0, bmpH - 1)
        val right = (maxX.toInt() + padPx + 1).coerceIn(left + 1, bmpW)
        val bottom = (maxY.toInt() + padPx + 1).coerceIn(top + 1, bmpH)
        return VisibleScissorBounds(left, top, right, bottom)
    }

    internal fun computeVisibleBitmapScissorRect(
        bmpW: Int,
        bmpH: Int,
        transform: ClipTransform,
        canvasW: Int,
        canvasH: Int,
        padPx: Int = 12
    ): Rect? {
        val bounds = computeVisibleScissorBounds(bmpW, bmpH, transform, canvasW, canvasH, padPx) ?: return null
        return Rect(bounds.left, bounds.top, bounds.right, bounds.bottom)
    }

    private fun drawClipOntoCanvas(
        context: Context,
        canvas: Canvas,
        clip: TimelineClip,
        playheadMs: Long,
        outW: Int,
        outH: Int,
        proxyEnabled: Boolean,
        bypassGradeForClipId: String?,
        fastPlaybackMode: Boolean
    ): Boolean {
        val clipLocalTimelineMs = (playheadMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
        val sourceLocalMs = TimelineEngine.computeSourceFrameMs(clip, playheadMs)
        val evaluatedTransform = evaluateEffectsAndTransform(clip, playheadMs)
        if (evaluatedTransform.opacity <= 0.01f) return false

        val srcBmp = loadClipFrameCached(clip, sourceLocalMs, clipLocalTimelineMs, outW, outH, proxyEnabled, context) ?: return false
        val scissorRect = computeVisibleBitmapScissorRect(
            bmpW = srcBmp.width,
            bmpH = srcBmp.height,
            transform = evaluatedTransform,
            canvasW = outW,
            canvasH = outH
        ) ?: return false

        var workingBmp: Bitmap = srcBmp
        var allocatedEffectBmp: Bitmap? = null

        val activeVisualFx = clip.effects.filter {
            it.enabled && !it.type.isAudioEffect &&
                it.type != EffectType.ZOOM_DRIFT &&
                clipLocalTimelineMs in it.rangeStartMs..it.rangeEndMs
        }
        val activeMasks = clip.masks.filter {
            it.enabled && clipLocalTimelineMs in it.rangeStartMs..it.rangeEndMs
        }
        val aiMatteProvider: ((Bitmap) -> FloatArray)? = if (activeMasks.any { it.type == MaskType.MAGIC_AI }) {
            { bmp -> OnnxSpeechAndMaskEngine.computeMagicSubjectMatte(context, bmp) }
        } else null

        val applyGrade = clip.id != bypassGradeForClipId && !clip.colorGrade.isNeutral

        val isolateMatte = if (activeMasks.any { it.scope == MaskScope.ISOLATE_EFFECTS }) {
            ShapeAndMaskEngine.buildCombinedAlphaMask(
                src = srcBmp,
                masks = activeMasks,
                localMs = clipLocalTimelineMs,
                desiredScope = MaskScope.ISOLATE_EFFECTS,
                aiSubjectMatteProvider = aiMatteProvider
            )
        } else null

        val cutoutMatte = if (activeMasks.any { it.scope == MaskScope.ALPHA_CUTOUT }) {
            ShapeAndMaskEngine.buildCombinedAlphaMask(
                src = srcBmp,
                masks = activeMasks,
                localMs = clipLocalTimelineMs,
                desiredScope = MaskScope.ALPHA_CUTOUT,
                aiSubjectMatteProvider = aiMatteProvider
            )
        } else null

        val gpuFxPasses = activeVisualFx.mapNotNull { fx ->
            val (p1, p2, p3) = TransformMath.evaluateEffectParams(fx, clipLocalTimelineMs)
            if (fx.type != EffectType.CHROMA_KEY && p1 <= 0.005f) null
            else GpuPreviewCompositor.GpuFxPass(fx.type, p1, p2, p3, clip.chromaKeyColorHex, clipLocalTimelineMs)
        }

        val needsGpuShading = gpuFxPasses.isNotEmpty() || (applyGrade && !fastPlaybackMode) || isolateMatte != null || cutoutMatte != null
        var fastColorFilter: ColorMatrixColorFilter? = null

        val gpuResult = if (needsGpuShading && GpuPreviewCompositor.isAvailable()) {
            GpuPreviewCompositor.shadeClipBitmap(
                srcBmp = srcBmp,
                colorGrade = if (applyGrade) clip.colorGrade else null,
                fxPasses = gpuFxPasses,
                chromaKeyHex = clip.chromaKeyColorHex,
                isolateMatte = isolateMatte,
                cutoutMatte = cutoutMatte,
                scissorRect = scissorRect
            )
        } else null

        if (gpuResult != null) {
            workingBmp = gpuResult
        } else {
            // Software CPU fallback for headless/JVM environments or lightweight matrix playback
            for (fx in activeVisualFx) {
                val (p1, p2, p3) = TransformMath.evaluateEffectParams(fx, clipLocalTimelineMs)
                if (fx.type != EffectType.CHROMA_KEY && p1 <= 0.005f) continue
                val processed = ShapeAndMaskEngine.applyVisualEffect(
                    src = workingBmp,
                    type = fx.type,
                    p1 = p1,
                    p2 = p2,
                    p3 = p3,
                    keyColorHex = clip.chromaKeyColorHex,
                    localMs = clipLocalTimelineMs
                )
                if (processed !== workingBmp) {
                    allocatedEffectBmp?.takeIf { it !== srcBmp }?.recycle()
                    allocatedEffectBmp = processed
                    workingBmp = processed
                }
            }

            if (applyGrade) {
                if (fastPlaybackMode) {
                    fastColorFilter = ColorMatrixColorFilter(ColorMath.buildColorMatrix(clip.colorGrade))
                } else {
                    val graded = ColorMath.applyPrecisionGrade(workingBmp, clip.colorGrade)
                    if (graded !== workingBmp) {
                        allocatedEffectBmp?.takeIf { it !== srcBmp }?.recycle()
                        allocatedEffectBmp = graded
                        workingBmp = graded
                    }
                }
            }

            if (isolateMatte != null && workingBmp !== srcBmp) {
                val blended = ShapeAndMaskEngine.blendWithEffectMatte(srcBmp, workingBmp, isolateMatte)
                allocatedEffectBmp?.takeIf { it !== srcBmp }?.recycle()
                allocatedEffectBmp = blended
                workingBmp = blended
            }

            if (cutoutMatte != null) {
                val masked = ShapeAndMaskEngine.applyAlphaMatte(workingBmp, cutoutMatte)
                allocatedEffectBmp?.takeIf { it !== srcBmp }?.recycle()
                allocatedEffectBmp = masked
                workingBmp = masked
            }
        }

        drawTransformedClip(
            canvas = canvas,
            bmp = workingBmp,
            transform = evaluatedTransform,
            canvasW = outW,
            canvasH = outH,
            colorFilter = fastColorFilter,
            playheadMs = playheadMs
        )
        allocatedEffectBmp?.takeIf { it !== srcBmp && !GpuPreviewCompositor.ownsBitmap(it) }?.recycle()
        return true
    }

    private fun applyCinemaDof(src: Bitmap, intensity: Float): Bitmap {
        val blurred = applyFastBlur(src, intensity * 0.78f)
        val out = blurred.copy(Bitmap.Config.ARGB_8888, true)
        blurred.recycle()
        val canvas = Canvas(out)
        val focusRadius = minOf(src.width, src.height) * (0.42f - intensity * 0.16f).coerceIn(0.18f, 0.45f)
        val path = android.graphics.Path().apply {
            addCircle(src.width / 2f, src.height / 2f, focusRadius, android.graphics.Path.Direction.CW)
        }
        canvas.withSave {
            clipPath(path)
            drawBitmap(src, 0f, 0f, null)
        }
        return out
    }

    private fun applyFastBlur(src: Bitmap, intensity: Float): Bitmap {
        val factor = (1f - intensity.coerceIn(0f, 1f) * 0.85f).coerceIn(0.10f, 1f)
        val dw = (src.width * factor).toInt().coerceAtLeast(8)
        val dh = (src.height * factor).toInt().coerceAtLeast(8)
        val small = Bitmap.createScaledBitmap(src, dw, dh, true)
        val blurred = Bitmap.createScaledBitmap(small, src.width, src.height, true)
        small.recycle()
        return blurred
    }

    private fun drawTransformedClip(
        canvas: Canvas,
        bmp: Bitmap,
        transform: ClipTransform,
        canvasW: Int,
        canvasH: Int,
        colorFilter: ColorMatrixColorFilter?,
        chromaticAmt: Float = 0f,
        vignetteAmt: Float = 0f,
        glowAmt: Float = 0f,
        grainAmt: Float = 0f,
        playheadMs: Long = 0L
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = (transform.opacity.coerceIn(0f, 1f) * 255).toInt()
            this.colorFilter = colorFilter
        }
        val fitScale = minOf(canvasW.toFloat() / bmp.width, canvasH.toFloat() / bmp.height)
        val cx = canvasW * (0.5f + transform.offsetX)
        val cy = canvasH * (0.5f + transform.offsetY)

        canvas.withClip(0f, 0f, canvasW.toFloat(), canvasH.toFloat()) {
            translate(cx, cy)
            rotate(transform.rotationDeg)
            scale(fitScale * transform.scale, fitScale * transform.scale)
            if (chromaticAmt > 0.05f) {
                val shift = (bmp.width * 0.025f * chromaticAmt)
                val ghostPaint = Paint(paint).apply {
                    alpha = (paint.alpha * 0.35f).toInt()
                }
                drawBitmap(bmp, -bmp.width / 2f - shift, -bmp.height / 2f, ghostPaint)
                drawBitmap(bmp, -bmp.width / 2f + shift, -bmp.height / 2f, ghostPaint)
            }
            drawBitmap(bmp, -bmp.width / 2f, -bmp.height / 2f, paint)
            if (glowAmt > 0.05f) {
                val gPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        0f, 0f, maxOf(bmp.width, bmp.height) * 0.55f,
                        intArrayOf(Color.argb((glowAmt * 70).toInt().coerceIn(0, 90), 255, 224, 178), Color.TRANSPARENT),
                        floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
                    )
                }
                drawRect(-bmp.width / 2f, -bmp.height / 2f, bmp.width / 2f, bmp.height / 2f, gPaint)
            }
            if (grainAmt > 0.05f) {
                val rng = Random((playheadMs / 33L) * 7919L + bmp.width)
                val dotPaint = Paint().apply {
                    strokeWidth = 1.6f
                }
                val dotCount = (110 * grainAmt).toInt().coerceIn(12, 160)
                val hw = bmp.width / 2f
                val hh = bmp.height / 2f
                for (i in 0 until dotCount) {
                    val gx = (rng.nextFloat() * 2f - 1f) * hw
                    val gy = (rng.nextFloat() * 2f - 1f) * hh
                    val bright = rng.nextBoolean()
                    dotPaint.color = Color.argb(
                        (grainAmt * 65).toInt().coerceIn(8, 85),
                        if (bright) 245 else 15,
                        if (bright) 240 else 15,
                        if (bright) 232 else 18
                    )
                    drawPoint(gx, gy, dotPaint)
                }
            }
            if (vignetteAmt > 0.05f) {
                val radius = maxOf(bmp.width, bmp.height) * 0.65f
                val vigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        0f,
                        0f,
                        radius,
                        intArrayOf(Color.TRANSPARENT, Color.argb((vignetteAmt * 210).toInt().coerceIn(0, 230), 0, 0, 0)),
                        floatArrayOf(0.45f, 1.0f),
                        Shader.TileMode.CLAMP
                    )
                }
                drawRect(-bmp.width / 2f, -bmp.height / 2f, bmp.width / 2f, bmp.height / 2f, vigPaint)
            }
        }
    }

    private fun loadClipFrameCached(
        clip: TimelineClip,
        localMs: Long,
        clipLocalTimelineMs: Long,
        reqW: Int,
        reqH: Int,
        proxyMode: Boolean,
        ctx: Context
    ): Bitmap? {
        if (clip.type == MediaType.TEXT || clip.type == MediaType.CAPTION) {
            val activeWIdx = SrtParserAndFontEngine.activeWordIndex(clip, clipLocalTimelineMs)
            val key = "text#${clip.id}#${clip.textStylePreset}#${clip.textScale}#${clip.textAlign}#${clip.fontName}#${clip.textContent}#${clip.textColorHex}#${clip.textBgColorHex}#${clip.textOutlineColorHex}#${clip.textHighlightColorHex}#${clip.textIsBold}#${clip.textIsItalic}#$activeWIdx#${reqW}x$reqH"
            return frameCache.get(key) ?: SrtParserAndFontEngine.renderYouTubeCaptionBitmap(
                clip = clip,
                localMs = clipLocalTimelineMs,
                w = reqW,
                h = reqH
            ).also { frameCache.put(key, it) }
        }
        if (clip.type == MediaType.SHAPE && clip.shapeSpec != null) {
            val evalSpec = ShapeAndMaskEngine.evaluateShapeAt(clip.shapeSpec, clipLocalTimelineMs)
            val key = "shape#${clip.id}#${evalSpec.type}#${evalSpec.cornerRadiusDp}#${evalSpec.sides}#${evalSpec.innerRadiusRatio}#${evalSpec.strokeWidthDp}#${evalSpec.fillColorHex}#${evalSpec.strokeColorHex}#${evalSpec.fillAlpha}#${evalSpec.widthFraction}#${evalSpec.heightFraction}#${reqW}x$reqH"
            return frameCache.get(key) ?: ShapeAndMaskEngine.renderShapeBitmap(
                rawSpec = evalSpec,
                localMs = clipLocalTimelineMs,
                w = reqW,
                h = reqH
            ).also { frameCache.put(key, it) }
        }
        if (clip.type == MediaType.SHAPE && clip.uriString.isBlank()) {
            val key = "gfx#${clip.id}#${clip.name}#${reqW}x$reqH"
            return frameCache.get(key) ?: renderGraphicStickerBitmap(clip.name, reqW, reqH)
                .also { frameCache.put(key, it) }
        }

        val proxyVideoPath = if (proxyMode && !clip.proxyUriString.isNullOrBlank()) {
            val pp = Uri.parse(clip.proxyUriString).path
            if (!pp.isNullOrBlank() && pp.endsWith(".mp4", ignoreCase = true) && File(pp).exists()) pp else null
        } else null
        val path = proxyVideoPath ?: Uri.parse(clip.uriString).path ?: return null
        if (!File(path).exists()) return null

        val bucketStepMs = when {
            clip.type == MediaType.IMAGE || clip.type == MediaType.SHAPE -> 0L
            proxyMode -> 50L
            else -> 33L
        }
        val clampedSourceMs = localMs.coerceIn(clip.trimStartMs, clip.sourceDurationMs.coerceAtLeast(clip.trimStartMs))
        val bucketMs = if (bucketStepMs == 0L) 0L else (clampedSourceMs / bucketStepMs) * bucketStepMs
        val cacheKey = "$path#$bucketMs#$proxyMode#${reqW}x$reqH"
        frameCache.get(cacheKey)?.let { return it }

        val bmp = when (clip.type) {
            MediaType.IMAGE, MediaType.SHAPE -> decodeScaledBitmap(path, reqW, reqH)
            MediaType.VIDEO -> {
                val timeUs = bucketMs * 1000L

                // Use ExactFrameGrabber for precise frame extraction (decodes exact frames, not keyframes)
                val grabber = getExactFrameGrabber(ctx)
                val cancelledCallback = { false }
                var exactBmp = grabber.grab(path, timeUs, reqW.coerceAtLeast(64), reqH.coerceAtLeast(64), cancelledCallback)

                // The ImageReader fallback can abort in native code on affected Android 14 devices.
                if (exactBmp == null) {
                    exactBmp = runCatching {
                        val retriever = getRetriever(path) ?: return@runCatching null
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                            retriever.getScaledFrameAtTime(
                                timeUs, MediaMetadataRetriever.OPTION_CLOSEST,
                                reqW.coerceAtLeast(64), reqH.coerceAtLeast(64)
                            )
                        } else {
                            retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                        }
                    }.getOrNull()
                }

                exactBmp
            }
            else -> null
        }

        if (bmp != null) {
            frameCache.put(cacheKey, bmp)
        }
        return bmp
    }

    /**
     * Releases the ExactFrameGrabber (e.g., when proxies are being generated or app goes to background).
     */
    fun releaseExactFrameGrabber() {
        synchronized(this) {
            exactFrameGrabber?.release()
            exactFrameGrabber = null
        }
    }

    /**
     * Pre-warms upcoming video frame buckets ahead of the playhead on background priority
     * so continuous playback hits warm LruCache entries without dropping frames or starving audio.
     */
    suspend fun prefetchUpcomingFrames(
        context: Context,
        project: GradenProject,
        playheadMs: Long,
        previewRatio: PreviewQualityRatio = PreviewQualityRatio.RATIO_1_2,
        proxyRatio: PreviewQualityRatio = PreviewQualityRatio.RATIO_1_4
    ) = withContext(videoRenderDispatcher) {
        val activeRatio = if (project.proxyEnabled) proxyRatio else previewRatio
        val targetLongEdge = (activeRatio.maxLongEdgePx * 0.78f).toInt().coerceIn(200, 960)
        val aspect = project.width.coerceAtLeast(1).toFloat() / project.height.coerceAtLeast(1).toFloat()
        val (outW, outH) = if (aspect >= 1f) {
            targetLongEdge to (targetLongEdge / aspect).toInt().coerceAtLeast(120)
        } else {
            (targetLongEdge * aspect).toInt().coerceAtLeast(120) to targetLongEdge
        }
        val bucketStepMs = if (project.proxyEnabled) 66L else 33L
        val lookaheadOffsets = listOf(bucketStepMs, bucketStepMs * 2L, bucketStepMs * 3L)

        for (offset in lookaheadOffsets) {
            val futureMs = playheadMs + offset
            project.clips
                .filter { it.type == MediaType.VIDEO && futureMs >= it.startTimeMs && futureMs < it.endTimeMs }
                .forEach { clip ->
                    val localMs = TimelineEngine.computeSourceFrameMs(clip, futureMs)
                    val clipLocalMs = (futureMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
                    loadClipFrameCached(clip, localMs, clipLocalMs, outW, outH, project.proxyEnabled, context)
                }
        }
    }

    private fun renderTextOverlayBitmap(
        text: String,
        colorHex: Long,
        isCaption: Boolean,
        w: Int,
        h: Int
    ): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorHex.toInt()
            textSize = if (isCaption) h * 0.085f else h * 0.12f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
            setShadowLayer(6f, 0f, 2f, Color.argb(180, 0, 0, 0))
        }
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(if (isCaption) 175 else 120, 12, 12, 16)
        }
        val textW = paint.measureText(text)
        val baseY = if (isCaption) h * 0.84f else h * 0.5f
        val rect = RectF(
            w / 2f - textW / 2f - 20f,
            baseY - paint.textSize * 0.88f,
            w / 2f + textW / 2f + 20f,
            baseY + paint.textSize * 0.36f
        )
        canvas.drawRoundRect(rect, 12f, 12f, bgPaint)
        canvas.drawText(text, w / 2f, baseY, paint)
        return bmp
    }

    private fun renderGraphicStickerBitmap(label: String, w: Int, h: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val boxW = w * 0.42f
        val boxH = h * 0.24f
        val left = (w - boxW) / 2f
        val top = (h - boxH) / 2f
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                left, top, left + boxW, top + boxH,
                intArrayOf(Color.rgb(255, 145, 0), Color.rgb(234, 88, 12)),
                null, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(RectF(left, top, left + boxW, top + boxH), 18f, 18f, bg)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = boxH * 0.42f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        canvas.drawText(label.ifBlank { "GRAPHIC" }, w / 2f, top + boxH * 0.65f, textPaint)
        return bmp
    }

    suspend fun ensureStarterProject(context: Context): GradenProject? = withContext(Dispatchers.IO) {
        val dir = mediaDir(context)
        val starterMarker = File(context.filesDir, ".starter_initialized")
        val settings = loadSettings(context)
        val existing = loadAllProjects(context)

        val starterAudioFile = File(dir, "starter_ambient_hq.wav")
        if (existing.isNotEmpty()) {
            if (!starterMarker.exists()) runCatching { starterMarker.writeText("1") }
            if (!settings.hasInitializedStarter) {
                saveSettings(context, settings.copy(hasInitializedStarter = true))
            }
            if (!starterAudioFile.exists() || starterAudioFile.length() < 10_000L) {
                generateStarterAmbientWav(starterAudioFile, durationMs = 5000L)
            }
            val starterAudioUri = Uri.fromFile(starterAudioFile).toString()
            val starterWavePeaks = AudioWaveformExtractor.extractPeaks(starterAudioUri, 5000L)
            val first = existing.first()
            val fixedClips = first.clips.map { c ->
                val repairedUri = if (c.id == "clip_a1_linked" && (c.uriString.endsWith(".mp4") || c.uriString.endsWith("starter_ambient.wav"))) {
                    starterAudioUri
                } else c.uriString
                val peaks = if (c.type == MediaType.AUDIO && c.waveformPeaks.isEmpty()) {
                    if (repairedUri == starterAudioUri) starterWavePeaks
                    else AudioWaveformExtractor.extractPeaks(repairedUri, c.sourceDurationMs)
                } else c.waveformPeaks
                c.copy(uriString = repairedUri, waveformPeaks = peaks)
            }
            val fixedName = if (first.name == "Graden Studio 8L") "Cut Waiver Studio" else first.name
            val repaired = if (fixedClips != first.clips || fixedName != first.name) {
                first.copy(name = fixedName, clips = fixedClips).also { saveProject(context, it) }
            } else first
            return@withContext repaired
        }

        // Respect explicit user deletion of all projects once starter initialization has occurred
        if (starterMarker.exists() || settings.hasInitializedStarter) {
            return@withContext null
        }

        if (!starterAudioFile.exists() || starterAudioFile.length() < 10_000L) {
            generateStarterAmbientWav(starterAudioFile, durationMs = 5000L)
        }
        val starterAudioUri = Uri.fromFile(starterAudioFile).toString()
        val starterWavePeaks = AudioWaveformExtractor.extractPeaks(starterAudioUri, 5000L)
        runCatching { starterMarker.writeText("1") }
        saveSettings(context, settings.copy(hasInitializedStarter = true))

        val clip1File = File(dir, "34883118.mp4")
        val clip2File = File(dir, "39361508.mp4")
        val clip3File = File(dir, "13534138.mp4")

        val asset1 = createStarterClipAsset(context, clip1File, "34883118.mp4", StarterLook.OCEAN_AERIAL, 5000L, hasAudio = true)
        val asset2 = createStarterClipAsset(context, clip2File, "39361508.mp4", StarterLook.NEON_STREET, 4000L, hasAudio = false)
        val asset3 = createStarterClipAsset(context, clip3File, "13534138.mp4", StarterLook.AMBER_STUDIO, 3500L, hasAudio = false)
        val audioAsset = MediaAsset(
            id = "asset_starter_audio",
            name = "Studio Pulse.wav",
            uriString = starterAudioUri,
            type = MediaType.AUDIO,
            durationMs = 5000L,
            hasAudio = true,
            waveformPeaks = starterWavePeaks
        )

        val tracks = listOf(
            TimelineTrack(id = "V3", label = "V3", category = TrackCategory.VIDEO, isAudio = false),
            TimelineTrack(id = "V2", label = "V2", category = TrackCategory.VIDEO, isAudio = false),
            TimelineTrack(id = "V1", label = "V1", category = TrackCategory.VIDEO, isAudio = false),
            TimelineTrack(id = "A1", label = "A1", category = TrackCategory.AUDIO, isAudio = true)
        )

        val starterLinkGroup = "link_starter_v1"
        val clipV1 = TimelineClip(
            id = "clip_v1_base",
            assetId = asset1.id,
            name = asset1.name,
            uriString = asset1.uriString,
            proxyUriString = asset1.proxyPath,
            type = asset1.type,
            trackId = "V1",
            startTimeMs = 0L,
            durationMs = asset1.durationMs,
            sourceDurationMs = asset1.durationMs,
            sourceWidth = asset1.width,
            sourceHeight = asset1.height,
            linkedGroupId = starterLinkGroup,
            thumbnailPaths = listOfNotNull(asset1.thumbnailPath),
            waveformPeaks = starterWavePeaks
        )
        val clipA1 = TimelineClip(
            id = "clip_a1_linked",
            assetId = audioAsset.id,
            name = "34883118 (Audio)",
            uriString = starterAudioUri,
            type = MediaType.AUDIO,
            trackId = "A1",
            startTimeMs = 0L,
            durationMs = asset1.durationMs,
            sourceDurationMs = asset1.durationMs,
            linkedGroupId = starterLinkGroup,
            waveformPeaks = starterWavePeaks
        )
        val clipV2 = TimelineClip(
            id = "clip_v2_pip",
            assetId = asset2.id,
            name = asset2.name,
            uriString = asset2.uriString,
            proxyUriString = asset2.proxyPath,
            type = asset2.type,
            trackId = "V2",
            startTimeMs = 1000L,
            durationMs = asset2.durationMs,
            sourceDurationMs = asset2.durationMs,
            sourceWidth = asset2.width,
            sourceHeight = asset2.height,
            transform = ClipTransform(offsetX = 0.22f, offsetY = 0.14f, scale = 0.42f, rotationDeg = -4f),
            colorGrade = ColorGrade(
                lift = WheelGrade(hueX = -0.18f, hueY = 0.12f, luma = -0.05f),
                gamma = WheelGrade(hueX = 0.24f, hueY = -0.08f, luma = 0.04f),
                saturation = 62f,
                contrast = 1.18f
            ),
            thumbnailPaths = listOfNotNull(asset2.thumbnailPath)
        )
        val clipV3 = TimelineClip(
            id = "clip_v3_pip",
            assetId = asset3.id,
            name = asset3.name,
            uriString = asset3.uriString,
            proxyUriString = asset3.proxyPath,
            type = asset3.type,
            trackId = "V3",
            startTimeMs = 2000L,
            durationMs = asset3.durationMs,
            sourceDurationMs = asset3.durationMs,
            sourceWidth = asset3.width,
            sourceHeight = asset3.height,
            transform = ClipTransform(offsetX = -0.20f, offsetY = -0.06f, scale = 0.46f, rotationDeg = 5f),
            colorGrade = ColorGrade(
                temp = 85f,
                saturation = 58f,
                contrast = 1.12f
            ),
            thumbnailPaths = listOfNotNull(asset3.thumbnailPath)
        )

        val project = GradenProject(
            id = "graden_starter_1",
            name = "Cut Waiver Studio",
            fps = 30,
            width = 1920,
            height = 1080,
            aspectLabel = "16:9",
            isHdr = false,
            proxyEnabled = true,
            tracks = tracks,
            clips = listOf(clipV1, clipA1, clipV2, clipV3),
            assets = listOf(asset1, asset2, asset3, audioAsset)
        )

        val updatedClips = project.clips.map { clip ->
            val thumbs = extractClipFilmstrip(context, clip, 4)
            clip.copy(thumbnailPaths = thumbs.ifEmpty { clip.thumbnailPaths })
        }
        val finalized = project.copy(clips = updatedClips)
        saveProject(context, finalized)
        finalized
    }

    private fun generateStarterAmbientWav(outFile: File, durationMs: Long) {
        val sampleRate = 44100
        val channels = 2
        val totalFrames = ((durationMs / 1000.0) * sampleRate).toInt().coerceAtLeast(4410)
        val bytesPerFrame = channels * 2
        val dataSize = totalFrames * bytesPerFrame
        runCatching {
            FileOutputStream(outFile).use { fos ->
                fun writeIntLE(v: Int) {
                    fos.write(v and 0xFF)
                    fos.write((v shr 8) and 0xFF)
                    fos.write((v shr 16) and 0xFF)
                    fos.write((v shr 24) and 0xFF)
                }
                fun writeShortLE(v: Int) {
                    fos.write(v and 0xFF)
                    fos.write((v shr 8) and 0xFF)
                }
                // RIFF/WAVE PCM 16-bit Stereo 44.1kHz header
                fos.write("RIFF".toByteArray())
                writeIntLE(36 + dataSize)
                fos.write("WAVE".toByteArray())
                fos.write("fmt ".toByteArray())
                writeIntLE(16)
                writeShortLE(1) // PCM
                writeShortLE(channels)
                writeIntLE(sampleRate)
                writeIntLE(sampleRate * bytesPerFrame)
                writeShortLE(bytesPerFrame)
                writeShortLE(16)
                fos.write("data".toByteArray())
                writeIntLE(dataSize)

                val totalSec = durationMs / 1000.0
                val buf = ByteArray(dataSize)
                for (i in 0 until totalFrames) {
                    val t = i.toDouble() / sampleRate
                    val fadeIn = if (t < 0.28) 0.5 * (1.0 - cos(Math.PI * t / 0.28)) else 1.0
                    val fadeOut = if (t > totalSec - 0.45) {
                        val rem = ((totalSec - t) / 0.45).coerceIn(0.0, 1.0)
                        0.5 * (1.0 - cos(Math.PI * rem))
                    } else 1.0
                    val env = fadeIn * fadeOut

                    // Warm lush stereo chord (C3 + G3 + C4 + E4 + B4) with gentle stereo shimmer
                    val swell = 0.78 + 0.22 * sin(2.0 * Math.PI * 0.4 * t)
                    val baseL = 0.28 * sin(2.0 * Math.PI * 130.81 * t) +
                        0.24 * sin(2.0 * Math.PI * 196.00 * t) +
                        0.22 * sin(2.0 * Math.PI * 261.63 * t) +
                        0.16 * sin(2.0 * Math.PI * 329.63 * t) +
                        0.10 * sin(2.0 * Math.PI * 493.88 * t)
                    val baseR = 0.28 * sin(2.0 * Math.PI * 130.81 * t + 0.04) +
                        0.24 * sin(2.0 * Math.PI * 196.00 * t - 0.03) +
                        0.22 * sin(2.0 * Math.PI * 261.90 * t) +
                        0.16 * sin(2.0 * Math.PI * 330.10 * t) +
                        0.10 * sin(2.0 * Math.PI * 494.40 * t)

                    val sL = (baseL * swell * env * 13500.0).toInt().coerceIn(-32767, 32767)
                    val sR = (baseR * swell * env * 13500.0).toInt().coerceIn(-32767, 32767)
                    val offset = i * 4
                    buf[offset] = (sL and 0xFF).toByte()
                    buf[offset + 1] = ((sL shr 8) and 0xFF).toByte()
                    buf[offset + 2] = (sR and 0xFF).toByte()
                    buf[offset + 3] = ((sR shr 8) and 0xFF).toByte()
                }
                fos.write(buf)
            }
        }
    }

    private enum class StarterLook { OCEAN_AERIAL, NEON_STREET, AMBER_STUDIO }

    private fun createStarterClipAsset(
        context: Context,
        targetMp4: File,
        name: String,
        look: StarterLook,
        durationMs: Long,
        hasAudio: Boolean = false
    ): MediaAsset {
        val assetId = UUID.randomUUID().toString()
        val thumbFile = File(thumbsDir(context), "${assetId}_0.jpg")
        val proxyFile = File(proxyDir(context), "${assetId}_proxy.jpg")
        val encodedOk = if (!targetMp4.exists() || targetMp4.length() < 1024L) {
            targetMp4.delete()
            encodeProceduralMp4(targetMp4, look, durationMs)
        } else true

        val coverBmp = drawStarterFrame(480, 270, look, 0.35f)
        saveScaledJpeg(coverBmp, thumbFile, 160)
        saveScaledJpeg(coverBmp, proxyFile, 420)
        coverBmp.recycle()

        if (encodedOk && targetMp4.exists() && targetMp4.length() > 1024L) {
            return MediaAsset(
                id = assetId,
                name = name,
                uriString = Uri.fromFile(targetMp4).toString(),
                type = MediaType.VIDEO,
                durationMs = durationMs,
                width = 480,
                height = 270,
                hasAudio = hasAudio,
                thumbnailPath = thumbFile.absolutePath,
                proxyPath = proxyFile.absolutePath
            )
        }

        val pngFile = File(mediaDir(context), "${name.substringBeforeLast('.')}.png")
        val fullBmp = drawStarterFrame(960, 540, look, 0.35f)
        FileOutputStream(pngFile).use { fullBmp.compress(Bitmap.CompressFormat.PNG, 92, it) }
        fullBmp.recycle()

        return MediaAsset(
            id = assetId,
            name = pngFile.name,
            uriString = Uri.fromFile(pngFile).toString(),
            type = MediaType.IMAGE,
            durationMs = durationMs,
            width = 960,
            height = 540,
            hasAudio = false,
            thumbnailPath = thumbFile.absolutePath,
            proxyPath = proxyFile.absolutePath
        )
    }

    internal data class MuxerLifecycleState(
        val started: Boolean = false,
        val samplesWritten: Int = 0,
        val stopped: Boolean = false,
        val stopFailed: Boolean = false
    ) {
        fun shouldStopExplicitly(): Boolean = started && !stopped && !stopFailed && samplesWritten > 0
        fun shouldRelease(): Boolean = !started || stopped
    }

    internal fun argbToYuv420(
        argb: IntArray,
        width: Int,
        height: Int,
        stride: Int,
        sliceHeight: Int,
        semiPlanar: Boolean,
        outBuffer: ByteBuffer
    ): Int {
        val safeStride = stride.coerceAtLeast(width)
        val safeSlice = sliceHeight.coerceAtLeast(height)
        val yPlaneSize = safeStride * safeSlice
        val chromaRowStride = if (semiPlanar) safeStride else (safeStride / 2)
        val chromaHeight = safeSlice / 2
        val totalSize = (yPlaneSize + if (semiPlanar) safeStride * chromaHeight else chromaRowStride * chromaHeight * 2)
            .coerceAtMost(outBuffer.capacity())
        val yuv = ByteArray(totalSize)

        val uBase = yPlaneSize
        val vBase = yPlaneSize + (safeStride / 2) * chromaHeight

        for (y in 0 until height) {
            val rowOffset = y * width
            val yOutRow = y * safeStride
            for (x in 0 until width) {
                val px = argb[rowOffset + x]
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF

                val yVal = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255)
                if (yOutRow + x < totalSize) {
                    yuv[yOutRow + x] = yVal.toByte()
                }

                if ((y and 1) == 0 && (x and 1) == 0) {
                    val uVal = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    val vVal = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    if (semiPlanar) {
                        val uvIdx = uBase + (y shr 1) * safeStride + x
                        if (uvIdx + 1 < totalSize) {
                            yuv[uvIdx] = uVal.toByte()
                            yuv[uvIdx + 1] = vVal.toByte()
                        }
                    } else {
                        val cIdx = (y shr 1) * (safeStride / 2) + (x shr 1)
                        if (uBase + cIdx < totalSize) yuv[uBase + cIdx] = uVal.toByte()
                        if (vBase + cIdx < totalSize) yuv[vBase + cIdx] = vVal.toByte()
                    }
                }
            }
        }

        outBuffer.clear()
        outBuffer.put(yuv, 0, totalSize)
        return totalSize
    }

    private fun planeBufferToByteArray(buffer: ByteBuffer): ByteArray {
        val dup = buffer.duplicate()
        dup.rewind()
        val bytes = ByteArray(dup.remaining())
        dup.get(bytes)
        return bytes
    }

    /**
     * Converts BT.601 studio-range YUV_420_888 planes (planar I420 or semi-planar NV12/NV21)
     * directly into packed ARGB_8888 pixels with crop and direct target scaling.
     */
    internal fun yuv420PlanesToArgb(
        yData: ByteArray,
        uData: ByteArray,
        vData: ByteArray,
        srcWidth: Int,
        srcHeight: Int,
        yRowStride: Int,
        yPixelStride: Int,
        uRowStride: Int,
        vRowStride: Int,
        uvPixelStride: Int,
        outArgb: IntArray,
        targetWidth: Int = srcWidth,
        targetHeight: Int = srcHeight,
        cropLeft: Int = 0,
        cropTop: Int = 0,
        cropRight: Int = srcWidth,
        cropBottom: Int = srcHeight,
        vPixelStride: Int = uvPixelStride
    ): Boolean {
        if (srcWidth <= 0 || srcHeight <= 0 || targetWidth <= 0 || targetHeight <= 0) return false
        if (outArgb.size < targetWidth * targetHeight) return false

        val cL = cropLeft.coerceIn(0, srcWidth - 1)
        val cT = cropTop.coerceIn(0, srcHeight - 1)
        val cR = cropRight.coerceIn(cL + 1, srcWidth)
        val cB = cropBottom.coerceIn(cT + 1, srcHeight)
        val cropW = cR - cL
        val cropH = cB - cT

        val safeYStride = yRowStride.coerceAtLeast(srcWidth)
        val safeYPxStride = yPixelStride.coerceAtLeast(1)
        val safeUStride = uRowStride.coerceAtLeast(1)
        val safeVStride = vRowStride.coerceAtLeast(1)
        val safeUPxStride = uvPixelStride.coerceAtLeast(1)
        val safeVPxStride = vPixelStride.coerceAtLeast(1)

        val sameHeight = targetHeight == cropH
        val sameWidth = targetWidth == cropW
        val twoTargetW = 2L * targetWidth
        val twoTargetH = 2L * targetHeight

        for (dy in 0 until targetHeight) {
            val sy = if (sameHeight) {
                cT + dy
            } else {
                (cT + (((dy.toLong() * 2L + 1L) * cropH) / twoTargetH).toInt()).coerceIn(cT, cB - 1)
            }
            val yRowBase = sy * safeYStride
            val cy = sy shr 1
            val uRowBase = cy * safeUStride
            val vRowBase = cy * safeVStride
            val outRowBase = dy * targetWidth

            for (dx in 0 until targetWidth) {
                val sx = if (sameWidth) {
                    cL + dx
                } else {
                    (cL + (((dx.toLong() * 2L + 1L) * cropW) / twoTargetW).toInt()).coerceIn(cL, cR - 1)
                }
                val yIdx = yRowBase + sx * safeYPxStride
                val cx = sx shr 1
                val uIdx = uRowBase + cx * safeUPxStride
                val vIdx = vRowBase + cx * safeVPxStride

                val yVal = if (yIdx in yData.indices) (yData[yIdx].toInt() and 0xFF) else 16
                val uVal = if (uIdx in uData.indices) (uData[uIdx].toInt() and 0xFF) else 128
                val vVal = if (vIdx in vData.indices) (vData[vIdx].toInt() and 0xFF) else 128

                val yScaled = 298 * (yVal - 16)
                val d = uVal - 128
                val e = vVal - 128
                val r = ((yScaled + 409 * e + 128) shr 8).coerceIn(0, 255)
                val g = ((yScaled - 100 * d - 208 * e + 128) shr 8).coerceIn(0, 255)
                val b = ((yScaled + 516 * d + 128) shr 8).coerceIn(0, 255)

                outArgb[outRowBase + dx] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return true
    }

    private fun imageToArgbArray(
        image: android.media.Image,
        outArgb: IntArray,
        targetWidth: Int,
        targetHeight: Int
    ): Boolean {
        val w = image.width
        val h = image.height
        if (w <= 0 || h <= 0 || targetWidth <= 0 || targetHeight <= 0 || outArgb.size < targetWidth * targetHeight) {
            return false
        }
        val crop = runCatching { image.cropRect }.getOrNull()
        val cL = crop?.left?.coerceIn(0, w - 1) ?: 0
        val cT = crop?.top?.coerceIn(0, h - 1) ?: 0
        val cR = crop?.right?.takeIf { it > cL }?.coerceAtMost(w) ?: w
        val cB = crop?.bottom?.takeIf { it > cT }?.coerceAtMost(h) ?: h

        if (image.format == ImageFormat.YUV_420_888 && image.planes.size >= 3) {
            val yPlane = image.planes[0]
            val uPlane = image.planes[1]
            val vPlane = image.planes[2]
            return yuv420PlanesToArgb(
                yData = planeBufferToByteArray(yPlane.buffer),
                uData = planeBufferToByteArray(uPlane.buffer),
                vData = planeBufferToByteArray(vPlane.buffer),
                srcWidth = w,
                srcHeight = h,
                yRowStride = yPlane.rowStride,
                yPixelStride = yPlane.pixelStride.coerceAtLeast(1),
                uRowStride = uPlane.rowStride,
                vRowStride = vPlane.rowStride,
                uvPixelStride = uPlane.pixelStride.coerceAtLeast(1),
                outArgb = outArgb,
                targetWidth = targetWidth,
                targetHeight = targetHeight,
                cropLeft = cL,
                cropTop = cT,
                cropRight = cR,
                cropBottom = cB,
                vPixelStride = vPlane.pixelStride.coerceAtLeast(1)
            )
        }

        if (image.format == PixelFormat.RGBA_8888 && image.planes.isNotEmpty()) {
            val plane = image.planes[0]
            val pxStride = plane.pixelStride.coerceAtLeast(4)
            val rowStride = plane.rowStride
            val rgbaData = planeBufferToByteArray(plane.buffer)
            val cropW = (cR - cL).coerceAtLeast(1)
            val cropH = (cB - cT).coerceAtLeast(1)
            val twoTargetW = 2L * targetWidth
            val twoTargetH = 2L * targetHeight
            for (dy in 0 until targetHeight) {
                val sy = if (targetHeight == cropH) cT + dy else (cT + (((dy.toLong() * 2L + 1L) * cropH) / twoTargetH).toInt()).coerceIn(cT, cB - 1)
                val rowBase = sy * rowStride
                val outRow = dy * targetWidth
                for (dx in 0 until targetWidth) {
                    val sx = if (targetWidth == cropW) cL + dx else (cL + (((dx.toLong() * 2L + 1L) * cropW) / twoTargetW).toInt()).coerceIn(cL, cR - 1)
                    val idx = rowBase + sx * pxStride
                    if (idx + 3 < rgbaData.size) {
                        val r = rgbaData[idx].toInt() and 0xFF
                        val g = rgbaData[idx + 1].toInt() and 0xFF
                        val b = rgbaData[idx + 2].toInt() and 0xFF
                        val a = rgbaData[idx + 3].toInt() and 0xFF
                        outArgb[outRow + dx] = (a shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
            }
            return true
        }

        return false
    }

    private fun imageToScaledBitmap(
        image: android.media.Image,
        reqW: Int,
        reqH: Int,
        rotationDeg: Int = 0
    ): Bitmap? {
        val w = image.width
        val h = image.height
        if (w <= 0 || h <= 0) return null
        val crop = runCatching { image.cropRect }.getOrNull()
        val cropW = crop?.width()?.takeIf { it > 0 && it <= w } ?: w
        val cropH = crop?.height()?.takeIf { it > 0 && it <= h } ?: h
        val rotated90 = (rotationDeg % 180) != 0
        val effReqW = (if (rotated90) reqH else reqW).coerceAtLeast(16)
        val effReqH = (if (rotated90) reqW else reqH).coerceAtLeast(16)
        val (dstW, dstH) = if (cropW > effReqW * 1.35f || cropH > effReqH * 1.35f) {
            val scale = minOf(effReqW.toFloat() / cropW, effReqH.toFloat() / cropH)
            (cropW * scale).toInt().coerceAtLeast(1) to (cropH * scale).toInt().coerceAtLeast(1)
        } else {
            cropW to cropH
        }
        val argb = IntArray(dstW * dstH)
        if (!imageToArgbArray(image, argb, dstW, dstH)) return null
        // Create bitmap with additional safety checks
        val base = runCatching {
            Bitmap.createBitmap(argb, dstW, dstH, Bitmap.Config.ARGB_8888)
        }.getOrNull() ?: return null
        val normRot = ((rotationDeg % 360) + 360) % 360
        if (normRot == 0) return base
        return runCatching {
            val matrix = Matrix().apply { postRotate(normRot.toFloat()) }
            Bitmap.createBitmap(base, 0, 0, base.width, base.height, matrix, true).also {
                if (it !== base) base.recycle()
            }
        }.getOrNull()
    }

    private fun pickAvcEncoderAndColorFormat(codec: MediaCodec): Int {
        val supported = runCatching {
            codec.codecInfo.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).colorFormats.toSet()
        }.getOrDefault(emptySet())
        return when {
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar in supported ->
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar in supported ->
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar
            else -> MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
        }
    }

    private fun writeFlexibleImageToCodec(
        codec: MediaCodec,
        inputIndex: Int,
        argb: IntArray,
        width: Int,
        height: Int
    ): Int {
        val image = codec.getInputImage(inputIndex) ?: return 0
        val planes = image.planes
        if (planes.size < 3) return 0
        val yBuf = planes[0].buffer
        val uBuf = planes[1].buffer
        val vBuf = planes[2].buffer
        val yRowStride = planes[0].rowStride
        val yPixelStride = planes[0].pixelStride
        val uRowStride = planes[1].rowStride
        val uPixelStride = planes[1].pixelStride
        val vRowStride = planes[2].rowStride
        val vPixelStride = planes[2].pixelStride

        for (y in 0 until height) {
            val rowOffset = y * width
            for (x in 0 until width) {
                val px = argb[rowOffset + x]
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                val yVal = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255)
                val yIdx = y * yRowStride + x * yPixelStride
                if (yIdx < yBuf.limit()) yBuf.put(yIdx, yVal.toByte())

                if ((y and 1) == 0 && (x and 1) == 0) {
                    val uVal = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    val vVal = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    val cx = x shr 1
                    val cy = y shr 1
                    val uIdx = cy * uRowStride + cx * uPixelStride
                    val vIdx = cy * vRowStride + cx * vPixelStride
                    if (uIdx < uBuf.limit()) uBuf.put(uIdx, uVal.toByte())
                    if (vIdx < vBuf.limit()) vBuf.put(vIdx, vVal.toByte())
                }
            }
        }
        val yBytes = yRowStride * height
        val uvBytes = if (uPixelStride == 2) uRowStride * (height / 2)
        else (uRowStride * (height / 2)) + (vRowStride * (height / 2))
        return yBytes + uvBytes
    }

    @OptIn(UnstableApi::class)
    private fun encodeProceduralMp4(outFile: File, look: StarterLook, durationMs: Long): Boolean {
        // 256x144 is exact 16:9 and 16x16 macroblock-aligned for hardware & software AVC encoders
        val w = 256
        val h = 144
        val fps = 12
        val totalFrames = ((durationMs / 1000f) * fps).toInt().coerceIn(12, 48)
        val frameDurationUs = 1_000_000L / fps

        var codec: MediaCodec? = null
        var codecStarted = false
        var muxer: Muxer? = null
        var muxerState = MuxerLifecycleState()
        var trackIndex = -1

        return try {
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            val colorFormat = pickAvcEncoderAndColorFormat(codec)
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, colorFormat)
                setInteger(MediaFormat.KEY_BIT_RATE, 600_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            codecStarted = true

            val inputFmt = runCatching { codec.inputFormat }.getOrNull()
            val stride = inputFmt?.takeIf { it.containsKey(MediaFormat.KEY_STRIDE) }
                ?.getInteger(MediaFormat.KEY_STRIDE)?.coerceAtLeast(w) ?: w
            val sliceHeight = inputFmt?.takeIf { it.containsKey(MediaFormat.KEY_SLICE_HEIGHT) }
                ?.getInteger(MediaFormat.KEY_SLICE_HEIGHT)?.coerceAtLeast(h) ?: h

            muxer = InAppMp4Muxer.Factory().create(outFile.absolutePath)
            val bufferInfo = MediaCodec.BufferInfo()
            val argb = IntArray(w * h)

            var frameIdx = 0
            var inputDone = false
            var outputDone = false
            var waitTries = 0
            var loopSafety = 0

            while (!outputDone && waitTries < 200 && loopSafety++ < 2000) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        if (frameIdx < totalFrames) {
                            val progress = frameIdx.toFloat() / totalFrames.toFloat()
                            val bmp = drawStarterFrame(w, h, look, progress)
                            bmp.getPixels(argb, 0, w, 0, 0, w, h)
                            bmp.recycle()

                            val ptsUs = frameIdx * frameDurationUs
                            val queuedBytes = if (colorFormat == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible) {
                                writeFlexibleImageToCodec(codec, inIdx, argb, w, h)
                            } else {
                                val buf = codec.getInputBuffer(inIdx)
                                if (buf != null) {
                                    argbToYuv420(
                                        argb = argb,
                                        width = w,
                                        height = h,
                                        stride = stride,
                                        sliceHeight = sliceHeight,
                                        semiPlanar = colorFormat == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar,
                                        outBuffer = buf
                                    )
                                } else 0
                            }

                            if (queuedBytes > 0) {
                                codec.queueInputBuffer(inIdx, 0, queuedBytes, ptsUs, 0)
                                frameIdx++
                            } else {
                                codec.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            }
                        } else {
                            codec.queueInputBuffer(
                                inIdx,
                                0,
                                0,
                                frameIdx * frameDurationUs,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputDone = true
                        }
                    }
                }

                var madeProgress = false
                while (true) {
                    val status = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                    if (status == MediaCodec.INFO_TRY_AGAIN_LATER) {
                        break
                    } else if (status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        if (trackIndex < 0) {
                            trackIndex = muxer.addTrack(MediaFormatUtil.createFormatFromMediaFormat(codec.outputFormat))
                            muxerState = muxerState.copy(started = true)
                            madeProgress = true
                        }
                    } else if (status >= 0) {
                        madeProgress = true
                        val encodedData = codec.getOutputBuffer(status)
                        if (encodedData != null && bufferInfo.size > 0 && trackIndex >= 0) {
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                                val copy = ByteBuffer.allocateDirect(bufferInfo.size)
                                encodedData.position(bufferInfo.offset)
                                encodedData.limit(bufferInfo.offset + bufferInfo.size)
                                copy.put(encodedData)
                                copy.flip()
                                val cFlags = if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0) {
                                    C.BUFFER_FLAG_KEY_FRAME
                                } else 0
                                muxer.writeSampleData(
                                    trackIndex,
                                    copy,
                                    BufferInfo(bufferInfo.presentationTimeUs, bufferInfo.size, cFlags)
                                )
                                muxerState = muxerState.copy(samplesWritten = muxerState.samplesWritten + 1)
                            }
                        }
                        codec.releaseOutputBuffer(status, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                            break
                        }
                    }
                }

                if (madeProgress) {
                    waitTries = 0
                } else if (inputDone) {
                    waitTries++
                }
            }

            if (muxerState.samplesWritten > 0) {
                muxer.close()
                muxerState = muxerState.copy(stopped = true)
            }

            val ok = muxerState.stopped && muxerState.samplesWritten > 0 && outFile.exists() && outFile.length() > 1024L
            if (!ok) {
                outFile.delete()
            }
            ok
        } catch (_: Throwable) {
            if (muxerState.started && !muxerState.stopped) {
                muxerState = muxerState.copy(stopFailed = true)
            }
            outFile.delete()
            false
        } finally {
            if (codecStarted) {
                runCatching { codec?.stop() }
            }
            runCatching { codec?.release() }
            if (muxer != null && !muxerState.stopped) {
                runCatching { muxer.close() }
            }
        }
    }

    private fun drawStarterFrame(w: Int, h: Int, look: StarterLook, t: Float): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val phase = t * 6.283f

        when (look) {
            StarterLook.OCEAN_AERIAL -> {
                paint.shader = LinearGradient(
                    0f, 0f, w.toFloat(), h.toFloat(),
                    intArrayOf(Color.rgb(42, 46, 30), Color.rgb(74, 72, 45), Color.rgb(18, 28, 32)),
                    null, Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
                paint.shader = null
                paint.color = Color.argb(110, 224, 218, 192)
                paint.strokeWidth = 5f
                paint.style = Paint.Style.STROKE
                for (wave in 0..4) {
                    val yBase = h * (0.25f + wave * 0.14f) + sin(phase + wave) * 8f
                    canvas.drawLine(0f, yBase, w.toFloat(), yBase - 32f + cos(phase) * 10f, paint)
                }
            }
            StarterLook.NEON_STREET -> {
                paint.shader = LinearGradient(
                    0f, 0f, w.toFloat(), h.toFloat(),
                    intArrayOf(Color.rgb(12, 54, 48), Color.rgb(18, 128, 92), Color.rgb(8, 22, 34)),
                    null, Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
                paint.shader = null
                for (i in 0..6) {
                    val bx = (w * (0.08f + i * 0.13f) + sin(phase + i) * 6f)
                    val bw = w * 0.08f
                    paint.color = if (i % 2 == 0) Color.argb(180, 24, 210, 148) else Color.argb(160, 255, 145, 0)
                    canvas.drawRoundRect(bx, h * 0.22f, bx + bw, h * 0.85f, 6f, 6f, paint)
                }
            }
            StarterLook.AMBER_STUDIO -> {
                paint.shader = LinearGradient(
                    0f, 0f, w.toFloat(), h.toFloat(),
                    intArrayOf(Color.rgb(34, 20, 48), Color.rgb(168, 52, 138), Color.rgb(245, 148, 42)),
                    null, Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
                paint.shader = null
                paint.color = Color.argb(150, 255, 198, 110)
                val cx = w * (0.35f + 0.3f * sin(phase))
                val cy = h * 0.45f
                canvas.drawCircle(cx, cy, h * 0.26f, paint)
                paint.color = Color.argb(190, 20, 16, 26)
                canvas.drawRect(0f, h * 0.68f, w.toFloat(), h.toFloat(), paint)
            }
        }
        return bmp
    }

    fun defaultExportSettingsFor(project: GradenProject, appSettings: AppSettings): ExportSettings {
        val resPreset = appSettings.defaultExportResolution
        val effW = if (resPreset == ResolutionPreset.TIMELINE) project.width else resPreset.width
        val effH = if (resPreset == ResolutionPreset.TIMELINE) project.height else resPreset.height
        return ExportSettings(
            format = appSettings.defaultExportFormat,
            codec = appSettings.defaultExportCodec,
            bitDepth = appSettings.defaultExportBitDepth,
            resolutionPreset = resPreset,
            customWidth = effW,
            customHeight = effH,
            fps = appSettings.defaultExportFps.coerceIn(15, 120),
            masterPlatformTarget = appSettings.defaultMasterPlatformTarget,
            normalizeAudio = appSettings.defaultNormalizeAudio
        )
    }

    private fun fileHasAudioTrack(path: String): Boolean {
        val ext = MediaExtractor()
        return runCatching {
            ext.setDataSource(path)
            for (i in 0 until ext.trackCount) {
                val m = ext.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
                if (m.startsWith("audio/")) return@runCatching true
            }
            false
        }.getOrDefault(false).also { runCatching { ext.release() } }
    }

    private fun uriExistsOnDiskOrResolver(context: Context, uriStr: String): Boolean {
        if (uriStr.isBlank()) return false
        val uri = Uri.parse(uriStr)
        val path = uri.path
        if (!path.isNullOrBlank() && File(path).exists()) return File(path).length() > 0L
        return runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
        }.getOrDefault(false)
    }

    @OptIn(UnstableApi::class)
    fun startRealExport(
        context: Context,
        project: GradenProject,
        settings: ExportSettings,
        appSettings: AppSettings = loadSettings(context),
        onStatus: (ExportStatus) -> Unit
    ): () -> Unit {
        val mainHandler = Handler(Looper.getMainLooper())
        val outDir = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir, "Cut Waiver")
            .apply { mkdirs() }
        val safeName = project.name.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "CutWaiver_Export" }
        val outFile = File(outDir, "${safeName}_${System.currentTimeMillis() % 10000}.${settings.format.extension}")

        val rawW = if (settings.resolutionPreset == ResolutionPreset.TIMELINE) project.width else settings.effectiveWidth
        val rawH = if (settings.resolutionPreset == ResolutionPreset.TIMELINE) project.height else settings.effectiveHeight
        val exportW = (rawW.coerceAtLeast(16) and 1.inv()).coerceAtLeast(16)
        val exportH = (rawH.coerceAtLeast(16) and 1.inv()).coerceAtLeast(16)

        val trackMap = project.tracks.associateBy { it.id }
        val anyTrackSolo = project.tracks.any { it.isSolo }
        val anyDialogueActive = project.clips.any { c ->
            !c.muted && c.effects.any { it.enabled && it.type == EffectType.VOICE_ISOLATION }
        }

        val platformMakeupGain = if (settings.normalizeAudio) {
            LoudnessNormalizer.computePlatformMakeupGain(settings.masterPlatformTarget)
        } else 1f
        val exportMasterGain = project.masterVolume.coerceIn(0f, 2.5f) * platformMakeupGain
        val exportCeiling = LoudnessNormalizer.ceilingLinear(settings.masterPlatformTarget)

        val videoClips = project.clips
            .filter {
                val isVisual = it.type == MediaType.VIDEO || it.type == MediaType.IMAGE || it.type == MediaType.SHAPE
                val hasMedia = if (it.type == MediaType.SHAPE && (it.shapeSpec != null || it.uriString.isBlank())) {
                    true
                } else {
                    uriExistsOnDiskOrResolver(context, it.uriString)
                }
                isVisual && hasMedia
            }
            .sortedBy { it.startTimeMs }

        if (videoClips.isEmpty()) {
            onStatus(ExportStatus.Failed("Add at least one video, image, or shape clip to export."))
            return {}
        }

        val linkedVideoByGroupId = project.clips
            .asSequence()
            .filter { it.type == MediaType.VIDEO && !it.linkedGroupId.isNullOrBlank() }
            .associateBy { it.linkedGroupId!! }

        val audioSequencesToBuild = mutableListOf<EditedMediaItemSequence>()
        val exportedAudioGroupIds = HashSet<String>()

        // Include timeline Audio tracks in Composition export with Fairlight fader/pan/solo & loudness target
        val audioTracks = project.tracks.filter { it.isAudio }
        for (aTrack in audioTracks) {
            val trackAudioClips = project.clips
                .filter {
                    val linkedVClip = it.linkedGroupId?.let { gid -> linkedVideoByGroupId[gid] }
                    val linkedVTrack = linkedVClip?.let { vc -> trackMap[vc.trackId] }
                    val effectiveMuted = aTrack.isMuted || it.muted || (linkedVTrack?.isMuted == true)
                    val blockedSolo = anyTrackSolo && !aTrack.isSolo && (linkedVTrack?.isSolo != true)
                    val path = if (it.uriString.isNotBlank()) Uri.parse(it.uriString).path else null
                    it.trackId == aTrack.id &&
                        it.type == MediaType.AUDIO &&
                        !effectiveMuted &&
                        !blockedSolo &&
                        it.durationMs >= 80L &&
                        !path.isNullOrBlank() &&
                        File(path).exists() &&
                        fileHasAudioTrack(path)
                }
                .sortedBy { it.startTimeMs }
            if (trackAudioClips.isEmpty()) continue

            val seqBuilder = EditedMediaItemSequence.Builder()
            var cursorMs = 0L
            for (aClip in trackAudioClips) {
                aClip.linkedGroupId?.let { exportedAudioGroupIds.add(it) }
                if (aClip.startTimeMs > cursorMs) {
                    seqBuilder.addGap((aClip.startTimeMs - cursorMs) * 1000L)
                }
                val itemBuilder = MediaItem.Builder().setUri(Uri.parse(aClip.uriString))
                val safeDur = aClip.sourceDurationMs.coerceAtLeast(aClip.durationMs)
                val safeStart = aClip.trimStartMs.coerceIn(0L, (safeDur - 100L).coerceAtLeast(0L))
                val safeEnd = (safeStart + aClip.durationMs).coerceAtMost(safeDur).coerceAtLeast((safeStart + 50L).coerceAtMost(safeDur))
                if (safeDur > 100L && safeEnd > safeStart + 50L && (safeStart > 0L || safeEnd < safeDur)) {
                    itemBuilder.setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(safeStart)
                            .setEndPositionMs(safeEnd)
                            .build()
                    )
                }
                val linkedVTrack = aClip.linkedGroupId?.let { linkedVideoByGroupId[it] }?.let { trackMap[it.trackId] }
                val effectiveTrackVol = aTrack.volume.coerceIn(0f, 2.5f) * (linkedVTrack?.volume?.coerceIn(0f, 2.5f) ?: 1f)
                val audioProcessors = buildClipAudioProcessors(
                    clip = aClip,
                    anyDialogueActive = anyDialogueActive,
                    trackVolume = effectiveTrackVol,
                    trackPan = aTrack.pan,
                    masterGain = exportMasterGain,
                    ceilingLinear = exportCeiling
                )
                val editedAudio = EditedMediaItem.Builder(itemBuilder.build())
                    .setRemoveVideo(true)
                    .setEffects(Effects(audioProcessors, emptyList()))
                    .build()
                seqBuilder.addItem(editedAudio)
                cursorMs = aClip.endTimeMs
            }
            seqBuilder.experimentalSetForceAudioTrack(true)
            audioSequencesToBuild.add(seqBuilder.build())
        }

        var anyVideoItemHasAudio = false
        var anyVideoItemNoAudio = false
        val editedItems = videoClips.map { clip ->
            val resolvedUri = if (clip.shapeSpec != null && clip.uriString.isBlank()) {
                val shapeFile = File(thumbsDir(context), "export_shape_${clip.id}.png")
                val sbmp = ShapeAndMaskEngine.renderShapeBitmap(clip.shapeSpec, 0L, exportW.coerceAtMost(1920), exportH.coerceAtMost(1920))
                FileOutputStream(shapeFile).use { sbmp.compress(Bitmap.CompressFormat.PNG, 95, it) }
                sbmp.recycle()
                Uri.fromFile(shapeFile)
            } else Uri.parse(clip.uriString)

            val builder = MediaItem.Builder().setUri(resolvedUri)
            if (clip.type == MediaType.IMAGE || clip.type == MediaType.SHAPE) {
                builder.setImageDurationMs(clip.durationMs.coerceAtLeast(1000L))
            } else {
                val safeDur = clip.sourceDurationMs.coerceAtLeast(clip.durationMs)
                val safeStart = clip.trimStartMs.coerceIn(0L, (safeDur - 100L).coerceAtLeast(0L))
                val safeEnd = (safeStart + clip.durationMs).coerceAtMost(safeDur).coerceAtLeast((safeStart + 50L).coerceAtMost(safeDur))
                if (safeDur > 100L && safeEnd > safeStart + 50L && (safeStart > 0L || safeEnd < safeDur)) {
                    builder.setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(safeStart)
                            .setEndPositionMs(safeEnd)
                            .build()
                    )
                }
            }

            val baseLayout = ExportLayoutCalculator.computeClipExportLayout(
                clip = clip,
                transform = TransformMath.evaluateAt(clip, clip.startTimeMs),
                projectWidth = project.width,
                projectHeight = project.height,
                exportWidth = exportW,
                exportHeight = exportH
            )

            val hasZoomDrift = clip.effects.any { it.enabled && it.type == EffectType.ZOOM_DRIFT }
            val hasShaderFx = clip.effects.any { it.enabled && !it.type.isAudioEffect && it.type != EffectType.ZOOM_DRIFT }

            val videoEffects = buildList {
                addAll(ColorMath.buildMedia3Effects(clip.colorGrade))

                if (hasShaderFx) {
                    add(VisualEffectsGlEffect(clip))
                }

                if (clip.keyframes.isNotEmpty() || clip.transform != ClipTransform() || hasZoomDrift) {
                    add(MatrixTransformation { presentationTimeUs ->
                        val localMs = (presentationTimeUs / 1000L).coerceIn(0L, clip.durationMs)
                        val eval = evaluateEffectsAndTransform(clip, clip.startTimeMs + localMs)
                        val layout = ExportLayoutCalculator.computeClipExportLayout(
                            clip = clip,
                            transform = eval,
                            projectWidth = project.width,
                            projectHeight = project.height,
                            exportWidth = exportW,
                            exportHeight = exportH
                        )
                        val m = Matrix()
                        val ndcX = (layout.centerOffsetPxX / (exportW / 2f))
                        val ndcY = -(layout.centerOffsetPxY / (exportH / 2f))
                        m.postScale(eval.scale, eval.scale)
                        if (eval.rotationDeg != 0f) {
                            m.postRotate(-eval.rotationDeg)
                        }
                        m.postTranslate(ndcX, ndcY)
                        m
                    })
                } else if (baseLayout.rotationDeg != 0f) {
                    add(ScaleAndRotateTransformation.Builder().setRotationDegrees(-baseLayout.rotationDeg).build())
                }

                add(Presentation.createForWidthAndHeight(exportW, exportH, Presentation.LAYOUT_SCALE_TO_FIT))
            }

            val tr = trackMap[clip.trackId]
            val blockedBySolo = anyTrackSolo && (tr?.isSolo != true)
            val isAudioMuted = clip.muted || tr?.isMuted == true || blockedBySolo
            val srcHasAudio = clip.type == MediaType.VIDEO && (Uri.parse(clip.uriString).path?.let { fileHasAudioTrack(it) } == true)
            val linkedExportedSeparately = !clip.linkedGroupId.isNullOrBlank() && clip.linkedGroupId in exportedAudioGroupIds
            val removeAudio = isAudioMuted || !srcHasAudio || linkedExportedSeparately

            if (removeAudio) {
                anyVideoItemNoAudio = true
            } else {
                anyVideoItemHasAudio = true
            }

            val videoAudioProcessors = if (!removeAudio) {
                buildClipAudioProcessors(
                    clip = clip,
                    anyDialogueActive = anyDialogueActive,
                    trackVolume = tr?.volume ?: 1f,
                    trackPan = tr?.pan ?: 0f,
                    masterGain = exportMasterGain,
                    ceilingLinear = exportCeiling
                )
            } else emptyList()

            val editedBuilder = EditedMediaItem.Builder(builder.build())
                .setEffects(Effects(videoAudioProcessors, videoEffects))
            if (clip.type == MediaType.IMAGE || clip.type == MediaType.SHAPE) {
                editedBuilder.setDurationUs(clip.durationMs.coerceAtLeast(1000L) * 1000L)
            }
            if (removeAudio) {
                editedBuilder.setRemoveAudio(true)
            }
            editedBuilder.build()
        }

        val sequences = mutableListOf<EditedMediaItemSequence>()
        val mainVideoSeqBuilder = EditedMediaItemSequence.Builder(editedItems)
        if (anyVideoItemHasAudio && anyVideoItemNoAudio) {
            mainVideoSeqBuilder.experimentalSetForceAudioTrack(true)
        }
        sequences.add(mainVideoSeqBuilder.build())
        sequences.addAll(audioSequencesToBuild)

        val composition = Composition.Builder(sequences).build()

        val mimeType = if (settings.codec == VideoCodecOption.H265) MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264
        var cancelled = false
        var transformerRef: Transformer? = null

        val listener = object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                if (cancelled) return
                if (!outFile.exists() || outFile.length() <= 0L) {
                    onStatus(ExportStatus.Failed("Export produced an empty file."))
                    return
                }
                publishToMediaStore(context, outFile)
                val videoMime = if (settings.format.extension == "mov") "video/quicktime" else "video/mp4"
                val customExportTree = appSettings.customExportsTreeUri
                val copiedUri = if (!customExportTree.isNullOrBlank()) {
                    copyFileToTree(context, customExportTree, outFile, videoMime)
                } else null
                val displayOutput = if (copiedUri != null) {
                    "${appSettings.customExportsPathLabel}/${outFile.name}"
                } else {
                    outFile.absolutePath
                }
                onStatus(
                    ExportStatus.Completed(
                        outputPath = displayOutput,
                        fileSizeBytes = outFile.length(),
                        durationMs = exportResult.durationMs.takeIf { it > 0 } ?: project.totalDurationMs
                    )
                )
            }

            override fun onError(
                composition: Composition,
                exportResult: ExportResult,
                exportException: ExportException
            ) {
                if (cancelled) return
                runCatching { if (outFile.exists() && outFile.length() == 0L) outFile.delete() }
                onStatus(ExportStatus.Failed(exportException.localizedMessage ?: "Export failed"))
            }
        }

        val encoderFactory = DefaultEncoderFactory.Builder(context)
            .setRequestedVideoEncoderSettings(
                VideoEncoderSettings.Builder()
                    .setBitrate(settings.bitrateMbps.coerceIn(1, 120) * 1_000_000)
                    .build()
            )
            .setEnableFallback(true)
            .build()

        val transformer = Transformer.Builder(context)
            .setVideoMimeType(mimeType)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(encoderFactory)
            .setMuxerFactory(InAppMp4Muxer.Factory())
            .addListener(listener)
            .build()
        transformerRef = transformer

        onStatus(ExportStatus.Rendering(0, "Preparing ${settings.codec.label} (${exportW}×${exportH})..."))
        val started = runCatching {
            transformer.start(composition, outFile.absolutePath)
            true
        }.getOrElse { err ->
            runCatching { if (outFile.exists() && outFile.length() == 0L) outFile.delete() }
            onStatus(ExportStatus.Failed(err.localizedMessage ?: "Could not start export encoder"))
            false
        }
        if (!started) {
            return {}
        }

        val progressHolder = ProgressHolder()
        mainHandler.post(object : Runnable {
            override fun run() {
                if (cancelled) return
                val activeTransformer = transformerRef ?: return
                val state = runCatching { activeTransformer.getProgress(progressHolder) }.getOrDefault(Transformer.PROGRESS_STATE_NOT_STARTED)
                if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                    onStatus(ExportStatus.Rendering(progressHolder.progress.coerceIn(0, 99), "Encoding ${exportW}×${exportH}"))
                }
                if (state != Transformer.PROGRESS_STATE_NOT_STARTED) {
                    mainHandler.postDelayed(this, 200L)
                }
            }
        })

        return {
            cancelled = true
            runCatching { transformerRef?.cancel() }
        }
    }

    @OptIn(UnstableApi::class)
    /**
     * The audio half of an export, as a Media3 [Composition] the renderer can run on its own.
     *
     * It keeps the mix rules the Media3 export used — one sequence per audio track, gaps for
     * silence, Fairlight fader/pan/solo, linked video volume, loudness target — so the renderer
     * reuses the same [buildClipAudioProcessors] chain instead of a second mixer.
     *
     * Returns null when nothing audible exists.
     */
    fun buildAudioComposition(
        context: Context,
        project: GradenProject,
        settings: ExportSettings
    ): Composition? {
        val trackMap = project.tracks.associateBy { it.id }
        val anyTrackSolo = project.tracks.any { it.isSolo }
        val anyDialogueActive = project.clips.any { c ->
            !c.muted && c.effects.any { it.enabled && it.type == EffectType.VOICE_ISOLATION }
        }
        val platformMakeupGain = if (settings.normalizeAudio) {
            LoudnessNormalizer.computePlatformMakeupGain(settings.masterPlatformTarget)
        } else 1f
        val masterGain = project.masterVolume.coerceIn(0f, 2.5f) * platformMakeupGain
        val ceiling = LoudnessNormalizer.ceilingLinear(settings.masterPlatformTarget)

        val videoByGroup = project.clips
            .asSequence()
            .filter { it.type == MediaType.VIDEO && !it.linkedGroupId.isNullOrBlank() }
            .associateBy { it.linkedGroupId!! }
        val audioTrackIds = project.tracks.filter { it.isAudio }.map { it.id }.toSet()
        val groupsOnAudioTracks = project.clips
            .filter { it.trackId in audioTrackIds && !it.linkedGroupId.isNullOrBlank() }
            .mapNotNull { it.linkedGroupId }
            .toSet()

        fun audioItem(
            clip: TimelineClip,
            processors: List<androidx.media3.common.audio.AudioProcessor>
        ): EditedMediaItem {
            val builder = MediaItem.Builder().setUri(Uri.parse(clip.uriString))
            val safeDur = clip.sourceDurationMs.coerceAtLeast(clip.durationMs)
            val safeStart = clip.trimStartMs.coerceIn(0L, (safeDur - 100L).coerceAtLeast(0L))
            val safeEnd = (safeStart + clip.durationMs).coerceAtMost(safeDur)
                .coerceAtLeast((safeStart + 50L).coerceAtMost(safeDur))
            if (safeDur > 100L && safeEnd > safeStart + 50L && (safeStart > 0L || safeEnd < safeDur)) {
                builder.setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(safeStart)
                        .setEndPositionMs(safeEnd)
                        .build()
                )
            }
            return EditedMediaItem.Builder(builder.build())
                .setRemoveVideo(true)
                .setEffects(Effects(processors, emptyList()))
                .build()
        }

        val sequences = mutableListOf<EditedMediaItemSequence>()

        for (track in project.tracks.filter { it.isAudio }) {
            if (track.isMuted) continue
            if (anyTrackSolo && !track.isSolo) continue
            val clips = project.clips
                .filter {
                    if (it.trackId != track.id || it.type != MediaType.AUDIO) return@filter false
                    if (it.muted || it.durationMs < 80L || it.uriString.isBlank()) return@filter false
                    if (!uriExistsOnDiskOrResolver(context, it.uriString)) return@filter false
                    val linkedTrack = it.linkedGroupId?.let { g -> videoByGroup[g]?.trackId }
                        ?.let { id -> trackMap[id] }
                    if (linkedTrack?.isMuted == true) return@filter false
                    if (anyTrackSolo && !track.isSolo && linkedTrack?.isSolo != true) return@filter false
                    true
                }
                .sortedBy { it.startTimeMs }
            if (clips.isEmpty()) continue

            val seq = EditedMediaItemSequence.Builder()
            var cursorMs = 0L
            for (clip in clips) {
                if (clip.startTimeMs > cursorMs) seq.addGap((clip.startTimeMs - cursorMs) * 1000L)
                val linkedTrack = clip.linkedGroupId?.let { g -> videoByGroup[g]?.trackId }
                    ?.let { id -> trackMap[id] }
                val volume = track.volume.coerceIn(0f, 2.5f) *
                    (linkedTrack?.volume?.coerceIn(0f, 2.5f) ?: 1f)
                seq.addItem(
                    audioItem(
                        clip,
                        buildClipAudioProcessors(
                            clip = clip,
                            anyDialogueActive = anyDialogueActive,
                            trackVolume = volume,
                            trackPan = track.pan,
                            masterGain = masterGain,
                            ceilingLinear = ceiling
                        )
                    )
                )
                cursorMs = clip.endTimeMs
            }
            seq.experimentalSetForceAudioTrack(true)
            sequences += seq.build()
        }

        // Audio embedded in video clips, in its own sequence so it mixes with the audio tracks.
        val videoAudio = project.clips
            .filter {
                if (it.type != MediaType.VIDEO) return@filter false
                if (it.muted || it.durationMs < 80L || it.uriString.isBlank()) return@filter false
                if (!it.linkedGroupId.isNullOrBlank() && it.linkedGroupId in groupsOnAudioTracks) return@filter false
                val track = trackMap[it.trackId]
                if (track == null || track.isMuted) return@filter false
                if (anyTrackSolo && !track.isSolo) return@filter false
                if (!uriExistsOnDiskOrResolver(context, it.uriString)) return@filter false
                val path = Uri.parse(it.uriString).path
                path == null || fileHasAudioTrack(path)
            }
            .sortedBy { it.startTimeMs }

        if (videoAudio.isNotEmpty()) {
            val seq = EditedMediaItemSequence.Builder()
            var cursorMs = 0L
            for (clip in videoAudio) {
                if (clip.startTimeMs > cursorMs) seq.addGap((clip.startTimeMs - cursorMs) * 1000L)
                val track = trackMap[clip.trackId]
                seq.addItem(
                    audioItem(
                        clip,
                        buildClipAudioProcessors(
                            clip = clip,
                            anyDialogueActive = anyDialogueActive,
                            trackVolume = track?.volume?.coerceIn(0f, 2.5f) ?: 1f,
                            trackPan = track?.pan ?: 0f,
                            masterGain = masterGain,
                            ceilingLinear = ceiling
                        )
                    )
                )
                cursorMs = clip.endTimeMs
            }
            seq.experimentalSetForceAudioTrack(true)
            sequences += seq.build()
        }

        if (sequences.isEmpty()) return null
        return Composition.Builder(sequences).build()
    }

    private fun buildClipAudioProcessors(
        clip: TimelineClip,
        anyDialogueActive: Boolean,
        trackVolume: Float = 1f,
        trackPan: Float = 0f,
        masterGain: Float = 1f,
        ceilingLinear: Float = 0.96f
    ): List<androidx.media3.common.audio.AudioProcessor> = buildList {
        val pitchMult = Math.pow(2.0, (clip.pitchSemitones / 12.0)).toFloat().coerceIn(0.5f, 2.0f)
        if (abs(clip.speed - 1f) > 0.02f || abs(pitchMult - 1f) > 0.02f) {
            add(SonicAudioProcessor().apply {
                setSpeed(clip.speed.coerceIn(0.25f, 2.5f))
                setPitch(pitchMult)
            })
        }
        val needsDsp = abs(clip.volume - 1f) > 0.01f ||
            abs(clip.pan) > 0.01f ||
            abs(trackVolume - 1f) > 0.01f ||
            abs(trackPan) > 0.01f ||
            abs(masterGain - 1f) > 0.01f ||
            clip.fadeInMs > 0L ||
            clip.fadeOutMs > 0L ||
            abs(clip.eqLowDb) > 0.1f ||
            abs(clip.eqMidDb) > 0.1f ||
            abs(clip.eqHighDb) > 0.1f ||
            clip.effects.any { it.enabled && it.type.isAudioEffect } ||
            (clip.transitionIn != null && clip.transitionIn.audioType != AudioTransitionType.NONE) ||
            (clip.transitionOut != null && clip.transitionOut.audioType != AudioTransitionType.NONE)

        if (needsDsp) {
            add(
                DspChainAudioProcessor(
                    clip = clip,
                    anyDialogueActive = anyDialogueActive,
                    trackVolume = trackVolume,
                    trackPan = trackPan,
                    masterGain = masterGain,
                    ceilingLinear = ceilingLinear
                )
            )
        }
    }

    private fun publishToMediaStore(context: Context, file: File) {
        if (!file.exists() || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Cut Waiver")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return
            context.contentResolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { it.copyTo(out) }
            }
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            context.contentResolver.update(uri, values, null, null)
        }
    }

    /**
     * Publishes a finished export and returns the path the UI should show: the SAF copy when the
     * user set a custom export folder, the app's movie file otherwise.
     */
    fun publishExport(
        context: Context,
        file: File,
        appSettings: AppSettings = loadSettings(context)
    ): String {
        publishToMediaStore(context, file)
        val tree = appSettings.customExportsTreeUri
        if (!tree.isNullOrBlank()) {
            val copied = copyFileToTree(context, tree, file, "video/mp4")
            if (copied != null) {
                return "${appSettings.customExportsPathLabel}/${file.name}"
            }
        }
        return file.absolutePath
    }

    private fun saveScaledJpeg(bmp: Bitmap, file: File, targetWidth: Int) {
        val w = targetWidth.coerceAtLeast(64)
        val h = (bmp.height * w / bmp.width.coerceAtLeast(1)).coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bmp, w, h, true)
        FileOutputStream(file).use { scaled.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        if (scaled !== bmp) scaled.recycle()
    }

    private fun decodeScaledBitmap(path: String, reqW: Int, reqH: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        var sample = 1
        while (opts.outWidth / sample > reqW * 2 && opts.outHeight / sample > reqH * 2) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(path, decodeOpts)
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }
}
