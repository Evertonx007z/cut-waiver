package com.example.engine

import com.example.model.GLTransitionType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * Geometric approximation of a transition, for places that cannot run the transition
 * shader: the animated panel miniatures and the during-playback preview.
 *
 * The shader (`ShaderLib.transitionFragment`) remains the source of truth for the paused
 * still and for export; these looks mirror its *motion* (fade, slide, wipe edge, iris,
 * zoom, spin) so a transition reads correctly before it is applied. Pixel-level effects
 * (glitch, burn, pixelize) degrade to a fade here.
 *
 * Ported in spirit from the reference editor's `Look` halves (graden `Transitions.kt`).
 */
data class TransitionLook(
    var alpha: Float = 1f,
    /** Translation in frame fractions (1 = one full width/height). */
    var tx: Float = 0f,
    var ty: Float = 0f,
    var sx: Float = 1f,
    var sy: Float = 1f,
    var rot: Float = 0f,
    /** Clip rectangle in frame fractions; full frame by default. */
    var left: Float = 0f,
    var top: Float = 0f,
    var right: Float = 1f,
    var bottom: Float = 1f,
    /** When >= 0, clips to a centered circle of this frame-height fraction instead. */
    var circle: Float = -1f,
    /** Draw order: true when the leaving picture must be on top. */
    var onTop: Boolean = false,
    /** Backdrop color (ARGB) behind both pictures, 0 = none. */
    var backdrop: Int = 0
)

object TransitionPreview {

    private fun ease(p: Float) = if (p < 0.5f) 4f * p * p * p else 1f - (-2f * p + 2f).pow(3) / 2f
    private fun easeOut(p: Float) = 1f - (1f - p).pow(3)
    private fun overshoot(p: Float): Float {
        val q = p - 1f
        return q * q * (2.7f * q + 1.7f) + 1f
    }
    private fun bounce(p: Float): Float = when {
        p < 0.3636f -> 7.5625f * p * p
        p < 0.7273f -> { val u = p - 0.5455f; 7.5625f * u * u + 0.75f }
        p < 0.9091f -> { val u = p - 0.8182f; 7.5625f * u * u + 0.9375f }
        else -> { val u = p - 0.9545f; 7.5625f * u * u + 0.984375f }
    }

    private class Sink {
        var backdrop = 0
        var onTop = false
    }

    /**
     * The two halves of [type] at progress [p] (0 = fully outgoing, 1 = fully incoming).
     * Returns (fromLook, toLook).
     */
    fun looks(type: GLTransitionType, p0: Float): Pair<TransitionLook, TransitionLook> {
        val p = p0.coerceIn(0f, 1f)
        val from = TransitionLook()
        val to = TransitionLook()
        val sink = Sink()
        when (type) {
            GLTransitionType.NONE -> { from.alpha = 0f; to.alpha = 1f }
            // Fades
            GLTransitionType.FADE -> { from.alpha = 1f - p; to.alpha = p }
            GLTransitionType.FADE_COLOR -> {
                sink.backdrop = 0xFF000000.toInt()
                from.alpha = (1f - 2f * p).coerceIn(0f, 1f); to.alpha = (2f * p - 1f).coerceIn(0f, 1f)
            }
            GLTransitionType.FADE_GRAYSCALE, GLTransitionType.COLOR_DISTANCE,
            GLTransitionType.CROSSHATCH, GLTransitionType.HONEYCOMB -> {
                from.alpha = 1f - p; to.alpha = p
            }
            GLTransitionType.FLASH_FADE, GLTransitionType.OVEREXPOSURE -> {
                sink.backdrop = 0xFFFFFFFF.toInt()
                val mid = sin(p * PI.toFloat())
                from.alpha = (1f - p - mid * 0.4f).coerceIn(0f, 1f)
                to.alpha = (p - mid * 0.4f).coerceIn(0f, 1f)
            }
            // Slides / pushes (incoming from the right by default)
            GLTransitionType.DIRECTIONAL_SLIDE, GLTransitionType.PARALLAX_PUSH,
            GLTransitionType.STRETCH_SLIDE, GLTransitionType.WHIP_PAN, GLTransitionType.LENS_PUSH -> {
                val e = ease(p)
                from.tx = -e; from.alpha = 1f - 0.35f * e; from.sx = 1f - 0.05f * e
                to.tx = 1f - e
            }
            GLTransitionType.SLIDE_AWAY -> { from.tx = p; to.alpha = 1f }
            GLTransitionType.SPLIT_SLIDE_IN -> {
                val e = ease(p)
                to.left = 0f; to.right = 0.5f
                from.alpha = 1f - e
                // incoming halves slide from both edges (approximated by translate on clipped halves is
                // not expressible per-half here; crossfade + slight inward move reads correctly)
                to.tx = 0f; to.alpha = e
            }
            // Wipes
            GLTransitionType.DIRECTIONAL_WIPE, GLTransitionType.ARROW_WIPE, GLTransitionType.BAND_WIPE,
            GLTransitionType.BILLOW_WIPE, GLTransitionType.BRUSH_WIPE, GLTransitionType.WINDOW_SLICE,
            GLTransitionType.WINDOW_BLINDS -> { to.right = ease(p); from.alpha = 1f }
            GLTransitionType.CLOCK_WIPE, GLTransitionType.RADIAL -> {
                to.circle = ease(p) * 1.5f; from.alpha = 1f
            }
            GLTransitionType.DIAMOND_WIPE -> {
                val e = ease(p); to.left = 0.5f - e * 0.5f; to.right = 0.5f + e * 0.5f
                to.top = 0.5f - e * 0.5f; to.bottom = 0.5f + e * 0.5f; from.alpha = 1f
            }
            GLTransitionType.DOORWAY -> {
                val e = ease(p); to.left = e * 0.5f; to.right = 1f - e * 0.5f; from.alpha = 1f
            }
            GLTransitionType.BOW_TIE, GLTransitionType.BOW_TIE_H -> {
                val e = ease(p); to.circle = -1f
                to.left = 0.5f - e * 0.5f; to.right = 0.5f + e * 0.5f; from.alpha = 1f
            }
            GLTransitionType.RINGS_WIPE -> { to.circle = ease(p) * 1.5f; from.alpha = 1f }
            // Iris
            GLTransitionType.CIRCLE_OPEN, GLTransitionType.CIRCLE_IRIS -> { to.circle = ease(p) * 1.5f; from.alpha = 1f }
            GLTransitionType.RECTANGLE_IRIS -> {
                val e = ease(p)
                to.left = e * 0.5f; to.right = 1f - e * 0.5f; to.top = e * 0.5f; to.bottom = 1f - e * 0.5f
                from.alpha = 1f
            }
            GLTransitionType.IRIS_FOLD -> { to.circle = ease(p) * 1.5f; to.rot = (1f - p) * 30f; from.alpha = 1f }
            GLTransitionType.ZOOM_CIRCLES -> { to.circle = ease(p) * 1.5f; to.sx = 0.85f + p * 0.15f; to.sy = to.sx; from.alpha = 1f }
            // Zooms
            GLTransitionType.CROSS_ZOOM, GLTransitionType.ZOOM_IN_OUT -> {
                val e = ease(p)
                from.sx = 1f + e * 0.5f; from.sy = from.sx; from.alpha = 1f - e
                to.sx = 1.5f - e * 0.5f; to.sy = to.sx; to.alpha = e
            }
            GLTransitionType.SIMPLE_ZOOM -> { to.sx = 0.55f + p * 0.45f; to.sy = to.sx; to.alpha = p; from.alpha = 1f - p }
            GLTransitionType.SIMPLE_ZOOM_OUT -> { from.sx = 1f - p * 0.4f; from.sy = from.sx; from.alpha = 1f - p; to.sx = 1f + (1f - p) * 0.7f; to.sy = to.sx; to.alpha = p }
            GLTransitionType.DREAMY_ZOOM -> {
                from.sx = 1f + p * 0.25f; from.sy = from.sx; from.alpha = 1f - p
                to.sx = 1.25f - p * 0.25f; to.sy = to.sx; to.alpha = p
            }
            GLTransitionType.ZOOM_WIPE -> { to.right = ease(p); to.sx = 1.5f - p * 0.5f; to.sy = to.sx; from.alpha = 1f }
            // 3D-ish (squeeze approximations)
            GLTransitionType.CUBE, GLTransitionType.PUZZLE_CUBE, GLTransitionType.INSIDE_CUBE -> {
                from.sx = (1f - ease(p)).coerceAtLeast(0.02f); from.alpha = 1f
                to.sx = ease(p).coerceAtLeast(0.02f)
            }
            GLTransitionType.BOOK_FLIP, GLTransitionType.SIMPLE_FLIP -> {
                from.sx = (1f - 2f * p).coerceAtLeast(0.02f); from.alpha = if (p < 0.5f) 1f else 0f
                to.sx = (2f * p - 1f).coerceAtLeast(0.02f); to.alpha = if (p < 0.5f) 0f else 1f
            }
            GLTransitionType.CYLINDER_ROLL -> {
                from.ty = -ease(p); from.sy = 1f - ease(p) * 0.3f
                to.ty = 1f - easeOut(p)
            }
            // Warp / motion
            GLTransitionType.SWIRL, GLTransitionType.WHIP_SPIN, GLTransitionType.SPINNING_TOP,
            GLTransitionType.RING_SPIN, GLTransitionType.KALEIDOSCOPE, GLTransitionType.WHIP_TILT -> {
                val rot = sin(p * PI.toFloat()) * 120f
                from.rot = rot; from.alpha = 1f - p; from.sx = 1f - p * 0.3f; from.sy = from.sx
                to.rot = -rot * (1f - p); to.alpha = p; to.sx = 0.8f + p * 0.2f; to.sy = to.sx
            }
            GLTransitionType.RIPPLE -> {
                val wave = sin(p * PI.toFloat() * 4f) * (1f - p) * 0.06f
                from.sx = 1f + wave; from.sy = 1f - wave * 0.6f; from.alpha = 1f - p
                to.alpha = p
            }
            GLTransitionType.BOUNCE -> { to.ty = -(1f - bounce(p)); from.alpha = 1f }
            GLTransitionType.CAMERA_SHAKE -> {
                val jx = sin(p * 40f) * 0.03f * sin(p * PI.toFloat())
                from.tx = jx; from.alpha = 1f - p
                to.tx = -jx * (1f - p); to.alpha = p
            }
            GLTransitionType.POP_IN -> { from.alpha = 1f - p; val s = overshoot(p).coerceAtLeast(0.02f); to.sx = s; to.sy = s; to.alpha = (p * 3f).coerceAtMost(1f) }
            // Light
            GLTransitionType.DREAMY, GLTransitionType.LIGHT_RAYS, GLTransitionType.LIGHT_STREAKS,
            GLTransitionType.SPOTLIGHT_WIPE -> { from.alpha = 1f - p; to.alpha = p }
            GLTransitionType.BURN, GLTransitionType.UNDULATING_BURN -> {
                sink.backdrop = 0xFFFF7828.toInt()
                from.alpha = 1f - p; to.alpha = p
            }
            GLTransitionType.LUMINANCE_MELT, GLTransitionType.DOOM_MELT -> {
                from.ty = p * 0.85f; from.sy = 1f - p * 0.2f
                to.alpha = p * p
            }
            // Stylized / pixel effects: fade fallback (exact in shader paths)
            GLTransitionType.GLITCH, GLTransitionType.GLITCH_BANDS, GLTransitionType.GLITCH_FLICKER,
            GLTransitionType.GLITCH_DISPLACE, GLTransitionType.PIXELIZE, GLTransitionType.PIXEL_STRETCH,
            GLTransitionType.HEXAGONALIZE -> {
                val jt = sin(p * PI.toFloat() * 6f) * 0.02f * sin(p * PI.toFloat())
                from.tx = jt; from.alpha = 1f - p
                to.tx = -jt; to.alpha = p
            }
        }
        from.onTop = sink.onTop
        to.onTop = sink.onTop
        from.backdrop = sink.backdrop
        to.backdrop = sink.backdrop
        return from to to
    }
}
