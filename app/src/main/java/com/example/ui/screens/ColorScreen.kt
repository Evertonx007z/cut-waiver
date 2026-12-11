package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.ScopeData
import com.example.engine.formatTimecode
import com.example.model.ActiveInspectorTab
import com.example.model.ColorGrade
import com.example.model.ColorSubTab
import com.example.model.ScopeMode
import com.example.model.WheelGrade
import com.example.ui.components.ColorWheelControl
import com.example.ui.components.MultiTrackTimeline
import com.example.ui.components.PreviewViewport
import com.example.ui.components.PrimaryAdjustmentCard
import com.example.ui.components.ScopeCanvas
import com.example.render.RenderProject
import com.example.ui.theme.LocalGradenColors
import com.example.ui.theme.TimecodeLargeStyle
import com.example.ui.theme.TimecodeSmallStyle
import com.example.viewmodel.EditorUiState

@Composable
fun ColorScreen(
    uiState: EditorUiState,
    previewBitmap: Bitmap?,
    scopeData: ScopeData,
    lanePlayer: ((String, Int) -> androidx.media3.exoplayer.ExoPlayer?)? = null,
    laneActiveByTrack: Map<String, Int> = emptyMap(),
    renderProject: RenderProject? = null,
    bypassGradeForClipId: String? = null,
    onDone: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleBypass: () -> Unit,
    onResetGrade: () -> Unit,
    onSetScopeMode: (ScopeMode) -> Unit,
    onSetColorSubTab: (ColorSubTab) -> Unit,
    onUpdateGrade: (String, ColorGrade, Boolean) -> Unit,
    onTogglePlay: () -> Unit,
    onStepFrames: (Int) -> Unit,
    onJumpStart: () -> Unit,
    onJumpEnd: () -> Unit,
    onSeek: (Long) -> Unit,
    onSelectClip: (String?, Boolean) -> Unit,
    onHitTestTap: (Float, Float, Float, Float) -> Unit,
    onMoveClipWithTrack: (String, Long, Int) -> Unit,
    onTrimClip: (String, Long, Long) -> Unit,
    onZoomChange: (Float) -> Unit,
    onToggleFullscreen: () -> Unit,
    onApplyGroupTransformDelta: (Float, Float, Float, Float) -> Unit
) {
    val colors = LocalGradenColors.current
    val activeClip = uiState.activeGradingClip
    val grade = activeClip?.colorGrade ?: ColorGrade()
    var expandScopeArea by remember { mutableStateOf(false) }
    var showScopeTune by remember { mutableStateOf(false) }
    var scopeGain by remember { mutableFloatStateOf(1.0f) }

    Scaffold(
        containerColor = colors.canvas,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.canvas)
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.displayCutout)
                .windowInsetsPadding(WindowInsets.navigationBars)
        ) {
            // Color Workspace Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    IconButton(
                        onClick = onDone,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("color_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close Color",
                            tint = colors.textPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Color",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.textPrimary
                        )
                        Text(
                            text = activeClip?.name ?: "No clip selected",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = onUndo,
                        enabled = uiState.canUndo,
                        modifier = Modifier.minimumInteractiveComponentSize().size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Undo,
                            contentDescription = "Undo grade",
                            tint = if (uiState.canUndo) colors.textPrimary else colors.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onRedo,
                        enabled = uiState.canRedo,
                        modifier = Modifier.minimumInteractiveComponentSize().size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Redo,
                            contentDescription = "Redo grade",
                            tint = if (uiState.canRedo) colors.textPrimary else colors.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onToggleBypass,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(36.dp)
                            .testTag("color_bypass_button")
                    ) {
                        Icon(
                            imageVector = if (uiState.bypassGrade) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = "Toggle Before/After Bypass",
                            tint = if (uiState.bypassGrade) colors.accent else colors.textPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onResetGrade,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(36.dp)
                            .testTag("color_reset_all_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Reset Grade",
                            tint = colors.textPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(4.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(colors.accent)
                            .clickable(onClick = onDone)
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                            .testTag("color_done_button")
                    ) {
                        Text(
                            text = "Done",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }

            PreviewViewport(
                bitmap = previewBitmap,
                projectWidth = uiState.project.width,
                projectHeight = uiState.project.height,
                playheadMs = uiState.playheadMs,
                selectedClips = listOfNotNull(activeClip),
                hasAnyClips = uiState.project.clips.isNotEmpty(),
                isFullscreen = uiState.isFullscreenPreview,
                onToggleFullscreen = onToggleFullscreen,
                onHitTestTap = onHitTestTap,
                onApplyGroupTransformDelta = onApplyGroupTransformDelta,
                onImportMediaClick = {},
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(if (uiState.isFullscreenPreview) 1f else 0.27f),
                isPlaying = uiState.isPlaying,
                timelineClips = uiState.project.clips,
                timelineTracks = uiState.project.tracks,
                lanePlayer = lanePlayer,
                laneActiveByTrack = laneActiveByTrack,
                renderProject = renderProject,
                bypassGradeForClipId = bypassGradeForClipId
            )

            if (!uiState.isFullscreenPreview) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ScopeTabPill("Timeline", uiState.scopeMode == ScopeMode.TIMELINE) {
                            onSetScopeMode(ScopeMode.TIMELINE)
                        }
                        ScopeTabPill("Waveform", uiState.scopeMode == ScopeMode.WAVEFORM) {
                            onSetScopeMode(ScopeMode.WAVEFORM)
                        }
                        ScopeTabPill("Parade", uiState.scopeMode == ScopeMode.PARADE) {
                            onSetScopeMode(ScopeMode.PARADE)
                        }
                        ScopeTabPill("Vectorscope", uiState.scopeMode == ScopeMode.VECTORSCOPE) {
                            onSetScopeMode(ScopeMode.VECTORSCOPE)
                        }
                    }

                    if (uiState.scopeMode != ScopeMode.TIMELINE) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (showScopeTune) colors.accentContainer else colors.card)
                                .border(0.6.dp, if (showScopeTune) colors.accent else colors.borderSubtle, RoundedCornerShape(8.dp))
                                .clickable { showScopeTune = !showScopeTune }
                                .testTag("color_scope_tune_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "Scope Settings",
                                tint = if (showScopeTune) colors.accent else colors.textPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (expandScopeArea) colors.accentContainer else colors.card)
                            .border(0.6.dp, if (expandScopeArea) colors.accent else colors.borderSubtle, RoundedCornerShape(8.dp))
                            .clickable { expandScopeArea = !expandScopeArea }
                            .testTag("color_scope_expand_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (expandScopeArea) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                            contentDescription = "Expand Scope",
                            tint = if (expandScopeArea) colors.accent else colors.textPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                if (showScopeTune && uiState.scopeMode != ScopeMode.TIMELINE) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Trace Gain",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textSecondary
                        )
                        Slider(
                            value = scopeGain,
                            onValueChange = { scopeGain = it },
                            valueRange = 0.4f..1.8f,
                            colors = SliderDefaults.colors(
                                thumbColor = colors.accent,
                                activeTrackColor = colors.accent,
                                inactiveTrackColor = colors.border
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(24.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (expandScopeArea) 204.dp else 142.dp)
                        .padding(horizontal = 8.dp)
                ) {
                    if (uiState.scopeMode == ScopeMode.TIMELINE) {
                        MultiTrackTimeline(
                            tracks = uiState.project.tracks.filter { !it.isAudio },
                            clips = uiState.project.clips,
                            playheadMs = uiState.playheadMs,
                            totalDurationMs = uiState.project.totalDurationMs,
                            fps = uiState.project.fps,
                            selectedClipIds = setOfNotNull(activeClip?.id),
                            isMultiSelectMode = false,
                            contextMenuClipId = null,
                            activeInspectorTab = ActiveInspectorTab.NONE,
                            zoomPxPerSec = uiState.timelineZoomPxPerSec,
                            snapGuideMs = uiState.snapGuideMs,
                            compactMode = true,
                            onSeek = onSeek,
                            onSelectClip = onSelectClip,
                            onToggleMultiSelectMode = {},
                            onToggleClipMultiSelect = {},
                            onLongPressClip = {},
                            onDismissContextMenu = {},
                            onMoveClipWithTrack = onMoveClipWithTrack,
                            onTrimClip = onTrimClip,
                            onMoveClipTrack = { _, _ -> },
                            onZoomChange = onZoomChange,
                            onToggleTrackLock = {},
                            onToggleTrackVisible = {},
                            onToggleTrackMute = {},
                            onAddTrackOfCategory = {},
                            onAddMediaClick = {},
                            onAddTextClick = {},
                            onAddCaptionClick = {},
                            onImportAudioClick = {},
                            onEditTextClick = {},
                            onSplitClick = {},
                            onRippleDeleteClick = {},
                            onOpenColorClick = {},
                            onOpenExportClick = {},
                            onOpenInspectorTab = {},
                            onToggleKeyframeAtPlayhead = {},
                            onResetTransform = {},
                            onCycleSpeedClick = {},
                            onToggleClipMuteClick = {},
                            onUnlinkClick = {},
                            onDuplicateClick = {},
                            onDeleteClick = {}
                        )
                    } else {
                        ScopeCanvas(
                            mode = uiState.scopeMode,
                            scopeData = scopeData,
                            traceGain = scopeGain,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                val fps = uiState.project.fps.coerceAtLeast(1)
                val currentFrame = ((uiState.playheadMs * fps) / 1000L).toInt()
                val totalFrames = ((uiState.project.totalDurationMs * fps) / 1000L).toInt().coerceAtLeast(1)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatTimecode(uiState.playheadMs, fps),
                        style = TimecodeLargeStyle,
                        color = colors.accent
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = "Start",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(22.dp).clickable(onClick = onJumpStart)
                        )
                        Icon(
                            imageVector = Icons.Rounded.FastRewind,
                            contentDescription = "Step back",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(22.dp).clickable { onStepFrames(-1) }
                        )
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(colors.accent)
                                .clickable(onClick = onTogglePlay)
                                .testTag("color_play_pause"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (uiState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "Play or pause",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.FastForward,
                            contentDescription = "Step forward",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(22.dp).clickable { onStepFrames(1) }
                        )
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "End",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(22.dp).clickable(onClick = onJumpEnd)
                        )
                    }
                    Text(
                        text = "$currentFrame / $totalFrames",
                        style = TimecodeSmallStyle,
                        color = colors.textMuted
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.panel)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ColorSubTabPill(
                        label = "Lift · Gamma",
                        selected = uiState.colorSubTab == ColorSubTab.LIFT_GAMMA,
                        onClick = { onSetColorSubTab(ColorSubTab.LIFT_GAMMA) },
                        modifier = Modifier.weight(1f),
                        testTag = "color_tab_lift_gamma"
                    )
                    ColorSubTabPill(
                        label = "Gain · Offset",
                        selected = uiState.colorSubTab == ColorSubTab.GAIN_OFFSET,
                        onClick = { onSetColorSubTab(ColorSubTab.GAIN_OFFSET) },
                        modifier = Modifier.weight(1f),
                        testTag = "color_tab_gain_offset"
                    )
                    ColorSubTabPill(
                        label = "Primaries",
                        selected = uiState.colorSubTab == ColorSubTab.PRIMARIES,
                        onClick = { onSetColorSubTab(ColorSubTab.PRIMARIES) },
                        modifier = Modifier.weight(1f),
                        testTag = "color_tab_primaries"
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(0.42f)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    when (uiState.colorSubTab) {
                        ColorSubTab.LIFT_GAMMA -> {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ColorWheelControl(
                                    title = "Lift",
                                    wheel = grade.lift,
                                    onChange = { w -> activeClip?.let { onUpdateGrade(it.id, grade.copy(lift = w), false) } },
                                    onReset = { activeClip?.let { onUpdateGrade(it.id, grade.copy(lift = WheelGrade()), true) } },
                                    modifier = Modifier.weight(1f)
                                )
                                ColorWheelControl(
                                    title = "Gamma",
                                    wheel = grade.gamma,
                                    onChange = { w -> activeClip?.let { onUpdateGrade(it.id, grade.copy(gamma = w), false) } },
                                    onReset = { activeClip?.let { onUpdateGrade(it.id, grade.copy(gamma = WheelGrade()), true) } },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        ColorSubTab.GAIN_OFFSET -> {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ColorWheelControl(
                                    title = "Gain",
                                    wheel = grade.gain,
                                    onChange = { w -> activeClip?.let { onUpdateGrade(it.id, grade.copy(gain = w), false) } },
                                    onReset = { activeClip?.let { onUpdateGrade(it.id, grade.copy(gain = WheelGrade()), true) } },
                                    modifier = Modifier.weight(1f)
                                )
                                ColorWheelControl(
                                    title = "Offset",
                                    wheel = grade.offset,
                                    onChange = { w -> activeClip?.let { onUpdateGrade(it.id, grade.copy(offset = w), false) } },
                                    onReset = { activeClip?.let { onUpdateGrade(it.id, grade.copy(offset = WheelGrade()), true) } },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        ColorSubTab.PRIMARIES -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PrimaryAdjustmentCard("Temp", grade.temp, -500f, 500f, 0f, 0, { v ->
                                        activeClip?.let { onUpdateGrade(it.id, grade.copy(temp = v), false) }
                                    }, Modifier.weight(1f))
                                    PrimaryAdjustmentCard("Tint", grade.tint, -100f, 100f, 0f, 1, { v ->
                                        activeClip?.let { onUpdateGrade(it.id, grade.copy(tint = v), false) }
                                    }, Modifier.weight(1f))
                                    PrimaryAdjustmentCard("Contrast", grade.contrast, 0.2f, 2.0f, 1.0f, 3, { v ->
                                        activeClip?.let { onUpdateGrade(it.id, grade.copy(contrast = v), false) }
                                    }, Modifier.weight(1f))
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PrimaryAdjustmentCard("Pivot", grade.pivot, 0.05f, 0.95f, 0.435f, 3, { v ->
                                        activeClip?.let { onUpdateGrade(it.id, grade.copy(pivot = v), false) }
                                    }, Modifier.weight(1f))
                                    PrimaryAdjustmentCard("Mid/Detail", grade.midDetail, -100f, 100f, 0f, 1, { v ->
                                        activeClip?.let { onUpdateGrade(it.id, grade.copy(midDetail = v), false) }
                                    }, Modifier.weight(1f))
                                    PrimaryAdjustmentCard("Color Boost", grade.colorBoost, -100f, 100f, 0f, 1, { v ->
                                        activeClip?.let { onUpdateGrade(it.id, grade.copy(colorBoost = v), false) }
                                    }, Modifier.weight(1f))
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PrimaryAdjustmentCard("Shadows", grade.shadows, -100f, 100f, 0f, 1, { v ->
                                        activeClip?.let { onUpdateGrade(it.id, grade.copy(shadows = v), false) }
                                    }, Modifier.weight(1f))
                                    PrimaryAdjustmentCard("Highlights", grade.highlights, -100f, 100f, 0f, 1, { v ->
                                        activeClip?.let { onUpdateGrade(it.id, grade.copy(highlights = v), false) }
                                    }, Modifier.weight(1f))
                                    PrimaryAdjustmentCard("Saturation", grade.saturation, 0f, 100f, 50f, 1, { v ->
                                        activeClip?.let { onUpdateGrade(it.id, grade.copy(saturation = v), false) }
                                    }, Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScopeTabPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = LocalGradenColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) colors.accentContainer else colors.card)
            .border(
                width = 0.9.dp,
                color = if (selected) colors.accent else colors.borderSubtle,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 5.dp)
            .testTag("scope_tab_${label.lowercase()}")
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) colors.accent else colors.textSecondary
        )
    }
}

@Composable
private fun ColorSubTabPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String
) {
    val colors = LocalGradenColors.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) colors.accentContainer else colors.panel)
            .border(
                width = if (selected) 0.8.dp else 0.dp,
                color = if (selected) colors.accent else colors.panel,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) colors.accent else colors.textSecondary
        )
    }
}
