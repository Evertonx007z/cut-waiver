package com.example.render.export

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MimeTypes
import androidx.media3.transformer.Composition
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Renders the project's audio to a temporary AAC-in-MP4 file with the existing Media3 audio
 * pipeline, so the DSP chain (speed/pitch, EQ, limiter, loudness) is reused rather than
 * reimplemented for the frame renderer.
 *
 * The pass runs on the main looper, where [Transformer] must be created; the export thread waits.
 */
object ExportAudio {

    /**
     * Renders [composition] to [outFile]. Returns true when a non-empty result exists.
     * [isCancelled] is polled every 100 ms; cancelling deletes the partial file.
     */
    fun render(
        context: Context,
        composition: Composition,
        outFile: File,
        onProgress: (Int) -> Unit,
        isCancelled: () -> Boolean
    ): Boolean {
        val main = Handler(Looper.getMainLooper())
        val done = CountDownLatch(1)
        val transformer = AtomicReference<Transformer?>(null)
        val holder = ProgressHolder()
        var success = false
        var failure: String? = null

        main.post {
            try {
                val t = Transformer.Builder(context)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            success = true
                            done.countDown()
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException
                        ) {
                            failure = exportException.message ?: "Audio render failed"
                            done.countDown()
                        }
                    })
                    .build()
                transformer.set(t)
                t.start(composition, outFile.absolutePath)
            } catch (t: Throwable) {
                failure = t.message ?: "Audio render could not start"
                done.countDown()
            }
        }

        while (!done.await(100, TimeUnit.MILLISECONDS)) {
            if (isCancelled()) {
                main.post { runCatching { transformer.get()?.cancel() } }
                done.await(2, TimeUnit.SECONDS)
                outFile.delete()
                return false
            }
            main.post {
                val t = transformer.get() ?: return@post
                runCatching { t.getProgress(holder) }
                onProgress(holder.progress)
            }
        }

        val ok = success && failure == null && outFile.exists() && outFile.length() > 0L
        if (!ok) outFile.delete()
        return ok
    }
}

/**
 * Streams AAC samples out of the temporary audio file, one sample of lookahead at a time, so the
 * muxer can interleave them with video samples by presentation time without holding the track in
 * memory.
 */
class AudioReader(path: String) {

    private val extractor = MediaExtractor()
    private val buffer: ByteBuffer = ByteBuffer.allocateDirect(512 * 1024)
    private val info = MediaCodec.BufferInfo()

    val format: MediaFormat

    private var size = -1
    private var timeUs = -1L
    private var isKey = false

    init {
        extractor.setDataSource(path)
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)
                ?.startsWith("audio/") == true
        } ?: throw IllegalStateException("No audio track in rendered audio")
        extractor.selectTrack(track)
        format = extractor.getTrackFormat(track)
    }

    /** Ensures a sample is loaded. False at end of stream. */
    fun hasSample(): Boolean {
        if (size >= 0) return true
        buffer.clear()
        val n = extractor.readSampleData(buffer, 0)
        if (n < 0) return false
        size = n
        timeUs = extractor.sampleTime
        isKey = extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
        return true
    }

    val pendingUs: Long get() = timeUs

    /** Writes the loaded sample and advances. */
    fun writeTo(muxer: MediaMuxer, trackIndex: Int) {
        if (size < 0) return
        buffer.position(0)
        buffer.limit(size)
        info.set(0, size, timeUs, if (isKey) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
        muxer.writeSampleData(trackIndex, buffer, info)
        extractor.advance()
        size = -1
    }

    fun release() {
        runCatching { extractor.release() }
    }
}
