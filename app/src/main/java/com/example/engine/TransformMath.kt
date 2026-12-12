package com.example.engine

import com.example.model.ClipEffect
import com.example.model.ClipKeyframe
import com.example.model.ClipTransform
import com.example.model.EffectKeyframe
import com.example.model.KeyCurvePoint
import com.example.model.KeyframeEase
import com.example.model.MediaType
import com.example.model.TimelineClip
import com.example.model.TimelineTrack
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

enum class GizmoHitZone {
    NONE, BODY, SCALE_HANDLE, ROTATE_HANDLE
}

data class GizmoHitResult(
    val zone: GizmoHitZone,
    val geom: GizmoGeometry?
)

data class GizmoGeometry(
    val centerX: Float,
    val centerY: Float,
    val halfWidth: Float,
    val halfHeight: Float,
    val rotationDeg: Float,
    val topLeft: Pair<Float, Float>,
    val topRight: Pair<Float, Float>,
    val bottomRight: Pair<Float, Float>,
    val bottomLeft: Pair<Float, Float>,
    val rotationHandle: Pair<Float, Float>
)

object TransformMath {

    private const val KEYFRAME_SNAP_MS = 85L

    /**
     * Evaluates animated Transform & Opacity at timelineMs. Interpolation between keyframes
     * uses the earlier keyframe's ease (kind or hand-shaped curve), exactly like the
     * reference editor (`Motion.kt`): `t = curve?.at(p) ?: ease.apply(p)`.
     */
    fun evaluateAt(clip: TimelineClip, timelineMs: Long): ClipTransform {
        val kfs = clip.keyframes.sortedBy { it.timeOffsetMs }
        if (kfs.isEmpty()) return clip.transform
        val localMs = (timelineMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
        if (kfs.size == 1 || localMs <= kfs.first().timeOffsetMs) {
            return kfs.first().toTransform()
        }
        if (localMs >= kfs.last().timeOffsetMs) {
            return kfs.last().toTransform()
        }
        for (i in 0 until kfs.size - 1) {
            val a = kfs[i]
            val b = kfs[i + 1]
            if (localMs in a.timeOffsetMs..b.timeOffsetMs) {
                val span = (b.timeOffsetMs - a.timeOffsetMs).coerceAtLeast(1L).toFloat()
                val p = ((localMs - a.timeOffsetMs) / span).coerceIn(0f, 1f)
                val t = easedProgress(a.ease, a.curvePoints, p)
                return ClipTransform(
                    offsetX = lerp(a.offsetX, b.offsetX, t),
                    offsetY = lerp(a.offsetY, b.offsetY, t),
                    scale = lerp(a.scale, b.scale, t),
                    rotationDeg = lerp(a.rotationDeg, b.rotationDeg, t),
                    opacity = lerp(a.opacity, b.opacity, t).coerceIn(0f, 1f)
                )
            }
        }
        return clip.transform
    }

    /** How far along (0..1) at normalized time [p], for an ease kind or a point curve. */
    fun easedProgress(ease: KeyframeEase, curvePoints: List<KeyCurvePoint>?, p: Float): Float {
        val t = p.coerceIn(0f, 1f)
        return if (curvePoints != null && curvePoints.size >= 2) {
            curveAt(curvePoints, t)
        } else {
            easeApply(ease, t)
        }
    }

    /** Ease kinds, ported from the reference (`Ease.apply` in Motion.kt). */
    fun easeApply(kind: KeyframeEase, t0: Float): Float {
        val t = t0.coerceIn(0f, 1f)
        return when (kind) {
            KeyframeEase.LINEAR -> t
            KeyframeEase.EASE_IN -> t * t * t
            KeyframeEase.EASE_OUT -> 1f - (1f - t).pow(3)
            KeyframeEase.HOLD -> if (t < 1f) 0f else 1f
            KeyframeEase.BOUNCE -> {
                // Overshoots a little past the end and settles, as a spring would.
                val s = 1.70158f * 1.3f
                val u = t - 1f
                1f + u * u * ((s + 1f) * u + s)
            }
            KeyframeEase.SMOOTH -> (1f - cos(t * PI.toFloat())) / 2f
        }
    }

    /**
     * A timing curve from points (time 0..1, progress 0..1), joined by a monotone cubic
     * (Fritsch–Carlson tangents) so it turns exactly at the points without overshooting
     * between them. Ported from the reference (`KCurve.at`).
     */
    fun curveAt(pts: List<KeyCurvePoint>, t0: Float): Float {
        val t = t0.coerceIn(0f, 1f)
        if (pts.size < 2) return t
        val n = pts.size
        val h = FloatArray(n - 1) { (pts[it + 1].x - pts[it].x).coerceAtLeast(1e-4f) }
        val d = FloatArray(n - 1) { (pts[it + 1].y - pts[it].y) / h[it] }
        val m = FloatArray(n)
        if (n == 2) {
            m[0] = d[0]; m[1] = d[0]
        } else {
            for (i in 1 until n - 1) {
                m[i] = if (d[i - 1] * d[i] <= 0f) 0f else {
                    val w1 = 2 * h[i] + h[i - 1]; val w2 = h[i] + 2 * h[i - 1]
                    (w1 + w2) / (w1 / d[i - 1] + w2 / d[i])
                }
            }
            fun end(h0: Float, h1: Float, d0: Float, d1: Float): Float {
                var tt = ((2 * h0 + h1) * d0 - h0 * d1) / (h0 + h1)
                if (tt * d0 <= 0f) tt = 0f else if (abs(tt) > abs(3 * d0)) tt = 3 * d0
                return tt
            }
            m[0] = end(h[0], h[1], d[0], d[1])
            m[n - 1] = end(h[n - 2], h[n - 3], d[n - 2], d[n - 3])
        }
        val i = pts.indices.lastOrNull { pts[it].x <= t }?.coerceIn(0, n - 2) ?: 0
        val idx = if (i == n - 1) n - 2 else i
        val (x0, y0) = pts[idx]; val (x1, y1) = pts[idx + 1]
        val hh = (x1 - x0).coerceAtLeast(1e-4f)
        val s = ((t - x0) / hh).coerceIn(0f, 1f)
        val s2 = s * s; val s3 = s2 * s
        return ((2 * s3 - 3 * s2 + 1) * y0 + (s3 - 2 * s2 + s) * hh * m[idx] +
            (-2 * s3 + 3 * s2) * y1 + (s3 - s2) * hh * m[idx + 1]).coerceIn(0f, 1f)
    }

    /** Named preset curves for the Ease panel, ported from the reference (`KeyCurves`). */
    object KeyframeCurvePresets {
        private val QUARTERS = listOf(0f, 0.25f, 0.5f, 0.75f, 1f)

        private fun fromFn(base: List<Float> = QUARTERS, f: (Float) -> Float): List<KeyCurvePoint> {
            val n = 600
            val turns = (1 until n).map { it.toFloat() / n }.filter { t ->
                val a = f(t - 1f / n); val b = f(t); val c = f(t + 1f / n); (b - a) * (c - b) < 0f
            }
            val xs = (listOf(0f, 1f) + turns).toMutableList()
            for (bb in base) if (xs.none { abs(it - bb) < 0.09f }) xs += bb
            return xs.sorted().map { t ->
                KeyCurvePoint(t, if (t == 0f) 0f else if (t == 1f) 1f else f(t).coerceIn(0f, 1f))
            }
        }

        private fun pw(t: Float, e: Float) = t.toDouble().pow(e.toDouble()).toFloat()
        private fun inOut(f: (Float) -> Float): (Float) -> Float =
            { t -> if (t < 0.5f) f(t * 2) / 2 else 1f - f((1 - t) * 2) / 2 }
        private fun out(f: (Float) -> Float): (Float) -> Float = { t -> 1f - f(1f - t) }
        private val sine: (Float) -> Float = { t -> 1f - cos(t * PI.toFloat() / 2) }
        private val quad: (Float) -> Float = { t -> t * t }
        private val cubic: (Float) -> Float = { t -> t * t * t }
        private val quart: (Float) -> Float = { t -> pw(t, 4f) }
        private val circ: (Float) -> Float = { t -> 1f - kotlin.math.sqrt((1f - t * t).coerceAtLeast(0f)) }
        private val back: (Float) -> Float = { t -> val c = 1.70158f; (c + 1) * t * t * t - c * t * t }

        private fun damp(k: Int): List<KeyCurvePoint> {
            val first = 0.5f / (k + 1.2f)
            val step = (1f - first) / (k + 0.5f)
            val r = 0.45f + 0.07f * k
            val pts = mutableListOf(KeyCurvePoint(0f, 0f), KeyCurvePoint(first * 0.5f, 0.6f), KeyCurvePoint(first, 1f))
            for (j in 0 until k) {
                val hit = first + step * (j + 1)
                pts += KeyCurvePoint(hit - step / 2, 1f - 0.32f * r.toDouble().pow(j).toFloat())
                if (hit < 0.97f) pts += KeyCurvePoint(hit, 1f)
            }
            if (pts.last().x < 1f) pts += KeyCurvePoint(1f, 1f)
            return pts
        }

        /** (label, curve points) pairs shown in the Ease panel, in display order. */
        val PRESETS: List<Pair<String, List<KeyCurvePoint>>> = listOf(
            "Linear" to listOf(KeyCurvePoint(0f, 0f), KeyCurvePoint(1f, 1f)),
            "Ease" to fromFn(f = inOut(sine)),
            "EaseIn" to fromFn(f = quad),
            "EaseOut" to fromFn(f = out(quad)),
            "Cubic" to fromFn(f = inOut(cubic)),
            "CubicIn" to fromFn(f = cubic),
            "CubicOut" to fromFn(f = out(cubic)),
            "Quart" to fromFn(f = inOut(quart)),
            "QuartIn" to fromFn(f = quart),
            "QuartOut" to fromFn(f = out(quart)),
            "Circ" to fromFn(f = inOut(circ)),
            "CircIn" to fromFn(f = circ),
            "CircOut" to fromFn(f = out(circ)),
            "Back" to fromFn(f = inOut(back)),
            "BackIn" to fromFn(f = back),
            "BackOut" to fromFn(f = out(back)),
            "Hold" to listOf(KeyCurvePoint(0f, 0f), KeyCurvePoint(0.98f, 0f), KeyCurvePoint(1f, 1f)),
            "Stutter1" to listOf(KeyCurvePoint(0f, 0f), KeyCurvePoint(0.35f, 0.55f), KeyCurvePoint(0.58f, 0.42f), KeyCurvePoint(1f, 1f)),
            "Stutter2" to listOf(KeyCurvePoint(0f, 0f), KeyCurvePoint(0.3f, 0.5f), KeyCurvePoint(0.56f, 0.3f), KeyCurvePoint(1f, 1f)),
            "Stutter3" to listOf(KeyCurvePoint(0f, 0f), KeyCurvePoint(0.26f, 0.55f), KeyCurvePoint(0.6f, 0.18f), KeyCurvePoint(1f, 1f))
        ) + (1..6).map { "Damp$it" to damp(it) }

        /** The preset name for [pts], or null when hand-shaped. */
        fun nameOf(pts: List<KeyCurvePoint>?): String? {
            if (pts == null) return null
            return PRESETS.firstOrNull { (_, p) ->
                p.size == pts.size && p.indices.all {
                    abs(p[it].x - pts[it].x) < 0.003f && abs(p[it].y - pts[it].y) < 0.003f
                }
            }?.first
        }
    }

    /**
     * Evaluates an effect's intensity at [localMs] (time relative to clip start).
     * Returns 0f when disabled or outside [ClipEffect.rangeStartMs]..[ClipEffect.rangeEndMs].
     */
    fun evaluateEffectIntensity(effect: ClipEffect, localMs: Long): Float {
        return evaluateEffectParams(effect, localMs).first
    }

    /**
     * Evaluates all three effect parameters (intensity, secondaryParam, tertiaryParam) at [localMs].
     * Respects [ClipEffect.enabled] and [ClipEffect.rangeStartMs]..[ClipEffect.rangeEndMs].
     */
    fun evaluateEffectParams(effect: ClipEffect, localMs: Long): Triple<Float, Float, Float> {
        if (!effect.enabled) return Triple(0f, effect.secondaryParam, effect.tertiaryParam)
        if (localMs < effect.rangeStartMs || localMs > effect.rangeEndMs) {
            return Triple(0f, effect.secondaryParam, effect.tertiaryParam)
        }
        return evaluateEffectParamsRaw(effect, localMs)
    }

    /**
     * Evaluates interpolated effect parameters at [localMs] regardless of [ClipEffect.enabled] or range bounds,
     * so sliders and response curves remain responsive while inspecting or keyframing.
     */
    fun evaluateEffectParamsRaw(effect: ClipEffect, localMs: Long): Triple<Float, Float, Float> {
        val kfs = effect.keyframes.sortedBy { it.timeOffsetMs }
        if (kfs.isEmpty()) {
            return Triple(
                effect.intensity.coerceIn(0f, 1f),
                effect.secondaryParam.coerceIn(0f, 1f),
                effect.tertiaryParam.coerceIn(0f, 1f)
            )
        }
        if (kfs.size == 1 || localMs <= kfs.first().timeOffsetMs) {
            val f = kfs.first()
            return Triple(
                f.intensity.coerceIn(0f, 1f),
                (f.secondaryParam ?: effect.secondaryParam).coerceIn(0f, 1f),
                (f.tertiaryParam ?: effect.tertiaryParam).coerceIn(0f, 1f)
            )
        }
        if (localMs >= kfs.last().timeOffsetMs) {
            val l = kfs.last()
            return Triple(
                l.intensity.coerceIn(0f, 1f),
                (l.secondaryParam ?: effect.secondaryParam).coerceIn(0f, 1f),
                (l.tertiaryParam ?: effect.tertiaryParam).coerceIn(0f, 1f)
            )
        }
        for (i in 0 until kfs.size - 1) {
            val a = kfs[i]
            val b = kfs[i + 1]
            if (localMs in a.timeOffsetMs..b.timeOffsetMs) {
                val span = (b.timeOffsetMs - a.timeOffsetMs).coerceAtLeast(1L).toFloat()
                val p = ((localMs - a.timeOffsetMs) / span).coerceIn(0f, 1f)
                val t = easedProgress(a.ease, a.curvePoints, p)
                val p1 = lerp(a.intensity, b.intensity, t).coerceIn(0f, 1f)
                val p2 = lerp(a.secondaryParam ?: effect.secondaryParam, b.secondaryParam ?: effect.secondaryParam, t).coerceIn(0f, 1f)
                val p3 = lerp(a.tertiaryParam ?: effect.tertiaryParam, b.tertiaryParam ?: effect.tertiaryParam, t).coerceIn(0f, 1f)
                return Triple(p1, p2, p3)
            }
        }
        return Triple(
            effect.intensity.coerceIn(0f, 1f),
            effect.secondaryParam.coerceIn(0f, 1f),
            effect.tertiaryParam.coerceIn(0f, 1f)
        )
    }

    fun hasEffectKeyframeNear(effect: ClipEffect, localMs: Long): Boolean {
        return effect.keyframes.any { abs(it.timeOffsetMs - localMs) <= KEYFRAME_SNAP_MS }
    }

    fun upsertEffectKeyframe(
        effect: ClipEffect,
        localMs: Long,
        intensity: Float = effect.intensity,
        secondaryParam: Float = effect.secondaryParam,
        tertiaryParam: Float = effect.tertiaryParam
    ): ClipEffect {
        val safeEnd = effect.rangeEndMs.coerceAtLeast(effect.rangeStartMs + 1L)
        val clampedMs = localMs.coerceIn(effect.rangeStartMs, safeEnd)
        val clamped1 = intensity.coerceIn(0f, 1f)
        val clamped2 = secondaryParam.coerceIn(0f, 1f)
        val clamped3 = tertiaryParam.coerceIn(0f, 1f)
        val existingIdx = effect.keyframes.indexOfFirst { abs(it.timeOffsetMs - clampedMs) <= KEYFRAME_SNAP_MS }
        val newKf = EffectKeyframe(
            timeOffsetMs = if (existingIdx >= 0) effect.keyframes[existingIdx].timeOffsetMs else clampedMs,
            intensity = clamped1,
            secondaryParam = clamped2,
            tertiaryParam = clamped3
        )
        val updated = if (existingIdx >= 0) {
            effect.keyframes.toMutableList().apply { set(existingIdx, newKf) }
        } else {
            (effect.keyframes + newKf).sortedBy { it.timeOffsetMs }
        }
        return effect.copy(
            intensity = clamped1,
            secondaryParam = clamped2,
            tertiaryParam = clamped3,
            keyframes = updated
        )
    }

    fun toggleEffectKeyframeAt(effect: ClipEffect, localMs: Long): ClipEffect {
        val safeEnd = effect.rangeEndMs.coerceAtLeast(effect.rangeStartMs + 1L)
        val clampedMs = localMs.coerceIn(effect.rangeStartMs, safeEnd)
        val existingIdx = effect.keyframes.indexOfFirst { abs(it.timeOffsetMs - clampedMs) <= KEYFRAME_SNAP_MS }
        return if (existingIdx >= 0) {
            val remaining = effect.keyframes.toMutableList().apply { removeAt(existingIdx) }
            effect.copy(keyframes = remaining)
        } else {
            val (p1, p2, p3) = evaluateEffectParamsRaw(effect, clampedMs)
            val newKf = EffectKeyframe(
                timeOffsetMs = clampedMs,
                intensity = p1,
                secondaryParam = p2,
                tertiaryParam = p3
            )
            effect.copy(keyframes = (effect.keyframes + newKf).sortedBy { it.timeOffsetMs })
        }
    }

    fun hasKeyframeNear(clip: TimelineClip, timelineMs: Long): Boolean {
        val localMs = timelineMs - clip.startTimeMs
        if (localMs < 0L || localMs > clip.durationMs) return false
        return clip.keyframes.any { abs(it.timeOffsetMs - localMs) <= KEYFRAME_SNAP_MS }
    }

    /**
     * Inserts or updates a keyframe at [timelineMs] with [transform]'s values.
     *
     * The clip's base [TimelineClip.transform] is intentionally left untouched: it is the
     * no-keyframe value, and clobbering it made later slider reads (and keyframe deletion)
     * behave surprisingly. [snapMs] widens the "same keyframe" window; slider-driven upserts
     * pass 0 so moving the playhead a little and dragging creates a distinct keyframe (the
     * 85 ms toggle snap used to swallow those, which read as "no animation").
     * An existing keyframe keeps its ease/curve when its values are updated.
     */
    fun upsertKeyframe(
        clip: TimelineClip,
        timelineMs: Long,
        transform: ClipTransform,
        snapMs: Long = KEYFRAME_SNAP_MS
    ): TimelineClip {
        val localMs = (timelineMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
        val existingIdx = clip.keyframes.indexOfFirst { abs(it.timeOffsetMs - localMs) <= snapMs }
        val existing = if (existingIdx >= 0) clip.keyframes[existingIdx] else null
        val newKf = ClipKeyframe(
            timeOffsetMs = existing?.timeOffsetMs ?: localMs,
            offsetX = transform.offsetX,
            offsetY = transform.offsetY,
            scale = transform.scale,
            rotationDeg = transform.rotationDeg,
            opacity = transform.opacity,
            ease = existing?.ease ?: KeyframeEase.LINEAR,
            curvePoints = existing?.curvePoints
        )
        val updated = if (existingIdx >= 0) {
            clip.keyframes.toMutableList().apply { set(existingIdx, newKf) }
        } else {
            (clip.keyframes + newKf).sortedBy { it.timeOffsetMs }
        }
        return clip.copy(keyframes = updated)
    }

    fun toggleKeyframeAt(clip: TimelineClip, timelineMs: Long): TimelineClip {
        val localMs = (timelineMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
        val existingIdx = clip.keyframes.indexOfFirst { abs(it.timeOffsetMs - localMs) <= KEYFRAME_SNAP_MS }
        return if (existingIdx >= 0) {
            val remaining = clip.keyframes.toMutableList().apply { removeAt(existingIdx) }
            clip.copy(keyframes = remaining)
        } else {
            val current = evaluateAt(clip, timelineMs)
            upsertKeyframe(clip, timelineMs, current)
        }
    }

    /**
     * The keyframe segment containing [timelineMs]: (start keyframe index in the sorted list)
     * to the next. Null when the playhead is not strictly between two keyframes.
     */
    fun segmentAt(clip: TimelineClip, timelineMs: Long): Pair<ClipKeyframe, ClipKeyframe>? {
        val kfs = clip.keyframes.sortedBy { it.timeOffsetMs }
        if (kfs.size < 2) return null
        val localMs = (timelineMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
        for (i in 0 until kfs.size - 1) {
            if (localMs in kfs[i].timeOffsetMs until kfs[i + 1].timeOffsetMs) {
                return kfs[i] to kfs[i + 1]
            }
        }
        return null
    }

    /** The clip with the segment-start keyframe (at [startTimeOffsetMs]) re-eased. */
    fun withSegmentEase(
        clip: TimelineClip,
        startTimeOffsetMs: Long,
        ease: KeyframeEase,
        curvePoints: List<KeyCurvePoint>?
    ): TimelineClip = clip.copy(
        keyframes = clip.keyframes.map { kf ->
            if (kf.timeOffsetMs == startTimeOffsetMs) kf.copy(ease = ease, curvePoints = curvePoints) else kf
        }
    )

    fun clampClipLocalMs(clip: TimelineClip, timelineMs: Long): Long =
        (timelineMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)

    fun clipScrubToTimelineMs(clip: TimelineClip, localMs: Long): Long =
        clip.startTimeMs + localMs.coerceIn(0L, clip.durationMs)

    /**
     * Applies relative transform deltas across all selected visual clips simultaneously.
     * Inserts/updates a keyframe automatically when [autoKeyframe] is true or keyframes already exist.
     */
    fun applyGroupTransformDelta(
        clips: List<TimelineClip>,
        selectedIds: Set<String>,
        playheadMs: Long,
        deltaX: Float = 0f,
        deltaY: Float = 0f,
        scaleMultiplier: Float = 1f,
        deltaRotationDeg: Float = 0f,
        autoKeyframe: Boolean = false
    ): List<TimelineClip> {
        if (selectedIds.isEmpty()) return clips
        return clips.map { clip ->
            if (clip.id !in selectedIds || clip.type == MediaType.AUDIO) {
                clip
            } else {
                val cur = evaluateAt(clip, playheadMs)
                val updatedTransform = cur.copy(
                    offsetX = (cur.offsetX + deltaX).coerceIn(-0.95f, 0.95f),
                    offsetY = (cur.offsetY + deltaY).coerceIn(-0.95f, 0.95f),
                    scale = (cur.scale * scaleMultiplier).coerceIn(0.15f, 4.0f),
                    rotationDeg = (cur.rotationDeg + deltaRotationDeg) % 360f
                )
                if (clip.keyframes.isNotEmpty() || autoKeyframe) {
                    upsertKeyframe(clip, playheadMs, updatedTransform)
                } else {
                    clip.copy(transform = updatedTransform)
                }
            }
        }
    }

    /**
     * Hit-tests gizmo handles and rotated bounding quad in inner canvas space,
     * intentionally allowing coordinates outside [0..canvasWidth, 0..canvasHeight] so
     * handles extending into black letterbox/pillarbox margins remain interactive.
     */
    fun hitTestGizmo(
        activeSelectedClips: List<TimelineClip>,
        playheadMs: Long,
        tapX: Float,
        tapY: Float,
        canvasWidth: Float,
        canvasHeight: Float,
        handleRadiusPx: Float,
        rotHandleDistancePx: Float = 28f
    ): GizmoHitResult {
        if (activeSelectedClips.isEmpty() || canvasWidth <= 0f || canvasHeight <= 0f) {
            return GizmoHitResult(GizmoHitZone.NONE, null)
        }
        val geom = computeGroupGizmoGeometry(
            activeSelectedClips = activeSelectedClips,
            playheadMs = playheadMs,
            canvasWidth = canvasWidth,
            canvasHeight = canvasHeight,
            rotHandleDistancePx = rotHandleDistancePx
        ) ?: return GizmoHitResult(GizmoHitZone.NONE, null)

        val distRot = kotlin.math.hypot(tapX - geom.rotationHandle.first, tapY - geom.rotationHandle.second)
        if (distRot <= handleRadiusPx) {
            return GizmoHitResult(GizmoHitZone.ROTATE_HANDLE, geom)
        }

        val corners = listOf(geom.topLeft, geom.topRight, geom.bottomRight, geom.bottomLeft)
        if (corners.any { (cx, cy) -> kotlin.math.hypot(tapX - cx, tapY - cy) <= handleRadiusPx }) {
            return GizmoHitResult(GizmoHitZone.SCALE_HANDLE, geom)
        }

        if (isPointInGizmoQuad(tapX, tapY, geom)) {
            return GizmoHitResult(GizmoHitZone.BODY, geom)
        }

        return GizmoHitResult(GizmoHitZone.NONE, geom)
    }

    fun isPointInGizmoQuad(x: Float, y: Float, geom: GizmoGeometry): Boolean {
        val dx = x - geom.centerX
        val dy = y - geom.centerY
        val rad = Math.toRadians(-geom.rotationDeg.toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()
        val localX = dx * cosA - dy * sinA
        val localY = dx * sinA + dy * cosA
        return abs(localX) <= geom.halfWidth && abs(localY) <= geom.halfHeight
    }

    /**
     * Computes exact bounding box & gizmo handle coordinates in canvas space for a single clip.
     * Tightly fits SHAPE (`widthFraction`/`heightFraction` / square circle) and TEXT/CAPTION bounds.
     */
    fun computeGizmoGeometry(
        clip: TimelineClip,
        transform: ClipTransform,
        canvasWidth: Float,
        canvasHeight: Float,
        rotHandleDistancePx: Float = 44f,
        playheadMs: Long = clip.startTimeMs
    ): GizmoGeometry {
        val (baseW, baseH) = when {
            clip.type == MediaType.SHAPE && clip.shapeSpec != null -> {
                val evalShape = ShapeAndMaskEngine.evaluateShapeAt(
                    clip.shapeSpec,
                    clampClipLocalMs(clip, playheadMs)
                )
                val rawW = (canvasWidth * evalShape.widthFraction.coerceIn(0.05f, 0.98f)).coerceAtLeast(18f)
                val rawH = (canvasHeight * evalShape.heightFraction.coerceIn(0.05f, 0.98f)).coerceAtLeast(18f)
                if (clip.shapeSpec.type == com.example.model.ShapeType.CIRCLE) {
                    val side = minOf(rawW, rawH)
                    side to side
                } else {
                    rawW to rawH
                }
            }
            clip.type == MediaType.TEXT || clip.type == MediaType.CAPTION -> {
                val (normW, normH) = SrtParserAndFontEngine.measureNormalizedBounds(clip)
                (canvasWidth * normW).coerceAtLeast(36f) to (canvasHeight * normH).coerceAtLeast(24f)
            }
            else -> {
                val srcW = clip.sourceWidth.coerceAtLeast(1).toFloat()
                val srcH = clip.sourceHeight.coerceAtLeast(1).toFloat()
                val fitScale = minOf(canvasWidth / srcW, canvasHeight / srcH)
                (srcW * fitScale) to (srcH * fitScale)
            }
        }
        val halfW = (baseW * transform.scale) / 2f
        val halfHeight = (baseH * transform.scale) / 2f

        val cx = canvasWidth * (0.5f + transform.offsetX)
        val cy = canvasHeight * (0.5f + transform.offsetY)

        val rad = Math.toRadians(transform.rotationDeg.toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()

        fun rotatePoint(lx: Float, ly: Float): Pair<Float, Float> {
            return (cx + lx * cosA - ly * sinA) to (cy + lx * sinA + ly * cosA)
        }

        return GizmoGeometry(
            centerX = cx,
            centerY = cy,
            halfWidth = halfW,
            halfHeight = halfHeight,
            rotationDeg = transform.rotationDeg,
            topLeft = rotatePoint(-halfW, -halfHeight),
            topRight = rotatePoint(halfW, -halfHeight),
            bottomRight = rotatePoint(halfW, halfHeight),
            bottomLeft = rotatePoint(-halfW, halfHeight),
            rotationHandle = rotatePoint(0f, -halfHeight - rotHandleDistancePx)
        )
    }

    /**
     * Computes a unified gizmo bounding box for one or multiple active selected clips.
     */
    fun computeGroupGizmoGeometry(
        activeSelectedClips: List<TimelineClip>,
        playheadMs: Long,
        canvasWidth: Float,
        canvasHeight: Float,
        rotHandleDistancePx: Float = 28f
    ): GizmoGeometry? {
        if (activeSelectedClips.isEmpty()) return null
        if (activeSelectedClips.size == 1) {
            val single = activeSelectedClips.first()
            return computeGizmoGeometry(
                clip = single,
                transform = evaluateAt(single, playheadMs),
                canvasWidth = canvasWidth,
                canvasHeight = canvasHeight,
                rotHandleDistancePx = rotHandleDistancePx,
                playheadMs = playheadMs
            )
        }
        val geoms = activeSelectedClips.map { clip ->
            computeGizmoGeometry(
                clip = clip,
                transform = evaluateAt(clip, playheadMs),
                canvasWidth = canvasWidth,
                canvasHeight = canvasHeight,
                rotHandleDistancePx = rotHandleDistancePx,
                playheadMs = playheadMs
            )
        }
        val allCorners = geoms.flatMap { listOf(it.topLeft, it.topRight, it.bottomRight, it.bottomLeft) }
        val minX = allCorners.minOf { it.first }
        val maxX = allCorners.maxOf { it.first }
        val minY = allCorners.minOf { it.second }
        val maxY = allCorners.maxOf { it.second }
        val cx = (minX + maxX) / 2f
        val cy = (minY + maxY) / 2f
        val hw = ((maxX - minX) / 2f).coerceAtLeast(24f)
        val hh = ((maxY - minY) / 2f).coerceAtLeast(24f)
        return GizmoGeometry(
            centerX = cx,
            centerY = cy,
            halfWidth = hw,
            halfHeight = hh,
            rotationDeg = 0f,
            topLeft = minX to minY,
            topRight = maxX to minY,
            bottomRight = maxX to maxY,
            bottomLeft = minX to maxY,
            rotationHandle = cx to (minY - rotHandleDistancePx)
        )
    }

    /**
     * Hit-tests visible video/image/text/shape clips from top track down to bottom.
     */
    fun hitTestClips(
        tracks: List<TimelineTrack>,
        clips: List<TimelineClip>,
        playheadMs: Long,
        tapX: Float,
        tapY: Float,
        canvasWidth: Float,
        canvasHeight: Float
    ): TimelineClip? {
        if (canvasWidth <= 0f || canvasHeight <= 0f) return null
        val visibleTracks = tracks.filter { !it.isAudio && it.isVisible }

        for (track in visibleTracks) {
            val active = clips.filter {
                it.trackId == track.id && playheadMs >= it.startTimeMs && playheadMs < it.endTimeMs
            }.reversed()

            for (clip in active) {
                val evaluated = evaluateAt(clip, playheadMs)
                if (evaluated.opacity <= 0.02f) continue

                val geom = computeGizmoGeometry(
                    clip = clip,
                    transform = evaluated,
                    canvasWidth = canvasWidth,
                    canvasHeight = canvasHeight,
                    playheadMs = playheadMs
                )
                val dx = tapX - geom.centerX
                val dy = tapY - geom.centerY
                val rad = Math.toRadians(-evaluated.rotationDeg.toDouble())
                val cosA = cos(rad).toFloat()
                val sinA = sin(rad).toFloat()
                val localX = dx * cosA - dy * sinA
                val localY = dx * sinA + dy * cosA

                if (abs(localX) <= geom.halfWidth && abs(localY) <= geom.halfHeight) {
                    return clip
                }
            }
        }
        return null
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}
