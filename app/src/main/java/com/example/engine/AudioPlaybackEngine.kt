package com.example.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.os.Process
import com.example.model.EffectType
import com.example.model.GradenProject
import com.example.model.MediaType
import com.example.model.TimelineClip
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Real-Time Stereo PCM Audio Mixer & Master Clock Engine.
 *
 * - Runs on a dedicated URGENT_AUDIO render loop isolated from UI & command execution.
 * - Parallel multi-thread decode pool (up to 3 concurrent tracks) caches 44.1kHz stereo PCM
 *   (WAV zero-codec fast path + MediaCodec resampler + content:// URI fallback).
 * - Mixes all unmuted active tracks simultaneously with per-clip & per-track Stereo Pan,
 *   19 DSP effects, 3-band EQ, Fades, Auto-Duck, Speed, Pitch, and Audio Transitions.
 */
class AudioPlaybackEngine {

    companion object {
        const val MIX_SAMPLE_RATE = 44100
        const val MIX_CHUNK_FRAMES = 882 // 20ms latency chunk
        private const val MAX_DECODED_SECONDS = 900
        private const val MAX_CACHED_AUDIO_CLIPS = 24
    }

    data class AudioMeterSnapshot(
        val trackLevels: Map<String, Pair<Float, Float>> = emptyMap(),
        val masterL: Float = 0f,
        val masterR: Float = 0f,
        val masterLufs: Float = -60f
    )

    private data class DecodedPcmAudio(
        val cacheKey: String,
        val stereoShorts: ShortArray, // interleaved stereo PCM16 at MIX_SAMPLE_RATE
        val frameCount: Int
    )

    private class ActiveClipMixerState(
        val chain: DspAudioEngine.ClipDspChain = DspAudioEngine.ClipDspChain(MIX_SAMPLE_RATE),
        var srcFrameCursor: Double = 0.0,
        var lastSyncedTimelineMs: Long = -1L
    )

    @Volatile private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private val audioExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread({
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO) }
            runnable.run()
        }, "CutWeaver-AudioCtrl")
    }

    private val decodeExecutor = Executors.newFixedThreadPool(3) { runnable ->
        Thread({
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO) }
            runnable.run()
        }, "CutWeaver-AudioDecode")
    }

    val audioDispatcher: CoroutineDispatcher = audioExecutor.asCoroutineDispatcher()

    private val pcmCacheLock = Any()
    private val pcmCache = object : LinkedHashMap<String, DecodedPcmAudio>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DecodedPcmAudio>?): Boolean {
            return size > MAX_CACHED_AUDIO_CLIPS
        }
    }
    private val decodingKeys = ConcurrentHashMap.newKeySet<String>()
    private val failCounts = ConcurrentHashMap<String, Int>()
    private val clipStates = ConcurrentHashMap<String, ActiveClipMixerState>()
    private val audioTrackLock = Any()

    @Volatile private var latestProject: GradenProject? = null
    @Volatile private var latestSoloClipId: String? = null
    @Volatile private var isPlayingFlag = false
    @Volatile private var currentMixTimelineMs: Double = 0.0
    @Volatile private var anchorTimelineMs: Long = 0L
    @Volatile private var anchorHeadFrames: Long = 0L
    @Volatile private var masterClockTimelineMs: Long = 0L
    @Volatile private var masterClockWallMs: Long = 0L

    private var audioTrack: AudioTrack? = null
    private val mixThreadActive = AtomicBoolean(false)
    private val clipBuf = FloatArray(MIX_CHUNK_FRAMES * 2)
    private val mixBuf = FloatArray(MIX_CHUNK_FRAMES * 2)
    private val outShortBuf = ShortArray(MIX_CHUNK_FRAMES * 2)
    private var meterEmitCounter = 0

    private val _meterSnapshot = MutableStateFlow(AudioMeterSnapshot())
    val meterSnapshot: StateFlow<AudioMeterSnapshot> = _meterSnapshot.asStateFlow()

    /**
     * Pre-warms PCM decode cache for imported/opened project audio clips before the user hits Play.
     */
    fun prefetchAudioUris(uris: List<String>) {
        uris.asSequence()
            .filter { it.isNotBlank() }
            .distinct()
            .take(24)
            .forEach { enqueueDecodeIfNeeded(it) }
    }

    /**
     * Enqueues PCM decoding for all given URIs and suspends until they are ready (or fail-capped)
     * so hitting Play outputs every track immediately with zero decode drop-in delay.
     */
    suspend fun awaitPrefetchAudioUris(uris: List<String>, timeoutMs: Long = 10_000L) {
        val clean = uris.asSequence().filter { it.isNotBlank() }.distinct().take(24).toList()
        if (clean.isEmpty()) return
        clean.forEach { enqueueDecodeIfNeeded(it) }
        val deadline = android.os.SystemClock.elapsedRealtime() + timeoutMs
        while (android.os.SystemClock.elapsedRealtime() < deadline) {
            val allDone = clean.all { key ->
                val cached = synchronized(pcmCacheLock) { pcmCache.containsKey(key) }
                val failed = (failCounts[key] ?: 0) >= 3
                val active = decodingKeys.contains(key)
                cached || failed || !active
            }
            if (allDone) break
            kotlinx.coroutines.delay(35L)
        }
    }

    /**
     * Non-blocking lock-free master clock reader so the ViewModel playback loop never stalls behind blocking AudioTrack.write().
     */
    fun sampleMasterClockNow(project: GradenProject? = null, soloClipId: String? = null): Long? {
        if (project != null) latestProject = project
        if (soloClipId != null) latestSoloClipId = soloClipId
        if (!isPlayingFlag) return null
        val baseHead = anchorHeadFrames
        val playedFrames = (readSafeHeadFrames() - baseHead).coerceAtLeast(0L)
        if (playedFrames > 0L) {
            return anchorTimelineMs + (playedFrames * 1000L / MIX_SAMPLE_RATE)
        }
        // AudioTrack can take a short moment to present its first buffer. Hold the timeline at
        // the playhead until the hardware confirms that samples have actually left the device.
        return anchorTimelineMs
    }

    suspend fun syncAndSampleMasterClock(
        project: GradenProject,
        expectedPlayheadMs: Long,
        isPlaying: Boolean,
        soloClipId: String? = null,
        forceSeek: Boolean = false
    ): Long? {
        if (isPlaying && !forceSeek && isPlayingFlag) {
            return sampleMasterClockNow(project, soloClipId)
        }
        return withContext(audioDispatcher) {
            syncInternal(project, expectedPlayheadMs, isPlaying, soloClipId, forceSeek)
        }
    }

    fun syncPlayback(
        project: GradenProject,
        playheadMs: Long,
        isPlaying: Boolean,
        soloClipId: String? = null,
        forceSeek: Boolean = false
    ) {
        audioExecutor.execute {
            syncInternal(project, playheadMs, isPlaying, soloClipId, forceSeek)
        }
    }

    private fun syncInternal(
        project: GradenProject,
        playheadMs: Long,
        isPlaying: Boolean,
        soloClipId: String?,
        forceSeek: Boolean
    ): Long? {
        latestProject = project
        latestSoloClipId = soloClipId

        // Trigger async lookahead decode for any clips within 8s of playhead
        prefetchNearbyAudio(project, playheadMs)

        if (!isPlaying) {
            if (isPlayingFlag) pauseAllInternal()
            currentMixTimelineMs = playheadMs.toDouble()
            masterClockTimelineMs = playheadMs
            masterClockWallMs = 0L
            return null
        }

        ensureAudioTrackStarted()
        val wasStopped = !isPlayingFlag
        isPlayingFlag = true

        if (wasStopped || forceSeek || abs(currentMixTimelineMs - playheadMs.toDouble()) > 450.0) {
            failCounts.clear()
            if (forceSeek) {
                synchronized(audioTrackLock) {
                    runCatching {
                        audioTrack?.let { t ->
                            t.pause()
                            t.flush()
                            t.play()
                        }
                    }
                }
            }
            currentMixTimelineMs = playheadMs.toDouble()
            anchorTimelineMs = playheadMs
            anchorHeadFrames = readSafeHeadFrames()
            masterClockTimelineMs = playheadMs
            masterClockWallMs = android.os.SystemClock.elapsedRealtime()
            clipStates.values.forEach { state ->
                state.chain.reset()
                state.lastSyncedTimelineMs = -1L
            }
        }

        // Start dedicated urgent-audio writer thread isolated from audioExecutor command queue
        startMixThreadIfNeeded()

        return sampleMasterClockNow() ?: currentMixTimelineMs.toLong()
    }

    private fun startMixThreadIfNeeded() {
        if (mixThreadActive.compareAndSet(false, true)) {
            Thread({
                runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO) }
                try {
                    while (isPlayingFlag) {
                        val project = latestProject
                        if (project != null) {
                            renderOneChunk(project, latestSoloClipId)
                        } else {
                            runCatching { Thread.sleep(15L) }
                        }
                    }
                } finally {
                    mixThreadActive.set(false)
                    if (isPlayingFlag) {
                        startMixThreadIfNeeded()
                    }
                }
            }, "CutWeaver-AudioMaster").apply {
                priority = Thread.MAX_PRIORITY
                isDaemon = true
                start()
            }
        }
    }

    private fun renderOneChunk(project: GradenProject, soloClipId: String?) {
        val track = synchronized(audioTrackLock) { audioTrack } ?: run {
            runCatching { Thread.sleep(20L) }
            return
        }
        val chunkTimelineStartMs = currentMixTimelineMs
        val chunkDurationMs = (MIX_CHUNK_FRAMES * 1000.0) / MIX_SAMPLE_RATE
        val chunkTimelineEndMs = chunkTimelineStartMs + chunkDurationMs
        val chunkTimelineMidMs = (chunkTimelineStartMs + chunkDurationMs * 0.5).toLong()

        val trackMap = project.tracks.associateBy { it.id }
        val anyTrackSolo = project.tracks.any { it.isSolo }
        val linkedAudioGroupIds = project.clips
            .asSequence()
            .filter { it.type == MediaType.AUDIO && !it.linkedGroupId.isNullOrBlank() }
            .mapNotNull { it.linkedGroupId }
            .toHashSet()
        val linkedVideoClipByGroupId = project.clips
            .asSequence()
            .filter { it.type == MediaType.VIDEO && !it.linkedGroupId.isNullOrBlank() }
            .associateBy { it.linkedGroupId!! }

        val activeClips = project.clips.filter { clip ->
            val tr = trackMap[clip.trackId]
            val ownsAudio = clip.type == MediaType.AUDIO ||
                (clip.type == MediaType.VIDEO && (clip.linkedGroupId == null || clip.linkedGroupId !in linkedAudioGroupIds))
            val hasAudio = clip.uriString.isNotBlank() && ownsAudio
            val linkedVClip = clip.linkedGroupId?.let { linkedVideoClipByGroupId[it] }
            val linkedVTrack = linkedVClip?.let { trackMap[it.trackId] }
            val isMutedByTrack = tr?.isMuted == true || (clip.type == MediaType.AUDIO && linkedVTrack?.isMuted == true)
            val blockedByTrackSolo = anyTrackSolo && (tr?.isSolo != true) && (linkedVTrack?.isSolo != true)
            val blockedBySolo = soloClipId != null && clip.id != soloClipId
            val overlapsChunk = chunkTimelineEndMs > clip.startTimeMs.toDouble() && chunkTimelineStartMs < clip.endTimeMs.toDouble()
            hasAudio && overlapsChunk && !clip.muted && !isMutedByTrack && !blockedByTrackSolo && !blockedBySolo
        }

        val keepIds = activeClips.map { it.id }.toSet()
        clipStates.keys.filter { it !in keepIds }.forEach { clipStates.remove(it) }

        mixBuf.fill(0f)

        val anyDialogueActive = activeClips.any { c ->
            c.effects.any { it.enabled && it.type == EffectType.VOICE_ISOLATION }
        }
        val trackPeakMap = HashMap<String, Pair<Float, Float>>()
        val frameMsStep = 1000.0 / MIX_SAMPLE_RATE

        for (clip in activeClips) {
            val cacheKey = clip.uriString
            val decoded = synchronized(pcmCacheLock) { pcmCache[cacheKey] }
            if (decoded == null) {
                enqueueDecodeIfNeeded(cacheKey)
                continue
            }
            if (decoded.frameCount <= 0) continue

            val state = clipStates.getOrPut(clip.id) { ActiveClipMixerState() }
            val speed = clip.speed.coerceIn(0.25f, 2.5f)
            val pitchMult = 2.0.pow((clip.pitchSemitones / 12.0)).toFloat().coerceIn(0.5f, 2.0f)
            val stepPerMixSample = speed * pitchMult

            val clipLocalMsAtStart = (chunkTimelineStartMs - clip.startTimeMs).coerceAtLeast(0.0)
            val expectedSrcMs = clip.trimStartMs + (chunkTimelineStartMs - clip.startTimeMs) * speed
            val expectedSrcFrame = (expectedSrcMs * MIX_SAMPLE_RATE) / 1000.0

            if (state.lastSyncedTimelineMs < 0L || abs(state.srcFrameCursor - expectedSrcFrame) > MIX_SAMPLE_RATE * 0.08) {
                state.srcFrameCursor = expectedSrcFrame
            }
            state.lastSyncedTimelineMs = chunkTimelineMidMs

            val maxSourceFrame = (((clip.trimStartMs + (clip.durationMs * speed).toLong())
                .coerceAtMost(decoded.frameCount * 1000L / MIX_SAMPLE_RATE)) * MIX_SAMPLE_RATE / 1000.0)
                .coerceIn(0.0, (decoded.frameCount - 1).coerceAtLeast(0).toDouble())

            var cursor = state.srcFrameCursor
            val pcm = decoded.stereoShorts
            val maxIdx = (decoded.frameCount - 1).coerceAtLeast(0)

            for (f in 0 until MIX_CHUNK_FRAMES) {
                val frameTimelineMs = chunkTimelineStartMs + f * frameMsStep
                val insideClipSpan = frameTimelineMs >= clip.startTimeMs.toDouble() && frameTimelineMs < clip.endTimeMs.toDouble()
                if (!insideClipSpan || cursor < 0.0 || cursor >= maxSourceFrame || cursor >= maxIdx) {
                    clipBuf[f * 2] = 0f
                    clipBuf[f * 2 + 1] = 0f
                } else {
                    val i0 = cursor.toInt().coerceIn(0, maxIdx)
                    val i1 = (i0 + 1).coerceAtMost(maxIdx)
                    val frac = (cursor - i0).toFloat()
                    val l0 = pcm[i0 * 2].toFloat() / 32768f
                    val r0 = pcm[i0 * 2 + 1].toFloat() / 32768f
                    val l1 = pcm[i1 * 2].toFloat() / 32768f
                    val r1 = pcm[i1 * 2 + 1].toFloat() / 32768f
                    clipBuf[f * 2] = l0 + (l1 - l0) * frac
                    clipBuf[f * 2 + 1] = r0 + (r1 - r0) * frac
                }
                cursor += stepPerMixSample
            }
            state.srcFrameCursor = cursor

            state.chain.processInterleavedStereo(
                samples = clipBuf,
                frameCount = MIX_CHUNK_FRAMES,
                clip = clip,
                clipLocalStartMs = clipLocalMsAtStart.toLong(),
                anyDialogueActive = anyDialogueActive
            )

            // Apply per-clip Stereo Pan + Fairlight track fader & constant-power pan
            val tr = trackMap[clip.trackId]
            val linkedVTrack = if (clip.type == MediaType.AUDIO && !clip.linkedGroupId.isNullOrBlank()) {
                linkedVideoClipByGroupId[clip.linkedGroupId]?.let { trackMap[it.trackId] }
            } else null
            val linkedVol = linkedVTrack?.volume?.coerceIn(0f, 2.5f) ?: 1f
            val trVol = (tr?.volume ?: 1f).coerceIn(0f, 2.5f) * linkedVol
            val combinedPan = (clip.pan + (tr?.pan ?: 0f)).coerceIn(-1f, 1f)
            val panAngle = (combinedPan + 1f) * (PI * 0.25)
            val gainL = trVol * cos(panAngle).toFloat() * 1.4142135f
            val gainR = trVol * sin(panAngle).toFloat() * 1.4142135f

            var trPeakL = trackPeakMap[clip.trackId]?.first ?: 0f
            var trPeakR = trackPeakMap[clip.trackId]?.second ?: 0f
            for (f in 0 until MIX_CHUNK_FRAMES) {
                val sl = clipBuf[f * 2] * gainL
                val sr = clipBuf[f * 2 + 1] * gainR
                trPeakL = max(trPeakL, abs(sl))
                trPeakR = max(trPeakR, abs(sr))
                mixBuf[f * 2] += sl
                mixBuf[f * 2 + 1] += sr
            }
            trackPeakMap[clip.trackId] = trPeakL.coerceIn(0f, 1.2f) to trPeakR.coerceIn(0f, 1.2f)
        }

        val masterGain = project.masterVolume.coerceIn(0f, 2.5f)
        val ceiling = LoudnessNormalizer.ceilingLinear(project.masterPlatformTarget)
        var masterPeakL = 0f
        var masterPeakR = 0f
        for (f in 0 until MIX_CHUNK_FRAMES) {
            val l = LoudnessNormalizer.applyCeiling(mixBuf[f * 2] * masterGain, ceiling)
            val r = LoudnessNormalizer.applyCeiling(mixBuf[f * 2 + 1] * masterGain, ceiling)
            mixBuf[f * 2] = l
            mixBuf[f * 2 + 1] = r
            masterPeakL = max(masterPeakL, abs(l))
            masterPeakR = max(masterPeakR, abs(r))
            val limL = if (l > 0.92f || l < -0.92f) tanh(l.toDouble()).toFloat() else l
            val limR = if (r > 0.92f || r < -0.92f) tanh(r.toDouble()).toFloat() else r
            outShortBuf[f * 2] = (limL * 32767f).toInt().coerceIn(-32768, 32767).toShort()
            outShortBuf[f * 2 + 1] = (limR * 32767f).toInt().coerceIn(-32768, 32767).toShort()
        }

        if (++meterEmitCounter % 3 == 0) {
            val lufs = LoudnessNormalizer.measureApproxLufs(mixBuf, MIX_CHUNK_FRAMES)
            _meterSnapshot.value = AudioMeterSnapshot(
                trackLevels = trackPeakMap,
                masterL = masterPeakL.coerceIn(0f, 1.2f),
                masterR = masterPeakR.coerceIn(0f, 1.2f),
                masterLufs = lufs
            )
        }

        val written = if (isPlayingFlag) {
            runCatching {
                track.write(outShortBuf, 0, outShortBuf.size, AudioTrack.WRITE_BLOCKING)
            }.getOrDefault(0)
        } else 0

        if (written <= 0) {
            runCatching { Thread.sleep(20L) }
        }
        currentMixTimelineMs += chunkDurationMs
        masterClockTimelineMs = currentMixTimelineMs.toLong()
        masterClockWallMs = android.os.SystemClock.elapsedRealtime()
        if (meterEmitCounter % 12 == 0) {
            prefetchNearbyAudio(project, masterClockTimelineMs)
        }
    }

    private fun prefetchNearbyAudio(project: GradenProject, playheadMs: Long) {
        val windowEnd = playheadMs + 8000L
        project.clips
            .filter {
                (it.type == MediaType.AUDIO || it.type == MediaType.VIDEO) &&
                    !it.muted &&
                    it.uriString.isNotBlank() &&
                    it.endTimeMs >= playheadMs &&
                    it.startTimeMs <= windowEnd
            }
            .forEach { clip ->
                enqueueDecodeIfNeeded(clip.uriString)
            }
    }

    private fun enqueueDecodeIfNeeded(uriString: String) {
        val alreadyCached = synchronized(pcmCacheLock) { pcmCache.containsKey(uriString) }
        val fails = failCounts[uriString] ?: 0
        if (alreadyCached || fails >= 3 || !decodingKeys.add(uriString)) return
        decodeExecutor.execute {
            try {
                val parsed = Uri.parse(uriString)
                val file = parsed.path?.let { File(it) }?.takeIf { it.exists() && it.length() > 44L }
                val decoded = when {
                    file != null && file.extension.equals("wav", ignoreCase = true) ->
                        decodeWavFile(uriString, file) ?: decodeWithMediaCodec(uriString, file, parsed)
                    file != null ->
                        decodeWithMediaCodec(uriString, file, parsed)
                    uriString.startsWith("content://") ->
                        decodeWithMediaCodec(uriString, null, parsed)
                    else -> null
                }
                if (decoded != null && decoded.frameCount > 0) {
                    synchronized(pcmCacheLock) { pcmCache[uriString] = decoded }
                    failCounts.remove(uriString)
                } else {
                    failCounts[uriString] = (failCounts[uriString] ?: 0) + 1
                }
            } catch (_: Throwable) {
                failCounts[uriString] = (failCounts[uriString] ?: 0) + 1
            } finally {
                decodingKeys.remove(uriString)
            }
        }
    }

    private fun decodeWavFile(cacheKey: String, file: File): DecodedPcmAudio? {
        val stereo = AudioDecoderSupport.decodeWavFileToStereo(file, MIX_SAMPLE_RATE, MAX_DECODED_SECONDS)
            ?: return null
        return DecodedPcmAudio(cacheKey, stereo, stereo.size / 2)
    }

    private fun decodeWithMediaCodec(cacheKey: String, file: File?, uri: Uri): DecodedPcmAudio? {
        val ctx = appContext
        val platformDecoded = decodeUsingExtractor(
            cacheKey = cacheKey,
            extractor = AudioDecoderSupport.openPlatformExtractor(file, uri, ctx)
        )
        if (platformDecoded != null && platformDecoded.frameCount > 0) return platformDecoded
        return decodeUsingExtractor(
            cacheKey = cacheKey,
            extractor = AudioDecoderSupport.openMedia3Extractor(file, uri, ctx)
        )
    }

    private fun decodeUsingExtractor(
        cacheKey: String,
        extractor: AudioContainerExtractor?
    ): DecodedPcmAudio? {
        if (extractor == null) return null
        var codec: MediaCodec? = null
        return try {
            val (_, format) = AudioDecoderSupport.selectFirstAudioTrack(extractor) ?: return null
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null

            var channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
            } else 2
            var sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
            } else MIX_SAMPLE_RATE
            var encoding = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                format.getInteger(MediaFormat.KEY_PCM_ENCODING)
            } else AudioFormat.ENCODING_PCM_16BIT

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val resampler = AudioDecoderSupport.SlabbedStereoResampler(MIX_SAMPLE_RATE, MAX_DECODED_SECONDS)
            val info = MediaCodec.BufferInfo()
            var inDone = false
            var outDone = false
            var idle = 0

            while (!outDone && !resampler.isFull && idle < 180) {
                var progressed = false
                if (!inDone) {
                    val inIdx = codec.dequeueInputBuffer(8_000L)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)
                        if (buf != null) {
                            val sz = extractor.readSampleData(buf, 0)
                            if (sz < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sz, extractor.sampleTime.coerceAtLeast(0L), 0)
                                extractor.advance()
                            }
                            progressed = true
                        }
                    }
                }
                while (!resampler.isFull) {
                    val outIdx = codec.dequeueOutputBuffer(info, if (progressed) 1_000L else 8_000L)
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            encoding = outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                        progressed = true
                    } else if (outIdx >= 0) {
                        progressed = true
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            resampler.pushPcmBuffer(
                                buf = outBuf,
                                byteOffset = info.offset,
                                byteSize = info.size,
                                channels = channels,
                                srcRate = sampleRate,
                                pcmEncoding = encoding
                            )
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

            val stereo = resampler.buildInterleavedStereo()
            if (stereo.isEmpty()) null else DecodedPcmAudio(cacheKey, stereo, stereo.size / 2)
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
    }

    private fun resampleStereoShorts(
        src: ShortArray,
        srcFrames: Int,
        srcRate: Int,
        dstRate: Int,
        maxDstFrames: Int
    ): ShortArray {
        if (srcFrames <= 0) return ShortArray(0)
        if (srcRate == dstRate) return src.copyOf(srcFrames * 2)
        val ratio = srcRate.toDouble() / dstRate.toDouble()
        val dstFrames = ((srcFrames.toDouble() / ratio).toInt()).coerceIn(1, maxDstFrames)
        val out = ShortArray(dstFrames * 2)
        val maxSrcIdx = (srcFrames - 1).coerceAtLeast(0)
        for (i in 0 until dstFrames) {
            val srcPos = i * ratio
            val i0 = srcPos.toInt().coerceIn(0, maxSrcIdx)
            val i1 = (i0 + 1).coerceAtMost(maxSrcIdx)
            val frac = (srcPos - i0).toFloat()
            val l = src[i0 * 2] + (src[i1 * 2] - src[i0 * 2]) * frac
            val r = src[i0 * 2 + 1] + (src[i1 * 2 + 1] - src[i0 * 2 + 1]) * frac
            out[i * 2] = l.toInt().coerceIn(-32768, 32767).toShort()
            out[i * 2 + 1] = r.toInt().coerceIn(-32768, 32767).toShort()
        }
        return out
    }

    private fun ensureAudioTrackStarted() {
        synchronized(audioTrackLock) {
            val existing = audioTrack
            if (existing != null) {
                runCatching {
                    if (existing.playState != AudioTrack.PLAYSTATE_PLAYING) {
                        existing.play()
                    }
                }
                return
            }
            runCatching {
                val minBuf = AudioTrack.getMinBufferSize(
                    MIX_SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_STEREO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(MIX_CHUNK_FRAMES * 4 * 2)

                val created = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(MIX_SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
                created.play()
                audioTrack = created
            }
        }
    }

    private fun readSafeHeadFrames(): Long {
        val t = synchronized(audioTrackLock) { audioTrack } ?: return 0L
        return runCatching { t.playbackHeadPosition.toLong() and 0xFFFFFFFFL }.getOrDefault(0L)
    }

    fun pauseAll() {
        isPlayingFlag = false
        audioExecutor.execute { pauseAllInternal() }
    }

    private fun pauseAllInternal() {
        isPlayingFlag = false
        _meterSnapshot.value = AudioMeterSnapshot()
        synchronized(audioTrackLock) {
            runCatching {
                audioTrack?.let {
                    if (it.playState == AudioTrack.PLAYSTATE_PLAYING) {
                        it.pause()
                        it.flush()
                    }
                }
            }
        }
        clipStates.values.forEach { it.chain.reset() }
    }

    fun releaseAll() {
        isPlayingFlag = false
        masterClockWallMs = 0L
        audioExecutor.execute {
            synchronized(audioTrackLock) {
                runCatching {
                    audioTrack?.stop()
                    audioTrack?.release()
                }
                audioTrack = null
            }
            clipStates.clear()
        }
        synchronized(pcmCacheLock) { pcmCache.clear() }
        audioExecutor.shutdown()
        decodeExecutor.shutdown()
    }
}
