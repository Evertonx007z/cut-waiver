package com.example.render.export

import android.content.Context
import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import com.example.engine.MediaPipeline
import com.example.model.AppSettings
import com.example.model.ExportSettings
import com.example.model.ExportStatus
import com.example.model.GradenProject
import com.example.model.ResolutionPreset
import com.example.model.VideoCodecOption
import com.example.render.RenderMath
import com.example.render.RenderProject
import java.io.File
import java.nio.ByteBuffer

/**
 * Renders an export frame by frame: audio through the existing Media3 DSP pipeline, picture
 * through the [Compositor] the preview shares its shaders and layer maths with.
 *
 * The whole job runs on one looper thread. Frames are produced on the export frame grid
 * (`1/fps`), rendered into the encoder's input surface, and muxed together with the audio samples
 * in presentation-time order. Editing the project during a job cannot change the output: the
 * snapshot is frozen before the first frame.
 */
class ExportEngine(private val context: Context) {

    @Volatile private var cancelled = false

    /** Starts the job. The returned lambda cancels it; the output file is deleted on cancel. */
    fun start(
        project: GradenProject,
        settings: ExportSettings,
        appSettings: AppSettings = MediaPipeline.loadSettings(context),
        onStatus: (ExportStatus) -> Unit
    ): () -> Unit {
        cancelled = false
        if (settings.format.extension != "mp4") {
            onStatus(
                ExportStatus.Failed(
                    "MOV export is not available yet. Choose MP4 — a .mov container needs a " +
                        "real QuickTime muxer, not an MP4 file with a different extension."
                )
            )
            return {}
        }

        val outDir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir,
            "Cut Waiver"
        ).apply { mkdirs() }
        val safeName = project.name.replace(Regex("[^A-Za-z0-9_-]"), "_")
            .ifBlank { "CutWaiver_Export" }
        val outFile = File(outDir, "${safeName}_${System.currentTimeMillis() % 10000}.mp4")

        val rawW = if (settings.resolutionPreset == ResolutionPreset.TIMELINE) {
            project.width
        } else {
            settings.effectiveWidth
        }
        val rawH = if (settings.resolutionPreset == ResolutionPreset.TIMELINE) {
            project.height
        } else {
            settings.effectiveHeight
        }
        val outW = (rawW.coerceAtLeast(16) and 1.inv()).coerceAtLeast(16)
        val outH = (rawH.coerceAtLeast(16) and 1.inv()).coerceAtLeast(16)
        val fps = settings.fps.coerceIn(1, 120)

        val thread = HandlerThread("render-export", android.os.Process.THREAD_PRIORITY_DISPLAY)
        thread.start()
        Handler(thread.looper).post {
            try {
                run(project, settings, appSettings, outFile, outW, outH, fps, onStatus)
            } finally {
                thread.quitSafely()
            }
        }
        return { cancelled = true }
    }

    private fun run(
        project: GradenProject,
        settings: ExportSettings,
        appSettings: AppSettings,
        outFile: File,
        outW: Int,
        outH: Int,
        fps: Int,
        onStatus: (ExportStatus) -> Unit
    ) {
        // Freeze before anything heavy so the output is a snapshot of the project as it was.
        val snapshot = RenderProject.freeze(
            project = project,
            width = project.width,
            height = project.height,
            fps = fps
        )

        val audioFile = File(context.cacheDir, "export_audio_${System.currentTimeMillis()}.m4a")
        var audio: AudioReader? = null
        var encoder: VideoEncoder? = null
        var egl: com.example.render.gl.EglCore? = null
        var compositor: Compositor? = null
        var surface: android.opengl.EGLSurface? = null
        var muxer: MediaMuxer? = null
        var audioTrack = -1
        var videoTrack = -1

        try {
            onStatus(ExportStatus.Rendering(0, "Preparing audio…"))
            val composition = MediaPipeline.buildAudioComposition(context, project, settings)
            if (composition != null) {
                onStatus(ExportStatus.Rendering(1, "Mixing audio…"))
                val ok = ExportAudio.render(context, composition, audioFile, { progress ->
                    onStatus(ExportStatus.Rendering((1 + progress * 9 / 100).coerceIn(1, 10), "Mixing audio…"))
                }, { cancelled })
                if (cancelled) return
                if (!ok) {
                    onStatus(ExportStatus.Failed("Audio render failed. Try exporting without audio tracks."))
                    return
                }
                audio = runCatching { AudioReader(audioFile.absolutePath) }.getOrNull()
            }
            if (cancelled) return

            val mime = if (settings.codec == VideoCodecOption.H265) {
                MediaFormat.MIMETYPE_VIDEO_HEVC
            } else {
                MediaFormat.MIMETYPE_VIDEO_AVC
            }
            val enc = VideoEncoder(
                width = outW,
                height = outH,
                fps = fps,
                bitrate = settings.bitrateMbps.coerceIn(1, 200) * 1_000_000,
                mime = mime
            )
            encoder = enc
            enc.start()

            val core = com.example.render.gl.EglCore()
            egl = core
            val window = core.createWindowSurface(enc.inputSurface!!)
            surface = window
            core.makeCurrent(window)

            val comp = Compositor(context, core, project.width, project.height, outW, outH)
            compositor = comp

            val frameCount = snapshot.frameCount().coerceAtLeast(1L)
            val pending = ArrayDeque<Encoded>()
            fun startMuxer(videoFormat: MediaFormat) {
                if (muxer != null) return
                val m = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                videoTrack = m.addTrack(videoFormat)
                audioTrack = audio?.let { runCatching { m.addTrack(it.format) }.getOrNull() } ?: -1
                m.start()
                muxer = m
                for (sample in pending) {
                    drainAudio(audio, m, audioTrack, sample.ptsUs)
                    m.writeSampleData(videoTrack, ByteBuffer.wrap(sample.data), sample.info())
                }
                pending.clear()
            }

            fun writeSample(info: MediaCodec.BufferInfo, buffer: ByteBuffer) {
                val data = ByteArray(info.size)
                buffer.get(data)
                if (muxer == null) {
                    pending.addLast(Encoded(data, info.presentationTimeUs, info.flags))
                    return
                }
                val m = muxer ?: return
                drainAudio(audio, m, audioTrack, info.presentationTimeUs)
                m.writeSampleData(
                    videoTrack,
                    ByteBuffer.wrap(data),
                    MediaCodec.BufferInfo().apply {
                        set(0, data.size, info.presentationTimeUs, info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME)
                    }
                )
            }

            onStatus(ExportStatus.Rendering(10, "Encoding ${outW}×${outH}…"))
            // ETA from measured throughput: frames done vs wall time, exponentially smoothed so
            // a slow opening (decoder warm-up, first keyframe) does not inflate the estimate.
            val encodeStartNs = System.nanoTime()
            var smoothedMsPerFrame = 0.0
            for (n in 0 until frameCount) {
                if (cancelled) break
                val frameStartNs = System.nanoTime()
                val tMs = snapshot.frameTimeMs(n)
                val tUs = (n * 1_000_000L) / fps
                comp.render(RenderMath.layers(snapshot, tMs), tMs)
                core.setPresentationTime(window, tUs * 1000L)
                core.swapBuffers(window)
                enc.drain(0L, ::startMuxer) { info, buffer -> writeSample(info, buffer) }

                val frameMs = (System.nanoTime() - frameStartNs) / 1_000_000.0
                smoothedMsPerFrame = if (smoothedMsPerFrame == 0.0) frameMs
                    else smoothedMsPerFrame * 0.9 + frameMs * 0.1

                if (n % 8L == 0L || n == frameCount - 1) {
                    val pct = (10 + (n + 1) * 88L / frameCount).toInt().coerceIn(10, 98)
                    val remaining = frameCount - (n + 1)
                    val etaMs = if (remaining > 0 && smoothedMsPerFrame > 0.0) {
                        // ~2 s of final drain/mux time is not covered by the per-frame rate.
                        (smoothedMsPerFrame * remaining).toLong() + 2_000L
                    } else null
                    onStatus(
                        ExportStatus.Rendering(
                            pct,
                            "Encoding frame ${n + 1}/$frameCount",
                            etaMs
                        )
                    )
                }
            }

            if (cancelled) return

            enc.signalEndOfStream()
            val deadline = System.currentTimeMillis() + 30_000
            while (System.currentTimeMillis() < deadline) {
                val finished = enc.drain(10_000L, ::startMuxer) { info, buffer -> writeSample(info, buffer) }
                if (finished) break
            }

            muxer?.let { m ->
                drainAudio(audio, m, audioTrack, Long.MAX_VALUE)
                runCatching { m.stop() }
            }
            muxer = null

            if (!outFile.exists() || outFile.length() <= 0L) {
                onStatus(ExportStatus.Failed("Export produced an empty file."))
                return
            }
            val displayPath = MediaPipeline.publishExport(context, outFile, appSettings)
            onStatus(
                ExportStatus.Completed(
                    outputPath = displayPath,
                    fileSizeBytes = outFile.length(),
                    durationMs = frameCount * 1000L / fps
                )
            )
        } catch (t: Throwable) {
            if (!cancelled) {
                onStatus(ExportStatus.Failed(t.message ?: "Export failed"))
            }
        } finally {
            runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            audio?.release()
            audioFile.delete()
            runCatching { compositor?.release() }
            surface?.let { s -> egl?.destroySurface(s) }
            runCatching { encoder?.release() }
            runCatching { egl?.release() }
            if (cancelled) outFile.delete()
        }
    }

    private fun drainAudio(
        audio: AudioReader?,
        muxer: MediaMuxer,
        track: Int,
        upToUs: Long
    ) {
        if (audio == null || track < 0) return
        while (audio.hasSample() && audio.pendingUs <= upToUs) {
            audio.writeTo(muxer, track)
        }
    }

    private data class Encoded(val data: ByteArray, val ptsUs: Long, val flags: Int) {
        fun info(): MediaCodec.BufferInfo = MediaCodec.BufferInfo().apply {
            set(0, data.size, ptsUs, flags and MediaCodec.BUFFER_FLAG_KEY_FRAME)
        }
    }
}
