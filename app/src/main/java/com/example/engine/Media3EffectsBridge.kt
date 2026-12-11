package com.example.engine

import android.content.Context
import android.graphics.Color
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import com.example.model.EffectType
import com.example.model.TimelineClip
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Media3 AudioProcessor bridging DspAudioEngine.ClipDspChain + Fairlight Track Fader/Pan +
 * Platform Loudness Normalization into Transformer AAC export.
 */
@OptIn(UnstableApi::class)
class DspChainAudioProcessor(
    private val clip: TimelineClip,
    private val anyDialogueActive: Boolean,
    private val trackVolume: Float = 1f,
    private val trackPan: Float = 0f,
    private val masterGain: Float = 1f,
    private val ceilingLinear: Float = 0.96f
) : BaseAudioProcessor() {

    private var dspChain = DspAudioEngine.ClipDspChain(44100)
    private var processedFrames: Long = 0L
    private var workStereo = FloatArray(4096)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount <= 0) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        dspChain = DspAudioEngine.ClipDspChain(inputAudioFormat.sampleRate.coerceAtLeast(8000))
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8000)
        val channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        val frameBytes = channels * 2
        val frameCount = remaining / frameBytes
        if (frameCount <= 0) return

        if (workStereo.size < frameCount * 2) {
            workStereo = FloatArray(frameCount * 2)
        }

        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        for (f in 0 until frameCount) {
            when (channels) {
                1 -> {
                    val m = inputBuffer.short.toFloat() / 32768f
                    workStereo[f * 2] = m
                    workStereo[f * 2 + 1] = m
                }
                else -> {
                    val l = inputBuffer.short.toFloat() / 32768f
                    val r = inputBuffer.short.toFloat() / 32768f
                    for (extra in 2 until channels) {
                        inputBuffer.short
                    }
                    workStereo[f * 2] = l
                    workStereo[f * 2 + 1] = r
                }
            }
        }

        val clipLocalStartMs = (processedFrames * 1000L) / sampleRate
        dspChain.processInterleavedStereo(
            samples = workStereo,
            frameCount = frameCount,
            clip = clip,
            clipLocalStartMs = clipLocalStartMs,
            anyDialogueActive = anyDialogueActive
        )

        val combinedPan = (clip.pan + trackPan).coerceIn(-1f, 1f)
        val panAngle = (combinedPan + 1f) * (PI * 0.25)
        val gainL = trackVolume.coerceIn(0f, 2.5f) * masterGain.coerceIn(0f, 4f) * cos(panAngle).toFloat() * 1.4142135f
        val gainR = trackVolume.coerceIn(0f, 2.5f) * masterGain.coerceIn(0f, 4f) * sin(panAngle).toFloat() * 1.4142135f

        val out = replaceOutputBuffer(frameCount * frameBytes).order(ByteOrder.LITTLE_ENDIAN)
        for (f in 0 until frameCount) {
            val l = softLimit(LoudnessNormalizer.applyCeiling(workStereo[f * 2] * gainL, ceilingLinear))
            val r = softLimit(LoudnessNormalizer.applyCeiling(workStereo[f * 2 + 1] * gainR, ceilingLinear))
            when (channels) {
                1 -> {
                    val mono = (((l + r) * 0.5f) * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                    out.putShort(mono)
                }
                else -> {
                    out.putShort((l * 32767f).toInt().coerceIn(-32768, 32767).toShort())
                    out.putShort((r * 32767f).toInt().coerceIn(-32768, 32767).toShort())
                    val mid = (((l + r) * 0.5f) * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                    for (extra in 2 until channels) {
                        out.putShort(mid)
                    }
                }
            }
        }
        processedFrames += frameCount
        out.flip()
    }

    private fun softLimit(v: Float): Float {
        // Continuous soft knee: identity up to ±knee, then a smooth rational saturation that
        // approaches ±1 without the discontinuity tanh(v) has at the threshold
        // (tanh(0.92) ≈ 0.73 would jump DOWN by 0.19 — heard as harsh buzzing on every peak).
        val knee = 0.92f
        val a = abs(v)
        if (a <= knee) return v
        val excess = a - knee
        val limit = 1f - knee
        val sat = knee + limit * (excess / (excess + limit * 0.5f))
        return if (v < 0f) -sat else sat
    }

    override fun onFlush() {
        processedFrames = 0L
        dspChain.reset()
    }

    override fun onReset() {
        processedFrames = 0L
        dspChain.reset()
    }
}

/**
 * Media3 GLSL shader effect applying keyframed visual effects during Transformer GPU export:
 * Chroma Key (RGB+HSV + spill suppression), Gaussian Blur, Cinema DOF, Warm Glow,
 * Cinema Vignette, Film Grain, Chromatic Shift, Sharpen, Glitch/VHS, Radial Blur,
 * Pixelate, Mirror/Flip, and Posterize.
 */
@OptIn(UnstableApi::class)
class VisualEffectsGlEffect(
    private val clip: TimelineClip
) : GlEffect {

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
        return VisualEffectsShaderProgram(useHdr, clip)
    }

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean {
        return clip.effects.none { eff ->
            eff.enabled && !eff.type.isAudioEffect && eff.type != EffectType.ZOOM_DRIFT
        }
    }
}

@OptIn(UnstableApi::class)
private class VisualEffectsShaderProgram(
    useHdr: Boolean,
    private val clip: TimelineClip
) : BaseGlShaderProgram(useHdr, 1) {

    private val glProgram = GlProgram(VERTEX_SHADER, FRAGMENT_SHADER)
    private var texelW = 1f / 1920f
    private var texelH = 1f / 1080f

    init {
        glProgram.setBufferAttribute(
            "aFramePosition",
            GlUtil.getNormalizedCoordinateBounds(),
            GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE
        )
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        val w = inputWidth.coerceAtLeast(1)
        val h = inputHeight.coerceAtLeast(1)
        texelW = 1f / w.toFloat()
        texelH = 1f / h.toFloat()
        return Size(w, h)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        val localMs = (presentationTimeUs / 1000L).coerceIn(0L, clip.durationMs.coerceAtLeast(1L))
        var blur = 0f
        var dof = 0f
        var dofFocus = 0.25f
        var glow = 0f
        var glowThresh = 0.35f
        var vignette = 0f
        var vignetteMid = 0.45f
        var grain = 0f
        var chromatic = 0f
        var sharpen = 0f
        var glitch = 0f
        var glitchScan = 0.45f
        var radialBlur = 0f
        var radialFocus = 0.35f
        var pixelate = 0f
        var mirror = 0f
        var mirrorMode = 0f
        var posterize = 0f
        var chromaMix = 0f
        var chromaRgb = floatArrayOf(0f, 0.84f, 0.29f)
        var chromaTargetHueNorm = 0.333f
        var chromaTol = 0.45f
        var chromaSpill = 0.35f

        for (eff in clip.effects) {
            if (!eff.enabled || eff.type.isAudioEffect) continue
            if (localMs < eff.rangeStartMs || localMs > eff.rangeEndMs) continue
            val (p1, p2, p3) = TransformMath.evaluateEffectParams(eff, localMs)
            if (eff.type == EffectType.CHROMA_KEY) {
                chromaMix = p1
                val keyInt = clip.chromaKeyColorHex.toInt()
                chromaRgb = floatArrayOf(
                    ((keyInt ushr 16) and 0xFF) / 255f,
                    ((keyInt ushr 8) and 0xFF) / 255f,
                    (keyInt and 0xFF) / 255f
                )
                val hsv = FloatArray(3)
                Color.colorToHSV(keyInt, hsv)
                chromaTargetHueNorm = hsv[0] / 360f
                chromaTol = p2
                chromaSpill = p3
                continue
            }
            if (p1 <= 0.004f) continue
            when (eff.type) {
                EffectType.DRIFT_BLUR -> blur = maxOf(blur, p1)
                EffectType.CINEMA_DOF -> {
                    dof = maxOf(dof, p1)
                    dofFocus = (0.14f + p2 * 0.42f).coerceIn(0.10f, 0.58f)
                }
                EffectType.GLOW -> {
                    glow = maxOf(glow, p1)
                    glowThresh = (0.12f + p2 * 0.50f).coerceIn(0.12f, 0.85f)
                }
                EffectType.VIGNETTE -> {
                    vignette = maxOf(vignette, p1)
                    vignetteMid = (0.22f + p2 * 0.50f).coerceIn(0.18f, 0.78f)
                }
                EffectType.FILM_GRAIN -> grain = maxOf(grain, p1)
                EffectType.CHROMATIC -> chromatic = maxOf(chromatic, p1)
                EffectType.SHARPEN -> sharpen = maxOf(sharpen, p1)
                EffectType.GLITCH_VHS -> {
                    glitch = maxOf(glitch, p1)
                    glitchScan = p2
                }
                EffectType.RADIAL_BLUR -> {
                    radialBlur = maxOf(radialBlur, p1)
                    radialFocus = p2
                }
                EffectType.PIXELATE -> pixelate = maxOf(pixelate, p1)
                EffectType.MIRROR_FLIP -> {
                    mirror = maxOf(mirror, p1)
                    mirrorMode = p2
                }
                EffectType.POSTERIZE -> posterize = maxOf(posterize, p1)
                else -> Unit
            }
        }

        glProgram.use()
        glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
        glProgram.setFloatsUniform("uTexelSize", floatArrayOf(texelW, texelH))
        glProgram.setFloatUniform("uBlur", blur)
        glProgram.setFloatUniform("uDof", dof)
        glProgram.setFloatUniform("uDofFocus", dofFocus)
        glProgram.setFloatUniform("uGlow", glow)
        glProgram.setFloatUniform("uGlowThresh", glowThresh)
        glProgram.setFloatUniform("uVignette", vignette)
        glProgram.setFloatUniform("uVignetteMid", vignetteMid)
        glProgram.setFloatUniform("uGrain", grain)
        glProgram.setFloatUniform("uChromatic", chromatic)
        glProgram.setFloatUniform("uSharpen", sharpen)
        glProgram.setFloatUniform("uGlitch", glitch)
        glProgram.setFloatUniform("uGlitchScan", glitchScan)
        glProgram.setFloatUniform("uRadialBlur", radialBlur)
        glProgram.setFloatUniform("uRadialFocus", radialFocus)
        glProgram.setFloatUniform("uPixelate", pixelate)
        glProgram.setFloatUniform("uMirror", mirror)
        glProgram.setFloatUniform("uMirrorMode", mirrorMode)
        glProgram.setFloatUniform("uPosterize", posterize)
        glProgram.setFloatUniform("uChromaMix", chromaMix)
        glProgram.setFloatsUniform("uChromaRgb", chromaRgb)
        glProgram.setFloatUniform("uChromaHue", chromaTargetHueNorm)
        glProgram.setFloatUniform("uChromaTol", chromaTol)
        glProgram.setFloatUniform("uChromaSpill", chromaSpill)
        glProgram.setFloatUniform("uTimeSec", presentationTimeUs / 1_000_000f)
        glProgram.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GlUtil.checkGlError()
    }

    override fun release() {
        super.release()
        runCatching { glProgram.delete() }
    }

    companion object {
        private const val VERTEX_SHADER = """
            #version 100
            attribute vec4 aFramePosition;
            varying vec2 vTexSamplingCoord;
            void main() {
                gl_Position = aFramePosition;
                vTexSamplingCoord = aFramePosition.xy * 0.5 + 0.5;
            }
        """

        private const val FRAGMENT_SHADER = """
            #version 100
            precision mediump float;
            uniform sampler2D uTexSampler;
            uniform vec2 uTexelSize;
            uniform float uBlur;
            uniform float uDof;
            uniform float uDofFocus;
            uniform float uGlow;
            uniform float uGlowThresh;
            uniform float uVignette;
            uniform float uVignetteMid;
            uniform float uGrain;
            uniform float uChromatic;
            uniform float uSharpen;
            uniform float uGlitch;
            uniform float uGlitchScan;
            uniform float uRadialBlur;
            uniform float uRadialFocus;
            uniform float uPixelate;
            uniform float uMirror;
            uniform float uMirrorMode;
            uniform float uPosterize;
            uniform float uChromaMix;
            uniform vec3 uChromaRgb;
            uniform float uChromaHue;
            uniform float uChromaTol;
            uniform float uChromaSpill;
            uniform float uTimeSec;
            varying vec2 vTexSamplingCoord;

            float randNoise(vec2 co) {
                return fract(sin(dot(co, vec2(12.9898, 78.233)) + uTimeSec * 41.7) * 43758.5453);
            }

            vec3 rgb2hsv(vec3 c) {
                vec4 K = vec4(0.0, -1.0 / 3.0, 2.0 / 3.0, -1.0);
                vec4 p = mix(vec4(c.bg, K.wz), vec4(c.gb, K.xy), step(c.b, c.g));
                vec4 q = mix(vec4(p.xyw, c.r), vec4(c.r, p.yzx), step(p.x, c.r));
                float d = q.x - min(q.w, q.y);
                float e = 1.0e-6;
                return vec3(abs(q.z + (q.w - q.y) / (6.0 * d + e)), d / (q.x + e), q.x);
            }

            vec3 sampleBoxBlur(vec2 uv, float radiusPx) {
                vec2 stepUv = uTexelSize * radiusPx;
                vec3 acc = texture2D(uTexSampler, uv).rgb * 0.24;
                acc += texture2D(uTexSampler, clamp(uv + vec2(stepUv.x, 0.0), 0.0, 1.0)).rgb * 0.12;
                acc += texture2D(uTexSampler, clamp(uv - vec2(stepUv.x, 0.0), 0.0, 1.0)).rgb * 0.12;
                acc += texture2D(uTexSampler, clamp(uv + vec2(0.0, stepUv.y), 0.0, 1.0)).rgb * 0.12;
                acc += texture2D(uTexSampler, clamp(uv - vec2(0.0, stepUv.y), 0.0, 1.0)).rgb * 0.12;
                acc += texture2D(uTexSampler, clamp(uv + stepUv * 1.4, 0.0, 1.0)).rgb * 0.07;
                acc += texture2D(uTexSampler, clamp(uv - stepUv * 1.4, 0.0, 1.0)).rgb * 0.07;
                acc += texture2D(uTexSampler, clamp(uv + vec2(stepUv.x, -stepUv.y) * 1.4, 0.0, 1.0)).rgb * 0.07;
                acc += texture2D(uTexSampler, clamp(uv + vec2(-stepUv.x, stepUv.y) * 1.4, 0.0, 1.0)).rgb * 0.07;
                return acc;
            }

            void main() {
                vec2 uv = vTexSamplingCoord;

                // Mirror / Flip UV coordinate symmetry
                if (uMirror > 0.005) {
                    vec2 mUv = uv;
                    if (uMirrorMode < 0.66) {
                        mUv.x = mUv.x < 0.5 ? mUv.x : 1.0 - mUv.x;
                    }
                    if (uMirrorMode >= 0.33) {
                        mUv.y = mUv.y < 0.5 ? mUv.y : 1.0 - mUv.y;
                    }
                    uv = mix(uv, mUv, clamp(0.35 + uMirror * 0.65, 0.0, 1.0));
                }

                // Pixelate UV quantization
                if (uPixelate > 0.005) {
                    float blocks = mix(120.0, 14.0, uPixelate);
                    uv = floor(uv * blocks) / blocks;
                }

                vec4 baseSample = texture2D(uTexSampler, uv);
                vec3 color = baseSample.rgb;
                float alpha = baseSample.a;

                // Glitch / VHS RGB horizontal tear + scanline modulation
                if (uGlitch > 0.005) {
                    float band = floor(uv.y * 22.0);
                    float n = randNoise(vec2(band, floor(uTimeSec * 18.0)));
                    float tear = (n > 0.7) ? ((n - 0.85) * 0.14 * uGlitch) : (sin(uv.y * 40.0 + uTimeSec * 12.0) * 0.008 * uGlitch);
                    float split = uGlitch * 0.014;
                    color.r = texture2D(uTexSampler, clamp(uv + vec2(tear + split, 0.0), 0.0, 1.0)).r;
                    color.g = texture2D(uTexSampler, clamp(uv + vec2(tear, 0.0), 0.0, 1.0)).g;
                    color.b = texture2D(uTexSampler, clamp(uv + vec2(tear - split, 0.0), 0.0, 1.0)).b;
                    float scan = 1.0 - (mod(uv.y / max(uTexelSize.y, 0.0005), 3.0) < 1.0 ? uGlitchScan * 0.28 : 0.0);
                    color *= scan;
                }

                // Chroma Key (RGB + HSV hybrid key with adaptive spill suppression)
                if (uChromaMix > 0.005) {
                    float mixAmt = smoothstep(0.0, 0.45, uChromaMix);
                    vec3 hsv = rgb2hsv(color);
                    float dRaw = abs(hsv.x - uChromaHue);
                    float hueDist = min(dRaw, 1.0 - dRaw);
                    float tolNorm = (12.0 + uChromaTol * 74.0) / 360.0;
                    float featNorm = (8.0 + uChromaTol * 22.0) / 360.0;
                    float rgbTol = 0.08 + uChromaTol * 0.42;
                    float rgbFeat = 0.04 + uChromaSpill * 0.16;
                    float distRgb = length(color - uChromaRgb) / 1.73205;
                    float rgbKey = 1.0 - smoothstep(rgbTol - rgbFeat, rgbTol + rgbFeat, distRgb);
                    float satGate = smoothstep(0.10, 0.28, hsv.y);
                    float valGate = smoothstep(0.06, 0.18, hsv.z);
                    float hueKey = (1.0 - smoothstep(tolNorm - featNorm, tolNorm + featNorm, hueDist)) * satGate * valGate;
                    float keyScore = clamp(max(rgbKey, hueKey * (1.0 - smoothstep(0.32, 0.72, distRgb) * 0.45)) * mixAmt, 0.0, 1.0);
                    alpha *= (1.0 - keyScore);
                    if (uChromaRgb.g >= uChromaRgb.r + 0.05 && uChromaRgb.g >= uChromaRgb.b + 0.05) {
                        float rb = (color.r + color.b) * 0.5;
                        if (color.g > rb) color.g -= (color.g - rb) * uChromaSpill * (0.35 + 0.65 * keyScore);
                    } else if (uChromaRgb.b >= uChromaRgb.r + 0.05 && uChromaRgb.b >= uChromaRgb.g + 0.05) {
                        float rg = (color.r + color.g) * 0.5;
                        if (color.b > rg) color.b -= (color.b - rg) * uChromaSpill * (0.35 + 0.65 * keyScore);
                    }
                }

                // Radial Zoom Blur
                if (uRadialBlur > 0.005) {
                    vec2 dCenter = uv - vec2(0.5);
                    float rDist = length(dCenter);
                    float fall = smoothstep(uRadialFocus * 0.35, uRadialFocus * 0.35 + 0.35, rDist);
                    vec3 acc = vec3(0.0);
                    for (int t = 0; t < 5; t++) {
                        float sc = 1.0 - (float(t) / 5.0) * (uRadialBlur * 0.18 * fall);
                        acc += texture2D(uTexSampler, clamp(vec2(0.5) + dCenter * sc, 0.0, 1.0)).rgb;
                    }
                    color = mix(color, acc * 0.2, fall);
                }

                // Chromatic RGB prism separation
                if (uChromatic > 0.005) {
                    vec2 dir = uv - vec2(0.5);
                    float shift = uChromatic * 0.024;
                    color.r = texture2D(uTexSampler, clamp(uv + dir * shift, 0.0, 1.0)).r;
                    color.b = texture2D(uTexSampler, clamp(uv - dir * shift, 0.0, 1.0)).b;
                }

                // Optical Blur + Cinema DOF feathered bokeh
                float distCenter = length(uv - vec2(0.5));
                float dofMask = uDof > 0.005 ? smoothstep(uDofFocus * 0.7, uDofFocus + 0.32, distCenter) * uDof : 0.0;
                float effectiveBlur = max(uBlur, dofMask);
                if (effectiveBlur > 0.005) {
                    color = mix(color, sampleBoxBlur(uv, 1.5 + effectiveBlur * 8.5), clamp(effectiveBlur, 0.0, 1.0));
                }

                // Sharpen unsharp mask
                if (uSharpen > 0.005) {
                    vec3 n = texture2D(uTexSampler, clamp(uv + vec2(0.0, uTexelSize.y), 0.0, 1.0)).rgb;
                    vec3 s = texture2D(uTexSampler, clamp(uv - vec2(0.0, uTexelSize.y), 0.0, 1.0)).rgb;
                    vec3 e = texture2D(uTexSampler, clamp(uv + vec2(uTexelSize.x, 0.0), 0.0, 1.0)).rgb;
                    vec3 w = texture2D(uTexSampler, clamp(uv - vec2(uTexelSize.x, 0.0), 0.0, 1.0)).rgb;
                    vec3 detail = color * 4.0 - (n + s + e + w);
                    color += detail * (uSharpen * 0.68);
                }

                // Warm Bloom Glow
                if (uGlow > 0.005) {
                    vec3 bloom = sampleBoxBlur(uv, 4.5 + uGlow * 7.0);
                    float luma = dot(bloom, vec3(0.299, 0.587, 0.114));
                    float mask = smoothstep(uGlowThresh - 0.12, uGlowThresh + 0.28, luma);
                    color += bloom * vec3(1.16, 1.0, 0.84) * mask * (uGlow * 1.05);
                }

                // Posterize Stylized Levels
                if (uPosterize > 0.005) {
                    float steps = clamp(14.0 - uPosterize * 11.0, 2.0, 16.0);
                    color = floor(color * steps) / steps;
                }

                // 35mm Film Grain
                if (uGrain > 0.005) {
                    float g = (randNoise(uv * 240.0) - 0.5) * (uGrain * 0.20);
                    color += vec3(g);
                }

                // Cinema Vignette
                if (uVignette > 0.005) {
                    float vig = smoothstep(uVignetteMid, uVignetteMid + 0.42, distCenter);
                    color *= 1.0 - vig * (uVignette * 0.85);
                }

                gl_FragColor = vec4(clamp(color, 0.0, 1.0), alpha);
            }
        """
    }
}
