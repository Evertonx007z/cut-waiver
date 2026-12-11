package com.example.render.preview

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import android.view.TextureView
import com.example.engine.ShapeAndMaskEngine
import com.example.model.ClipMask
import com.example.model.ColorGrade
import com.example.model.EffectType
import com.example.model.MaskScope
import com.example.render.FxPass
import com.example.render.gl.EglCore
import com.example.render.gl.GlUtil
import com.example.render.gl.ShaderLib

/**
 * A lane surface that shows a player's output with the clip's grade, visual FX and masks applied,
 * using the same GLSL the export compositor uses.
 *
 * The player renders into [videoSurface]; this view samples it as an OES texture, shades it at the
 * surface size and draws the result into its own window surface. Scale, offset, rotation and
 * opacity stay in the caller's `graphicsLayer`, exactly as they were with a plain `TextureView`.
 *
 * All GL work happens on a private render thread; [setLook] only publishes parameters, so the UI
 * thread never blocks on EGL. Masks refresh at 10 Hz and pixel-derived masks (luma, chroma, AI)
 * are neutral here — they are exact at rest and in export, which is the documented divergence.
 */
class GradedVideoView(context: Context) : TextureView(context), TextureView.SurfaceTextureListener {

    /** Give this to the player: `player.setVideoSurface(view.videoSurface)`. */
    @Volatile
    var videoSurface: Surface? = null
        private set

    /**
     * Set when [videoSurface] becomes usable. The caller that wants the surface polls it or
     * registers a one-shot callback; the surface is published on the render thread, so the
     * player must be attached from a callback rather than read directly.
     */
    @Volatile
    var onSurfaceReady: ((Surface) -> Unit)? = null

    /**
     * Set just before [videoSurface] is released, so the owner can detach the player while the
     * surface is still valid. Detaching after release would crash the player.
     */
    @Volatile
    var onSurfaceRelease: (() -> Unit)? = null

    private val lookLock = Any()
    private var grade: ColorGrade = ColorGrade()
    private var fx: List<FxPass> = emptyList()
    private var masks: List<ClipMask> = emptyList()
    private var localMs: Long = 0L
    private var chromaHex: Long = 0L

    private class Matte(val texture: Int, val bucket: Long, val key: Int)

    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var renderer: LaneRenderer? = null

    @Volatile private var frameAvailable = false
    @Volatile private var destroyed = false

    init {
        isOpaque = false
        surfaceTextureListener = this
    }

    /** Publishes what to draw. Called on every playhead tick and on any grade/FX edit. */
    fun setLook(
        grade: ColorGrade,
        fx: List<FxPass>,
        masks: List<ClipMask>,
        localMs: Long,
        chromaHex: Long
    ) {
        val masksChanged = synchronized(lookLock) {
            val changed = this.masks !== masks
            this.grade = grade
            this.fx = fx
            this.masks = masks
            this.localMs = localMs
            this.chromaHex = chromaHex
            changed
        }
        handler?.post {
            if (masksChanged) renderer?.invalidateMasks()
            renderer?.draw()
        }
    }

    // ------------------------------------------------------------------ TextureView callbacks

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        destroyed = false
        surface.setDefaultBufferSize(width.coerceAtLeast(2), height.coerceAtLeast(2))
        val t = HandlerThread("lane-grade").apply { start() }
        thread = t
        val h = Handler(t.looper)
        handler = h
        h.post {
            runCatching {
                val egl = EglCore()
                val window = egl.createWindowSurface(Surface(surface))
                egl.makeCurrent(window)
                val r = LaneRenderer(egl, window, width.coerceAtLeast(2), height.coerceAtLeast(2))
                renderer = r
                videoSurface = r.playerSurface
                onSurfaceReady?.invoke(r.playerSurface)
                r.draw()
            }.onFailure { t.quitSafely() }
        }
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        surface.setDefaultBufferSize(width.coerceAtLeast(2), height.coerceAtLeast(2))
        handler?.post {
            renderer?.resize(width.coerceAtLeast(2), height.coerceAtLeast(2))
            renderer?.draw()
        }
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        destroyed = true
        stopRenderer()
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    private fun onFrame() {
        frameAvailable = true
        handler?.post { renderer?.draw() }
    }

    private fun stopRenderer() {
        val h = handler
        val t = thread
        handler = null
        thread = null
        if (h == null) {
            t?.quitSafely()
            return
        }
        h.post {
            // Detach before release: the player must not render into a dead surface.
            runCatching { onSurfaceRelease?.invoke() }
            runCatching { renderer?.release() }
            renderer = null
            videoSurface = null
            t?.quitSafely()
        }
    }

    // ------------------------------------------------------------------ renderer

    private inner class LaneRenderer(
        private val egl: EglCore,
        private val window: android.opengl.EGLSurface,
        initialWidth: Int,
        initialHeight: Int
    ) {
        private val oes = GlUtil.createOesTexture()
        private val source = SurfaceTexture(oes)
        val playerSurface: Surface = Surface(source)

        private val oesProgram = GlUtil.link(ShaderLib.OES_VERTEX, ShaderLib.OES_DRAW_FRAGMENT)
        private val blitProgram = GlUtil.link(ShaderLib.QUAD_VERTEX, ShaderLib.SIMPLE_BLIT_FRAGMENT)
        private val gradeProgram = GlUtil.link(ShaderLib.QUAD_VERTEX, ShaderLib.COLOR_GRADE_FRAGMENT)
        private val fxProgram = GlUtil.link(ShaderLib.QUAD_VERTEX, ShaderLib.VISUAL_FX_FRAGMENT)
        private val cutoutProgram = GlUtil.link(ShaderLib.QUAD_VERTEX, ShaderLib.ALPHA_CUTOUT_FRAGMENT)
        private val isolateProgram = GlUtil.link(ShaderLib.QUAD_VERTEX, ShaderLib.ISOLATE_MASK_FRAGMENT)

        private val texMatrix = FloatArray(16)

        /** Surface size; updated by [resize] when the view is laid out again. */
        private var width = initialWidth
        private var height = initialHeight

        private var textureA = GlUtil.createTexture2D(width, height)
        private var fboA = GlUtil.createFbo(textureA)
        private var textureB = GlUtil.createTexture2D(width, height)
        private var fboB = GlUtil.createFbo(textureB)
        private var textureOrig = 0
        private var fboOrig = 0

        private val mattes = HashMap<MaskScope, Matte>()

        init {
            source.setOnFrameAvailableListener { onFrame() }
        }

        fun resize(w: Int, h: Int) {
            if (w == width && h == height) return
            width = w
            height = h
            releaseTargets()
            textureA = GlUtil.createTexture2D(w, h)
            fboA = GlUtil.createFbo(textureA)
            textureB = GlUtil.createTexture2D(w, h)
            fboB = GlUtil.createFbo(textureB)
        }

        fun invalidateMasks() {
            mattes.values.forEach { runCatching { GlUtil.deleteTexture(it.texture) } }
            mattes.clear()
        }

        fun draw() {
            if (destroyed) return
            val freshFrame = frameAvailable
            if (freshFrame) {
                runCatching { source.updateTexImage() }
                source.getTransformMatrix(texMatrix)
                frameAvailable = false
            }

            val gradeSnapshot: ColorGrade
            val fxSnapshot: List<FxPass>
            val masksSnapshot: List<ClipMask>
            val localSnapshot: Long
            val chromaSnapshot: Long
            synchronized(lookLock) {
                gradeSnapshot = grade
                fxSnapshot = fx
                masksSnapshot = masks
                localSnapshot = localMs
                chromaSnapshot = chromaHex
            }

            egl.makeCurrent(window)

            // 1. Decoder frame -> A, sampled through the SurfaceTexture transform — only when a
            // fresh frame arrived. Still-image clips produce exactly one frame; re-sampling the
            // OES texture afterwards is harmless, but re-presenting the cached texture A is what
            // keeps the still (and every grade/FX edit) correct without a new decoder frame.
            if (freshFrame) {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboA)
                GLES20.glViewport(0, 0, width, height)
                GLES20.glDisable(GLES20.GL_BLEND)
                useProgram(oesProgram)
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oes)
                GLES20.glUniform1i(location(oesProgram, "uTex"), 0)
                GLES20.glUniformMatrix4fv(location(oesProgram, "uTexMatrix"), 1, false, texMatrix, 0)
                GLES20.glUniform1f(location(oesProgram, "uAlpha"), 1f)
                GlUtil.drawQuad(oesProgram, GlUtil.FULL_QUAD)
            }

            val isolateMasks = masksSnapshot.filter { it.scope == MaskScope.ISOLATE_EFFECTS }
            if (isolateMasks.isNotEmpty()) {
                ensureOrigTarget()
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboOrig)
                GLES20.glViewport(0, 0, width, height)
                useProgram(blitProgram)
                bindTexture(textureA, 0, "uTex")
                GlUtil.drawQuad(blitProgram, GlUtil.FULL_QUAD)
            }

            var curTex = textureA
            var curFbo = fboA
            var outTex = textureB
            var outFbo = fboB

            /** Renders the current result into the spare target, then swaps the two. */
            fun step(render: (input: Int, targetFbo: Int) -> Unit) {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, outFbo)
                GLES20.glViewport(0, 0, width, height)
                GLES20.glDisable(GLES20.GL_BLEND)
                render(curTex, outFbo)
                val t = curTex; curTex = outTex; outTex = t
                val f = curFbo; curFbo = outFbo; outFbo = f
            }

            if (!gradeSnapshot.isNeutral) {
                step { input, target -> runGrade(gradeSnapshot, input, target) }
            }
            for (pass in fxSnapshot) {
                step { input, target -> runFx(pass, chromaSnapshot, input, target) }
            }

            if (masksSnapshot.any { it.scope == MaskScope.ALPHA_CUTOUT }) {
                val matte = matteTexture(MaskScope.ALPHA_CUTOUT, masksSnapshot, localSnapshot)
                if (matte != 0) {
                    step { input, target -> runCutout(input, matte, target) }
                }
            }
            if (isolateMasks.isNotEmpty() && textureOrig != 0) {
                val matte = matteTexture(MaskScope.ISOLATE_EFFECTS, masksSnapshot, localSnapshot)
                if (matte != 0) {
                    step { input, target -> runIsolate(textureOrig, input, matte, target) }
                }
            }

            // 2. To the view, stretched like a plain TextureView; the caller fixes the aspect.
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            GLES20.glViewport(0, 0, width, height)
            GLES20.glDisable(GLES20.GL_BLEND)
            GLES20.glClearColor(0f, 0f, 0f, 0f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            useProgram(blitProgram)
            bindTexture(curTex, 0, "uTex")
            GlUtil.drawQuad(blitProgram, GlUtil.FULL_QUAD)

            egl.swapBuffers(window)
        }

        private fun runGrade(grade: ColorGrade, input: Int, targetFbo: Int) {
            useProgram(gradeProgram)
            bindTexture(input, 0, "uTex")
            GLES20.glUniform3f(location(gradeProgram, "uLift"), grade.lift.r, grade.lift.g, grade.lift.b)
            GLES20.glUniform3f(location(gradeProgram, "uGamma"), grade.gamma.r, grade.gamma.g, grade.gamma.b)
            GLES20.glUniform3f(location(gradeProgram, "uGain"), grade.gain.r, grade.gain.g, grade.gain.b)
            GLES20.glUniform3f(location(gradeProgram, "uOffset"), grade.offset.r, grade.offset.g, grade.offset.b)
            GLES20.glUniform1f(location(gradeProgram, "uContrast"), grade.contrast)
            GLES20.glUniform1f(location(gradeProgram, "uPivot"), grade.pivot)
            GLES20.glUniform1f(location(gradeProgram, "uSat"), (grade.saturation / 50f).coerceIn(0f, 2.5f))
            GLES20.glUniform1f(location(gradeProgram, "uTemp"), grade.temp / 100f)
            GLES20.glUniform1f(location(gradeProgram, "uTint"), grade.tint / 100f)
            GLES20.glUniform1f(location(gradeProgram, "uShadows"), grade.shadows / 100f)
            GLES20.glUniform1f(location(gradeProgram, "uHighlights"), grade.highlights / 100f)
            GLES20.glUniform1f(location(gradeProgram, "uColorBoost"), grade.colorBoost / 100f)
            GlUtil.drawQuad(gradeProgram, GlUtil.FULL_QUAD)
        }

        private fun runFx(pass: FxPass, chromaHex: Long, input: Int, targetFbo: Int) {
            useProgram(fxProgram)
            bindTexture(input, 0, "uTex")
            GLES20.glUniform1i(location(fxProgram, "uFxType"), fxCode(pass.type))
            GLES20.glUniform3f(location(fxProgram, "uParams"), pass.p1, pass.p2, pass.p3)
            val key = chromaHex.toInt()
            GLES20.glUniform3f(
                location(fxProgram, "uKeyColor"),
                ((key ushr 16) and 0xFF) / 255f,
                ((key ushr 8) and 0xFF) / 255f,
                (key and 0xFF) / 255f
            )
            GLES20.glUniform2f(location(fxProgram, "uTexel"), 1f / width, 1f / height)
            GLES20.glUniform1f(location(fxProgram, "uTimeSec"), (pass.localMs % 60_000L) / 1000f)
            GlUtil.drawQuad(fxProgram, GlUtil.FULL_QUAD)
        }

        private fun runCutout(input: Int, matte: Int, targetFbo: Int) {
            useProgram(cutoutProgram)
            bindTexture(input, 0, "uTex")
            bindTexture(matte, 1, "uMatteTex")
            GlUtil.drawQuad(cutoutProgram, GlUtil.FULL_QUAD)
        }

        private fun runIsolate(orig: Int, fx: Int, matte: Int, targetFbo: Int) {
            useProgram(isolateProgram)
            bindTexture(orig, 0, "uOrigTex")
            bindTexture(fx, 1, "uFxTex")
            bindTexture(matte, 2, "uMatteTex")
            GlUtil.drawQuad(isolateProgram, GlUtil.FULL_QUAD)
        }

        /** The matte texture for [scope], rebuilt at most every 100 ms. 0 when no mask applies. */
        private fun matteTexture(scope: MaskScope, masks: List<ClipMask>, atMs: Long): Int {
            val bucket = (atMs / 100L) * 100L
            val key = masks.filter { it.scope == scope }
                .joinToString { "${it.id}:${it.enabled}:${it.type}:${it.inverted}:${it.opacity}" }
                .hashCode()
            val cached = mattes[scope]
            if (cached != null && cached.bucket == bucket && cached.key == key) return cached.texture

            val values = ShapeAndMaskEngine.buildCombinedAlphaMaskAtSize(
                w = width,
                h = height,
                masks = masks,
                localMs = atMs,
                desiredScope = scope
            ) ?: return 0

            val texture = cached?.texture ?: GlUtil.createTexture2D(width, height)
            GlUtil.uploadMatte(texture, values, width, height)
            mattes[scope] = Matte(texture, bucket, key)
            return texture
        }

        private fun ensureOrigTarget() {
            if (textureOrig != 0) return
            textureOrig = GlUtil.createTexture2D(width, height)
            fboOrig = GlUtil.createFbo(textureOrig)
        }

        private fun fxCode(type: EffectType): Int = when (type) {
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

        private var activeProgram = 0

        private fun useProgram(program: Int) {
            GLES20.glUseProgram(program)
            activeProgram = program
        }

        private fun location(program: Int, name: String): Int =
            GLES20.glGetUniformLocation(program, name)

        private fun bindTexture(texture: Int, unit: Int, uniform: String) {
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + unit)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
            GLES20.glUniform1i(location(activeProgram, uniform), unit)
        }

        private fun releaseTargets() {
            GlUtil.deleteFbo(fboA)
            GlUtil.deleteFbo(fboB)
            GlUtil.deleteTexture(textureA)
            GlUtil.deleteTexture(textureB)
            if (fboOrig != 0) GlUtil.deleteFbo(fboOrig)
            if (textureOrig != 0) GlUtil.deleteTexture(textureOrig)
            fboOrig = 0
            textureOrig = 0
            mattes.values.forEach { runCatching { GlUtil.deleteTexture(it.texture) } }
            mattes.clear()
        }

        fun release() {
            releaseTargets()
            GlUtil.deleteTexture(oes)
            runCatching { playerSurface.release() }
            runCatching { source.release() }
            listOf(oesProgram, blitProgram, gradeProgram, fxProgram, cutoutProgram, isolateProgram)
                .forEach { runCatching { GLES20.glDeleteProgram(it) } }
            egl.destroySurface(window)
            runCatching { egl.release() }
        }
    }
}
