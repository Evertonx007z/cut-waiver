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
    PIXELIZE("pixelize", "Pixelize", "Stylized", "vec4 transition(vec2 uv) { float s=mix(1.0,40.0,sin(progress*3.14)); return mix(getFromColor(floor(uv*s)/s),getToColor(floor(uv*s)/s),progress); }"),

    // ---- Ported from gl-transitions.com (MIT, see docs/superpowers/specs/2026-12-12-transition-plan.md).
    // Parameters are baked to the upstream defaults; smoothness/direction stay live uniforms.
    CROSSHATCH("crosshatch", "Crosshatch", "Dissolve", """
// License: MIT
// Author: pthrasher
// Description: The incoming image appears through a crosshatch of lines spreading from the center
// Tags: pattern, lines, noise
// adapted by gre from https://gist.github.com/pthrasher/04fd9a7de4012cbb03f6

// @param Point the lines spread from
const vec2 center = vec2(0.5, 0.5);
const float threshold = 3.0;
const float fadeEdge = 0.1;

float rand(vec2 co) {
  return fract(sin(dot(co.xy ,vec2(12.9898,78.233))) * 43758.5453);
}
vec4 transition(vec2 p) {
  float dist = distance(center, p) / threshold;
  float r = progress - min(rand(vec2(p.y, 0.0)), rand(vec2(0.0, p.x)));
  return mix(getFromColor(p), getToColor(p), mix(0.0, mix(step(dist, r), 1.0, smoothstep(1.0-fadeEdge, 1.0, progress)), smoothstep(0.0, fadeEdge, progress)));    
}
    """),
    COLOR_DISTANCE("colordistance", "Color Distance", "Dissolve", """
// License: MIT
// Author: P-Seebauer
// Description: Pixels switch to the incoming image in order of how close their colors are
// Tags: blend, color
// ported by gre from https://gist.github.com/P-Seebauer/2a5fa2f77c883dd661f9

const float power = 5.0;

vec4 transition(vec2 p) {
  vec4 fTex = getFromColor(p);
  vec4 tTex = getToColor(p);
  float m = step(distance(fTex, tTex), progress);
  return mix(
    mix(fTex, tTex, m),
    tTex,
    pow(progress, power)
  );
}
    """),
    FADE_GRAYSCALE("fadegrayscale", "Fade Grayscale", "Dissolve", """
// Author: gre
// License: MIT
// Description: A crossfade through grayscale
// Tags: fade, grayscale, color

// @range(0, 1) How long the grayscale phase lasts
const float intensity = 0.3;
 
vec3 grayscale (vec3 color) {
  return vec3(0.2126*color.r + 0.7152*color.g + 0.0722*color.b);
}
 
vec4 transition (vec2 uv) {
  vec4 fc = getFromColor(uv);
  vec4 tc = getToColor(uv);
  return mix(
    mix(vec4(grayscale(fc.rgb), fc.a), fc, smoothstep(1.0-intensity, 0.0, progress)),
    mix(vec4(grayscale(tc.rgb), tc.a), tc, smoothstep(    intensity, 1.0, progress)),
    progress);
}
    """),
    FLASH_FADE("flashfade", "Flash Fade", "Dissolve", """
// Author: gre
// License: MIT
// Description: A crossfade that brightens toward a color in the middle
// Tags: fade, color, flash
// @color Color the images brighten toward
uniform vec3 color /* = vec3(0.9, 0.4, 0.2) */;
vec4 transition (vec2 uv) {
  return mix(
    getFromColor(uv) + vec4(progress*color, 0.0),
    getToColor(uv) + vec4((1.0-progress)*color, 0.0),
    progress
  );
}
    """),
    OVEREXPOSURE("overexposure", "Overexposure", "Dissolve", """
// Author: Ben Zhang
// License: MIT
// Description: A crossfade through a washed-out, overexposed white
// Tags: flash, light, fade

// @param Amount of overexposure
const float strength = 0.6;
const float PI = 3.141592653589793;

vec4 transition (vec2 uv) {
  vec4 from = getFromColor(uv);
  vec4 to = getToColor(uv);

  float from_m = 1.0 - progress + sin(PI * progress) * strength;
  float to_m = progress + sin(PI * progress) * strength;
  
  return vec4(
    from.r * from.a * from_m + to.r * to.a * to_m,
    from.g * from.a * from_m + to.g * to.a * to_m,
    from.b * from.a * from_m + to.b * to.a * to_m,
    mix(from.a, to.a, progress)
  );
}
    """),
    PARALLAX_PUSH("parallaxpush", "Parallax Push", "Slide", """
// Author: gre
// License: MIT
// Description: The camera tracks sideways past a dark, out-of-focus pillar standing close to the lens: the pillar rushes across the frame while the images far behind it drift slowly the same way with a slight push in, and the cut to the incoming image happens hidden behind it
// Tags: push, parallax, depth, camera, wipe, directional

// @param Direction in which everything moves, snapped to its main axis (left, right, up or down)
// @range(0, 0.25) How far each image drifts behind the pillar, as a part of the frame
const float parallax = 0.1;
// @range(0.1, 1) Width of the pillar, as a part of the shorter side of the frame
const float width = 0.45;
// @range(0, 1) How out of focus the pillar is, and how much it blurs as it rushes past
const float blur = 0.5;
// @color Color of the pillar, lit from the side it moves toward
const vec4 pillar = vec4(0.2, 0.17, 0.15, 1.0);

// mirror the coordinates back into the frame
vec2 mirror(vec2 v) {
  return 1.0 - abs(1.0 - mod(v, 2.0));
}

vec4 transition(vec2 uv) {
  // the main axis of the direction, to the left when there is none
  vec2 d = abs(direction.x) >= abs(direction.y)
    ? vec2(direction.x > 0.0 ? 1.0 : -1.0, 0.0)
    : vec2(0.0, direction.y > 0.0 ? 1.0 : -1.0);
  // u: position along the motion in frame heights, from 0 on the side everything comes from to len
  float len = d.x != 0.0 ? ratio : 1.0;
  float u = (dot(uv - 0.5, d) + 0.5) * len;
  // v: across the motion, 0 to 1
  float v = d.x != 0.0 ? uv.y : uv.x;

  float p = progress;
  // the camera's travel: eased in and out, with a little linear motion so it never stands still
  float e = 0.7 * p * p * (3.0 - 2.0 * p) + 0.3 * p;
  float speed = 0.7 * 6.0 * p * (1.0 - p) + 0.3;

  // the images, far away, drift slowly: the outgoing one leaves the way it moves, the incoming one
  // comes from the opposite side, so each is exactly in place at its end of the transition. Each
  // is scaled up just enough that its drift never reaches past its edges
  float drift = clamp(parallax, 0.0, 0.25);
  float da = drift * e;
  float db = drift * (1.0 - e);
  vec4 a = getFromColor(mirror(0.5 + (uv - 0.5) * (1.0 - 2.0 * da) - d * da));
  vec4 b = getToColor(mirror(0.5 + (uv - 0.5) * (1.0 - 2.0 * db) + d * db));

  // the pillar, close to the lens, crosses the whole frame. Its edges are soft: out of focus, and
  // smeared by its own speed on screen, but it starts and ends fully out of frame
  float w = clamp(width, 0.1, 1.0) * min(ratio, 1.0);
  float bl = clamp(blur, 0.0, 1.0);
  float defocus = w * (0.02 + 0.08 * bl);
  // the motion blur follows the pillar's speed on screen, about len + w frame heights per progress
  float smear = 0.035 * bl * (len + w);
  float soft = min(defocus + smear * speed, 0.8 * w);
  // at both ends (where the speed is 0.3) the pillar's blurred edge just touches the frame's edge
  float reach = 0.5 * w + 0.5 * min(defocus + smear * 0.3, 0.8 * w) + 0.001;
  float c = -reach + (len + 2.0 * reach) * e;
  // x: across the pillar, -1 on its leading edge to 1 on its trailing edge
  float x = (c - u) / (0.5 * w);
  float edge = soft / w;
  float cover = 1.0 - smoothstep(1.0 - edge, 1.0 + edge, abs(x));
  if (cover <= 0.0) return u < c ? b : a;

  // the cut happens behind the pillar's opaque core, as a dissolve across it, so a see-through
  // pillar never shows a hard seam
  vec4 bg = mix(a, b, smoothstep(-0.8, 0.8, x));

  // the pillar's shading: a rounded post, lit from the side it moves toward, darker toward one end,
  // with a faint rim where the light of the images behind it wraps around its edges
  float xs = clamp(x, -1.0, 1.0);
  float n = sqrt(max(1.0 - xs * xs, 0.0));
  float lambert = max(0.5 * n - 0.85 * xs, 0.0);
  float spec = pow(max(0.6 * n - 0.8 * xs, 0.0), 12.0);
  float rim = smoothstep(0.6, 1.0, abs(xs)) * (1.0 - cover);
  vec4 side = xs < 0.0 ? a : b;
  vec3 lit = pillar.rgb * (0.35 + 1.1 * lambert) * (0.6 + 0.5 * v) + 0.12 * spec;
  lit += 0.25 * rim * side.rgb * side.a;

  // the pillar over the images, premultiplied
  float pa = pillar.a * cover;
  vec4 col = vec4(lit * pa + bg.rgb * bg.a * (1.0 - pa), pa + bg.a * (1.0 - pa));
  return col.a > 0.0 ? vec4(col.rgb / col.a, col.a) : vec4(0.0);
}
    """),
    SLIDE_AWAY("slideawayright", "Slide Away", "Slide", """
// Author: lizhongjian
// License: MIT
// Description: The outgoing image slides to the right, uncovering a crossfade to the incoming one
// Tags: slide, horizontal, blend

vec4 transition (vec2 uv) {
  vec2 newUV = uv;
  newUV.x -= progress;
  if(uv.x >= progress)
  {
    return getFromColor(newUV);
  }

  
  return mix(
    getFromColor(uv),
    getToColor(uv),
    progress
  );
}
    """),
    STRETCH_SLIDE("stretchslide", "Stretch Slide", "Slide", """
// Author: gre
// License: MIT
// Description: The outgoing image stretches out long as it shoots away to one side, pulling in the incoming one squashed behind it, which overshoots and springs back to its shape
// Tags: slide, stretch, squash, elastic, bounce, directional

// @param Direction in which the images slide
// @range(0, 1) How long the outgoing image stretches and how much the squashed incoming one bulges
const float stretch = 0.6;
// @range(0, 1) How far the incoming image overshoots before it springs back to its shape
const float bounce = 0.6;

const float PI = 3.14159265;

vec2 mirror(vec2 v) {
  return 1.0 - abs(1.0 - mod(v, 2.0));
}

vec4 transition(vec2 uv) {
  float dl = length(direction);
  vec2 d = dl > 1e-6 ? direction / dl : vec2(-1.0, 0.0);
  vec2 n = vec2(-d.y, d.x);
  // s: position along the slide across the frame, from 0 (trailing side) to 1 (leading side)
  float ext = abs(d.x) + abs(d.y);
  vec2 q = uv - 0.5;
  float s = 0.5 + dot(q, d) / ext;
  float t = progress;

  // the slide accelerates into the landing (a smoothstep when there is no bounce)
  float land = mix(1.0, 0.5, bounce);
  float m = 3.0 * bounce; // speed at the landing, relative to a linear slide
  float x = clamp(t / land, 0.0, 1.0);
  float e = x * x * (3.0 - 2.0 * x) + m * x * x * (x - 1.0);
  // then a damped spring, starting at the landing speed, that comes to rest exactly at the end
  float w = 2.5 * PI;
  float u = clamp((t - land) / max(1.0 - land, 1e-4), 0.0, 1.0);
  float osc = m * (1.0 - land) / (land * w) * exp(-u) * sin(w * u) * (1.0 - u) * (1.0 - u);
  // past the landing the frame stays covered: the spring stretches the incoming image
  // along the slide, and squashes it back into a sideways bulge
  float len = e + max(osc, 0.0);
  float bulge = 1.0 - e + 3.0 * max(-osc, 0.0);

  float g = 1.0 + 0.6 * stretch * bulge;
  vec2 pt = q + d * (s / max(len, 1e-4) - s) * ext;
  pt -= n * dot(pt, n) * (1.0 - 1.0 / g);
  vec4 b = getToColor(mirror(pt + 0.5));

  float l = 1.0 + 4.0 * stretch * e;
  float k = clamp(1.6 * stretch * e, 0.0, 0.8);
  float y = max(s - e, 0.0) / l;
  // invert y = (1 + k) v - k v^2
  float v = 2.0 * y / ((1.0 + k) + sqrt((1.0 + k) * (1.0 + k) - 4.0 * k * y));
  vec4 a = getFromColor(mirror(q + d * (v - s) * ext + 0.5));

  return (s < len || t >= land) ? b : a;
}
    """),
    SPLIT_SLIDE_IN("splitslideinhorizontal", "Split Slide In", "Slide", """
// Author: OllyOllyOlly
// License: MIT
// Description: The incoming image slides in as two halves moving horizontally in opposite directions
// Tags: slide, split, horizontal

// @param Swap the directions of the halves
const bool reverse = false;

const vec2 boundMin = vec2(0.0, 0.0);
const vec2 boundMax = vec2(1.0, 1.0);

bool inBounds (vec2 p) {
  return all(lessThan(boundMin, p)) && all(lessThan(p, boundMax));
}

vec4 transition (vec2 uv) {
  float modifier = reverse ? -1.0 : 1.0;
  vec2 toP = (uv.y > 0.5) ?
    vec2((uv.x - (progress * modifier)) + modifier, uv.y) :
    vec2((uv.x + (progress * modifier)) - modifier, uv.y);

  vec2 fromP = uv;

  return inBounds(toP) ? getToColor(toP) : getFromColor(fromP);
}
    """),
    CLOCK_WIPE("clockwipe", "Clock Wipe", "Wipe", """
// Author: Fernando Kuteken
// License: MIT
// Description: A wipe that sweeps around the center from a starting angle
// Tags: wipe, radial, clock

#define PI 3.141592653589

// @range(0, 360) Angle where the wipe starts, in degrees
const float startingAngle = 90.0;

vec4 transition (vec2 uv) {
  
  float offset = startingAngle * PI / 180.0;
  float angle = atan(uv.y - 0.5, uv.x - 0.5) + offset;
  float normalizedAngle = (angle + PI) / (2.0 * PI);
  
  normalizedAngle = normalizedAngle - floor(normalizedAngle);

  return mix(
    getFromColor(uv),
    getToColor(uv),
    step(normalizedAngle, progress)
    );
}
    """),
    ARROW_WIPE("arrowwipe", "Arrow Wipe", "Wipe", """
// Author: gre
// License: MIT
// Description: A notched arrowhead window onto the incoming image flies in from the edge behind it (or appears at the center), then swells until it fills the frame
// Tags: shape, wipe, arrow, chevron, directional

// @param Direction the arrow points and flies toward
// @range(0, 0.9) Depth of the notch at the back of the arrowhead (0 for a plain triangle)
const float notch = 0.4;
// @range(20, 160) Opening angle of the arrowhead's tip, in degrees
const float width = 80.0;
// @range(1, 3, 1) Number of nested chevrons flying in a row
const int count = 1;
// @param Grow the arrow from the center of the frame instead of flying it in
const bool origin = false;
// @range(0, 0.1) Softness of the arrow's edges

// Signed distance (in frame heights) to an arrowhead whose tip is at x = tip and whose notch
// reaches back to x = back, in the arrow's frame (x along the direction, y = |across|)
float arrow(vec2 q, float tip, float back, vec2 tipN, vec2 notchN) {
  float front = dot(vec2(q.x - tip, q.y), tipN);
  float rear = dot(vec2(back - q.x, -q.y), notchN);
  return max(front, rear);
}

vec4 transition(vec2 uv) {
  vec2 dir = length(direction) > 0.0 ? normalize(direction) : vec2(1.0, 0.0);
  vec2 across = vec2(-dir.y, dir.x);
  vec2 p = (uv - 0.5) * vec2(ratio, 1.0);
  vec2 q = vec2(dot(p, dir), abs(dot(p, across)));

  float s = max(smoothness, 0.001);
  float n = clamp(notch, 0.0, 0.9);
  float h = radians(0.5 * clamp(width, 20.0, 160.0));
  float cot = cos(h) / sin(h);
  vec2 tipN = vec2(sin(h), cos(h));
  float notchLen = length(vec2(1.0, n * cot));
  vec2 notchN = vec2(1.0, n * cot) / notchLen;
  // how far the tip must pass a point for the soft edge to clear it
  float tipPad = s / sin(h);

  vec2 c1 = vec2(0.5 * ratio, 0.5);
  vec2 c2 = vec2(0.5 * ratio, -0.5);
  vec2 k1 = vec2(abs(dot(c1, dir)), abs(dot(c1, across)));
  vec2 k2 = vec2(abs(dot(c2, dir)), abs(dot(c2, across)));
  float e = max(k1.x, k2.x);
  float r = 0.5 / max(abs(dir.x) / ratio, abs(dir.y));
  // To cover the frame, the tip must be ahead of every corner, and the notch behind every
  // corner and behind the back edge's middle (with room for the soft edge)
  float tipMin = max(k1.x + k1.y * cot, k2.x + k2.y * cot) + tipPad;
  float notchMax = min(min(n * cot * k1.y - k1.x, n * cot * k2.y - k2.x), -r) - s * notchLen;

  // The arrow (length 1 from tip to barbs) turns around the middle of its axis: its tip is
  // half its body ahead of that point, its notch half its body behind
  float body = 0.5 * (1.0 - n);
  // The scale at which the arrow centered on the frame covers it
  float cover = max(tipMin, -notchMax) / body;

  float t = progress;
  float o; // middle of the arrow
  float l; // size of the arrow
  if (origin) {
    o = 0.0;
    l = cover * t * (0.4 + 0.6 * t);
  } else {
    float l0 = 0.92 * min(1.0, ratio) / max(1.0, 2.0 * tan(h));
    float o0 = -e - 2.0 * tipPad - body * l0;
    float u = 1.0 - clamp(t / 0.65, 0.0, 1.0);
    float fly = 1.0 - u * u * u;
    // the swell speeds up and still moves at the end, so the last corners do not linger
    float grow = clamp((t - 0.3) / 0.7, 0.0, 1.0);
    o = mix(o0, 0.0, fly);
    l = mix(l0, cover, grow * grow * (2.0 - grow));
  }

  float gap = (1.0 - n) * 1.35;
  float d = arrow(q, o + body * l, o - body * l, tipN, notchN);
  for (int i = 1; i < 3; i++) {
    if (i < count) {
      float back = o - float(i) * gap * l;
      d = min(d, arrow(q, back + body * l, back - body * l, tipN, notchN));
    }
  }
  // the soft edge slides from outside the arrow to inside it, so nothing shows at the start
  float m = 1.0 - smoothstep(-s, s, d + 2.0 * s * (1.0 - t));

  vec4 a = getFromColor(uv);
  vec4 b = getToColor(uv);
  vec4 c = mix(vec4(a.rgb * a.a, a.a), vec4(b.rgb * b.a, b.a), m);
  return c.a > 0.0 ? vec4(c.rgb / c.a, c.a) : vec4(0.0);
}
    """),
    DIAMOND_WIPE("diamondwipe", "Diamond Wipe", "Wipe", """
// Author: gre
// License: MIT
// Description: A soft-edged diamond grows from the center to reveal the incoming image
// Tags: shape, wipe, iris

// @param Center of the diamond
const vec2 center = vec2(0.5, 0.5);
// @range(0, 0.5) Softness of the diamond's edge

vec4 transition (vec2 uv) {
  // Measured in square pixels, so the diamond is not stretched
  vec2 d = abs(uv - center) * vec2(ratio, 1.0);
  vec2 far = max(center, 1.0 - center) * vec2(ratio, 1.0);
  float dist = (d.x + d.y) / (far.x + far.y);
  float s = max(smoothness, 0.001);
  float m = smoothstep(0.0, s, progress * (1.0 + s) - dist);
  return mix(getFromColor(uv), getToColor(uv), m);
}
    """),
    BAND_WIPE("bandwipe", "Band Wipe", "Wipe", """
// Author: gre
// License: MIT
// Description: Alternating bands wipe in from opposite sides together and interleave like fingers, while both images stay still
// Tags: wipe, stripes, interleave, horizontal

// @range(2, 40, 1) Number of bands
const int bands = 8;
// @param Cut the frame into columns that wipe up and down instead of rows that wipe sideways
const bool vertical = false;
// @range(0, 0.2) Softness of the bands' leading edges
// @range(0, 0.8) Delay between the first and the last band, so they cascade from the top (or the left)
const float stagger = 0.1;

const float AA = 0.0015;

// how far band i has wiped in (0..1) at position a along the bands (0..l), alternate bands
// entering from opposite ends
float bandMask(float i, float n, float a, float l, float s) {
  float k = vertical ? i : n - 1.0 - i;
  float g = clamp(stagger, 0.0, 0.95);
  float t = clamp((progress - g * k / max(n - 1.0, 1.0)) / (1.0 - g), 0.0, 1.0);
  t = mix(t, t * t * (3.0 - 2.0 * t), 0.5);
  float x = mod(i, 2.0) > 0.5 ? l - a : a;
  // the edge starts fully before the band and ends fully past it
  float c = mix(-s, l + s, t);
  return 1.0 - smoothstep(c - s, c + s, x);
}

vec4 transition(vec2 uv) {
  float n = float(bands < 1 ? 1 : bands);
  // along: position along the bands, in frame heights; across: position across them (0..1)
  float along = vertical ? uv.y : uv.x * ratio;
  float across = vertical ? uv.x : uv.y;
  float l = vertical ? 1.0 : ratio;
  float aaAcross = vertical ? AA / ratio : AA;
  float s = max(smoothness, AA);

  float f = across * n;
  float i = clamp(floor(f), 0.0, n - 1.0);
  float m = bandMask(i, n, along, l, s);

  // near a cut between two bands, blend with the neighbor band over a pixel or so so the cut
  // does not alias (at the frame's borders the neighbor is the band itself)
  float fr = f - i;
  float edge = min(fr, 1.0 - fr) / n;
  if (edge < aaAcross) {
    float j = clamp(fr < 0.5 ? i - 1.0 : i + 1.0, 0.0, n - 1.0);
    m = mix(bandMask(j, n, along, l, s), m, 0.5 + 0.5 * smoothstep(0.0, aaAcross, edge));
  }

  if (m <= 0.0) return getFromColor(uv);
  if (m >= 1.0) return getToColor(uv);
  vec4 a = getFromColor(uv);
  vec4 b = getToColor(uv);
  // mixed premultiplied, so transparent images do not bleed their color
  vec4 c = mix(vec4(a.rgb * a.a, a.a), vec4(b.rgb * b.a, b.a), m);
  return c.a > 0.0 ? vec4(c.rgb / c.a, c.a) : vec4(0.0);
}
    """),
    BILLOW_WIPE("billowwipe", "Billow Wipe", "Wipe", """
// Author: gre
// License: MIT
// Description: The incoming image flows over the outgoing one like one fluid sliding over another, its front rolling up into a row of curling spirals that wind the two images into each other, tighten as they sweep across the frame and drift sideways, then leave it
// Tags: fluid, wave, swirl, organic, directional, wipe

// @param Direction the front travels toward
// @range(0.2, 1.2) Distance between the curls, in frame heights
const float spacing = 0.55;
// @range(0, 12) How many radians the curls wind up while crossing the frame
const float winding = 9.0;
// @range(-1, 1) How far the curls drift sideways while crossing, in frame heights
const float drift = 0.35;

// radius of a curl, relative to the distance between the curls
const float SIZE = 0.47;
// how far the curls are already wound when they enter the frame, in radians
const float START = 1.5;
// how far before the frame the eyes of the curls start, in curl radii
const float ENTER = 0.5;
// share of the transition the curls take to start winding
const float RAMP = 0.15;
// width of the lit lip on the incoming side and of the shadow on the outgoing side, in frame heights
const float LIP = 0.02;
const float SHADOW = 0.035;
// half width of the antialiased interface, in frame heights
const float AA = 0.0015;

// folds coordinates back into the frame, so a curl reaching past the edge never smears its border pixels
vec2 mirror(vec2 v) {
  return 1.0 - abs(1.0 - mod(v, 2.0));
}

vec4 transition(vec2 uv) {
  float t = progress;

  vec2 dir = length(direction) > 0.0 ? normalize(direction) : vec2(0.0, -1.0);
  // across the front, so that (side, -dir) keeps the orientation of the frame
  vec2 side = vec2(-dir.y, dir.x);
  vec2 aspect = vec2(ratio, 1.0);
  vec2 p = (uv - 0.5) * aspect;
  // half extent of the frame along the travel, in frame heights
  float E = 0.5 * (abs(dir.x) * ratio + abs(dir.y));
  float S = max(spacing, 0.01);
  float R = SIZE * S;

  // the front sweeps from just before the frame, its curls not wound yet, to fully past it, curls included
  float e = mix(t, t * t * (3.0 - 2.0 * t), 0.3);
  float front = mix(-E - max(ENTER * R, SHADOW + AA), E + R + 0.02, e);
  float slide = drift * t;
  // u across the front, v behind it (on the incoming side)
  float u = dot(p, side) - slide;
  float v = front - dot(p, dir);
  // the curl of this column, centered on the front
  float cu = floor(u / S + 0.5) * S;
  vec2 q = vec2(u - cu, v);
  float r = length(q);
  // away from the front, the images are untouched
  if (v < -max(R, SHADOW)) return getFromColor(uv);
  if (v > max(R, LIP)) return getToColor(uv);

  // each curl winds both images into a spiral: still at its rim, turning most at its eye, tighter as it travels
  float x = clamp(r / R, 0.0, 1.0);
  float s = 1.0 - x * x * (3.0 - 2.0 * x);
  float fall = s * s;
  // the curls start winding as they enter the frame
  float turns = (START + winding * t) * smoothstep(0.0, RAMP, t);
  float a = turns * fall;
  float c = cos(a);
  float sn = sin(a);
  vec2 w = vec2(c * q.x + sn * q.y, c * q.y - sn * q.x);

  vec2 src = mirror(uv + ((w.x - q.x) * side - (w.y - q.y) * dir) / aspect);
  vec4 outgoing = getFromColor(src);
  vec4 incoming = getToColor(src);

  // the interface is where the unwound point crosses the front; its distance on screen comes from the gradient of w.y
  float dfall = -12.0 * s * x * (1.0 - x) / R;
  vec2 grad = vec2(-sn, c) - w.x * turns * dfall * (r > 0.0 ? q / r : vec2(0.0));
  float phi = w.y / max(length(grad), 0.1);
  float m = smoothstep(-AA, AA, phi);

  // a lit lip on the incoming side and a soft shadow on the outgoing side, along the whole interface
  float lip = 1.0 - smoothstep(0.0, LIP, phi);
  float shadow = 1.0 - smoothstep(0.0, SHADOW, -phi);
  incoming.rgb += (1.0 - incoming.rgb) * 0.25 * lip;
  outgoing.rgb *= 1.0 - 0.3 * shadow * shadow;

  // mixed premultiplied, so transparent images do not bleed their color
  vec4 col = mix(vec4(outgoing.rgb * outgoing.a, outgoing.a), vec4(incoming.rgb * incoming.a, incoming.a), m);
  return col.a > 0.0 ? vec4(col.rgb / col.a, col.a) : vec4(0.0);
}
    """),
    BRUSH_WIPE("brushwipe", "Brush Wipe", "Wipe", """
// Author: gre
// License: MIT
// Description: A few broad brush strokes sweep across the frame in turn, back and forth, painting in the incoming image with streaky bristle edges and dry, ragged ends
// Tags: wipe, paint, brush, organic

// @range(1, 8, 1) Number of brush strokes needed to cover the frame
const float strokes = 4.0;
// @range(-45, 45) Angle of the strokes, in degrees
const float angle = -7.0;
// @range(0, 1) How rough the bristles make the edges and ends of the strokes
const float roughness = 0.6;
// @range(0, 1) How much the strokes wave along their way
const float waviness = 0.5;

const float PI = 3.141592653589793;

float hash (vec2 p) {
  vec3 p3 = fract(vec3(p.xyx) * 0.1031);
  p3 += dot(p3, p3.yzx + 33.33);
  return fract((p3.x + p3.y) * p3.z);
}

float vnoise (vec2 p) {
  vec2 i = floor(p);
  vec2 f = fract(p);
  f = f * f * (3.0 - 2.0 * f);
  return mix(
    mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x),
    mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x),
    f.y
  );
}

// bristle streaks: fine across the stroke (t), long along it (u)
float bristles (float t, float u, float seed) {
  return 0.6 * vnoise(vec2(t * 26.0 + seed, u * 1.3 + seed)) + 0.4 * vnoise(vec2(t * 8.0 - seed, u * 0.7));
}

// one stroke: k its index, t the position across it (-1..1 is its core), u along it
// returns (coverage, wet streak shading)
vec2 stroke (float k, float t, float u, float U, float n, float h) {
  float dir = mod(k, 2.0) < 0.5 ? 1.0 : -1.0;
  float x = u * dir;
  float dur = min(1.0, 1.8 / (n + 0.8));
  float start = n > 1.0 ? k * (1.0 - dur) / (n - 1.0) : 0.0;
  float s = clamp((progress - start) / dur, 0.0, 1.0);
  s = mix(s, s * s * (3.0 - 2.0 * s), 0.7);
  float r = roughness;
  float lag = (0.15 + 0.6 * r) * h; // how far the longest bristles run ahead of the shortest
  float dry = (0.1 + 0.9 * r) * h; // length of the streaky, dry trail behind the head of the stroke
  // at the end even the shortest bristles, at the rounded corners, are past the far edge with their dry trail
  float head = mix(-U, U + lag + 0.3 * h + 1.15 * dry + 0.01, s);
  float b = bristles(t, k * 3.7, k * 17.0);
  float front = head - lag * (1.0 - b) - 0.3 * h * t * t;
  float streak = bristles(t * 1.7, x * 2.0 / h, k * 5.0 + 9.0);
  float along = clamp(((front - x) / (dry + 0.001) - 0.1 - 0.8 * streak) * 6.0, 0.0, 1.0);
  float fringe = 0.1 + 0.7 * r;
  float e = (abs(t) - 1.0) / fringe; // < 0 in the core of the stroke
  float reach = 0.5 + 0.5 * vnoise(vec2(x * 2.5 / h, k * 7.0 + (t > 0.0 ? 3.0 : 0.0)));
  float hair = clamp(bristles(t * 1.4, x * 3.0 / h, k * 11.0 + 3.0) * 2.0 - 0.5, 0.0, 1.0);
  float side = clamp((reach * hair - e) * 12.0 + 1.0, 0.0, 1.0);
  float cover = along * side;
  float wet = (1.0 - clamp((progress - start - dur) / 0.25, 0.0, 1.0)) * min(1.0, (1.0 - progress) * 6.0);
  return vec2(cover, cover * wet * (bristles(t * 2.0, x * 2.0 / h, k) - 0.5));
}

vec4 transition (vec2 uv) {
  float a = angle * PI / 180.0;
  float c = cos(a);
  float sn = sin(a);
  vec2 q = (uv - 0.5) * vec2(ratio, 1.0);
  float u = c * q.x + sn * q.y; // along the strokes
  float v = -sn * q.x + c * q.y; // across them
  float U = 0.5 * (abs(c) * ratio + abs(sn));
  float V = 0.5 * (abs(sn) * ratio + abs(c));
  float n = max(1.0, floor(strokes + 0.5));
  float h = 2.0 * V / n;
  // waves shared by the neighbouring strokes so that they always tile the frame
  float A = 0.12 * waviness * h;
  float w = v + A * sin(u * 5.0 / U + v * 2.0 / h + 1.3) + 0.5 * A * sin(u * 11.0 / U - v * 3.0 / h);
  float y = (V + 1.5 * A - w) / (2.0 * V + 3.0 * A) * n;
  float hh = (2.0 * V + 3.0 * A) / n;
  float k = clamp(floor(y), 0.0, n - 1.0);
  float cover = 0.0;
  float shade = 0.0;
  for (int i = -1; i <= 1; i++) {
    float j = k + float(i);
    if (j >= 0.0 && j <= n - 1.0) {
      vec2 s = stroke(j, (y - j - 0.5) * 2.0, u, U, n, hh);
      cover = max(cover, s.x);
      shade = mix(shade, s.y, s.x);
    }
  }
  vec4 from = getFromColor(uv);
  vec4 to = getToColor(uv);
  to.rgb = min(to.rgb * (1.0 + 0.2 * shade), 1.0);
  return mix(from, to, cover);
}
    """),
    RINGS_WIPE("ringswipe", "Rings Wipe", "Wipe", """
// Author: gre
// License: MIT
// Description: Concentric rings ripple out from the center and, one after another, each sweeps around like a clock hand in the opposite direction of its neighbors to reveal the incoming image, or fills across its width, with optional colored borders between the rings
// Tags: wipe, circle, radial, rings, clock

// @range(1, 20, 1) Number of rings, from the center to the farthest corner
const int count = 6;
// @param Center of the rings, in texture coordinates
const vec2 center = vec2(0.5, 0.5);
// @range(0, 1) Delay between the starts of two rings: 0 moves them all together, 1 starts each one when the previous one is done
const float stagger = 0.5;
// @param Each ring fills across its width, outward and inward in turn, instead of sweeping around
const bool radial = false;
// @range(0, 0.05) Width of the borders between the rings while they move, in frame heights (0 disables them)
const float borderWidth = 0.008;
// @color Color of the borders between the rings
const vec4 borderColor = vec4(1.0, 1.0, 1.0, 1.0);
// @range(0, 0.1) Softness of the edges

const float PI = 3.141592653589793;
const float AA = 0.0015;

// progress of ring i, from 0 (not started) to 1 (done), each ring lasting d and starting
// k * d after the previous one
float ringProgress(float i, float k, float d, float t) {
  return clamp((t - i * k * d) / d, 0.0, 1.0);
}

// how much ring i, of width w and progress lp, shows the incoming image at radius rad and
// turn a (0 to 1)
float ringMask(float i, float lp, float w, float rad, float a, float s) {
  bool odd = mod(i, 2.0) > 0.5;
  if (radial) {
    // the filled part grows across the ring, from its inner edge or from its outer one,
    // starting and ending a soft edge past the ring; measured within the ring, so a ring
    // that has not started does not leak into its neighbor's antialiased boundary
    float e = s / w;
    float f = mix(-e, 1.0 + e, lp);
    float x = clamp((rad - i * w) / w, 0.0, 1.0);
    float dist = (odd ? f - (1.0 - x) : f - x) * w;
    return smoothstep(-s, s, dist);
  }
  // the filled part is a growing arc from the top, clockwise on even rings and
  // counterclockwise on odd ones; both of its ends are soft, and it starts empty and
  // ends full, wrapping around, by a soft edge measured along the circle (no shorter than
  // the softness itself near the center, so the center is not left half blended)
  float aa = odd ? 1.0 - a : a;
  float arc = 2.0 * PI * max(rad, s);
  float e = s / arc;
  float lo = mix(e, -e, lp);
  float hi = mix(-e, 1.0 + e, lp);
  float dist = max(min(aa - lo, hi - aa), min(aa - 1.0 - lo, hi - aa + 1.0));
  return smoothstep(-s, s, dist * arc);
}

vec4 transition(vec2 uv) {
  vec4 a = getFromColor(uv);
  vec4 b = getToColor(uv);

  float n = float(count < 1 ? 1 : count);
  // measured in square pixels, so the rings are round
  vec2 p = (uv - center) * vec2(ratio, 1.0);
  vec2 far = max(center, 1.0 - center) * vec2(ratio, 1.0);
  float R = length(far) + AA;
  float w = R / n;
  float rad = length(p);
  float turn = rad > 0.0 ? fract(atan(p.x, p.y) / (2.0 * PI)) : 0.0;
  float s = max(min(smoothness, 0.25 * w), AA);
  float t = mix(progress, progress * progress * (3.0 - 2.0 * progress), 0.35);
  float k = clamp(stagger, 0.0, 1.0);
  float d = 1.0 / (1.0 + k * (n - 1.0));

  // blend the two rings on either side of the nearest boundary, so it is antialiased
  float j = floor(rad / w + 0.5);
  float inner = clamp(j - 1.0, 0.0, n - 1.0);
  float outer = clamp(j, 0.0, n - 1.0);
  float li = ringProgress(inner, k, d, t);
  float lo = ringProgress(outer, k, d, t);
  float m = mix(
    ringMask(inner, li, w, rad, turn, s),
    ringMask(outer, lo, w, rad, turn, s),
    smoothstep(-AA, AA, rad - j * w)
  );

  // mixed premultiplied, so transparent images do not bleed their color
  vec4 c = mix(vec4(a.rgb * a.a, a.a), vec4(b.rgb * b.a, b.a), m);

  // the border between two rings shows from when the inner one starts until the outer one
  // is done, without dimming when one hands over to the other
  if (borderWidth > 0.0 && j >= 1.0 && j <= n - 1.0) {
    float on = min(1.0, 4.0 * li * (1.0 - lo));
    // never wider than the ring, and thinner than the antialiasing only by fading out
    float hw = min(0.5 * borderWidth, 0.5 * w - AA);
    float line = (1.0 - smoothstep(hw - AA, hw + AA, abs(rad - j * w)))
      * min(1.0, borderWidth / (2.0 * AA));
    float o = borderColor.a * line * on;
    c = vec4(borderColor.rgb * o, o) + c * (1.0 - o);
  }
  return c.a > 0.0 ? vec4(c.rgb / c.a, c.a) : vec4(0.0);
}
    """),
    BOW_TIE("bowtie", "Bow Tie", "Wipe", """
// Author: KMojek
// License: MIT
// Description: Two triangles grow from the top and bottom edges into a bow tie that reveals the incoming image, with an adjustable shape, and can run in reverse
// Tags: wipe, shape

const float adjust = 0.5;
// @param Run the wipe in reverse
const bool reverse = false;

float check(vec2 p1, vec2 p2, vec2 p3)
{
  return (p1.x - p3.x) * (p2.y - p3.y) - (p2.x - p3.x) * (p1.y - p3.y);
}

bool pointInTriangle(vec2 pt, vec2 p1, vec2 p2, vec2 p3)
{

    bool b1 = check(pt, p1, p2) < 0.0;
    bool b2 = check(pt, p2, p3) < 0.0;
    bool b3 = check(pt, p3, p1) < 0.0;
    return b1 == b2 && b2 == b3;
}

const float height = 0.5;

// Played backwards, the shape that shrinks shows the outgoing image.
vec4 revealed(vec2 uv) {
  return reverse ? getFromColor(uv) : getToColor(uv);
}

vec4 covering(vec2 uv) {
  return reverse ? getToColor(uv) : getFromColor(uv);
}

vec4 transition_firstHalf( vec2 uv, float prog )
{
  if ( uv.y < 0.5 )
  {
    vec2 botLeft = vec2( -0., prog-height );
    vec2 botRight = vec2( 1., prog-height );
    vec2 tip = vec2( adjust, prog );
    if ( pointInTriangle( uv, botLeft, botRight, tip ) )
        return revealed(uv);
    }
  else
  {
    vec2 topLeft = vec2( -0., 1.-prog+height );
    vec2 topRight = vec2( 1., 1.-prog+height );
    vec2 tip = vec2( adjust, 1.-prog );
    if ( pointInTriangle( uv, topLeft, topRight, tip ) )
      return revealed( uv );
  }
  return covering( uv );
}

vec4 transition_secondHalf( vec2 uv, float prog )
{
  if ( uv.x > adjust )
  {
    vec2 top = vec2( prog + height,  1. );
    vec2 bot = vec2( prog + height, -0. );
    vec2 tip = vec2( mix( adjust, 1.0, 2.0 * (prog - 0.5) ), 0.5 );
    if ( pointInTriangle( uv, top, bot, tip) )
      return covering( uv );
  }
  else
  {
    vec2 top = vec2( 1.0-prog - height,  1. );
    vec2 bot = vec2( 1.0-prog - height, -0. );
    vec2 tip = vec2( mix( adjust, 0.0, 2.0 * (prog - 0.5)  ), 0.5 );
    if ( pointInTriangle( uv, top, bot, tip) )
      return covering( uv );
  }
  return revealed( uv );
}

vec4 transition (vec2 uv) {
  if ( reverse )
    return ( progress < 0.5 ) ? transition_secondHalf( uv, 1.-progress ) : transition_firstHalf( uv, 1.-progress );
  else
    return ( progress < 0.5 ) ? transition_firstHalf( uv, progress ) : transition_secondHalf( uv, progress );
}
    """),
    BOW_TIE_H("bowtiehorizontal", "Bow Tie Horizontal", "Wipe", """
// Author: huynx
// License: MIT
// Description: Two triangles grow from the left and right edges into a bow tie that reveals the incoming image
// Tags: wipe, shape, horizontal

const vec2 bottom_left = vec2(0.0, 1.0);
const vec2 bottom_right = vec2(1.0, 1.0);
const vec2 top_left = vec2(0.0, 0.0);
const vec2 top_right = vec2(1.0, 0.0);
const vec2 center = vec2(0.5, 0.5);

float check(vec2 p1, vec2 p2, vec2 p3)
{
  return (p1.x - p3.x) * (p2.y - p3.y) - (p2.x - p3.x) * (p1.y - p3.y);
}

bool PointInTriangle (vec2 pt, vec2 p1, vec2 p2, vec2 p3)
{
    bool b1, b2, b3;
    b1 = check(pt, p1, p2) < 0.0;
    b2 = check(pt, p2, p3) < 0.0;
    b3 = check(pt, p3, p1) < 0.0;
    return ((b1 == b2) && (b2 == b3));
}

bool in_left_triangle(vec2 p){
  vec2 vertex1, vertex2, vertex3;
  vertex1 = vec2(progress, 0.5);
  vertex2 = vec2(0.0, 0.5-progress);
  vertex3 = vec2(0.0, 0.5+progress);
  if (PointInTriangle(p, vertex1, vertex2, vertex3))
  {
    return true;
  }
  return false;
}

bool in_right_triangle(vec2 p){
  vec2 vertex1, vertex2, vertex3;
  vertex1 = vec2(1.0-progress, 0.5);
  vertex2 = vec2(1.0, 0.5-progress);
  vertex3 = vec2(1.0, 0.5+progress);
  if (PointInTriangle(p, vertex1, vertex2, vertex3))
  {
    return true;
  }
  return false;
}

float blur_edge(vec2 bot1, vec2 bot2, vec2 top, vec2 testPt)
{
  vec2 lineDir = bot1 - top;
  vec2 perpDir = vec2(lineDir.y, -lineDir.x);
  vec2 dirToPt1 = bot1 - testPt;
  float dist1 = abs(dot(normalize(perpDir), dirToPt1));
  
  lineDir = bot2 - top;
  perpDir = vec2(lineDir.y, -lineDir.x);
  dirToPt1 = bot2 - testPt;
  float min_dist = min(abs(dot(normalize(perpDir), dirToPt1)), dist1);
  
  if (min_dist < 0.005) {
    return min_dist / 0.005;
  }
  else  {
    return 1.0;
  };
}


vec4 transition (vec2 uv) {
  if (in_left_triangle(uv))
  {
    if (progress < 0.1)
    {
      return getFromColor(uv);
    }
    if (uv.x < 0.5)
    {
      vec2 vertex1 = vec2(progress, 0.5);
      vec2 vertex2 = vec2(0.0, 0.5-progress);
      vec2 vertex3 = vec2(0.0, 0.5+progress);
      return mix(
        getFromColor(uv),
        getToColor(uv),
        blur_edge(vertex2, vertex3, vertex1, uv)
      );
    }
    else
    {
      return getToColor(uv);
    }    
  }
  else if (in_right_triangle(uv))
  {
    if (uv.x >= 0.5)
    {
      vec2 vertex1 = vec2(1.0-progress, 0.5);
      vec2 vertex2 = vec2(1.0, 0.5-progress);
      vec2 vertex3 = vec2(1.0, 0.5+progress);
      return mix(
        getFromColor(uv),
        getToColor(uv),
        blur_edge(vertex2, vertex3, vertex1, uv)
      );  
    }
    else
    {
      return getFromColor(uv);
    }
  }
  else {
    return getFromColor(uv);
  }
}
    """),
    CIRCLE_IRIS("circleiris", "Circle Iris", "Iris", """
// Author: Fernando Kuteken
// License: MIT
// Description: The outgoing image closes into a circle over a background color, then the incoming one opens from it
// Tags: circle, iris, shape
// Preview: 0.4

// @param Center of the circle
const vec2 center = vec2(0.5, 0.5);
// @color Background color
const vec4 backColor = vec4(0.1, 0.1, 0.1, 1.0);

vec4 transition (vec2 uv) {
  
  float distance = length(uv - center);
  float radius = sqrt(8.0) * abs(progress - 0.5);
  
  if (distance > radius) {
    return backColor;
  }
  else {
    if (progress < 0.5) return getFromColor(uv);
    else return getToColor(uv);
  }
}
    """),
    RECTANGLE_IRIS("rectangleiris", "Rectangle Iris", "Iris", """
// License: MIT
// Author: martiniti
// Description: The outgoing image shrinks into a small rectangle over a background color, then the incoming one grows from it
// Tags: box, iris, zoom

// @color Background color
const vec4 bgcolor = vec4(0.0, 0.0, 0.0, 1.0);

vec4 transition(vec2 uv) {
  
  float s = pow(2.0 * abs(progress - 0.5), 3.0);
              
  vec2 q = uv.xy / vec2(1.0).xy;
  
  vec2 bl = step(vec2(1.0 - 2.0*abs(progress - 0.5)), q + 0.25);
  
  vec2 tr = step(vec2(1.0 - 2.0*abs(progress - 0.5)), 1.25 - q);
  
  float dist = length(1.0 - bl.x * bl.y * tr.x * tr.y);
  
  return mix(
    progress < 0.5 ? getFromColor(uv) : getToColor(uv),
    bgcolor,
    step(s, dist)
  );
  
}
    """),
    IRIS_FOLD("irisfold", "Iris Fold", "Iris", """
// Author: gre
// License: MIT
// Description: Folded paper strips of the incoming image slide in one after another around a shrinking polygonal hole, each turned a little from the last so their creased edges spiral inward, until the hole closes on the center
// Tags: paper, iris, wipe, shape, shadow

// @range(3, 6, 1) Number of sides of the hole
const int sides = 5;
// @range(2, 5, 1) Number of rounds of strips around the hole
const int rounds = 3;
// @range(-0.3, 0.3) How much each strip turns from the one before, in radians
const float twist = 0.16;
// @range(0, 1) Strength of the creases' highlights and of the strips' shadows
const float shading = 0.6;

const float PI = 3.141592653589793;
const float AA = 0.004;
// strip-steps each strip takes to slide in, so a few slide at once
const float D = 1.8;

vec4 transition(vec2 uv) {
  vec2 aspect = vec2(ratio, 1.0);
  vec2 q = (uv - 0.5) * aspect;
  float R = 0.5 * length(aspect);
  float ns = clamp(float(sides), 3.0, 6.0);
  float N = ns * clamp(float(rounds), 2.0, 5.0);
  float L = N - ns;
  // the last round closes the hole in a quicker burst
  float tt = pow(clamp(progress / 0.9, 0.0, 1.0), 0.85) * (L + 0.4 * (ns - 1.0) + D);
  float deco = shading * (1.0 - smoothstep(0.88, 1.0, progress));
  float w0 = 0.6 * R;
  float turn = 2.0 * PI / ns + twist;
  vec2 rot = vec2(cos(turn), sin(turn));
  vec2 n = vec2(cos(0.3), sin(0.3));

  vec4 col = getFromColor(uv);
  vec4 to = getToColor(uv);
  for (int i = 0; i < 30; i++) {
    float k = float(i);
    if (k >= N) break;
    float s = clamp((tt - min(k, L + 0.4 * (k - L))) / D, 0.0, 1.0);
    if (s <= 0.0) break;
    float lift = 1.0 - s;
    float e = 1.0 - lift * lift * lift;
    // the whole last round crosses the center so the strips surely cover the frame
    float target = mix(0.68 * R, -0.03, min((k + 1.0) / (L + 1.0), 1.0));
    float d = dot(q, n) - target - (R + 0.06 - target) * (1.0 - e);
    // the first round reaches past the frame; the others fade their outer edge out as they land
    float landed = k < ns ? 1.0 : smoothstep(0.7, 1.0, s);
    float m = smoothstep(-AA, AA, d) * mix(1.0 - smoothstep(w0 - AA, w0 + AA, d), 1.0, landed);
    float reach = 0.025 + 0.03 * lift;
    float sh = (1.0 - smoothstep(0.0, reach, -d)) * step(d, 0.0) + (1.0 - landed) * (1.0 - smoothstep(0.0, 0.6 * reach, d - w0)) * step(w0, d);
    col.rgb *= 1.0 - (0.4 + 0.2 * lift) * deco * sh * sh;
    vec4 b = to;
    b.rgb = mix(b.rgb, vec3(1.0), 0.35 * deco * b.a * exp(-max(d, 0.0) / 0.005));
    b.rgb *= 1.0 - deco * (0.12 * smoothstep(0.0, w0, d) * (mod(k, 2.0) < 0.5 ? 1.0 : 0.5) + 0.1 * lift);
    col = mix(col, b, m);
    n = vec2(n.x * rot.x - n.y * rot.y, n.x * rot.y + n.y * rot.x);
  }
  return col;
}
    """),
    HONEYCOMB("honeycombfill", "Honeycomb", "Style", """
// Author: gre
// License: MIT
// Description: A wax honeycomb shows through the outgoing picture and golden honey rises in its cells at staggered times, a little earlier near the bottom: each cell fills from its bottom point with a bright surface line, the honey is the incoming picture seen through amber and slightly magnified, then the amber and wax clear into the incoming picture
// Tags: hexagon, liquid, honey, fill, organic

// @range(3, 16) Number of cells across the shorter side
const float size = 5.0;
// @color Color of the honey tinting the incoming picture
const vec4 honeyColor = vec4(1.0, 0.66, 0.16, 1.0);
// @color Color of the wax walls
const vec4 waxColor = vec4(0.97, 0.86, 0.55, 1.0);

float hash(vec2 p) {
  vec3 p3 = fract(vec3(p.xyx) * 0.1031);
  p3 += dot(p3, p3.yzx + 33.33);
  return fract((p3.x + p3.y) * p3.z);
}

float hexDist(vec2 p) {
  p = abs(p);
  return max(p.x, dot(p, vec2(0.5, 0.8660254)));
}

float stage(vec2 center, vec2 toCells) {
  float cy = clamp(center.y / toCells.y + 0.5, 0.0, 1.0);
  float start = 0.42 * (0.6 * hash(center * 7.13 + 3.1) + 0.4 * cy);
  return clamp((progress - start) / 0.55, 0.0, 1.0);
}

vec2 mirror(vec2 v) {
  return 1.0 - abs(1.0 - mod(v, 2.0));
}

vec4 transition(vec2 uv) {
  vec2 toCells = vec2(ratio, 1.0) * size / min(ratio, 1.0);
  vec2 p = (uv - 0.5) * toCells;
  const vec2 grid = vec2(1.0, 1.7320508);
  vec2 a = (floor(p / grid) + 0.5) * grid;
  vec2 b = (floor((p - 0.5 * grid) / grid) + 1.0) * grid;
  vec2 center = dot(p - a, p - a) < dot(p - b, p - b) ? a : b;
  vec2 q = p - center;
  float hd = hexDist(q);
  float px = 0.0015 * toCells.y;

  float u = stage(center, toCells);

  // the level starts below the bottom vertex (y = -0.577) and ends above the top one
  float fill = smoothstep(0.0, 0.62, u);
  float wall = smoothstep(0.3, 0.5, hd);
  float level = mix(-0.64, 0.66, fill) + 0.36 * wall * fill * (1.0 - fill);
  float below = level - q.y;
  float inHoney = smoothstep(-px, px, below);

  float tint = honeyColor.a * (1.0 - smoothstep(0.55, 1.0, u));
  vec4 toc = getToColor(mirror(uv - q * 0.3 * tint / toCells));
  vec3 amber = (toc.rgb * 1.1 + 0.16 * toc.a) * honeyColor.rgb;
  vec3 honey = mix(toc.rgb, amber, tint);
  float surface = exp(-max(below, 0.0) * 22.0) * smoothstep(0.0, 0.08, 0.66 - level);
  honey += tint * toc.a * mix(honeyColor.rgb, vec3(1.0), 0.5) * 0.55 * surface;
  honey *= 1.0 - 0.15 * tint * smoothstep(0.05, 0.55, -q.y);

  float busy = sin(3.14159265 * u);
  vec4 from = getFromColor(uv);
  from.rgb *= 1.0 - 0.14 * busy * (1.0 - inHoney);
  vec4 c = mix(from, vec4(honey, toc.a), inHoney);

  vec2 aq = abs(q);
  vec2 side = aq.x > dot(aq, vec2(0.5, 0.8660254)) ? vec2(sign(q.x), 0.0) : vec2(0.5, 0.8660254) * sign(q);
  // the neighbour across the nearest wall, so both halves of a wall agree
  float other = sin(3.14159265 * stage(center + side, toCells));
  float comb = max(max(busy, other), 0.4 * sin(3.14159265 * progress));
  float wax = comb * smoothstep(0.455 - px, 0.455 + px, hd);
  c.rgb *= 1.0 - 0.2 * busy * smoothstep(0.3, 0.455, hd) * (1.0 - wax);
  c.rgb = mix(c.rgb, waxColor.rgb * c.a, 0.85 * waxColor.a * wax);
  return c;
}
    """),
    HEXAGONALIZE("hexagonalize", "Hexagonalize", "Style", """
// Author: Fernando Kuteken
// License: MIT
// Description: Both images turn into hexagons, crossfade, then sharpen again
// Tags: pixelate, hexagon, blend
// Hexagonal math from: http://www.redblobgames.com/grids/hexagons/

const int steps = 50;
// @param Number of hexagons across
const float horizontalHexagons = 20.0;

struct Hexagon {
  float q;
  float r;
  float s;
};

Hexagon createHexagon(float q, float r){
  Hexagon hex;
  hex.q = q;
  hex.r = r;
  hex.s = -q - r;
  return hex;
}

Hexagon roundHexagon(Hexagon hex){
  
  float q = floor(hex.q + 0.5);
  float r = floor(hex.r + 0.5);
  float s = floor(hex.s + 0.5);

  float deltaQ = abs(q - hex.q);
  float deltaR = abs(r - hex.r);
  float deltaS = abs(s - hex.s);

  if (deltaQ > deltaR && deltaQ > deltaS)
    q = -r - s;
  else if (deltaR > deltaS)
    r = -q - s;
  else
    s = -q - r;

  return createHexagon(q, r);
}

Hexagon hexagonFromPoint(vec2 point, float size) {
  
  point.y /= ratio;
  point = (point - 0.5) / size;
  
  float q = (sqrt(3.0) / 3.0) * point.x + (-1.0 / 3.0) * point.y;
  float r = 0.0 * point.x + 2.0 / 3.0 * point.y;

  Hexagon hex = createHexagon(q, r);
  return roundHexagon(hex);
  
}

vec2 pointFromHexagon(Hexagon hex, float size) {
  
  float x = (sqrt(3.0) * hex.q + (sqrt(3.0) / 2.0) * hex.r) * size + 0.5;
  float y = (0.0 * hex.q + (3.0 / 2.0) * hex.r) * size + 0.5;
  
  return vec2(x, y * ratio);
}

vec4 transition (vec2 uv) {
  
  float dist = 2.0 * min(progress, 1.0 - progress);
  dist = steps > 0 ? ceil(dist * float(steps)) / float(steps) : dist;
  
  float size = (sqrt(3.0) / 3.0) * dist / horizontalHexagons;
  
  vec2 point = dist > 0.0 ? pointFromHexagon(hexagonFromPoint(uv, size), size) : uv;

  return mix(getFromColor(point), getToColor(point), progress);
  
}
    """),
    SIMPLE_ZOOM("simplezoom", "Simple Zoom", "Zoom", """
// Author: 0gust1
// License: MIT
// Description: Zooms into the outgoing image, then fades to the incoming one
// Tags: zoom, fade

// @range(0.2, 1) Part of the transition spent zooming
const float zoom_quickness = 0.8;
vec2 zoom(vec2 uv, float amount) {
  return 0.5 + ((uv - 0.5) * (1.0-amount));	
}

vec4 transition (vec2 uv) {
  float nQuick = clamp(zoom_quickness,0.2,1.0);
  return mix(
    getFromColor(zoom(uv, smoothstep(0.0, nQuick, progress))),
    getToColor(uv),
   smoothstep(nQuick-0.2, 1.0, progress)
  );
}
    """),
    SIMPLE_ZOOM_OUT("simplezoomout", "Simple Zoom Out", "Zoom", """
// Author: Tianshuo
// License: MIT
// Description: The incoming image zooms out into place while fading in
// Tags: zoom, fade
// Preview: 0.7


// @range(0.2, 1) Part of the transition spent zooming
const float zoom_quickness = 0.8;
// @param Fade instead of cutting to the incoming image
const bool fade = true;
vec2 zoom(vec2 uv, float amount) {
  return 0.5 + ((uv - 0.5) * (1.0-amount));	
}

vec4 transition (vec2 uv) {
  float nQuick = clamp(zoom_quickness,0.2,1.0);
  return mix(
    getFromColor(uv),
    getToColor(zoom(uv,1.-smoothstep(1.-nQuick, 1., progress))),
   fade?smoothstep(1.0-nQuick, 1., progress):(progress<1.0-nQuick?0.0:1.0)
  );
}
    """),
    DREAMY_ZOOM("dreamyzoom", "Dreamy Zoom", "Zoom", """
// Author: Zeh Fernando
// License: MIT
// Description: Zooms and rotates into a bright flash, then out to the incoming image
// Tags: zoom, rotate, flash
// Preview: 0.2

#define DEG2RAD 0.03926990816987241548078304229099


// In degrees
const float rotation = 6.0;

// Multiplier
const float scale = 1.2;


vec4 transition(vec2 uv) {
  float phase = progress < 0.5 ? progress * 2.0 : (progress - 0.5) * 2.0;
  float angleOffset = progress < 0.5 ? mix(0.0, rotation * DEG2RAD, phase) : mix(-rotation * DEG2RAD, 0.0, phase);
  float newScale = progress < 0.5 ? mix(1.0, scale, phase) : mix(scale, 1.0, phase);
  
  vec2 center = vec2(0, 0);

  vec2 assumedCenter = vec2(0.5, 0.5);
  vec2 p = (uv.xy - vec2(0.5, 0.5)) / newScale * vec2(ratio, 1.0);

  float angle = atan(p.y, p.x) + angleOffset;
  float dist = distance(center, p);
  p.x = cos(angle) * dist / ratio + 0.5;
  p.y = sin(angle) * dist + 0.5;
  vec4 c = progress < 0.5 ? getFromColor(p) : getToColor(p);

  // The flash lights up the image, not the transparent areas around it.
  return vec4(c.rgb + (progress < 0.5 ? mix(0.0, 1.0, phase) : mix(1.0, 0.0, phase)), c.a);
}
    """),
    ZOOM_IN_OUT("zoominout", "Zoom In Out", "Zoom", """
// Author: OllyOllyOlly
// License: MIT
// Description: Zooms into the outgoing image until it blurs into a flat color, then out to the incoming one
// Tags: zoom, blur

vec2 zoom(vec2 uv, float amount) {
  return 0.5 + ((uv - 0.5) * (1.0 - amount));
}

vec4 transition (vec2 uv) {
  float zoomFrom = smoothstep(0.0, 1.0, progress * 2.0);
  float zoomTo = smoothstep(0.0, 1.0, (1.0 - progress) * 2.0);
  float crossfade = smoothstep(0.4, 0.6, progress);
  return mix(
    getFromColor(zoom(uv, zoomFrom)),
    getToColor(zoom(uv, zoomTo)),
    crossfade
  );
}
    """),
    LENS_PUSH("lenspush", "Lens Push", "Zoom", """
// Author: gre
// License: MIT
// Description: The incoming image pushes the outgoing one out of frame as if seen through a wide-angle lens: the frame bulges and bends the seam while the images speed past, with motion blur, color fringes toward the edges and a light vignette, then flattens back as the push lands
// Tags: slide, push, lens, distort, motion-blur, chromatic-aberration, directional

// @param Direction in which the images move, snapped to the nearest of the 8 horizontal, vertical and diagonal directions
// @range(0, 1) Strength of the lens bulge at the peak
const float strength = 0.7;
// @range(0, 1) Spread of the color fringes toward the edges
const float fringe = 0.5;
// @range(0, 1) Length of the motion blur at full speed
const float blur = 0.35;

const int SAMPLES = 24;

float hash(vec2 p) {
  vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
  p3 += dot(p3, p3.yzx + 33.33);
  return fract((p3.x + p3.y) * p3.z);
}

vec2 mirror(vec2 v) {
  return 1.0 - abs(1.0 - mod(v, 2.0));
}

vec4 strip(vec2 q, vec2 d) {
  if (q.x >= 0.0 && q.x <= 1.0 && q.y >= 0.0 && q.y <= 1.0) {
    return getFromColor(q);
  }
  return getToColor(mirror(q + d));
}

vec4 transition(vec2 uv) {
  // snap to the nearest of the 8 directions: drop a component under tan(22.5deg) of the other
  vec2 ad = abs(direction);
  vec2 d = sign(direction) * step(0.4142 * max(ad.x, ad.y), ad);
  if (dot(d, d) == 0.0) d = vec2(-1.0, 0.0);
  float p = progress;
  // position: smooth start and landing; the motion blur follows the speed (1.875 at the peak)
  float pos = p * p * p * (p * (p * 6.0 - 15.0) + 10.0);
  float speed = 30.0 * p * p * (1.0 - p) * (1.0 - p) / 1.875;
  float len = clamp(blur, 0.0, 1.0) * 0.25 * speed;
  float h = 1.0 - abs(2.0 * p - 1.0);
  float hs = h * h * (3.0 - 2.0 * h);
  float k = clamp(strength, 0.0, 1.0) * 0.75 * hs;
  float ca = clamp(fringe, 0.0, 1.0) * 0.06 * hs;

  // round barrel lens that keeps the corners in place: 1.0 at the corners
  vec2 aspect = vec2(ratio, 1.0);
  float r = length((uv - 0.5) * aspect) / length(0.5 * aspect);
  float r2 = r * r;

  // each tap is both a step of the motion blur and a wavelength: the blue end is drawn in a bit
  // more than the red end, growing toward the edges, so colors split around the contours there
  float jitter = hash(uv * aspect * 731.0);
  vec3 col = vec3(0.0);
  vec3 wsum = vec3(0.0);
  float alpha = 0.0;
  for (int i = 0; i < SAMPLES; i++) {
    float t = (float(i) + 0.5) / float(SAMPLES);
    vec3 w = vec3(t, 1.0 - abs(2.0 * t - 1.0), 1.0 - t);
    vec2 q = 0.5 + (uv - 0.5) * (1.0 - k + k * r2) * (1.0 - ca * (1.0 - t) * r2);
    // spread the blur steps over the wavelengths, so every color gets an even blur; the steps
    // never reach past the two images, at the start and at the landing
    float b = fract((float(i) * 7.0 + jitter) / float(SAMPLES)) - 0.5;
    vec4 c = strip(q - d * clamp(pos + len * b, 0.0, 1.0), d);
    col += w * c.rgb * c.a;
    wsum += w * c.a;
    alpha += c.a;
  }
  col /= max(wsum, vec3(1e-5));
  col *= 1.0 - 0.45 * k * r2;
  return vec4(col, alpha / float(SAMPLES));
}
    """),
    ZOOM_WIPE("zoomwipeleft", "Zoom Wipe", "Zoom", """
// Author: Handk
// License: MIT
// Description: Zooms into the outgoing image, then the incoming one wipes in from right to left
// Tags: zoom, wipe, horizontal
// Preview: 0.75

// @param Part of the first half spent zooming (capped at 0.5)
const float zoom_quickness = 0.8;
vec2 zoom(vec2 uv, float amount) {
  if(amount<0.5)
  return 0.5 + ((uv - 0.5) * (1.0-amount));
  else
  return 0.5 + ((uv - 0.5) * (amount));
  
}

vec4 transition (vec2 uv) {
  float nQuick = clamp(zoom_quickness,0.0,0.5);
  if(progress<0.5){
    vec4 c= mix(
      getFromColor(zoom(uv, smoothstep(0.0, nQuick, progress))),
      getToColor(uv),
     step(0.5, progress)
    );
    
    return c;
  }
  else{
    vec2 p=uv.xy/vec2(1.0).xy;
    vec4 d=getFromColor(p);
    vec4 e=getToColor(p);
    vec4 f= mix(d, e, step(1.0-p.x,(progress-0.5)*2.0));
    
    return f;
  }
}
    """),
    INSIDE_CUBE("insidecube", "Inside Cube", "3D", """
// Author: gre
// License: MIT
// Description: The camera stands inside a cube: the outgoing image covers the wall in front of it and the view turns toward the next inner wall, so the outgoing image swings away in perspective as the incoming one turns into view, the walls darkening into the shaded inner corner between them
// Tags: 3d, cube, rotate, perspective, directional

// @param Direction the view turns toward, snapped to its main axis (left, right, up or down): the incoming image is on the wall on that side
// @range(60, 120) Field of view along the turn, in degrees: at 90 the camera stays at the center of the cube, a wider view makes the walls recede more
const float fov = 90.0;
// @range(0, 1) How much the walls darken as they turn away, and the shadow in the inner corners of the cube
const float shading = 0.6;
// @color Color of the other faces of the cube, seen where the two walls leave the frame uncovered during the turn
const vec4 background = vec4(0.09, 0.09, 0.1, 1.0);

const float PI = 3.141592653589793;
const float EDGE = 0.002;

vec4 premultiply(vec4 c) {
  return vec4(c.rgb * c.a, c.a);
}

float cornerShadow(float dist, float size) {
  float k = 1.0 - smoothstep(0.0, size, dist);
  return k * k;
}

// the image on a wall at the point l of the wall, in frame heights from its center (l.x along
// the turn, l.y across), premultiplied; s and vertical undo the mirroring and the swap of axes
// that transition() applies to the frame coordinates
vec4 wallColor(vec2 l, bool incoming, bool vertical, float s) {
  vec2 h = vec2(l.x * s, l.y);
  vec2 p = vertical ? h.yx : h;
  vec2 st = clamp(p / vec2(ratio, 1.0) + 0.5, 0.0, 1.0);
  return premultiply(incoming ? getToColor(st) : getFromColor(st));
}

vec4 transition(vec2 uv) {
  bool vertical = abs(direction.y) > abs(direction.x);
  float s = (vertical ? direction.y : direction.x) < 0.0 ? -1.0 : 1.0;
  // q.x: along the turn, toward the incoming wall; q.y: across; in frame heights
  vec2 p = (uv - 0.5) * vec2(ratio, 1.0);
  vec2 q = vertical ? p.yx : p;
  q.x *= s;
  float A = vertical ? 0.5 : 0.5 * ratio;
  float B = vertical ? 0.5 * ratio : 0.5;
  // focal length: a wall exactly fills the frame when seen square from that distance
  // (below about 53 degrees the camera would stand outside the cube)
  float F = A / tan(radians(clamp(fov, 55.0, 170.0)) * 0.5);

  float e = smoothstep(0.0, 1.0, progress);
  float th = 0.5 * PI * e;
  float c = cos(th);
  float sn = sin(th);
  float amount = max(sin(PI * e), 0.0); // 0 at both ends, so the images are untouched there
  float aa = EDGE * min(1.0, 40.0 * amount) + 1e-6;
  float shadow = shading * min(1.0, 4.0 * amount);

  // in the plane of the turn (a: along, z: depth), the outgoing wall is z = F, a in [-A, A],
  // the incoming wall is a = A, z in [F - 2A, F]; the camera starts in front of the center of
  // the first one and ends in front of the center of the second one
  vec2 cam = (A - F) * e * vec2(1.0, -1.0);
  vec2 d = vec2(q.x * c + F * sn, F * c - q.x * sn);

  vec2 P = vec2(A, F) - cam;
  float sc = F * (P.x * c - P.y * sn) / max(P.x * sn + P.y * c, 1e-6);

  float tf = d.y > 1e-6 ? (F - cam.y) / d.y : 1e6;
  float af = cam.x + tf * d.x;
  vec2 lf = vec2(af, q.y * tf);
  float ti = d.x > 1e-6 ? (A - cam.x) / d.x : 1e6;
  float ai = (F - A) - (cam.y + ti * d.y);
  vec2 li = vec2(ai, q.y * ti);

  float size = 0.8 * min(A, B);
  float edgeF = cornerShadow(A - af, size) + 0.5 * cornerShadow(B - abs(lf.y), size);
  float edgeI = cornerShadow(ai + A, size) + 0.5 * cornerShadow(B - abs(li.y), size);
  float shadeF = (1.0 - shading * 0.8 * (1.0 - c)) * (1.0 - 0.7 * shadow * min(edgeF, 1.0));
  float shadeI = (1.0 - shading * 0.8 * (1.0 - sn)) * (1.0 - 0.7 * shadow * min(edgeI, 1.0));

  // how much of the pixel each wall covers, from distances on screen in frame heights: split at
  // the corner line, cut across by the edges of the walls (lb = q.y * t), and at their far
  // edges (along the wall, a moves F * t / d.depth times faster than q.x)
  float wF = clamp(0.5 + (sc - q.x) / aa, 0.0, 1.0);
  float covF = wF * clamp(0.5 + (B / tf - abs(q.y)) / aa, 0.0, 1.0)
    * clamp(0.5 + (af + A) * d.y / (tf * F * aa), 0.0, 1.0);
  float covI = (1.0 - wF) * clamp(0.5 + (B / ti - abs(q.y)) / aa, 0.0, 1.0)
    * clamp(0.5 + (A - ai) * d.x / (ti * F * aa), 0.0, 1.0);
  vec4 colF = covF > 0.0 ? wallColor(lf, false, vertical, s) : vec4(0.0);
  vec4 colI = covI > 0.0 ? wallColor(li, true, vertical, s) : vec4(0.0);
  colF.rgb *= shadeF;
  colI.rgb *= shadeI;

  vec4 bg = premultiply(background);
  float cov = covF + covI;
  if (cov < 1.0) {
    float tb = min(B / max(abs(q.y), 1e-6), min(tf, ti));
    vec2 fl = cam + tb * d;
    float edgeB = cornerShadow(F - fl.y, size) + cornerShadow(A - fl.x, size);
    bg.rgb *= 1.0 - 0.5 * shadow * min(edgeB, 1.0);
  }
  vec4 col = colF * covF + colI * covI + bg * (1.0 - cov);
  return col.a > 0.0 ? vec4(col.rgb / col.a, col.a) : vec4(0.0);
}
    """),
    PUZZLE_CUBE("puzzlecube", "Puzzle Cube", "3D", """
// Author: gre
// License: MIT
// Description: The frame becomes the face of a twisty cube puzzle: dark gaps open between its cubies, then whole columns and rows of cubies turn a quarter turn around the cube one after another in 3D, each bringing the incoming image from the cube's side to the front, until the gaps close on the incoming image
// Tags: 3d, rotate, grid

// @range(2, 8, 1) Number of cubies along each side of the face
const int size = 3;
// @range(0, 0.05) Width of the gaps between the cubies, as a part of the frame's height
const float gap = 0.012;
// @range(0, 1) How much the turning sides darken away from the light, and the shadows inside the cube
const float shading = 0.6;
// @color Color of the cubies' body, seen in the gaps, on their inner sides and around the cube
const vec4 background = vec4(0.04, 0.04, 0.05, 1.0);

const float PI = 3.141592653589793;
// delay between the turns of a group, as a part of a turn
const float STAGGER = 0.45;
const float EDGE = 0.0012;

float gridSize() {
  return float(size < 2 ? 2 : (size > 8 ? 8 : size));
}

// the turns run in 3 groups, one after the other: the even columns, the even rows (counted from the top),
// then the odd columns; the turns of a group overlap
float groupLength(float m) {
  return m > 0.0 ? 1.0 + (m - 1.0) * STAGGER : 0.0;
}

// the time in turn units, and the length of the groups of even and odd slices
vec3 timeline(float n) {
  float lenEven = groupLength(floor((n + 1.0) * 0.5));
  float lenOdd = groupLength(floor(n * 0.5));
  float u = clamp((progress - 0.05) / 0.85, 0.0, 1.0) * (2.0 * lenEven + lenOdd);
  return vec3(u, lenEven, lenOdd);
}

// the turn of a column (isCol) or of a row, 0 at rest to 1 turned
float turnTime(vec3 tl, bool isCol, float idx, float n) {
  float k = isCol ? idx : n - 1.0 - idx;
  bool odd = mod(k, 2.0) > 0.5;
  // the odd rows never turn: the columns already brought the incoming image there
  if (odd && !isCol) return 0.0;
  float start = (odd ? 2.0 * tl.y : (isCol ? 0.0 : tl.y)) + floor(k * 0.5) * STAGGER;
  return clamp(tl.x - start, 0.0, 1.0);
}

// the turn's direction: +1 brings the side of the cube at higher coordinates to the front
float turnDir(bool isCol, float idx) {
  return mod(idx + (isCol ? 0.0 : 1.0), 2.0) < 0.5 ? 1.0 : -1.0;
}

// eased angle, landing with a little speed left like a click
float turnAngle(float t) {
  return 0.5 * PI * mix(t, t * t * (3.0 - 2.0 * t), 0.8);
}

// 1 on the cubies' faces, 0 in the gaps, at the point fp of the face (frame heights)
float faceMask(vec2 fp, float n, float g) {
  if (g <= 0.0) return 1.0;
  vec2 cell = vec2(ratio, 1.0) / n;
  vec2 c = fp / cell;
  vec2 r = floor(c + 0.5);
  // distance to the nearest cubie edge inside the face (the face's own border has no gap)
  vec2 d = abs(c - r) * cell;
  d.x = (r.x < 0.5 || r.x > n - 0.5) ? 1.0 : d.x;
  d.y = (r.y < 0.5 || r.y > n - 0.5) ? 1.0 : d.y;
  float e = min(EDGE, 0.5 * g);
  return smoothstep(0.5 * g - e, 0.5 * g + e, min(d.x, d.y));
}

bool isDone(vec3 tl, vec2 fp, float n) {
  vec2 cell = clamp(floor(fp / (vec2(ratio, 1.0) / n)), 0.0, n - 1.0);
  return turnTime(tl, true, cell.x, n) >= 1.0 || turnTime(tl, false, cell.y, n) >= 1.0;
}

vec4 sticker(vec2 fp, bool incoming, float light, float n, float g) {
  vec2 uv = clamp(fp / vec2(ratio, 1.0), 0.0, 1.0);
  vec4 img = incoming ? getToColor(uv) : getFromColor(uv);
  vec4 body = vec4(background.rgb * light, background.a);
  return mix(body, vec4(img.rgb * light, img.a), faceMask(fp, n, g));
}

// brightness of a face of normal nrm (across the slices, along the turn, depth) in the turn's space, 1 facing the viewer
float lighting(vec3 nrm, bool isCol) {
  vec3 l = normalize(vec3(-0.35, 0.55, 1.0));
  if (isCol) l = l.yxz;
  return 1.0 - shading * (1.0 - clamp(dot(nrm, l) / l.z, 0.0, 1.0));
}

vec2 rot(vec2 v, float a) {
  float c = cos(a), s = sin(a);
  return vec2(c * v.x - s * v.y, s * v.x + c * v.y);
}

// casts the ray (o, d), in the turn's space (across the slices, along the turn, depth), onto the slice
// [a0, a0 + w] turned by the angle a around the middle of the cube (a square section of side S):
// returns the ray's parameter at the hit (or -1), the face hit (0 front, 1 back, 2 and 3 the sides
// at higher and lower coordinates along the turn at rest, 4 the slice's ends), and the point hit
// (across the slices, and across the face, -1 to 1)
vec4 sliceHit(vec3 o, vec3 d, float a0, float w, float S, float a) {
  vec2 lo = rot(o.yz - vec2(0.5 * S, -0.5 * S), -a);
  vec2 ld = rot(d.yz, -a);
  ld = vec2(abs(ld.x) < 1e-6 ? 1e-6 : ld.x, abs(ld.y) < 1e-6 ? 1e-6 : ld.y);
  float dx = abs(d.x) < 1e-6 ? 1e-6 : d.x;
  vec3 t1 = vec3((a0 - o.x) / dx, (-0.5 * S - lo) / ld);
  vec3 t2 = vec3((a0 + w - o.x) / dx, (0.5 * S - lo) / ld);
  vec3 tn = min(t1, t2);
  vec3 tf = max(t1, t2);
  float tNear = max(tn.x, max(tn.y, tn.z));
  float tFar = min(tf.x, min(tf.y, tf.z));
  if (tNear > tFar || tNear <= 0.0) return vec4(-1.0);
  vec2 q = (lo + tNear * ld) / (0.5 * S);
  float across = o.x + tNear * d.x;
  if (tn.x >= tn.y && tn.x >= tn.z) return vec4(tNear, 4.0, across, sign(-dx));
  if (tn.y > tn.z) return vec4(tNear, ld.x < 0.0 ? 2.0 : 3.0, across, q.y);
  return vec4(tNear, ld.y < 0.0 ? 0.0 : 1.0, across, q.x);
}

vec4 sliceColor(vec4 hit, vec3 tl, bool isCol, float a, float dir, float S, float n, float g) {
  float f = hit.y;
  if (f > 3.5) return vec4(background.rgb * lighting(vec3(hit.w, 0.0, 0.0), isCol), background.a);
  vec2 nl = f < 0.5 ? vec2(0.0, 1.0) : f < 1.5 ? vec2(0.0, -1.0) : f < 2.5 ? vec2(1.0, 0.0) : vec2(-1.0, 0.0);
  float light = lighting(vec3(0.0, rot(nl, a)), isCol);
  // the front shows what the cubies showed before this turn, the side that comes to the front
  // shows the incoming image where it lands
  bool front = f < 0.5;
  bool coming = nl.x * dir > 0.5;
  if (!front && !coming) return vec4(background.rgb * light, background.a);
  // on the side coming to the front, the point across lands at -dir times its depth
  float r = 0.5 * S * (1.0 + (front ? hit.w : -dir * hit.w));
  vec2 fp = isCol ? vec2(hit.z, r) : vec2(r, hit.z);
  return sticker(fp, coming || isDone(tl, fp, n), light, n, g);
}

vec4 transition(vec2 uv) {
  float n = gridSize();
  vec3 tl = timeline(n);
  float g = gap * smoothstep(0.0, 0.1, progress) * (1.0 - smoothstep(0.9, 1.0, progress));
  vec2 P = vec2(uv.x * ratio, uv.y);

  // the turns going on are of columns or of rows, never both
  bool isCol = tl.x < tl.y || tl.x >= 2.0 * tl.y;
  // the turn's space: (across the slices, along the turn, depth toward the viewer);
  // a column turns around the horizontal axis through the middle of the cube, a row around the vertical one
  float w = (isCol ? ratio : 1.0) / n;
  float S = isCol ? 1.0 : ratio;
  vec2 pp = isCol ? P : P.yx;
  vec3 o = vec3(isCol ? vec2(0.5 * ratio, 0.5) : vec2(0.5, 0.5 * ratio), 1.2 + 0.6 * max(ratio, 1.0));
  // the ray reaches the face (z = 0) at t = 1
  vec3 d = vec3(pp, 0.0) - o;

  float k0 = clamp(floor(pp.x / w), 0.0, n - 1.0);
  float t0 = turnTime(tl, isCol, k0, n);

  float nearest = 1.0;
  vec4 color;
  if (t0 <= 0.0 || t0 >= 1.0) {
    color = isDone(tl, P, n) ? getToColor(uv) : getFromColor(uv);
    color = mix(background, color, faceMask(P, n, g));
    for (int j = -1; j <= 1; j += 2) {
      float k = k0 + float(j);
      if (k < 0.0 || k > n - 1.0) continue;
      float tk = turnTime(tl, isCol, k, n);
      if (tk <= 0.0 || tk >= 1.0) continue;
      float dist = abs(pp.x - (k + 0.5) * w) - 0.5 * w;
      color.rgb *= 1.0 - 0.5 * shading * sin(2.0 * turnAngle(tk)) * exp(-dist / (0.2 * w));
    }
  } else {
    float tw = abs(d.x) < 1e-6 ? 1e6 : (d.x < 0.0 ? k0 * w - o.x : (k0 + 1.0) * w - o.x) / d.x;
    float tb = (o.z + S) / -d.z;
    nearest = min(tw, tb);
    float along = o.y + nearest * d.y;
    float depth = (o.z + nearest * d.z) / -S;
    float light = tw < tb ? lighting(vec3(-sign(d.x), 0.0, 0.0), isCol) : 1.0;
    light *= 1.0 - shading * (0.5 + 0.4 * clamp(depth, 0.0, 1.0));
    color = along < 0.0 || along > S ? background : vec4(background.rgb * light, background.a);
  }

  for (int j = -1; j <= 1; j++) {
    float k = k0 + float(j);
    if (k < 0.0 || k > n - 1.0) continue;
    float tk = turnTime(tl, isCol, k, n);
    if (tk <= 0.0 || tk >= 1.0) continue;
    float dir = turnDir(isCol, k);
    float a = dir * turnAngle(tk);
    vec4 hit = sliceHit(o, d, k * w, w, S, a);
    if (hit.x > 0.0 && hit.x < nearest) {
      nearest = hit.x;
      color = sliceColor(hit, tl, isCol, a, dir, S, n, g);
    }
  }
  return color;
}
    """),
    BOOK_FLIP("bookflip", "Book Flip", "3D", """
// Author: hong
// License: MIT
// Description: The right half of the outgoing image is a book page that turns over from right to left on the spine at the middle of the frame, curling near its free edge, its back bringing the left half of the incoming image
// Tags: page, flip, 3d
// Preview: 0.45

// @range(0, 1) Strength of the perspective: the page grows as it lifts toward the viewer
const float perspective = 0.5;
// @range(0, 1) How much the page darkens as it turns away from the light, and the shadows it casts
const float shading = 0.6;
// @range(0, 1) How much the page bends near its free edge, which trails behind as it turns
const float curl = 0.5;

const float PI = 3.141592653589793;
const float EDGE = 0.0015;
const float CURL_PART = 0.45;
// direction of the light, in (x, height toward the viewer)
const vec2 LIGHT = vec2(-0.447214, 0.894427);

float cross2(vec2 a, vec2 b) {
  return a.x * b.y - a.y * b.x;
}

// the page's angle, 0 lying on the right to PI lying on the left: eased, but never at rest
float pageAngle() {
  float p = clamp(progress, 0.0, 1.0);
  return PI * p * (0.35 + p * (1.95 - 1.3 * p));
}

// The page is seen in a cross-section across the spine, in (x, height toward the viewer) from the spine:
// a straight part at angle a from the spine, then, when k is not 0, an arc of curvature k centered on c up to its free edge,
// extruded along y. Returns the nearest point of the page hit by the ray from eye along dir:
// (ray length, distance along the page, angle there), with a negative ray length when it is missed.
vec3 hitPage(vec2 eye, vec2 dir, float a, float k, float straight, vec2 c, float w) {
  vec3 best = vec3(-1.0, 0.0, 0.0);
  vec2 d = vec2(cos(a), sin(a));
  float den = cross2(d, dir);
  if (abs(den) > 1e-7) {
    float u = cross2(eye, dir) / den;
    float t = cross2(eye, d) / den;
    if (t > 0.0 && u >= 0.0 && u <= straight) best = vec3(t, u, a);
  }
  if (k != 0.0) {
    float r = 1.0 / k;
    vec2 oc = eye - c;
    float qa = dot(dir, dir);
    float qb = dot(oc, dir);
    float disc = qb * qb - qa * (dot(oc, oc) - r * r);
    if (disc >= 0.0) {
      float sq = sqrt(disc);
      for (int i = 0; i < 2; i++) {
        float t = (-qb + (i == 0 ? -sq : sq)) / qa;
        if (t > 0.0 && (best.x < 0.0 || t < best.x)) {
          // (sin(b), -cos(b)) where b is the angle of the page at that point
          vec2 v = (oc + t * dir) * k;
          float db = atan(v.x, -v.y) - a;
          db -= 2.0 * PI * floor((db + PI) / (2.0 * PI));
          float s = db / k;
          if (s >= 0.0 && s <= w - straight) best = vec3(t, straight + s, a + db);
        }
      }
    }
  }
  return best;
}

vec2 curlPoint(vec2 c, float k, float b) {
  return c + vec2(sin(b), -cos(b)) / k;
}

vec4 transition (vec2 uv) {
  float a = pageAngle();
  float lift = sin(a);
  float w = 0.5 * ratio;
  float x = uv.x * ratio - w;
  float dist = w * (1.0 + 1.5 / max(perspective, 0.01));
  vec2 eye = vec2(0.0, dist);
  vec2 dir = vec2(x, -dist);

  vec2 d = vec2(cos(a), sin(a));
  float k = -clamp(curl, 0.0, 1.0) * lift / (CURL_PART * w);
  if (abs(k) * CURL_PART * w <= 1e-4) k = 0.0;
  float straight = k != 0.0 ? (1.0 - CURL_PART) * w : w;
  vec2 c = straight * d + vec2(-d.y, d.x) / (k != 0.0 ? k : 1.0);
  vec2 bend = straight * d;
  vec2 middle = k != 0.0 ? curlPoint(c, k, a + 0.5 * k * (w - straight)) : bend;
  vec2 edge = k != 0.0 ? curlPoint(c, k, a + k * (w - straight)) : bend;

  // anti-aliased edges, only once the page has left the frame's plane, so that it covers it exactly at both ends
  float aa = EDGE * min(20.0 * lift, 1.0);
  vec4 img = vec4(0.0);
  float m = 0.0;
  vec3 hit = hitPage(eye, dir, a, k, straight, c, w);
  if (hit.x > 0.0) {
    float t = hit.x;
    float u = hit.y;
    float b = hit.z;
    vec2 pt = eye + t * dir;
    float y = clamp(0.5 + (uv.y - 0.5) * t, 0.0, 1.0);
    float edgeX = edge.x * dist / max(dist - edge.y, 1e-4);
    m = aa > 0.0 && u > (k != 0.0 ? straight : 0.5 * w) ? clamp(abs(x - edgeX) / aa, 0.0, 1.0) : 1.0;
    vec2 normal = vec2(-sin(b), cos(b));
    bool front = dot(normal, eye - pt) > 0.0;
    img = front
      ? getFromColor(vec2(clamp(w + u, w, ratio) / ratio, y))
      : getToColor(vec2(clamp(w - u, 0.0, w) / ratio, y));
    float diffuse = max(dot(front ? normal : -normal, LIGHT), 0.0) / LIGHT.y;
    float shade = mix(1.0, 0.25 + 0.75 * diffuse, shading);
    shade *= 1.0 - 0.35 * shading * lift * exp(-u / (0.04 * w));
    img.rgb *= shade;
    if (m >= 1.0) return img;
  }

  vec4 color = x < 0.0 ? getFromColor(uv) : getToColor(uv);
  vec2 toEdge = edge - vec2(x, 0.0);
  float cosEdge = toEdge.x / max(length(toEdge), 1e-6);
  float blocked = 0.5 * abs((x < 0.0 ? 1.0 : -1.0) - cosEdge);
  float shadow = blocked * blocked * (3.0 - 2.0 * blocked);
  float slope = -LIGHT.x / LIGHT.y;
  vec3 reach = vec3(bend.x, middle.x, edge.x) + slope * vec3(bend.y, middle.y, edge.y);
  float lo = min(0.0, min(reach.x, min(reach.y, reach.z)));
  float hi = max(0.0, max(reach.x, max(reach.y, reach.z)));
  float soft = max(0.25 * edge.y, 1e-5);
  shadow = max(0.5 * shadow, 0.85 * clamp(min(x - lo, hi - x) / soft + 0.5, 0.0, 1.0) * min(4.0 * lift, 1.0));
  color.rgb *= 1.0 - shading * shadow;
  return mix(color, img, m);
}
    """),
    SIMPLE_FLIP("simpleflip", "Simple Flip", "3D", """
// Author: nwoeanhinnogaehr
// License: MIT
// Description: The outgoing image flips around the vertical axis into the incoming one
// Tags: flip, horizontal
// Ported from https://gist.github.com/nwoeanhinnogaehr/408045772d255df97520

vec4 transition(vec2 uv) {
  vec2 q = uv;
  uv.x = (uv.x - 0.5) / abs(progress - 0.5) * 0.5 + 0.5;
  vec4 a = getFromColor(uv);
  vec4 b = getToColor(uv);
  // Transparent beside the flipping image
  return mix(a, b, step(0.5, progress)) * step(abs(q.x - 0.5), abs(progress - 0.5));
}
    """),
    CYLINDER_ROLL("cylinderroll", "Cylinder Roll", "3D", """
// Author: gre
// License: MIT
// Description: The frame wraps around a drum that rolls up, the outgoing image turning away over its top in a motion blur and the incoming one coming around from below and unrolling flat
// Tags: 3d, roll, motion-blur, vertical, chromatic
// Preview: 0.6

// @range(0, 1) How much the frame wraps around the drum
const float curvature = 0.8;
// @range(0, 1) Length of the motion blur at full speed
const float blur = 0.5;
// @range(0, 1) How much the drum darkens as it turns away
const float shading = 0.6;
// @range(0, 1) Amount of RGB split along the roll, growing with speed
const float chroma = 0.5;
// @param Roll downward instead, the incoming image coming around from above
const bool downward = false;

const int SAMPLES = 24;
// the half angle of the drum seen in the frame height, at full curvature
const float MAX_ANGLE = 1.1;
// distance from the camera to the drum's axis, in drum radii
const float DIST = 2.6;
// how much the horizontal lines arc away from the middle, per frame height squared
const float ARC = 0.12;

float hash(vec2 c) {
  vec2 q = fract(c * vec2(0.1031, 0.1030));
  q += dot(q, q.yx + 33.33);
  return fract((q.x + q.y) * q.x);
}

float fold(float v) {
  return 1.0 - abs(1.0 - mod(v, 2.0));
}

vec4 strip(float x, float v) {
  if (downward ? v > 1.0 : v < 0.0) {
    return getToColor(vec2(x, fold(downward ? v - 1.0 : v + 1.0)));
  }
  return getFromColor(vec2(x, fold(v)));
}

// angle on the drum seen at the projected height c (the drum has a radius of 1)
float angleAt(float c) {
  c = clamp(c, -0.98 / sqrt(DIST * DIST - 1.0), 0.98 / sqrt(DIST * DIST - 1.0));
  return asin(c * DIST / sqrt(1.0 + c * c)) - atan(c);
}

vec4 transition(vec2 uv) {
  float p = progress;
  float h = 1.0 - abs(2.0 * p - 1.0);
  float e = 0.5 * h * (0.1 + 0.9 * h * h);
  float roll = p < 0.5 ? e : 1.0 - e;
  float h3 = h * h * h;
  float peak = h3 * h3;

  float bend = curvature * (p < 0.5 ? h * (2.0 - h) : h * h * (3.0 - 2.0 * h));
  float phi = MAX_ANGLE * bend + 1e-4;
  float arcK = ARC * bend;
  float edgeY = sin(phi) / (DIST - cos(phi));

  vec2 n = 2.0 * uv - 1.0;
  float xr = n.x * ratio;
  float yn = n.y * (1.0 + arcK * xr * xr);
  float theta = angleAt(yn * edgeY);
  // nearer parts of the drum look wider: the drum is made wide enough to fill the frame's corners
  float thetaCorner = angleAt((1.0 + arcK * ratio * ratio) * edgeY);
  float width = (DIST - 1.0) / (DIST - cos(theta));
  float zoom = (DIST - cos(thetaCorner)) / (DIST - 1.0);
  float x = 0.5 + 0.5 * n.x / (zoom * width);
  float facing = (DIST * cos(theta) - 1.0)
    / sqrt(1.0 + DIST * DIST - 2.0 * DIST * cos(theta)) ;
  float light = mix(1.0, clamp(facing, 0.0, 1.0), shading);

  // position on the strip (the frame height when flat), rolling the outgoing image away
  float v = 0.5 * (theta / phi + 1.0) + (downward ? roll : -roll);
  float len = 0.5 * blur * peak;
  float split = chroma * peak;
  float jitter = hash(uv * 1000.0);
  vec3 color = vec3(0.0);
  vec3 weight = vec3(0.0);
  float alpha = 0.0;
  for (int i = 0; i < SAMPLES; i++) {
    float t = (float(i) + jitter) / float(SAMPLES) - 0.5;
    vec4 img = strip(x, v + t * len);
    vec3 w = vec3(max(1.0 - 4.0 * split * t, 0.0), 1.0, max(1.0 + 4.0 * split * t, 0.0));
    color += img.rgb * img.a * w;
    weight += img.a * w;
    alpha += img.a;
  }
  color = color / max(weight, vec3(1e-5));
  return vec4(color * light, alpha / float(SAMPLES));
}
    """),
    WHIP_PAN("whippan", "Whip Pan", "Motion", """
// Author: gre
// License: MIT
// Description: A fast camera pan that streaks both images with motion blur, the incoming one arriving from the opposite side
// Tags: slide, motion-blur, directional

// @param Direction in which the images move
// @range(0, 1) Length of the motion blur at full speed
const float blur = 0.4;

const int SAMPLES = 24;

// The panned strip: the outgoing image, then the incoming one behind it
vec4 strip(vec2 q, vec2 d) {
  vec2 qt = q + d;
  // which side of the seam between the two images (works for diagonals too)
  if (dot(q - 0.5, -d) < 0.5 * dot(d, d)) {
    return getFromColor(clamp(q, 0.0, 1.0));
  }
  return getToColor(clamp(qt, 0.0, 1.0));
}

float rand(vec2 co) {
  return fract(sin(dot(co, vec2(12.9898, 78.233))) * 43758.5453);
}

vec4 transition(vec2 uv) {
  vec2 d = sign(direction);
  float p = progress;
  float h = 1.0 - abs(2.0 * p - 1.0); // 0 at both ends, 1 in the middle
  // mostly cubic, with a bit of linear so that it starts moving at once
  float e = 0.5 * h * (0.1 + 0.9 * h * h);
  float pos = p < 0.5 ? e : 1.0 - e;
  float len = blur * h * (0.1 + 2.7 * h * h) / 2.8; // follows the speed

  vec2 q = uv - d * pos;
  // average along the motion, jittered to hide the sample steps
  float jitter = rand(uv);
  vec3 color = vec3(0.0);
  float alpha = 0.0;
  for (int i = 0; i < SAMPLES; i++) {
    float t = (float(i) + jitter) / float(SAMPLES) - 0.5;
    vec4 c = strip(q + d * t * len, d);
    color += c.rgb * c.a;
    alpha += c.a;
  }
  return vec4(color / max(alpha, 1e-5), alpha / float(SAMPLES));
}
    """),
    WHIP_SPIN("whipspin", "Whip Spin", "Motion", """
// Author: gre
// License: MIT
// Description: The camera rolls faster and faster around the center of the frame, streaking the outgoing image in a spin blur, then the incoming one takes over mid-spin and slows to a stop
// Tags: rotate, motion-blur, spin

// @range(-3, 3) Total rotation, in turns, split between the two images (negative turns clockwise)
const float turns = 1.0;
// @range(0, 1) Length of the motion blur along the spin
const float blur = 0.5;
// @range(0, 1) How much the color channels split apart as the spin speeds up
const float chroma = 0.6;
// @range(0, 1) How much the camera zooms in at the fastest point
const float zoom = 0.25;

const float PI = 3.141592653589793;
const int SAMPLES = 24;

float hash(vec2 p) {
  vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
  p3 += dot(p3, p3.yzx + 33.33);
  return fract((p3.x + p3.y) * p3.z);
}

vec2 mirror(vec2 v) {
  vec2 m = mod(v, 2.0);
  return mix(m, 2.0 - m, step(1.0, m));
}

// the camera's roll angle at time t: the outgoing image speeds up until the middle,
// then the incoming one, already turning, slows down to rest
float rollAngle(float t) {
  float halfTurn = PI * turns;
  if (t < 0.5) {
    float x = 2.0 * t;
    return halfTurn * x * x * x;
  }
  float x = 2.0 - 2.0 * t;
  return -halfTurn * x * x * x;
}

vec4 transition(vec2 uv) {
  float p = progress;
  float h = 1.0 - abs(2.0 * p - 1.0); // 0 at both ends, 1 at the cut
  float shutter = blur * 0.1 * h;
  float scale = 1.0 + zoom * h * h * h;
  vec2 q = (uv - 0.5) * vec2(ratio, 1.0);
  float jitter = hash(uv * vec2(ratio, 1.0) * 731.0);
  vec3 color = vec3(0.0);
  vec3 weight = vec3(0.0);
  float alpha = 0.0;
  for (int i = 0; i < SAMPLES; i++) {
    float s = (float(i) + jitter) / float(SAMPLES) - 0.5;
    float t = clamp(p + s * shutter, 0.0, 1.0);
    float a = rollAngle(t);
    float c = cos(a), sn = sin(a);
    vec2 r = vec2(c * q.x + sn * q.y, -sn * q.x + c * q.y) / scale;
    vec2 suv = mirror(r / vec2(ratio, 1.0) + 0.5);
    vec4 col = t < 0.5 ? getFromColor(suv) : getToColor(suv);
    // red trails behind and blue leads along the arc: the channels split with the speed
    vec3 w = max(vec3(1.0 - 4.0 * chroma * s, 1.0, 1.0 + 4.0 * chroma * s), 0.0);
    color += col.rgb * col.a * w;
    weight += col.a * w;
    alpha += col.a;
  }
  return vec4(color / max(weight, vec3(1e-5)), alpha / float(SAMPLES));
}
    """),
    WHIP_TILT("whiptilt", "Whip Tilt", "Motion", """
// Author: gre
// License: MIT
// Description: The camera tilts fast from the outgoing image to the incoming one, set edge to edge at an angle above it, streaking both in perspective with a vertical motion blur
// Tags: 3d, rotate, motion-blur, vertical

// @param Tilt the camera down to an incoming image below instead of above
const bool down = false;
// @range(0, 1) Length of the motion blur along the tilt
const float blur = 0.5;
// @range(0, 1) How much the color channels split apart as the tilt speeds up
const float chroma = 0.5;
// @range(0, 1) Strength of the perspective (field of view of the camera)
const float perspective = 0.7;

const float PI = 3.141592653589793;
const int SAMPLES = 24;

float hash(vec2 p) {
  vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
  p3 += dot(p3, p3.yzx + 33.33);
  return fract((p3.x + p3.y) * p3.z);
}

// fold the coordinates back into the image, only a safety at the far edges
vec2 mirror(vec2 v) {
  vec2 m = mod(v, 2.0);
  return mix(m, 2.0 - m, step(1.0, m));
}

// how far the camera has tilted at time t, from 0 to 1: slow start, whip in the middle, slow landing
float tilt(float t) {
  float h = 1.0 - abs(2.0 * t - 1.0);
  float e = 0.5 * h * h * h * h;
  return t < 0.5 ? e : 1.0 - e;
}

vec4 transition(vec2 uv) {
  float p = progress;
  float h = 1.0 - abs(2.0 * p - 1.0); // 0 at both ends, 1 in the middle
  float shutter = blur * 0.25 * h * h;
  // the images are two faces of a drum around the camera, each filling the frame from the
  // middle: they meet edge to edge at the angle of the field of view, which the camera turns by
  float halfFov = mix(15.0, 45.0, perspective) * PI / 180.0;
  float dist = 0.5 / tan(halfFov);
  vec2 q = (uv - 0.5) * vec2(ratio, 1.0);
  if (down) q.y = -q.y;
  float jitter = hash(uv * vec2(ratio, 1.0) * 731.0);
  vec3 color = vec3(0.0);
  vec3 weight = vec3(0.0);
  float alpha = 0.0;
  for (int i = 0; i < SAMPLES; i++) {
    float s = (float(i) + jitter) / float(SAMPLES) - 0.5;
    float t = clamp(p + s * shutter, 0.0, 1.0);
    float a = 2.0 * halfFov * tilt(t);
    // zoom in just enough that the faces always cover the frame, wherever their edge is
    vec2 r = q * cos(halfFov) / cos(halfFov - a);
    float c0 = cos(a), s0 = sin(a);
    vec2 d0 = vec2(r.y * c0 + dist * s0, dist * c0 - r.y * s0);
    float b = a - 2.0 * halfFov;
    float c1 = cos(b), s1 = sin(b);
    vec2 d1 = vec2(r.y * c1 + dist * s1, dist * c1 - r.y * s1);
    // the ray leaves the drum through the nearest face
    bool incoming = d1.y > d0.y;
    vec2 d = incoming ? d1 : d0;
    vec2 hit = dist / d.y * vec2(r.x, d.x);
    if (down) hit.y = -hit.y;
    vec2 suv = mirror(hit / vec2(ratio, 1.0) + 0.5);
    vec4 col = incoming ? getToColor(suv) : getFromColor(suv);
    // red trails behind and blue leads along the motion: the channels split with the speed
    vec3 w = max(vec3(1.0 - 4.0 * chroma * s, 1.0, 1.0 + 4.0 * chroma * s), 0.0);
    color += col.rgb * col.a * w;
    weight += col.a * w;
    alpha += col.a;
  }
  return vec4(color / max(weight, vec3(1e-5)), alpha / float(SAMPLES));
}
    """),
    BOUNCE("bounce", "Bounce", "Motion", """
// Author: Adrian Purser
// License: MIT
// Description: The outgoing image drops out of the frame with a few bounces, revealing the incoming one
// Tags: bounce, slide, vertical, shadow

// @color Color of the shadow cast on the incoming image
const vec4 shadow_colour = vec4(0.0, 0.0, 0.0, 0.6);
// @range(0.01, 0.5) Height of the shadow, relative to the image height
const float shadow_height = 0.075;
// @range(1, 10, 1) Number of bounces before settling
const float bounces = 3.0;

const float PI = 3.14159265358;

vec4 transition (vec2 uv) {
  float time = progress;
  float stime = sin(time * PI / 2.);
  float phase = time * PI * bounces;
  float y = (abs(cos(phase))) * (1.0 - stime);
  float d = uv.y - y;
  vec4 to = getToColor(uv);
  return mix(
    mix(
      to,
      vec4(shadow_colour.rgb, 1.0), // shadow_colour.a is in the amount: the shadow darkens, it does not make the image transparent
      step(d, shadow_height) * (1. - mix(
        ((d / shadow_height) * shadow_colour.a) + (1.0 - shadow_colour.a),
        1.0,
        smoothstep(0.95, 1., progress)
      )) * to.a // cast on the incoming image, not on its transparent areas
    ),
    getFromColor(vec2(uv.x, uv.y + (1.0 - y))),
    step(d, 0.0)
  );
}
    """),
    CAMERA_SHAKE("camerashake", "Camera Shake", "Motion", """
// Author: gre
// License: MIT
// Description: The camera jolts violently in random directions, with motion blur and color fringes along each jolt; the cut happens at the peak of the shake, which then settles on the incoming image
// Tags: shake, camera, motion-blur, chromatic, impact
// Preview: 0.5

// @range(0, 1) How far the camera jolts (and rolls) at the peak of the shake
const float strength = 0.5;
// @range(4, 32) Number of jolts over the transition
const float jolts = 12.0;
// @range(0, 1) Length of the motion blur along each jolt
const float blur = 0.5;
// @range(0, 1) How far the color channels split apart along each jolt
const float split = 0.5;

const int TAPS = 10;

float hash12(vec2 v) {
  vec3 v3 = fract(vec3(v.xyx) * 0.1031);
  v3 += dot(v3, v3.yzx + 33.33);
  return fract((v3.x + v3.y) * v3.z);
}

vec2 mirror(vec2 v) {
  return 1.0 - abs(1.0 - mod(v, 2.0));
}

// the camera position at jolt key k: offset (x, y) and roll, each in -1..1
vec3 jolt(float k) {
  float a = 2.4 * k + 1.2 * hash12(vec2(k, 11.0));
  float m = 0.55 + 0.45 * hash12(vec2(k, 23.0));
  return vec3(m * cos(a), m * sin(a), 2.0 * hash12(vec2(k, 37.0)) - 1.0);
}

float envelope(float t) {
  float h = clamp(1.6 * (1.0 - abs(2.0 * t - 1.0)), 0.0, 1.0);
  return h * h * (3.0 - 2.0 * h);
}

// the image seen by the camera at time t (in progress units), premultiplied
vec4 shot(vec2 uv, float t, bool incoming) {
  float env = envelope(t);
  // a key every 1/jolts, one of them exactly at the cut
  float s = (t - 0.5) * jolts;
  float k = floor(s);
  float g = 1.0 - (s - k);
  float e = 1.0 - g * g * g;
  vec3 j = mix(jolt(k), jolt(k + 1.0), e) * env;
  float omax = 0.14 * strength * env;
  float rmax = 0.07 * strength * env;
  vec2 off = j.xy * omax;
  float roll = j.z * rmax;
  // zoom in just enough that the frame edges never show, for any offset and roll up to these
  float zoom = (cos(rmax) + sin(rmax) * max(ratio, 1.0 / ratio)) / (1.0 - 2.0 * omax);
  vec2 q = (uv - 0.5) * vec2(ratio, 1.0);
  q = mat2(cos(roll), sin(roll), -sin(roll), cos(roll)) * q / zoom;
  vec2 p = mirror(q / vec2(ratio, 1.0) + 0.5 + off);
  vec4 c = incoming ? getToColor(p) : getFromColor(p);
  return vec4(c.rgb * c.a, c.a);
}

vec4 transition(vec2 uv) {
  float open = envelope(progress);
  float shutter = 0.8 * blur / jolts * open;
  float lag = 0.2 * split / jolts * open;
  vec2 sumR = vec2(0.0);
  vec2 sumG = vec2(0.0);
  vec2 sumB = vec2(0.0);
  float wsum = 0.0;
  for (int i = 0; i < TAPS; i++) {
    float u = (float(i) + 0.5) / float(TAPS) - 0.5;
    float t = progress + u * shutter;
    float w = 1.0 - 1.4 * abs(u);
    // the cut happens during the exposure: the channels of a tap show the same image
    bool incoming = t >= 0.5;
    vec4 r = shot(uv, t + lag, incoming);
    vec4 c = shot(uv, t, incoming);
    vec4 b = shot(uv, t - lag, incoming);
    sumR += w * r.ra;
    sumG += w * c.ga;
    sumB += w * b.ba;
    wsum += w;
  }
  float alpha = (sumR.y + sumG.y + sumB.y) / (3.0 * wsum);
  if (alpha <= 0.0) return vec4(0.0);
  vec3 color = vec3(
    sumR.x / max(sumR.y, 1e-5),
    sumG.x / max(sumG.y, 1e-5),
    sumB.x / max(sumB.y, 1e-5)
  );
  return vec4(color, alpha);
}
    """),
    POP_IN("popin", "Pop In", "Motion", """
// Author: gre
// License: MIT
// Description: The incoming image pops in as a rounded card over the outgoing one, with an elastic overshoot: too big, a bit small, then it settles into the full frame as its corners square off
// Tags: pop, scale, zoom, elastic, bounce, shadow
// Preview: 0.15

// @param Point of the frame the incoming image pops from
const vec2 center = vec2(0.5, 0.5);
// @range(0, 1.5) How far the card overshoots (too big, then a bit small) before it settles
const float bounce = 1.0;
// @range(0, 0.5) Corner radius of the card while it pops, relative to its shorter side
const float corner = 0.12;
// @range(0, 1) Darkness of the drop shadow the card casts on the outgoing image
const float shadow = 0.5;

const float PI = 3.141592653589793;

float roundedBox(vec2 p, vec2 b, float r) {
  vec2 q = abs(p) - b + r;
  return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

vec4 transition(vec2 uv) {
  float t = progress;
  // scale of the card: an ease-out, plus a damped spring that overshoots and lands exactly at t = 1
  float easeOut = 1.0 - (1.0 - t) * (1.0 - t) * (1.0 - t);
  float spring = 1.0 - exp(-1.5 * t) * cos(2.5 * PI * t) * (1.0 - t);
  float s = mix(easeOut, spring, bounce);

  vec2 asp = vec2(ratio, 1.0);
  float side = min(ratio, 1.0);
  vec2 cardCenter = center + (0.5 - center) * s;
  vec2 halfSize = 0.5 * s * asp;
  float r = corner * s * side * (1.0 - t);
  float aa = 0.002;
  // the edge is pushed out by one antialiasing width, so at t = 1 the card covers the whole frame
  float d = roundedBox((uv - cardCenter) * asp, halfSize, r) - aa;
  float cover = clamp(0.5 - d / aa, 0.0, 1.0) * smoothstep(0.0, 0.08, t);

  float k = min(s, 1.0) * side;
  float blur = 0.05 * k + 1e-4;
  vec2 offset = vec2(0.0, -0.03 * k);
  float ds = roundedBox((uv - cardCenter - offset) * asp, halfSize, r);
  float shade = shadow * (1.0 - smoothstep(-blur, blur, ds)) * smoothstep(0.0, 0.15, t);

  vec4 a = getFromColor(uv);
  // the shadow darkens the outgoing image, it does not change its alpha (no shadow on transparent areas)
  a.rgb *= 1.0 - shade;
  // clamped: only the antialiased rim, one pixel or two outside the card, reads past the edge
  vec4 b = getToColor(clamp((uv - center) / max(s, 1e-4) + center, 0.0, 1.0));
  vec4 c = mix(vec4(a.rgb * a.a, a.a), vec4(b.rgb * b.a, b.a), cover);
  return c.a > 0.0 ? vec4(c.rgb / c.a, c.a) : vec4(0.0);
}
    """),
    SPINNING_TOP("spinningtop", "Spinning Top", "Motion", """
// Author: gre
// License: MIT
// Description: The outgoing image curls round into a spinning top standing on its point, which whirls faster and faster with its picture streaking round it, wobbles, then skitters off out of the frame, uncovering the incoming image under its shadow
// Tags: 3d, spin, curl, shadow

// @range(0, 1) Lean of the wobble while the top spins
const float wobble = 0.5;
// @range(2, 12) Turns of the top before it leaves
const float turns = 7.0;

const float PI = 3.14159265;
const float CAM = 3.0;
const float GROUND = 0.07;

float a1, c1, rMax, hSheet, spin, tilt, prec, wRow;
vec3 shift;

// radius of the top along its height, 0 at the point, 1 at the belly, then a shoulder into the stem
float profile(float v) {
  v = clamp(v, 0.0, 1.0);
  float s = min(v / 0.6, 1.0);
  return max(mix(1.0 - pow(1.0 - s, 1.6), 0.08, smoothstep(0.58, 0.85, v)), 0.02);
}

// the point and the stem narrow ahead of the belly so the half-curled sheet doesn't read as a jar
float widthAt(float v) {
  float e = clamp(abs(v - 0.6) / 0.6, 0.0, 1.0);
  return mix(1.0, 2.0 * PI * rMax * profile(v) / ratio, 1.0 - pow(1.0 - a1, 1.0 + 3.0 * e));
}

// atan(q.x, q.y) with comparisons for the quadrant: some backends turn atan(-0.0, y) into -pi, and a series
// for small angles, where their atan is too coarse once scaled by the bend radius
float angleOf(vec2 q) {
  vec2 a = abs(q);
  float b;
  if (a.x < 0.25 * a.y) {
    float w = a.x / a.y;
    float w2 = w * w;
    b = w * (1.0 - w2 * (1.0 / 3.0 - w2 * (0.2 - w2 / 7.0)));
  } else if (a.x < a.y) {
    b = atan(a.x / a.y);
  } else {
    b = 0.5 * PI - atan(a.y / max(a.x, 1e-9));
  }
  if (q.y < 0.0) b = PI - b;
  return q.x < 0.0 ? -b : b;
}

vec3 rotY(vec3 p, float a) {
  float c = cos(a), s = sin(a);
  return vec3(c * p.x + s * p.z, p.y, -s * p.x + c * p.z);
}

// (arc along the row, height on the sheet 0..1, distance to the sheet)
vec3 unbend(vec3 p) {
  float base = -0.5 + GROUND * a1;
  vec3 apex = vec3(0.0, base, -rMax * a1);
  vec3 q = rotY(p - shift - apex, -prec);
  float c = cos(tilt), s = sin(tilt);
  q.xy = mat2(c, -s, s, c) * q.xy;
  q = rotY(q, prec + spin) + apex;
  float v = (q.y - base) / hSheet;
  wRow = widthAt(v);
  float k = c1 * 2.0 * PI / (ratio * wRow);
  float zf = -a1 * rMax * (1.0 - profile(v));
  // radial distance overestimates the true one by up to the steepest slope of the profile
  float sl = a1 * rMax * 5.2 / hSheet;
  float lip = inversesqrt(1.0 + sl * sl);
  if (k < 1e-3) return vec3(q.x, v, (q.z - zf) * lip);
  float R = 1.0 / k;
  vec2 d = vec2(q.x, q.z - zf + R);
  return vec3(angleOf(d) * R, v, (length(d) - R) * lip);
}

float sdf(vec3 p) {
  vec3 u = unbend(p);
  vec2 o = max(abs(u.xy - vec2(0.0, 0.5)) - vec2(0.5 * ratio * wRow, 0.5), 0.0) * vec2(1.0, hSheet);
  return length(vec3(o, u.z));
}

// once the row is closed, both sides of the seam fade to the same colour
vec4 sheet(float s, float v) {
  float o = s < 0.5 ? s + 1.0 : s - 1.0;
  float m = 0.5 * (1.0 - smoothstep(0.0, 0.05, min(s, 1.0 - s))) * smoothstep(0.9, 1.0, c1);
  vec2 inset = vec2(0.004 * m, 0.0);
  return mix(
    getFromColor(clamp(vec2(s, v), inset, 1.0 - inset)),
    getFromColor(clamp(vec2(o, v), inset, 1.0 - inset)), m);
}

vec4 transition(vec2 uv) {
  float t = progress;
  a1 = smoothstep(0.0, 0.3, t);
  c1 = min(1.0, 1.06 * a1);
  float a2 = smoothstep(0.2, 0.75, t);
  float a3 = smoothstep(0.6, 1.0, t);
  // sized from the shorter side so a portrait frame still gives a squat top
  rMax = 0.27 * min(1.0, 1.4 * ratio);
  hSheet = mix(1.0, 2.6 * rMax, a1);
  spin = turns * 2.0 * PI * a2 * a2 + 8.0 * a3;
  float x2 = clamp((t - 0.2) / 0.55, 0.0, 1.0);
  float x3 = clamp((t - 0.6) / 0.4, 0.0, 1.0);
  float da2 = 6.0 * x2 * (1.0 - x2) / 0.55;
  float da3 = 6.0 * x3 * (1.0 - x3) / 0.4;
  float omega = turns * 4.0 * PI * a2 * da2 + 8.0 * da3;
  prec = 9.0 * a2 * a2 + 3.0 * a3;
  tilt = wobble * 0.3 * a2 * a2 * (1.0 - a3) + 0.45 * a3 * a3;
  float hop = 0.05 * abs(sin(a3 * 3.0 * PI)) * (1.0 - a3);
  shift = vec3(a3 * a3 * (0.5 * ratio + 2.5 * rMax + 0.5), hop, 0.0);

  // any eye position leaves the flat frame exact; a raised one looks down onto the shoulder
  vec3 ro = vec3(0.0, 1.1, CAM);
  vec3 rd = normalize(vec3((uv - 0.5) * vec2(ratio, 1.0), 0.0) - ro);
  float hd = (CAM - 0.6) / -rd.z;
  float hEnd = (CAM + 1.2) / -rd.z;
  float minD = 1e3;
  bool hit = false;
  for (int i = 0; i < 100; i++) {
    float d = sdf(ro + rd * hd);
    minD = min(minD, d);
    if (d < 4e-4) { hit = true; break; }
    hd += d * 0.9;
    if (hd > hEnd) break;
  }

  vec4 bg = getToColor(uv);
  float shadowAmt = a1 * (1.0 - a3);
  vec3 foot = vec3(shift.x, -0.5 + GROUND * a1, -rMax);
  vec2 fs = (ro + (foot - ro) * (CAM / (CAM - foot.z))).xy;
  vec2 fd = ((uv - 0.5) * vec2(ratio, 1.0) - fs - vec2(0.5 * rMax, 0.0)) / vec2(rMax * 1.4, 0.04);
  float contact = exp(-dot(fd, fd)) / (1.0 + 20.0 * shift.y);
  bg.rgb *= 1.0 - (0.25 * (1.0 - smoothstep(0.0, 0.08, minD)) + 0.5 * contact) * shadowAmt;
  if (!hit) return bg;
  // converge past the loose march tolerance so every backend lands on the same texel
  for (int j = 0; j < 3; j++) hd += sdf(ro + rd * hd);

  vec3 p = ro + rd * hd;
  vec3 u = unbend(p);
  float w = wRow;
  vec2 e = vec2(1e-3, 0.0);
  vec3 n = normalize(vec3(
    unbend(p + e.xyy).z - unbend(p - e.xyy).z,
    unbend(p + e.yxy).z - unbend(p - e.yxy).z,
    unbend(p + e.yyx).z - unbend(p - e.yyx).z));
  bool front = dot(n, rd) < 0.0;
  if (!front) n = -n;
  float s0 = u.x / (ratio * w) + 0.5;
  // a trail behind each point, brightest at its head, so the spin reads in a still frame
  float blur = min(omega / (2.0 * PI) * 0.012, 0.4) * smoothstep(0.9, 1.0, c1);
  vec4 c = vec4(0.0);
  float tw = 0.0;
  for (int j = 0; j < 12; j++) {
    float f = float(j) / 11.0;
    float wt = 1.0 - 0.8 * f;
    float s = s0 - blur * f;
    s = s < 0.0 ? s + 1.0 : s;
    c += sheet(s, u.y) * wt;
    tw += wt;
    if (blur == 0.0) break;
  }
  c /= tw;
  vec3 L = normalize(vec3(-0.5, 0.7, 1.0));
  float diff = max(dot(n, L), 0.0);
  float spec = pow(max(dot(reflect(-L, n), -rd), 0.0), 24.0);
  float shade = mix(1.0, 0.45 + 0.7 * diff, a1);
  if (front) c.rgb = c.rgb * shade + 0.35 * spec * a1 * c.a;
  else c.rgb *= 0.35 * shade;
  float aa = 1.5 / 200.0;
  float ex = mix(1.0, smoothstep(0.0, aa, 0.5 * ratio * w - abs(u.x)), c1 * (1.0 - c1) * 4.0);
  float ey = mix(1.0, smoothstep(0.0, aa / hSheet, 0.5 - abs(u.y - 0.5)), min(a1 * 4.0, 1.0));
  return mix(bg, c, min(ex, ey));
}
    """),
    RING_SPIN("ringspin", "Ring Spin", "Motion", """
// Author: gre
// License: MIT
// Description: The frame is cut into concentric rings that spin like the dials of a combination lock, in alternating directions and blurred with speed, one after another from the center outward; each ring overshoots a little and locks into place on the incoming image
// Tags: rotate, circle, rings, motion-blur

// @range(2, 12, 1) Number of rings, from the center to the farthest corner
const int rings = 6;
// @param Square rings, like nested frames, instead of round ones
const bool square = false;
// @range(1, 3, 1) Full turns made by each ring
const int turns = 1;
// @range(0, 0.8) Delay between the first ring and the last one, as a part of the transition
const float stagger = 0.5;
// @range(0, 1) Amount of angular motion blur while the rings spin fast
const float blur = 0.6;
// @range(0, 1) Size of the overshoot when a ring locks
const float settle = 0.5;

const float PI = 3.141592653589793;
// part of a ring's time spent overshooting and coming back
const float SETTLE = 0.2;
// half width of the gaps between the rings, width of their rims and of the anti-aliased edges, in frame heights
const float GAP = 0.0035;
const float RIM = 0.012;
const float EDGE = 0.0015;

vec2 mirrorUV(vec2 v) {
  return 1.0 - abs(1.0 - mod(v, 2.0));
}

vec2 rotate(vec2 v, float a) {
  float c = cos(a), s = sin(a);
  return vec2(c * v.x + s * v.y, c * v.y - s * v.x);
}

// the delay between two rings, kept shorter than the time a ring moves so that the motion never pauses
float ringDelay(float n) {
  float m = max(n - 1.0, 1.0);
  return min(clamp(stagger, 0.0, 0.8) / m, 0.7 / (1.0 + 0.7 * m));
}

// local time of ring i: 0 until it starts, 1 once it is locked
float ringTime(float i, float n) {
  float d = ringDelay(n);
  return progress >= 1.0 ? 1.0 : clamp((progress - d * i) / (1.0 - d * (n - 1.0)), 0.0, 1.0);
}

float activity(float i, float n) {
  float t = ringTime(i, n);
  return smoothstep(0.0, 0.08, t) * (1.0 - smoothstep(0.88, 1.0, t));
}

// the ring's angle at its time t: it speeds up, reaches `total` a little fast, overshoots and springs back
float spin(float t, float total) {
  float amp = 0.1 * settle * sign(total);
  float stopT = 1.0 - SETTLE;
  // speed at the stop, matched with the start of the overshoot
  float v1 = amp * PI * stopT / (total * SETTLE);
  float u = clamp(t / stopT, 0.0, 1.0);
  float b = clamp((t - stopT) / SETTLE, 0.0, 1.0);
  return total * (u * u * (3.0 - 2.0 * u) + v1 * (u * u * u - u * u)) + amp * sin(PI * b) * (1.0 - b) * (1.0 - b);
}

vec4 transition(vec2 uv) {
  vec2 aspect = vec2(ratio, 1.0);
  vec2 c = (uv - 0.5) * aspect;
  float r = square ? max(abs(c.x), abs(c.y)) : length(c);
  float n = clamp(float(rings), 1.0, 12.0);
  float w = (square ? 0.5 * max(ratio, 1.0) : length(0.5 * aspect)) / n;
  float f = r / w;
  float i = min(floor(f), n - 1.0);
  float t = ringTime(i, n);

  vec4 col;
  if (t <= 0.0) col = getFromColor(uv);
  else if (t >= 1.0) col = getToColor(uv);
  else {
    float total = 2.0 * PI * max(float(turns), 1.0) * (mod(i, 2.0) < 0.5 ? 1.0 : -1.0);
    float a = spin(t, total);
    // angular speed per unit of progress, without the small overshoot; the blur spans what the ring
    // travels in about a frame, at most a short arc so that the 8 taps stay close together
    float u = min(t / (1.0 - SETTLE), 1.0);
    float omega = abs(total) * 6.0 * u * (1.0 - u) / ((1.0 - SETTLE) * (1.0 - ringDelay(n) * (n - 1.0)));
    float span = blur * min(omega * 0.015, 0.1 / max(r, 0.01));
    // the incoming image takes over at full speed, hidden by the blur; the whole turns bring it back upright
    float m = smoothstep(0.3, 0.5, t);
    col = vec4(0.0);
    float ws = 0.0;
    for (int k = 0; k < 8; k++) {
      float x = float(k) / 7.0 - 0.5;
      vec2 q = mirrorUV(rotate(c, a + span * x) / aspect + 0.5);
      vec4 s = mix(getFromColor(q), getToColor(q), m);
      col += (1.0 - abs(x)) * s;
      ws += 1.0 - abs(x);
    }
    col /= ws;
  }

  float bj = clamp(floor(f + 0.5), 1.0, max(n - 1.0, 1.0));
  float act = n > 1.5 ? max(activity(bj - 1.0, n), activity(bj, n)) : 0.0;
  float d = (f - bj) * w;
  vec2 nr = square ? (abs(c.x) > abs(c.y) ? vec2(sign(c.x), 0.0) : vec2(0.0, sign(c.y))) : c / max(r, 1e-4);
  // the outer ring's inner rim faces the center, the inner ring's outer rim faces away from it
  float light = -sign(d) * dot(nr, vec2(-0.6, 0.8)) * (1.0 - smoothstep(GAP, GAP + RIM, abs(d))) * act;
  col.rgb = light > 0.0 ? mix(col.rgb, vec3(col.a), 0.35 * light) : col.rgb * (1.0 + 0.45 * light);
  col.rgb *= 1.0 - 0.85 * act * (1.0 - smoothstep(GAP - EDGE, GAP + EDGE, abs(d)));
  return col;
}
    """),
    LIGHT_RAYS("lightrays", "Light Rays", "Light", """
// Author: gre
// License: MIT
// Description: Shafts of light burst from the highlights of the outgoing image and stream outward from a slowly drifting center; at their peak the incoming image takes over and its own rays shrink back into its highlights
// Tags: light, glow, rays, radial
// Preview: 0.5

// @param Point the rays stream away from, at the middle of the transition
const vec2 center = vec2(0.5, 0.6);
// @range(0, 0.5) How far the center drifts during the transition, from left to right
const float drift = 0.15;
// @range(0, 1) Length of the rays at the peak, as a fraction of their distance to the center
const float reach = 0.6;
// @range(0, 0.8) Brightness above which the image casts rays
const float threshold = 0.65;
// @range(0, 4) Brightness of the rays
const float intensity = 1.5;
// @color Tint of the rays, toward their ends
const vec3 tint = vec3(1.0, 0.82, 0.55);

const int TAPS = 20;
const float SHAFTS = 23.0;
const float PI = 3.141592653589793;

float hash12(vec2 v) {
  vec3 v3 = fract(vec3(v.xyx) * 0.1031);
  v3 += dot(v3, v3.yzx + 33.33);
  return fract((v3.x + v3.y) * v3.z);
}

// smooth noise around the center, wrapping over a full turn (t in 0..1)
float shaftNoise(float t, float n, float seed) {
  float x = t * n;
  float i = floor(x);
  float f = x - i;
  float a = hash12(vec2(mod(i, n), seed));
  float b = hash12(vec2(mod(i + 1.0, n), seed));
  return mix(a, b, f * f * (3.0 - 2.0 * f));
}

vec2 mirror(vec2 v) {
  return 1.0 - abs(1.0 - mod(v, 2.0));
}

vec3 glow(vec4 c, float knee) {
  float lum = dot(c.rgb, vec3(0.2126, 0.7152, 0.0722));
  return c.rgb * c.a * smoothstep(knee, knee + 0.2, lum);
}

vec3 light(vec2 st, float knee, float m) {
  if (m <= 0.0) return glow(getFromColor(st), knee);
  if (m >= 1.0) return glow(getToColor(st), knee);
  return mix(glow(getFromColor(st), knee), glow(getToColor(st), knee), m);
}

vec4 transition(vec2 uv) {
  float p = progress;
  float amount = p < 0.5 ? smoothstep(0.0, 0.5, p) : 1.0 - smoothstep(0.5, 1.0, p);
  float peak = amount * amount * amount;
  float m = smoothstep(0.46, 0.54, p);
  vec4 fromColor = getFromColor(uv);
  vec4 toColor = getToColor(uv);
  if (amount <= 0.0) return m < 0.5 ? fromColor : toColor;

  vec2 origin = center + vec2(drift * (p - 0.5), 0.0);
  float len = reach * amount;
  float knee = mix(threshold, 0.75 * threshold, peak);
  // a small shift of the taps, under their spacing, blends them into smooth shafts;
  // hashed by integer cell so that every GPU computes the same shift
  float jitter = hash12(floor(uv * vec2(ratio, 1.0) * 997.0));

  vec3 rays = vec3(0.0);
  float total = 0.0;
  for (int i = 0; i < TAPS; i++) {
    float s = (float(i) + jitter) / float(TAPS);
    float w = exp(-2.0 * s);
    vec3 hue = mix(vec3(1.0), tint, smoothstep(0.0, 0.6, s));
    rays += w * hue * light(mirror(mix(uv, origin, s * len)), knee, m);
    total += w;
  }
  vec2 d = (uv - origin) * vec2(ratio, 1.0);
  // atan is undefined at the center itself
  float turn = length(d) > 1e-6 ? atan(d.y, d.x) / (2.0 * PI) + 0.5 : 0.0;
  float shafts = 0.6 * shaftNoise(fract(turn + 0.03 * p), SHAFTS, 1.0) + 0.4 * shaftNoise(fract(turn - 0.05 * p), 2.0 * SHAFTS + 1.0, 7.0);
  // merged back into a soft glow close to the center, where the shafts would meet in a point
  rays *= mix(1.0, mix(0.2, 1.6, smoothstep(0.15, 0.85, shafts)), smoothstep(0.0, 0.3, length(d)));
  rays *= intensity * amount * (1.0 + 3.0 * peak) / total;
  // compressed, so that bright areas never flatten into white
  rays = 0.9 * (1.0 - exp(-rays));

  // the image stays sharp, with a slight lift at the peak; the rays are screened on top and add nothing to its alpha
  vec4 c = mix(vec4(fromColor.rgb * fromColor.a, fromColor.a), vec4(toColor.rgb * toColor.a, toColor.a), m);
  if (c.a <= 0.0) return vec4(0.0);
  vec3 base = min(c.rgb / c.a * (1.0 + 0.2 * peak), 1.0);
  return vec4(base + rays - base * rays, c.a);
}
    """),
    LIGHT_STREAKS("lightstreaks", "Light Streaks", "Light", """
// Author: gre
// License: MIT
// Description: The highlights of the outgoing image flare into long horizontal (or vertical) lens streaks while it smears with motion blur; at the peak the incoming image takes over and its streaks shrink back into its highlights as it sharpens
// Tags: light, flare, motion-blur, glow

// @range(0, 2) Length of the streaks at the peak, in frame widths
const float reach = 0.6;
// @range(0, 1) Brightness above which the image flares
const float threshold = 0.7;
// @range(0, 4) Brightness of the streaks
const float intensity = 1.5;
// @color Tint of the streaks, toward their ends
const vec3 tint = vec3(0.45, 0.7, 1.0);
// @range(0, 0.5) Length of the motion blur at the peak
const float blur = 0.1;
// @param Streak and smear vertically instead
const bool vertical = false;

const int BLUR_TAPS = 6;
// taps on each side of a streak, spaced further and further apart along its falloff
const int STREAK_TAPS = 11;

float hash12(vec2 v) {
  vec3 v3 = fract(vec3(v.xyx) * 0.1031);
  v3 += dot(v3, v3.yzx + 33.33);
  return fract((v3.x + v3.y) * v3.z);
}

vec2 mirror(vec2 v) {
  return 1.0 - abs(1.0 - mod(v, 2.0));
}

vec4 frame(vec2 st, float m) {
  if (m <= 0.0) return getFromColor(st);
  if (m >= 1.0) return getToColor(st);
  return mix(getFromColor(st), getToColor(st), m);
}

vec3 glow(vec4 c, float knee) {
  float lum = dot(c.rgb, vec3(0.2126, 0.7152, 0.0722));
  return c.rgb * c.a * smoothstep(knee, knee + 0.2, lum);
}

// one image only, for the blur and streak taps: during the switch, every other tap reads each image
vec4 light(vec2 st, float m, bool incoming) {
  if (m <= 0.0) return getFromColor(st);
  if (m >= 1.0) return getToColor(st);
  return incoming ? getToColor(st) : getFromColor(st);
}

float lightWeight(float m, bool incoming) {
  if (m <= 0.0 || m >= 1.0) return 1.0;
  return incoming ? 2.0 * m : 2.0 * (1.0 - m);
}

vec4 transition(vec2 uv) {
  float p = progress;
  // eased in on the outgoing side, and quickly out after the switch so the incoming image lands sharp
  float amount = p < 0.5 ? smoothstep(0.0, 0.5, p) : pow(2.0 - 2.0 * p, 3.0);
  float peak = amount * amount * amount;
  float m = smoothstep(0.44, 0.56, p);
  vec2 axis = vertical ? vec2(0.0, 1.0) : vec2(1.0, 0.0);
  // a small shift of the taps, under their spacing, blends their copies into a smooth smear;
  // hashed by integer cell so that every GPU computes the same shift
  float jitter = hash12(floor(uv * vec2(ratio, 1.0) * 997.0)) - 0.5;

  float smear = blur * amount;
  vec3 base = vec3(0.0);
  float alpha = 0.0;
  float total = 0.0;
  for (int i = 0; i < BLUR_TAPS; i++) {
    float t = (float(i) + 0.5 + jitter) / float(BLUR_TAPS) - 0.5;
    float w = 1.0 - abs(t);
    total += w;
    bool incoming = mod(float(i), 2.0) > 0.5;
    w *= lightWeight(m, incoming);
    vec4 c = light(mirror(uv + axis * t * smear), m, incoming);
    base += w * c.rgb * c.a;
    alpha += w * c.a;
  }
  base /= total;
  alpha /= total;

  float falloff = 0.25 * reach * amount;
  float knee = mix(threshold, 0.8 * threshold, peak);
  vec3 streak = glow(frame(uv, m), knee);
  float weights = 1.0;
  for (int k = 1; k <= STREAK_TAPS; k++) {
    float d = exp(0.14 * (float(k) + 0.8 * jitter)) - 1.0;
    float span = 0.14 * (d + 1.0);
    vec3 hue = mix(vec3(1.0), tint, smoothstep(0.0, 0.8, d));
    hue *= exp(-d * vec3(0.6, 0.2, -0.15));
    float w = exp(-d) * span * 4.0;
    bool incoming = mod(float(k), 2.0) > 0.5;
    vec4 ahead = light(mirror(uv + axis * d * falloff), m, incoming);
    vec4 behind = light(mirror(uv - axis * d * falloff), m, !incoming);
    streak += w * hue * (glow(ahead, knee) * lightWeight(m, incoming) + glow(behind, knee) * lightWeight(m, !incoming));
    weights += 2.0 * w;
  }
  streak *= intensity * amount * (0.6 + 2.4 * peak) * 2.0 / weights;
  // compressed, so that bright skies never flatten into white
  streak = 0.85 * (1.0 - exp(-streak));

  base = min(base * (1.0 + 0.2 * peak), vec3(alpha));
  vec3 color = base + streak - base * streak;
  float a = alpha + max(streak.r, max(streak.g, streak.b)) * (1.0 - alpha);
  return vec4(clamp(color / max(a, 1e-5), 0.0, 1.0), a);
}
    """),
    SPOTLIGHT_WIPE("spotlightwipe", "Spotlight Wipe", "Light", """
// Author: gre
// License: MIT
// Description: The stage lights go down on the outgoing image and a soft oval spotlight searches across it along a curved path, comes to rest and lights the incoming image inside it, then widens until the stage lights come back up on the incoming image
// Tags: light, spotlight, stage, iris, reveal
// Preview: 0.7

// @param Point where the spotlight comes to rest and opens from
const vec2 center = vec2(0.5, 0.5);
// @range(0.08, 0.45) Width of the spotlight while it searches, in frame heights
const float size = 0.3;
// @range(0, 1) How dark the stage gets around the spotlight
const float darkness = 0.85;
// @color Tint of the spotlight
const vec3 warmth = vec3(1.0, 0.93, 0.8);

// height of the oval over its width: a cone of light hitting a stage seen at an angle
const float FLAT = 0.72;
// distance to the spotlight's center, in oval radii, inside which the incoming image is fully lit
const float LIT = 0.74;

// a point of the curved path the spotlight searches along, from the lower left to its resting point
vec2 path(float t, vec2 c) {
  vec2 a = vec2(0.08, 0.3);
  vec2 b = vec2(0.35, 1.15);
  vec2 d = vec2(1.05, 0.95);
  float s = 1.0 - t;
  return s * s * s * a + 3.0 * s * s * t * b + 3.0 * s * t * t * d + t * t * t * c;
}

vec4 transition(vec2 uv) {
  vec2 asp = vec2(ratio, 1.0);
  float p = progress;

  // the spotlight slides along its path and eases to rest, its last few steps overlapping the start
  // of its widening so the motion never stops
  float t = clamp(p / 0.5, 0.0, 1.0);
  t = t * t * (3.0 - 2.0 * t);
  vec2 c = path(t, center);

  vec2 far = max(center, 1.0 - center) * asp;
  float full = length(vec2(far.x, far.y / FLAT)) / LIT;
  float g = smoothstep(0.44, 1.0, p);
  float radius = mix(0.5 * size, full, g * (0.3 + 0.7 * g));

  // distance to the spotlight's center, 1 on the oval's edge
  vec2 q = (uv - c) * asp;
  float r = length(vec2(q.x, q.y / FLAT)) / radius;

  float core = 1.0 - smoothstep(0.72, 1.08, r);
  float ring = (r - 0.9) / 0.09;
  float spot = max(core * (1.0 - 0.1 * r * r), 0.12 * (1.0 - smoothstep(0.9, 2.4, r))) + 0.16 * exp(-ring * ring);

  float s = darkness * smoothstep(0.0, 0.18, p) * (1.0 - smoothstep(0.72, 1.0, p));
  vec3 light = 1.0 - s + s * spot * warmth;

  float lit = smoothstep(0.42, 0.58, p) * (1.0 - smoothstep(LIT, 1.0, r));
  vec4 col = mix(getFromColor(uv), getToColor(uv), lit);
  return vec4(col.rgb * light, col.a);
}
    """),
    UNDULATING_BURN("undulatingburnout", "Undulating Burn", "Light", """
// License: MIT
// Author: pthrasher
// Description: A circle with a wavy edge burns out from the center to reveal the incoming image
// Tags: circle, burn, wipe
// adapted by gre from https://gist.github.com/pthrasher/8e6226b215548ba12734

// @param Softness of the edge
// @param Center of the circle
const vec2 center = vec2(0.5, 0.5);
// @color Color of the burning edge
const vec4 color = vec4(0.0, 0.0, 0.0, 1.0);

const float M_PI = 3.14159265358979323846;

float quadraticInOut(float t) {
  float p = 2.0 * t * t;
  return t < 0.5 ? p : -p + (4.0 * t) - 1.0;
}

float getGradient(float r, float dist) {
  float d = r - dist;
  return mix(
    smoothstep(-smoothness, 0.0, r - dist * (1.0 + smoothness)),
    -1.0 - step(0.005, d),
    step(-0.005, d) * step(d, 0.01)
  );
}

float getWave(vec2 p){
  vec2 _p = p - center;
  float rads = atan(_p.y, _p.x);
  float degs = degrees(rads) + 180.0;
  vec2 range = vec2(0.0, M_PI * 30.0);
  vec2 domain = vec2(0.0, 360.0);
  float ratio = (M_PI * 30.0) / 360.0;
  degs = degs * ratio;
  float x = progress;
  float magnitude = mix(0.02, 0.09, smoothstep(0.0, 1.0, x));
  float offset = mix(40.0, 30.0, smoothstep(0.0, 1.0, x));
  float ease_degs = quadraticInOut(sin(degs));
  float deg_wave_pos = (ease_degs * magnitude) * sin(x * offset);
  // The soft edge reaches `smoothness` beyond the radius and the burn band 0.005 inside it:
  // start the radius below both so nothing but the outgoing image shows at progress 0
  // (unchanged from progress 0.1 on).
  return x - max(smoothness, 0.01) * (1.0 - smoothstep(0.0, 0.1, x)) + deg_wave_pos;
}

vec4 transition(vec2 p) {
  float dist = distance(center, p);
  float m = getGradient(getWave(p), dist);
  vec4 cfrom = getFromColor(p);
  vec4 cto = getToColor(p);
  return mix(mix(cfrom, cto, m), mix(cfrom, color, 0.75), step(m, -2.0));
}
    """),
    GLITCH_BANDS("glitchbands", "Glitch Bands", "Stylized", """
// Author: Yoni Maltsman @friendlyspinach
// License: MIT
// Description: A crossfade with glitchy horizontal bands and color shifts
// Tags: glitch, blend



// @param Horizontal amplitude of the glitch
const float ampx = 1.0;
// @param Vertical amplitude of the glitch
const float ampy = 1.0;

vec4 transition (vec2 uv) {
  vec4 from = getFromColor(uv);
  vec4 to = getToColor(uv);
  float r = from.r;
  float g = from.g;
  float b = from.b;
  float sphere = r*r + g*g + b*b - 1.0; //3 to 1
  float spiralX = cos(sphere - uv.x/(progress + .01));
  float spiralY = sin(sphere - uv.y/(progress+.01));
  vec2 st = uv;
  st.x = fract(ampx*st.x*spiralX); //1 to 2
  st.y = fract(ampy*st.y*spiralY);
  vec2 diff = uv - st;
  from = getFromColor(uv + progress*diff);
  return mix(from, to, progress);
}
    """),
    GLITCH_FLICKER("glitchflicker", "Glitch Flicker", "Stylized", """
// Author: bread
// License: MIT
// Description: A flickering glitch with RGB offset, ghosting and scanlines that flashes back to the outgoing image
// Tags: glitch, flicker, chromatic, scanlines
// Preview: 0.15
// Drop_Zone_Flicker.glsl
const float frameRate = 24.0;
const float rgbOffset = 0.014;
const float blockAmount = 0.72;
const float ghostAmount = 0.62;
const float redCyan = 0.58;
const float scanline = 0.075;

float sat(float x) {
  return clamp(x, 0.0, 1.0);
}

float hash12(vec2 p) {
  p = fract(p * vec2(443.8975, 397.2973));
  p += dot(p, p.yx + 19.19);
  return fract(p.x * p.y);
}

vec2 safeUv(vec2 uv) {
  return clamp(uv, vec2(0.001), vec2(0.999));
}

// 24fps reference-matched reveal curve.
// Non-monotonic on purpose: the reference flashes back to the old clip.
float frameReveal(float f) {
  if (f < 0.5) return 0.00;
  if (f < 1.5) return 0.28;
  if (f < 2.5) return 0.43;
  if (f < 3.5) return 0.46;
  if (f < 4.5) return 0.38;
  if (f < 5.5) return 0.48;
  if (f < 6.5) return 0.26;
  if (f < 7.5) return 0.10;
  if (f < 8.5) return 0.00;
  if (f < 9.5) return 0.00;
  if (f < 10.5) return 0.30;
  if (f < 11.5) return 0.58;
  if (f < 12.5) return 1.00;
  if (f < 13.5) return 0.70;
  if (f < 14.5) return 0.42;
  if (f < 15.5) return 0.55;
  if (f < 16.5) return 0.72;
  if (f < 17.5) return 0.88;
  if (f < 18.5) return 0.34;
  if (f < 19.5) return 0.48;
  if (f < 20.5) return 0.56;
  if (f < 21.5) return 0.76;
  if (f < 22.5) return 0.93;
  return 1.00;
}

float frameGlitch(float f) {
  if (f < 0.5) return 0.00;
  if (f < 6.5) return 0.92;
  if (f < 10.5) return 0.38;
  if (f < 11.5) return 0.78;
  if (f < 12.5) return 0.12;
  if (f < 17.5) return 0.74;
  if (f < 22.5) return 0.88;
  if (f < 23.5) return 0.28;
  return 0.00;
}

vec4 chromaFrom(vec2 uv, float amt) {
  vec2 o = vec2(amt, 0.0);
  vec4 center = getFromColor(safeUv(uv));
  return vec4(
    getFromColor(safeUv(uv + o)).r,
    center.g,
    getFromColor(safeUv(uv - o)).b,
    center.a
  );
}

vec4 chromaTo(vec2 uv, float amt) {
  vec2 o = vec2(amt, 0.0);
  vec4 center = getToColor(safeUv(uv));
  return vec4(
    getToColor(safeUv(uv - o)).r,
    center.g,
    getToColor(safeUv(uv + o)).b,
    center.a
  );
}

float blockMask(vec2 uv, float f) {
  vec2 big = floor(uv * vec2(4.0, 2.0));
  vec2 small = floor(uv * vec2(8.0, 4.0));

  float wide = step(0.48, hash12(vec2(big.x, f * 1.37)));
  float chunks = step(0.56, hash12(small + vec2(f * 2.11, f * 0.73)));

  float verticalCut = smoothstep(
    -0.035,
    0.035,
    uv.x - mix(0.18, 0.78, hash12(vec2(f, 4.7)))
  );

  return sat(mix(wide, chunks, 0.38) * 0.72 + verticalCut * 0.28);
}

vec4 transition(vec2 uv) {
  float f = floor(progress * frameRate);
  // the 24-step tables are read in step with the frames, whatever frameRate is
  float step24 = f * 24.0 / max(frameRate, 1.0);
  float reveal = frameReveal(step24);
  float glitch = frameGlitch(step24) * (1.0 - smoothstep(0.96, 1.0, progress));

  float rnd = hash12(vec2(f, 9.13));
  vec2 jitter = vec2(
    (rnd - 0.5) * 0.042,
    (hash12(vec2(f, 2.71)) - 0.5) * 0.010
  ) * glitch;

  vec2 fromUv = safeUv(uv + jitter);
  vec2 toUv = safeUv(uv - jitter * 0.55);

  float block = blockMask(uv, f);
  float localReveal = sat(
    reveal +
    (block - 0.5) * blockAmount * glitch +
    (hash12(vec2(f, floor(uv.y * 9.0))) - 0.5) * 0.18 * glitch
  );

  localReveal = smoothstep(0.22, 0.78, localReveal);

  vec4 oldClip = chromaFrom(fromUv, rgbOffset * glitch);
  vec4 newClip = chromaTo(toUv, rgbOffset * glitch);

  vec4 color = mix(oldClip, newClip, localReveal);

  float leftWash = (1.0 - smoothstep(0.10, 0.78, uv.x)) * glitch;
  float cyanWash = smoothstep(0.08, 0.62, uv.x) * (1.0 - smoothstep(0.86, 1.0, uv.x)) * glitch;

  vec3 redGhost = oldClip.rgb * vec3(1.34, 0.42, 0.38);
  vec3 cyanGhost = newClip.rgb * vec3(0.48, 1.12, 1.24);

  color.rgb = mix(color.rgb, redGhost, leftWash * redCyan * 0.42);
  color.rgb = mix(color.rgb, cyanGhost, cyanWash * redCyan * 0.30);

  // Keeps the old circular "drop zone" visible as a translucent flash,
  // especially after the first full new-frame hit.
  float oldReturn = glitch * (1.0 - smoothstep(0.94, 1.0, reveal));
  oldReturn *= 0.18 + 0.52 * (1.0 - abs(localReveal - 0.5) * 2.0);
  color.rgb = mix(color.rgb, oldClip.rgb, oldReturn * ghostAmount);

  float lines = sin((uv.y + f * 0.017) * 1080.0);
  color.rgb += lines * scanline * glitch;

  float exposurePulse = (hash12(vec2(f, 12.4)) - 0.35) * 0.10 * glitch;
  color.rgb += exposurePulse;

  return vec4(sat(color.r), sat(color.g), sat(color.b), color.a);
}
    """),
    GLITCH_DISPLACE("glitchdisplace", "Glitch Displace", "Stylized", """
// Author: Matt DesLauriers
// License: MIT
// Description: Blocks of the image are displaced in a glitch that flashes into the incoming image
// Tags: glitch, displace

float random(vec2 co)
{
    float a = 12.9898;
    float b = 78.233;
    float c = 43758.5453;
    float dt= dot(co.xy ,vec2(a,b));
    float sn= mod(dt,3.14);
    return fract(sin(sn) * c);
}
float voronoi( in vec2 x ) {
    vec2 p = floor( x );
    vec2 f = fract( x );
    float res = 8.0;
    for( float j=-1.; j<=1.; j++ )
    for( float i=-1.; i<=1.; i++ ) {
        vec2  b = vec2( i, j );
        vec2  r = b - f + random( p + b );
        float d = dot( r, r );
        res = min( res, d );
    }
    return sqrt( res );
}

vec2 displace(vec4 tex, vec2 texCoord, float dotDepth, float textureDepth, float strength) {
    float b = voronoi(.003 * texCoord + 2.0);
    float g = voronoi(0.2 * texCoord);
    float r = voronoi(texCoord - 1.0);
    vec4 dt = tex * 1.0;
    vec4 dis = dt * dotDepth + 1.0 - tex * textureDepth;

    dis.x = dis.x - 1.0 + textureDepth*dotDepth;
    dis.y = dis.y - 1.0 + textureDepth*dotDepth;
    dis.x *= strength;
    dis.y *= strength;
    vec2 res_uv = texCoord ;
    res_uv.x = res_uv.x + dis.x - 0.0;
    res_uv.y = res_uv.y + dis.y;
    return res_uv;
}

float ease1(float t) {
  return t == 0.0 || t == 1.0
    ? t
    : t < 0.5
      ? +0.5 * pow(2.0, (20.0 * t) - 10.0)
      : -0.5 * pow(2.0, 10.0 - (t * 20.0)) + 1.0;
}
float ease2(float t) {
  return t == 1.0 ? t : 1.0 - pow(2.0, -10.0 * t);
}



vec4 transition(vec2 uv) {
  vec2 p = uv.xy / vec2(1.0).xy;
  vec4 color1 = getFromColor(p);
  vec4 color2 = getToColor(p);
  vec2 disp = displace(color1, p, 0.33, 0.7, 1.0-ease1(progress));
  vec2 disp2 = displace(color2, p, 0.33, 0.5, ease2(progress));
  vec4 dColor1 = getToColor(disp);
  vec4 dColor2 = getFromColor(disp2);
  float val = ease1(progress);
  vec3 gray = vec3(dot(min(dColor2, dColor1).rgb, vec3(0.299, 0.587, 0.114)));
  dColor2 = vec4(gray * 2.0, dColor2.a);
  color1 = mix(color1, dColor2, smoothstep(0.0, 0.5, progress));
  color2 = mix(color2, dColor1, smoothstep(1.0, 0.5, progress));
  return mix(color1, color2, val);
}
    """),
    KALEIDOSCOPE("kaleidoscope", "Kaleidoscope", "Stylized", """
// Author: nwoeanhinnogaehr
// License: MIT
// Description: A crossfade through a spinning kaleidoscope
// Tags: kaleidoscope, distort, blend

const float speed = 1.0;
const float angle = 1.0;
const float power = 1.5;

vec4 transition(vec2 uv) {
  vec2 p = uv.xy / vec2(1.0).xy;
  vec2 q = p;
  float t = pow(progress, power)*speed;
  p = p -0.5;
  for (int i = 0; i < 7; i++) {
    p = vec2(sin(t)*p.x + cos(t)*p.y, sin(t)*p.y - cos(t)*p.x);
    t += angle;
    p = abs(mod(p, 2.0) - 1.0);
  }
  abs(mod(p, 1.0));
  return mix(
    mix(getFromColor(q), getToColor(q), progress),
    mix(getFromColor(p), getToColor(p), progress), 1.0 - 2.0*abs(progress - 0.5));
}
    """),
    PIXEL_STRETCH("pixelstretch", "Pixel Stretch", "Stylized", """
// Author: gre
// License: MIT
// Description: A line sweeps across the frame and drags the outgoing image's pixels behind it as long streaks, which shorten as it goes and reveal the incoming image
// Tags: smear, streaks, directional, chromatic
// Preview: 0.6

// @param Direction in which the line sweeps
// @range(0, 1) Length of the streaks at the middle of the sweep, as a part of the frame
const float stretch = 0.45;
// @range(0, 1) Amount of RGB split along the streaks
const float chroma = 0.5;
// @range(0, 0.2) Softness of the line and of the streaks' ends, as a part of the frame
const float softness = 0.03;
// @range(0, 1) How much the streaks jitter, each row at its own length
const float jitter = 0.5;

float hash(float n) {
  n = fract(n * 0.1031);
  n *= n + 33.33;
  n *= n + n;
  return fract(n);
}

// smooth max with a compact support: exactly max(x, y) when they are k apart
float smax(float x, float y, float k) {
  float h = max(k - abs(x - y), 0.0) / k;
  return max(x, y) + h * h * k * 0.25;
}

// position s along the sweep (0 to 1 across the frame) to a frame coordinate
vec2 at(vec2 uv, float s0, float s, vec2 d, float ext) {
  return clamp(uv + d * (s - s0) * ext, 0.0, 1.0);
}

vec4 transition(vec2 uv) {
  vec2 d = normalize(direction + vec2(1e-6, 0.0));
  float ext = abs(d.x) + abs(d.y);
  float s = 0.5 + dot(uv - 0.5, d) / ext;
  // rows across the streaks (about one per pixel line), in frame heights
  vec2 n = vec2(-d.y, d.x);
  float t = dot((uv - 0.5) * vec2(ratio, 1.0), n);
  float row = floor(t * 540.0);
  float clump = floor(t * 60.0);
  float rnd = 0.6 * hash(row + 17.0) + 0.4 * hash(clump + 311.0);

  float p = progress;
  float k = softness + 1e-4;
  // the line starts and ends at rest just beyond the frame, past its soft edge, so both ends are exact;
  // it enters at once and slows down a little toward the end
  float margin = k + 0.002;
  float a = mix(-margin, 1.0 + margin, mix(p, p * p * (3.0 - 2.0 * p), 0.5));

  // the streaks are longest when the line crosses the middle and vanish as it reaches the edges,
  // so they never repeat the frame's own border (often dark, or letterboxing)
  float h = clamp(4.0 * a * (1.0 - a), 0.0, 1.0);
  float len = stretch * h * (1.0 - 0.6 * jitter * rnd);
  float split = 0.02 * chroma * h;

  // ahead of the line the outgoing image is intact; behind it, each pixel repeats the pixel at the line
  vec4 fr = getFromColor(at(uv, s, smax(s, a + split, k), d, ext));
  vec4 fg = getFromColor(at(uv, s, smax(s, a, k), d, ext));
  vec4 fb = getFromColor(at(uv, s, smax(s, a - split, k), d, ext));
  vec4 streak = vec4(fr.r, fg.g, fb.b, fg.a);
  float behind = step(s, a);
  streak.rgb *= 1.0 + 0.06 * jitter * h * (hash(row * 3.0 + 5.0) - 0.5) * behind;

  float w = smoothstep(len - k, len + k, a - s);
  return mix(streak, getToColor(uv), w);
}
    """),
    DOOM_MELT("doommelt", "Doom Melt", "Stylized", """
// Author: Zeh Fernando
// License: MIT
// Description: The outgoing image melts down in uneven columns, like the Doom screen wipe
// Tags: melt, columns, retro
// Preview: 0.15


// Number of total bars/columns
const int bars = 30;

// Multiplier for speed ratio. 0 = no variation when going down, higher = some elements go much faster
const float amplitude = 2.0;

// Further variations in speed. 0 = no noise, 1 = super noisy (ignore frequency)
const float noise = 0.1;

// Speed variation horizontally. the bigger the value, the shorter the waves
const float frequency = 0.5;

// How much the bars seem to "run" from the middle of the screen first (sticking to the sides). 0 = no drip, 1 = curved drip
const float dripScale = 0.5;


float rand(int num) {
  return fract(mod(float(num) * 67123.313, 12.0) * sin(float(num) * 10.3) * cos(float(num)));
}

float wave(int num) {
  float fn = float(num) * frequency * 0.1 * float(bars);
  return cos(fn * 0.5) * cos(fn * 0.13) * sin((fn+10.0) * 0.3) / 2.0 + 0.5;
}

float drip(int num) {
  return sin(float(num) / float(bars - 1) * 3.141592) * dripScale;
}

float pos(int num) {
  return (noise == 0.0 ? wave(num) : mix(wave(num), rand(num), noise)) + (dripScale == 0.0 ? 0.0 : drip(num));
}

vec4 transition(vec2 uv) {
  int bar = int(uv.x * (float(bars)));
  float scale = 1.0 + pos(bar) * amplitude;
  float phase = progress * scale;
  float posY = uv.y / vec2(1.0).y;
  vec2 p;
  vec4 c;
  if (phase + posY < 1.0) {
    p = vec2(uv.x, uv.y + mix(0.0, vec2(1.0).y, phase)) / vec2(1.0).xy;
    c = getFromColor(p);
  } else {
    p = uv.xy / vec2(1.0).xy;
    c = getToColor(p);
  }

  return c;
}
    """),
    WINDOW_BLINDS("windowblinds", "Window Blinds", "Stylized", """
// Author: Fabien Benetou
// License: MIT
// Description: A crossfade through horizontal window blinds
// Tags: blinds, stripes, blend

vec4 transition (vec2 uv) {
  float t = progress;
  
  if (mod(floor(uv.y*100.*progress),2.)==0.)
    t*=2.-.5;
  
  return mix(
    getFromColor(uv),
    getToColor(uv),
    mix(t, progress, smoothstep(0.8, 1.0, progress))
  );
}
    """),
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
