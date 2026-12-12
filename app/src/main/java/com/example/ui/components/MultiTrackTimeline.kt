package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Diamond
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.engine.AudioWaveformExtractor
import com.example.engine.TimelineEngine
import com.example.engine.formatDurationShort
import com.example.engine.formatRulerTime
import com.example.engine.formatTimecode
import com.example.model.ActiveInspectorTab
import com.example.model.MediaAsset
import com.example.model.MediaType
import com.example.model.ShapeType
import com.example.model.TimelineClip
import com.example.model.TimelineTrack
import com.example.model.TrackCategory
import com.example.ui.theme.LocalGradenColors
import com.example.ui.theme.TimecodeSmallStyle
import kotlin.math.abs
import kotlin.math.roundToInt

data class TimelineDropMetrics(
    val lanesBoundsInRoot: Rect = Rect.Zero,
    val horizontalScrollPx: Int = 0,
    val laneViewportWidthPx: Int = 600,
    val laneHeightPx: Float = 120f,
    val zoomPxPerSec: Float = 86f
) {
    fun hitTestDropSlot(rootOffset: Offset, trackCount: Int): Pair<Int, Long>? {
        if (lanesBoundsInRoot == Rect.Zero) return null
        val expanded = lanesBoundsInRoot.inflate(36f)
        if (!expanded.contains(rootOffset)) return null
        val localY = rootOffset.y - lanesBoundsInRoot.top
        val slotIndex = if (localY < 0f) -1 else (localY / laneHeightPx.coerceAtLeast(20f)).toInt()
            .coerceIn(0, trackCount)
        val halfViewport = laneViewportWidthPx / 2f
        val contentX = (rootOffset.x - lanesBoundsInRoot.left) + horizontalScrollPx - halfViewport
        val timeMs = ((contentX / zoomPxPerSec.coerceAtLeast(10f)) * 1000f).toLong().coerceAtLeast(0L)
        return slotIndex to timeMs
    }
}

@Composable
fun MultiTrackTimeline(
    tracks: List<TimelineTrack>,
    clips: List<TimelineClip>,
    playheadMs: Long,
    totalDurationMs: Long,
    fps: Int,
    selectedClipIds: Set<String>,
    isMultiSelectMode: Boolean,
    contextMenuClipId: String?,
    activeInspectorTab: ActiveInspectorTab,
    zoomPxPerSec: Float,
    snapGuideMs: Long? = null,
    compactMode: Boolean = false,
    externalDragAsset: MediaAsset? = null,
    externalDropSlotIndex: Int? = null,
    onDropMetricsChanged: ((TimelineDropMetrics) -> Unit)? = null,
    onSeek: (Long) -> Unit,
    onSelectClip: (String?, Boolean) -> Unit,
    onToggleMultiSelectMode: () -> Unit,
    onToggleClipMultiSelect: (String) -> Unit,
    onLongPressClip: (String) -> Unit,
    onDismissContextMenu: () -> Unit,
    onDragSnapPreview: (String, Long) -> Unit = { _, _ -> },
    onClearDragSnapPreview: () -> Unit = {},
    onMoveClipWithTrack: (String, Long, Int) -> Unit,
    onTrimClip: (String, Long, Long) -> Unit,
    onMoveClipTrack: (String, Int) -> Unit,
    onZoomChange: (Float) -> Unit,
    onToggleTrackLock: (String) -> Unit,
    onToggleTrackVisible: (String) -> Unit,
    onToggleTrackMute: (String) -> Unit,
    onAddTrackOfCategory: (TrackCategory) -> Unit = {},
    onRenameTrack: (String, String) -> Unit = { _, _ -> },
    onMoveTrackLayerUp: (String) -> Unit = {},
    onMoveTrackLayerDown: (String) -> Unit = {},
    onAddMediaClick: () -> Unit,
    onAddTextClick: () -> Unit,
    onAddCaptionClick: () -> Unit,
    onAddShapeClick: (ShapeType) -> Unit = {},
    onImportAudioClick: () -> Unit,
    onEditTextClick: (TimelineClip) -> Unit,
    onSplitClick: () -> Unit,
    onRippleDeleteClick: () -> Unit,
    onOpenColorClick: () -> Unit,
    onOpenMasteringClick: () -> Unit = {},
    onOpenExportClick: () -> Unit,
    onOpenInspectorTab: (ActiveInspectorTab) -> Unit = {},
    onToggleKeyframeAtPlayhead: () -> Unit,
    onOpenEasePanel: (String) -> Unit = {},
    onResetTransform: () -> Unit,
    onCycleSpeedClick: () -> Unit,
    onToggleClipMuteClick: () -> Unit,
    onUnlinkClick: (String) -> Unit,
    onMatchAudioClipClick: (String) -> Unit = {},
    hasCopiedEffects: Boolean = false,
    copiedEffectsIsAudio: Boolean? = null,
    onCopyEffectsClick: (String) -> Unit = {},
    onPasteEffectsClick: (String) -> Unit = {},
    onTranscribeClipClick: (String) -> Unit = {},
    onOpenAiToolsClick: (String) -> Unit = {},
    onDuplicateClick: () -> Unit,
    onDeleteClick: () -> Unit,
    easePanelClipId: String? = null,
    onSetKeyframeEase: (String, com.example.model.KeyframeEase, List<com.example.model.KeyCurvePoint>?) -> Unit = { _, _, _ -> },
    onCloseEasePanel: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = LocalGradenColors.current
    val density = LocalDensity.current
    val horizontalScroll = rememberScrollState()
    val verticalScroll = rememberScrollState()

    val headerWidth = 54.dp
    val laneHeight = if (compactMode) 40.dp else 52.dp
    val laneHeightPx = with(density) { laneHeight.toPx() }
    val timelineTotalMs = (totalDurationMs + 6000L).coerceAtLeast(15_000L)

    var laneViewportWidthPx by remember { mutableIntStateOf(600) }
    var lanesBoundsInRoot by remember { mutableStateOf(Rect.Zero) }
    var internalDragHoverSlot by remember { mutableStateOf<Pair<Int, TrackCategory>?>(null) }
    var draggingClipId by remember { mutableStateOf<String?>(null) }
    var showHeaderTrackMenu by remember { mutableStateOf(false) }

    val halfViewportDp = with(density) { (laneViewportWidthPx / 2f).toDp() }
    val contentWidthDp = with(density) { ((timelineTotalMs / 1000f) * zoomPxPerSec).toDp().coerceAtLeast(400.dp) }
    var lastUserScrollMs by remember { mutableLongStateOf(0L) }
    val liveTotalDurationMs by rememberUpdatedState(totalDurationMs)
    val liveOnSeek by rememberUpdatedState(onSeek)
    val liveZoomPxPerSec by rememberUpdatedState(zoomPxPerSec)

    LaunchedEffect(lanesBoundsInRoot, horizontalScroll.value, laneViewportWidthPx, laneHeightPx, zoomPxPerSec) {
        onDropMetricsChanged?.invoke(
            TimelineDropMetrics(
                lanesBoundsInRoot = lanesBoundsInRoot,
                horizontalScrollPx = horizontalScroll.value,
                laneViewportWidthPx = laneViewportWidthPx,
                laneHeightPx = laneHeightPx,
                zoomPxPerSec = zoomPxPerSec
            )
        )
    }

    // Continuous user-scroll -> playhead seek (tracks fling/drag settle so auto-follow never fights back)
    LaunchedEffect(horizontalScroll) {
        snapshotFlow { horizontalScroll.isScrollInProgress to horizontalScroll.value }
            .collect { (scrolling, scrollPx) ->
                if (scrolling) {
                    lastUserScrollMs = System.currentTimeMillis()
                    val targetMs = ((scrollPx / liveZoomPxPerSec) * 1000f).toLong()
                        .coerceIn(0L, liveTotalDurationMs.coerceAtLeast(1000L))
                    liveOnSeek(targetMs)
                }
            }
    }

    LaunchedEffect(playheadMs, zoomPxPerSec) {
        val elapsedSinceUserScroll = System.currentTimeMillis() - lastUserScrollMs
        if (!horizontalScroll.isScrollInProgress && elapsedSinceUserScroll > 140L) {
            val targetScrollPx = ((playheadMs / 1000f) * zoomPxPerSec).roundToInt()
            if (abs(horizontalScroll.value - targetScrollPx) > 2) {
                horizontalScroll.scrollTo(targetScrollPx)
            }
        }
    }

    val selectedClips = remember(clips, selectedClipIds) {
        clips.filter { it.id in selectedClipIds }
    }

    val activeHoverSlot = externalDropSlotIndex ?: internalDragHoverSlot?.first
    val activeHoverCategory = when {
        externalDragAsset != null -> when (externalDragAsset.type) {
            MediaType.AUDIO -> TrackCategory.AUDIO
            MediaType.TEXT, MediaType.CAPTION -> TrackCategory.TEXT
            MediaType.SHAPE -> TrackCategory.SHAPE
            MediaType.IMAGE, MediaType.VIDEO -> TrackCategory.VIDEO
        }
        internalDragHoverSlot != null -> internalDragHoverSlot?.second
        else -> null
    }

    val halfViewportPx = laneViewportWidthPx / 2f
    val visibleStartMs = (((horizontalScroll.value - halfViewportPx) / zoomPxPerSec.coerceAtLeast(10f)) * 1000f)
        .toLong()
        .coerceAtLeast(0L)
    val visibleEndMs = ((((horizontalScroll.value + laneViewportWidthPx - halfViewportPx) / zoomPxPerSec.coerceAtLeast(10f)) * 1000f) + 1200L)
        .toLong()
        .coerceAtLeast(visibleStartMs + 2000L)
    val clipsByTrack = remember(clips) {
        clips.groupBy { it.trackId }
    }
    val pinnedIds = remember(selectedClipIds, draggingClipId) {
        if (draggingClipId != null) selectedClipIds + draggingClipId!! else selectedClipIds
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.canvas)
    ) {
        // Timeline Ruler + Tracks Area with Fixed Center Playhead
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        var prevDist = 0f
                        while (true) {
                            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (pressed.size >= 2) {
                                val p0 = pressed[0].position
                                val p1 = pressed[1].position
                                val dist = (p0 - p1).getDistance().coerceAtLeast(8f)
                                if (prevDist > 0f && abs(dist - prevDist) > 1.5f) {
                                    val factor = (dist / prevDist).coerceIn(0.84f, 1.18f)
                                    val nextZoom = (liveZoomPxPerSec * factor).coerceIn(12f, 360f)
                                    onZoomChange(nextZoom)
                                }
                                prevDist = dist
                                event.changes.forEach { it.consume() }
                            } else {
                                prevDist = 0f
                            }
                        }
                    }
                }
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Ruler Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                        .background(colors.canvas)
                ) {
                    Box(
                        modifier = Modifier
                            .width(headerWidth)
                            .fillMaxHeight()
                            .background(colors.canvas),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "$fps fps",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textMuted
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .onSizeChanged { laneViewportWidthPx = it.width }
                            .horizontalScroll(horizontalScroll)
                    ) {
                        Row(modifier = Modifier.fillMaxHeight()) {
                            Spacer(modifier = Modifier.width(halfViewportDp))
                            Box(
                                modifier = Modifier
                                    .width(contentWidthDp)
                                    .fillMaxHeight()
                                    .pointerInput(zoomPxPerSec, totalDurationMs) {
                                        detectTapGestures { offset ->
                                            val targetMs = ((offset.x / zoomPxPerSec) * 1000f).toLong()
                                                .coerceIn(0L, totalDurationMs.coerceAtLeast(1000L))
                                            onSeek(targetMs)
                                        }
                                    }
                            ) {
                                val stepSec = when {
                                    zoomPxPerSec < 22f -> 10
                                    zoomPxPerSec < 40f -> 5
                                    zoomPxPerSec < 64f -> 2
                                    else -> 1
                                }
                                val totalSec = (timelineTotalMs / 1000L).toInt()
                                val firstVisibleSec = ((visibleStartMs / 1000L).toInt() - stepSec).coerceIn(0, totalSec)
                                val lastVisibleSec = ((visibleEndMs / 1000L).toInt() + stepSec).coerceIn(firstVisibleSec, totalSec)
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    for (s in firstVisibleSec..lastVisibleSec) {
                                        val x = s * zoomPxPerSec
                                        val isMajor = s % stepSec == 0
                                        if (!isMajor && zoomPxPerSec < 28f) continue
                                        drawLine(
                                            color = if (isMajor) colors.textMuted else colors.border,
                                            start = Offset(x, size.height - if (isMajor) 8.dp.toPx() else 4.dp.toPx()),
                                            end = Offset(x, size.height),
                                            strokeWidth = 1.dp.toPx()
                                        )
                                    }
                                }
                                val labelStartSec = (firstVisibleSec / stepSec) * stepSec
                                for (s in labelStartSec..lastVisibleSec step stepSec) {
                                    val xDp = with(density) { (s * zoomPxPerSec).toDp() }
                                    Text(
                                        text = formatRulerTime(s * 1000L),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.textMuted,
                                        modifier = Modifier.offset(x = xDp + 2.dp, y = 2.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(halfViewportDp))
                        }
                    }
                }

                // Hover Drop Banner when dragging clip or Media Bin item above all tracks
                if (activeHoverSlot != null && activeHoverSlot < 0 && activeHoverCategory != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = headerWidth, end = 8.dp, bottom = 3.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.accentContainer)
                            .border(1.dp, colors.accent, RoundedCornerShape(6.dp))
                            .padding(vertical = 3.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "+ Drop to create new ${activeHoverCategory.name.lowercase().replaceFirstChar { it.uppercase() }} track",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.accent
                        )
                    }
                }

                // Tracks Scroll Area
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(verticalScroll)
                ) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        // Sticky Left Track Headers + "+ Track" Chooser
                        Column(
                            modifier = Modifier
                                .width(headerWidth)
                                .background(colors.canvas)
                        ) {
                            tracks.forEachIndexed { trackIdx, track ->
                                val canMoveUp = trackIdx > 0 && tracks[trackIdx - 1].isAudio == track.isAudio
                                val canMoveDown = trackIdx < tracks.lastIndex && tracks[trackIdx + 1].isAudio == track.isAudio
                                TrackHeaderCell(
                                    track = track,
                                    height = laneHeight,
                                    canMoveUp = canMoveUp,
                                    canMoveDown = canMoveDown,
                                    onToggleLock = { onToggleTrackLock(track.id) },
                                    onToggleVisible = { onToggleTrackVisible(track.id) },
                                    onToggleMute = { onToggleTrackMute(track.id) },
                                    onRenameTrack = { newName -> onRenameTrack(track.id, newName) },
                                    onMoveLayerUp = { onMoveTrackLayerUp(track.id) },
                                    onMoveLayerDown = { onMoveTrackLayerDown(track.id) },
                                    onAddTrackOfCategory = { onAddTrackOfCategory(track.category) }
                                )
                            }
                            if (!compactMode) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp, vertical = 4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(colors.card)
                                            .border(0.6.dp, colors.border, RoundedCornerShape(6.dp))
                                            .clickable { showHeaderTrackMenu = true }
                                            .padding(vertical = 5.dp)
                                            .testTag("timeline_header_add_track"),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = "Add Track",
                                            tint = colors.accent,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = "Track",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.accent
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = showHeaderTrackMenu,
                                        onDismissRequest = { showHeaderTrackMenu = false },
                                        containerColor = colors.panel
                                    ) {
                                        TrackCategory.entries.forEach { cat ->
                                            DropdownMenuItem(
                                                text = { Text("${cat.prefix} · ${cat.displayName}", color = colors.textPrimary) },
                                                onClick = {
                                                    showHeaderTrackMenu = false
                                                    onAddTrackOfCategory(cat)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Horizontally Scrolling Track Lanes (No .clip() on rows so dragged clip floats cleanly over tracks!)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .onGloballyPositioned { coords ->
                                    lanesBoundsInRoot = coords.boundsInRoot()
                                }
                                .horizontalScroll(horizontalScroll)
                        ) {
                            Row {
                                Spacer(modifier = Modifier.width(halfViewportDp))
                                Box(modifier = Modifier.width(contentWidthDp)) {
                                    Column {
                                        tracks.forEachIndexed { trackIdx, track ->
                                            val allTrackClips = clipsByTrack[track.id].orEmpty()
                                            val trackClips = TimelineEngine.filterVisibleTrackClips(
                                                trackClips = allTrackClips,
                                                windowStartMs = visibleStartMs,
                                                windowEndMs = visibleEndMs,
                                                pinnedClipIds = pinnedIds
                                            )
                                            val trackHasDraggingClip = allTrackClips.any { it.id == draggingClipId }
                                            val isHoverTarget = activeHoverSlot == trackIdx
                                            val willSpawnNewTrack = isHoverTarget &&
                                                activeHoverCategory != null &&
                                                track.category != activeHoverCategory
                                            Box(
                                                modifier = Modifier
                                                    .zIndex(if (trackHasDraggingClip) 40f else 0f)
                                                    .fillMaxWidth()
                                                    .height(laneHeight)
                                                    .padding(vertical = 2.dp)
                                                    .background(
                                                        color = if (isHoverTarget) colors.accentContainer.copy(alpha = 0.25f) else colors.panel,
                                                        shape = RoundedCornerShape(8.dp)
                                                    )
                                                    .border(
                                                        width = if (isHoverTarget) 1.4.dp else 0.5.dp,
                                                        color = if (isHoverTarget) colors.accent else colors.borderSubtle,
                                                        shape = RoundedCornerShape(8.dp)
                                                    )
                                                    .pointerInput(track.id) {
                                                        detectTapGestures { onSelectClip(null, false) }
                                                    }
                                            ) {
                                                if (willSpawnNewTrack && activeHoverCategory != null) {
                                                    Text(
                                                        text = "+ New ${activeHoverCategory.prefix} track",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = colors.accent,
                                                        modifier = Modifier
                                                            .align(Alignment.CenterStart)
                                                            .padding(start = 10.dp)
                                                    )
                                                }
                                                val nextClipStartById = remember(allTrackClips) {
                                                    buildMap {
                                                        for (idx in 0 until allTrackClips.size - 1) {
                                                            put(allTrackClips[idx].id, allTrackClips[idx + 1].startTimeMs)
                                                        }
                                                    }
                                                }
                                                trackClips.forEach { clip ->
                                                    TimelineClipBlock(
                                                        clip = clip,
                                                        nextClipStartMs = nextClipStartById[clip.id],
                                                        trackIndex = trackIdx,
                                                        totalTracks = tracks.size,
                                                        isSelected = clip.id in selectedClipIds,
                                                        isMultiSelected = selectedClipIds.size > 1 && clip.id in selectedClipIds,
                                                        showContextMenu = clip.id == contextMenuClipId,
                                                        isLocked = track.isLocked,
                                                        isTrackMuted = track.isMuted,
                                                        zoomPxPerSec = zoomPxPerSec,
                                                        laneHeight = laneHeight - 4.dp,
                                                        laneHeightPx = laneHeightPx,
                                                        onSelect = { onSelectClip(clip.id, false) },
                                                        onLongPress = { onLongPressClip(clip.id) },
                                                        onDismissMenu = onDismissContextMenu,
                                                        onToggleMultiSelect = { onToggleClipMultiSelect(clip.id) },
                                                        onSplit = onSplitClick,
                                                        onRippleDelete = onRippleDeleteClick,
                                                        onDelete = onDeleteClick,
                                                        onDuplicate = onDuplicateClick,
                                                        onEffects = {
                                                            onDismissContextMenu()
                                                            onSelectClip(clip.id, false)
                                                            onOpenInspectorTab(
                                                                if (clip.type == MediaType.AUDIO) ActiveInspectorTab.AUDIO_MIX
                                                                else ActiveInspectorTab.EFFECTS
                                                            )
                                                        },
                                                        onOpenTransition = {
                                                            onSelectClip(clip.id, false)
                                                            onOpenInspectorTab(ActiveInspectorTab.TRANSITION)
                                                        },
                                                        onColor = onOpenColorClick,
                                                        onToggleKeyframe = onToggleKeyframeAtPlayhead,
                                                        onOpenEase = { onOpenEasePanel(clip.id) },
                                                        playheadMs = playheadMs,
                                                        onMoveTrackUp = { onMoveClipTrack(clip.id, -1) },
                                                        onMoveTrackDown = { onMoveClipTrack(clip.id, 1) },
                                                        onUnlink = { onUnlinkClick(clip.id) },
                                                        onMatchAudio = {
                                                            onDismissContextMenu()
                                                            onMatchAudioClipClick(clip.id)
                                                        },
                                                        hasCopiedEffects = hasCopiedEffects,
                                                        copiedEffectsIsAudio = copiedEffectsIsAudio,
                                                        onCopyEffects = {
                                                            onDismissContextMenu()
                                                            onCopyEffectsClick(clip.id)
                                                        },
                                                        onPasteEffects = {
                                                            onDismissContextMenu()
                                                            onPasteEffectsClick(clip.id)
                                                        },
                                                        onResetTransform = onResetTransform,
                                                        onDragStateChange = { active ->
                                                            draggingClipId = if (active) clip.id else null
                                                            if (!active) onClearDragSnapPreview()
                                                        },
                                                        onDragSnapPreview = onDragSnapPreview,
                                                        onDragHoverChange = { hover -> internalDragHoverSlot = hover },
                                                        onCommitMove = onMoveClipWithTrack,
                                                        onTrimDelta = { dStart, dEnd -> onTrimClip(clip.id, dStart, dEnd) }
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // Magnetic Snap Vertical Guide Line when snapping during drag
                                    if (snapGuideMs != null) {
                                        val snapXDp = with(density) { ((snapGuideMs / 1000f) * zoomPxPerSec).toDp() }
                                        Box(
                                            modifier = Modifier
                                                .zIndex(45f)
                                                .offset(x = snapXDp)
                                                .width(1.6.dp)
                                                .height(laneHeight * tracks.size.coerceAtLeast(1))
                                                .background(Color(0xFF22D3EE))
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(halfViewportDp))
                            }
                        }
                    }
                }
            }

            // FIXED CENTER PLAYHEAD LINE + TOP TIMECODE PILL
            val centerOffsetX = with(density) { headerWidth + (laneViewportWidthPx / 2f).toDp() }
            Column(
                modifier = Modifier
                    .offset(x = centerOffsetX - 32.dp)
                    .width(64.dp)
                    .fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.accent)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = formatTimecode(playheadMs, fps),
                        style = TimecodeSmallStyle,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .weight(1f)
                        .background(colors.accent)
                )
            }
        }

        // Keyframe ease panel: shown when a clip's Ease was invoked from its context menu.
        // It lives in the timeline's bottom panel area, above the contextual toolbar.
        val easeClip = easePanelClipId?.let { id -> clips.firstOrNull { it.id == id } }
        if (easeClip != null) {
            KeyframeEasePanel(
                clip = easeClip,
                playheadMs = playheadMs,
                onApplyEase = { ease, curve ->
                    onSetKeyframeEase(easeClip.id, ease, curve)
                },
                onClose = onCloseEasePanel
            )
        }

        // Clip-Type-Aware Contextual Bottom Toolbar
        if (!compactMode) {
            ContextualBottomToolbar(
                selectedClips = selectedClips,
                isMultiSelectMode = isMultiSelectMode,
                activeInspectorTab = activeInspectorTab,
                onToggleMultiSelect = onToggleMultiSelectMode,
                onAddMediaClick = onAddMediaClick,
                onAddTextClick = onAddTextClick,
                onAddCaptionClick = onAddCaptionClick,
                onAddShapeClick = onAddShapeClick,
                onImportAudioClick = onImportAudioClick,
                onOpenColorClick = onOpenColorClick,
                onOpenMasteringClick = onOpenMasteringClick,
                onOpenExportClick = onOpenExportClick,
                onEditTextClick = onEditTextClick,
                onSplitClick = onSplitClick,
                onRippleDeleteClick = onRippleDeleteClick,
                onOpenInspectorTab = onOpenInspectorTab,
                onResetTransform = onResetTransform,
                onCycleSpeedClick = onCycleSpeedClick,
                onToggleClipMuteClick = onToggleClipMuteClick,
                onUnlinkClick = onUnlinkClick,
                onDuplicateClick = onDuplicateClick,
                onDeleteClick = onDeleteClick,
                onTranscribeClipClick = onTranscribeClipClick,
                onOpenAiToolsClick = onOpenAiToolsClick,
                onDeselectClick = { onSelectClip(null, false) }
            )
        }
    }
}

@Composable
private fun TrackHeaderCell(
    track: TimelineTrack,
    height: androidx.compose.ui.unit.Dp,
    canMoveUp: Boolean = false,
    canMoveDown: Boolean = false,
    onToggleLock: () -> Unit,
    onToggleVisible: () -> Unit,
    onToggleMute: () -> Unit,
    onRenameTrack: (String) -> Unit = {},
    onMoveLayerUp: () -> Unit = {},
    onMoveLayerDown: () -> Unit = {},
    onAddTrackOfCategory: () -> Unit = {}
) {
    val colors = LocalGradenColors.current
    var showMenu by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    val trackTint = when (track.category) {
        TrackCategory.AUDIO -> colors.audioGreen
        TrackCategory.TEXT -> colors.textPurple
        TrackCategory.SHAPE -> colors.accent
        TrackCategory.VIDEO -> colors.clipBlue
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clickable { showMenu = true }
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .testTag("track_header_${track.id}"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = track.label,
                style = MaterialTheme.typography.labelMedium,
                color = trackTint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (track.isLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                    contentDescription = "Lock track ${track.label}",
                    tint = if (track.isLocked) colors.accent else colors.textMuted,
                    modifier = Modifier
                        .size(15.dp)
                        .clickable(onClick = onToggleLock)
                        .testTag("track_lock_${track.id}")
                )
                if (track.isAudio) {
                    Icon(
                        imageVector = if (track.isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = "Mute audio track ${track.label}",
                        tint = if (track.isMuted) colors.error else colors.textMuted,
                        modifier = Modifier
                            .size(15.dp)
                            .clickable(onClick = onToggleMute)
                            .testTag("track_mute_${track.id}")
                    )
                } else {
                    Icon(
                        imageVector = if (track.isVisible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                        contentDescription = "Toggle visibility ${track.label}",
                        tint = if (track.isVisible) colors.textMuted else colors.error,
                        modifier = Modifier
                            .size(15.dp)
                            .clickable(onClick = onToggleVisible)
                            .testTag("track_visible_${track.id}")
                    )
                }
            }
        }

        DropdownMenu(
            expanded = showMenu,
            onDismissRequest = { showMenu = false },
            containerColor = colors.panel
        ) {
            DropdownMenuItem(
                text = { Text("Rename Track", color = colors.textPrimary) },
                leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null, tint = colors.accent) },
                onClick = {
                    showMenu = false
                    showRenameDialog = true
                },
                modifier = Modifier.testTag("track_menu_rename_${track.id}")
            )
            if (canMoveUp) {
                DropdownMenuItem(
                    text = { Text("Move Layer Up", color = colors.textPrimary) },
                    leadingIcon = { Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = null, tint = colors.textSecondary) },
                    onClick = {
                        showMenu = false
                        onMoveLayerUp()
                    },
                    modifier = Modifier.testTag("track_menu_move_up_${track.id}")
                )
            }
            if (canMoveDown) {
                DropdownMenuItem(
                    text = { Text("Move Layer Down", color = colors.textPrimary) },
                    leadingIcon = { Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = colors.textSecondary) },
                    onClick = {
                        showMenu = false
                        onMoveLayerDown()
                    },
                    modifier = Modifier.testTag("track_menu_move_down_${track.id}")
                )
            }
            DropdownMenuItem(
                text = { Text("Add ${track.category.prefix} Track", color = trackTint) },
                leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, tint = trackTint) },
                onClick = {
                    showMenu = false
                    onAddTrackOfCategory()
                },
                modifier = Modifier.testTag("track_menu_add_${track.id}")
            )
        }
    }

    if (showRenameDialog) {
        var draftName by remember(track.id, showRenameDialog) { mutableStateOf(track.label) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = colors.panel,
            title = { Text("Rename Track", color = colors.textPrimary) },
            text = {
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { draftName = it },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("track_rename_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = draftName.trim()
                        if (trimmed.isNotEmpty()) onRenameTrack(trimmed)
                        showRenameDialog = false
                    },
                    enabled = draftName.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.testTag("track_rename_confirm")
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TimelineClipBlock(
    clip: TimelineClip,
    nextClipStartMs: Long?,
    trackIndex: Int,
    totalTracks: Int,
    isSelected: Boolean,
    isMultiSelected: Boolean,
    showContextMenu: Boolean,
    isLocked: Boolean,
    isTrackMuted: Boolean,
    zoomPxPerSec: Float,
    laneHeight: androidx.compose.ui.unit.Dp,
    laneHeightPx: Float,
    onSelect: () -> Unit,
    onLongPress: () -> Unit,
    onDismissMenu: () -> Unit,
    onToggleMultiSelect: () -> Unit,
    onSplit: () -> Unit,
    onRippleDelete: () -> Unit,
    onDelete: () -> Unit,
    onDuplicate: () -> Unit,
    onEffects: () -> Unit,
    onOpenTransition: () -> Unit,
    onColor: () -> Unit,
    onToggleKeyframe: () -> Unit,
    onOpenEase: () -> Unit = {},
    playheadMs: Long = 0L,
    onMoveTrackUp: () -> Unit,
    onMoveTrackDown: () -> Unit,
    onUnlink: () -> Unit,
    onMatchAudio: () -> Unit,
    hasCopiedEffects: Boolean = false,
    copiedEffectsIsAudio: Boolean? = null,
    onCopyEffects: () -> Unit = {},
    onPasteEffects: () -> Unit = {},
    onResetTransform: () -> Unit,
    onDragStateChange: (Boolean) -> Unit,
    onDragSnapPreview: (String, Long) -> Unit,
    onDragHoverChange: (Pair<Int, TrackCategory>?) -> Unit,
    onCommitMove: (String, Long, Int) -> Unit,
    onTrimDelta: (Long, Long) -> Unit
) {
    val colors = LocalGradenColors.current
    val density = LocalDensity.current
    val barLayout = remember(clip.startTimeMs, clip.durationMs, nextClipStartMs, zoomPxPerSec, density) {
        with(density) {
            TimelineEngine.computeClipBarLayout(
                clipStartMs = clip.startTimeMs,
                clipDurationMs = clip.durationMs,
                nextClipOnTrackStartMs = nextClipStartMs,
                zoomPxPerSec = zoomPxPerSec,
                minWidthPx = 6.dp.toPx(),
                trimHandleFullWidthPx = 14.dp.toPx(),
                trimHandleShowThresholdPx = 30.dp.toPx(),
                titleShowThresholdPx = 24.dp.toPx(),
                durationShowThresholdPx = 76.dp.toPx()
            )
        }
    }
    val startPx = barLayout.startPx
    val widthDp = with(density) { barLayout.widthPx.toDp() }
    val trimHandleDp = with(density) { barLayout.trimHandleWidthPx.toDp() }
    val trimEdgeGuardPx = if (barLayout.showTrimHandles) barLayout.trimHandleWidthPx else 0f

    // Live state wrappers so pointerInput never captures stale clip positions or callbacks!
    val liveClip by rememberUpdatedState(clip)
    val liveIsSelected by rememberUpdatedState(isSelected)
    val liveTrackIndex by rememberUpdatedState(trackIndex)
    val liveTotalTracks by rememberUpdatedState(totalTracks)
    val liveZoom by rememberUpdatedState(zoomPxPerSec)
    val liveIsLocked by rememberUpdatedState(isLocked)
    val liveLaneHeightPx by rememberUpdatedState(laneHeightPx)
    val liveOnCommitMove by rememberUpdatedState(onCommitMove)
    val liveOnTrimDelta by rememberUpdatedState(onTrimDelta)
    val liveOnSelect by rememberUpdatedState(onSelect)
    val liveOnLongPress by rememberUpdatedState(onLongPress)
    val liveOnDismissMenu by rememberUpdatedState(onDismissMenu)
    val liveShowContextMenu by rememberUpdatedState(showContextMenu)
    val liveOnDragStateChange by rememberUpdatedState(onDragStateChange)
    val liveOnDragSnapPreview by rememberUpdatedState(onDragSnapPreview)
    val liveOnDragHover by rememberUpdatedState(onDragHoverChange)

    var isDragging by remember { mutableStateOf(false) }
    var dragAccumX by remember { mutableFloatStateOf(0f) }
    var dragAccumY by remember { mutableFloatStateOf(0f) }

    val borderColor = when {
        isDragging -> Color.White
        isSelected -> colors.accent
        clip.type == MediaType.AUDIO -> colors.audioGreen
        clip.type == MediaType.TEXT || clip.type == MediaType.CAPTION -> colors.textPurple
        clip.type == MediaType.SHAPE -> colors.accent.copy(alpha = 0.7f)
        else -> colors.clipBlue
    }

    val containerColor = when (clip.type) {
        MediaType.AUDIO -> colors.audioGreenContainer
        MediaType.TEXT, MediaType.CAPTION -> colors.cardHigh
        MediaType.SHAPE -> colors.accentContainer
        else -> colors.clipBlueContainer
    }

    Box(
        modifier = Modifier
            .zIndex(if (isDragging) 12f else if (isSelected) 2f else 0f)
            .offset { IntOffset(startPx.roundToInt(), 0) }
            .graphicsLayer {
                if (isDragging) {
                    translationX = dragAccumX
                    translationY = dragAccumY
                    scaleX = 1.03f
                    scaleY = 1.03f
                    alpha = 0.92f
                }
            }
            .width(widthDp)
            .height(laneHeight)
            .clip(RoundedCornerShape(7.dp))
            .background(containerColor)
            .border(if (isSelected || isDragging) 1.8.dp else 0.8.dp, borderColor, RoundedCornerShape(7.dp))
            .pointerInput(clip.id) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    // Never open context menu or clip drag when touching the left/right trim edge handles
                    if (liveIsSelected && !liveIsLocked) {
                        val edgePx = trimEdgeGuardPx.coerceAtMost(size.width * 0.28f)
                        if (down.position.x <= edgePx || down.position.x >= size.width - edgePx) {
                            return@awaitEachGesture
                        }
                    }
                    val wasSelectedAtDown = liveIsSelected
                    val menuOpenAtDown = liveShowContextMenu
                    var dragStarted = false
                    var totalMove = 0f
                    val slop = viewConfiguration.touchSlop

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: break
                            if (!change.pressed) {
                                // Always consume release so parent track-lane tap never clears selection
                                change.consume()
                                break
                            }
                            val delta = change.positionChange()
                            if (!dragStarted) {
                                totalMove += delta.getDistance()
                                if (totalMove > slop) {
                                    if (liveIsLocked) {
                                        break
                                    }
                                    liveOnDismissMenu()
                                    dragStarted = true
                                    isDragging = true
                                    dragAccumX = 0f
                                    dragAccumY = 0f
                                    liveOnDragStateChange(true)
                                    liveOnSelect()
                                }
                            }
                            if (dragStarted) {
                                change.consume()
                                dragAccumX += delta.x
                                dragAccumY += delta.y
                                val deltaMs = ((dragAccumX / liveZoom) * 1000f).toLong()
                                val candidateStartMs = (liveClip.startTimeMs + deltaMs).coerceAtLeast(0L)
                                liveOnDragSnapPreview(liveClip.id, candidateStartMs)
                                val trackDelta = (dragAccumY / liveLaneHeightPx.coerceAtLeast(24f)).roundToInt()
                                val targetSlot = (liveTrackIndex + trackDelta).coerceIn(-1, liveTotalTracks)
                                liveOnDragHover(targetSlot to liveClip.trackCategory())
                            }
                        }
                    } finally {
                        if (dragStarted) {
                            val deltaMs = ((dragAccumX / liveZoom) * 1000f).toLong()
                            val targetStartMs = (liveClip.startTimeMs + deltaMs).coerceAtLeast(0L)
                            val trackDelta = (dragAccumY / liveLaneHeightPx.coerceAtLeast(24f)).roundToInt()
                            val targetSlot = (liveTrackIndex + trackDelta).coerceIn(-1, liveTotalTracks)
                            isDragging = false
                            dragAccumX = 0f
                            dragAccumY = 0f
                            liveOnDragStateChange(false)
                            liveOnDragHover(null)
                            liveOnCommitMove(liveClip.id, targetStartMs, targetSlot)
                        } else if (menuOpenAtDown) {
                            liveOnDismissMenu()
                        } else if (wasSelectedAtDown) {
                            liveOnLongPress()
                        } else {
                            liveOnDismissMenu()
                            liveOnSelect()
                        }
                    }
                }
            }
            .testTag("timeline_clip_${clip.id}")
    ) {
        if (clip.thumbnailPaths.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
            ) {
                clip.thumbnailPaths.forEach { path ->
                    val bmp = remember(path) { BitmapFactory.decodeFile(path) }
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            alpha = 0.72f,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                }
            }
        } else if (clip.type == MediaType.AUDIO) {
            val waveWidthPx = barLayout.widthPx
            val barStepPx = with(density) { 2.6.dp.toPx() }.coerceAtLeast(2.6f)
            val barCount = (waveWidthPx / barStepPx).toInt().coerceIn(8, 4096)
            val slicedWave = remember(
                clip.waveformPeaks,
                clip.trimStartMs,
                clip.durationMs,
                clip.speed,
                clip.sourceDurationMs,
                barCount
            ) {
                AudioWaveformExtractor.sliceWaveformForClip(
                    sourcePeaks = clip.waveformPeaks,
                    trimStartMs = clip.trimStartMs,
                    clipDurationMs = clip.durationMs,
                    speed = clip.speed,
                    sourceDurationMs = clip.sourceDurationMs,
                    targetBars = barCount
                )
            }
            val effectivelyMuted = clip.muted || isTrackMuted
            val barColor = if (effectivelyMuted) colors.textMuted.copy(alpha = 0.40f) else Color.White.copy(alpha = 0.90f)
            val barAccentColor = if (effectivelyMuted) colors.textMuted.copy(alpha = 0.30f) else colors.audioGreen.copy(alpha = 0.85f)
            val quietDotColor = if (effectivelyMuted) colors.textMuted.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.34f)

            Box(modifier = Modifier.fillMaxSize()) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 15.dp, bottom = 3.dp, start = 3.dp, end = 3.dp)
                ) {
                    val w = size.width
                    val h = size.height
                    if (w <= 2f || h <= 2f) return@Canvas

                    val count = if (slicedWave.isNotEmpty()) slicedWave.size else barCount
                    val step = w / count.toFloat()
                    val barW = 1.25.dp.toPx().coerceAtMost(step * 0.55f)
                    val halfCap = barW * 0.5f
                    val baseY = (h - halfCap - 0.5.dp.toPx()).coerceAtLeast(halfCap)
                    val maxRise = (baseY - halfCap).coerceAtLeast(1f)
                    val volScale = clip.volume.coerceIn(0f, 1.5f)
                    val durMs = clip.durationMs.coerceAtLeast(1L).toFloat()

                    for (idx in 0 until count) {
                        val rawAmp = slicedWave.getOrElse(idx) { 0f }
                        val frac = idx.toFloat() / count.coerceAtLeast(1).toFloat()
                        val localMs = frac * durMs
                        val remainMs = durMs - localMs
                        var env = volScale
                        if (clip.fadeInMs > 0L && localMs < clip.fadeInMs) {
                            env *= (localMs / clip.fadeInMs.toFloat()).coerceIn(0f, 1f)
                        }
                        if (clip.fadeOutMs > 0L && remainMs < clip.fadeOutMs) {
                            env *= (remainMs / clip.fadeOutMs.toFloat()).coerceIn(0f, 1f)
                        }
                        val amp = (rawAmp * env).coerceIn(0f, 1f)
                        val x = idx * step + step * 0.5f
                        if (amp <= 0.025f) {
                            drawCircle(
                                color = quietDotColor,
                                radius = halfCap * 0.85f,
                                center = Offset(x, baseY)
                            )
                        } else {
                            val risePx = (amp * maxRise).coerceAtLeast(barW * 0.9f)
                            val topY = (baseY - risePx).coerceAtLeast(halfCap)
                            drawLine(
                                color = if (amp > 0.65f) barColor else barAccentColor,
                                start = Offset(x, baseY),
                                end = Offset(x, topY),
                                strokeWidth = barW,
                                cap = StrokeCap.Round
                            )
                        }
                    }

                    // Fade-in & Fade-out diagonal envelope curves
                    if (clip.fadeInMs > 0L && clip.durationMs > 0L) {
                        val fadeW = ((clip.fadeInMs.toFloat() / clip.durationMs.toFloat()) * w).coerceIn(4f, w * 0.5f)
                        drawLine(
                            color = colors.accent.copy(alpha = 0.85f),
                            start = Offset(0f, h),
                            end = Offset(fadeW, 0f),
                            strokeWidth = 1.4.dp.toPx()
                        )
                    }
                    if (clip.fadeOutMs > 0L && clip.durationMs > 0L) {
                        val fadeW = ((clip.fadeOutMs.toFloat() / clip.durationMs.toFloat()) * w).coerceIn(4f, w * 0.5f)
                        drawLine(
                            color = colors.accent.copy(alpha = 0.85f),
                            start = Offset(w - fadeW, 0f),
                            end = Offset(w, h),
                            strokeWidth = 1.4.dp.toPx()
                        )
                    }
                }
            }
        } else if (clip.type == MediaType.TEXT || clip.type == MediaType.CAPTION || clip.type == MediaType.SHAPE) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = when (clip.type) {
                        MediaType.CAPTION -> Icons.Rounded.ClosedCaption
                        MediaType.SHAPE -> Icons.Rounded.Layers
                        else -> Icons.Rounded.Title
                    },
                    contentDescription = null,
                    tint = if (clip.type == MediaType.SHAPE) colors.accent else colors.textPurple,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Keyframe Diamonds along bottom edge (Transform + Effect keyframes)
        val hasAnyKeyframes = clip.keyframes.isNotEmpty() || clip.effects.any { it.keyframes.isNotEmpty() }
        if (hasAnyKeyframes) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = 4.dp.toPx()
                val cy = size.height - 6.dp.toPx()
                clip.keyframes.forEach { kf ->
                    val x = ((kf.timeOffsetMs / 1000f) * zoomPxPerSec).coerceIn(r, (size.width - r).coerceAtLeast(r))
                    val diamond = Path().apply {
                        moveTo(x, cy - r); lineTo(x + r, cy); lineTo(x, cy + r); lineTo(x - r, cy); close()
                    }
                    drawPath(diamond, color = colors.accent)
                }
                clip.effects.flatMap { it.keyframes }.forEach { kf ->
                    val x = ((kf.timeOffsetMs / 1000f) * zoomPxPerSec).coerceIn(r, (size.width - r).coerceAtLeast(r))
                    val diamond = Path().apply {
                        moveTo(x, cy - r); lineTo(x + r, cy); lineTo(x, cy + r); lineTo(x - r, cy); close()
                    }
                    drawPath(diamond, color = Color.Cyan)
                }
            }
        }

        // Clip Name, Link Badge, FX Badge & Duration overlay (hides gracefully when zoomed very tight)
        if (barLayout.showTitleLabel) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.42f))
                    .padding(horizontal = 5.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    if (clip.linkedGroupId != null) {
                        Icon(
                            imageVector = Icons.Rounded.Link,
                            contentDescription = "Linked clip",
                            tint = if (clip.type == MediaType.AUDIO) colors.audioGreen else colors.clipBlue,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                    if (clip.transitionIn != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(colors.accent)
                                .clickable(onClick = onOpenTransition)
                                .padding(horizontal = 3.dp, vertical = 1.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CompareArrows,
                                contentDescription = "GL Transition",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(10.dp)
                            )
                        }
                    }
                    if (clip.effects.any { it.enabled }) {
                        Icon(
                            imageVector = Icons.Rounded.AutoFixHigh,
                            contentDescription = "Has effects",
                            tint = colors.accent,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                    Text(
                        text = clip.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (barLayout.showDurationLabel) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = formatDurationShort(clip.durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textSecondary
                        )
                        if (clip.transitionOut != null) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(colors.accent)
                                    .clickable(onClick = onOpenTransition)
                                    .padding(horizontal = 3.dp, vertical = 1.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CompareArrows,
                                    contentDescription = "Out Transition",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(10.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (isMultiSelected) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(3.dp)
                    .size(15.dp)
                    .clip(CircleShape)
                    .background(colors.accent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Multi-selected",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(11.dp)
                )
            }
        }

        // Left & Right Trim Handles when selected & wide enough for ergonomic touch target
        if (isSelected && !isLocked && barLayout.showTrimHandles) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(trimHandleDp)
                    .fillMaxHeight()
                    .background(colors.accent)
                    .pointerInput(clip.id, "left_trim") {
                        detectTapGestures { liveOnDismissMenu() }
                    }
                    .pointerInput(clip.id) {
                        detectDragGestures(
                            onDragStart = { liveOnDismissMenu() }
                        ) { change, dragAmount ->
                            change.consume()
                            val deltaMs = ((dragAmount.x / liveZoom) * 1000f).toLong()
                            liveOnTrimDelta(deltaMs, 0L)
                        }
                    }
                    .testTag("clip_trim_left_${clip.id}")
            )
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(trimHandleDp)
                    .fillMaxHeight()
                    .background(colors.accent)
                    .pointerInput(clip.id, "right_trim") {
                        detectTapGestures { liveOnDismissMenu() }
                    }
                    .pointerInput(clip.id) {
                        detectDragGestures(
                            onDragStart = { liveOnDismissMenu() }
                        ) { change, dragAmount ->
                            change.consume()
                            val deltaMs = ((dragAmount.x / liveZoom) * 1000f).toLong()
                            liveOnTrimDelta(0L, deltaMs)
                        }
                    }
                    .testTag("clip_trim_right_${clip.id}")
            )
        }

        // DaVinci-style Clip Context Menu on Long-Press
        DropdownMenu(
            expanded = showContextMenu,
            onDismissRequest = onDismissMenu,
            containerColor = colors.panel
        ) {
            DropdownMenuItem(
                text = { Text(if (isMultiSelected) "Remove from Multi-Select" else "Add to Multi-Select", color = colors.accent) },
                leadingIcon = { Icon(Icons.Rounded.SelectAll, null, tint = colors.accent) },
                onClick = onToggleMultiSelect
            )
            DropdownMenuItem(
                text = { Text("Split at Playhead", color = colors.textPrimary) },
                leadingIcon = { Icon(Icons.Rounded.ContentCut, null, tint = colors.textPrimary) },
                onClick = {
                    onSelect()
                    onDismissMenu()
                    onSplit()
                }
            )
            DropdownMenuItem(
                text = { Text("Ripple Delete", color = colors.accent) },
                leadingIcon = { Icon(Icons.Rounded.DeleteSweep, null, tint = colors.accent) },
                onClick = {
                    onSelect()
                    onDismissMenu()
                    onRippleDelete()
                }
            )
            DropdownMenuItem(
                text = { Text("Effects & Keyframes", color = colors.textPrimary) },
                leadingIcon = { Icon(Icons.Rounded.AutoFixHigh, null, tint = colors.accent) },
                onClick = onEffects
            )
            DropdownMenuItem(
                text = { Text("Copy Effects", color = colors.textPrimary) },
                leadingIcon = { Icon(Icons.Rounded.ContentCopy, null, tint = colors.accent) },
                onClick = onCopyEffects
            )
            if (hasCopiedEffects && copiedEffectsIsAudio == (clip.type == MediaType.AUDIO)) {
                DropdownMenuItem(
                    text = { Text("Paste Effects", color = colors.accent) },
                    leadingIcon = { Icon(Icons.Rounded.ContentPaste, null, tint = colors.accent) },
                    onClick = onPasteEffects
                )
            }
            DropdownMenuItem(
                text = { Text("Duplicate", color = colors.textPrimary) },
                leadingIcon = { Icon(Icons.Rounded.ContentCopy, null, tint = colors.textPrimary) },
                onClick = {
                    onSelect()
                    onDismissMenu()
                    onDuplicate()
                }
            )
            if (clip.type == MediaType.AUDIO) {
                DropdownMenuItem(
                    text = { Text("Match to...", color = colors.audioGreen) },
                    leadingIcon = { Icon(Icons.Rounded.GraphicEq, null, tint = colors.audioGreen) },
                    onClick = onMatchAudio
                )
            }
            if (clip.linkedGroupId != null) {
                DropdownMenuItem(
                    text = { Text("Unlink Video / Audio", color = colors.textPrimary) },
                    leadingIcon = { Icon(Icons.Rounded.LinkOff, null, tint = colors.textSecondary) },
                    onClick = {
                        onDismissMenu()
                        onUnlink()
                    }
                )
            }
            if (clip.type != MediaType.AUDIO) {
                DropdownMenuItem(
                    text = { Text("Color Grade", color = colors.textPrimary) },
                    leadingIcon = { Icon(Icons.Rounded.Palette, null, tint = colors.accent) },
                    onClick = {
                        onSelect()
                        onDismissMenu()
                        onColor()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Toggle Keyframe ◆", color = colors.textPrimary) },
                    leadingIcon = { Icon(Icons.Rounded.Diamond, null, tint = colors.accent) },
                    onClick = {
                        onSelect()
                        onDismissMenu()
                        onToggleKeyframe()
                    }
                )
                val easeSegment = com.example.engine.TransformMath.segmentAt(clip, playheadMs)
                DropdownMenuItem(
                    text = {
                        Text(
                            if (easeSegment != null) "Ease ▸" else "Ease (move playhead between keyframes)",
                            color = if (easeSegment != null) colors.textPrimary else colors.textMuted
                        )
                    },
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.Timeline,
                            null,
                            tint = if (easeSegment != null) colors.accent else colors.textMuted
                        )
                    },
                    enabled = easeSegment != null,
                    onClick = {
                        onSelect()
                        onOpenEase()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Move Track Up", color = colors.textPrimary) },
                    leadingIcon = { Icon(Icons.Rounded.KeyboardArrowUp, null, tint = colors.textSecondary) },
                    onClick = {
                        onDismissMenu()
                        onMoveTrackUp()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Move Track Down", color = colors.textPrimary) },
                    leadingIcon = { Icon(Icons.Rounded.KeyboardArrowDown, null, tint = colors.textSecondary) },
                    onClick = {
                        onDismissMenu()
                        onMoveTrackDown()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Reset Transform", color = colors.textPrimary) },
                    leadingIcon = { Icon(Icons.Rounded.RestartAlt, null, tint = colors.textSecondary) },
                    onClick = {
                        onSelect()
                        onDismissMenu()
                        onResetTransform()
                    }
                )
            }
            HorizontalDivider(color = colors.borderSubtle)
            DropdownMenuItem(
                text = { Text("Delete (Leave Gap)", color = colors.error) },
                leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null, tint = colors.error) },
                onClick = {
                    onSelect()
                    onDismissMenu()
                    onDelete()
                }
            )
        }
    }
}

/**
 * Bottom-panel keyframe ease picker: preset timing curves with mini previews, applied to the
 * segment the playhead is currently in (the segment-start keyframe carries the easing).
 * Mirrors the reference editor's curve panel (`Motion.kt` presets).
 */
@Composable
private fun KeyframeEasePanel(
    clip: TimelineClip,
    playheadMs: Long,
    onApplyEase: (com.example.model.KeyframeEase, List<com.example.model.KeyCurvePoint>?) -> Unit,
    onClose: () -> Unit
) {
    val colors = LocalGradenColors.current
    val segment = com.example.engine.TransformMath.segmentAt(clip, playheadMs)
    val currentEase = segment?.first?.ease ?: com.example.model.KeyframeEase.LINEAR
    val currentCurve = segment?.first?.curvePoints
    val currentPresetName = com.example.engine.TransformMath.KeyframeCurvePresets.nameOf(currentCurve)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.panel)
            .border(0.5.dp, colors.border)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("keyframe_ease_panel"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (segment != null) "Ease · ${clip.name}" else "Ease · move the playhead between two keyframes",
                style = MaterialTheme.typography.labelMedium,
                color = colors.textPrimary
            )
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Close ease panel",
                tint = colors.textSecondary,
                modifier = Modifier.size(18.dp).clickable(onClick = onClose).testTag("keyframe_ease_close")
            )
        }

        // Ease-kind chips (simple kinds; presets below carry full curves).
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            com.example.model.KeyframeEase.entries.forEach { kind ->
                val selected = currentCurve == null && currentEase == kind
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) colors.accentContainer else colors.card)
                        .border(0.5.dp, if (selected) colors.accent else colors.border, RoundedCornerShape(8.dp))
                        .clickable(enabled = segment != null) {
                            onApplyEase(kind, null)
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("ease_kind_${kind.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = kind.displayName,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) colors.accent else colors.textPrimary
                    )
                }
            }
        }

        // Curve presets with live mini previews sampled through the same curve math the
        // renderer uses (TransformMath.curveAt), so what you see is what plays.
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            com.example.engine.TransformMath.KeyframeCurvePresets.PRESETS.forEach { (label, pts) ->
                val selected = label == currentPresetName
                Column(
                    modifier = Modifier
                        .width(64.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) colors.accentContainer else colors.card)
                        .border(0.5.dp, if (selected) colors.accent else colors.border, RoundedCornerShape(8.dp))
                        .clickable(enabled = segment != null) {
                            // Preset curves are stored as point lists; kind mirrors for the
                            // simple eases so older readers still get a sensible curve.
                            val kind = when (label) {
                                "Linear" -> com.example.model.KeyframeEase.LINEAR
                                "EaseIn" -> com.example.model.KeyframeEase.EASE_IN
                                "EaseOut" -> com.example.model.KeyframeEase.EASE_OUT
                                "Hold" -> com.example.model.KeyframeEase.HOLD
                                "Back", "BackIn", "BackOut" -> com.example.model.KeyframeEase.BOUNCE
                                else -> com.example.model.KeyframeEase.SMOOTH
                            }
                            onApplyEase(kind, pts)
                        }
                        .padding(4.dp)
                        .testTag("ease_preset_$label"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    EaseCurvePreview(pts, selected)
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) colors.accent else colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/** A tiny timing-curve preview: samples the curve at 24 points through [TransformMath.curveAt]. */
@Composable
private fun EaseCurvePreview(pts: List<com.example.model.KeyCurvePoint>, highlighted: Boolean) {
    val colors = LocalGradenColors.current
    val strokeColor = if (highlighted) colors.accent else colors.textSecondary
    Canvas(modifier = Modifier.size(width = 52.dp, height = 30.dp)) {
        val w = size.width
        val h = size.height
        // Frame
        drawRect(color = colors.border, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1f))
        val path = Path()
        val steps = 24
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val y = com.example.engine.TransformMath.curveAt(pts, t)
            val px = t * w
            val py = h - y * h
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        drawPath(path, color = strokeColor, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f))
    }
}
