package com.example.engine

import android.content.Context
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.runtime.mutableStateMapOf
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.example.model.GradenProject
import com.example.model.MediaType
import com.example.model.TimelineClip
import com.example.model.TimelineTrack
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Graden-style persistent lane playback.
 *
 * One [LanePlayer] exists per timeline track. Each lane owns two ExoPlayers: one is on screen,
 * the other parks/pre-rolls the next clip on the same lane. Media items are clipped to the
 * clip trim range, so ExoPlayer positions are source-relative to the clip start. Sound is
 * processed inside each player by [LaneSoundProcessor], which reuses the existing
 * [DspAudioEngine.ClipDspChain]. The timeline clock is advanced by the ViewModel from the
 * display frame; lanes correct drift with small speed changes and only seek when far away.
 */
@OptIn(UnstableApi::class)
class LayerPlaybackEngine(context: Context) {
    private val appContext = context.applicationContext
    private val lanes = HashMap<String, LanePlayer>()
    val activeByTrack = mutableStateMapOf<String, Int>()

    var currentProject: GradenProject? = null
        private set

    private fun lane(track: TimelineTrack): LanePlayer {
        return lanes.getOrPut(track.id) {
            LanePlayer(appContext, audioOnly = track.isAudio) { active ->
                activeByTrack[track.id] = active
            }.also { activeByTrack[track.id] = 0 }
        }
    }

    fun laneFor(trackId: String): LanePlayer? = lanes[trackId]

    fun player(trackId: String, slot: Int): ExoPlayer? = lanes[trackId]?.players?.getOrNull(slot)

    /**
     * Reconciles persistent lanes with [project]. Existing players are kept across edits.
     * Returns true if [bind] is needed because the set of tracks changed materially.
     */
    fun setProject(project: GradenProject) {
        currentProject = project
        val ids = project.tracks.map { it.id }.toSet()
        (lanes.keys - ids).toList().forEach { id ->
            lanes.remove(id)?.release()
            activeByTrack.remove(id)
        }
        project.tracks.forEach { lane(it) }
    }

    fun releaseUnused(trackIds: Set<String>) {
        (lanes.keys - trackIds).toList().forEach { lanes.remove(it)?.release() }
    }

    fun releaseAll() {
        lanes.values.forEach { it.release() }
        lanes.clear()
        activeByTrack.clear()
        currentProject = null
    }

    fun pauseAll() {
        lanes.values.forEach { it.pause() }
    }

    /**
     * Frees the parked (non-active) slot of every lane. Called before a proxy job (or an export)
     * so hardware codecs are available: the proxy builder should never lose a codec to a slot
     * that is not on screen.
     */
    fun releaseIdleSlots() {
        lanes.values.forEach { it.releaseIdle() }
    }

    fun readyFor(project: GradenProject, playheadMs: Long): Boolean {
        val prepared = preparedLanes(project, playheadMs)
        if (prepared.isEmpty()) return true
        return prepared.all { (lane, item) -> lane.ready(item) }
    }

    fun clockMs(project: GradenProject, playheadMs: Long): Long? {
        for ((lane, item) in preparedLanes(project, playheadMs)) {
            lane.clockOf(item)?.let { return it }
        }
        return null
    }

    /**
     * Points every lane at [playheadMs]. When [playing] is false this parks/seeks the exact
     * frame; when true it follows the supplied timeline clock. [light] is used while scrubbing
     * so no next clip is parked and paused seeks are not stacked.
     */
    fun sync(
        project: GradenProject,
        playheadMs: Long,
        playing: Boolean,
        exact: Boolean,
        light: Boolean = false,
        soloClipId: String? = null
    ) {
        setProject(project)
        val anyTrackSolo = project.tracks.any { it.isSolo }
        val trackById = project.tracks.associateBy { it.id }
        val linkedAudioGroups = project.clips
            .filter { it.type == MediaType.AUDIO && !it.linkedGroupId.isNullOrBlank() }
            .mapNotNull { it.linkedGroupId }
            .toSet()
        val linkedVideoByGroup = project.clips
            .filter { it.type == MediaType.VIDEO && !it.linkedGroupId.isNullOrBlank() }
            .associateBy { it.linkedGroupId!! }

        for (track in project.tracks) {
            val lp = lane(track)
            val clips = clipsForTrack(project, track.id)
            val index = laneIndex(clips, playheadMs)
            val current = clips.getOrNull(index)?.takeIf { playheadMs >= it.startTimeMs }
            val next = clips.getOrNull(if (current != null) index + 1 else index)
                ?.takeIf { it.startTimeMs > playheadMs && it.startTimeMs - playheadMs <= if (playing) 1500L else 0L }
            lp.setTrackVolume(track.volume)
            lp.sync(
                current = current?.let { item(it, project, linkedAudioGroups) },
                next = next?.let { item(it, project, linkedAudioGroups) },
                clockMs = playheadMs,
                playing = playing,
                exact = exact,
                hold = null,
                light = light
            )
            val currentSound = current?.let { soundFor(it, track, project, trackById, linkedVideoByGroup, playheadMs, anyTrackSolo, soloClipId) }
            val nextSound = next?.takeIf { next.startTimeMs - playheadMs < 120L }
                ?.let { soundFor(it, track, project, trackById, linkedVideoByGroup, playheadMs, anyTrackSolo, soloClipId) }
            lp.setSound(currentSound, current?.pitchSemitones ?: 0f, nextSound, next?.pitchSemitones ?: 0f)
        }
    }

    private fun preparedLanes(project: GradenProject, playheadMs: Long): List<Pair<LanePlayer, LanePlayer.Item>> {
        val linkedAudioGroups = project.clips
            .filter { it.type == MediaType.AUDIO && !it.linkedGroupId.isNullOrBlank() }
            .mapNotNull { it.linkedGroupId }
            .toSet()
        val out = ArrayList<Pair<LanePlayer, LanePlayer.Item>>()
        for (track in project.tracks) {
            val lp = lanes[track.id] ?: continue
            val clips = clipsForTrack(project, track.id)
            val index = laneIndex(clips, playheadMs)
            val current = clips.getOrNull(index)?.takeIf { playheadMs >= it.startTimeMs } ?: continue
            val item = item(current, project, linkedAudioGroups) ?: continue
            out += lp to item
        }
        return out
    }

    private fun clipsForTrack(project: GradenProject, trackId: String): List<TimelineClip> {
        return project.clips.asSequence()
            .filter { it.trackId == trackId }
            .filter {
                when (it.type) {
                    MediaType.VIDEO, MediaType.IMAGE, MediaType.AUDIO -> true
                    else -> false
                }
            }
            .sortedBy { it.startTimeMs }
            .toList()
    }

    private fun laneIndex(clips: List<TimelineClip>, atMs: Long): Int {
        var lo = 0
        var hi = clips.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (clips[mid].endTimeMs <= atMs) lo = mid + 1 else hi = mid
        }
        return lo
    }

    /**
     * The uri a lane player should decode for [clip]. Order:
     * 1. The PLAY proxy as recorded on the clip/asset (set by `ProxyBuilder` when it finishes).
     * 2. A PLAY proxy already on disk under its deterministic [ProxyStore] name, even if the
     *    project file predates it being recorded (e.g. a project from another device).
     * 3. The original — the paused still path and export always read this.
     *
     * `content://` uris pass through untouched; nothing parses `.path` or checks `File.exists()`
     * to decide whether a proxy exists.
     */
    private fun sourceFor(clip: TimelineClip, project: GradenProject): String? {
        if (clip.type == MediaType.IMAGE) return clip.uriString.ifBlank { null }
        if (clip.type == MediaType.VIDEO && project.proxyEnabled) {
            val asset = project.assets.firstOrNull { it.id == clip.assetId }
            val recorded = clip.proxyUriString?.takeIf { it.isNotBlank() && it != clip.uriString }
                ?: asset?.proxyVideoPath?.takeIf { it.isNotBlank() && it != clip.uriString }
            if (recorded != null && proxyFileUsable(recorded)) return recorded
            val onDisk = asset?.let { a ->
                val dir = com.example.render.proxy.ProxyStore.dir(appContext.filesDir)
                // Try every side the Proxy Ratio setting can produce (plus the tier default),
                // largest first, so a ratio change is picked up without waiting for re-record.
                val sides = listOf(
                    com.example.render.proxy.DeviceProfiler.proxyShortSide(a.tier),
                    1080,
                    com.example.render.proxy.ProxyStore.PLAY_SHORT_SIDE,
                    com.example.render.proxy.ProxyStore.PLAY_SHORT_SIDE_LOW,
                    360
                ).distinct()
                sides.firstNotNullOfOrNull { side ->
                    com.example.render.proxy.ProxyStore.existing(
                        dir = dir,
                        assetId = a.id,
                        durationMs = a.durationMs,
                        kind = com.example.render.proxy.ProxyStore.Kind.PLAY,
                        playShortSide = side
                    )
                }
            }
            if (onDisk != null) return android.net.Uri.fromFile(onDisk).toString()
        }
        return clip.uriString.ifBlank { null }
    }

    /** True when [uri] names a readable file. `content://` cannot be checked this way and is trusted. */
    private fun proxyFileUsable(uri: String): Boolean {
        val parsed = android.net.Uri.parse(uri)
        return if (parsed.scheme == "content") true
        else parsed.path?.let { java.io.File(it).exists() } == true
    }

    private fun item(clip: TimelineClip, project: GradenProject, linkedAudioGroups: Set<String>): LanePlayer.Item? {
        val source = sourceFor(clip, project) ?: return null
        val mediaItem = if (clip.type == MediaType.IMAGE) {
            null
        } else {
            val start = clip.trimStartMs.coerceAtLeast(0L)
            val end = if (clip.sourceDurationMs > 0L) clip.sourceDurationMs else C.TIME_END_OF_SOURCE
            MediaItem.Builder()
                .setUri(source)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionUs(start * 1000L)
                        .setEndPositionUs(if (end == C.TIME_END_OF_SOURCE) C.TIME_END_OF_SOURCE else end * 1000L)
                        .build()
                )
                .build()
        }
        return LanePlayer.Item(clip, source, mediaItem, imageMime = if (clip.type == MediaType.IMAGE) "image/*" else null)
    }

    private fun soundFor(
        clip: TimelineClip,
        track: TimelineTrack,
        project: GradenProject,
        trackById: Map<String, TimelineTrack>,
        linkedVideoByGroup: Map<String, TimelineClip>,
        playheadMs: Long,
        anyTrackSolo: Boolean,
        soloClipId: String?
    ): LaneSoundNow? {
        val linkedAudio = clip.type == MediaType.AUDIO && !clip.linkedGroupId.isNullOrBlank()
        // A video whose sound is carried by a linked audio clip must stay silent in its own lane,
        // matching the PCM mixer convention; otherwise the same sound plays twice and drifts.
        val carriedByLinkedAudio = clip.type == MediaType.VIDEO && !clip.linkedGroupId.isNullOrBlank() &&
            project.clips.any { it.type == MediaType.AUDIO && it.linkedGroupId == clip.linkedGroupId }
        if (carriedByLinkedAudio) return LaneSoundNow(gain = 0f, pan = 0f, clip = null, localMs = 0L)
        val linkedVideo = if (linkedAudio) clip.linkedGroupId?.let { linkedVideoByGroup[it] } else null
        val linkedTrack = linkedVideo?.trackId?.let { trackById[it] }
        val muted = clip.muted || track.isMuted || linkedTrack?.isMuted == true
        val soloBlocked = soloClipId != null && clip.id != soloClipId
        val trackSoloBlocked = anyTrackSolo && !track.isSolo && linkedTrack?.isSolo != true
        if (muted || soloBlocked || trackSoloBlocked) return LaneSoundNow(gain = 0f, pan = 0f, clip = null, localMs = 0L)

        val localMs = (playheadMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
        var gain = clip.volume.coerceIn(0f, 2.5f) * track.volume.coerceIn(0f, 2.5f)
        if (linkedTrack != null) gain *= linkedTrack.volume.coerceIn(0f, 2.5f)
        gain *= project.masterVolume.coerceIn(0f, 2.5f)
        if (clip.fadeInMs > 0L && localMs < clip.fadeInMs) gain *= localMs.toFloat() / clip.fadeInMs.toFloat()
        if (clip.fadeOutMs > 0L) {
            val remain = clip.durationMs - localMs
            if (remain < clip.fadeOutMs) gain *= (remain.toFloat() / clip.fadeOutMs.toFloat()).coerceIn(0f, 1f)
        }
        val pan = (clip.pan + track.pan + (linkedTrack?.pan ?: 0f)).coerceIn(-1f, 1f)
        return LaneSoundNow(gain = gain, pan = pan, clip = clip, localMs = localMs)
    }

    data class LaneSoundNow(
        val gain: Float = 1f,
        val pan: Float = 0f,
        val clip: TimelineClip? = null,
        val localMs: Long = 0L
    )

    @OptIn(UnstableApi::class)
    class LaneSoundProcessor : BaseAudioProcessor() {
        @Volatile var target: LaneSoundNow = LaneSoundNow()
        private var gainNow = 1f
        private var chain: DspAudioEngine.ClipDspChain? = null
        private var rateNow = 0
        private var inChannels = 2
        private var work = FloatArray(0)
        private var workClipId: String? = null

        override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
            if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
                throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
            }
            inChannels = inputAudioFormat.channelCount.coerceIn(1, 8)
            if (chain == null || inputAudioFormat.sampleRate != rateNow) {
                chain = DspAudioEngine.ClipDspChain(inputAudioFormat.sampleRate)
                rateNow = inputAudioFormat.sampleRate
                workClipId = null
            }
            return AudioProcessor.AudioFormat(inputAudioFormat.sampleRate, 2, C.ENCODING_PCM_16BIT)
        }

        @Synchronized
        override fun queueInput(inputBuffer: ByteBuffer) {
            val remaining = inputBuffer.remaining()
            if (remaining == 0) return
            val channels = inChannels.coerceAtLeast(1)
            val frames = remaining / 2 / channels
            if (frames <= 0) return
            val out = replaceOutputBuffer(frames * 4)
            val t = target
            val clip = t.clip
            if (clip != null && workClipId != clip.id) {
                chain?.reset()
                workClipId = clip.id
            }
            val inBuf = inputBuffer.order(ByteOrder.nativeOrder())
            if (work.size < frames * 2) work = FloatArray(frames * 2)
            val x = work
            for (f in 0 until frames) {
                val base = inBuf.position()
                val l = inBuf.getShort(base).toFloat() / 32768f
                val r = if (channels > 1) inBuf.getShort(base + 2).toFloat() / 32768f else l
                inBuf.position(base + channels * 2)
                x[f * 2] = l
                x[f * 2 + 1] = r
            }
            if (clip != null) {
                chain?.processInterleavedStereo(
                    samples = x,
                    frameCount = frames,
                    clip = clip,
                    clipLocalStartMs = t.localMs,
                    anyDialogueActive = clip.effects.any { it.enabled && it.type == com.example.model.EffectType.VOICE_ISOLATION }
                )
            }
            val panAngle = (t.pan.coerceIn(-1f, 1f) + 1f) * (Math.PI * 0.25)
            val gainL = cos(panAngle).toFloat() * 1.4142135f
            val gainR = sin(panAngle).toFloat() * 1.4142135f
            val g0 = gainNow
            val g1 = t.gain
            for (f in 0 until frames) {
                val g = g0 + (g1 - g0) * (f + 1) / frames.toFloat()
                val l = x[f * 2] * gainL
                val r = x[f * 2 + 1] * gainR
                out.putShort(softClip(l * g).coerceIn(-1f, 0.99997f).times(32768f).toInt().toShort())
                out.putShort(softClip(r * g).coerceIn(-1f, 0.99997f).times(32768f).toInt().toShort())
            }
            gainNow = g1
            inputBuffer.position(inputBuffer.limit())
            out.flip()
        }

        @Synchronized
        override fun onFlush() {
            chain?.reset()
            workClipId = null
            gainNow = target.gain
        }

        private fun softClip(v: Float): Float {
            // Continuous soft knee (see DspChainAudioProcessor.softLimit): tanh(v) jumps down
            // at the threshold, which buzzes on every loud peak.
            val knee = 0.92f
            val a = abs(v)
            if (a <= knee) return v
            val excess = a - knee
            val limit = 1f - knee
            val sat = knee + limit * (excess / (excess + limit * 0.5f))
            return if (v < 0f) -sat else sat
        }
    }

    @OptIn(UnstableApi::class)
    class LanePlayer(
        context: Context,
        audioOnly: Boolean = false,
        private val onActiveChanged: (Int) -> Unit
    ) {
        class Item(val clip: TimelineClip, val source: String, val mediaItem: MediaItem?, val imageMime: String?) {
            val key: String = "$source|${clip.uriString}|${clip.trimStartMs}|${clip.sourceDurationMs}|${clip.durationMs}|${clip.speed}|${clip.type}"
        }

        private val sound = List(2) { LaneSoundProcessor() }
        private val pitch = floatArrayOf(0f, 0f)
        private val clipSpeed = floatArrayOf(1f, 1f)
        private val speed = floatArrayOf(1f, 1f)
        private val seekStartedAt = longArrayOf(0L, 0L)
        private val pausedSeekAt = longArrayOf(0L, 0L)
        private val loaded = arrayOfNulls<String>(2)
        private var active = 0
        private var light = false
        private var volume = 1f
        private var startLeadMs = 80L
        private var seekAheadMs = 240L
        private val measureLanding = booleanArrayOf(false, false)

        val players: List<ExoPlayer> = List(2) { k ->
            val renderers = object : DefaultRenderersFactory(context) {
                override fun buildAudioSink(
                    context: Context,
                    enableFloatOutput: Boolean,
                    enableAudioTrackPlaybackParams: Boolean
                ): AudioSink = DefaultAudioSink.Builder(context)
                    .setAudioProcessors(arrayOf(sound[k]))
                    .build()
            }
            ExoPlayer.Builder(context, renderers)
                .setLoadControl(
                    DefaultLoadControl.Builder()
                        .setBufferDurationsMs(3000, 8000, 100, 200)
                        .setTargetBufferBytes(12 * 1024 * 1024)
                        .setPrioritizeTimeOverSizeThresholds(false)
                        .build()
                )
                .build()
                .apply {
                    videoChangeFrameRateStrategy = C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF
                    setSeekParameters(SeekParameters.EXACT)
                    if (audioOnly) {
                        trackSelectionParameters = trackSelectionParameters.buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                            .build()
                    }
                    addListener(object : Player.Listener {
                        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                            loaded[k] = null
                        }
                    })
                }
        }

        fun heldClipId(slot: Int): String? {
            val key = loaded[slot] ?: return null
            return key.substringBefore('|').substringAfterLast('/')
        }

        fun setTrackVolume(v: Float) {
            volume = v.coerceIn(0f, 2.5f)
        }

        fun setSound(current: LaneSoundNow?, currentPitch: Float, other: LaneSoundNow?, otherPitch: Float) {
            applySound(active, current, currentPitch)
            applySound(1 - active, other, otherPitch)
        }

        private fun applySound(slot: Int, now: LaneSoundNow?, pitchSemis: Float) {
            val base = now ?: LaneSoundNow(gain = 0f)
            sound[slot].target = base.copy(gain = base.gain * volume)
            if (pitch[slot] != pitchSemis) {
                pitch[slot] = pitchSemis
                players[slot].playbackParameters = params(slot)
            }
        }

        private fun params(slot: Int): PlaybackParameters {
            val pitchFactor = 2.0.pow(pitch[slot] / 12.0).toFloat()
            return PlaybackParameters(speed[slot] * clipSpeed[slot], pitchFactor)
        }

        private fun setSpeed(slot: Int, v: Float) {
            if (speed[slot] == v) return
            speed[slot] = v
            players[slot].playbackParameters = params(slot)
        }

        private fun load(slot: Int, item: Item, localMs: Long): Boolean {
            val player = players[slot]
            if (loaded[slot] == item.key && player.playbackState == Player.STATE_IDLE) loaded[slot] = null
            if (loaded[slot] == item.key) return false
            loaded[slot] = item.key
            seekStartedAt[slot] = 0L
            pausedSeekAt[slot] = 0L
            clipSpeed[slot] = item.clip.speed.coerceIn(0.05f, 8f)
            player.playbackParameters = params(slot)
            val media = item.mediaItem ?: MediaItem.Builder()
                .setUri(item.source)
                .setMimeType(item.imageMime)
                .setImageDurationMs(item.clip.durationMs.coerceAtLeast(1L))
                .build()
            val localSourceMs = TimelineEngine.computeSourceFrameMs(item.clip, item.clip.startTimeMs + localMs)
            val relativeMs = (localSourceMs - item.clip.trimStartMs).coerceAtLeast(0L)
            player.setMediaItem(media, relativeMs)
            player.prepare()
            return true
        }

        fun sync(current: Item?, next: Item?, clockMs: Long, playing: Boolean, exact: Boolean, hold: Item? = null, light: Boolean = false) {
            this.light = light
            if (current != null) {
                if (loaded[active] != current.key && loaded[1 - active] == current.key) {
                    active = 1 - active
                    onActiveChanged(active)
                    val p = players[active]
                    if (p.isPlaying) {
                        val err = timelinePosition(current, p.currentPosition) - (clockMs - current.clip.startTimeMs)
                        startLeadMs = (startLeadMs - err / 2).coerceIn(0L, 900L)
                    }
                }
                follow(active, current, clockMs - current.clip.startTimeMs, playing, exact)
                if (hold != null) {
                    follow(1 - active, hold, clockMs - hold.clip.startTimeMs, playing, exact)
                } else if (light) {
                    rest(1 - active)
                } else {
                    park(1 - active, next, clockMs, playing)
                }
            } else if (light) {
                rest(0)
                rest(1)
            } else if (next == null) {
                release(0)
                release(1)
            } else {
                val holder = if (loaded[active] == next.key) active else 1 - active
                park(holder, next, clockMs, playing)
                rest(1 - holder)
            }
        }

        private fun timelinePosition(item: Item, sourceRelativeMs: Long): Long {
            val speed = item.clip.speed.coerceAtLeast(0.05f)
            return (sourceRelativeMs / speed).toLong()
        }

        private fun follow(slot: Int, item: Item, localMs: Long, playing: Boolean, exact: Boolean) {
            val player = players[slot]
            val fresh = load(slot, item, localMs)
            val targetRelativeMs = (TimelineEngine.computeSourceFrameMs(item.clip, item.clip.startTimeMs + localMs) - item.clip.trimStartMs)
                .coerceAtLeast(0L)
            if (!playing) {
                setSpeed(slot, 1f)
                if (player.playWhenReady) player.pause()
                val error = player.currentPosition - targetRelativeMs
                if (!fresh && exact && abs(error) > 15L) {
                    val now = SystemClock.uptimeMillis()
                    if (light && pausedSeekAt[slot] != 0L && now - pausedSeekAt[slot] < 250L) return
                    pausedSeekAt[slot] = now
                    player.seekTo(targetRelativeMs)
                }
                return
            }
            if (!fresh) {
                val errorTimeline = timelinePosition(item, player.currentPosition) - localMs
                when {
                    seekInFlight(slot) -> Unit
                    // Narrow hold window: pausing a player that is moderately ahead freezes it
                    // until the clock catches up, which reads as a stutter pause. Speed-offset
                    // correction below handles small errors smoothly; hold only for a brief,
                    // clearly-ahead case.
                    errorTimeline > 350L && errorTimeline < 900L -> {
                        if (player.playWhenReady) player.pause()
                        return
                    }
                    errorTimeline < -250L || errorTimeline >= 900L -> {
                        setSpeed(slot, 1f)
                        seekStartedAt[slot] = SystemClock.elapsedRealtime()
                        measureLanding[slot] = true
                        val aheadMs = localMs + seekAheadMs
                        val target = (TimelineEngine.computeSourceFrameMs(item.clip, item.clip.startTimeMs + aheadMs) - item.clip.trimStartMs).coerceAtLeast(0L)
                        player.seekTo(target)
                    }
                    // Deadband ±25 ms; proportional nudges between 25 and 250 ms so lanes track
                    // the timeline clock smoothly instead of drifting until a hard correction.
                    errorTimeline < -120L -> setSpeed(slot, 1.08f)
                    errorTimeline < -25L -> setSpeed(slot, 1.03f)
                    errorTimeline > 120L -> setSpeed(slot, 0.92f)
                    errorTimeline > 25L -> setSpeed(slot, 0.97f)
                    abs(errorTimeline) <= 25L -> setSpeed(slot, 1f)
                }
                if (measureLanding[slot] && !seekInFlight(slot) && player.isPlaying) {
                    measureLanding[slot] = false
                    seekAheadMs = (seekAheadMs - errorTimeline).coerceIn(120L, 1500L)
                }
            }
            if (!player.playWhenReady) player.play()
        }

        private fun seekInFlight(slot: Int): Boolean {
            if (seekStartedAt[slot] == 0L) return false
            val took = SystemClock.elapsedRealtime() - seekStartedAt[slot]
            if (players[slot].playbackState == Player.STATE_READY && took > 60L) seekStartedAt[slot] = 0L
            else if (took > 2500L) seekStartedAt[slot] = 0L
            return seekStartedAt[slot] != 0L
        }

        private fun park(slot: Int, next: Item?, clockMs: Long, playing: Boolean) {
            if (next == null) {
                release(slot)
                return
            }
            val player = players[slot]
            val fresh = load(slot, next, 0L)
            setSpeed(slot, 1f)
            if (playing && !fresh && next.clip.startTimeMs - clockMs <= startLeadMs) {
                if (!player.playWhenReady) player.play()
            } else {
                if (player.playWhenReady) player.pause()
                if (player.currentPosition > 20L) player.seekTo(0L)
            }
        }

        private fun rest(slot: Int) {
            setSpeed(slot, 1f)
            if (players[slot].playWhenReady) players[slot].pause()
        }

        fun ready(item: Item): Boolean {
            return loaded[active] == item.key && players[active].playbackState == Player.STATE_READY
        }

        fun clockOf(item: Item): Long? {
            val player = players[active]
            return if (loaded[active] == item.key && player.isPlaying) {
                item.clip.startTimeMs + timelinePosition(item, player.currentPosition)
            } else null
        }

        fun pause() {
            rest(0)
            rest(1)
        }

        fun releaseIdle() {
            release(1 - active)
        }

        fun releaseAll() {
            release(0)
            release(1)
        }

        private fun release(slot: Int) {
            if (loaded[slot] == null) {
                rest(slot)
                return
            }
            players[slot].stop()
            players[slot].clearMediaItems()
            loaded[slot] = null
        }

        fun release() {
            players.forEach { it.release() }
        }
    }
}
