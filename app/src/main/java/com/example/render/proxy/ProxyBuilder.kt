package com.example.render.proxy

import android.content.Context
import android.media.MediaCodecInfo
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.example.model.MediaAsset
import com.example.model.MediaType
import java.io.File
import kotlin.math.min

/**
 * Builds proxies in the background, one at a time. Must be used from the main thread.
 *  - SCRUB: every video gets one. H.264, 240p short side, ten frames a second, every frame a
 *    keyframe, no audio. Feeds the timeline filmstrip.
 *  - PLAY: every video gets this edit proxy. H.264 with audio, 540p on the short side (432p for
 *    files the profiler found heavy for this device), at most 30 frames a second, and a keyframe
 *    every quarter of a second. Ordinary files keep a keyframe only every second or more, so
 *    every seek, every clip parked ready for a cut and every resync while playing has to decode
 *    up to a second of frames nobody sees; with several layers that work piles up on the decoder
 *    and shows as stalls. Here any frame is at most a few frames away. Playback always uses it;
 *    the original is shown only while paused, and is what export will read.
 *  - SEEKABLE: a stream-copied remux at source geometry for files that cannot be seeked
 *    exactly (fragmented MP4s, content streams). Built on demand, ahead of other jobs.
 *
 * One job at a time, scrub proxies first (they are quick and make dragging smooth for every
 * clip). `content://` is passed to the Transformer as a Uri directly: nothing parses `.path`
 * or checks `File.exists()` to decide whether a proxy is possible.
 *
 * Retries escalate: allow software decoders → smaller picture → software encoder → drop audio.
 * Backoff up to 60 s; after [MAX_ATTEMPTS] tries the job is given up (and a sentinel recorded
 * in [ProxyStore] naming, so it is not retried every open) — playback then falls back to the
 * original. Nothing loops forever.
 *
 * Adapted from the graden reference (`.graden/.../ProxyBuilder.kt`), which never gives up;
 * the give-up policy here is the cut-waiver design's.
 */
@OptIn(UnstableApi::class)
class ProxyBuilder(
    private val context: Context,
    private val onReady: (assetId: String, kind: ProxyStore.Kind, path: String) -> Unit,
    /** Current job as (assetId, kind, percent); assetId is "" when idle. */
    private val onJob: (assetId: String, kind: ProxyStore.Kind?, percent: Int) -> Unit,
    /** A job did not finish and will be tried again: (assetId, kind, attempt, why). */
    private val onRetry: (assetId: String, kind: ProxyStore.Kind, attempt: Int, reason: String) -> Unit,
    /** Hardware codecs ran short: the editor should let go of the ones it is not using right now. */
    private val onCodecPressure: () -> Unit,
    /**
     * Resolves the PLAY proxy short side for an asset. Default: the device tier. The app passes
     * one that honours the user's Proxy Ratio setting so the viewport panel actually changes
     * what gets built.
     */
    private val playSideProvider: (MediaAsset) -> Int = { a -> DeviceProfiler.proxyShortSide(a.tier) },
) {
    private class Job(val asset: MediaAsset, val kind: ProxyStore.Kind, val attempt: Int = 0, val noAudio: Boolean = false)

    /** How a try is made. Later attempts trade a little speed or size for whatever works on this phone right now. */
    private class Strategy(val noAudio: Boolean, val shortSide: Int?, val decoderFallback: Boolean, val softwareEncoderFirst: Boolean)

    private fun strategyFor(job: Job): Strategy {
        val level = if (job.attempt == 0) 0 else 1 + (job.attempt - 1) % 5
        // Sound is dropped only when it is known to be the problem (or for the scrub proxy, which never has it).
        val noAudio = job.noAudio || job.kind == ProxyStore.Kind.SCRUB
        return when (level) {
            0, 1 -> Strategy(noAudio, null, false, false)            // as designed (1: again, after codecs were freed)
            2 -> Strategy(noAudio, null, true, false)               // software decoders allowed as a fallback
            3 -> Strategy(noAudio, 432, true, false)                // a smaller picture is lighter on every codec
            4 -> Strategy(noAudio, 432, true, true)                 // the software encoder first
            else -> Strategy(true, 360, true, true)                 // the lightest form that still serves playback
        }
    }

    /** No job starts before this time: after a codec shortage the whole queue waits, instead of failing in a row. */
    private var pausedUntil = 0L

    private val dir: File = ProxyStore.dir(context.filesDir)
    private val queue = ArrayDeque<Job>()
    private val main = Handler(Looper.getMainLooper())
    private var current: Transformer? = null
    private var currentJob: Job? = null
    private val progress = ProgressHolder()

    /** The play-proxy short side for [a]: the app setting if provided, else its device tier. */
    private fun playShortSide(a: MediaAsset): Int = playSideProvider(a)

    init {
        // Proxies made with earlier settings carry another revision in their name; they are no
        // longer used, so reclaim the space. A previous short-side play proxy stays until its
        // replacement is ready, so playback never falls back to the heavy original meanwhile.
        dir.listFiles()?.forEach { f ->
            val keep = "_r${ProxyStore.REVISION}_s" in f.name || "_e${ProxyStore.PLAY_REVISION}_p" in f.name || "_seek." in f.name
            if (!keep) f.delete()
        }
    }

    /**
     * Queues whatever [a] still needs; proxies that already exist are reported straight away.
     * [clipByClip] (an import) keeps the file's two proxies together at the end of the queue,
     * so each clip is finished before the next starts.
     */
    fun enqueue(a: MediaAsset, clipByClip: Boolean = false) {
        if (a.type != MediaType.VIDEO) return
        enqueue(a, ProxyStore.Kind.SCRUB, clipByClip)
        if (DeviceProfiler.needsPlayProxy(a)) enqueue(a, ProxyStore.Kind.PLAY, clipByClip)
        // A seekable copy made earlier is picked up again.
        ProxyStore.existing(dir, a.id, a.durationMs, ProxyStore.Kind.SEEKABLE, playShortSide(a))
            ?.let { onReady(a.id, ProxyStore.Kind.SEEKABLE, it.absolutePath) }
    }

    /**
     * For a file that cannot be seeked (some fragmented MP4s): rewrites it into an ordinary MP4.
     * The picture and sound are copied as they are, not re-encoded, so nothing is lost; it goes
     * ahead of other jobs.
     */
    fun makeSeekable(a: MediaAsset) {
        ProxyStore.existing(dir, a.id, a.durationMs, ProxyStore.Kind.SEEKABLE, playShortSide(a))?.let {
            onReady(a.id, ProxyStore.Kind.SEEKABLE, it.absolutePath)
            return
        }
        fun same(j: Job?) = j != null && j.asset.id == a.id && j.kind == ProxyStore.Kind.SEEKABLE
        if (same(currentJob) || queue.any { same(it) }) return
        queue.addFirst(Job(a, ProxyStore.Kind.SEEKABLE))
        pump()
    }

    private fun enqueue(a: MediaAsset, kind: ProxyStore.Kind, clipByClip: Boolean) {
        ProxyStore.existing(dir, a.id, a.durationMs, kind, playShortSide(a))?.let {
            onReady(a.id, kind, it.absolutePath)
            return
        }
        fun same(j: Job?) = j != null && j.asset.id == a.id && j.kind == kind
        if (same(currentJob) || queue.any { same(it) }) return
        // Scrub proxies first: they are quick and make the timeline smooth for every clip.
        if (kind == ProxyStore.Kind.SCRUB && !clipByClip) {
            val at = queue.indexOfFirst { it.kind == ProxyStore.Kind.PLAY }
            queue.add(if (at < 0) queue.size else at, Job(a, kind))
        } else queue.addLast(Job(a, kind))
        pump()
    }

    /**
     * While held (the export screen is open or an export runs) no proxy is made: an export needs
     * every hardware codec the phone has, and a proxy job running beside a 4K export can leave it
     * without one. The job that was running is put back at the front of the queue and starts
     * again when the hold ends.
     */
    var held = false
        set(v) {
            if (field == v) return
            field = v
            if (v) {
                val j = currentJob
                if (j != null) {
                    current?.cancel()
                    currentTmp?.delete()
                    current = null
                    currentJob = null
                    queue.addFirst(j)
                    onJob("", null, 0)
                }
            } else pump()
        }

    private fun pump() {
        if (current != null || held) return
        val wait = pausedUntil - android.os.SystemClock.uptimeMillis()
        if (wait > 0) {
            main.removeCallbacks(pumpLater)
            main.postDelayed(pumpLater, wait)
            return
        }
        val job = queue.removeFirstOrNull()
        if (job == null) {
            onJob("", null, 0)
            return
        }
        try {
            start(job)
        } catch (e: Exception) {
            // Even a failure to set the job up is only a reason to try again.
            retry(job, "setup: ${e.message}", resource = true)
        }
    }

    private val pumpLater = Runnable { pump() }

    /** Whether the hardware H.264 encoder (the one a proxy gets) can hold a constant bitrate. */
    private val cbrH264: Boolean by lazy {
        runCatching {
            android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).codecInfos
                .filter { it.isEncoder && it.supportedTypes.any { t -> t.equals(MimeTypes.VIDEO_H264, true) } && (android.os.Build.VERSION.SDK_INT < 29 || it.isHardwareAccelerated) }
                .firstOrNull()?.getCapabilitiesForType(MimeTypes.VIDEO_H264)?.encoderCapabilities
                ?.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)
        }.getOrNull() ?: false
    }

    private fun start(job: Job) {
        val a = job.asset
        var out = ProxyStore.fileFor(dir, a.id, a.durationMs, job.kind, playShortSide(a))
        val tmp = ProxyStore.tmpFor(out)
        tmp.delete()
        currentTmp = tmp
        expectedBytes = 0L
        // Proxies come first: before every job the editor lets go of the codecs it is not showing, so this job has room
        // and is not the one the system takes them back from halfway through.
        onCodecPressure()
        val listener = object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                if (tmp.renameTo(out) && out.length() > 0) {
                    onReady(a.id, job.kind, out.absolutePath)
                    next()
                } else {
                    tmp.delete()
                    current = null
                    currentJob = null
                    retry(job, "could not save the result", resource = false)
                }
            }

            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                tmp.delete()
                current = null
                currentJob = null
                val code = exportException.errorCode
                android.util.Log.w("ProxyBuilder", "${job.kind} try ${job.attempt + 1} failed for ${a.name}: ${exportException.errorCodeName} ${exportException.message}")
                // A sound format with no decoder on this phone (Dolby TrueHD, say): carry on with the picture alone.
                val audioProblem = exportException.message?.contains("AudioDecoder") == true || exportException.message?.contains("audio/") == true
                if (audioProblem && job.kind == ProxyStore.Kind.PLAY && !job.noAudio) {
                    queue.addFirst(Job(a, job.kind, job.attempt, noAudio = true))
                    pump()
                    return
                }
                // Codecs that could not be created or were taken away mean the hardware is busy, not that the file is bad.
                val resource = code == ExportException.ERROR_CODE_DECODER_INIT_FAILED || code == ExportException.ERROR_CODE_ENCODER_INIT_FAILED ||
                    code == ExportException.ERROR_CODE_DECODING_FAILED || code == ExportException.ERROR_CODE_ENCODING_FAILED ||
                    code == ExportException.ERROR_CODE_UNSPECIFIED
                retry(job, exportException.errorCodeName, resource)
            }
        }
        if (job.kind == ProxyStore.Kind.SEEKABLE) {
            val t = Transformer.Builder(context).addListener(listener).build()
            current = t
            currentJob = job
            t.start(EditedMediaItem.Builder(MediaItem.fromUri(Uri.parse(a.uriString))).build(), tmp.absolutePath)
            poll()
            return
        }
        val st = strategyFor(job)
        val designed = if (job.kind == ProxyStore.Kind.SCRUB) ProxyStore.SCRUB_SHORT_SIDE else playShortSide(a)
        val target = min(designed, st.shortSide ?: designed)
        val (outW, outH) = ProxyStore.outputSize(a.width, a.height, job.kind, target)
        // The two proxies together are budgeted at about 500 MB per hour of footage:
        //  - scrub: every frame a keyframe, which is costly, so it is small and keeps only [ProxyStore.SCRUB_FPS]
        //    frames a second. That is still a new picture every tenth of a second while dragging.
        //  - play: ordinary H.264 at no more than 30 frames a second, with its sound at a modest rate.
        val scrub = job.kind == ProxyStore.Kind.SCRUB
        val fps = if (scrub) ProxyStore.SCRUB_FPS else ProxyStore.PLAY_MAX_FPS
        val settings = VideoEncoderSettings.Builder()
        if (scrub) settings.setBitrate((outW * outH * fps * 0.35f).toInt().coerceIn(200_000, 600_000)).setiFrameIntervalSeconds(0f)
        // Constant bitrate: left to itself the phone's encoder ignores a low target and spends about 1 Mbps anyway.
        // The short keyframe interval costs some size; the bitrate is raised a little to keep the picture as clean.
        // Where the phone's H.264 encoder has no constant-bitrate mode (MediaTek's, for one), variable: asked for a mode
        // it does not have, it refuses the job outright.
        else settings.setBitrate((outW * outH * fps * 0.062f).toInt().coerceIn(400_000, 1_400_000)).setiFrameIntervalSeconds(ProxyStore.PLAY_KEYFRAME_S)
            .setBitrateMode(if (cbrH264) MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR else MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
        val effects = ArrayList<Effect>()
        effects += Presentation.createForHeight(outH)
        val videoBps = if (scrub) (outW * outH * fps * 0.35f).toLong().coerceIn(200_000, 600_000) else (outW * outH * fps * 0.062f).toLong().coerceIn(400_000, 1_400_000)
        expectedBytes = (videoBps + if (scrub || st.noAudio) 0 else 96_000) * (a.durationMs * 1000L) / 8_000_000L
        val item = EditedMediaItem.Builder(MediaItem.fromUri(Uri.parse(a.uriString)))
            .setRemoveAudio(scrub || st.noAudio)
            .setEffects(Effects(emptyList(), effects))
            .build()
        val composition = Composition.Builder(EditedMediaItemSequence.Builder(item).build())
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .build()
        val encoders = DefaultEncoderFactory.Builder(context)
            .setRequestedVideoEncoderSettings(settings.build())
            .setRequestedAudioEncoderSettings(AudioEncoderSettings.Builder().setBitrate(96_000).build())
            .setEnableFallback(true)
        if (st.softwareEncoderFirst) encoders.setVideoEncoderSelector { mime ->
            // Software encoders (c2.android / OMX.google) ahead of the hardware ones, which may all be busy.
            val all = androidx.media3.transformer.EncoderUtil.getSupportedEncoders(mime)
            com.google.common.collect.ImmutableList.copyOf(all.sortedBy { info -> if (info.name.startsWith("c2.android") || info.name.startsWith("OMX.google")) 0 else 1 })
        }
        val builder = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setEncoderFactory(encoders.build())
            .addListener(listener)
        if (st.decoderFallback) builder.setAssetLoaderFactory(
            androidx.media3.transformer.DefaultAssetLoaderFactory(
                context,
                androidx.media3.transformer.DefaultDecoderFactory.Builder(context).setEnableDecoderFallback(true).build(),
                androidx.media3.common.util.Clock.DEFAULT,
                null,
            )
        )
        val t = builder.build()
        current = t
        currentJob = job
        t.start(composition, tmp.absolutePath)
        poll()
    }

    /**
     * Puts [job] back at the front, to be tried again with the next strategy. When codecs ran
     * short, the editor is asked to free the ones it is not using and the whole queue waits a
     * little (longer each time, at most a minute), so jobs never fail one after another while
     * the hardware is busy. After [MAX_ATTEMPTS] tries the job is given up: a sentinel file is
     * recorded so it is not retried every open, and playback falls back to the original.
     */
    private fun retry(job: Job, reason: String, resource: Boolean) {
        if (job.attempt + 1 >= MAX_ATTEMPTS) {
            android.util.Log.w("ProxyBuilder", "giving up on ${job.kind} for ${job.asset.name} after ${job.attempt + 1} tries: $reason")
            sentinelFor(job).writeText(reason)
            onJob("", null, 0)
            pump()
            return
        }
        val nextTry = Job(job.asset, job.kind, job.attempt + 1, job.noAudio)
        onRetry(job.asset.id, job.kind, nextTry.attempt, reason)
        if (resource) onCodecPressure()
        val backoff = (2_000L shl min(job.attempt, 5)).coerceAtMost(60_000L)
        pausedUntil = android.os.SystemClock.uptimeMillis() + backoff
        queue.addFirst(nextTry)
        pump()
    }

    /** Sentinel recording that a proxy was given up on, so it is not retried every open. */
    private fun sentinelFor(job: Job): File =
        File(dir, ProxyStore.fileFor(dir, job.asset.id, job.asset.durationMs, job.kind, playShortSide(job.asset)).name + ".failed")

    /** True when a job for this asset/kind was given up on and should not be re-queued. */
    fun isGivenUp(assetId: String, durationMs: Long, kind: ProxyStore.Kind, playShortSide: Int): Boolean =
        File(dir, ProxyStore.fileFor(dir, assetId, durationMs, kind, playShortSide).name + ".failed").exists()

    /** Drops every job for these assets, stopping the one running now if it is theirs. */
    fun cancel(assetIds: Set<String>) {
        queue.removeAll { it.asset.id in assetIds }
        val j = currentJob ?: return
        if (j.asset.id !in assetIds) return
        current?.cancel()
        currentTmp?.delete()
        next()
    }

    private fun next() {
        current = null
        currentJob = null
        pump()
    }

    private fun poll() {
        val t = current ?: return
        val job = currentJob ?: return
        // Some ways of converting (with software decoders, for one) report no progress at all; then it is judged by how
        // much of the expected file has been written, so a running job never shows a frozen 0%.
        val pct = if (t.getProgress(progress) == Transformer.PROGRESS_STATE_AVAILABLE) progress.progress
        else if (expectedBytes > 0) (currentTmp?.length() ?: 0L).times(100).div(expectedBytes).toInt().coerceIn(0, 99)
        else 0
        onJob(job.asset.id, job.kind, pct)
        main.postDelayed(::poll, 500)
    }

    /** The file being written and roughly how big it will be, for the progress estimate. */
    private var currentTmp: File? = null
    private var expectedBytes = 0L

    fun release() {
        queue.clear()
        current?.cancel()
        current = null
        main.removeCallbacksAndMessages(null)
    }

    companion object {
        /** Tries before giving up and recording a sentinel. Each try escalates the strategy. */
        const val MAX_ATTEMPTS = 8
    }
}

