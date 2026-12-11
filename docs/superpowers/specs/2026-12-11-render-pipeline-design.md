# Render pipeline redesign — preview, export, proxy

2026-12-11 · status: awaiting approval

## Intent

Today the app has three rendering systems that do not agree with each other:

- **Preview while paused** is a real Canvas/GPU composite of every visible track.
- **Preview while playing** shows ungraded `ExoPlayer` `TextureView` lanes drawn *on top of* a
  stale composite bitmap. Grade, masks, effects and transitions vanish the moment playback
  starts.
- **Export** is a real hardware encode of a *single sequential* Media3 sequence: all clips from
  all tracks concatenated, no gaps, no layering, no transitions, no masks, no opacity, no video
  speed, and `fps`/`bitDepth` in `ExportSettings` are ignored.

So an edit cannot be previewed as it will be exported, and export cannot reproduce the timeline.
The goal is a single frame model that both paths render from, a real compositor for export, and
one proxy system that feeds playback and scrubbing.

## Goals

1. What the export renders is what the paused preview shows, for the same timeline time.
2. Playback shows grade, effects, masks, transform and opacity — not only raw video.
3. Multi-track projects export as layers: PiP, overlays, gaps, opacity, transitions, masks.
4. `ExportSettings.fps` is honoured; video speed is applied to video, not only to audio.
5. One proxy builder produces playback and scrub proxies; import never depends on a filesystem path.
6. Export never reads a proxy; preview always does (except at rest, where it reads the original).

## Non-goals

- Audio DSP, mixing and loudness are **not** rewritten. The existing `SonicAudioProcessor` /
  `DspChainAudioProcessor` / limiter chain stays and is reused by the new muxer.
- AI features (voice isolation, auto-reframe, smart b-roll) stay stubbed.
- 10-bit / HDR export is **not** part of this project. The route abstraction leaves room for it.
- A new UI. Only the export screen's dead controls change.
- An audio-master clock. Graden's transport clock is the display clock plus per-lane drift
  correction; we keep that model and fix the renderers instead.

## Anti-goals

- A "fix" that makes export correct by degrading preview, or the reverse.
- A second parallel renderer added next to the existing ones and left there.
- Per-frame CPU readback at 1080p on the playback path.
- Any dependency on `.graden` shipping with the app. The reference is a source of design, not code
  we compile.

## Constraints

- `minSdk 24`, no ffmpeg/x264/x265, no `MediaMuxer` use in current code. Media3 1.11.1 and
  `onnxruntime` are the only media deps (`app/build.gradle.kts`).
- The project model is serialized (`kotlinx.serialization`); no field may change meaning without a
  migration. New fields need defaults.
- `GradenViewModel` is the single owner of playback/render state; `MediaPipeline` is a 3.2k-line
  object that must be reduced, not extended.
- Export is driven by `ExportStatus` callbacks and a settings screen; that contract stays.
- Device verification needs a physical Android device; JVM unit tests cover the math.

## Approaches considered

**A — Stay on Media3.** Remove the double draw, export one `EditedMediaItemSequence` per track
with gaps, consolidate proxies. Small, but Media3 sequences cannot express per-layer masks,
blending or frame-accurate opacity, and export would still not be the preview.

**B — Port the Graden renderer (chosen).** Freeze a `RenderProject`, derive one layer stack per
frame, render it with one GL compositor into the encoder's input surface, and give the preview
per-lane GL grading from the same shader. Add `ProxyBuilder` with three proxy kinds. This is the
only option where preview and export are derived from the same math.

**C — Patch the seams.** Cheap, but leaves three renderers and the same class of bug.

Chosen: **B**. Preview keeps `TextureView` lanes (fast, hardware-decoded, audio-synced) rather
than becoming a compositor; parity comes from shared **math + shaders**, not from a shared draw
target. This is also how Graden works: its preview and export share `Clip.srcAt`, `Look`,
`GradeShader` and `ColorPipe`, but draw through different surfaces.

## Architecture

### One frame model, three consumers

```
GradenProject (persisted)
      │  freeze(clips, tracks, assets, export settings)
      ▼
RenderProject ──► RenderMath.layerStack(project, timeMs) ──► List<LayerDraw>
                                                             │
             ┌───────────────────────────────┬───────────────┴──────────────┐
             ▼                               ▼                              ▼
  PreviewComposite (paused/scrub)     GradedVideoView (playing)      Compositor (export)
  bitmap via GpuPreviewCompositor     one per lane, GPU shader      OES decoders → FBO → encoder
```

`RenderMath` is the only place that answers: which clips are visible at `t`, what source time,
what transform, what opacity, which transition and at what progress, which effects and at what
intensity. No renderer re-implements this.

`LayerDraw` (new, `com.example.render.LayerDraw`):

```kotlin
data class LayerDraw(
    val clipId: String,
    val trackId: String,
    val media: SourceRef,          // uri/path, VIDEO|IMAGE|TEXT|CAPTION|SHAPE
    val sourceTimeMs: Long,        // already speed-mapped, clamped to source
    val order: Int,                // bottom → top across all visible tracks
    val transform: ClipTransform,  // keyframes evaluated; already includes zoom-drift
    val opacity: Float,
    val grade: ColorGrade,
    val fx: List<FxPass>,          // type + p1..p3 + local time
    val chromaKeyHex: Long,
    val cutoutMatte: FloatArray?,  // from the existing mask rasterizer
    val isolateMatte: FloatArray?,
    val transition: TransitionDraw?, // type, progress, role FROM|TO
    val overlay: OverlayDraw?      // text/shape raster spec
)
```

### Transition rule (resolves an existing ambiguity)

Two adjacent clips may both declare a transition at the same cut. The current composite uses
`transitionIn` first and only falls back to `transitionOut` (`MediaPipeline.kt:1207–1305`).
`RenderMath` codifies that as the single rule:

1. If the clip under `t` has a `transitionIn` window containing `t`, emit a pair
   `(from = previous clip at its last frame, to = this clip, progress)`.
2. Otherwise, if it has a `transitionOut` window containing `t`, emit
   `(from = this clip, to = next clip at its first frame, progress)`.
3. Only one transition may be active per track at a time.

### Divergence policy (explicit, not accidental)

| Moment | Renderer | Fidelity |
|---|---|---|
| Playing | `GradedVideoView` per lane | Grade, FX, masks, chroma, transform, opacity, crop — **exact**. Transitions render as the `Look` geometric/alpha approximation. |
| Paused / scrubbed | `PreviewComposite` | Everything exact, including the 18 shader transitions. |
| Export | `Compositor` | Everything exact. |

The one intentional gap is shader transitions while playing. They are sub-second, and pausing on
the transition shows the exact frame. This is the same trade Graden makes; it is written down so
nobody "fixes" it by accident. If shader-exact transitions during playback become a requirement,
the correct move is a three-input per-lane GL view, which is a later project.

## New modules

```
app/src/main/java/com/example/render/
  RenderProject.kt        // frozen snapshot; resolved sources; output size/fps
  RenderMath.kt           // layerStack(), srcAt(), transform/keyframe evaluation,
                          // effect evaluation, transition detection, track ordering
  LayerDraw.kt            // LayerDraw, TransitionDraw, OverlayDraw, FxPass, SourceRef
  OverlayRaster.kt        // text/caption/shape → Bitmap at a requested size
  gl/
    EglCore.kt            // EGL14 display/context/window+pbuffer; presentation time
    GlUtil.kt             // compile/link, texture upload, FBO helpers
    ShaderLib.kt          // GLSL extracted verbatim from GpuPreviewCompositor:
                          // grade, FX, matte compositing, all 18 transitions
    Quad.kt               // one full-screen quad, VBO + attrib/uniform plumbing
  preview/
    GradedVideoView.kt    // TextureView + own EGL + ShaderLib; OES in, graded out
    PreviewComposite.kt   // thin adapter over the existing GpuPreviewCompositor bitmap path
  export/
    VideoSource.kt        // MediaExtractor + MediaCodec → OES SurfaceTexture;
                          // feeder thread, drop-below-floor, frame-accurate advance()
    Compositor.kt         // EGL; N sources → FBO → encoder Surface; MSAA for rotated layers
    VideoEncoder.kt       // MediaCodec surface input, format selection, muxer track
    ExportEngine.kt       // frame loop, audio mux interleave, progress, cancel
    ExportAudio.kt        // adapts the existing audio mix to a temp AAC + timestamp table
  proxy/
    ProxyBuilder.kt       // Media3 Transformer, 3 kinds, retry/backoff, held
    ProxyStore.kt         // deterministic file names, lookup, orphan cleanup
    DeviceProfiler.kt     // decoder headroom → tier
```

`GpuPreviewCompositor` loses its shader string literals to `ShaderLib` and keeps its bitmap API.
It is not deleted: the paused composite still uses it, and its shaders are now shared with export.

## Export design

### Pipeline

```
ExportEngine
 1. freeze RenderProject (resolved original URIs — never proxies)
 2. mix audio to temp AAC + index           (existing chain, new writer)
 3. MediaCodec video encoder (surface input)
 4. for n in 0 until frameCount:
      t = n * 1_000_000 * fpsDen / fpsNum
      layers = RenderMath.layerStack(project, t)
      Compositor.render(layers, t)          // sources advance on their own threads
      encoder drains → muxer
 5. EOS, flush audio tail, stop muxer, publish
```

Frame index is integer, not wall time: `n × 1e6 × den / num` (handles 29.97). Presentation time is
set explicitly with `EGL_ANDROID_presentation_time`, so output cadence depends on the project
setting, not on source PTS.

### VideoSource

Port of Graden's decoder: one instance per visible video clip, `MediaExtractor` + `MediaCodec`
into an OES `SurfaceTexture`, a feeder thread that keeps the decoder ahead and discards frames
older than a moving floor, and `advance(us)` that:

- seeks (`codec.flush` + `extractor.seekTo(SEEK_TO_PREVIOUS_SYNC)`) for backward or >3 s jumps;
- waits until a frame at/after `target + frameUs/2` is queued;
- releases all earlier queued frames and latches the chosen one to the GL thread.

Sources are pooled and capped (12), released when off-screen, prefetched ~2 s ahead. A source that
produces nothing for 30 s fails the export with a readable error instead of hanging.

### Compositor

One EGL context on the render thread. Per frame:

1. Build the stack from `LayerDraw.order`.
2. `advance()` every visible source in parallel and wait.
3. MSAA FBO if any layer is rotated by a non-multiple of 90°; otherwise straight to the resolve FBO.
4. Clear; scissor to the canvas; premultiplied blending.
5. Per layer: fill backdrop (if a transition needs it), then draw. Videos sample the OES texture
   through `ShaderLib`; images/overlays upload a texture. Transitions draw `from` and `to` through
   the transition program.
6. Resolve MSAA → blit to the encoder surface; set presentation time; `eglSwapBuffers`.

### Encoder

`MediaCodec` `video/avc` or `video/hevc`, `COLOR_FormatSurface`, size from the project/preset,
frame rate from `ExportSettings.fps`, bitrate from `bitrateMbps` (with the existing source-bitrate
floor), keyframe every 1 s, profile/level chosen conservatively. If configuration fails, retry once
without `KEY_MAX_B_FRAMES`/`KEY_PROFILE` as Graden does, then fail with the encoder error.

`MediaMuxer` (MPEG_4) replaces `InAppMp4Muxer` for this route. MOV is removed from the export UI:
the app never had a QuickTime muxer, only an MP4 renamed `.mov`. 10-bit stays out; `BitDepthOption`
is disabled with a label rather than silently ignored.

### Audio

The existing export audio code is kept and moved behind `ExportAudio`: per-clip `SonicAudioProcessor`
for speed/pitch, `DspChainAudioProcessor` for the effects rack, track volume/pan, master gain and
limiter, encoded to AAC and written as `(timeUs, bytes)` records. The muxer interleaves audio up to
each video PTS and forces strictly increasing timestamps. Loudness normalisation uses the existing
platform target. Measuring true LUFS is a separate improvement and not required for parity.

## Preview design

### Paused / scrubbing — keep the good part

`PreviewComposite` wraps `MediaPipeline.renderCompositeFrame` unchanged. It is the exact renderer:
it already rasterizes tracks in order and blends the real transitions. Its only fix is that it must
no longer be drawn underneath live lanes.

### Playing — grade the lanes

Port Graden's `GradedVideoView`:

- `TextureView` with its own EGL context and `SurfaceTexture`.
- The lane's `ExoPlayer` renders into it via `setVideoSurface`.
- Each frame is sampled through `ShaderLib`: grade, FX passes, chroma key, matte compositing,
  crop/circle clip, alpha.
- Transform and opacity stay Compose `graphicsLayer` on the view (as now), driven by `RenderMath`,
  so the CPU does not re-upload a matrix every frame.
- Blend modes use the view's `Paint.blendMode` (as Graden does); `ModulateAlpha` keeps the stack
  compositing correctly.
- Masks: matte textures are built by the existing rasterizer and cached per clip + evaluated
  params; they refresh at ≤10 Hz while playing, not every frame.

`LayerPlaybackEngine` is **kept**. It already has two leapfrogging `ExoPlayer`s per lane, `EXACT`
seeks, drift correction by speed and next-clip parking. It is the same design as Graden's
`LayerPlayer`, so porting that file would be churn. Its `sourceFor` is switched to the new
`ProxyStore`.

### The double-draw fix

`PreviewViewport` gets one rule:

- `isPlaying` → lanes visible, composite `Image` hidden.
- not playing → composite visible once the current frame is ready, lanes hidden (not merely
  transparent — hidden lanes still decode and steal hardware decoders, so they are removed from
  composition; the engine pauses them).

No state draws both.

### Overlays

Text, captions and shapes are rendered at canvas resolution, not at the fixed 320×240 / 640×240
sizes used today (`PreviewViewport.kt:539–563`). `OverlayRaster` produces the bitmap at the preview
composite size for pause and at the export size for export; the Compose text layer keeps rendering
live during playback at the viewport's aspect-corrected size. The animation bucket drops from
250 ms to the frame time.

## Proxy design

One builder replaces both `transcodeToEditFriendlyMp4` (hand-rolled MediaCodec→ImageReader→ARGB)
and the single-profile `generateProxyVideoMp4`.

| Kind | Purpose | Size | FPS | GOP | Audio |
|---|---|---|---|---|---|
| `SCRUB` | timeline filmstrip, `ScrubDecoder` | short side 240 | 10 | every frame (`I` only) | none |
| `PLAY` | lane playback | short side 540, or 432 for low tiers | `min(source, 30)` | 0.25 s | AAC |
| `SEEKABLE` | remux for at-rest exact grabs | source | source | source | source |

- One job at a time, scrub first, Media3 `Transformer` for all three; `SEEKABLE` is a stream copy.
- `content://` is passed to `Transformer` as a `Uri` directly. Nothing parses `.path` or checks
  `File.exists()` to decide whether a proxy is possible.
- Output in `filesDir/proxies`, deterministic names from asset id + duration + kind + revision.
  A completed proxy is recorded even when "no proxy needed", so it is not retried every open.
- `retry` escalates: allow software decoders → lower resolution → software encoder → drop audio.
  Backoff up to 60 s; give up after N attempts and leave a sentinel (no infinite loop).
- `held = true` while the export screen is open or an export runs, so proxy jobs and export never
  compete for hardware codecs.
- `DeviceProfiler` measures decoder headroom on import and assigns the tier that selects PLAY size.
- `AppSettings.convertMediaToEditFriendly` now means "also build a `SEEKABLE` copy"; the old
  transcode path is deleted.

Consumption:

- playback → `PLAY`; if missing, the lane waits and the UI shows "optimizing".
- scrub → `SCRUB`; if missing, fall back to lane sync (as now).
- paused exact frame → original; export → original.

## Changes to existing files

| File | Change |
|---|---|
| `engine/MediaPipeline.kt` | Remove `renderCompositeFrame` layer logic (moves to `RenderMath`), `transcodeToEditFriendlyMp4`, `generateProxyVideoMp4`, and `startRealExport`. Keep frame extraction, import, persistence, audio mix primitives. |
| `engine/GpuPreviewCompositor.kt` | Shader literals move to `ShaderLib`; bitmap API unchanged. |
| `engine/LayerPlaybackEngine.kt` | `sourceFor` → `ProxyStore`; expose per-lane current clip/source time; no clock change. |
| `engine/GLTransitionEngine.kt` | Keep as CPU fallback; it becomes the reference for `ShaderLib`'s transition GLSL. |
| `ui/components/PreviewViewport.kt` | Single-renderer rule; canvas-sized overlays; wire `GradedVideoView`. |
| `ui/screens/ExportScreen.kt` | Remove MOV and 10-bit choices; show real fps; status from the new engine. |
| `viewmodel/GradenViewModel.kt` | Remove the "skip while playing" render guard; export calls the new engine; proxy calls `ProxyBuilder`. |
| `engine/ExportLayoutCalculator.kt` | Absorbed into `RenderMath` (its `opacity` is currently unused). |

## Phases

Each phase is independently verifiable and leaves the app runnable.

**1 — Shared math (no visual change).**
Extract `ShaderLib` from `GpuPreviewCompositor`; add `RenderProject`, `RenderMath`, `LayerDraw`.
`renderCompositeFrame` is re-expressed on top of `RenderMath`.
*Checks:* JVM unit tests for clip selection, speed mapping, keyframe interpolation, effect ranges,
transition windows and track order; a paused frame screenshot before/after is pixel-identical.

**2 — Export compositor.**
`VideoSource`, `Compositor`, `VideoEncoder`, `ExportEngine`; audio adapted; `ExportScreen` wired.
*Checks:* multi-track PiP contains both layers; gaps preserved; 50 % opacity blends; 2× speed
halves duration with content advancing twice as fast; 0.8 s fade is 50/50 mid-way; 24 fps output
has the right frame count; audio duration within one frame; cancel deletes temps; H.264 and H.265
1080p both play; export frame at `t` matches the paused preview at `t` within a small RMSE.

**3 — Preview at playback speed.**
`GradedVideoView`, single-renderer rule, overlays at canvas size, matte caching.
*Checks:* grade/mask/FX visible while playing (pixel diff with the feature toggled); exactly one
video surface visible per lane; pause returns to the composite with shader transitions; p95 frame
time within budget on the target device; audio/video drift < 1 frame over 60 s.

**4 — Proxy consolidation.**
`ProxyBuilder`, `ProxyStore`, `DeviceProfiler`; delete both old paths; wire preview/scrub.
*Checks:* a 4K HEVC `content://` import produces a 240p all-intra scrub proxy and a ≤540p play
proxy; every scrub proxy frame is a sync frame; playback uses play proxies; scrub shows the exact
frame; deleting proxies regenerates them; export never reads one.

**5 — Cleanup.**
Delete dead renderers and settings, remove the fake MOV path, update docs. No behaviour change.

## Risks

- **Decoder pressure.** Preview lanes + proxy jobs + export all want hardware codecs. Mitigation:
  `ProxyBuilder.held`, export releases lanes before starting, the compositor caps sources at 12.
- **`LayerDraw` becomes a god object.** Keep it a plain data carrier; evaluation lives in `RenderMath`.
- **Matte cost during playback.** Cache and throttle; if still too heavy, masks fall back to the
  composite path at pause only, and this is measured in phase 3.
- **Export throughput.** OES decode + GL draw + surface encode is the only viable path on device;
  the risk is a device with a slow encoder. The frame loop is source-agnostic, so lowering the
  export resolution is the escape hatch.
- **Serialization.** No persisted model change is required; `RenderProject` is a runtime type only.

## Calls I made (check these while reading)

1. Preview stays lane-based; we do not turn preview into the compositor. Parity via shared math.
2. Shader transitions during playback are approximated by `Look`; exact at rest and in export.
3. `LayerPlaybackEngine` is kept, not replaced by Graden's `LayerPlayer`.
4. Audio export is reused, not rewritten.
5. MOV and 10-bit are removed from the UI rather than silently ignored.
6. Export uses `MediaMuxer`, not Media3's `InAppMp4Muxer`.
7. Proxies are three kinds; `content://` is first-class.
8. Transition precedence at a cut: incoming `transitionIn` wins over outgoing `transitionOut`.
9. New code lives in `com.example.render`; `MediaPipeline` shrinks rather than grows.

## Open questions for the product owner

(Filled in after the builder review; see the message that accompanies this doc.)

## Settled while building the exporter

These were open in the design review; the implementation now fixes them, so the builder does not
have to guess.

1. **Canvas vs export frame.** The project canvas is rendered at `project.width/height` and the
   finished canvas is letterboxed into the export frame (bars filled with black). Clips are never
   re-fitted to a different aspect, so a preview and an export of the same frame agree on relative
   placement; only the surrounding bars differ.
2. **Export duration.** `RenderProject.durationMs` is the latest clip end across all tracks,
   including audio-only clips, so audio never gets truncated; if audio runs past the last picture
   the tail is black.
3. **`content://`.** The copy-to-app-storage import model is kept. `content://` is first-class in
   the new decoders (`VideoSource`, bitmap loading, audio composition) so projects that already
   reference content URIs, or arrive from another device, still render.
4. **Audio.** `MediaPipeline.buildAudioComposition` builds an audio-only Media3 `Composition` with
   the existing per-clip DSP chain, one sequence per audio/track source plus one for audio embedded
   in video, and gaps for silence. `ExportAudio` renders it to a temporary AAC file, which the
   exporter demuxes and interleaves with encoded video. This is the only new function in
   `MediaPipeline`; the Media3 video path is no longer used for export.
5. **Pixel-derived masks.** Luma, chroma and AI masks need the source image. The compositor keeps a
   snapshot of the ungraded frame for masked layers and reads it back once per frame; every other
   path stays on the GPU. When pixels are unavailable those mask types contribute 1.0 (no cutout)
   instead of a fabricated grey frame.
6. **`SEEKABLE` proxies.** Still consumed only by the paused still path; it is built on demand for
   assets whose original cannot be seeked exactly, not for every import.
7. **Frame selection.** `VideoSource` matches the paused grabber: the frame showing at `t` is the
   last decoded frame with `pts <= t + frameUs/2`.
8. **MOV / 10-bit.** `ExportEngine` rejects a `.mov` request with an explanation rather than
   writing MP4 bytes under a `.mov` name. 10-bit is still ignored; its UI control is removed in the
   preview/UI slice.

## Settled while building the proxy system

1. **Asset fields.** Cut-waiver's `MediaAsset` has no mime/fps/tier (graden's does), so the device
   profiler probes the file itself (`MediaExtractor` format + a ~1 s timed decode) and records the
   chosen `tier` (0/1/2) on the asset at import. PLAY short side follows the tier: 540, or 432 for
   tier 2. Old projects without the field default to tier 0 via the model's default value.
2. **Give-up policy.** Graden's builder never gives up; cut-waiver's escalates through five
   strategies (software decoders → smaller picture → software encoder → drop audio) and after 8
   attempts records a `.failed` sentinel naming and stops queueing that proxy. Playback then falls
   back to the original. Nothing loops forever, and a failed proxy is not retried every open.
3. **Consumption.** Lanes decode the PLAY proxy recorded on the clip/asset, else a PLAY proxy found
   on disk by its deterministic `ProxyStore` name, else the original. The paused composite keeps
   reading originals (frame-accurate), except that filmstrip thumbnails prefer the SCRUB proxy.
   Export always reads originals.
4. **`convertMediaToEditFriendly`.** Now means "also queue a SEEKABLE stream-copy remux for every
   imported video". The old import-time hand-rolled transcode is deleted; the original is never
   replaced. The max-long-edge picker went with it.
5. **MOV / 10-bit UI.** Both selectors are removed from the export and settings screens (replaced
   by a static "MP4" / "8-bit" row). The enums and persisted settings fields stay, so old project
   JSON still loads.
6. **Preview while proxies build.** Lanes play the original until the PLAY proxy lands, then
   `onProxyReady` re-syncs them onto it (the item key embeds the source). A slim "Optimizing
   media" banner shows the running job; proxy jobs are held while an export runs and parked lane
   slots are released before a job starts so codecs never collide with the export.
