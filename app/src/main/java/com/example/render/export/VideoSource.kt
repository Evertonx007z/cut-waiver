package com.example.render.export

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.view.Surface
import java.io.File

/**
 * One video clip's decoder, feeding an OES texture on the compositor's GL thread.
 *
 * The contract is [advance] then [latch]: [advance] releases exactly the frame that should be
 * showing at a source time, [latch] uploads it to the OES texture and exposes the SurfaceTexture
 * transform matrix. Decoding happens on a feeder thread so the GL thread never blocks on a
 * keyframe seek longer than it must.
 *
 * Ported from the reference implementation's `VideoSource`; the parts that changed are URI
 * resolution (`content://` is first-class) and the removal of asset-specific HDR bookkeeping,
 * which this renderer does not read yet.
 */
class VideoSource(
    context: Context,
    path: String,
    private val startUs: Long
) {
    val oes: Int = GlUtilOes.create()
    private val texture: SurfaceTexture
    private val surface: Surface
    private val extractor = MediaExtractor()
    private val codec: MediaCodec
    val frameUs: Long
    val width: Int
    val height: Int
    val rotationDeg: Int
    val rawWidth: Int
    val rawHeight: Int
    val texMatrix = FloatArray(16)

    private val frameLock = Object()
    private var ready = false

    /** Guards the codec, the extractor and [queue]. */
    private val lock = Object()
    private var inputDone = false
    private var outputDone = false

    /** Decoded frames not yet released: (buffer index, time). */
    private val queue = ArrayDeque<LongArray>()

    @Volatile private var floorUs = startUs
    @Volatile private var running = true
    private val feeder: Thread
    private val info = MediaCodec.BufferInfo()

    /** The time of the frame now in the texture; -1 before the first. */
    var shownUs = -1L
        private set
    private var pending = false
    private var pendingUs = -1L
    private var lastAdvancedUs = -1L

    init {
        texture = SurfaceTexture(oes)
        texture.setOnFrameAvailableListener({
            synchronized(frameLock) {
                ready = true
                frameLock.notifyAll()
            }
        })
        surface = Surface(texture)

        val uri = Uri.parse(path)
        if (uri.scheme == "content") {
            extractor.setDataSource(context, uri, null)
        } else {
            val file = if (uri.scheme == "file") File(uri.path!!) else File(path)
            extractor.setDataSource(file.absolutePath)
        }

        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)
                ?.startsWith("video/") == true
        } ?: throw IllegalStateException("No video track in ${path.takeLast(80)}")
        extractor.selectTrack(track)
        val format = extractor.getTrackFormat(track)

        rotationDeg = if (format.containsKey(MediaFormat.KEY_ROTATION)) {
            format.getInteger(MediaFormat.KEY_ROTATION)
        } else 0
        val frameW = format.getInteger(MediaFormat.KEY_WIDTH)
        val frameH = format.getInteger(MediaFormat.KEY_HEIGHT)
        rawWidth = frameW
        rawHeight = frameH
        width = if (rotationDeg % 180 == 0) frameW else frameH
        height = if (rotationDeg % 180 == 0) frameH else frameW

        val fps = runCatching { format.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat() }
            .getOrElse { 30f }
            .takeIf { it > 0.5f && it < 240f } ?: 30f
        frameUs = (1_000_000f / fps).toLong().coerceAtLeast(1L)

        format.setInteger(MediaFormat.KEY_PRIORITY, 1)
        format.setInteger(MediaFormat.KEY_OPERATING_RATE, Short.MAX_VALUE.toInt())
        codec = runCatching { openDecoder(format) }.getOrElse {
            format.removeKey(MediaFormat.KEY_OPERATING_RATE)
            openDecoder(format)
        }

        extractor.seekTo(startUs.coerceAtLeast(0L), MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        feeder = Thread({ feed() }, "render-decoder").apply {
            priority = Thread.NORM_PRIORITY + 1
            isDaemon = true
            start()
        }
    }

    /** The device's preferred decoder, falling back to the others (including software). */
    private fun openDecoder(format: MediaFormat): MediaCodec {
        val mime = format.getString(MediaFormat.KEY_MIME)!!
        val names = ArrayList<String>()
        MediaCodecList(MediaCodecList.REGULAR_CODECS).findDecoderForFormat(format)?.let { names += it }
        for (codecInfo in MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos) {
            if (codecInfo.isEncoder) continue
            if (codecInfo.supportedTypes.none { it.equals(mime, true) }) continue
            if (codecInfo.name in names) continue
            names += codecInfo.name
        }
        var last: Exception? = null
        for (name in names) {
            val candidate = runCatching { MediaCodec.createByCodecName(name) }.getOrNull() ?: continue
            try {
                candidate.configure(format, surface, null, 0)
                candidate.start()
                return candidate
            } catch (e: Exception) {
                last = e
                runCatching { candidate.release() }
            }
        }
        throw IllegalStateException("No decoder could open this video", last)
    }

    private fun feed() {
        while (running) {
            var idle = true
            synchronized(lock) {
                if (!running) return
                if (!inputDone) {
                    val index = runCatching { codec.dequeueInputBuffer(0) }.getOrDefault(-1)
                    if (index >= 0) {
                        val buffer = codec.getInputBuffer(index)
                        val size = buffer?.let { extractor.readSampleData(it, 0) } ?: -1
                        if (size < 0) {
                            codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                        idle = false
                    }
                }
                if (!outputDone) {
                    val out = runCatching { codec.dequeueOutputBuffer(info, 0) }.getOrDefault(-1)
                    if (out >= 0) {
                        idle = false
                        val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        if (eos) outputDone = true
                        if (info.size == 0 && eos) {
                            codec.releaseOutputBuffer(out, false)
                        } else {
                            queue.addLast(longArrayOf(out.toLong(), info.presentationTimeUs))
                            // A frame older than one that is itself not after the floor will never show.
                            val epsilon = frameUs / 2
                            while (queue.size >= 2 && queue.elementAt(1)[1] <= floorUs + epsilon) {
                                codec.releaseOutputBuffer(queue.removeFirst()[0].toInt(), false)
                            }
                        }
                        (lock as Object).notifyAll()
                    }
                }
            }
            if (idle) Thread.sleep(2)
        }
    }

    /** On the GL thread: uploads the frame [advance] selected. False if nothing was ever bound. */
    fun latch(): Boolean {
        if (pending) {
            texture.updateTexImage()
            texture.getTransformMatrix(texMatrix)
            shownUs = pendingUs
            pending = false
        }
        return shownUs >= 0
    }

    /** Releases to the texture the frame showing at [us] in the source. */
    fun advance(us: Long) {
        val target = us.coerceAtLeast(0L)
        val epsilon = frameUs / 2
        val at = lastAdvancedUs
        var chosen = -1
        var chosenUs = 0L
        synchronized(lock) {
            // Backwards, far ahead, or a first request past the trimmed head: start again from
            // the keyframe before the target.
            if ((at >= 0 && target < at - epsilon) ||
                (at >= 0 && target > at + 3_000_000L && !outputDone) ||
                (at < 0 && target > startUs + 500_000L)
            ) {
                for (q in queue) runCatching { codec.releaseOutputBuffer(q[0].toInt(), false) }
                queue.clear()
                codec.flush()
                extractor.seekTo(target, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                inputDone = false
                outputDone = false
            }
            floorUs = target
            // Wait until a frame after the target is in, so the one showing is known.
            var lastQueued = -1L
            var lastChange = System.currentTimeMillis()
            while (queue.none { it[1] > target + epsilon } && !outputDone) {
                val newest = queue.lastOrNull()?.get(1) ?: -1L
                if (newest != lastQueued) {
                    lastQueued = newest
                    lastChange = System.currentTimeMillis()
                }
                if (System.currentTimeMillis() - lastChange > DECODER_STALL_MS) break
                (lock as Object).wait(5)
            }
            while (queue.isNotEmpty() && queue.first()[1] <= target + epsilon) {
                val q = queue.removeFirst()
                if (chosen >= 0) codec.releaseOutputBuffer(chosen, false)
                chosen = q[0].toInt()
                chosenUs = q[1]
            }
        }
        if (chosen < 0) return
        synchronized(frameLock) { ready = false }
        synchronized(lock) { codec.releaseOutputBuffer(chosen, true) }
        synchronized(frameLock) {
            val until = System.currentTimeMillis() + 1000
            while (!ready && System.currentTimeMillis() < until) frameLock.wait(20)
        }
        pendingUs = chosenUs
        pending = true
        lastAdvancedUs = chosenUs
    }

    fun release() {
        running = false
        runCatching { feeder.join(500) }
        synchronized(lock) {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            runCatching { extractor.release() }
        }
        runCatching { surface.release() }
        runCatching { texture.release() }
        GLES20.glDeleteTextures(1, intArrayOf(oes), 0)
    }

    private companion object {
        const val DECODER_STALL_MS = 30_000L
    }
}

/** Isolates the OES call so [VideoSource] has no import cycle with [com.example.render.gl.GlUtil]. */
private object GlUtilOes {
    fun create(): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, ids[0])
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        return ids[0]
    }
}
