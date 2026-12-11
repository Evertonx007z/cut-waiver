package com.example.render

import com.example.model.ClipMask
import com.example.model.ClipShapeSpec
import com.example.model.ClipTransform
import com.example.model.ColorGrade
import com.example.model.EffectType
import com.example.model.GLTransitionType
import com.example.model.MediaType
import com.example.model.TimelineClip

/**
 * One thing to draw at a given timeline time, in bottom-to-top draw order.
 *
 * [RenderMath] produces these; the preview and the export compositor consume them. Nothing in
 * this file knows about GL, bitmaps, ExoPlayer or MediaCodec.
 */
data class LayerDraw(
    val clipId: String,
    val trackId: String,
    val media: SourceRef,
    /** Source position to show, already speed-mapped and clamped. */
    val sourceTimeMs: Long,
    /** Clip-local time in ms, used for effect/mask range evaluation. */
    val localMs: Long,
    /** Bottom-to-top index across all visible tracks. */
    val order: Int,
    val transform: ClipTransform,
    val opacity: Float,
    val grade: ColorGrade,
    val fx: List<FxPass>,
    val chromaKeyHex: Long,
    val masks: List<ClipMask>,
    val transition: TransitionDraw?,
    val overlay: OverlayDraw?
)

/** Where the pixels for a layer come from. */
data class SourceRef(
    val assetId: String,
    val uri: String,
    val mediaType: MediaType,
    val sourceWidth: Int,
    val sourceHeight: Int,
    val sourceDurationMs: Long,
    val trimStartMs: Long,
    val speed: Float
) {
    val isPicture: Boolean get() = mediaType == MediaType.VIDEO || mediaType == MediaType.IMAGE
    val isOverlay: Boolean get() = mediaType == MediaType.TEXT || mediaType == MediaType.CAPTION || mediaType == MediaType.SHAPE
}

/** A visual effect with its evaluated parameters at [localMs]. */
data class FxPass(
    val type: EffectType,
    val p1: Float,
    val p2: Float,
    val p3: Float,
    val localMs: Long
)

enum class TransitionRole { FROM, TO }

/**
 * A transition half. Two layers carry the same [pairId]: one [TransitionRole.FROM] and one
 * [TransitionRole.TO]. A renderer blends them with [type] at [progress].
 */
data class TransitionDraw(
    val pairId: String,
    val type: GLTransitionType,
    val progress: Float,
    val role: TransitionRole,
    val smoothness: Float,
    val angleDeg: Float
)

/** Text, caption or shape: rasterised by the overlay engine instead of decoded. */
data class OverlayDraw(
    val clip: TimelineClip,
    val shapeSpec: ClipShapeSpec?
)
