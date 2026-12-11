package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.example.model.ClipMask
import com.example.model.ClipShapeSpec
import com.example.model.EffectType
import com.example.model.MaskCombineMode
import com.example.model.MaskKeyframe
import com.example.model.MaskPoint
import com.example.model.MaskScope
import com.example.model.MaskType
import com.example.model.ShapeKeyframe
import com.example.model.ShapeType
import com.example.model.TimelineClip
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Parametric vector Shape renderer (with keyframe interpolation), multi-layer Mask evaluator
 * (9 mask types including Motion Tracking, Bezier/Polygon, Luma, Chroma, and Magic Subject AI),
 * Chroma Key matte & spill suppressor, and 3-parameter software visual effects engine.
 */
object ShapeAndMaskEngine {

    // ─────────────────────────────────────────────────────────────────────────────
    // SHAPE KEYFRAMING & RENDERING
    // ─────────────────────────────────────────────────────────────────────────────

    fun evaluateShapeAt(spec: ClipShapeSpec, localMs: Long): ClipShapeSpec {
        val kfs = spec.keyframes.sortedBy { it.timeOffsetMs }
        if (kfs.isEmpty()) return spec
        if (localMs <= kfs.first().timeOffsetMs) return applyKeyframe(spec, kfs.first())
        if (localMs >= kfs.last().timeOffsetMs) return applyKeyframe(spec, kfs.last())

        val nextIdx = kfs.indexOfFirst { it.timeOffsetMs >= localMs }.coerceAtLeast(1)
        val prev = kfs[nextIdx - 1]
        val next = kfs[nextIdx]
        val span = (next.timeOffsetMs - prev.timeOffsetMs).coerceAtLeast(1L).toFloat()
        val t = ((localMs - prev.timeOffsetMs) / span).coerceIn(0f, 1f)

        return spec.copy(
            cornerRadiusDp = lerp(prev.cornerRadiusDp, next.cornerRadiusDp, t),
            sides = lerp(prev.sides.toFloat(), next.sides.toFloat(), t).roundToInt().coerceIn(3, 16),
            innerRadiusRatio = lerp(prev.innerRadiusRatio, next.innerRadiusRatio, t).coerceIn(0.15f, 0.9f),
            strokeWidthDp = lerp(prev.strokeWidthDp, next.strokeWidthDp, t).coerceAtLeast(0f),
            fillColorHex = lerpArgb(prev.fillColorHex, next.fillColorHex, t),
            strokeColorHex = lerpArgb(prev.strokeColorHex, next.strokeColorHex, t),
            widthFraction = lerp(prev.widthFraction, next.widthFraction, t).coerceIn(0.05f, 1.0f),
            heightFraction = lerp(prev.heightFraction, next.heightFraction, t).coerceIn(0.05f, 1.0f)
        )
    }

    private fun applyKeyframe(spec: ClipShapeSpec, kf: ShapeKeyframe): ClipShapeSpec {
        return spec.copy(
            cornerRadiusDp = kf.cornerRadiusDp,
            sides = kf.sides,
            innerRadiusRatio = kf.innerRadiusRatio,
            strokeWidthDp = kf.strokeWidthDp,
            fillColorHex = kf.fillColorHex,
            strokeColorHex = kf.strokeColorHex,
            widthFraction = kf.widthFraction,
            heightFraction = kf.heightFraction
        )
    }

    fun snapshotShapeKeyframe(spec: ClipShapeSpec, localMs: Long): ShapeKeyframe {
        return ShapeKeyframe(
            timeOffsetMs = localMs.coerceAtLeast(0L),
            cornerRadiusDp = spec.cornerRadiusDp,
            sides = spec.sides,
            innerRadiusRatio = spec.innerRadiusRatio,
            strokeWidthDp = spec.strokeWidthDp,
            fillColorHex = spec.fillColorHex,
            strokeColorHex = spec.strokeColorHex,
            widthFraction = spec.widthFraction,
            heightFraction = spec.heightFraction
        )
    }

    fun upsertShapeKeyframe(spec: ClipShapeSpec, localMs: Long): ClipShapeSpec {
        val t = localMs.coerceAtLeast(0L)
        val kf = snapshotShapeKeyframe(spec, t)
        val updated = spec.keyframes.filterNot { abs(it.timeOffsetMs - t) <= 35L } + kf
        return spec.copy(keyframes = updated.sortedBy { it.timeOffsetMs })
    }

    fun toggleShapeKeyframeAt(spec: ClipShapeSpec, localMs: Long): ClipShapeSpec {
        val t = localMs.coerceAtLeast(0L)
        val existing = spec.keyframes.any { abs(it.timeOffsetMs - t) <= 35L }
        return if (existing) {
            spec.copy(keyframes = spec.keyframes.filterNot { abs(it.timeOffsetMs - t) <= 35L })
        } else {
            upsertShapeKeyframe(spec, t)
        }
    }

    fun renderShapeBitmap(rawSpec: ClipShapeSpec, localMs: Long, w: Int, h: Int): Bitmap {
        val spec = evaluateShapeAt(rawSpec, localMs)
        val bmp = Bitmap.createBitmap(w.coerceAtLeast(2), h.coerceAtLeast(2), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val refScale = min(w, h) / 720f

        val boxW = (w * spec.widthFraction.coerceIn(0.05f, 0.96f)).coerceAtLeast(12f)
        val boxH = (h * spec.heightFraction.coerceIn(0.05f, 0.96f)).coerceAtLeast(12f)
        val left = (w - boxW) * 0.5f
        val top = (h - boxH) * 0.5f
        val rect = RectF(left, top, left + boxW, top + boxH)

        val cornerPx = (spec.cornerRadiusDp * refScale).coerceIn(0f, min(boxW, boxH) * 0.5f)
        val strokePx = (spec.strokeWidthDp * refScale).coerceIn(0f, min(boxW, boxH) * 0.25f)

        val fillAlphaInt = (((spec.fillColorHex ushr 24) and 0xFF) * spec.fillAlpha.coerceIn(0f, 1f))
            .roundToInt().coerceIn(0, 255)
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = (fillAlphaInt shl 24) or (spec.fillColorHex.toInt() and 0x00FFFFFF)
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = spec.strokeColorHex.toInt()
        }

        val path = buildShapePath(spec, rect, cornerPx)
        if (spec.type != ShapeType.LINE && fillAlphaInt > 0) {
            canvas.drawPath(path, fillPaint)
        }
        if (strokePx > 0.5f) {
            canvas.drawPath(path, strokePaint)
        } else if (spec.type == ShapeType.LINE) {
            strokePaint.strokeWidth = max(4f * refScale, 2f)
            strokePaint.color = spec.fillColorHex.toInt()
            canvas.drawPath(path, strokePaint)
        }
        return bmp
    }

    private fun buildShapePath(spec: ClipShapeSpec, rect: RectF, cornerPx: Float): Path {
        val path = Path()
        val cx = rect.centerX()
        val cy = rect.centerY()
        val rx = rect.width() * 0.5f
        val ry = rect.height() * 0.5f

        when (spec.type) {
            ShapeType.RECTANGLE -> path.addRoundRect(rect, cornerPx.coerceAtMost(min(rx, ry) * 0.25f), cornerPx.coerceAtMost(min(rx, ry) * 0.25f), Path.Direction.CW)
            ShapeType.ROUNDED_RECT -> path.addRoundRect(rect, cornerPx.coerceAtLeast(min(rx, ry) * 0.14f), cornerPx.coerceAtLeast(min(rx, ry) * 0.14f), Path.Direction.CW)
            ShapeType.CIRCLE -> {
                val r = min(rx, ry)
                path.addCircle(cx, cy, r, Path.Direction.CW)
            }
            ShapeType.ELLIPSE -> path.addOval(rect, Path.Direction.CW)
            ShapeType.TRIANGLE -> {
                path.moveTo(cx, rect.top)
                path.lineTo(rect.right, rect.bottom)
                path.lineTo(rect.left, rect.bottom)
                path.close()
            }
            ShapeType.POLYGON -> {
                val n = spec.sides.coerceIn(3, 16)
                val r = min(rx, ry)
                for (i in 0 until n) {
                    val angle = -PI * 0.5 + i * (2.0 * PI / n)
                    val x = cx + cos(angle).toFloat() * r * (rx / r.coerceAtLeast(1f))
                    val y = cy + sin(angle).toFloat() * r * (ry / r.coerceAtLeast(1f))
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
            }
            ShapeType.STAR -> {
                val pts = spec.sides.coerceIn(4, 12)
                val innerRatio = spec.innerRadiusRatio.coerceIn(0.2f, 0.85f)
                val totalVerts = pts * 2
                for (i in 0 until totalVerts) {
                    val angle = -PI * 0.5 + i * (PI / pts)
                    val scale = if (i % 2 == 0) 1f else innerRatio
                    val x = cx + cos(angle).toFloat() * rx * scale
                    val y = cy + sin(angle).toFloat() * ry * scale
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
            }
            ShapeType.ARROW -> {
                val shaftH = rect.height() * 0.34f
                val headX = rect.left + rect.width() * 0.58f
                path.moveTo(rect.left, cy - shaftH * 0.5f)
                path.lineTo(headX, cy - shaftH * 0.5f)
                path.lineTo(headX, rect.top)
                path.lineTo(rect.right, cy)
                path.lineTo(headX, rect.bottom)
                path.lineTo(headX, cy + shaftH * 0.5f)
                path.lineTo(rect.left, cy + shaftH * 0.5f)
                path.close()
            }
            ShapeType.HEART -> {
                val w = rect.width()
                val h = rect.height()
                path.moveTo(cx, rect.top + h * 0.26f)
                path.cubicTo(
                    cx - w * 0.05f, rect.top,
                    rect.left, rect.top + h * 0.04f,
                    rect.left, rect.top + h * 0.36f
                )
                path.cubicTo(
                    rect.left, rect.top + h * 0.65f,
                    cx - w * 0.14f, rect.top + h * 0.84f,
                    cx, rect.bottom
                )
                path.cubicTo(
                    cx + w * 0.14f, rect.top + h * 0.84f,
                    rect.right, rect.top + h * 0.65f,
                    rect.right, rect.top + h * 0.36f
                )
                path.cubicTo(
                    rect.right, rect.top + h * 0.04f,
                    cx + w * 0.05f, rect.top,
                    cx, rect.top + h * 0.26f
                )
                path.close()
            }
            ShapeType.CALLOUT -> {
                val bodyBottom = rect.bottom - rect.height() * 0.20f
                val body = RectF(rect.left, rect.top, rect.right, bodyBottom)
                val r = cornerPx.coerceAtLeast(min(body.width(), body.height()) * 0.15f)
                path.addRoundRect(body, r, r, Path.Direction.CW)
                val tail = Path().apply {
                    moveTo(rect.left + rect.width() * 0.24f, bodyBottom - 2f)
                    lineTo(rect.left + rect.width() * 0.16f, rect.bottom)
                    lineTo(rect.left + rect.width() * 0.38f, bodyBottom - 2f)
                    close()
                }
                path.op(tail, Path.Op.UNION)
            }
            ShapeType.LINE -> {
                path.moveTo(rect.left, cy)
                path.lineTo(rect.right, cy)
            }
        }
        return path
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // MASK KEYFRAMING & COMPOSITE MATTE EVALUATION
    // ─────────────────────────────────────────────────────────────────────────────

    fun evaluateMaskAt(mask: ClipMask, localMs: Long): ClipMask {
        val kfs = mask.keyframes.sortedBy { it.timeOffsetMs }
        if (kfs.isEmpty()) return mask
        if (localMs <= kfs.first().timeOffsetMs) return applyMaskKf(mask, kfs.first())
        if (localMs >= kfs.last().timeOffsetMs) return applyMaskKf(mask, kfs.last())

        val nextIdx = kfs.indexOfFirst { it.timeOffsetMs >= localMs }.coerceAtLeast(1)
        val prev = kfs[nextIdx - 1]
        val next = kfs[nextIdx]
        val span = (next.timeOffsetMs - prev.timeOffsetMs).coerceAtLeast(1L).toFloat()
        val t = ((localMs - prev.timeOffsetMs) / span).coerceIn(0f, 1f)

        val interpPoints = if (prev.points.size == next.points.size && prev.points.isNotEmpty()) {
            prev.points.indices.map { i ->
                val p0 = prev.points[i]
                val p1 = next.points[i]
                MaskPoint(
                    x = lerp(p0.x, p1.x, t),
                    y = lerp(p0.y, p1.y, t),
                    cpInX = lerp(p0.cpInX, p1.cpInX, t),
                    cpInY = lerp(p0.cpInY, p1.cpInY, t),
                    cpOutX = lerp(p0.cpOutX, p1.cpOutX, t),
                    cpOutY = lerp(p0.cpOutY, p1.cpOutY, t)
                )
            }
        } else mask.points

        return mask.copy(
            centerX = lerp(prev.centerX, next.centerX, t),
            centerY = lerp(prev.centerY, next.centerY, t),
            width = lerp(prev.width, next.width, t).coerceIn(0.02f, 2f),
            height = lerp(prev.height, next.height, t).coerceIn(0.02f, 2f),
            rotationDeg = lerp(prev.rotationDeg, next.rotationDeg, t),
            cornerRadius = lerp(prev.cornerRadius, next.cornerRadius, t).coerceIn(0f, 0.5f),
            feather = lerp(prev.feather, next.feather, t).coerceIn(0f, 1f),
            expansion = lerp(prev.expansion, next.expansion, t).coerceIn(-0.5f, 0.5f),
            opacity = lerp(prev.opacity, next.opacity, t).coerceIn(0f, 1f),
            points = interpPoints
        )
    }

    private fun applyMaskKf(mask: ClipMask, kf: MaskKeyframe): ClipMask {
        return mask.copy(
            centerX = kf.centerX,
            centerY = kf.centerY,
            width = kf.width,
            height = kf.height,
            rotationDeg = kf.rotationDeg,
            cornerRadius = kf.cornerRadius,
            feather = kf.feather,
            expansion = kf.expansion,
            opacity = kf.opacity,
            points = if (kf.points.isNotEmpty()) kf.points else mask.points
        )
    }

    fun upsertMaskKeyframe(mask: ClipMask, localMs: Long): ClipMask {
        val t = localMs.coerceAtLeast(0L)
        val kf = MaskKeyframe(
            timeOffsetMs = t,
            centerX = mask.centerX,
            centerY = mask.centerY,
            width = mask.width,
            height = mask.height,
            rotationDeg = mask.rotationDeg,
            cornerRadius = mask.cornerRadius,
            feather = mask.feather,
            expansion = mask.expansion,
            opacity = mask.opacity,
            points = mask.points
        )
        val updated = mask.keyframes.filterNot { abs(it.timeOffsetMs - t) <= 35L } + kf
        return mask.copy(keyframes = updated.sortedBy { it.timeOffsetMs })
    }

    fun toggleMaskKeyframeAt(mask: ClipMask, localMs: Long): ClipMask {
        val t = localMs.coerceAtLeast(0L)
        val exists = mask.keyframes.any { abs(it.timeOffsetMs - t) <= 35L }
        return if (exists) {
            mask.copy(keyframes = mask.keyframes.filterNot { abs(it.timeOffsetMs - t) <= 35L })
        } else {
            upsertMaskKeyframe(mask, t)
        }
    }

    /**
     * Computes combined per-pixel alpha matte [0f..1f] for all enabled masks matching [desiredScope]
     * active at [localMs]. Returns null if no matching active masks exist.
     */
    fun buildCombinedAlphaMask(
        src: Bitmap,
        masks: List<ClipMask>,
        localMs: Long,
        desiredScope: MaskScope,
        aiSubjectMatteProvider: ((Bitmap) -> FloatArray)? = null
    ): FloatArray? {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val needsPixels = masks.any {
            it.enabled && it.scope == desiredScope && localMs in it.rangeStartMs..it.rangeEndMs &&
                (it.type == MaskType.LUMA || it.type == MaskType.CHROMA || it.type == MaskType.MAGIC_AI)
        }
        val pixels = if (needsPixels) IntArray(w * h).also { src.getPixels(it, 0, w, 0, 0, w, h) } else null
        return buildCombinedAlphaMaskAtSize(
            w = w,
            h = h,
            masks = masks,
            localMs = localMs,
            desiredScope = desiredScope,
            srcPixels = pixels,
            srcForAi = if (needsPixels) src else null,
            aiSubjectMatteProvider = aiSubjectMatteProvider
        )
    }

    /**
     * Matte rasterisation at an explicit size, for a renderer that already knows its canvas
     * (export draws at the project size and never decodes a full CPU frame).
     *
     * Pixel-derived masks (luma, chroma, magic AI) need [srcPixels]/[srcForAi]; when they are
     * absent those masks contribute 1.0 (no cutout) rather than silently changing the shape.
     */
    fun buildCombinedAlphaMaskAtSize(
        w: Int,
        h: Int,
        masks: List<ClipMask>,
        localMs: Long,
        desiredScope: MaskScope,
        srcPixels: IntArray? = null,
        srcForAi: Bitmap? = null,
        aiSubjectMatteProvider: ((Bitmap) -> FloatArray)? = null
    ): FloatArray? {
        val active = masks.filter {
            it.enabled && it.scope == desiredScope && localMs in it.rangeStartMs..it.rangeEndMs
        }
        if (active.isEmpty()) return null

        val width = w.coerceAtLeast(1)
        val height = h.coerceAtLeast(1)
        val total = width * height
        var acc: FloatArray? = null
        var pixels = srcPixels

        for (rawMask in active) {
            val w = width
            val h = height
            val m = evaluateMaskAt(rawMask, localMs)
            val single = when (m.type) {
                MaskType.CIRCLE -> rasterizeEllipseMask(w, h, m)
                MaskType.RECTANGLE, MaskType.TRACKING -> rasterizeRectMask(w, h, m)
                MaskType.POLYGON -> rasterizePathMask(w, h, m, bezier = false)
                MaskType.BEZIER -> rasterizePathMask(w, h, m, bezier = true)
                MaskType.LINEAR_GRADIENT -> rasterizeLinearGradientMask(w, h, m)
                MaskType.LUMA -> {
                    if (pixels == null) FloatArray(total) { 1f } else rasterizeLumaMask(pixels, m)
                }
                MaskType.CHROMA -> {
                    if (pixels == null) FloatArray(total) { 1f } else rasterizeChromaMask(pixels, m)
                }
                MaskType.MAGIC_AI -> {
                    val src = srcForAi
                    if (src == null) {
                        FloatArray(total) { 1f }
                    } else {
                        val baseMatte = aiSubjectMatteProvider?.invoke(src)
                            ?: OnnxSpeechAndMaskEngine.fallbackSaliencyMatte(src)
                        applyExpansionAndFeather(baseMatte, w, h, m.expansion, m.feather)
                    }
                }
            }

            val op = m.opacity.coerceIn(0f, 1f)
            for (i in 0 until total) {
                val baseVal = single[i].coerceIn(0f, 1f)
                val v = (if (m.inverted) 1f - baseVal else baseVal) * op
                single[i] = v
            }

            if (acc == null) {
                acc = if (m.combineMode == MaskCombineMode.SUBTRACT) {
                    FloatArray(total) { (1f - single[it]).coerceIn(0f, 1f) }
                } else {
                    single
                }
            } else {
                when (m.combineMode) {
                    MaskCombineMode.ADD -> for (i in 0 until total) acc[i] = max(acc[i], single[i])
                    MaskCombineMode.SUBTRACT -> for (i in 0 until total) acc[i] = (acc[i] * (1f - single[i])).coerceIn(0f, 1f)
                    MaskCombineMode.INTERSECT -> for (i in 0 until total) acc[i] = (acc[i] * single[i]).coerceIn(0f, 1f)
                }
            }
        }
        return acc
    }

    private fun rasterizeEllipseMask(w: Int, h: Int, m: ClipMask): FloatArray {
        val out = FloatArray(w * h)
        val cx = m.centerX * w
        val cy = m.centerY * h
        val rx = (m.width * 0.5f + m.expansion * 0.5f).coerceAtLeast(0.01f) * w
        val ry = (m.height * 0.5f + m.expansion * 0.5f).coerceAtLeast(0.01f) * h
        val rad = Math.toRadians(-m.rotationDeg.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        val featherAmt = m.feather.coerceIn(0f, 1f)

        for (y in 0 until h) {
            val dy0 = y - cy
            val rowOff = y * w
            for (x in 0 until w) {
                val dx0 = x - cx
                val rxp = dx0 * c - dy0 * s
                val ryp = dx0 * s + dy0 * c
                val d = sqrt((rxp / rx) * (rxp / rx) + (ryp / ry) * (ryp / ry))
                out[rowOff + x] = if (featherAmt <= 0.005f) {
                    if (d <= 1f) 1f else 0f
                } else {
                    1f - smoothStep(1f - featherAmt * 0.7f, 1f + featherAmt * 0.7f, d)
                }
            }
        }
        return out
    }

    private fun rasterizeRectMask(w: Int, h: Int, m: ClipMask): FloatArray {
        val out = FloatArray(w * h)
        val cx = m.centerX * w
        val cy = m.centerY * h
        val hw = (m.width * 0.5f + m.expansion * 0.5f).coerceAtLeast(0.01f) * w
        val hh = (m.height * 0.5f + m.expansion * 0.5f).coerceAtLeast(0.01f) * h
        val cr = m.cornerRadius.coerceIn(0f, 0.5f) * min(hw, hh) * 2f
        val rad = Math.toRadians(-m.rotationDeg.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        val featherPx = m.feather.coerceIn(0f, 1f) * min(w, h) * 0.25f

        for (y in 0 until h) {
            val dy0 = y - cy
            val rowOff = y * w
            for (x in 0 until w) {
                val dx0 = x - cx
                val px = abs(dx0 * c - dy0 * s)
                val py = abs(dx0 * s + dy0 * c)
                val qx = px - (hw - cr)
                val qy = py - (hh - cr)
                val dist = hypot(max(qx, 0f), max(qy, 0f)) + min(max(qx, qy), 0f) - cr
                out[rowOff + x] = if (featherPx <= 0.5f) {
                    if (dist <= 0f) 1f else 0f
                } else {
                    1f - smoothStep(-featherPx, featherPx, dist)
                }
            }
        }
        return out
    }

    private fun rasterizePathMask(w: Int, h: Int, m: ClipMask, bezier: Boolean): FloatArray {
        val maskBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
        val canvas = Canvas(maskBmp)
        val path = Path()
        val pts = if (m.points.size >= 3) m.points else listOf(
            MaskPoint(0.5f, 0.2f), MaskPoint(0.8f, 0.5f), MaskPoint(0.5f, 0.8f), MaskPoint(0.2f, 0.5f)
        )
        val scaleOffset = (1f + m.expansion).coerceIn(0.2f, 2.2f)
        fun mapPt(p: MaskPoint): PointF {
            val nx = ((p.x - 0.5f) * scaleOffset + m.centerX) * w
            val ny = ((p.y - 0.5f) * scaleOffset + m.centerY) * h
            return PointF(nx, ny)
        }

        val mapped = pts.map(::mapPt)
        if (!bezier) {
            mapped.forEachIndexed { idx, p ->
                if (idx == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }
            path.close()
        } else {
            val n = mapped.size
            val mid0 = PointF((mapped[0].x + mapped[n - 1].x) * 0.5f, (mapped[0].y + mapped[n - 1].y) * 0.5f)
            path.moveTo(mid0.x, mid0.y)
            for (i in 0 until n) {
                val curr = mapped[i]
                val next = mapped[(i + 1) % n]
                val midX = (curr.x + next.x) * 0.5f
                val midY = (curr.y + next.y) * 0.5f
                path.quadTo(curr.x, curr.y, midX, midY)
            }
            path.close()
        }

        val mat = Matrix().apply {
            postRotate(m.rotationDeg, m.centerX * w, m.centerY * h)
        }
        path.transform(mat)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.WHITE
        }
        canvas.drawPath(path, paint)

        val raw = FloatArray(w * h)
        val px = IntArray(w * h)
        maskBmp.getPixels(px, 0, w, 0, 0, w, h)
        maskBmp.recycle()
        for (i in px.indices) {
            raw[i] = ((px[i] ushr 24) and 0xFF) / 255f
        }
        val blurR = (m.feather * min(w, h) * 0.08f).roundToInt()
        return if (blurR > 0) separableBoxBlurAlpha(raw, w, h, blurR) else raw
    }

    private fun rasterizeLinearGradientMask(w: Int, h: Int, m: ClipMask): FloatArray {
        val out = FloatArray(w * h)
        val cx = m.centerX * w
        val cy = m.centerY * h
        val rad = Math.toRadians(m.rotationDeg.toDouble())
        val nx = cos(rad).toFloat()
        val ny = sin(rad).toFloat()
        val halfSpan = max(m.feather, 0.02f) * max(w, h) * 0.45f
        val expPx = m.expansion * max(w, h) * 0.35f

        for (y in 0 until h) {
            val dy = y - cy
            val rowOff = y * w
            for (x in 0 until w) {
                val dx = x - cx
                val proj = dx * nx + dy * ny - expPx
                out[rowOff + x] = 1f - smoothStep(-halfSpan, halfSpan, proj)
            }
        }
        return out
    }

    private fun rasterizeLumaMask(pixels: IntArray, m: ClipMask): FloatArray {
        val out = FloatArray(pixels.size)
        val lo = (m.thresholdMin - m.expansion * 0.3f).coerceIn(0f, 1f)
        val hi = (m.thresholdMax + m.expansion * 0.3f).coerceIn(lo + 0.01f, 1f)
        val soft = m.feather.coerceIn(0.01f, 0.4f) * 0.45f
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = ((c ushr 16) and 0xFF) / 255f
            val g = ((c ushr 8) and 0xFF) / 255f
            val b = (c and 0xFF) / 255f
            val luma = 0.299f * r + 0.587f * g + 0.114f * b
            val inLow = smoothStep(lo - soft, lo + soft, luma)
            val inHigh = 1f - smoothStep(hi - soft, hi + soft, luma)
            out[i] = (inLow * inHigh).coerceIn(0f, 1f)
        }
        return out
    }

    private fun rasterizeChromaMask(pixels: IntArray, m: ClipMask): FloatArray {
        val out = FloatArray(pixels.size)
        val targetHue = ((m.chromaHueDeg % 360f) + 360f) % 360f
        val tolDeg = (12f + m.width * 70f + m.expansion * 40f).coerceIn(6f, 150f)
        val softDeg = (6f + m.feather * 45f).coerceIn(2f, 60f)
        val hsv = FloatArray(3)
        for (i in pixels.indices) {
            Color.colorToHSV(pixels[i], hsv)
            val diffRaw = abs(hsv[0] - targetHue)
            val hueDist = min(diffRaw, 360f - diffRaw)
            val satGate = smoothStep(0.12f, 0.32f, hsv[1])
            val valGate = smoothStep(0.08f, 0.22f, hsv[2])
            val hueMatch = 1f - smoothStep(tolDeg - softDeg, tolDeg + softDeg, hueDist)
            out[i] = (hueMatch * satGate * valGate).coerceIn(0f, 1f)
        }
        return out
    }

    private fun applyExpansionAndFeather(src: FloatArray, w: Int, h: Int, expansion: Float, feather: Float): FloatArray {
        val bias = expansion * 0.45f
        val out = FloatArray(src.size) { i -> (src[i] + bias).coerceIn(0f, 1f) }
        val r = (feather * min(w, h) * 0.05f).roundToInt()
        return if (r > 0) separableBoxBlurAlpha(out, w, h, r) else out
    }

    fun applyAlphaMatte(bmp: Bitmap, matte: FloatArray): Bitmap {
        val w = bmp.width
        val h = bmp.height
        if (matte.size < w * h) return bmp
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        for (i in px.indices) {
            val c = px[i]
            val origA = (c ushr 24) and 0xFF
            val newA = (origA * matte[i].coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
            px[i] = (newA shl 24) or (c and 0x00FFFFFF)
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    fun blendWithEffectMatte(orig: Bitmap, fxBmp: Bitmap, matte: FloatArray): Bitmap {
        val w = orig.width
        val h = orig.height
        if (fxBmp.width != w || fxBmp.height != h || matte.size < w * h) return fxBmp
        val pOrig = IntArray(w * h)
        val pFx = IntArray(w * h)
        orig.getPixels(pOrig, 0, w, 0, 0, w, h)
        fxBmp.getPixels(pFx, 0, w, 0, 0, w, h)
        for (i in pOrig.indices) {
            val t = matte[i].coerceIn(0f, 1f)
            if (t <= 0.002f) continue
            if (t >= 0.998f) {
                pOrig[i] = pFx[i]
                continue
            }
            val c0 = pOrig[i]
            val c1 = pFx[i]
            val a = lerp(((c0 ushr 24) and 0xFF).toFloat(), ((c1 ushr 24) and 0xFF).toFloat(), t).roundToInt().coerceIn(0, 255)
            val r = lerp(((c0 ushr 16) and 0xFF).toFloat(), ((c1 ushr 16) and 0xFF).toFloat(), t).roundToInt().coerceIn(0, 255)
            val g = lerp(((c0 ushr 8) and 0xFF).toFloat(), ((c1 ushr 8) and 0xFF).toFloat(), t).roundToInt().coerceIn(0, 255)
            val b = lerp((c0 and 0xFF).toFloat(), (c1 and 0xFF).toFloat(), t).roundToInt().coerceIn(0, 255)
            pOrig[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        return Bitmap.createBitmap(pOrig, w, h, Bitmap.Config.ARGB_8888)
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // MOTION TRACKER (SAD Block Matching across Clip Frames)
    // ─────────────────────────────────────────────────────────────────────────────

    suspend fun trackMotionRegionAcrossClip(
        context: Context,
        clip: TimelineClip,
        seedCenterX: Float,
        seedCenterY: Float,
        regionW: Float,
        regionH: Float,
        stepMs: Long = 220L
    ): List<MaskKeyframe> {
        val uriStr = clip.proxyUriString ?: clip.uriString
        if (uriStr.isBlank()) {
            return listOf(
                MaskKeyframe(0L, seedCenterX, seedCenterY, regionW, regionH),
                MaskKeyframe(clip.durationMs, seedCenterX, seedCenterY, regionW, regionH)
            )
        }
        val retriever = MediaMetadataRetriever()
        return try {
            val uri = Uri.parse(uriStr)
            if (uri.scheme == "file" || uri.scheme == null) {
                val path = uri.path ?: return emptyList()
                if (!File(path).exists()) return emptyList()
                retriever.setDataSource(path)
            } else {
                retriever.setDataSource(context, uri)
            }

            val keys = ArrayList<MaskKeyframe>()
            var curX = seedCenterX.coerceIn(0.08f, 0.92f)
            var curY = seedCenterY.coerceIn(0.08f, 0.92f)
            var prevLuma: FloatArray? = null
            val sampleW = 128
            val sampleH = 72

            var localMs = 0L
            while (localMs <= clip.durationMs) {
                val srcMs = (clip.trimStartMs + (localMs * clip.speed).toLong()).coerceAtLeast(0L)
                val rawBmp = retriever.getFrameAtTime(srcMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST)
                if (rawBmp != null) {
                    val small = Bitmap.createScaledBitmap(rawBmp, sampleW, sampleH, true)
                    if (small !== rawBmp) rawBmp.recycle()
                    val luma = extractLumaGrid(small, sampleW, sampleH)
                    small.recycle()

                    if (prevLuma != null) {
                        val (nx, ny) = findBestTemplateMatch(
                            prevLuma, luma, sampleW, sampleH, curX, curY, regionW, regionH
                        )
                        curX = nx
                        curY = ny
                    }
                    prevLuma = luma
                }
                keys.add(
                    MaskKeyframe(
                        timeOffsetMs = localMs,
                        centerX = curX,
                        centerY = curY,
                        width = regionW,
                        height = regionH
                    )
                )
                if (localMs == clip.durationMs) break
                localMs = min(clip.durationMs, localMs + stepMs)
            }
            keys
        } catch (_: Throwable) {
            listOf(MaskKeyframe(0L, seedCenterX, seedCenterY, regionW, regionH))
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun extractLumaGrid(bmp: Bitmap, w: Int, h: Int): FloatArray {
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        return FloatArray(w * h) { i ->
            val c = px[i]
            (0.299f * ((c ushr 16) and 0xFF) +
                0.587f * ((c ushr 8) and 0xFF) +
                0.114f * (c and 0xFF)) / 255f
        }
    }

    private fun findBestTemplateMatch(
        prev: FloatArray,
        curr: FloatArray,
        w: Int,
        h: Int,
        cxNorm: Float,
        cyNorm: Float,
        rwNorm: Float,
        rhNorm: Float
    ): Pair<Float, Float> {
        val cx = (cxNorm * w).roundToInt()
        val cy = (cyNorm * h).roundToInt()
        val halfW = (rwNorm * w * 0.25f).roundToInt().coerceIn(4, 14)
        val halfH = (rhNorm * h * 0.25f).roundToInt().coerceIn(4, 14)
        val searchR = 9

        var bestDx = 0
        var bestDy = 0
        var bestSad = Float.MAX_VALUE

        for (dy in -searchR..searchR step 2) {
            for (dx in -searchR..searchR step 2) {
                var sad = 0f
                var count = 0
                for (py in -halfH..halfH step 2) {
                    val sy = (cy + py).coerceIn(0, h - 1)
                    val ty = (cy + py + dy).coerceIn(0, h - 1)
                    for (px in -halfW..halfW step 2) {
                        val sx = (cx + px).coerceIn(0, w - 1)
                        val tx = (cx + px + dx).coerceIn(0, w - 1)
                        sad += abs(prev[sy * w + sx] - curr[ty * w + tx])
                        count++
                    }
                }
                val avg = if (count > 0) sad / count else Float.MAX_VALUE
                if (avg < bestSad) {
                    bestSad = avg
                    bestDx = dx
                    bestDy = dy
                }
            }
        }
        val nextX = ((cx + bestDx).toFloat() / w).coerceIn(0.06f, 0.94f)
        val nextY = ((cy + bestDy).toFloat() / h).coerceIn(0.06f, 0.94f)
        return nextX to nextY
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // CHROMA KEY & 3-PARAM VISUAL EFFECTS PREVIEW ENGINE
    // ─────────────────────────────────────────────────────────────────────────────

    fun applyChromaKey(
        src: Bitmap,
        keyColorHex: Long,
        keyMixParam: Float,
        toleranceParam: Float,
        edgeSpillParam: Float
    ): Bitmap {
        val mixStrength = smoothStep(0f, 0.45f, keyMixParam.coerceIn(0f, 1f))
        if (mixStrength <= 0.005f) return src

        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)

        val keyInt = keyColorHex.toInt()
        val keyR = (keyInt ushr 16) and 0xFF
        val keyG = (keyInt ushr 8) and 0xFF
        val keyB = keyInt and 0xFF

        val keyHsv = FloatArray(3)
        Color.colorToHSV(keyInt, keyHsv)
        val targetHue = keyHsv[0]
        val isChromaticKey = keyHsv[1] >= 0.16f && keyHsv[2] >= 0.12f

        val tolDeg = (12f + toleranceParam * 74f).coerceIn(10f, 92f)
        val featherDeg = (8f + toleranceParam * 22f).coerceIn(6f, 34f)
        val rgbTolNorm = (0.08f + toleranceParam * 0.42f).coerceIn(0.06f, 0.56f)
        val rgbFeather = (0.04f + edgeSpillParam * 0.16f).coerceIn(0.03f, 0.24f)
        val spillStrength = edgeSpillParam.coerceIn(0f, 1f)

        val spillChannel = when {
            keyG >= keyR + 12 && keyG >= keyB + 12 -> 1
            keyB >= keyR + 12 && keyB >= keyG + 12 -> 2
            keyR >= keyG + 12 && keyR >= keyB + 12 -> 0
            else -> -1
        }

        val hsv = FloatArray(3)
        for (i in px.indices) {
            val c = px[i]
            val a = (c ushr 24) and 0xFF
            if (a == 0) continue

            var r = (c ushr 16) and 0xFF
            var g = (c ushr 8) and 0xFF
            var b = c and 0xFF

            val dr = (r - keyR).toFloat()
            val dg = (g - keyG).toFloat()
            val db = (b - keyB).toFloat()
            val distRgbNorm = sqrt(dr * dr + dg * dg + db * db) / 441.67297f
            val rgbKey = 1f - smoothStep(rgbTolNorm - rgbFeather, rgbTolNorm + rgbFeather, distRgbNorm)

            val rawScore = if (isChromaticKey) {
                Color.colorToHSV(c, hsv)
                val dRaw = abs(hsv[0] - targetHue)
                val hueDist = min(dRaw, 360f - dRaw)
                val satGate = smoothStep(0.10f, 0.28f, hsv[1])
                val valGate = smoothStep(0.06f, 0.18f, hsv[2])
                val hueKey = (1f - smoothStep(tolDeg - featherDeg, tolDeg + featherDeg, hueDist)) * satGate * valGate
                max(rgbKey, hueKey * (1f - smoothStep(0.32f, 0.72f, distRgbNorm) * 0.45f))
            } else {
                rgbKey
            }

            val keyScore = (rawScore * mixStrength).coerceIn(0f, 1f)
            val newAlpha = (a * (1f - keyScore)).roundToInt().coerceIn(0, 255)

            if (spillStrength > 0.02f && newAlpha > 0 && spillChannel >= 0) {
                when (spillChannel) {
                    1 -> {
                        val avg = (r + b) * 0.5f
                        if (g > avg) g = (g - (g - avg) * spillStrength * (0.35f + 0.65f * keyScore)).roundToInt().coerceIn(0, 255)
                    }
                    2 -> {
                        val avg = (r + g) * 0.5f
                        if (b > avg) b = (b - (b - avg) * spillStrength * (0.35f + 0.65f * keyScore)).roundToInt().coerceIn(0, 255)
                    }
                    0 -> {
                        val avg = (g + b) * 0.5f
                        if (r > avg) r = (r - (r - avg) * spillStrength * (0.35f + 0.65f * keyScore)).roundToInt().coerceIn(0, 255)
                    }
                }
            }
            px[i] = (newAlpha shl 24) or (r shl 16) or (g shl 8) or b
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    fun applyVisualEffect(
        src: Bitmap,
        type: EffectType,
        p1: Float,
        p2: Float,
        p3: Float,
        keyColorHex: Long,
        localMs: Long
    ): Bitmap {
        return when (type) {
            EffectType.CHROMA_KEY -> applyChromaKey(src, keyColorHex, p1, p2, p3)
            EffectType.DRIFT_BLUR -> {
                val radius = (2 + (p1 * 18f).roundToInt()).coerceIn(1, 20)
                val blurred = fastBoxBlurBitmap(src, radius)
                val mix = (0.35f + p1 * 0.65f * (0.5f + p3 * 0.5f)).coerceIn(0.18f, 1f)
                blendBitmaps(src, blurred, mix)
            }
            EffectType.CINEMA_DOF -> {
                val blurRad = (2 + (p1 * 15f).roundToInt()).coerceIn(2, 18)
                val blurred = fastBoxBlurBitmap(src, blurRad)
                val focusRadius = (0.14f + p2 * 0.46f).coerceIn(0.10f, 0.72f)
                val rimWarmth = p3.coerceIn(0f, 1f)
                blendDofCenterFocus(src, blurred, focusRadius, rimWarmth)
            }
            EffectType.GLOW -> {
                val radius = (4 + (p1 * 12f).roundToInt()).coerceIn(3, 18)
                val bloomSrc = fastBoxBlurBitmap(src, radius)
                applyGlowBitmap(src, bloomSrc, amount = p1, threshold = 0.12f + p2 * 0.50f, warmth = p3)
            }
            EffectType.VIGNETTE -> applyVignetteBitmap(src, amount = p1, midpoint = 0.22f + p2 * 0.52f, feather = p3)
            EffectType.FILM_GRAIN -> applyGrainBitmap(src, strength = p1, grainSize = p2, shadowBias = p3, seed = localMs)
            EffectType.CHROMATIC -> applyChromaticBitmap(src, shift = p1, angle = p2, falloff = p3)
            EffectType.SHARPEN -> applyUnsharpBitmap(src, amount = p1, radiusParam = p2, thresholdParam = p3)
            EffectType.GLITCH_VHS -> applyGlitchVhsBitmap(src, intensity = p1, scanline = p2, jitter = p3, seed = localMs)
            EffectType.RADIAL_BLUR -> applyRadialBlurBitmap(src, amount = p1, focus = p2, softness = p3)
            EffectType.PIXELATE -> applyPixelateBitmap(src, blockParam = p1, gridParam = p2, mixParam = p3)
            EffectType.MIRROR_FLIP -> applyMirrorFlipBitmap(src, mixParam = p1, modeParam = p2, flipParam = p3)
            EffectType.POSTERIZE -> applyPosterizeBitmap(src, levelsParam = p1, edgeParam = p2, vibranceParam = p3)
            else -> src
        }
    }

    private fun applyGlowBitmap(src: Bitmap, bloom: Bitmap, amount: Float, threshold: Float, warmth: Float): Bitmap {
        val w = src.width
        val h = src.height
        val sPx = IntArray(w * h)
        val bPx = IntArray(w * h)
        src.getPixels(sPx, 0, w, 0, 0, w, h)
        bloom.getPixels(bPx, 0, w, 0, 0, w, h)
        if (bloom !== src) bloom.recycle()

        val rBoost = 1.05f + warmth * 0.35f
        val gBoost = 0.96f + warmth * 0.14f
        val bBoost = 0.84f + (1f - warmth) * 0.30f
        val strength = amount.coerceIn(0f, 1f) * 1.25f

        for (i in sPx.indices) {
            val c = sPx[i]
            val bc = bPx[i]
            val br = ((bc ushr 16) and 0xFF) / 255f
            val bg = ((bc ushr 8) and 0xFF) / 255f
            val bb = (bc and 0xFF) / 255f
            val luma = 0.299f * br + 0.587f * bg + 0.114f * bb
            val mask = smoothStep(threshold - 0.12f, threshold + 0.28f, luma) * strength
            if (mask <= 0.002f) continue
            val r = (((c ushr 16) and 0xFF) + br * 255f * rBoost * mask).roundToInt().coerceIn(0, 255)
            val g = (((c ushr 8) and 0xFF) + bg * 255f * gBoost * mask).roundToInt().coerceIn(0, 255)
            val b = ((c and 0xFF) + bb * 255f * bBoost * mask).roundToInt().coerceIn(0, 255)
            sPx[i] = (c and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
        }
        return Bitmap.createBitmap(sPx, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyVignetteBitmap(src: Bitmap, amount: Float, midpoint: Float, feather: Float): Bitmap {
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val cx = w * 0.5f
        val cy = h * 0.5f
        val halfDiag = hypot(cx, cy).coerceAtLeast(1f)
        val inner = (midpoint - feather * 0.25f).coerceIn(0.05f, 0.85f)
        val outer = (midpoint + 0.25f + feather * 0.45f).coerceIn(inner + 0.05f, 1.35f)
        val maxDarken = amount.coerceIn(0f, 1f) * 0.92f

        for (y in 0 until h) {
            val dy = (y - cy) / halfDiag
            val rowOff = y * w
            for (x in 0 until w) {
                val dx = (x - cx) / halfDiag
                val dist = hypot(dx, dy)
                val vig = smoothStep(inner, outer, dist) * maxDarken
                if (vig <= 0.002f) continue
                val keep = 1f - vig
                val c = px[rowOff + x]
                val r = (((c ushr 16) and 0xFF) * keep).roundToInt().coerceIn(0, 255)
                val g = (((c ushr 8) and 0xFF) * keep).roundToInt().coerceIn(0, 255)
                val b = ((c and 0xFF) * keep).roundToInt().coerceIn(0, 255)
                px[rowOff + x] = (c and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyGrainBitmap(src: Bitmap, strength: Float, grainSize: Float, shadowBias: Float, seed: Long): Bitmap {
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val block = if (grainSize > 0.65f) 3 else if (grainSize > 0.35f) 2 else 1
        val amp = strength.coerceIn(0f, 1f) * 52f
        val timeHash = (seed / 33L).toInt() * 73856093

        for (y in 0 until h) {
            val gy = y / block
            val rowOff = y * w
            for (x in 0 until w) {
                val gx = x / block
                var hash = gx * 374761393 + gy * 668265263 + timeHash
                hash = (hash xor (hash ushr 13)) * 1274126177
                val n = ((hash and 0xFF) / 127.5f) - 1f
                val c = px[rowOff + x]
                val r0 = (c ushr 16) and 0xFF
                val g0 = (c ushr 8) and 0xFF
                val b0 = c and 0xFF
                val luma = (0.299f * r0 + 0.587f * g0 + 0.114f * b0) / 255f
                val shadowWeight = lerp(1f, (1.15f - luma).coerceIn(0.25f, 1.3f), shadowBias)
                val delta = (n * amp * shadowWeight).roundToInt()
                val r = (r0 + delta).coerceIn(0, 255)
                val g = (g0 + delta).coerceIn(0, 255)
                val b = (b0 + delta).coerceIn(0, 255)
                px[rowOff + x] = (c and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyChromaticBitmap(src: Bitmap, shift: Float, angle: Float, falloff: Float): Bitmap {
        val w = src.width
        val h = src.height
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)
        val maxShiftPx = max(1f, shift * min(w, h) * 0.036f)
        val rad = angle * 2f * PI.toFloat()
        val ax = cos(rad)
        val ay = sin(rad)
        val cx = w * 0.5f
        val cy = h * 0.5f

        for (y in 0 until h) {
            val rowOff = y * w
            val ny = (y - cy) / max(cy, 1f)
            for (x in 0 until w) {
                val nx = (x - cx) / max(cx, 1f)
                val edgeGain = lerp(1f, hypot(nx, ny).coerceIn(0f, 1.4f), falloff)
                val dx = (ax * maxShiftPx * edgeGain).roundToInt()
                val dy = (ay * maxShiftPx * edgeGain).roundToInt()
                val rx = (x + dx).coerceIn(0, w - 1)
                val ry = (y + dy).coerceIn(0, h - 1)
                val bx = (x - dx).coerceIn(0, w - 1)
                val by = (y - dy).coerceIn(0, h - 1)

                val centerC = inPx[rowOff + x]
                val redC = inPx[ry * w + rx]
                val blueC = inPx[by * w + bx]
                outPx[rowOff + x] = (centerC and 0xFF00FF00.toInt()) or (redC and 0x00FF0000) or (blueC and 0x000000FF)
            }
        }
        return Bitmap.createBitmap(outPx, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyUnsharpBitmap(src: Bitmap, amount: Float, radiusParam: Float, thresholdParam: Float): Bitmap {
        val rad = (2 + (radiusParam * 5f).roundToInt()).coerceIn(2, 7)
        val blurred = fastBoxBlurBitmap(src, rad)
        val w = src.width
        val h = src.height
        val sPx = IntArray(w * h)
        val bPx = IntArray(w * h)
        src.getPixels(sPx, 0, w, 0, 0, w, h)
        blurred.getPixels(bPx, 0, w, 0, 0, w, h)
        if (blurred !== src) blurred.recycle()

        val gain = amount.coerceIn(0f, 1f) * 2.5f
        val thresh = (thresholdParam * 10f).roundToInt()
        for (i in sPx.indices) {
            val c = sPx[i]
            val b = bPx[i]
            val r0 = (c ushr 16) and 0xFF
            val g0 = (c ushr 8) and 0xFF
            val b0 = c and 0xFF
            val dr = r0 - ((b ushr 16) and 0xFF)
            val dg = g0 - ((b ushr 8) and 0xFF)
            val db = b0 - (b and 0xFF)
            val r = if (abs(dr) > thresh) (r0 + dr * gain).roundToInt().coerceIn(0, 255) else r0
            val g = if (abs(dg) > thresh) (g0 + dg * gain).roundToInt().coerceIn(0, 255) else g0
            val bl = if (abs(db) > thresh) (b0 + db * gain).roundToInt().coerceIn(0, 255) else b0
            sPx[i] = (c and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or bl
        }
        return Bitmap.createBitmap(sPx, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyGlitchVhsBitmap(
        src: Bitmap,
        intensity: Float,
        scanline: Float,
        jitter: Float,
        seed: Long
    ): Bitmap {
        val w = src.width
        val h = src.height
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)

        val tick = (seed / 40L).toInt()
        val maxShift = max(2, (intensity * w * 0.055f).roundToInt())
        val rgbSplit = max(1, (intensity * 10f).roundToInt())
        val scanStep = if (scanline > 0.65f) 2 else 3
        val scanDark = scanline * 0.28f

        for (y in 0 until h) {
            val band = y / max(4, h / 22)
            var hHash = (band * 374761393 + tick * 668265263)
            hHash = (hHash xor (hHash ushr 13)) * 1274126177
            val trig = ((hHash and 0xFF) / 255f)
            val tearPx = if (trig > 0.72f - jitter * 0.35f) {
                (((hHash ushr 8) and 0xFF) / 127.5f - 1f) * maxShift
            } else {
                sin((y * 0.08f + tick * 0.7f).toDouble()).toFloat() * maxShift * 0.18f * jitter
            }.roundToInt()

            val rowOff = y * w
            val scanMul = if (y % scanStep == 0) (1f - scanDark) else 1f
            for (x in 0 until w) {
                val bx = (x + tearPx).coerceIn(0, w - 1)
                val rx = (bx + rgbSplit).coerceIn(0, w - 1)
                val blx = (bx - rgbSplit).coerceIn(0, w - 1)
                val cMid = inPx[rowOff + bx]
                val cRed = inPx[rowOff + rx]
                val cBlue = inPx[rowOff + blx]
                val r = (((cRed ushr 16) and 0xFF) * scanMul).roundToInt().coerceIn(0, 255)
                val g = (((cMid ushr 8) and 0xFF) * scanMul).roundToInt().coerceIn(0, 255)
                val b = ((cBlue and 0xFF) * scanMul).roundToInt().coerceIn(0, 255)
                outPx[rowOff + x] = (cMid and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(outPx, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyRadialBlurBitmap(
        src: Bitmap,
        amount: Float,
        focus: Float,
        softness: Float
    ): Bitmap {
        val w = src.width
        val h = src.height
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)

        val cx = w * 0.5f
        val cy = h * 0.5f
        val maxZoom = (amount * 0.22f).coerceIn(0.01f, 0.28f)
        val innerClear = (focus * 0.45f).coerceIn(0.02f, 0.5f)
        val taps = 6

        for (y in 0 until h) {
            val dy = y - cy
            val ny = dy / max(cy, 1f)
            val rowOff = y * w
            for (x in 0 until w) {
                val dx = x - cx
                val nx = dx / max(cx, 1f)
                val radialNorm = hypot(nx, ny).coerceIn(0f, 1.4f)
                val falloff = smoothStep(innerClear, innerClear + 0.35f + softness * 0.4f, radialNorm)
                if (falloff <= 0.01f) {
                    outPx[rowOff + x] = inPx[rowOff + x]
                    continue
                }
                val zoomAmt = maxZoom * falloff
                var aS = 0; var rS = 0; var gS = 0; var bS = 0
                for (t in 0 until taps) {
                    val scale = 1f - (t.toFloat() / taps) * zoomAmt
                    val sx = (cx + dx * scale).roundToInt().coerceIn(0, w - 1)
                    val sy = (cy + dy * scale).roundToInt().coerceIn(0, h - 1)
                    val c = inPx[sy * w + sx]
                    aS += (c ushr 24) and 0xFF
                    rS += (c ushr 16) and 0xFF
                    gS += (c ushr 8) and 0xFF
                    bS += c and 0xFF
                }
                outPx[rowOff + x] = ((aS / taps) shl 24) or ((rS / taps) shl 16) or ((gS / taps) shl 8) or (bS / taps)
            }
        }
        return Bitmap.createBitmap(outPx, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyPixelateBitmap(
        src: Bitmap,
        blockParam: Float,
        gridParam: Float,
        mixParam: Float
    ): Bitmap {
        val w = src.width
        val h = src.height
        val blockSize = (2 + (blockParam * (min(w, h) / 14f)).roundToInt()).coerceIn(2, max(4, min(w, h) / 4))
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)
        val mix = (0.35f + mixParam * 0.65f).coerceIn(0.15f, 1f)
        val gridDarken = gridParam * 0.35f

        for (y in 0 until h) {
            val by = ((y / blockSize) * blockSize + blockSize / 2).coerceIn(0, h - 1)
            val isGridY = gridDarken > 0.05f && (y % blockSize == 0)
            val rowOff = y * w
            for (x in 0 until w) {
                val bx = ((x / blockSize) * blockSize + blockSize / 2).coerceIn(0, w - 1)
                val cOrig = inPx[rowOff + x]
                val cBlock = inPx[by * w + bx]
                val gridMul = if (isGridY || (gridDarken > 0.05f && x % blockSize == 0)) (1f - gridDarken) else 1f
                val r = (lerp(((cOrig ushr 16) and 0xFF).toFloat(), ((cBlock ushr 16) and 0xFF).toFloat(), mix) * gridMul).roundToInt().coerceIn(0, 255)
                val g = (lerp(((cOrig ushr 8) and 0xFF).toFloat(), ((cBlock ushr 8) and 0xFF).toFloat(), mix) * gridMul).roundToInt().coerceIn(0, 255)
                val b = (lerp((cOrig and 0xFF).toFloat(), (cBlock and 0xFF).toFloat(), mix) * gridMul).roundToInt().coerceIn(0, 255)
                outPx[rowOff + x] = (cOrig and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(outPx, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyMirrorFlipBitmap(
        src: Bitmap,
        mixParam: Float,
        modeParam: Float,
        flipParam: Float
    ): Bitmap {
        val w = src.width
        val h = src.height
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)

        val mix = (0.35f + mixParam * 0.65f).coerceIn(0.15f, 1f)
        val horiz = modeParam < 0.66f
        val vert = modeParam >= 0.33f
        val flipReverse = flipParam >= 0.5f

        for (y in 0 until h) {
            val rowOff = y * w
            val sy = if (!vert) y else {
                val topHalf = y < h / 2
                if (flipReverse) {
                    if (topHalf) h - 1 - y else y
                } else {
                    if (topHalf) y else h - 1 - y
                }.coerceIn(0, h - 1)
            }
            val srcRow = sy * w
            for (x in 0 until w) {
                val sx = if (!horiz) x else {
                    val leftHalf = x < w / 2
                    if (flipReverse) {
                        if (leftHalf) w - 1 - x else x
                    } else {
                        if (leftHalf) x else w - 1 - x
                    }.coerceIn(0, w - 1)
                }
                val c0 = inPx[rowOff + x]
                val c1 = inPx[srcRow + sx]
                val r = lerp(((c0 ushr 16) and 0xFF).toFloat(), ((c1 ushr 16) and 0xFF).toFloat(), mix).roundToInt().coerceIn(0, 255)
                val g = lerp(((c0 ushr 8) and 0xFF).toFloat(), ((c1 ushr 8) and 0xFF).toFloat(), mix).roundToInt().coerceIn(0, 255)
                val b = lerp((c0 and 0xFF).toFloat(), (c1 and 0xFF).toFloat(), mix).roundToInt().coerceIn(0, 255)
                outPx[rowOff + x] = (c0 and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(outPx, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyPosterizeBitmap(
        src: Bitmap,
        levelsParam: Float,
        edgeParam: Float,
        vibranceParam: Float
    ): Bitmap {
        val w = src.width
        val h = src.height
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)

        val steps = (14f - levelsParam * 11f).roundToInt().coerceIn(2, 16).toFloat()
        val vibGain = 1f + vibranceParam * 0.65f
        val inkThresh = (0.35f - edgeParam * 0.24f).coerceIn(0.08f, 0.45f)

        for (y in 0 until h) {
            val rowOff = y * w
            val prevRow = max(0, y - 1) * w
            for (x in 0 until w) {
                val c = inPx[rowOff + x]
                var r = ((c ushr 16) and 0xFF) / 255f
                var g = ((c ushr 8) and 0xFF) / 255f
                var b = (c and 0xFF) / 255f

                val luma = 0.299f * r + 0.587f * g + 0.114f * b
                r = (luma + (r - luma) * vibGain).coerceIn(0f, 1f)
                g = (luma + (g - luma) * vibGain).coerceIn(0f, 1f)
                b = (luma + (b - luma) * vibGain).coerceIn(0f, 1f)

                var qr = (kotlin.math.floor(r * steps) / steps).coerceIn(0f, 1f)
                var qg = (kotlin.math.floor(g * steps) / steps).coerceIn(0f, 1f)
                var qb = (kotlin.math.floor(b * steps) / steps).coerceIn(0f, 1f)

                if (edgeParam > 0.08f && x > 0 && y > 0) {
                    val leftC = inPx[rowOff + x - 1]
                    val topC = inPx[prevRow + x]
                    val lL = (0.299f * ((leftC ushr 16) and 0xFF) + 0.587f * ((leftC ushr 8) and 0xFF) + 0.114f * (leftC and 0xFF)) / 255f
                    val tL = (0.299f * ((topC ushr 16) and 0xFF) + 0.587f * ((topC ushr 8) and 0xFF) + 0.114f * (topC and 0xFF)) / 255f
                    val edgeMag = abs(luma - lL) + abs(luma - tL)
                    if (edgeMag > inkThresh) {
                        val inkKeep = (1f - edgeParam * 0.88f).coerceIn(0.05f, 1f)
                        qr *= inkKeep; qg *= inkKeep; qb *= inkKeep
                    }
                }
                outPx[rowOff + x] = (c and 0xFF000000.toInt()) or
                    ((qr * 255f).roundToInt().coerceIn(0, 255) shl 16) or
                    ((qg * 255f).roundToInt().coerceIn(0, 255) shl 8) or
                    (qb * 255f).roundToInt().coerceIn(0, 255)
            }
        }
        return Bitmap.createBitmap(outPx, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun blendDofCenterFocus(src: Bitmap, blurred: Bitmap, focusRadius: Float, rimWarmth: Float): Bitmap {
        val w = src.width
        val h = src.height
        val sPx = IntArray(w * h)
        val bPx = IntArray(w * h)
        src.getPixels(sPx, 0, w, 0, 0, w, h)
        blurred.getPixels(bPx, 0, w, 0, 0, w, h)
        if (blurred !== src) blurred.recycle()
        val cx = w * 0.5f
        val cy = h * 0.5f
        val maxD = hypot(cx, cy).coerceAtLeast(1f)
        for (y in 0 until h) {
            val dy = (y - cy) / maxD
            val rowOff = y * w
            for (x in 0 until w) {
                val dx = (x - cx) / maxD
                val d = hypot(dx, dy)
                val t = smoothStep(focusRadius * 0.65f, focusRadius + 0.32f, d)
                if (t <= 0.002f) continue
                val c0 = sPx[rowOff + x]
                val c1 = bPx[rowOff + x]
                val r = (lerp(((c0 ushr 16) and 0xFF).toFloat(), ((c1 ushr 16) and 0xFF).toFloat(), t) + rimWarmth * t * 14f).roundToInt().coerceIn(0, 255)
                val g = (lerp(((c0 ushr 8) and 0xFF).toFloat(), ((c1 ushr 8) and 0xFF).toFloat(), t) + rimWarmth * t * 6f).roundToInt().coerceIn(0, 255)
                val b = lerp((c0 and 0xFF).toFloat(), (c1 and 0xFF).toFloat(), t).roundToInt().coerceIn(0, 255)
                sPx[rowOff + x] = (c0 and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(sPx, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun blendBitmaps(a: Bitmap, b: Bitmap, t: Float): Bitmap {
        if (t >= 0.99f) return b
        val w = a.width
        val h = a.height
        val pa = IntArray(w * h)
        val pb = IntArray(w * h)
        a.getPixels(pa, 0, w, 0, 0, w, h)
        b.getPixels(pb, 0, w, 0, 0, w, h)
        if (b !== a) b.recycle()
        for (i in pa.indices) {
            val c0 = pa[i]
            val c1 = pb[i]
            val r = lerp(((c0 ushr 16) and 0xFF).toFloat(), ((c1 ushr 16) and 0xFF).toFloat(), t).roundToInt().coerceIn(0, 255)
            val g = lerp(((c0 ushr 8) and 0xFF).toFloat(), ((c1 ushr 8) and 0xFF).toFloat(), t).roundToInt().coerceIn(0, 255)
            val bl = lerp((c0 and 0xFF).toFloat(), (c1 and 0xFF).toFloat(), t).roundToInt().coerceIn(0, 255)
            pa[i] = (c0 and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or bl
        }
        return Bitmap.createBitmap(pa, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * O(1)-per-pixel sliding-window 2-pass separable box blur at half resolution for real-time mobile speed.
     */
    private fun fastBoxBlurBitmap(src: Bitmap, radius: Int): Bitmap {
        if (radius <= 0) return src
        val w = src.width
        val h = src.height
        val sw = (w / 2).coerceAtLeast(8)
        val sh = (h / 2).coerceAtLeast(8)
        val small = Bitmap.createScaledBitmap(src, sw, sh, true)
        val px = IntArray(sw * sh)
        val tmp = IntArray(sw * sh)
        small.getPixels(px, 0, sw, 0, 0, sw, sh)
        val r = (radius / 2).coerceIn(1, 14)
        val div = r * 2 + 1

        // Horizontal sliding-window pass
        for (y in 0 until sh) {
            val rowOff = y * sw
            var aS = 0; var rS = 0; var gS = 0; var bS = 0
            for (dx in -r..r) {
                val c = px[rowOff + dx.coerceIn(0, sw - 1)]
                aS += (c ushr 24) and 0xFF
                rS += (c ushr 16) and 0xFF
                gS += (c ushr 8) and 0xFF
                bS += c and 0xFF
            }
            for (x in 0 until sw) {
                tmp[rowOff + x] = ((aS / div) shl 24) or ((rS / div) shl 16) or ((gS / div) shl 8) or (bS / div)
                val addC = px[rowOff + (x + r + 1).coerceIn(0, sw - 1)]
                val remC = px[rowOff + (x - r).coerceIn(0, sw - 1)]
                aS += ((addC ushr 24) and 0xFF) - ((remC ushr 24) and 0xFF)
                rS += ((addC ushr 16) and 0xFF) - ((remC ushr 16) and 0xFF)
                gS += ((addC ushr 8) and 0xFF) - ((remC ushr 8) and 0xFF)
                bS += (addC and 0xFF) - (remC and 0xFF)
            }
        }
        // Vertical sliding-window pass
        for (x in 0 until sw) {
            var aS = 0; var rS = 0; var gS = 0; var bS = 0
            for (dy in -r..r) {
                val c = tmp[dy.coerceIn(0, sh - 1) * sw + x]
                aS += (c ushr 24) and 0xFF
                rS += (c ushr 16) and 0xFF
                gS += (c ushr 8) and 0xFF
                bS += c and 0xFF
            }
            for (y in 0 until sh) {
                px[y * sw + x] = ((aS / div) shl 24) or ((rS / div) shl 16) or ((gS / div) shl 8) or (bS / div)
                val addC = tmp[(y + r + 1).coerceIn(0, sh - 1) * sw + x]
                val remC = tmp[(y - r).coerceIn(0, sh - 1) * sw + x]
                aS += ((addC ushr 24) and 0xFF) - ((remC ushr 24) and 0xFF)
                rS += ((addC ushr 16) and 0xFF) - ((remC ushr 16) and 0xFF)
                gS += ((addC ushr 8) and 0xFF) - ((remC ushr 8) and 0xFF)
                bS += (addC and 0xFF) - (remC and 0xFF)
            }
        }
        small.setPixels(px, 0, sw, 0, 0, sw, sh)
        val out = Bitmap.createScaledBitmap(small, w, h, true)
        if (out !== small) small.recycle()
        return out
    }

    private fun separableBoxBlurAlpha(alpha: FloatArray, w: Int, h: Int, radius: Int): FloatArray {
        val r = radius.coerceIn(1, 24)
        val tmp = FloatArray(w * h)
        val out = FloatArray(w * h)
        val div = (r * 2 + 1).toFloat()
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                var acc = 0f
                for (dx in -r..r) acc += alpha[rowOff + (x + dx).coerceIn(0, w - 1)]
                tmp[rowOff + x] = acc / div
            }
        }
        for (x in 0 until w) {
            for (y in 0 until h) {
                var acc = 0f
                for (dy in -r..r) acc += tmp[(y + dy).coerceIn(0, h - 1) * w + x]
                out[y * w + x] = (acc / div).coerceIn(0f, 1f)
            }
        }
        return out
    }

    private fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
        if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun lerpArgb(c0: Long, c1: Long, t: Float): Long {
        val a = lerp(((c0 ushr 24) and 0xFF).toFloat(), ((c1 ushr 24) and 0xFF).toFloat(), t).roundToInt().coerceIn(0, 255)
        val r = lerp(((c0 ushr 16) and 0xFF).toFloat(), ((c1 ushr 16) and 0xFF).toFloat(), t).roundToInt().coerceIn(0, 255)
        val g = lerp(((c0 ushr 8) and 0xFF).toFloat(), ((c1 ushr 8) and 0xFF).toFloat(), t).roundToInt().coerceIn(0, 255)
        val b = lerp((c0 and 0xFF).toFloat(), (c1 and 0xFF).toFloat(), t).roundToInt().coerceIn(0, 255)
        return ((a.toLong() shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()) and 0xFFFFFFFFL
    }
}
