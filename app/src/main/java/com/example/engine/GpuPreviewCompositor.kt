package com.example.engine

import android.graphics.Bitmap
import android.graphics.Rect
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import android.opengl.Matrix
import com.example.model.ClipTransform
import com.example.model.ClipTransition
import com.example.model.ColorGrade
import com.example.model.EffectType
import com.example.model.GLTransitionType
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Hardware-accelerated OpenGL ES 2.0 / EGL14 offscreen preview compositor.
 *
 * Implements the GPU Composition Pipeline tier:
 * - Dedicated single EGL thread owning one persistent EGL14 context + Pbuffer surface
 * - Dual ping-pong FBO render targets for zero-CPU-roundtrip multi-pass shading
 * - GLSL fragment shaders for Color Grading (Lift/Gamma/Gain/Offset/Temp/Tint/Contrast/Shadows/Highlights/Saturation),
 *   all Visual FX (Chroma Key + spill suppression, Blur, Cinema DOF, Glow, Vignette, Film Grain, Chromatic, Sharpen,
 *   Glitch/VHS, Radial Blur, Pixelate, Mirror/Flip, Posterize), mask matte compositing, and all 18 GLTransitions
 * - Direct ByteBuffer readback + 3-slot Bitmap ring buffer to eliminate per-frame GC allocation
 */
object GpuPreviewCompositor {

    private val glExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "CutWaiver-GLCompositor").apply { isDaemon = true }
    }

    @Volatile
    private var eglFailed = false

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var initialized = false

    private var fboWidth = 0
    private var fboHeight = 0
    private val fboIds = IntArray(2)
    private val fboTexIds = IntArray(2)
    private var activeFboIndex = 0

    private var quadVbo = 0
    private val texPool = LinkedHashMap<String, Int>(24, 0.75f, true)
    private const val MAX_GL_TEXTURES = 18

    private var blitProgram = 0
    private var colorGradeProgram = 0
    private var visualFxProgram = 0
    private var alphaCompositeProgram = 0
    private var isolateCompositeProgram = 0
    private val transitionPrograms = HashMap<GLTransitionType, Int>()

    private var readbackBuf: ByteBuffer? = null
    private var ringW = 0
    private var ringH = 0
    private val outputRing = arrayOfNulls<Bitmap>(3)
    private var ringCursor = 0

    private val quadData = floatArrayOf(
        // x, y, u, v
        -1f, -1f, 0f, 0f,
         1f, -1f, 1f, 0f,
        -1f,  1f, 0f, 1f,
         1f,  1f, 1f, 1f
    )

    private val mvpIdentity = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }
    private val mvpWork = FloatArray(16)

    data class GpuFxPass(
        val type: EffectType,
        val p1: Float,
        val p2: Float,
        val p3: Float,
        val keyColorHex: Long,
        val localMs: Long
    )

    fun isAvailable(): Boolean = !eglFailed

    fun ownsBitmap(bmp: Bitmap?): Boolean = bmp != null && outputRing.any { it === bmp }

    /**
     * Composites a clip layer (with visual FX, color grade, masks, and transform) onto the active GPU FBO,
     * OR renders a full GLTransition between two pre-rendered bitmaps, entirely on the GPU.
     */
    fun shadeClipBitmap(
        srcBmp: Bitmap,
        colorGrade: ColorGrade?,
        fxPasses: List<GpuFxPass>,
        chromaKeyHex: Long,
        isolateMatte: FloatArray?,
        cutoutMatte: FloatArray?,
        scissorRect: Rect? = null
    ): Bitmap? {
        if (eglFailed) return null
        return runOnGlThread {
            if (!ensureGl()) return@runOnGlThread null
            val w = srcBmp.width.coerceAtLeast(2)
            val h = srcBmp.height.coerceAtLeast(2)
            ensureFbos(w, h)

            val srcTex = uploadTempTexture(srcBmp) ?: return@runOnGlThread null
            var currentTex = srcTex
            var targetIdx = 0

            try {
                // Compute hardware glScissor bounds inside [0..w, 0..h] so offscreen pixels are discarded in GPU rasterization
                val sx = (scissorRect?.left ?: 0).coerceIn(0, w - 1)
                val sy = (scissorRect?.top ?: 0).coerceIn(0, h - 1)
                val sw = ((scissorRect?.right ?: w).coerceIn(sx + 1, w) - sx).coerceAtLeast(1)
                val sh = ((scissorRect?.bottom ?: h).coerceIn(sy + 1, h) - sy).coerceAtLeast(1)

                if (sx > 0 || sy > 0 || sw < w || sh < h) {
                    GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
                    GLES20.glClearColor(0f, 0f, 0f, 0f)
                    for (i in 0..1) {
                        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboIds[i])
                        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
                    }
                }
                GLES20.glEnable(GLES20.GL_SCISSOR_TEST)
                GLES20.glScissor(sx, sy, sw, sh)

                // 1. Visual FX passes
                for (pass in fxPasses) {
                    val outIdx = targetIdx
                    runVisualFxPass(
                        inputTex = currentTex,
                        targetFbo = fboIds[outIdx],
                        w = w,
                        h = h,
                        pass = pass,
                        chromaHex = chromaKeyHex
                    )
                    currentTex = fboTexIds[outIdx]
                    targetIdx = 1 - outIdx
                }

                // 2. Color Grade pass
                if (colorGrade != null && !colorGrade.isNeutral) {
                    val outIdx = targetIdx
                    runColorGradePass(
                        inputTex = currentTex,
                        targetFbo = fboIds[outIdx],
                        w = w,
                        h = h,
                        grade = colorGrade
                    )
                    currentTex = fboTexIds[outIdx]
                    targetIdx = 1 - outIdx
                }

                // 3. Mask ISOLATE_EFFECTS blend (keep original outside matte, shaded inside)
                if (isolateMatte != null && isolateMatte.size == w * h && currentTex != srcTex) {
                    val matteTex = uploadAlphaMatteTexture(isolateMatte, w, h)
                    if (matteTex != 0) {
                        val outIdx = targetIdx
                        runIsolateMaskPass(srcTex, currentTex, matteTex, fboIds[outIdx], w, h)
                        GLES20.glDeleteTextures(1, intArrayOf(matteTex), 0)
                        currentTex = fboTexIds[outIdx]
                        targetIdx = 1 - outIdx
                    }
                }

                // 4. Mask ALPHA_CUTOUT multiply alpha
                if (cutoutMatte != null && cutoutMatte.size == w * h) {
                    val matteTex = uploadAlphaMatteTexture(cutoutMatte, w, h)
                    if (matteTex != 0) {
                        val outIdx = targetIdx
                        runAlphaCutoutPass(currentTex, matteTex, fboIds[outIdx], w, h)
                        GLES20.glDeleteTextures(1, intArrayOf(matteTex), 0)
                        currentTex = fboTexIds[outIdx]
                        targetIdx = 1 - outIdx
                    }
                }

                // Nothing changed on GPU
                if (currentTex == srcTex) return@runOnGlThread null

                val boundFbo = if (currentTex == fboTexIds[0]) fboIds[0] else fboIds[1]
                readFboToBitmap(boundFbo, w, h)
            } finally {
                GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
                GLES20.glDeleteTextures(1, intArrayOf(srcTex), 0)
            }
        }
    }

    /**
     * Executes any of the 18 [GLTransitionType] fragment shaders on GPU between [fromBmp] and [toBmp].
     */
    fun blendTransitionGpu(
        fromBmp: Bitmap?,
        toBmp: Bitmap,
        transition: ClipTransition,
        progress: Float
    ): Bitmap? {
        if (eglFailed || transition.type == GLTransitionType.NONE) return null
        return runOnGlThread {
            if (!ensureGl()) return@runOnGlThread null
            val w = toBmp.width.coerceAtLeast(2)
            val h = toBmp.height.coerceAtLeast(2)
            ensureFbos(w, h)

            val prog = getOrCompileTransitionProgram(transition.type)
            if (prog == 0) return@runOnGlThread null

            val toTex = uploadTempTexture(toBmp) ?: return@runOnGlThread null
            val fromTex = if (fromBmp != null) {
                uploadTempTexture(fromBmp)
            } else {
                createSolidColorTexture(0xFF0C0C0E.toInt(), 2, 2)
            }
            if (fromTex == null || fromTex == 0) {
                GLES20.glDeleteTextures(1, intArrayOf(toTex), 0)
                return@runOnGlThread null
            }

            try {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboIds[0])
                GLES20.glViewport(0, 0, w, h)
                GLES20.glEnable(GLES20.GL_SCISSOR_TEST)
                GLES20.glScissor(0, 0, w, h)
                GLES20.glUseProgram(prog)
                bindQuadAttributes(prog)

                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fromTex)
                GLES20.glUniform1i(GLES20.glGetUniformLocation(prog, "uFromTex"), 0)

                GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, toTex)
                GLES20.glUniform1i(GLES20.glGetUniformLocation(prog, "uToTex"), 1)

                GLES20.glUniform1f(GLES20.glGetUniformLocation(prog, "progress"), progress.coerceIn(0.001f, 0.999f))
                val smLoc = GLES20.glGetUniformLocation(prog, "smoothness")
                if (smLoc >= 0) GLES20.glUniform1f(smLoc, transition.smoothness.coerceIn(0.02f, 1f))
                val dirLoc = GLES20.glGetUniformLocation(prog, "direction")
                if (dirLoc >= 0) {
                    val rad = Math.toRadians(transition.angleDeg.toDouble())
                    GLES20.glUniform2f(dirLoc, cos(rad).toFloat(), sin(rad).toFloat())
                }

                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                readFboToBitmap(fboIds[0], w, h)
            } finally {
                GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
                GLES20.glDeleteTextures(2, intArrayOf(toTex, fromTex), 0)
            }
        }
    }

    /**
     * Draws [bmp] onto an arbitrary background [canvasBmp] or returns a pooled Bitmap copy via GPU transform pass.
     */
    fun release() {
        runOnGlThread {
            if (!initialized) return@runOnGlThread
            texPool.values.forEach { id -> GLES20.glDeleteTextures(1, intArrayOf(id), 0) }
            texPool.clear()
            if (fboIds[0] != 0) GLES20.glDeleteFramebuffers(2, fboIds, 0)
            if (fboTexIds[0] != 0) GLES20.glDeleteTextures(2, fboTexIds, 0)
            if (quadVbo != 0) GLES20.glDeleteBuffers(1, intArrayOf(quadVbo), 0)
            listOf(blitProgram, colorGradeProgram, visualFxProgram, alphaCompositeProgram, isolateCompositeProgram)
                .filter { it != 0 }.forEach { GLES20.glDeleteProgram(it) }
            transitionPrograms.values.filter { it != 0 }.forEach { GLES20.glDeleteProgram(it) }
            transitionPrograms.clear()

            EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
            if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
            if (eglDisplay != EGL14.EGL_NO_DISPLAY) EGL14.eglTerminate(eglDisplay)
            initialized = false
        }
    }

    private fun <T> runOnGlThread(block: () -> T): T? {
        return try {
            glExecutor.submit(Callable { block() }).get()
        } catch (_: Throwable) {
            null
        }
    }

    private fun ensureGl(): Boolean {
        if (initialized) {
            EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
            return true
        }
        return try {
            val disp = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (disp == EGL14.EGL_NO_DISPLAY) {
                eglFailed = true; return false
            }
            val vers = IntArray(2)
            if (!EGL14.eglInitialize(disp, vers, 0, vers, 1)) {
                eglFailed = true; return false
            }
            val cfgAttribs = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numCfg = IntArray(1)
            if (!EGL14.eglChooseConfig(disp, cfgAttribs, 0, configs, 0, 1, numCfg, 0) || numCfg[0] == 0) {
                eglFailed = true; return false
            }
            val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            val ctx = EGL14.eglCreateContext(disp, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            if (ctx == EGL14.EGL_NO_CONTEXT) {
                eglFailed = true; return false
            }
            val surfAttribs = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
            val surf = EGL14.eglCreatePbufferSurface(disp, configs[0], surfAttribs, 0)
            if (surf == EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroyContext(disp, ctx)
                eglFailed = true; return false
            }
            if (!EGL14.eglMakeCurrent(disp, surf, surf, ctx)) {
                EGL14.eglDestroySurface(disp, surf)
                EGL14.eglDestroyContext(disp, ctx)
                eglFailed = true; return false
            }

            eglDisplay = disp
            eglContext = ctx
            eglSurface = surf

            val vboArr = IntArray(1)
            GLES20.glGenBuffers(1, vboArr, 0)
            quadVbo = vboArr[0]
            val qBuf = ByteBuffer.allocateDirect(quadData.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            qBuf.put(quadData).position(0)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, quadVbo)
            GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, quadData.size * 4, qBuf, GLES20.GL_STATIC_DRAW)

            colorGradeProgram = buildProgram(QUAD_VERTEX_SHADER, COLOR_GRADE_FRAGMENT_SHADER)
            visualFxProgram = buildProgram(QUAD_VERTEX_SHADER, VISUAL_FX_FRAGMENT_SHADER)
            alphaCompositeProgram = buildProgram(QUAD_VERTEX_SHADER, ALPHA_CUTOUT_FRAGMENT_SHADER)
            isolateCompositeProgram = buildProgram(QUAD_VERTEX_SHADER, ISOLATE_MASK_FRAGMENT_SHADER)
            blitProgram = buildProgram(QUAD_VERTEX_SHADER, SIMPLE_BLIT_FRAGMENT_SHADER)

            initialized = colorGradeProgram != 0 && visualFxProgram != 0
            if (!initialized) eglFailed = true
            initialized
        } catch (_: Throwable) {
            eglFailed = true
            false
        }
    }

    private fun ensureFbos(w: Int, h: Int) {
        if (fboWidth == w && fboHeight == h && fboIds[0] != 0) return
        if (fboIds[0] != 0) {
            GLES20.glDeleteFramebuffers(2, fboIds, 0)
            GLES20.glDeleteTextures(2, fboTexIds, 0)
        }
        GLES20.glGenFramebuffers(2, fboIds, 0)
        GLES20.glGenTextures(2, fboTexIds, 0)
        for (i in 0..1) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fboTexIds[i])
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexImage2D(
                GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0,
                GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null
            )
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboIds[i])
            GLES20.glFramebufferTexture2D(
                GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0,
                GLES20.GL_TEXTURE_2D, fboTexIds[i], 0
            )
        }
        fboWidth = w
        fboHeight = h
    }

    private fun uploadTempTexture(bmp: Bitmap): Int? {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        if (ids[0] == 0) return null
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, ids[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
        return ids[0]
    }

    private fun createSolidColorTexture(argb: Int, w: Int, h: Int): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        if (ids[0] == 0) return 0
        val bb = ByteBuffer.allocateDirect(w * h * 4)
        val a = ((argb ushr 24) and 0xFF).toByte()
        val r = ((argb ushr 16) and 0xFF).toByte()
        val g = ((argb ushr 8) and 0xFF).toByte()
        val b = (argb and 0xFF).toByte()
        for (i in 0 until w * h) {
            bb.put(r); bb.put(g); bb.put(b); bb.put(a)
        }
        bb.rewind()
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, ids[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, bb)
        return ids[0]
    }

    private fun uploadAlphaMatteTexture(matte: FloatArray, w: Int, h: Int): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        if (ids[0] == 0) return 0
        val bb = ByteBuffer.allocateDirect(w * h * 4)
        for (i in 0 until w * h) {
            val v = (matte[i].coerceIn(0f, 1f) * 255f).toInt().toByte()
            bb.put(v); bb.put(v); bb.put(v); bb.put(v)
        }
        bb.rewind()
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, ids[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, bb)
        return ids[0]
    }

    private fun runColorGradePass(inputTex: Int, targetFbo: Int, w: Int, h: Int, grade: ColorGrade) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targetFbo)
        GLES20.glViewport(0, 0, w, h)
        GLES20.glUseProgram(colorGradeProgram)
        bindQuadAttributes(colorGradeProgram)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, inputTex)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(colorGradeProgram, "uTex"), 0)

        GLES20.glUniform3f(GLES20.glGetUniformLocation(colorGradeProgram, "uLift"), grade.lift.r, grade.lift.g, grade.lift.b)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(colorGradeProgram, "uGamma"), grade.gamma.r, grade.gamma.g, grade.gamma.b)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(colorGradeProgram, "uGain"), grade.gain.r, grade.gain.g, grade.gain.b)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(colorGradeProgram, "uOffset"), grade.offset.r, grade.offset.g, grade.offset.b)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(colorGradeProgram, "uContrast"), grade.contrast)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(colorGradeProgram, "uPivot"), grade.pivot)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(colorGradeProgram, "uSat"), (grade.saturation / 50f).coerceIn(0f, 2.5f))
        GLES20.glUniform1f(GLES20.glGetUniformLocation(colorGradeProgram, "uTemp"), grade.temp / 100f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(colorGradeProgram, "uTint"), grade.tint / 100f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(colorGradeProgram, "uShadows"), grade.shadows / 100f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(colorGradeProgram, "uHighlights"), grade.highlights / 100f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(colorGradeProgram, "uColorBoost"), grade.colorBoost / 100f)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun runVisualFxPass(
        inputTex: Int,
        targetFbo: Int,
        w: Int,
        h: Int,
        pass: GpuFxPass,
        chromaHex: Long
    ) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targetFbo)
        GLES20.glViewport(0, 0, w, h)
        GLES20.glUseProgram(visualFxProgram)
        bindQuadAttributes(visualFxProgram)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, inputTex)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(visualFxProgram, "uTex"), 0)

        val fxCode = when (pass.type) {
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
        val keyInt = chromaHex.toInt()
        val kr = ((keyInt ushr 16) and 0xFF) / 255f
        val kg = ((keyInt ushr 8) and 0xFF) / 255f
        val kb = (keyInt and 0xFF) / 255f

        GLES20.glUniform1i(GLES20.glGetUniformLocation(visualFxProgram, "uFxType"), fxCode)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(visualFxProgram, "uParams"), pass.p1, pass.p2, pass.p3)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(visualFxProgram, "uKeyColor"), kr, kg, kb)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(visualFxProgram, "uTexel"), 1f / w, 1f / h)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(visualFxProgram, "uTimeSec"), (pass.localMs % 60_000L) / 1000f)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun runIsolateMaskPass(origTex: Int, fxTex: Int, matteTex: Int, targetFbo: Int, w: Int, h: Int) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targetFbo)
        GLES20.glViewport(0, 0, w, h)
        GLES20.glUseProgram(isolateCompositeProgram)
        bindQuadAttributes(isolateCompositeProgram)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, origTex)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(isolateCompositeProgram, "uOrigTex"), 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fxTex)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(isolateCompositeProgram, "uFxTex"), 1)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE2)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, matteTex)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(isolateCompositeProgram, "uMatteTex"), 2)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun runAlphaCutoutPass(srcTex: Int, matteTex: Int, targetFbo: Int, w: Int, h: Int) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targetFbo)
        GLES20.glViewport(0, 0, w, h)
        GLES20.glUseProgram(alphaCompositeProgram)
        bindQuadAttributes(alphaCompositeProgram)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, srcTex)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(alphaCompositeProgram, "uTex"), 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, matteTex)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(alphaCompositeProgram, "uMatteTex"), 1)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun readFboToBitmap(fboId: Int, w: Int, h: Int): Bitmap {
        val byteCount = w * h * 4
        var bb = readbackBuf
        if (bb == null || bb.capacity() < byteCount) {
            bb = ByteBuffer.allocateDirect(byteCount).order(ByteOrder.nativeOrder())
            readbackBuf = bb
        }
        bb.clear()
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboId)
        GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, bb)
        bb.rewind()

        if (ringW != w || ringH != h) {
            outputRing.fill(null)
            ringW = w
            ringH = h
            ringCursor = 0
        }
        val slot = ringCursor
        ringCursor = (ringCursor + 1) % outputRing.size
        val bmp = outputRing[slot]?.takeIf { !it.isRecycled && it.width == w && it.height == h }
            ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { outputRing[slot] = it }
        bmp.copyPixelsFromBuffer(bb)
        return bmp
    }

    private fun bindQuadAttributes(program: Int) {
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, quadVbo)
        val posLoc = GLES20.glGetAttribLocation(program, "aPos")
        val uvLoc = GLES20.glGetAttribLocation(program, "aUv")
        if (posLoc >= 0) {
            GLES20.glEnableVertexAttribArray(posLoc)
            GLES20.glVertexAttribPointer(posLoc, 2, GLES20.GL_FLOAT, false, 16, 0)
        }
        if (uvLoc >= 0) {
            GLES20.glEnableVertexAttribArray(uvLoc)
            GLES20.glVertexAttribPointer(uvLoc, 2, GLES20.GL_FLOAT, false, 16, 8)
        }
    }

    private fun getOrCompileTransitionProgram(type: GLTransitionType): Int {
        transitionPrograms[type]?.let { return it }
        val frag = """
            precision mediump float;
            varying vec2 vUv;
            uniform sampler2D uFromTex;
            uniform sampler2D uToTex;
            uniform float progress;
            uniform float smoothness;
            uniform vec2 direction;
            vec4 getFromColor(vec2 uv) {
                return texture2D(uFromTex, clamp(uv, 0.0, 1.0));
            }
            vec4 getToColor(vec2 uv) {
                return texture2D(uToTex, clamp(uv, 0.0, 1.0));
            }
            ${type.glslCode}
            void main() {
                gl_FragColor = transition(vUv);
            }
        """.trimIndent()
        val prog = buildProgram(QUAD_VERTEX_SHADER, frag)
        if (prog != 0) transitionPrograms[type] = prog
        return prog
    }

    private fun buildProgram(vsSource: String, fsSource: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vsSource)
        if (vs == 0) return 0
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fsSource)
        if (fs == 0) {
            GLES20.glDeleteShader(vs)
            return 0
        }
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linkStatus, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        if (linkStatus[0] == 0) {
            GLES20.glDeleteProgram(prog)
            return 0
        }
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        if (shader == 0) return 0
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    // GLSL lives in com.example.render.gl.ShaderLib so preview and export compile the same source.
    private const val QUAD_VERTEX_SHADER = com.example.render.gl.ShaderLib.QUAD_VERTEX
    private const val SIMPLE_BLIT_FRAGMENT_SHADER = com.example.render.gl.ShaderLib.SIMPLE_BLIT_FRAGMENT
    private const val ALPHA_CUTOUT_FRAGMENT_SHADER = com.example.render.gl.ShaderLib.ALPHA_CUTOUT_FRAGMENT
    private const val ISOLATE_MASK_FRAGMENT_SHADER = com.example.render.gl.ShaderLib.ISOLATE_MASK_FRAGMENT
    private const val COLOR_GRADE_FRAGMENT_SHADER = com.example.render.gl.ShaderLib.COLOR_GRADE_FRAGMENT
    private const val VISUAL_FX_FRAGMENT_SHADER = com.example.render.gl.ShaderLib.VISUAL_FX_FRAGMENT

}
