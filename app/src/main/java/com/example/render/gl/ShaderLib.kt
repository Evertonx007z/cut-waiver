package com.example.render.gl

import com.example.model.GLTransitionType

/**
 * Every GLSL program the app can run.
 *
 * Preview ([com.example.render.preview.GradedVideoView]) and export
 * ([com.example.render.export.Compositor]) compile from these same strings, so a grade or an
 * effect cannot look different in the two paths. The paused composite
 * ([com.example.engine.GpuPreviewCompositor]) uses them too, which is why they are `const` and
 * dependency-free.
 *
 * Shader sources are OpenGL ES 2.0 (`#version` omitted) because `minSdk` is 24 and the OES path
 * needs `GL_OES_EGL_image_external`; ES 3.0 features would exclude devices we still support.
 */
object ShaderLib {

    const val QUAD_VERTEX: String = """
        attribute vec2 aPos;
        attribute vec2 aUv;
        varying vec2 vUv;
        void main() {
            vUv = aUv;
            gl_Position = vec4(aPos, 0.0, 1.0);
        }
    """

    /** Vertex stage for sampling an external OES texture (decoder output). */
    const val OES_VERTEX: String = """
        attribute vec2 aPos;
        attribute vec2 aUv;
        varying vec2 vUv;
        uniform mat4 uTexMatrix;
        void main() {
            vUv = (uTexMatrix * vec4(aUv, 0.0, 1.0)).xy;
            gl_Position = vec4(aPos, 0.0, 1.0);
        }
    """

    const val SIMPLE_BLIT_FRAGMENT: String = """
        precision mediump float;
        varying vec2 vUv;
        uniform sampler2D uTex;
        void main() {
            gl_FragColor = texture2D(uTex, vUv);
        }
    """

    /** Blit an OES decoder frame to a 2D target, applying alpha and a straight crop window. */
    const val OES_BLIT_FRAGMENT: String = """
        #extension GL_OES_EGL_image_external : require
        precision mediump float;
        varying vec2 vUv;
        uniform samplerExternalOES uTex;
        void main() {
            gl_FragColor = texture2D(uTex, vUv);
        }
    """

    /** Draws a texture with a global alpha, premultiplying so one blend mode works for every layer. */
    const val DRAW_FRAGMENT: String = """
        precision mediump float;
        varying vec2 vUv;
        uniform sampler2D uTex;
        uniform float uAlpha;
        void main() {
            vec4 c = texture2D(uTex, vUv);
            float a = c.a * uAlpha;
            gl_FragColor = vec4(c.rgb * a, a);
        }
    """

    /** OES variant of [DRAW_FRAGMENT]. */
    const val OES_DRAW_FRAGMENT: String = """
        #extension GL_OES_EGL_image_external : require
        precision mediump float;
        varying vec2 vUv;
        uniform samplerExternalOES uTex;
        uniform float uAlpha;
        void main() {
            vec4 c = texture2D(uTex, vUv);
            float a = c.a * uAlpha;
            gl_FragColor = vec4(c.rgb * a, a);
        }
    """

    const val ALPHA_CUTOUT_FRAGMENT: String = """
        precision mediump float;
        varying vec2 vUv;
        uniform sampler2D uTex;
        uniform sampler2D uMatteTex;
        void main() {
            vec4 c = texture2D(uTex, vUv);
            float m = texture2D(uMatteTex, vUv).a;
            gl_FragColor = vec4(c.rgb * m, c.a * m);
        }
    """

    const val ISOLATE_MASK_FRAGMENT: String = """
        precision mediump float;
        varying vec2 vUv;
        uniform sampler2D uOrigTex;
        uniform sampler2D uFxTex;
        uniform sampler2D uMatteTex;
        void main() {
            vec4 o = texture2D(uOrigTex, vUv);
            vec4 f = texture2D(uFxTex, vUv);
            float m = texture2D(uMatteTex, vUv).a;
            gl_FragColor = mix(o, f, m);
        }
    """

    const val COLOR_GRADE_FRAGMENT: String = """
        precision mediump float;
        varying vec2 vUv;
        uniform sampler2D uTex;
        uniform vec3 uLift;
        uniform vec3 uGamma;
        uniform vec3 uGain;
        uniform vec3 uOffset;
        uniform float uContrast;
        uniform float uPivot;
        uniform float uSat;
        uniform float uTemp;
        uniform float uTint;
        uniform float uShadows;
        uniform float uHighlights;
        uniform float uColorBoost;

        void main() {
            vec4 src = texture2D(uTex, vUv);
            vec3 c = src.rgb;

            // Lift / Gain / Offset / Gamma
            vec3 gainV = max(vec3(0.05), 1.0 + uGain);
            c = c * gainV + uLift * (1.0 - c) + uOffset;
            vec3 gammaExp = clamp(1.0 - uGamma * 0.65, 0.25, 2.5);
            c = pow(clamp(c, 0.0, 1.0), gammaExp);

            // Temp & Tint
            c.r += uTemp * 0.14 - uTint * 0.06;
            c.g += uTint * 0.12;
            c.b -= uTemp * 0.14 + uTint * 0.06;

            // Contrast around pivot
            c = (c - uPivot) * uContrast + uPivot;

            // Shadows & Highlights recovery
            float lum = dot(c, vec3(0.2126, 0.7152, 0.0722));
            float shadW = clamp(1.0 - lum * 2.0, 0.0, 1.0);
            float hiW = clamp((lum - 0.5) * 2.0, 0.0, 1.0);
            c += (uShadows * shadW + uHighlights * hiW) * 0.35;

            // Saturation + Vibrance ColorBoost
            lum = dot(c, vec3(0.2126, 0.7152, 0.0722));
            float satAmt = uSat + uColorBoost * (1.0 - abs(max(max(c.r, c.g), c.b) - min(min(c.r, c.g), c.b)));
            c = mix(vec3(lum), clamp(c, 0.0, 1.0), clamp(satAmt, 0.0, 2.5));

            gl_FragColor = vec4(clamp(c, 0.0, 1.0), src.a);
        }
    """

    const val VISUAL_FX_FRAGMENT: String = """
        precision mediump float;
        varying vec2 vUv;
        uniform sampler2D uTex;
        uniform int uFxType;
        uniform vec3 uParams;
        uniform vec3 uKeyColor;
        uniform vec2 uTexel;
        uniform float uTimeSec;

        float rand2(vec2 co) {
            return fract(sin(dot(co.xy, vec2(12.9898, 78.233)) + uTimeSec * 19.3) * 43758.5453);
        }

        void main() {
            vec4 base = texture2D(uTex, vUv);
            float p1 = uParams.x;
            float p2 = uParams.y;
            float p3 = uParams.z;

            if (uFxType == 1) {
                // CHROMA_KEY with tolerance & edge spill suppression
                float tol = mix(0.06, 0.62, p2);
                float soft = mix(0.04, 0.25, p1);
                float dist = distance(base.rgb, uKeyColor);
                float alpha = smoothstep(tol, tol + soft, dist);
                vec3 rgb = base.rgb;
                if (p3 > 0.01) {
                    float keyDom = max(uKeyColor.g - max(uKeyColor.r, uKeyColor.b), 0.0);
                    if (keyDom > 0.05) {
                        float maxRB = max(rgb.r, rgb.b);
                        rgb.g = mix(rgb.g, min(rgb.g, maxRB), p3 * 0.85);
                    } else {
                        float avg = (rgb.r + rgb.g + rgb.b) * 0.3333;
                        rgb = mix(rgb, mix(rgb, vec3(avg), 0.45), p3 * (1.0 - alpha));
                    }
                }
                float finalA = base.a * mix(1.0, alpha, clamp(p1 * 1.15, 0.0, 1.0));
                gl_FragColor = vec4(rgb * finalA, finalA);
                return;
            }

            if (uFxType == 2 || uFxType == 3) {
                // DRIFT_BLUR (2) or CINEMA_DOF (3)
                float rad = p1 * mix(2.0, 12.0, p2);
                vec2 stepOff = uTexel * rad;
                vec4 sum = base * 0.227;
                sum += texture2D(uTex, vUv + stepOff * 1.38) * 0.194;
                sum += texture2D(uTex, vUv - stepOff * 1.38) * 0.194;
                sum += texture2D(uTex, vUv + vec2(stepOff.x, -stepOff.y) * 2.3) * 0.121;
                sum += texture2D(uTex, vUv - vec2(stepOff.x, -stepOff.y) * 2.3) * 0.121;
                sum += texture2D(uTex, vUv + vec2(0.0, stepOff.y * 3.1)) * 0.071;
                sum += texture2D(uTex, vUv - vec2(0.0, stepOff.y * 3.1)) * 0.071;
                if (uFxType == 3) {
                    float d = length(vUv - 0.5);
                    float focusR = mix(0.16, 0.44, p2);
                    float mask = smoothstep(focusR * 0.7, focusR * 1.25, d);
                    gl_FragColor = mix(base, sum, mask * p1);
                } else {
                    gl_FragColor = mix(base, sum, p3 * 0.4 + 0.6);
                }
                return;
            }

            if (uFxType == 4) {
                // GLOW
                vec2 off = uTexel * mix(4.0, 16.0, p1);
                vec4 b = (texture2D(uTex, vUv + vec2(off.x, 0.0)) +
                          texture2D(uTex, vUv - vec2(off.x, 0.0)) +
                          texture2D(uTex, vUv + vec2(0.0, off.y)) +
                          texture2D(uTex, vUv - vec2(0.0, off.y))) * 0.25;
                float lum = dot(b.rgb, vec3(0.299, 0.587, 0.114));
                float thresh = mix(0.25, 0.85, p2);
                float bloom = smoothstep(thresh, 1.0, lum) * p1 * 1.35;
                vec3 warm = mix(vec3(1.0), vec3(1.08, 0.96, 0.82), p3);
                gl_FragColor = vec4(clamp(base.rgb + b.rgb * warm * bloom, 0.0, 1.0), base.a);
                return;
            }

            if (uFxType == 5) {
                // VIGNETTE
                float d = length(vUv - 0.5) * 1.414;
                float mid = mix(0.25, 0.85, p2);
                float fth = mix(0.12, 0.65, p3);
                float vig = 1.0 - smoothstep(mid, mid + fth, d) * p1 * 0.92;
                gl_FragColor = vec4(base.rgb * vig, base.a);
                return;
            }

            if (uFxType == 6) {
                // FILM_GRAIN
                vec2 cell = floor(vUv / max(uTexel * (1.0 + p2 * 3.0), vec2(0.0005)));
                float n = (rand2(cell) - 0.5) * p1 * 0.28;
                float lum = dot(base.rgb, vec3(0.299, 0.587, 0.114));
                float w = mix(1.0, 1.0 - lum * 0.7, p3);
                gl_FragColor = vec4(clamp(base.rgb + vec3(n * w), 0.0, 1.0), base.a);
                return;
            }

            if (uFxType == 7) {
                // CHROMATIC
                float ang = p2 * 6.28318;
                float d = length(vUv - 0.5);
                float edge = mix(1.0, d * 2.0, p3);
                vec2 shift = vec2(cos(ang), sin(ang)) * uTexel * (p1 * 24.0 * edge);
                float r = texture2D(uTex, clamp(vUv + shift, 0.0, 1.0)).r;
                float b = texture2D(uTex, clamp(vUv - shift, 0.0, 1.0)).b;
                gl_FragColor = vec4(r, base.g, b, base.a);
                return;
            }

            if (uFxType == 8) {
                // SHARPEN
                vec2 off = uTexel * (1.0 + p2 * 1.8);
                vec3 nb = (texture2D(uTex, vUv + vec2(off.x, 0.0)).rgb +
                           texture2D(uTex, vUv - vec2(off.x, 0.0)).rgb +
                           texture2D(uTex, vUv + vec2(0.0, off.y)).rgb +
                           texture2D(uTex, vUv - vec2(0.0, off.y)).rgb) * 0.25;
                vec3 diff = base.rgb - nb;
                gl_FragColor = vec4(clamp(base.rgb + diff * (p1 * 2.4), 0.0, 1.0), base.a);
                return;
            }

            if (uFxType == 9) {
                // GLITCH_VHS
                float band = floor(vUv.y * mix(16.0, 64.0, p2));
                float n = rand2(vec2(band, floor(uTimeSec * 14.0))) - 0.5;
                float tear = step(1.0 - p1 * 0.65, abs(n) * 2.0) * n * 0.08 * p1;
                vec2 guv = vec2(clamp(vUv.x + tear, 0.0, 1.0), vUv.y);
                float split = uTexel.x * (p1 * 18.0 + abs(tear) * 140.0);
                float r = texture2D(uTex, clamp(guv + vec2(split, 0.0), 0.0, 1.0)).r;
                float g = texture2D(uTex, guv).g;
                float b = texture2D(uTex, clamp(guv - vec2(split, 0.0), 0.0, 1.0)).b;
                float scan = 1.0 - sin(vUv.y * 280.0) * 0.08 * p2;
                gl_FragColor = vec4(vec3(r, g, b) * scan, base.a);
                return;
            }

            if (uFxType == 10) {
                // RADIAL_BLUR
                vec2 dir = vUv - 0.5;
                float strength = p1 * 0.14 * smoothstep(p2 * 0.35, 0.8, length(dir));
                vec4 acc = vec4(0.0);
                for (int i = 0; i < 6; i++) {
                    float f = float(i) / 5.0;
                    acc += texture2D(uTex, clamp(vUv - dir * strength * f, 0.0, 1.0));
                }
                gl_FragColor = acc / 6.0;
                return;
            }

            if (uFxType == 11) {
                // PIXELATE
                float blocks = mix(140.0, 14.0, p1);
                vec2 grid = floor(vUv * blocks) / blocks;
                vec4 pix = texture2D(uTex, clamp(grid, 0.0, 1.0));
                gl_FragColor = mix(base, pix, clamp(p3 + 0.35, 0.0, 1.0));
                return;
            }

            if (uFxType == 12) {
                // MIRROR_FLIP
                vec2 mUv = vUv;
                if (p2 < 0.5) {
                    mUv.x = vUv.x < 0.5 ? vUv.x : (1.0 - vUv.x);
                } else {
                    mUv.x = 1.0 - vUv.x;
                }
                if (p3 > 0.5) mUv.y = 1.0 - mUv.y;
                gl_FragColor = mix(base, texture2D(uTex, mUv), p1);
                return;
            }

            if (uFxType == 13) {
                // POSTERIZE
                float levels = mix(16.0, 3.0, p1);
                vec3 post = floor(base.rgb * levels + 0.5) / levels;
                gl_FragColor = vec4(clamp(post, 0.0, 1.0), base.a);
                return;
            }

            gl_FragColor = base;
        }
    """

    /**
     * Wraps one [GLTransitionType.glslCode] snippet into a complete fragment program.
     *
     * The snippet is the model's single source of truth for transitions; the paused composite,
     * the export compositor and the preview all compile this same wrapper, so a "Fade" means the
     * same thing everywhere.
     */
    fun transitionFragment(type: GLTransitionType): String = """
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

    /** Ensures [transitionFragment] is only ever fed a real transition. */
    fun requiresShaderTransition(type: GLTransitionType): Boolean = type != GLTransitionType.NONE
}
