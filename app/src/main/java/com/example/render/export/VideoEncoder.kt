package com.example.render.export

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.view.Surface
import java.nio.ByteBuffer

/**
 * A `MediaCodec` video encoder fed by an EGL surface.
 *
 * The caller owns the muxer: samples and the negotiated output format are handed back so audio
 * can be interleaved on the same timestamps. All methods except [inputSurface] run on the export
 * thread and are serialised there.
 */
class VideoEncoder(
    private val width: Int,
    private val height: Int,
    private val fps: Int,
    private val bitrate: Int,
    private val mime: String
) {
    private var codec: MediaCodec = MediaCodec.createEncoderByType(mime)
    private val info = MediaCodec.BufferInfo()
    var inputSurface: Surface? = null
        private set
    private var started = false
    private var eosQueued = false

    fun start() {
        val format = MediaFormat.createVideoFormat(mime, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate.coerceAtLeast(250_000))
            setInteger(MediaFormat.KEY_FRAME_RATE, fps.coerceAtLeast(1))
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            // B-frames reorder PTS and complicate surface-timed output; off is safest on minSdk 24.
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
            }
        }
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        } catch (_: Throwable) {
            // Some encoders reject the optional keys; a failed configure can leave the codec
            // unusable, so start from a fresh instance without them.
            runCatching { codec.release() }
            format.removeKey(MediaFormat.KEY_MAX_B_FRAMES)
            codec = MediaCodec.createEncoderByType(mime)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        }
        inputSurface = codec.createInputSurface()
        codec.start()
        started = true
    }

    fun signalEndOfStream() {
        if (!eosQueued) {
            runCatching { codec.signalEndOfInputStream() }
            eosQueued = true
        }
    }

    /**
     * Drains output. [onFormat] is invoked once with the negotiated format; [onSample] with each
     * encoded buffer. Returns true when the encoder has produced end-of-stream.
     */
    fun drain(
        timeoutUs: Long,
        onFormat: (MediaFormat) -> Unit,
        onSample: (MediaCodec.BufferInfo, ByteBuffer) -> Unit
    ): Boolean {
        var done = false
        while (true) {
            val index = codec.dequeueOutputBuffer(info, timeoutUs)
            when {
                index == MediaCodec.INFO_TRY_AGAIN_LATER -> return false
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> onFormat(codec.outputFormat)
                index >= 0 -> {
                    val buffer = codec.getOutputBuffer(index)
                    val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    if (buffer != null && info.size > 0) {
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        onSample(info, buffer)
                    }
                    codec.releaseOutputBuffer(index, false)
                    if (eos) done = true
                }
            }
            if (done) return true
        }
    }

    fun release() {
        if (started) {
            runCatching { codec.stop() }
            started = false
        }
        runCatching { codec.release() }
        inputSurface?.let { runCatching { it.release() } }
        inputSurface = null
    }
}
