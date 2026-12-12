package com.example.ui.components

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.engine.GizmoHitZone
import com.example.engine.ShapeAndMaskEngine
import com.example.engine.TransformMath
import com.example.engine.TimelineEngine
import com.example.render.RenderMath
import com.example.render.RenderProject
import com.example.render.preview.GradedVideoView
import com.example.model.ActiveInspectorTab
import com.example.model.ClipMask
import com.example.model.ClipTransform
import com.example.model.MaskType
import com.example.model.MediaType
import com.example.model.TimelineClip
import com.example.model.TimelineTrack
import com.example.ui.theme.LocalGradenColors
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt

private enum class GizmoDragMode {
    NONE, MOVE, SCALE, ROTATE, MASK_MOVE, MASK_RESIZE
}

/**
 * One track's preview surface.
 *
 * Each persistent slot gets its own [GradedVideoView]: the slot's ExoPlayer renders into the
 * view's OES surface and the view shades grade/FX/masks with the same GLSL the export
 * compositor uses, so playback looks like the export. Only the active slot is visible; the
 * parked slot stays hidden at a hairline alpha so its decoder keeps frames flowing.
 *
 * The look (grade, FX, masks, local time) comes from [RenderMath] so preview and export agree
 * on what is on screen; the transform still goes through `graphicsLayer`, as before.
 */
@Composable
private fun TimelineVideoLane(
    renderProject: RenderProject,
    track: TimelineTrack,
    clip: TimelineClip?,
    playheadMs: Long,
    projectWidth: Int,
    projectHeight: Int,
    lanePlayer: ((String, Int) -> ExoPlayer?)?,
    activeSlot: Int,
    bypassGradeForClipId: String?,
    modifier: Modifier = Modifier
) {
    val transitionLayer = remember(renderProject, playheadMs, bypassGradeForClipId) {
        RenderMath.layers(renderProject, playheadMs, bypassGradeForClipId)
            .firstOrNull { it.trackId == track.id && it.transition != null }
    }
    val transform = if (clip != null) TransformMath.evaluateAt(clip, playheadMs) else ClipTransform()
    val sourceAspect = if (clip != null) clip.sourceWidth.coerceAtLeast(1).toFloat() / clip.sourceHeight.coerceAtLeast(1) else 16f / 9f
    val projectAspect = projectWidth.coerceAtLeast(1).toFloat() / projectHeight.coerceAtLeast(1)
    val fitX = if (sourceAspect < projectAspect) sourceAspect / projectAspect else 1f
    val fitY = if (sourceAspect > projectAspect) projectAspect / sourceAspect else 1f

    for (slot in 0..1) {
        val player = lanePlayer?.invoke(track.id, slot)
        val isActiveSlot = clip != null && slot == activeSlot
        val viewHolder = remember(track.id, slot) { arrayOfNulls<GradedVideoView>(1) }

        // During a transition the active slot must show the counterpart's held frame, which the
        // lane player does not have (it syncs to the clip at the playhead). Drive the look from
        // the transition layer when one is present so grade/FX/masks still match the export;
        // the geometry approximation for wipe/slide is documented in the design doc.
        val lookLayer = if (transitionLayer != null && transitionLayer.clipId == clip?.id) transitionLayer else null
        // Geometric playback approximation of the transition shader (exact at rest/export):
        // shape the active lane with the look half for this clip's role.
        val playbackLook = lookLayer?.transition?.let { tr ->
            val (fromLook, toLook) = com.example.engine.TransitionPreview.looks(tr.type, tr.progress)
            if (tr.role == com.example.render.TransitionRole.TO) toLook else fromLook
        }
        AndroidView(
            factory = { ctx ->
                GradedVideoView(ctx).also { view ->
                    viewHolder[0] = view
                    if (isActiveSlot && player != null) {
                        view.onSurfaceReady = { surface ->
                            if (viewHolder[0] === view) runCatching { player.setVideoSurface(surface) }
                        }
                        view.onSurfaceRelease = { runCatching { player.clearVideoSurface(view.videoSurface) } }
                    }
                }
            },
            update = { view ->
                if (player != null) {
                    // Register the async surface callback every time the active player for this
                    // slot changes: the view's surface is created on its render thread, possibly
                    // after this update ran, and a slot that becomes active later would otherwise
                    // never get attached. Callbacks hop to the main thread because ExoPlayer
                    // methods must run on the application thread.
                    if (isActiveSlot && view.tag !== player) {
                        view.tag = player
                        val mainHandler = Handler(Looper.getMainLooper())
                        view.onSurfaceReady = { surface ->
                            mainHandler.post {
                                if (viewHolder[0] === view && view.tag === player) {
                                    runCatching { player.setVideoSurface(surface) }
                                }
                            }
                        }
                        view.onSurfaceRelease = {
                            // Captured now: videoSurface is nulled on the render thread as soon as
                            // release starts, possibly before the main-thread post below runs.
                            val releasedSurface = view.videoSurface
                            mainHandler.post {
                                if (viewHolder[0] === view && view.tag === player) {
                                    runCatching { player.clearVideoSurface(releasedSurface) }
                                }
                            }
                        }
                        view.videoSurface?.let { surface ->
                            runCatching { player.setVideoSurface(surface) }
                        }
                    } else if (!isActiveSlot && view.tag === player) {
                        view.tag = null
                        view.onSurfaceReady = null
                        view.onSurfaceRelease = null
                        runCatching { player.clearVideoSurface(view.videoSurface) }
                    }
                }
                if (isActiveSlot) {
                    view.setLook(
                        grade = lookLayer?.grade ?: RenderMath.gradeAt(clip, bypassGradeForClipId),
                        fx = lookLayer?.fx ?: RenderMath.fxAt(clip, playheadMs),
                        masks = lookLayer?.masks ?: RenderMath.masksAt(clip, playheadMs),
                        localMs = TransformMath.clampClipLocalMs(clip, playheadMs),
                        chromaHex = clip.chromaKeyColorHex
                    )
                }
            },
            onRelease = { view ->
                viewHolder[0] = null
                val attached = view.tag as? ExoPlayer
                runCatching { attached?.clearVideoSurface(view.videoSurface) }
                view.tag = null
            },
            modifier = Modifier.fillMaxSize()
                .then(
                    if (playbackLook != null && playbackLook.circle >= 0f && isActiveSlot) {
                        Modifier.clip(androidx.compose.foundation.shape.CircleShape)
                    } else Modifier
                )
                .graphicsLayer {
                val visible = clip != null && slot == activeSlot
                val lookAlpha = if (visible) playbackLook?.alpha ?: 1f else 1f
                val lookScaleX = if (visible) playbackLook?.sx ?: 1f else 1f
                val lookScaleY = if (visible) playbackLook?.sy ?: 1f else 1f
                val lookTx = if (visible) playbackLook?.tx ?: 0f else 0f
                val lookTy = if (visible) playbackLook?.ty ?: 0f else 0f
                val lookRot = if (visible) playbackLook?.rot ?: 0f else 0f
                alpha = (if (visible) transform.opacity.coerceIn(0.004f, 1f) else 0.004f) * lookAlpha.coerceIn(0f, 1f)
                scaleX = if (visible) transform.scale * fitX * lookScaleX else 0.01f
                scaleY = if (visible) transform.scale * fitY * lookScaleY else 0.01f
                translationX = transform.offsetX * size.width + lookTx * size.width
                translationY = transform.offsetY * size.height + lookTy * size.height
                rotationZ = transform.rotationDeg + lookRot
            }
        )
    }
}

private fun sampleBitmapColorAt(
    bitmap: Bitmap?,
    canvasPos: Offset,
    canvasW: Float,
    canvasH: Float
): Long? {
    val bmp = bitmap ?: return null
    if (bmp.isRecycled || bmp.width <= 0 || bmp.height <= 0 || canvasW <= 1f || canvasH <= 1f) return null
    val bx = ((canvasPos.x / canvasW) * bmp.width).toInt().coerceIn(0, bmp.width - 1)
    val by = ((canvasPos.y / canvasH) * bmp.height).toInt().coerceIn(0, bmp.height - 1)
    val px = bmp.getPixel(bx, by)
    return (px.toLong() or 0xFF000000L) and 0xFFFFFFFFL
}

/**
 * Decodes a still image for the playing-preview lane, sampled to roughly the canvas size.
 * Handles both `file://` paths and `content://` uris.
 */
private fun decodeStillBitmap(context: android.content.Context, uriString: String, reqW: Int, reqH: Int): Bitmap? {
    val uri = android.net.Uri.parse(uriString)
    return runCatching {
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        if (uri.scheme == "content") {
            context.contentResolver.openInputStream(uri)?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, bounds)
            }
        } else {
            android.graphics.BitmapFactory.decodeFile(uri.path ?: uriString, bounds)
        }
        var sample = 1
        while (bounds.outWidth / sample > reqW * 2 && bounds.outHeight / sample > reqH * 2) sample *= 2
        val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
        if (uri.scheme == "content") {
            context.contentResolver.openInputStream(uri)?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, opts)
            }
        } else {
            android.graphics.BitmapFactory.decodeFile(uri.path ?: uriString, opts)
        }
    }.getOrNull()
}

@Composable
fun PreviewViewport(
    bitmap: Bitmap?,
    projectWidth: Int,
    projectHeight: Int,
    playheadMs: Long,
    selectedClips: List<TimelineClip>,
    hasAnyClips: Boolean,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onHitTestTap: (tapX: Float, tapY: Float, canvasW: Float, canvasH: Float) -> Unit,
    onApplyGroupTransformDelta: (deltaX: Float, deltaY: Float, scaleMultiplier: Float, deltaRotationDeg: Float) -> Unit,
    onImportMediaClick: () -> Unit,
    modifier: Modifier = Modifier,
    activeInspectorTab: ActiveInspectorTab = ActiveInspectorTab.NONE,
    selectedMaskId: String? = null,
    onUpdateClipMask: (String, ClipMask) -> Unit = { _, _ -> },
    isPickingChromaColor: Boolean = false,
    onChromaColorPicked: (Long) -> Unit = {},
    isPlaying: Boolean = false,
    timelineClips: List<TimelineClip> = selectedClips,
    videoTrackOrder: List<String> = emptyList(),
    timelineTracks: List<TimelineTrack> = emptyList(),
    lanePlayer: ((String, Int) -> ExoPlayer?)? = null,
    laneActiveByTrack: Map<String, Int> = emptyMap(),
    renderProject: RenderProject? = null,
    bypassGradeForClipId: String? = null
) {
    val context = LocalContext.current
    val colors = LocalGradenColors.current
    val density = LocalDensity.current
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }
    var innerOrigin by remember { mutableStateOf(Offset.Zero) }
    val projectAspect = (projectWidth.coerceAtLeast(1).toFloat() / projectHeight.coerceAtLeast(1).toFloat())
        .coerceIn(0.25f, 4.0f)

    val activeSelectedClips = remember(selectedClips, playheadMs) {
        selectedClips.filter {
            it.type != MediaType.AUDIO &&
                playheadMs >= it.startTimeMs &&
                playheadMs < it.endTimeMs
        }
    }
    val primaryClip = activeSelectedClips.firstOrNull()
    val latestPlayheadMs by rememberUpdatedState(playheadMs)
    val evaluatedPrimary = remember(primaryClip, playheadMs) {
        if (primaryClip != null) TransformMath.evaluateAt(primaryClip, playheadMs) else ClipTransform()
    }
    val activeMask = remember(primaryClip, selectedMaskId, activeInspectorTab) {
        if (activeInspectorTab == ActiveInspectorTab.MASKS && primaryClip != null) {
            primaryClip.masks.firstOrNull { it.id == selectedMaskId } ?: primaryClip.masks.firstOrNull()
        } else null
    }

    // Live references prevent pointerInput from restarting or capturing stale pre-drag transforms
    val liveActiveSelected by rememberUpdatedState(activeSelectedClips)
    val livePlayheadMs by rememberUpdatedState(playheadMs)
    val liveCanvasSize by rememberUpdatedState(canvasSize)
    val liveInnerOrigin by rememberUpdatedState(innerOrigin)
    val liveHasAnyClips by rememberUpdatedState(hasAnyClips)
    val liveOnHitTestTap by rememberUpdatedState(onHitTestTap)
    val liveOnApplyDelta by rememberUpdatedState(onApplyGroupTransformDelta)
    val liveActiveMask by rememberUpdatedState(activeMask)
    val livePrimaryClip by rememberUpdatedState(primaryClip)
    val liveOnUpdateClipMask by rememberUpdatedState(onUpdateClipMask)
    val liveIsPickingChroma by rememberUpdatedState(isPickingChromaColor)
    val liveBitmap by rememberUpdatedState(bitmap)
    val liveOnChromaPicked by rememberUpdatedState(onChromaColorPicked)
    var hoveredPickHex by remember { mutableStateOf<Long?>(null) }
    var hoveredPickPos by remember { mutableStateOf<Offset?>(null) }
    val handleRadiusPx = with(density) { 28.dp.toPx() }
    val rotHandleDistPx = with(density) { 28.dp.toPx() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Black)
            .clipToBounds()
            .pointerInput(Unit) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = true)
                    if (!liveHasAnyClips) return@awaitEachGesture
                    val downPos = down.position
                    val originAtDown = liveInnerOrigin
                    val pickingAtDown = liveIsPickingChroma
                    if (pickingAtDown) {
                        val w = liveCanvasSize.width.coerceAtLeast(1).toFloat()
                        val h = liveCanvasSize.height.coerceAtLeast(1).toFloat()
                        hoveredPickHex = sampleBitmapColorAt(liveBitmap, downPos - originAtDown, w, h)
                        hoveredPickPos = downPos
                        down.consume()
                    }
                    var dragStarted = false
                    var dragMode = GizmoDragMode.NONE
                    var prevDistFromCenter = 1f
                    var prevAngleDeg = 0f
                    var centerPx = Offset.Zero

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressedChanges = event.changes.filter { it.pressed }
                        val w = liveCanvasSize.width.coerceAtLeast(1).toFloat()
                        val h = liveCanvasSize.height.coerceAtLeast(1).toFloat()
                        val origin = liveInnerOrigin
                        val active = liveActiveSelected

                        if (pickingAtDown) {
                            if (pressedChanges.isEmpty()) {
                                val chosen = hoveredPickHex ?: sampleBitmapColorAt(liveBitmap, downPos - originAtDown, w, h)
                                hoveredPickHex = null
                                hoveredPickPos = null
                                if (chosen != null) {
                                    liveOnChromaPicked(chosen)
                                }
                                break
                            }
                            val ch = pressedChanges.first()
                            ch.consume()
                            hoveredPickPos = ch.position
                            hoveredPickHex = sampleBitmapColorAt(liveBitmap, ch.position - origin, w, h) ?: hoveredPickHex
                            continue
                        }

                        if (pressedChanges.isEmpty()) {
                            if (!dragStarted) {
                                val canvasTap = downPos - originAtDown
                                val gizmoHit = TransformMath.hitTestGizmo(
                                    activeSelectedClips = active,
                                    playheadMs = livePlayheadMs,
                                    tapX = canvasTap.x,
                                    tapY = canvasTap.y,
                                    canvasWidth = w,
                                    canvasHeight = h,
                                    handleRadiusPx = handleRadiusPx,
                                    rotHandleDistancePx = rotHandleDistPx
                                )
                                // Tapping directly on an active gizmo corner/rotation handle preserves current selection
                                if (gizmoHit.zone != GizmoHitZone.SCALE_HANDLE &&
                                    gizmoHit.zone != GizmoHitZone.ROTATE_HANDLE
                                ) {
                                    liveOnHitTestTap(canvasTap.x, canvasTap.y, w, h)
                                }
                            }
                            break
                        }

                        if (pressedChanges.size >= 2 && active.isNotEmpty()) {
                            dragStarted = true
                            val zoom = event.calculateZoom()
                            val rot = event.calculateRotation()
                            val pan = event.calculatePan()
                            if (abs(zoom - 1f) > 0.002f || abs(rot) > 0.05f || pan != Offset.Zero) {
                                liveOnApplyDelta(
                                    pan.x / w,
                                    pan.y / h,
                                    zoom,
                                    rot
                                )
                            }
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        } else if (pressedChanges.size == 1) {
                            val change = pressedChanges.first()
                            val totalDx = change.position.x - downPos.x
                            val totalDy = change.position.y - downPos.y

                            if (!dragStarted && hypot(totalDx, totalDy) > touchSlop) {
                                dragStarted = true
                                val mask = liveActiveMask
                                val pClip = livePrimaryClip
                                if (mask != null && pClip != null &&
                                    mask.type != MaskType.LUMA && mask.type != MaskType.CHROMA && mask.type != MaskType.MAGIC_AI
                                ) {
                                    val downCanvas = downPos - origin
                                    val localMs = TransformMath.clampClipLocalMs(pClip, livePlayheadMs)
                                    val evalMask = ShapeAndMaskEngine.evaluateMaskAt(mask, localMs)
                                    val mRightPx = (evalMask.centerX + evalMask.width * 0.5f) * w
                                    val mCenterYPx = evalMask.centerY * h
                                    dragMode = if (hypot(downCanvas.x - mRightPx, downCanvas.y - mCenterYPx) <= handleRadiusPx) {
                                        GizmoDragMode.MASK_RESIZE
                                    } else {
                                        GizmoDragMode.MASK_MOVE
                                    }
                                } else if (active.isNotEmpty()) {
                                    val downCanvas = downPos - origin
                                    val curCanvas = change.position - origin
                                    val hitResult = TransformMath.hitTestGizmo(
                                        activeSelectedClips = active,
                                        playheadMs = livePlayheadMs,
                                        tapX = downCanvas.x,
                                        tapY = downCanvas.y,
                                        canvasWidth = w,
                                        canvasHeight = h,
                                        handleRadiusPx = handleRadiusPx,
                                        rotHandleDistancePx = rotHandleDistPx
                                    )
                                    val geom = hitResult.geom
                                    if (geom != null) {
                                        centerPx = Offset(geom.centerX, geom.centerY)
                                        dragMode = when (hitResult.zone) {
                                            GizmoHitZone.ROTATE_HANDLE -> {
                                                prevAngleDeg = Math.toDegrees(
                                                    atan2(
                                                        (curCanvas.y - centerPx.y).toDouble(),
                                                        (curCanvas.x - centerPx.x).toDouble()
                                                    )
                                                ).toFloat()
                                                GizmoDragMode.ROTATE
                                            }
                                            GizmoHitZone.SCALE_HANDLE -> {
                                                prevDistFromCenter = hypot(
                                                    curCanvas.x - centerPx.x,
                                                    curCanvas.y - centerPx.y
                                                ).coerceAtLeast(10f)
                                                GizmoDragMode.SCALE
                                            }
                                            GizmoHitZone.BODY, GizmoHitZone.NONE -> GizmoDragMode.MOVE
                                        }
                                    }
                                }
                            }

                            if (dragStarted && active.isNotEmpty()) {
                                change.consume()
                                val deltaPos = change.position - change.previousPosition
                                val curCanvas = change.position - origin
                                when (dragMode) {
                                    GizmoDragMode.MASK_MOVE -> {
                                        val pClip = livePrimaryClip
                                        val mask = liveActiveMask
                                        if (pClip != null && mask != null) {
                                            val localMs = TransformMath.clampClipLocalMs(pClip, livePlayheadMs)
                                            val evalM = ShapeAndMaskEngine.evaluateMaskAt(mask, localMs)
                                            liveOnUpdateClipMask(
                                                pClip.id,
                                                mask.copy(
                                                    centerX = (evalM.centerX + deltaPos.x / w).coerceIn(0f, 1f),
                                                    centerY = (evalM.centerY + deltaPos.y / h).coerceIn(0f, 1f),
                                                    width = evalM.width,
                                                    height = evalM.height
                                                )
                                            )
                                        }
                                    }
                                    GizmoDragMode.MASK_RESIZE -> {
                                        val pClip = livePrimaryClip
                                        val mask = liveActiveMask
                                        if (pClip != null && mask != null) {
                                            val localMs = TransformMath.clampClipLocalMs(pClip, livePlayheadMs)
                                            val evalM = ShapeAndMaskEngine.evaluateMaskAt(mask, localMs)
                                            liveOnUpdateClipMask(
                                                pClip.id,
                                                mask.copy(
                                                    centerX = evalM.centerX,
                                                    centerY = evalM.centerY,
                                                    width = (evalM.width + (deltaPos.x * 2f) / w).coerceIn(0.05f, 1.4f),
                                                    height = (evalM.height + (deltaPos.y * 2f) / h).coerceIn(0.05f, 1.4f)
                                                )
                                            )
                                        }
                                    }
                                    GizmoDragMode.MOVE -> {
                                        if (deltaPos != Offset.Zero) {
                                            liveOnApplyDelta(
                                                deltaPos.x / w,
                                                deltaPos.y / h,
                                                1f,
                                                0f
                                            )
                                        }
                                    }
                                    GizmoDragMode.SCALE -> {
                                        val curDist = hypot(
                                            curCanvas.x - centerPx.x,
                                            curCanvas.y - centerPx.y
                                        ).coerceAtLeast(10f)
                                        val mult = (curDist / prevDistFromCenter.coerceAtLeast(10f))
                                            .coerceIn(0.85f, 1.18f)
                                        prevDistFromCenter = curDist
                                        liveOnApplyDelta(0f, 0f, mult, 0f)
                                    }
                                    GizmoDragMode.ROTATE -> {
                                        val curAngle = Math.toDegrees(
                                            atan2(
                                                (curCanvas.y - centerPx.y).toDouble(),
                                                (curCanvas.x - centerPx.x).toDouble()
                                            )
                                        ).toFloat()
                                        var deltaDeg = curAngle - prevAngleDeg
                                        if (deltaDeg > 180f) deltaDeg -= 360f
                                        if (deltaDeg < -180f) deltaDeg += 360f
                                        prevAngleDeg = curAngle
                                        liveOnApplyDelta(0f, 0f, 1f, deltaDeg)
                                    }
                                    GizmoDragMode.NONE -> Unit
                                }
                            }
                        }
                    }
                }
            }
            .testTag("preview_viewport_container"),
        contentAlignment = Alignment.Center
    ) {
        if (!hasAnyClips) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(20.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AddPhotoAlternate,
                    contentDescription = "Empty timeline",
                    tint = colors.textMuted,
                    modifier = Modifier.size(38.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Add videos or stills to begin editing",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onImportMediaClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("empty_import_media_button")
                ) {
                    Text("Import Media", style = MaterialTheme.typography.labelLarge)
                }
            }
        } else {
            // Inner project-aspect composition box sized accurately inside available space with 1dp gray border
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp),
                contentAlignment = Alignment.Center
            ) {
                val availW = maxWidth
                val availH = maxHeight
                val byW = availW / projectAspect
                val (fitW, fitH) = if (byW <= availH) {
                    availW to byW
                } else {
                    (availH * projectAspect) to availH
                }
                Box(
                    modifier = Modifier
                        .size(fitW, fitH)
                        .clipToBounds()
                        .background(colors.canvas)
                        .border(1.dp, Color(0xFF71717A))
                        .onSizeChanged { canvasSize = it }
                        .onGloballyPositioned { coords ->
                            innerOrigin = coords.boundsInParent().topLeft
                        }
                        .testTag("preview_aspect_frame")
                ) {
                    // The composite bitmap is the paused still (exact frames, full grade/FX/transition
                    // shading). While playing it would double-draw under the live lanes, so it is
                    // only shown when paused; the lanes carry grade/FX/masks live via GradedVideoView.
                    if (!isPlaying && bitmap != null) {
                        val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
                        Image(
                            bitmap = imageBitmap,
                            contentDescription = "Video composition preview",
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    val laneTracks = if (timelineTracks.isNotEmpty()) timelineTracks.filter { !it.isAudio && it.isVisible } else videoTrackOrder.mapNotNull { id -> TimelineTrack(id = id, label = id, isAudio = false) }
                    // Snapshot for RenderMath. Callers pass a frozen RenderProject; this fallback
                    // covers call sites that only hand over clips/tracks (e.g. MasteringScreen).
                    val snapshot = renderProject ?: remember(projectWidth, projectHeight, timelineTracks, timelineClips) {
                        RenderProject(
                            width = projectWidth.coerceAtLeast(2),
                            height = projectHeight.coerceAtLeast(2),
                            fps = 30,
                            tracks = timelineTracks,
                            clips = timelineClips,
                            assets = emptyMap()
                        )
                    }
                    // The compositor draws reversed tracks so the top UI track lands on top; match it here.
                    laneTracks.reversed().forEach { track ->
                        val clip = timelineClips.firstOrNull { it.trackId == track.id && (it.type == MediaType.VIDEO || it.type == MediaType.IMAGE) && playheadMs >= it.startTimeMs && playheadMs < it.endTimeMs }
                        if (clip?.type == MediaType.IMAGE) {
                            // Still images are drawn from the decoded bitmap, not through a lane
                            // player: ExoPlayer's image renderer only writes into a TextureView's
                            // own surface, never into an arbitrary Surface, so a GradedVideoView
                            // would stay blank. Same transform math as the video lanes.
                            val stillBmp = remember(clip.id, clip.uriString, canvasSize.width, canvasSize.height) {
                                decodeStillBitmap(context, clip.uriString, canvasSize.width.coerceAtLeast(2), canvasSize.height.coerceAtLeast(2))
                            }
                            if (stillBmp != null) {
                                val tr = TransformMath.evaluateAt(clip, playheadMs)
                                val sAspect = clip.sourceWidth.coerceAtLeast(1).toFloat() / clip.sourceHeight.coerceAtLeast(1)
                                val pAspect = projectWidth.coerceAtLeast(1).toFloat() / projectHeight.coerceAtLeast(1)
                                val fX = if (sAspect < pAspect) sAspect / pAspect else 1f
                                val fY = if (sAspect > pAspect) pAspect / sAspect else 1f
                                Image(
                                    bitmap = stillBmp.asImageBitmap(),
                                    contentDescription = null,
                                    contentScale = ContentScale.FillBounds,
                                    modifier = Modifier.fillMaxSize().graphicsLayer {
                                        alpha = tr.opacity.coerceIn(0f, 1f)
                                        scaleX = tr.scale * fX; scaleY = tr.scale * fY
                                        translationX = tr.offsetX * size.width
                                        translationY = tr.offsetY * size.height
                                        rotationZ = tr.rotationDeg
                                    }
                                )
                            }
                        } else if (lanePlayer != null) {
                            TimelineVideoLane(
                                renderProject = snapshot,
                                track = track,
                                clip = clip,
                                playheadMs = playheadMs,
                                projectWidth = projectWidth,
                                projectHeight = projectHeight,
                                lanePlayer = lanePlayer,
                                activeSlot = laneActiveByTrack[track.id] ?: 0,
                                bypassGradeForClipId = bypassGradeForClipId,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        // Text/caption/shape overlays are not player surfaces: draw a cached bitmap for
                        // the active overlay clip at this lane's z position so it moves during playback.
                        // Sized to the canvas so text scale matches the paused composite.
                        val overlayW = canvasSize.width.coerceAtLeast(2)
                        val overlayH = canvasSize.height.coerceAtLeast(2)
                        timelineClips.filter { it.trackId == track.id && (it.type == MediaType.TEXT || it.type == MediaType.CAPTION || it.type == MediaType.SHAPE) && playheadMs >= it.startTimeMs && playheadMs < it.endTimeMs }
                            .forEach { overlay ->
                                val overlayBmp = remember(overlay.id, overlay.hashCode(), playheadMs / 250L, overlayW, overlayH) {
                                    val local = (playheadMs - overlay.startTimeMs).coerceIn(0L, overlay.durationMs)
                                    when {
                                        overlay.type == MediaType.SHAPE && overlay.shapeSpec != null ->
                                            com.example.engine.ShapeAndMaskEngine.renderShapeBitmap(overlay.shapeSpec, local, overlayW, overlayH)
                                        overlay.type == MediaType.SHAPE ->
                                            com.example.engine.ShapeAndMaskEngine.renderShapeBitmap(com.example.model.ClipShapeSpec(), local, overlayW, overlayH)
                                        else ->
                                            com.example.engine.SrtParserAndFontEngine.renderYouTubeCaptionBitmap(clip = overlay, localMs = local, w = overlayW, h = overlayH)
                                    }
                                }
                                val tr = TransformMath.evaluateAt(overlay, playheadMs)
                                Image(
                                    bitmap = overlayBmp.asImageBitmap(),
                                    contentDescription = null,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize().graphicsLayer {
                                        alpha = tr.opacity.coerceIn(0f, 1f)
                                        scaleX = tr.scale; scaleY = tr.scale
                                        translationX = tr.offsetX * size.width
                                        translationY = tr.offsetY * size.height
                                        rotationZ = tr.rotationDeg
                                    }
                                )
                            }
                    }
                }
            }

            // Full-viewport Gizmo Overlay so handles & outlines extending into letterbox/pillarbox margins stay visible & clickable
            if (activeSelectedClips.isNotEmpty() && canvasSize.width > 1 && canvasSize.height > 1) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("preview_gizmo_canvas")
                ) {
                    val canvasW = canvasSize.width.toFloat()
                    val canvasH = canvasSize.height.toFloat()

                    withTransform({
                        translate(left = innerOrigin.x, top = innerOrigin.y)
                    }) {
                        // Individual outlines when multiple clips are selected
                        if (activeSelectedClips.size > 1) {
                            activeSelectedClips.forEach { clip ->
                                val tr = TransformMath.evaluateAt(clip, playheadMs)
                                val g = TransformMath.computeGizmoGeometry(
                                    clip = clip,
                                    transform = tr,
                                    canvasWidth = canvasW,
                                    canvasHeight = canvasH,
                                    rotHandleDistancePx = 24.dp.toPx(),
                                    playheadMs = playheadMs
                                )
                                val subPath = Path().apply {
                                    moveTo(g.topLeft.first, g.topLeft.second)
                                    lineTo(g.topRight.first, g.topRight.second)
                                    lineTo(g.bottomRight.first, g.bottomRight.second)
                                    lineTo(g.bottomLeft.first, g.bottomLeft.second)
                                    close()
                                }
                                drawPath(
                                    path = subPath,
                                    color = colors.clipBlue.copy(alpha = 0.85f),
                                    style = Stroke(width = 1.2.dp.toPx())
                                )
                            }
                        }

                        val geom = TransformMath.computeGroupGizmoGeometry(
                            activeSelectedClips = activeSelectedClips,
                            playheadMs = playheadMs,
                            canvasWidth = canvasW,
                            canvasHeight = canvasH,
                            rotHandleDistancePx = 28.dp.toPx()
                        ) ?: return@withTransform

                        if (activeSelectedClips.size == 1) {
                            if (abs(evaluatedPrimary.offsetX) < 0.01f) {
                                drawLine(
                                    color = colors.accent.copy(alpha = 0.45f),
                                    start = Offset(canvasW / 2f, 0f),
                                    end = Offset(canvasW / 2f, canvasH),
                                    strokeWidth = 1.dp.toPx()
                                )
                            }
                            if (abs(evaluatedPrimary.offsetY) < 0.01f) {
                                drawLine(
                                    color = colors.accent.copy(alpha = 0.45f),
                                    start = Offset(0f, canvasH / 2f),
                                    end = Offset(canvasW, canvasH / 2f),
                                    strokeWidth = 1.dp.toPx()
                                )
                            }
                        }

                        val path = Path().apply {
                            moveTo(geom.topLeft.first, geom.topLeft.second)
                            lineTo(geom.topRight.first, geom.topRight.second)
                            lineTo(geom.bottomRight.first, geom.bottomRight.second)
                            lineTo(geom.bottomLeft.first, geom.bottomLeft.second)
                            close()
                        }
                        drawPath(
                            path = path,
                            color = colors.accent,
                            style = Stroke(width = 1.8.dp.toPx())
                        )

                        val topMidX = (geom.topLeft.first + geom.topRight.first) / 2f
                        val topMidY = (geom.topLeft.second + geom.topRight.second) / 2f
                        drawLine(
                            color = colors.accent,
                            start = Offset(topMidX, topMidY),
                            end = Offset(geom.rotationHandle.first, geom.rotationHandle.second),
                            strokeWidth = 1.4.dp.toPx()
                        )
                        drawCircle(
                            color = colors.accent,
                            radius = 6.5.dp.toPx(),
                            center = Offset(geom.rotationHandle.first, geom.rotationHandle.second)
                        )
                        drawCircle(
                            color = Color.White,
                            radius = 6.5.dp.toPx(),
                            center = Offset(geom.rotationHandle.first, geom.rotationHandle.second),
                            style = Stroke(width = 1.5.dp.toPx())
                        )

                        listOf(geom.topLeft, geom.topRight, geom.bottomRight, geom.bottomLeft).forEach { (cx, cy) ->
                            drawCircle(
                                color = Color.White,
                                radius = 6.dp.toPx(),
                                center = Offset(cx, cy)
                            )
                            drawCircle(
                                color = colors.accent,
                                radius = 6.dp.toPx(),
                                center = Offset(cx, cy),
                                style = Stroke(width = 2.dp.toPx())
                            )
                        }

                        // Interactive Mask Overlay Guide when Masks Tab is active
                        val mask = activeMask
                        if (mask != null && primaryClip != null) {
                            val localMs = TransformMath.clampClipLocalMs(primaryClip, playheadMs)
                            val em = ShapeAndMaskEngine.evaluateMaskAt(mask, localMs)
                            val cx = em.centerX * canvasW
                            val cy = em.centerY * canvasH
                            val mw = em.width * canvasW
                            val mh = em.height * canvasH
                            val maskColor = Color(0xFF00E5FF)

                            withTransform({
                                rotate(degrees = em.rotationDeg, pivot = Offset(cx, cy))
                            }) {
                                when (em.type) {
                                    MaskType.CIRCLE, MaskType.TRACKING -> {
                                        drawOval(
                                            color = maskColor,
                                            topLeft = Offset(cx - mw / 2f, cy - mh / 2f),
                                            size = androidx.compose.ui.geometry.Size(mw, mh),
                                            style = Stroke(width = 1.8.dp.toPx())
                                        )
                                    }
                                    MaskType.RECTANGLE -> {
                                        drawRoundRect(
                                            color = maskColor,
                                            topLeft = Offset(cx - mw / 2f, cy - mh / 2f),
                                            size = androidx.compose.ui.geometry.Size(mw, mh),
                                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(em.cornerRadius * minOf(mw, mh)),
                                            style = Stroke(width = 1.8.dp.toPx())
                                        )
                                    }
                                    MaskType.LINEAR_GRADIENT -> {
                                        drawLine(
                                            color = maskColor,
                                            start = Offset(cx - mw, cy),
                                            end = Offset(cx + mw, cy),
                                            strokeWidth = 2.dp.toPx()
                                        )
                                    }
                                    MaskType.POLYGON, MaskType.BEZIER -> {
                                        if (em.points.size >= 3) {
                                            val poly = Path().apply {
                                                em.points.forEachIndexed { i, pt ->
                                                    val px = pt.x * canvasW
                                                    val py = pt.y * canvasH
                                                    if (i == 0) moveTo(px, py) else lineTo(px, py)
                                                }
                                                close()
                                            }
                                            drawPath(poly, color = maskColor, style = Stroke(width = 1.8.dp.toPx()))
                                        }
                                    }
                                    else -> Unit
                                }
                                drawCircle(color = maskColor, radius = 5.dp.toPx(), center = Offset(cx, cy))
                                drawCircle(color = Color.White, radius = 5.5.dp.toPx(), center = Offset(cx + mw / 2f, cy))
                                drawCircle(color = maskColor, radius = 5.5.dp.toPx(), center = Offset(cx + mw / 2f, cy), style = Stroke(2.dp.toPx()))
                            }
                        }
                    }
                }
            }
        }

        if (isPickingChromaColor) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.panel.copy(alpha = 0.92f))
                    .border(1.dp, colors.accent, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
                    .testTag("chroma_eyedropper_banner"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Rounded.Colorize, contentDescription = null, tint = colors.accent, modifier = Modifier.size(15.dp))
                Text(
                    text = "Tap or drag on clip to remove color",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.accent
                )
            }
        } else if (activeSelectedClips.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.panel.copy(alpha = 0.85f))
                    .border(0.5.dp, colors.border, RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val badgeText = if (activeSelectedClips.size > 1) {
                    "${activeSelectedClips.size} clips grouped · Drag / Pinch"
                } else {
                    "${primaryClip!!.name} · ${(evaluatedPrimary.scale * 100).toInt()}% · ${evaluatedPrimary.rotationDeg.toInt()}°"
                }
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.accent
                )
            }
        }

        val loupeHex = hoveredPickHex
        val loupePos = hoveredPickPos
        if (isPickingChromaColor && loupeHex != null && loupePos != null) {
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (loupePos.x - 20.dp.toPx()).roundToInt(),
                            (loupePos.y - 52.dp.toPx()).roundToInt()
                        )
                    }
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(loupeHex))
                    .border(2.5.dp, Color.White, CircleShape)
            )
        }

        IconButton(
            onClick = onToggleFullscreen,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(6.dp)
                .minimumInteractiveComponentSize()
                .testTag("preview_fullscreen_button")
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(colors.panel.copy(alpha = 0.78f))
                    .border(0.5.dp, colors.border, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isFullscreen) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                    contentDescription = if (isFullscreen) "Exit fullscreen preview" else "Fullscreen preview",
                    tint = colors.textPrimary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
