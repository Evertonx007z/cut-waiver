package com.example.render.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.opengl.GLES11Ext
import android.opengl.GLES20
import com.example.engine.ShapeAndMaskEngine
import com.example.engine.SrtParserAndFontEngine
import com.example.model.ClipMask
import com.example.model.ClipShapeSpec
import com.example.model.ColorGrade
import com.example.model.EffectType
import com.example.model.GLTransitionType
import com.example.model.MaskScope
import com.example.model.MaskType
import com.example.model.MediaType
import com.example.render.FxPass
import com.example.render.LayerDraw
import com.example.render.TransitionRole
import com.example.render.gl.EglCore
import com.example.render.gl.GlUtil
import com.example.render.gl.ShaderLib
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Draws one timeline frame from the original media into whatever framebuffer is current.
 *
 * The draw order mirrors the paused preview: each layer is processed at its own source
 * resolution (grade, FX, masks), then placed on the project canvas with its transform, then
 * composited bottom-to-top. Transitions render both sides and blend with the same GLSL the
 * preview uses.
 *
 * Every method runs on the export GL thread. No allocation happens per frame except matte arrays
 * when a mask is present and caption rasterisation, which is inherently per-frame text.
 */
class Compositor(
    private val context: Context,
    private val egl: EglCore,
    private val canvasW: Int,
    private val canvasH: Int,
    private val outW: Int,
    private val outH: Int
) {
    private val drawProgram = GlUtil.link(ShaderLib.QUAD_VERTEX, ShaderLib.DRAW_FRAGMENT)
    private val oesProgram = GlUtil.link(ShaderLib.OES_VERTEX, ShaderLib.OES_DRAW_FRAGMENT)
    private val blitProgram = GlUtil.link(ShaderLib.QUAD_VERTEX, ShaderLib.SIMPLE_BLIT_FRAGMENT)
    private val gradeProgram = GlUtil.link(ShaderLib.QUAD_VERTEX, ShaderLib.COLOR_GRADE_FRAGMENT)
    private val fxProgram = GlUtil.link(ShaderLib.QUAD_VERTEX, ShaderLib.VISUAL_FX_FRAGMENT)
    private val cutoutProgram = GlUtil.link(ShaderLib.QUAD_VERTEX, ShaderLib.ALPHA_CUTOUT_FRAGMENT)
    private val isolateProgram = GlUtil.link(ShaderLib.QUAD_VERTEX, ShaderLib.ISOLATE_MASK_FRAGMENT)
    private val transitionPrograms = HashMap<GLTransitionType, Int>()

    private val accum = Target(canvasW, canvasH)
    private val canvasA = Target(canvasW, canvasH)
    private val canvasB = Target(canvasW, canvasH)
    private val transTarget = Target(canvasW, canvasH)
    private val fromTarget = Target(canvasW, canvasH)
    private val toTarget = Target(canvasW, canvasH)

    private val sources = HashMap<String, SourceEntry>()
    private val images = HashMap<String, Bitmap>()
    private val imageTextures = HashMap<String, Int>()
    private val procTargets = HashMap<String, Target>()
    private val overlayCache = HashMap<String, Pair<Long, Bitmap>>()

    private var frameIndex = 0L

    private class Target(val width: Int, val height: Int) {
        val texture: Int = GlUtil.createTexture2D(width, height)
        val fbo: Int = GlUtil.createFbo(texture)

        fun release() {
            GlUtil.deleteFbo(fbo)
            GlUtil.deleteTexture(texture)
        }
    }

    private class SourceEntry(val source: VideoSource, var lastFrame: Long)

    /** Renders [layers] bottom-to-top into the current framebuffer, letterboxed to [outW]×[outH]. */
    fun render(layers: List<LayerDraw>, timelineMs: Long) {
        frameIndex++
        clearTarget(accum)
        var i = 0
        while (i < layers.size) {
            val layer = layers[i]
            val transition = layer.transition
            if (transition != null && transition.role == TransitionRole.FROM) {
                val partner = layers.getOrNull(i + 1)?.takeIf {
                    it.transition?.pairId == transition.pairId && it.transition.role == TransitionRole.TO
                }
                if (partner != null) {
                    drawLayerInto(partner, toTarget)
                    drawLayerInto(layer, fromTarget)
                    runTransition(layer, transition.type, progress = transition.progress)
                    blend(transTarget.texture, accum, 1f)
                    i += 2
                    continue
                }
            }
            val texture = renderLayer(layer)
            if (texture != 0) blend(texture, accum, 1f)
            i++
        }

        present()
        cleanupSources()
    }

    /** Composites [layers] at [timelineMs] onto the encoder surface bound to the EGL context. */
    fun presentToSurface(layers: List<LayerDraw>, timelineMs: Long) {
        render(layers, timelineMs)
    }

    // ------------------------------------------------------------------ layer pipeline

    /** Source-space processing, then placement on the canvas. Returns the canvas texture id. */
    private fun renderLayer(layer: LayerDraw): Int {
        val processed = processedSource(layer)
        if (processed.texture == 0) return 0
        // The quad is sized from the texture's display aspect: a 90/270 sample is rotated into place.
        val displayedW = processed.displayWidth.coerceAtLeast(1)
        val displayedH = processed.displayHeight.coerceAtLeast(1)
        val transform = layer.transform
        val fit = min(canvasW.toFloat() / displayedW, canvasH.toFloat() / displayedH)
        val vertices = quadVertices(
            halfW = displayedW * fit * transform.scale / 2f,
            halfH = displayedH * fit * transform.scale / 2f,
            centerX = canvasW * (0.5f + transform.offsetX),
            centerY = canvasH * (0.5f + transform.offsetY),
            rotationDeg = transform.rotationDeg + processed.rotationDeg,
            flipV = processed.oes || processed.fromOes
        )
        val target = canvasA
        clearTarget(target)
        if (processed.oes) {
            drawOes(
                processed.texture, target, vertices,
                texMatrix = sourceFor(layer.clipId)?.texMatrix, alpha = transform.opacity
            )
        } else {
            drawTexture2D(processed.texture, target, vertices, transform.opacity, premultiply = true)
        }
        return target.texture
    }

    private fun drawLayerInto(layer: LayerDraw, target: Target) {
        val texture = renderLayer(layer)
        clearTarget(target)
        if (texture != 0) blit(texture, target)
    }

    /** Draws the clip (with FX, grade and masks) into a source-resolution target. */
    private fun processedSource(layer: LayerDraw): Processed {
        val source = when {
            layer.media.mediaType == MediaType.VIDEO -> {
                val entry = videoSource(layer)
                entry.source.advance(layer.sourceTimeMs * 1000L)
                if (!entry.source.latch()) return Processed(0, 1, 1, 0f)
                entry.lastFrame = frameIndex
                Processed(
                    entry.source.oes,
                    entry.source.rawWidth,
                    entry.source.rawHeight,
                    entry.source.rotationDeg.toFloat(),
                    oes = true
                )
            }
            layer.media.isOverlay -> {
                val bmp = overlayBitmap(layer) ?: return Processed(0, 1, 1, 0f)
                Processed(imageTexture("overlay:${layer.clipId}", bmp), bmp.width, bmp.height, 0f)
            }
            else -> {
                val bmp = imageBitmap(layer) ?: return Processed(0, 1, 1, 0f)
                Processed(imageTexture("image:${layer.clipId}", bmp), bmp.width, bmp.height, 0f)
            }
        }
        if (source.texture == 0) return source

        // Nothing to shade: place the decoded frame / image straight onto the canvas.
        if (layer.fx.isEmpty() && layer.grade.isNeutral && layer.masks.isEmpty()) return source

        // Shade at canvas resolution: the result is only ever drawn onto the canvas, so shading
        // a 4K source at 2048+ wastes fill rate (and was a major export slowdown). FX texel
        // offsets are relative, so the look matches the preview, which shades at surface size.
        val cap = max(canvasW, canvasH).toFloat()
        val shrink = min(1f, cap / max(source.rawWidth, source.rawHeight).coerceAtLeast(1))
        val procW = (source.rawWidth * shrink).toInt().coerceAtLeast(2)
        val procH = (source.rawHeight * shrink).toInt().coerceAtLeast(2)
        val proc = procTargets.getOrPut("proc:${layer.clipId}:${procW}x$procH") { Target(procW, procH) }

        clearTarget(proc)
        if (source.oes) {
            drawOes(source.texture, proc, GlUtil.FULL_QUAD, sourceFor(layer.clipId)?.texMatrix, 1f)
        } else {
            drawTexture2D(source.texture, proc, GlUtil.FULL_QUAD, 1f, premultiply = false)
        }

        var current = proc.texture
        var currentTarget = proc
        val needsPixelMatte = layer.masks.any {
            it.enabled && (it.type == MaskType.LUMA || it.type == MaskType.CHROMA || it.type == MaskType.MAGIC_AI)
        }
        val baseTarget = if (needsPixelMatte || layer.masks.any { it.scope == MaskScope.ISOLATE_EFFECTS }) {
            // Snapshot the ungraded frame: the isolate pass reveals it inside the matte, and
            // pixel-derived masks must be built from the source, not from graded pixels.
            val snapshot = procTargets.getOrPut("base:${layer.clipId}:${procW}x$procH") { Target(procW, procH) }
            clearTarget(snapshot)
            blit(proc.texture, snapshot)
            snapshot
        } else null
        val baseTexture = baseTarget?.texture
        val basePixels = if (needsPixelMatte && baseTarget != null) readPixels(baseTarget) else null
        val aiBitmap = if (basePixels != null &&
            layer.masks.any { it.type == MaskType.MAGIC_AI }
        ) {
            Bitmap.createBitmap(basePixels, procW, procH, Bitmap.Config.ARGB_8888)
        } else null

        for (pass in layer.fx) {
            val target = otherTarget(currentTarget, proc)
            runFxPass(current, target, procW, procH, pass, layer.chromaKeyHex)
            current = target.texture
            currentTarget = target
        }
        if (!layer.grade.isNeutral) {
            val target = otherTarget(currentTarget, proc)
            runGradePass(current, target, procW, procH, layer.grade)
            current = target.texture
            currentTarget = target
        }

        if (baseTexture != null && current != baseTexture) {
            val matte = ShapeAndMaskEngine.buildCombinedAlphaMaskAtSize(
                w = procW, h = procH, masks = layer.masks, localMs = layer.localMs,
                desiredScope = MaskScope.ISOLATE_EFFECTS,
                srcPixels = basePixels, srcForAi = aiBitmap
            )
            if (matte != null) {
                withMatteTexture(matte, procW, procH) { matteTex ->
                    val target = otherTarget(currentTarget, proc)
                    runIsolatePass(baseTexture, current, matteTex, target, procW, procH)
                    current = target.texture
                    currentTarget = target
                }
            }
        }

        if (layer.masks.any { it.scope == MaskScope.ALPHA_CUTOUT }) {
            val matte = ShapeAndMaskEngine.buildCombinedAlphaMaskAtSize(
                w = procW, h = procH, masks = layer.masks, localMs = layer.localMs,
                desiredScope = MaskScope.ALPHA_CUTOUT,
                srcPixels = basePixels, srcForAi = aiBitmap
            )
            if (matte != null) {
                withMatteTexture(matte, procW, procH) { matteTex ->
                    val target = otherTarget(currentTarget, proc)
                    runCutoutPass(current, matteTex, target, procW, procH)
                    current = target.texture
                    currentTarget = target
                }
            }
        }

        aiBitmap?.recycle()
        return Processed(current, procW, procH, source.rotationDeg, fromOes = source.oes)
    }

    /**
     * The target's pixels as ARGB ints, top row first. Used only for masks that analyse the image
     * (luma, chroma, AI subject); every other frame path stays on the GPU.
     */
    private fun readPixels(target: Target): IntArray {
        val w = target.width
        val h = target.height
        val buffer = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target.fbo)
        GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buffer)
        buffer.rewind()
        val out = IntArray(w * h)
        val row = ByteArray(w * 4)
        for (y in 0 until h) {
            buffer.get(row)
            val dst = (h - 1 - y) * w
            for (x in 0 until w) {
                val i = x * 4
                val r = row[i].toInt() and 0xFF
                val g = row[i + 1].toInt() and 0xFF
                val b = row[i + 2].toInt() and 0xFF
                val a = row[i + 3].toInt() and 0xFF
                out[dst + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return out
    }

    private inline fun withMatteTexture(matte: FloatArray, w: Int, h: Int, block: (Int) -> Unit) {
        val tex = GlUtil.createTexture2D(w, h)
        try {
            GlUtil.uploadMatte(tex, matte, w, h)
            block(tex)
        } finally {
            GlUtil.deleteTexture(tex)
        }
    }

    private fun otherTarget(current: Target, base: Target): Target {
        // Ping-pong between the layer's own target and one shared spare.
        val spare = procTargets.getOrPut("spare:${base.width}x${base.height}") { Target(base.width, base.height) }
        return if (current === base) spare else base
    }

    /** A drawable layer texture: [rawWidth]/[rawHeight] are the texture's own pixel size. */
    private data class Processed(
        val texture: Int,
        val rawWidth: Int,
        val rawHeight: Int,
        val rotationDeg: Float,
        val oes: Boolean = false,
        /** True when the pixels ultimately came from a decoder OES texture (needs V flip). */
        val fromOes: Boolean = false
    ) {
        val displayWidth: Int
            get() = if (rotationDeg.toInt() % 180 == 0) rawWidth else rawHeight
        val displayHeight: Int
            get() = if (rotationDeg.toInt() % 180 == 0) rawHeight else rawWidth
    }

    // ------------------------------------------------------------------ sources

    private fun videoSource(layer: LayerDraw): SourceEntry =
        sources.getOrPut(layer.clipId) {
            SourceEntry(
                VideoSource(context, layer.media.uri, layer.media.trimStartMs.coerceAtLeast(0L) * 1000L),
                frameIndex
            )
        }

    private fun sourceFor(clipId: String): VideoSource? = sources[clipId]?.source

    private fun imageBitmap(layer: LayerDraw): Bitmap? {
        images[layer.clipId]?.let { if (!it.isRecycled) return it }
        val bmp = decodeBitmap(layer.media.uri) ?: return null
        images[layer.clipId] = bmp
        return bmp
    }

    private fun decodeBitmap(path: String): Bitmap? {
        return runCatching<Bitmap?> {
            val uri = Uri.parse(path)
            if (uri.scheme == "content") {
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            } else {
                val file = if (uri.scheme == "file") File(uri.path!!) else File(path)
                BitmapFactory.decodeFile(file.absolutePath)
            }
        }.getOrNull()
    }

    private fun overlayBitmap(layer: LayerDraw): Bitmap? {
        val clip = layer.overlay?.clip ?: return null
        val cached = overlayCache[clip.id]
        if (cached != null && !cached.second.isRecycled &&
            kotlin.math.abs(cached.first - layer.localMs) < 33L
        ) {
            return cached.second
        }
        val bitmap = when (clip.type) {
            MediaType.TEXT, MediaType.CAPTION -> SrtParserAndFontEngine.renderYouTubeCaptionBitmap(
                clip = clip, localMs = layer.localMs, w = canvasW, h = canvasH
            )
            MediaType.SHAPE -> clip.shapeSpec?.let {
                ShapeAndMaskEngine.renderShapeBitmap(it, layer.localMs, canvasW, canvasH)
            }
            else -> null
        } ?: return null
        cached?.second?.takeIf { it !== bitmap }?.let { runCatching { it.recycle() } }
        overlayCache[clip.id] = layer.localMs to bitmap
        return bitmap
    }

    private fun imageTexture(key: String, bitmap: Bitmap): Int {
        val texture = imageTextures.getOrPut(key) {
            GlUtil.createTexture2D(bitmap.width, bitmap.height)
        }
        GlUtil.uploadBitmap(texture, bitmap)
        return texture
    }

    private fun cleanupSources() {
        if (frameIndex % 60L != 0L) return
        val stale = sources.filterValues { frameIndex - it.lastFrame > 90 }
        for ((id, entry) in stale) {
            entry.source.release()
            sources.remove(id)
        }
    }

    // ------------------------------------------------------------------ passes

    private fun runGradePass(inputTex: Int, target: Target, w: Int, h: Int, grade: ColorGrade) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target.fbo)
        GLES20.glViewport(0, 0, w, h)
        useProgram(gradeProgram)
        bind(inputTex, 0, "uTex")
        uniform3("uLift", grade.lift.r, grade.lift.g, grade.lift.b)
        uniform3("uGamma", grade.gamma.r, grade.gamma.g, grade.gamma.b)
        uniform3("uGain", grade.gain.r, grade.gain.g, grade.gain.b)
        uniform3("uOffset", grade.offset.r, grade.offset.g, grade.offset.b)
        uniform1("uContrast", grade.contrast)
        uniform1("uPivot", grade.pivot)
        uniform1("uSat", (grade.saturation / 50f).coerceIn(0f, 2.5f))
        uniform1("uTemp", grade.temp / 100f)
        uniform1("uTint", grade.tint / 100f)
        uniform1("uShadows", grade.shadows / 100f)
        uniform1("uHighlights", grade.highlights / 100f)
        uniform1("uColorBoost", grade.colorBoost / 100f)
        GlUtil.drawQuad(gradeProgram, GlUtil.FULL_QUAD)
    }

    private fun runFxPass(
        inputTex: Int,
        target: Target,
        w: Int,
        h: Int,
        pass: FxPass,
        chromaHex: Long
    ) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target.fbo)
        GLES20.glViewport(0, 0, w, h)
        useProgram(fxProgram)
        bind(inputTex, 0, "uTex")
        val code = when (pass.type) {
            EffectType.CHROMA_KEY -> 1
            EffectType.DRIFT_BLUR -> 2
            EffectType.CINEMA_DOF -> 3
            EffectType.GLOW -> 4
            EffectType.VIGNETTE -> 5
            EffectType.FILM_GRAIN -> 6
            EffectType.CHROMATIC -> 7
            EffectType.SHARPEN -> 8
            EffectType.GLITCH_VHS -> 9
            EffectType.RADIAL_BLUR -> 10
            EffectType.PIXELATE -> 11
            EffectType.MIRROR_FLIP -> 12
            EffectType.POSTERIZE -> 13
            else -> 0
        }
        val key = chromaHex.toInt()
        uniform1i("uFxType", code)
        uniform3("uParams", pass.p1, pass.p2, pass.p3)
        uniform3(
            "uKeyColor",
            ((key ushr 16) and 0xFF) / 255f,
            ((key ushr 8) and 0xFF) / 255f,
            (key and 0xFF) / 255f
        )
        GLES20.glUniform2f(GLES20.glGetUniformLocation(fxProgram, "uTexel"), 1f / w, 1f / h)
        uniform1("uTimeSec", (pass.localMs % 60_000L) / 1000f)
        GlUtil.drawQuad(fxProgram, GlUtil.FULL_QUAD)
    }

    private fun runIsolatePass(origTex: Int, fxTex: Int, matteTex: Int, target: Target, w: Int, h: Int) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target.fbo)
        GLES20.glViewport(0, 0, w, h)
        useProgram(isolateProgram)
        bind(origTex, 0, "uOrigTex")
        bind(fxTex, 1, "uFxTex")
        bind(matteTex, 2, "uMatteTex")
        GlUtil.drawQuad(isolateProgram, GlUtil.FULL_QUAD)
    }

    private fun runCutoutPass(srcTex: Int, matteTex: Int, target: Target, w: Int, h: Int) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target.fbo)
        GLES20.glViewport(0, 0, w, h)
        useProgram(cutoutProgram)
        bind(srcTex, 0, "uTex")
        bind(matteTex, 1, "uMatteTex")
        GlUtil.drawQuad(cutoutProgram, GlUtil.FULL_QUAD)
    }

    private fun runTransition(layer: LayerDraw, type: GLTransitionType, progress: Float) {
        val program = transitionProgram(type)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, transTarget.fbo)
        GLES20.glViewport(0, 0, canvasW, canvasH)
        GLES20.glDisable(GLES20.GL_BLEND)
        useProgram(program)
        bind(fromTarget.texture, 0, "uFromTex")
        bind(toTarget.texture, 1, "uToTex")
        uniform1("progress", progress.coerceIn(0.001f, 0.999f))
        val smooth = layer.transition?.smoothness ?: 0.28f
        uniform1("smoothness", smooth.coerceIn(0.02f, 1f))
        val angle = layer.transition?.angleDeg ?: 0f
        val rad = Math.toRadians(angle.toDouble())
        GLES20.glUniform2f(
            GLES20.glGetUniformLocation(program, "direction"),
            cos(rad).toFloat(), sin(rad).toFloat()
        )
        GlUtil.drawQuad(program, GlUtil.FULL_QUAD)
    }

    private fun transitionProgram(type: GLTransitionType): Int =
        transitionPrograms.getOrPut(type) {
            GlUtil.link(ShaderLib.QUAD_VERTEX, ShaderLib.transitionFragment(type))
        }

    // ------------------------------------------------------------------ primitives

    private fun clearTarget(target: Target) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target.fbo)
        GLES20.glViewport(0, 0, target.width, target.height)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glClearColor(0f, 0f, 0f, 0f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
    }

    private fun drawTexture2D(
        texture: Int,
        target: Target,
        vertices: FloatArray,
        alpha: Float,
        premultiply: Boolean
    ) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target.fbo)
        GLES20.glViewport(0, 0, target.width, target.height)
        useProgram(drawProgram)
        enablePremultipliedBlend(premultiply)
        bind(texture, 0, "uTex")
        uniform1("uAlpha", alpha)
        GlUtil.drawQuad(drawProgram, vertices)
    }

    private fun drawOes(
        texture: Int,
        target: Target,
        vertices: FloatArray,
        texMatrix: FloatArray?,
        alpha: Float
    ) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target.fbo)
        GLES20.glViewport(0, 0, target.width, target.height)
        useProgram(oesProgram)
        enablePremultipliedBlend(true)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texture)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(oesProgram, "uTex"), 0)
        if (texMatrix != null) {
            GLES20.glUniformMatrix4fv(
                GLES20.glGetUniformLocation(oesProgram, "uTexMatrix"), 1, false, texMatrix, 0
            )
        }
        uniform1("uAlpha", alpha)
        GlUtil.drawQuad(oesProgram, vertices)
    }

    private fun blit(texture: Int, target: Target) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target.fbo)
        GLES20.glViewport(0, 0, target.width, target.height)
        useProgram(blitProgram)
        GLES20.glDisable(GLES20.GL_BLEND)
        bind(texture, 0, "uTex")
        GlUtil.drawQuad(blitProgram, GlUtil.FULL_QUAD)
    }

    /** Premultiplied source-over. */
    private fun blend(texture: Int, target: Target, alpha: Float) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target.fbo)
        GLES20.glViewport(0, 0, target.width, target.height)
        useProgram(drawProgram)
        enablePremultipliedBlend(true)
        bind(texture, 0, "uTex")
        uniform1("uAlpha", alpha)
        GlUtil.drawQuad(drawProgram, GlUtil.FULL_QUAD)
    }

    private fun enablePremultipliedBlend(enabled: Boolean) {
        if (!enabled) {
            GLES20.glDisable(GLES20.GL_BLEND)
            return
        }
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
    }

    private fun present() {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glViewport(0, 0, outW, outH)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        val scale = min(outW.toFloat() / canvasW, outH.toFloat() / canvasH)
        val vw = (canvasW * scale).toInt().coerceAtLeast(1)
        val vh = (canvasH * scale).toInt().coerceAtLeast(1)
        GLES20.glViewport((outW - vw) / 2, (outH - vh) / 2, vw, vh)
        useProgram(blitProgram)
        bind(accum.texture, 0, "uTex")
        GlUtil.drawQuad(blitProgram, GlUtil.FULL_QUAD)
    }

    private var activeProgram = 0

    private fun useProgram(program: Int) {
        GLES20.glUseProgram(program)
        activeProgram = program
    }

    private fun bind(texture: Int, unit: Int, uniform: String) {
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + unit)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(activeProgram, uniform), unit)
    }

    private fun uniform1(name: String, value: Float) {
        GLES20.glUniform1f(GLES20.glGetUniformLocation(activeProgram, name), value)
    }

    private fun uniform1i(name: String, value: Int) {
        GLES20.glUniform1i(GLES20.glGetUniformLocation(activeProgram, name), value)
    }

    private fun uniform3(name: String, a: Float, b: Float, c: Float) {
        GLES20.glUniform3f(GLES20.glGetUniformLocation(activeProgram, name), a, b, c)
    }

    private fun quadVertices(
        halfW: Float,
        halfH: Float,
        centerX: Float,
        centerY: Float,
        rotationDeg: Float,
        flipV: Boolean = false
    ): FloatArray {
        val rad = Math.toRadians(rotationDeg.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        val out = FloatArray(16)
        val corners = arrayOf(
            floatArrayOf(0f, 0f), floatArrayOf(1f, 0f),
            floatArrayOf(0f, 1f), floatArrayOf(1f, 1f)
        )
        for (index in 0 until 4) {
            val u = corners[index][0]
            // Bitmap textures have v=0 at the image top; OES/FBO textures have v=0 at the
            // image bottom. flipV normalizes OES-sourced draws so video is not upside down.
            val v = if (flipV) 1f - corners[index][1] else corners[index][1]
            val x = (u - 0.5f) * halfW * 2f
            val y = (v - 0.5f) * halfH * 2f
            val rx = x * c - y * s
            val ry = x * s + y * c
            val sx = centerX + rx
            val sy = centerY + ry
            out[index * 4] = 2f * sx / canvasW - 1f
            out[index * 4 + 1] = 1f - 2f * sy / canvasH
            out[index * 4 + 2] = u
            out[index * 4 + 3] = v
        }
        return out
    }

    fun release() {
        for (entry in sources.values) runCatching { entry.source.release() }
        sources.clear()
        for (target in procTargets.values) runCatching { target.release() }
        procTargets.clear()
        for (target in listOf(accum, canvasA, canvasB, transTarget, fromTarget, toTarget)) {
            runCatching { target.release() }
        }
        for (bitmap in images.values) runCatching { bitmap.recycle() }
        images.clear()
        for (id in imageTextures.values) runCatching { GlUtil.deleteTexture(id) }
        imageTextures.clear()
        for ((_, bitmap) in overlayCache.values) runCatching { bitmap.recycle() }
        overlayCache.clear()
        listOf(drawProgram, oesProgram, blitProgram, gradeProgram, fxProgram, cutoutProgram, isolateProgram)
            .forEach { runCatching { GLES20.glDeleteProgram(it) } }
        transitionPrograms.values.forEach { runCatching { GLES20.glDeleteProgram(it) } }
        transitionPrograms.clear()
    }
}
