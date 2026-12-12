package com.example.render

import com.example.engine.TransformMath
import com.example.model.ClipMask
import com.example.model.ClipTransition
import com.example.model.ColorGrade
import com.example.model.EffectType
import com.example.model.GLTransitionType
import com.example.model.MediaType
import com.example.model.TimelineClip
import com.example.model.TimelineTrack
import kotlin.math.max

/**
 * The single source of truth for "what is on screen at time t".
 *
 * Preview and export both call [layers]; neither is allowed to re-derive clip selection,
 * speed mapping, keyframes, effect ranges or transition progress on its own.
 *
 * Semantics intentionally mirror the existing composite renderer (`MediaPipeline`):
 *  - drawing order is bottom-to-top (`tracks.asReversed()`),
 *  - an incoming clip's `transitionIn` begins at its own start and wins over the outgoing
 *    clip's `transitionOut` when both are present,
 *  - during a transition the counterpart frame is held (previous clip's last frame for
 *    `transitionIn`, next clip's first frame for `transitionOut`).
 */
object RenderMath {

    const val MIN_OPACITY = 0.01f
    private const val MIN_SCALE = 0.15f
    private const val MAX_SCALE = 4.5f
    private const val ZOOM_DRIFT_GAIN = 0.35f
    private const val TRANSITION_TAIL_MS = 33L

    /** Tracks that can contribute pixels, bottom-to-top. */
    fun visibleTracks(project: RenderProject): List<TimelineTrack> =
        project.tracks.asReversed().filter { !it.isAudio && it.isVisible }

    fun isPicture(clip: TimelineClip): Boolean =
        clip.type == MediaType.VIDEO || clip.type == MediaType.IMAGE

    fun isOverlay(clip: TimelineClip): Boolean =
        clip.type == MediaType.TEXT || clip.type == MediaType.CAPTION || clip.type == MediaType.SHAPE

    fun localMs(clip: TimelineClip, timelineMs: Long): Long =
        (timelineMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)

    /**
     * Timeline time -> source position, honouring speed and the clip's trim window.
     * Same formula as `TimelineEngine.computeSourceFrameMs`.
     */
    fun sourceTimeMs(clip: TimelineClip, timelineMs: Long): Long {
        val speed = clip.speed.coerceAtLeast(0.25f)
        val local = localMs(clip, timelineMs)
        val maxSource = (clip.trimStartMs + (clip.durationMs * speed).toLong())
            .coerceAtMost(clip.sourceDurationMs.coerceAtLeast(1L))
        val raw = (local * speed).toLong() + clip.trimStartMs
        return raw.coerceAtLeast(clip.trimStartMs)
            .coerceAtMost(maxSource.coerceAtLeast(clip.trimStartMs))
    }

    /** Keyframed transform plus the zoom-drift effect, clamped exactly as the preview does. */
    fun transformAt(clip: TimelineClip, timelineMs: Long): com.example.model.ClipTransform {
        val local = localMs(clip, timelineMs)
        var t = TransformMath.evaluateAt(clip, timelineMs)
        var zoom = 0f
        for (e in clip.effects) {
            if (e.enabled && e.type == EffectType.ZOOM_DRIFT && local in e.rangeStartMs..e.rangeEndMs) {
                zoom = max(zoom, TransformMath.evaluateEffectIntensity(e, local))
            }
        }
        if (zoom > 0f) {
            t = t.copy(scale = (t.scale * (1f + zoom * ZOOM_DRIFT_GAIN)).coerceIn(MIN_SCALE, MAX_SCALE))
        }
        return t
    }

    /** Enabled visual effects inside their range, at their evaluated parameters. */
    fun fxAt(clip: TimelineClip, timelineMs: Long): List<FxPass> {
        val local = localMs(clip, timelineMs)
        val out = ArrayList<FxPass>(clip.effects.size)
        for (e in clip.effects) {
            if (!e.enabled || e.type.isAudioEffect || e.type == EffectType.ZOOM_DRIFT) continue
            if (local < e.rangeStartMs || local > e.rangeEndMs) continue
            val (p1, p2, p3) = TransformMath.evaluateEffectParams(e, local)
            // No intensity skip here: several effects (blur radius, grain size, chroma
            // tolerance) stay visible via p2/p3 even at low intensity, and skipping the pass
            // entirely made those effects vanish from exports.
            out += FxPass(e.type, p1, p2, p3, local)
        }
        return out
    }

    fun masksAt(clip: TimelineClip, timelineMs: Long): List<ClipMask> {
        val local = localMs(clip, timelineMs)
        return clip.masks.filter { it.enabled && local in it.rangeStartMs..it.rangeEndMs }
    }

    fun gradeAt(clip: TimelineClip, bypassGradeForClipId: String?): ColorGrade =
        if (clip.id == bypassGradeForClipId) ColorGrade() else clip.colorGrade

    /**
     * Every layer to draw at [timelineMs], bottom-to-top.
     *
     * @param bypassGradeForClipId the clip the colour workspace is currently isolating
     */
    fun layers(
        project: RenderProject,
        timelineMs: Long,
        bypassGradeForClipId: String? = null
    ): List<LayerDraw> {
        val byTrack = project.clips.groupBy { it.trackId }
        val out = ArrayList<LayerDraw>()
        var order = 0

        for (track in visibleTracks(project)) {
            val clips = byTrack[track.id].orEmpty().sortedBy { it.startTimeMs }
            if (clips.isEmpty()) continue
            val clip = clips.firstOrNull { timelineMs >= it.startTimeMs && timelineMs < it.endTimeMs }
                ?: continue

            val pair = transitionFor(clips, clip, timelineMs)
            if (pair != null) {
                val from = layerOf(pair.from, track, pair.fromTimelineMs, pair.fromSourceMs, order, bypassGradeForClipId, pair.draw(TransitionRole.FROM))
                val to = layerOf(pair.to, track, pair.toTimelineMs, pair.toSourceMs, order + 1, bypassGradeForClipId, pair.draw(TransitionRole.TO))
                if (from != null) { out += from; order++ }
                if (to != null) { out += to; order++ }
            } else {
                val source = sourceTimeMs(clip, timelineMs)
                val layer = layerOf(clip, track, timelineMs, source, order, bypassGradeForClipId, null)
                if (layer != null) { out += layer; order++ }
            }
        }
        return out
    }

    /** Layers for one track only. Used by the per-lane preview. */
    fun trackLayers(
        project: RenderProject,
        trackId: String,
        timelineMs: Long,
        bypassGradeForClipId: String? = null
    ): List<LayerDraw> = layers(project, timelineMs, bypassGradeForClipId).filter { it.trackId == trackId }

    /** The clip that owns this track at [timelineMs], if any. */
    fun clipAt(project: RenderProject, trackId: String, timelineMs: Long): TimelineClip? =
        project.clips
            .filter { it.trackId == trackId && timelineMs >= it.startTimeMs && timelineMs < it.endTimeMs }
            .minByOrNull { it.startTimeMs }

    // ---------------------------------------------------------------- transitions

    private data class Pair(
        val from: TimelineClip,
        val to: TimelineClip,
        val fromTimelineMs: Long,
        val toTimelineMs: Long,
        val fromSourceMs: Long,
        val toSourceMs: Long,
        val type: GLTransitionType,
        val progress: Float,
        val smoothness: Float,
        val angleDeg: Float,
        val pairId: String
    ) {
        fun draw(role: TransitionRole) = TransitionDraw(
            pairId = pairId,
            type = type,
            progress = progress,
            role = role,
            smoothness = smoothness,
            angleDeg = angleDeg
        )
    }

    /**
     * `transitionIn` wins over `transitionOut`, matching `MediaPipeline`'s else-if. The
     * counterpart must exist on the same track; a transition at the very start or end of a
     * track degrades to a hard cut rather than inventing a black frame.
     */
    private fun transitionFor(clips: List<TimelineClip>, clip: TimelineClip, timelineMs: Long): Pair? {
        clip.transitionIn?.let { tr ->
            val p = inProgress(tr, clip.startTimeMs, clip.endTimeMs, timelineMs)
            if (p != null) {
                val prev = clips.lastOrNull { it.endTimeMs <= clip.startTimeMs } ?: return@let
                val tail = (prev.endTimeMs - TRANSITION_TAIL_MS).coerceAtLeast(prev.startTimeMs)
                return Pair(
                    from = prev, to = clip,
                    fromTimelineMs = tail, toTimelineMs = timelineMs,
                    fromSourceMs = sourceTimeMs(prev, tail), toSourceMs = sourceTimeMs(clip, timelineMs),
                    type = tr.type, progress = p,
                    smoothness = tr.smoothness, angleDeg = tr.angleDeg,
                    pairId = "${clip.id}:in"
                )
            }
        }
        clip.transitionOut?.let { tr ->
            val p = outProgress(tr, clip.startTimeMs, clip.endTimeMs, timelineMs)
            if (p != null) {
                val next = clips.firstOrNull { it.startTimeMs >= clip.endTimeMs } ?: return@let
                val head = next.startTimeMs
                return Pair(
                    from = clip, to = next,
                    fromTimelineMs = timelineMs, toTimelineMs = head,
                    fromSourceMs = sourceTimeMs(clip, timelineMs), toSourceMs = sourceTimeMs(next, head),
                    type = tr.type, progress = p,
                    smoothness = tr.smoothness, angleDeg = tr.angleDeg,
                    pairId = "${clip.id}:out"
                )
            }
        }
        return null
    }

    private fun inProgress(tr: ClipTransition, startMs: Long, endMs: Long, atMs: Long): Float? {
        if (tr.type == GLTransitionType.NONE || tr.durationMs <= 0L) return null
        val end = (startMs + tr.durationMs).coerceAtMost(endMs)
        if (atMs < startMs || atMs >= end) return null
        val span = (end - startMs).coerceAtLeast(1L).toFloat()
        return ((atMs - startMs) / span).coerceIn(0f, 1f)
    }

    private fun outProgress(tr: ClipTransition, startMs: Long, endMs: Long, atMs: Long): Float? {
        if (tr.type == GLTransitionType.NONE || tr.durationMs <= 0L) return null
        val start = (endMs - tr.durationMs).coerceAtLeast(startMs)
        if (atMs < start || atMs >= endMs) return null
        val span = (endMs - start).coerceAtLeast(1L).toFloat()
        return ((atMs - start) / span).coerceIn(0f, 1f)
    }

    // ---------------------------------------------------------------- layer construction

    private fun layerOf(
        clip: TimelineClip,
        track: TimelineTrack,
        timelineMs: Long,
        sourceMs: Long,
        order: Int,
        bypassGradeForClipId: String?,
        transition: TransitionDraw?
    ): LayerDraw? {
        val transform = transformAt(clip, timelineMs)
        if (transform.opacity <= MIN_OPACITY) return null
        return LayerDraw(
            clipId = clip.id,
            trackId = track.id,
            media = SourceRef(
                assetId = clip.assetId,
                uri = clip.uriString,
                mediaType = clip.type,
                sourceWidth = clip.sourceWidth.coerceAtLeast(1),
                sourceHeight = clip.sourceHeight.coerceAtLeast(1),
                sourceDurationMs = clip.sourceDurationMs,
                trimStartMs = clip.trimStartMs,
                speed = clip.speed
            ),
            sourceTimeMs = sourceMs,
            localMs = localMs(clip, timelineMs),
            order = order,
            transform = transform,
            opacity = transform.opacity.coerceIn(0f, 1f),
            grade = gradeAt(clip, bypassGradeForClipId),
            fx = fxAt(clip, timelineMs),
            chromaKeyHex = clip.chromaKeyColorHex,
            masks = masksAt(clip, timelineMs),
            transition = transition,
            overlay = if (isOverlay(clip)) OverlayDraw(clip, clip.shapeSpec) else null
        )
    }
}
