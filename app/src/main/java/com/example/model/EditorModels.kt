package com.example.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class MediaType {
    VIDEO, IMAGE, AUDIO, TEXT, CAPTION, SHAPE
}

@Serializable
enum class TrackCategory(val prefix: String, val displayName: String) {
    VIDEO("V", "Video"),
    AUDIO("A", "Audio"),
    TEXT("T", "Text / Caption"),
    SHAPE("S", "Shapes")
}

@Serializable
enum class MediaFilter {
    ALL, VIDEO, TEXT, AUDIO
}

@Serializable
enum class ScopeMode {
    TIMELINE, WAVEFORM, PARADE, VECTORSCOPE
}

@Serializable
enum class ColorSubTab {
    LIFT_GAMMA, GAIN_OFFSET, PRIMARIES
}

@Serializable
enum class ActiveInspectorTab {
    NONE, EFFECTS, TRANSFORM, KEYFRAMES, TRANSITION, AUDIO_MIX, MASKS, SHAPE, TEXT_STYLE
}

@Serializable
enum class AudioInspectorSubTab {
    MIX, EQUALISER, PITCH, EFFECTS
}

@Serializable
enum class PreviewQualityRatio(
    val label: String,
    val scale: Float,
    val maxLongEdgePx: Int,
    val subtitle: String
) {
    RATIO_1_1("1:1", 1.0f, 1080, "Full · Crisp"),
    RATIO_1_2("1:2", 0.5f, 720, "Half · Balanced"),
    RATIO_1_4("1:4", 0.25f, 440, "Quarter · Fast"),
    RATIO_1_8("1:8", 0.125f, 260, "Eighth · Ultra Fast")
}

@Serializable
enum class MasterPlatformTarget(
    val displayName: String,
    val targetLufs: Float,
    val truePeakDb: Float,
    val subtitle: String
) {
    RAW("Original / Raw", -14.0f, -1.0f, "No loudness scaling"),
    YOUTUBE("YouTube", -14.0f, -1.0f, "-14 LUFS · -1 dBTP"),
    TIKTOK_REELS("TikTok / Reels", -14.0f, -1.0f, "-14 LUFS · Punchy"),
    SPOTIFY("Spotify / Music", -14.0f, -1.0f, "-14 LUFS · Streaming"),
    PODCAST("Podcast / Voice", -16.0f, -1.5f, "-16 LUFS · Broadcast voice"),
    BROADCAST("TV / EBU R128", -24.0f, -2.0f, "-24 LUFS · Broadcast spec"),
    CINEMA("Cinema / Club", -12.0f, -1.0f, "-12 LUFS · Loud theatrical")
}

@Serializable
data class CustomFontEntry(
    val name: String,
    val filePath: String
)

@Serializable
data class AppSettings(
    val proxyRatio: PreviewQualityRatio = PreviewQualityRatio.RATIO_1_4,
    val previewQualityRatio: PreviewQualityRatio = PreviewQualityRatio.RATIO_1_2,
    val autoSaveEnabled: Boolean = true,
    val autoSaveIntervalSec: Int = 5,
    val defaultImageDurationMs: Long = 5000L,
    val selectedTranscriptionModelId: String = "whisper_tiny_en",
    val convertMediaToEditFriendly: Boolean = false,
    val defaultExportFormat: ExportFormat = ExportFormat.MP4,
    val defaultExportCodec: VideoCodecOption = VideoCodecOption.H265,
    val defaultExportBitDepth: BitDepthOption = BitDepthOption.BIT_8,
    val defaultExportResolution: ResolutionPreset = ResolutionPreset.TIMELINE,
    val defaultExportFps: Int = 30,
    val defaultMasterPlatformTarget: MasterPlatformTarget = MasterPlatformTarget.YOUTUBE,
    val defaultNormalizeAudio: Boolean = true,
    val customProjectsTreeUri: String? = null,
    val customProjectsPathLabel: String = "App Storage (Private)",
    val customExportsTreeUri: String? = null,
    val customExportsPathLabel: String = "Movies / Cut Weaver",
    val customFontsTreeUri: String? = null,
    val customFontsPathLabel: String = "App Fonts",
    val uploadedFonts: List<CustomFontEntry> = emptyList(),
    val hasInitializedStarter: Boolean = false
)

@Serializable
enum class ExportFormat(val label: String, val extension: String) {
    MP4("MP4", "mp4"),
    MOV("MOV", "mov")
}

@Serializable
enum class VideoCodecOption(val label: String) {
    H264("H.264"),
    H265("H.265")
}

@Serializable
enum class BitDepthOption(val label: String) {
    BIT_8("8-bit"),
    BIT_10("10-bit")
}

@Serializable
enum class ResolutionPreset(val label: String, val width: Int, val height: Int, val sublabel: String) {
    TIMELINE("Timeline", 1920, 1080, "1920×1080"),
    P720("720p", 1280, 720, "1280×720"),
    P1440("1440p", 2560, 1440, "2560×1440"),
    UHD_4K("4K", 3840, 2160, "3840×2160"),
    UHD_8K("8K", 7680, 4320, "7680×4320"),
    CUSTOM("Custom", 1920, 1080, "Custom")
}

@Serializable
enum class SocialAspectPreset(
    val title: String,
    val ratioLabel: String,
    val width: Int,
    val height: Int,
    val platformHint: String
) {
    LANDSCAPE_16_9("16:9 Wide", "16:9", 1920, 1080, "YouTube · Cinema"),
    VERTICAL_9_16("9:16 Vertical", "9:16", 1080, 1920, "Reels · TikTok · Shorts"),
    SQUARE_1_1("1:1 Square", "1:1", 1080, 1080, "Instagram · Feed"),
    PORTRAIT_4_5("4:5 Portrait", "4:5", 1080, 1350, "Instagram · Social"),
    CINEMA_21_9("21:9 Cinema", "21:9", 2560, 1080, "Widescreen"),
    UHD_4K("4K 16:9", "16:9", 3840, 2160, "Ultra HD")
}

@Serializable
enum class ShapeType(val displayName: String, val supportsSides: Boolean = false, val supportsRadius: Boolean = false) {
    RECTANGLE("Rectangle", supportsRadius = true),
    ROUNDED_RECT("Rounded Box", supportsRadius = true),
    CIRCLE("Circle"),
    ELLIPSE("Oval / Pill", supportsRadius = true),
    TRIANGLE("Triangle", supportsRadius = true),
    STAR("Star", supportsSides = true),
    POLYGON("Polygon", supportsSides = true, supportsRadius = true),
    ARROW("Arrow"),
    HEART("Heart"),
    CALLOUT("Speech Bubble", supportsRadius = true),
    LINE("Divider Line")
}

@Serializable
data class ShapeKeyframe(
    val timeOffsetMs: Long,
    val cornerRadiusDp: Float = 20f,
    val sides: Int = 5,
    val innerRadiusRatio: Float = 0.45f,
    val strokeWidthDp: Float = 4f,
    val fillColorHex: Long = 0xFFFF9100,
    val strokeColorHex: Long = 0xFFFFFFFF,
    val widthFraction: Float = 0.45f,
    val heightFraction: Float = 0.32f
)

@Serializable
data class ClipShapeSpec(
    val type: ShapeType = ShapeType.ROUNDED_RECT,
    val cornerRadiusDp: Float = 24f,
    val sides: Int = 5,
    val innerRadiusRatio: Float = 0.45f,
    val strokeWidthDp: Float = 4f,
    val fillColorHex: Long = 0xFFFF9100,
    val strokeColorHex: Long = 0xFFFFFFFF,
    val fillAlpha: Float = 1f,
    val widthFraction: Float = 0.48f,
    val heightFraction: Float = 0.34f,
    val keyframes: List<ShapeKeyframe> = emptyList()
)

@Serializable
enum class MaskType(val displayName: String, val subtitle: String) {
    CIRCLE("Circle / Ellipse", "Soft radial power window"),
    RECTANGLE("Rectangle", "Rounded rectangular window"),
    POLYGON("Polygon", "Multi-vertex geometric shape"),
    BEZIER("Freehand Bezier", "Smooth spline path mask"),
    LINEAR_GRADIENT("Linear Split", "Graduated horizon fade"),
    MAGIC_AI("Magic Subject AI", "ONNX foreground person/object matte"),
    TRACKING("Motion Track", "Region tracker following frame movement"),
    LUMA("Luma Key", "Isolate shadows or highlights"),
    CHROMA("Chroma Matte", "Isolate a specific hue range")
}

@Serializable
enum class MaskCombineMode(val displayName: String) {
    ADD("Add"),
    SUBTRACT("Subtract"),
    INTERSECT("Intersect")
}

@Serializable
enum class MaskScope(val displayName: String) {
    ALPHA_CUTOUT("Cutout Frame"),
    ISOLATE_EFFECTS("Isolate FX Only")
}

@Serializable
data class MaskPoint(
    val x: Float,
    val y: Float,
    val cpInX: Float = x,
    val cpInY: Float = y,
    val cpOutX: Float = x,
    val cpOutY: Float = y
)

@Serializable
data class MaskKeyframe(
    val timeOffsetMs: Long,
    val centerX: Float = 0.5f,
    val centerY: Float = 0.5f,
    val width: Float = 0.55f,
    val height: Float = 0.55f,
    val rotationDeg: Float = 0f,
    val cornerRadius: Float = 0.12f,
    val feather: Float = 0.14f,
    val expansion: Float = 0f,
    val opacity: Float = 1f,
    val points: List<MaskPoint> = emptyList()
)

@Serializable
data class ClipMask(
    val id: String = UUID.randomUUID().toString(),
    val type: MaskType = MaskType.CIRCLE,
    val enabled: Boolean = true,
    val combineMode: MaskCombineMode = MaskCombineMode.ADD,
    val scope: MaskScope = MaskScope.ALPHA_CUTOUT,
    val inverted: Boolean = false,
    val centerX: Float = 0.5f,
    val centerY: Float = 0.5f,
    val width: Float = 0.55f,
    val height: Float = 0.55f,
    val rotationDeg: Float = 0f,
    val cornerRadius: Float = 0.12f,
    val feather: Float = 0.14f,
    val expansion: Float = 0f,
    val opacity: Float = 1f,
    val thresholdMin: Float = 0.25f,
    val thresholdMax: Float = 0.92f,
    val chromaHueDeg: Float = 120f,
    val points: List<MaskPoint> = listOf(
        MaskPoint(0.5f, 0.22f),
        MaskPoint(0.78f, 0.5f),
        MaskPoint(0.5f, 0.78f),
        MaskPoint(0.22f, 0.5f)
    ),
    val rangeStartMs: Long = 0L,
    val rangeEndMs: Long = 5000L,
    val keyframes: List<MaskKeyframe> = emptyList()
)

@Serializable
enum class CaptionStylePreset(val displayName: String, val description: String) {
    NONE("None", "Plain unstyled text with no box or outline"),
    YOUTUBE_CLASSIC("YouTube Box", "Classic readable translucent black box"),
    OUTLINE_CLEAN("Clean Outline", "Bold white letters with crisp dark stroke"),
    PILL_HIGHLIGHT("Pill Pop", "High-contrast pill backing + accent word"),
    KARAOKE_POP("Word Highlight", "YouTube word-by-word active highlight"),
    MINIMAL_BOLD("Minimal Bold", "Pure sans typography with subtle shadow"),
    LOWER_THIRD("Lower 3rd Bar", "Editorial broadcast accent bar caption")
}

@Serializable
enum class TextAlignMode(val displayName: String) {
    LEFT("Left"),
    CENTER("Center"),
    RIGHT("Right")
}

@Serializable
data class CaptionWordTiming(
    val word: String,
    val startMs: Long,
    val endMs: Long
)

@Serializable
enum class EffectType(
    val displayName: String,
    val description: String,
    val isAudioEffect: Boolean,
    val param1Label: String = "Intensity",
    val param2Label: String = "Softness",
    val param3Label: String = "Spread"
) {
    // Video / Visual FX
    DRIFT_BLUR("Gaussian Blur", "Smooth optical blur across the frame.", false, "Blur", "Feather", "Mix"),
    CINEMA_DOF("Cinema DOF", "Shallow depth-of-field bokeh falloff around subject.", false, "Aperture", "Focus Radius", "Rim Warmth"),
    GLOW("Warm Glow", "Soft highlight bloom and atmospheric halation.", false, "Bloom", "Threshold", "Warmth"),
    VIGNETTE("Cinema Vignette", "Organic edge darkening to focus attention.", false, "Amount", "Midpoint", "Feather"),
    FILM_GRAIN("Film Grain", "35mm photochemical texture and micro-contrast.", false, "Strength", "Grain Size", "Shadow"),
    CHROMATIC("Chromatic Shift", "RGB prism fringe separation along edges.", false, "Shift", "Angle", "Falloff"),
    ZOOM_DRIFT("Drift Zoom", "Dynamic optical push-in modulated by range.", false, "Zoom", "Ease", "Offset"),
    SHARPEN("Sharpen", "Crisp local unsharp micro-contrast detail.", false, "Amount", "Radius", "Threshold"),
    CHROMA_KEY("Chroma Key", "Remove green/blue/picked screen with spill suppression.", false, "Key Mix", "Tolerance", "Edge Spill"),
    GLITCH_VHS("Glitch / VHS", "RGB scanline displacement & analog tape jitter.", false, "Glitch", "Scanline", "Jitter"),
    RADIAL_BLUR("Radial Blur", "Dynamic optical zoom blur radiating from center.", false, "Amount", "Focus", "Softness"),
    PIXELATE("Pixelate", "Crisp retro mosaic block quantization.", false, "Block Size", "Grid", "Mix"),
    MIRROR_FLIP("Mirror / Flip", "Horizontal symmetry prism or mirror reflection.", false, "Mix", "Split Mode", "Flip"),
    POSTERIZE("Posterize", "Stylized color banding with bold comic ink edges.", false, "Levels", "Ink Edge", "Vibrance"),

    // Audio DSP Rack (bmc0/dsp Biquad, Dynamics, Delay, Modulation & Spatial suite)
    EQ_PARAMETRIC("Parametric EQ", "Biquad 3-band tone sculpt (Low shelf, Presence peak, Air shelf).", true, "Presence", "Bass", "Treble"),
    COMPRESSOR("Compressor", "Evens out loud and quiet: reduces peaks above threshold by ratio.", true, "Threshold", "Ratio", "Release"),
    LIMITER("Limiter", "Transparent brickwall ceiling preventing clipping distortion.", true, "Ceiling", "Drive", "Release"),
    NOISE_GATE("Noise Gate", "Cuts background hiss cleanly below the threshold floor.", true, "Threshold", "Hold", "Attack"),
    NOISE_REDUCTION("De-Noise", "Suppresses steady room hiss, hum, and fan noise.", true, "Reduction", "Sensitivity", "Tone"),
    VOICE_ISOLATION("Voice Isolation", "Separates spoken voice cleanly from ambient rumble.", true, "Isolation", "Clarity", "Floor"),
    REMOVE_SILENCE("Remove Silence", "Tightens pauses and gates low-level room tone.", true, "Threshold", "Range", "Attack"),
    DE_ESS("De-Esser", "Dynamic high-band sibilance suppressor for vocal tracks.", true, "Amount", "Frequency", "Range"),
    AUTO_DUCK("Auto-Duck", "Automatically lowers background music under dialogue.", true, "Duck dB", "Sensitivity", "Recovery"),
    AUDIO_REVERB("Reverb", "Schroeder comb/allpass stereo room ambiance & tail.", true, "Mix", "Room Size", "Damping"),
    AUDIO_ECHO("Delay / Echo", "Fractional feedback delay line with warm tone damping.", true, "Feedback", "Delay Time", "Mix"),
    CHORUS("Chorus", "LFO-modulated stereo detune delay for lush width.", true, "Depth", "Rate", "Mix"),
    FLANGER("Flanger", "Swept comb filter delay with metallic jet resonance.", true, "Depth", "Rate", "Feedback"),
    PHASER("Phaser", "4-stage cascaded biquad allpass sweep & feedback.", true, "Depth", "Rate", "Feedback"),
    SATURATION("Saturation", "Warm analog tube harmonics and soft-clip drive.", true, "Drive", "Tone", "Mix"),
    STEREO_WIDENER("Stereo Widener", "Mid/Side stereo field expansion without phase collapse.", true, "Width", "Haas", "Focus"),
    TRANSIENT_SHAPER("Transient Shaper", "Dual-envelope punch booster for drums & plucks.", true, "Attack", "Sustain", "Mix"),
    PITCH_SHIFTER("Pitch FX", "Dual-head granular pitch modulator for creative FX.", true, "Shift", "Detune", "Mix"),
    AUDIO_FADE("Fade In / Out", "Smooth volume envelope ramp at clip boundaries.", true, "Curve", "Fade In", "Fade Out")
}

@Serializable
enum class GLTransitionType(
    val shaderName: String,
    val displayName: String,
    val category: String,
    val glslCode: String
) {
    NONE("none", "Cut / None", "Basic", "// Direct cut"),
    FADE("fade", "Fade", "Dissolve", "vec4 transition(vec2 uv) { return mix(getFromColor(uv), getToColor(uv), progress); }"),
    FADE_COLOR("fadecolor", "Dip Color", "Dissolve", "vec4 transition(vec2 uv) { return mix(mix(vec4(0.0), getFromColor(uv), 1.0-smoothstep(0.0,0.5,progress)), getToColor(uv), smoothstep(0.5,1.0,progress)); }"),
    DIRECTIONAL_WIPE("directionalwipe", "Wipe", "Slide", "vec4 transition(vec2 uv) { vec2 v=normalize(direction); float m=smoothstep(-smoothness,0.0,dot(uv-0.5,v)-(progress-0.5)*1.5); return mix(getFromColor(uv),getToColor(uv),1.0-m); }"),
    DIRECTIONAL_SLIDE("directional", "Push Slide", "Slide", "vec4 transition(vec2 uv) { vec2 p=uv+progress*direction; return mix(getFromColor(fract(p)),getToColor(fract(p)),step(0.0,p.x)*step(p.x,1.0)*step(0.0,p.y)*step(p.y,1.0)); }"),
    DOORWAY("doorway", "Doorway", "3D", "vec4 transition(vec2 uv) { float split=0.5*progress; return (uv.x<0.5-split||uv.x>0.5+split)?getFromColor(uv):getToColor(uv); }"),
    CROSS_ZOOM("crosszoom", "Cross Zoom", "Zoom", "vec4 transition(vec2 uv) { float strength=0.4; return mix(getFromColor((uv-0.5)*(1.0-progress*strength)+0.5), getToColor(uv), progress); }"),
    ZOOM_CIRCLES("zoomin_circles", "Zoom Rings", "Zoom", "vec4 transition(vec2 uv) { float d=length(uv-0.5); return mix(getFromColor(uv),getToColor(uv),smoothstep(0.0,0.15,progress-d*0.7)); }"),
    CIRCLE_OPEN("circleopen", "Circle Open", "Iris", "vec4 transition(vec2 uv) { float d=distance(uv,vec2(0.5)); return mix(getFromColor(uv),getToColor(uv),smoothstep(0.0,smoothness,progress*0.75-d)); }"),
    RADIAL("radial", "Radial Sweep", "Iris", "vec4 transition(vec2 uv) { float a=atan(uv.y-0.5,uv.x-0.5); return mix(getFromColor(uv),getToColor(uv),smoothstep(0.0,smoothness,progress-(a+3.14159)/6.28318)); }"),
    WINDOW_SLICE("windowslice", "Window Slice", "Slice", "vec4 transition(vec2 uv) { float s=step(progress,fract(uv.x*10.0)); return mix(getToColor(uv),getFromColor(uv),s); }"),
    SWIRL("swirl", "Swirl", "Warp", "vec4 transition(vec2 uv) { float r=length(uv-0.5); float th=progress*6.28*(0.5-r); return mix(getFromColor(uv),getToColor(uv),progress); }"),
    RIPPLE("ripple", "Water Ripple", "Warp", "vec4 transition(vec2 uv) { vec2 dir=uv-0.5; float dist=length(dir); vec2 off=dir*(sin(dist*30.0-progress*12.0)*0.03); return mix(getFromColor(uv+off),getToColor(uv),progress); }"),
    DREAMY("dreamy", "Dreamy Bloom", "Light", "vec4 transition(vec2 uv) { return mix(getFromColor(uv+vec2(sin(progress*6.28)*0.02)), getToColor(uv), smoothstep(0.0,1.0,progress)); }"),
    LUMINANCE_MELT("luminance_melt", "Luma Melt", "Light", "vec4 transition(vec2 uv) { vec4 c=getFromColor(uv); float l=dot(c.rgb,vec3(0.299,0.587,0.114)); return mix(c,getToColor(uv),smoothstep(0.0,0.25,progress*1.25-l)); }"),
    CUBE("cube", "3D Cube", "3D", "vec4 transition(vec2 uv) { float p=progress; return uv.x < 1.0-p ? getFromColor(uv/(1.0-p)) : getToColor((uv-vec2(1.0-p,0.0))/p); }"),
    BURN("burn", "Film Burn", "Light", "vec4 transition(vec2 uv) { return mix(getFromColor(uv)+vec4(1.0,0.4,0.1,0.0)*sin(progress*3.14), getToColor(uv), progress); }"),
    GLITCH("glitchmemories", "Glitch", "Stylized", "vec4 transition(vec2 uv) { vec2 r=uv+vec2(sin(progress*40.0)*0.04,0.0); return mix(getFromColor(r),getToColor(uv),progress); }"),
    PIXELIZE("pixelize", "Pixelize", "Stylized", "vec4 transition(vec2 uv) { float s=mix(1.0,40.0,sin(progress*3.14)); return mix(getFromColor(floor(uv*s)/s),getToColor(floor(uv*s)/s),progress); }")
}

@Serializable
enum class AudioTransitionType(
    val displayName: String,
    val description: String
) {
    NONE("Cut", "Direct audio splice"),
    CROSSFADE("Linear Fade", "Smooth linear volume ramp"),
    EQUAL_POWER("Equal Power", "Sine/cosine constant-energy fade"),
    EXP_FADE("Exponential", "Musical logarithmic curve"),
    TAPE_STOP("Tape Stop", "Analog pitch & amplitude spin-down / spin-up"),
    FILTER_SWEEP("Filter Sweep", "Biquad low-pass frequency sweep"),
    ECHO_OUT("Echo Tail", "Spacious delay trail dissolve")
}

@Serializable
data class ClipTransition(
    val type: GLTransitionType = GLTransitionType.NONE,
    val audioType: AudioTransitionType = AudioTransitionType.CROSSFADE,
    val durationMs: Long = 800L,
    val smoothness: Float = 0.28f,
    val angleDeg: Float = 0f
)

@Serializable
data class EffectKeyframe(
    val timeOffsetMs: Long,
    val intensity: Float,
    val secondaryParam: Float? = null,
    val tertiaryParam: Float? = null,
    val ease: KeyframeEase = KeyframeEase.LINEAR,
    val curvePoints: List<KeyCurvePoint>? = null
)

@Serializable
data class ClipEffect(
    val id: String = UUID.randomUUID().toString(),
    val type: EffectType,
    val enabled: Boolean = true,
    val intensity: Float = 0.6f,        // param 1 (0f..1f)
    val secondaryParam: Float = 0.45f,  // param 2 (0f..1f)
    val tertiaryParam: Float = 0.35f,   // param 3 (0f..1f)
    val presetName: String = "Default",
    val rangeStartMs: Long = 0L,
    val rangeEndMs: Long = 3000L,
    val keyframes: List<EffectKeyframe> = emptyList()
)

@Serializable
data class WheelGrade(
    val hueX: Float = 0f,
    val hueY: Float = 0f,
    val luma: Float = 0f
) {
    val r: Float get() = (luma + hueX * 0.42f - hueY * 0.20f).coerceIn(-1f, 1f)
    val g: Float get() = (luma - hueX * 0.22f - hueY * 0.38f).coerceIn(-1f, 1f)
    val b: Float get() = (luma - hueX * 0.20f + hueY * 0.45f).coerceIn(-1f, 1f)
    val y: Float get() = luma
}

@Serializable
data class ColorGrade(
    val lift: WheelGrade = WheelGrade(),
    val gamma: WheelGrade = WheelGrade(),
    val gain: WheelGrade = WheelGrade(),
    val offset: WheelGrade = WheelGrade(),
    val temp: Float = 0f,
    val tint: Float = 0f,
    val contrast: Float = 1.0f,
    val pivot: Float = 0.435f,
    val midDetail: Float = 0f,
    val colorBoost: Float = 0f,
    val shadows: Float = 0f,
    val highlights: Float = 0f,
    val saturation: Float = 50f
) {
    val isNeutral: Boolean
        get() = lift == WheelGrade() &&
            gamma == WheelGrade() &&
            gain == WheelGrade() &&
            offset == WheelGrade() &&
            temp == 0f &&
            tint == 0f &&
            contrast == 1.0f &&
            pivot == 0.435f &&
            midDetail == 0f &&
            colorBoost == 0f &&
            shadows == 0f &&
            highlights == 0f &&
            saturation == 50f
}

@Serializable
data class ClipTransform(
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val scale: Float = 1.0f,
    val rotationDeg: Float = 0f,
    val opacity: Float = 1.0f
)

/**
 * How a value travels from one keyframe to the next.
 *
 * Mirrors the reference editor's ease kinds (`Motion.kt`); a full point-list curve
 * ([curvePoints]) overrides the kind. Serialized by name with a LINEAR default so projects
 * saved before easing existed load unchanged (linear was the only behaviour).
 */
@Serializable
enum class KeyframeEase(val displayName: String) {
    LINEAR("Linear"),
    SMOOTH("Smooth"),
    EASE_IN("Ease In"),
    EASE_OUT("Ease Out"),
    HOLD("Hold"),
    BOUNCE("Bounce")
}

/**
 * One point of a hand-shaped timing curve: time 0..1 (x), progress 0..1 (y).
 * Points are joined by a monotone cubic (Fritsch–Carlson), so the curve turns exactly at
 * the points and never overshoots between them by itself. Ported from the reference.
 */
@Serializable
data class KeyCurvePoint(val x: Float, val y: Float)

@Serializable
data class ClipKeyframe(
    val timeOffsetMs: Long,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val scale: Float = 1.0f,
    val rotationDeg: Float = 0f,
    val opacity: Float = 1.0f,
    /** Ease kind for the segment from this keyframe to the next. */
    val ease: KeyframeEase = KeyframeEase.LINEAR,
    /** Hand-shaped curve for the segment; when set, it wins over [ease]. */
    val curvePoints: List<KeyCurvePoint>? = null
) {
    fun toTransform(): ClipTransform = ClipTransform(
        offsetX = offsetX,
        offsetY = offsetY,
        scale = scale,
        rotationDeg = rotationDeg,
        opacity = opacity
    )
}

@Serializable
data class MediaFolder(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Serializable
data class CopiedClipEffects(
    val isAudioSource: Boolean,
    val sourceClipName: String,
    val effects: List<ClipEffect> = emptyList(),
    val colorGrade: ColorGrade? = null,
    val chromaKeyColorHex: Long? = null,
    val masks: List<ClipMask> = emptyList(),
    val eqLowDb: Float = 0f,
    val eqMidDb: Float = 0f,
    val eqHighDb: Float = 0f,
    val pitchSemitones: Float = 0f,
    val pan: Float = 0f,
    val fadeInMs: Long = 0L,
    val fadeOutMs: Long = 0L,
    val transitionIn: ClipTransition? = null,
    val transitionOut: ClipTransition? = null
)

@Serializable
data class MediaAsset(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val uriString: String,
    val type: MediaType,
    val durationMs: Long,
    val width: Int = 1920,
    val height: Int = 1080,
    val hasAudio: Boolean = false,
    val thumbnailPath: String? = null,
    val proxyPath: String? = null,
    val proxyVideoPath: String? = null,
    /** Playback tier chosen by the device profiler at import (0 native, 1 = 720p-class, 2 = 540p-class). */
    val tier: Int = 0,
    val folderId: String? = null,
    val waveformPeaks: List<Float> = emptyList(),
    val fromOtherProject: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Serializable
data class TimelineClip(
    val id: String = UUID.randomUUID().toString(),
    val assetId: String,
    val name: String,
    val uriString: String,
    val proxyUriString: String? = null,
    val type: MediaType,
    val trackId: String,
    val startTimeMs: Long,
    val trimStartMs: Long = 0L,
    val durationMs: Long,
    val sourceDurationMs: Long,
    val sourceWidth: Int = 1920,
    val sourceHeight: Int = 1080,
    val speed: Float = 1.0f,
    val volume: Float = 1.0f,
    val pan: Float = 0f,
    val muted: Boolean = false,
    val fadeInMs: Long = 0L,
    val fadeOutMs: Long = 0L,
    val eqLowDb: Float = 0f,
    val eqMidDb: Float = 0f,
    val eqHighDb: Float = 0f,
    val pitchSemitones: Float = 0f,
    val linkedGroupId: String? = null,
    val textContent: String = "",
    val textColorHex: Long = 0xFFFFFFFF,
    val textScale: Float = 1.0f,
    val textStylePreset: CaptionStylePreset = CaptionStylePreset.YOUTUBE_CLASSIC,
    val textAlign: TextAlignMode = TextAlignMode.CENTER,
    val textIsBold: Boolean = true,
    val textIsItalic: Boolean = false,
    val textBgColorHex: Long = 0xB40C0C10,
    val textOutlineColorHex: Long = 0xFF000000,
    val textHighlightColorHex: Long = 0xFFFF9100,
    val fontName: String = "System Bold",
    val fontFilePath: String? = null,
    val wordTimings: List<CaptionWordTiming> = emptyList(),
    val shapeSpec: ClipShapeSpec? = null,
    val masks: List<ClipMask> = emptyList(),
    val chromaKeyColorHex: Long = 0xFF00D64B,
    val colorGrade: ColorGrade = ColorGrade(),
    val transform: ClipTransform = ClipTransform(),
    val keyframes: List<ClipKeyframe> = emptyList(),
    val effects: List<ClipEffect> = emptyList(),
    val transitionIn: ClipTransition? = null,
    val transitionOut: ClipTransition? = null,
    val thumbnailPaths: List<String> = emptyList(),
    val waveformPeaks: List<Float> = emptyList()
) {
    val endTimeMs: Long get() = startTimeMs + durationMs

    fun trackCategory(): TrackCategory = when (type) {
        MediaType.AUDIO -> TrackCategory.AUDIO
        MediaType.TEXT, MediaType.CAPTION -> TrackCategory.TEXT
        MediaType.SHAPE -> TrackCategory.SHAPE
        MediaType.VIDEO, MediaType.IMAGE -> TrackCategory.VIDEO
    }
}

@Serializable
data class TimelineTrack(
    val id: String,
    val label: String,
    val category: TrackCategory = TrackCategory.VIDEO,
    val isAudio: Boolean = false,
    val isLocked: Boolean = false,
    val isVisible: Boolean = true,
    val isMuted: Boolean = false,
    val isSolo: Boolean = false,
    val volume: Float = 1.0f,
    val pan: Float = 0f,
    val keepWhileEmpty: Boolean = false
)

@Serializable
data class GradenProject(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Cut Weaver Studio",
    val fps: Int = 30,
    val width: Int = 1920,
    val height: Int = 1080,
    val aspectLabel: String = "16:9",
    val isHdr: Boolean = false,
    val proxyEnabled: Boolean = true,
    val masterVolume: Float = 1.0f,
    val masterPlatformTarget: MasterPlatformTarget = MasterPlatformTarget.YOUTUBE,
    val tracks: List<TimelineTrack> = emptyList(),
    val clips: List<TimelineClip> = emptyList(),
    val assets: List<MediaAsset> = emptyList(),
    val mediaFolders: List<MediaFolder> = emptyList(),
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    val totalDurationMs: Long
        get() = clips.maxOfOrNull { it.endTimeMs }?.coerceAtLeast(1000L) ?: 0L
}

@Serializable
data class ExportSettings(
    val format: ExportFormat = ExportFormat.MP4,
    val codec: VideoCodecOption = VideoCodecOption.H265,
    val bitDepth: BitDepthOption = BitDepthOption.BIT_8,
    val resolutionPreset: ResolutionPreset = ResolutionPreset.TIMELINE,
    val customWidth: Int = 1920,
    val customHeight: Int = 1080,
    val fps: Int = 30,
    val bitrateMbps: Int = 11,
    val masterPlatformTarget: MasterPlatformTarget = MasterPlatformTarget.YOUTUBE,
    val normalizeAudio: Boolean = true
) {
    val effectiveWidth: Int
        get() = if (resolutionPreset == ResolutionPreset.CUSTOM) customWidth.coerceIn(320, 7680) else resolutionPreset.width
    val effectiveHeight: Int
        get() = if (resolutionPreset == ResolutionPreset.CUSTOM) customHeight.coerceIn(240, 4320) else resolutionPreset.height
}

@Serializable
data class CutSilenceSettings(
    val thresholdDb: Float = -34f,
    val minSilenceMs: Long = 450L,
    val paddingMs: Long = 90L,
    val rippleClose: Boolean = true
)

sealed interface ExportStatus {
    data object Idle : ExportStatus
    data class Rendering(
        val progressPercent: Int,
        val stageLabel: String,
        /** Estimated milliseconds remaining, or null while unknown (first seconds). */
        val estimatedRemainingMs: Long? = null
    ) : ExportStatus
    data class Completed(val outputPath: String, val fileSizeBytes: Long, val durationMs: Long) : ExportStatus
    data class Failed(val message: String) : ExportStatus
}
