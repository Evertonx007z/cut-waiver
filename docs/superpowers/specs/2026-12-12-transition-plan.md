# Transition system plan

## Sources audited

- **gl-transitions.com** (live site is a JS app; the data ships in `gl-transitions.js`):
  482 named transitions, each with full GLSL, params (`paramsTypes`/`defaultParams`),
  tags, license (mostly MIT). Downloaded and parsed locally.
- **graden** reference (`.graden/.../Transitions.kt` + `ui/TransitionSheet.kt`):
  geometric `Look` transitions (alpha/translate/scale/rotate/clip) with live Canvas
  miniatures. Its picker UX (grouped grid, animated tiles, duration slider) is the model.

## Current state in Cut Weaver

`GLTransitionType` has 18 entries whose `glslCode` snippets are compiled by one wrapper
(`ShaderLib.transitionFragment`): uniforms `progress`, `smoothness`, `direction`,
helpers `getFromColor/getToColor`. Used identically by paused composite, playback
approximation note aside, and export. `GLTransitionEngine` is the CPU fallback with an
exhaustive `when` over the enum.

## Rules for porting a gl-transitions entry

1. GLSL must define `vec4 transition(vec2 uv)` and only use the wrapper contract:
   `progress`, `smoothness`, `direction`, `getFromColor`, `getToColor`.
2. Parameters are **baked to their gl-transitions defaults** as literals (the app exposes
   only duration + smoothness + direction today). Params that map naturally reuse the
   uniforms: any `float` softness param → `smoothness`; `direction` vec2 → `direction`.
3. No external textures, no `time` uniform, no ES 3.0 features, constant loop bounds.
4. License note kept in the enum comment (gl-transitions entries are MIT; author credited
   in the snippet header where present).

## The list (new entries to add)

Keeping the existing 18. New, grouped as in the panel:

### Dissolve
- **Crosshatch** (`Crosshatch`) — lines spreading from center.
- **Color Distance** (`ColorDistance`) — reveal by color closeness.
- **Fade Grayscale** (`FadeGrayscale`) — crossfade through grayscale.
- **Flash Fade** (`FlashFade`) — white flash mid-fade.
- **Overexposure** (`Overexposure`) — blow-out dissolve.

### Slide / Push
- **Parallax Push** (`ParallaxPush`) — push with depth offset.
- **Slide Away** (`SlideAwayRight`) — outgoing slides off, incoming stills in.
- **Stretch Slide** (`StretchSlide`) — edge-stretching slide.
- **Split Slide In** (`SplitSlideInHorizontal`) — splits slide in from sides.

### Wipe
- **Clock Wipe** (`ClockWipe`) — radial clock sweep.
- **Arrow Wipe** (`ArrowWipe`) — chevron edge.
- **Diamond Wipe** (`DiamondWipe`) — diamond mask.
- **Band Wipe** (`BandWipe`) — diagonal band.
- **Billow Wipe** (`BillowWipe`) — organic wavy edge.
- **Brush Wipe** (`BrushWipe`) — painted edge.
- **Rings Wipe** (`RingsWipe`) — concentric rings mask.
- **Bow Tie** (`BowTie`) / **Bow Tie Horizontal** (`BowTieHorizontal`).

### Iris / Shape
- **Circle Iris** (`CircleIris`) — expanding circle (vs existing CircleOpen).
- **Rectangle Iris** (`RectangleIris`) — expanding rounded rect.
- **Iris Fold** (`IrisFold`) — folding iris.
- **Honeycomb** (`HoneycombFill`) / **Hexagonalize** (`Hexagonalize`).

### Zoom / Lens
- **Simple Zoom** (`SimpleZoom`), **Simple Zoom Out** (`SimpleZoomOut`).
- **Dreamy Zoom** (`DreamyZoom`), **Zoom In Out** (`ZoomInOut`).
- **Lens Push** (`LensPush`).
- **Zoom Wipe** (`ZoomWipeLeft`).

### 3D
- **Inside Cube** (`InsideCube`), **Puzzle Cube** (`PuzzleCube`).
- **Book Flip** (`BookFlip`), **Simple Flip** (`SimpleFlip`).
- **Cylinder Roll** (`CylinderRoll`).

### Warp / Motion
- **Whip Pan** (`WhipPan`), **Whip Spin** (`WhipSpin`), **Whip Tilt** (`WhipTilt`).
- **Bounce** (`Bounce`), **Camera Shake** (`CameraShake`), **Pop In** (`PopIn`).
- **Spin Top** (`SpinningTop`), **Ring Spin** (`RingSpin`).

### Light
- **Light Rays**, **Light Streaks**, **Spotlight Wipe** (from Light family).
- **Film Burn** — already present as BURN; add **Undulating Burn Out** (`UndulatingBurnOut`).

### Stylized
- **Glitch Bands** (`GlitchBands`), **Glitch Flicker** (`GlitchFlicker`), **Glitch Displace** (`GlitchDisplace`).
- **Kaleidoscope** (`Kaleidoscope`), **Pixel Stretch** (`PixelStretch`).
- **Doom Melt** (`DoomMelt`), **Window Blinds** (`WindowBlinds`), ** venetian via WindowBlinds**.

Exact final set is whatever survives the compile-contract filter (no textures/time/extra
uniforms); entries that need textures or many custom uniforms are skipped and noted here.

## Panel previews

`GLTransitionInspectorPane` grid tiles become live miniatures, following graden:
- Two fixed photos (`transition_preview_a.jpg` → `transition_preview_b.jpg`, the user's
  assets) shaped by a geometric `Look` approximation of the transition type.
- Looping progress 0→1 (~1.9 s) via `rememberInfiniteTransition`.
- Category filter chips (All + categories), like graden.
- Selecting a tile applies immediately (existing behavior) and plays its loop.

Geometric approximation mapping lives in one place (`TransitionPreviewLook`):
fade/dissolve → alpha crossfade; wipes → clip rect/circle by progress; slide/push →
translations; zoom → scales; doorway/split → center-clip; cube/flip → horizontal
scale-squeeze; others → alpha + slight scale. The shader is still the source of truth
for paused/export; previews are labeled by the same names.

## Playback

During playback the two lane surfaces cannot run the transition shader; approximate with
the same `Look` geometry (alpha/translate/scale/clip via graphicsLayer on the lanes)
driven by `TransitionDraw.progress`. This replaces today's hard cut with the visible
move/wipe/iris shapes; pixel-level effects (glitch/burn/blur) remain exact at rest and
in export, as documented.

## CPU fallback

`GLTransitionEngine.blendFrames` gains geometric approximations for every new type
(compile-enforced by the exhaustive `when`).
