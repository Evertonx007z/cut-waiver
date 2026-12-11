package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.AudioPlaybackEngine
import com.example.engine.formatTimecode
import com.example.model.MasterPlatformTarget
import com.example.model.PreviewQualityRatio
import com.example.model.TimelineTrack
import com.example.model.TrackCategory
import com.example.ui.components.PreviewViewport
import com.example.ui.components.TransportBar
import com.example.render.RenderProject
import com.example.ui.theme.LocalGradenColors
import com.example.ui.theme.TimecodeSmallStyle
import com.example.viewmodel.EditorUiState
import java.util.Locale
import kotlin.math.log10

@Composable
fun MasteringScreen(
    uiState: EditorUiState,
    previewBitmap: Bitmap? = null,
    meterSnapshot: AudioPlaybackEngine.AudioMeterSnapshot,
    lanePlayer: ((String, Int) -> androidx.media3.exoplayer.ExoPlayer?)? = null,
    laneActiveByTrack: Map<String, Int> = emptyMap(),
    renderProject: RenderProject? = null,
    bypassGradeForClipId: String? = null,
    onDone: () -> Unit,
    onTogglePlay: () -> Unit,
    onStepFrames: (Int) -> Unit = {},
    onJumpStart: () -> Unit,
    onJumpEnd: () -> Unit = {},
    onUndo: () -> Unit = {},
    onRedo: () -> Unit = {},
    onToggleProxy: () -> Unit = {},
    onToggleHdr: () -> Unit = {},
    onSelectPreviewRatio: (PreviewQualityRatio) -> Unit = {},
    onSelectProxyRatio: (PreviewQualityRatio) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onToggleFullscreen: () -> Unit = {},
    onHitTestTap: (Float, Float, Float, Float) -> Unit = { _, _, _, _ -> },
    onApplyGroupTransformDelta: (Float, Float, Float, Float) -> Unit = { _, _, _, _ -> },
    onUpdateTrackVolume: (String, Float) -> Unit,
    onUpdateTrackPan: (String, Float) -> Unit,
    onToggleTrackMute: (String) -> Unit,
    onToggleTrackSolo: (String) -> Unit,
    onUpdateMasterVolume: (Float) -> Unit,
    onSelectPlatformTarget: (MasterPlatformTarget) -> Unit
) {
    val colors = LocalGradenColors.current
    val audioCapableTracks = uiState.project.tracks.filter {
        it.category == TrackCategory.AUDIO || it.category == TrackCategory.VIDEO
    }
    val hasAnySolo = uiState.project.tracks.any { it.isSolo }
    val activeVideoTracks = uiState.project.tracks.count { !it.isAudio && it.isVisible }
    val totalVideoTracks = uiState.project.tracks.count { !it.isAudio }
    var targetMenuExpanded by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = colors.canvas,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.canvas)
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.displayCutout)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .testTag("sound_screen_root")
        ) {
            // Sound Top Header Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.panel)
                    .border(0.5.dp, colors.borderSubtle)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    IconButton(
                        onClick = onDone,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("sound_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to Editor",
                            tint = colors.textPrimary
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = colors.audioGreen,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Sound",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${formatTimecode(uiState.playheadMs, uiState.project.fps)} · ${uiState.project.masterPlatformTarget.subtitle}",
                            style = TimecodeSmallStyle,
                            color = colors.textSecondary,
                            maxLines = 1
                        )
                    }
                }

                Button(
                    onClick = onDone,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("sound_done_button")
                ) {
                    Text("Done", style = MaterialTheme.typography.labelMedium)
                }
            }

            // Resizable Split-Screen Studio: Live Preview + Transport & Sound Mixer Console
            val previewPane: @Composable (Modifier) -> Unit = { mod ->
                Column(modifier = mod) {
                    PreviewViewport(
                        bitmap = previewBitmap,
                        projectWidth = uiState.project.width,
                        projectHeight = uiState.project.height,
                        playheadMs = uiState.playheadMs,
                        selectedClips = uiState.selectedClips,
                        hasAnyClips = uiState.project.clips.isNotEmpty(),
                        isFullscreen = false,
                        onToggleFullscreen = onToggleFullscreen,
                        onHitTestTap = onHitTestTap,
                        onApplyGroupTransformDelta = onApplyGroupTransformDelta,
                        onImportMediaClick = {},
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        activeInspectorTab = uiState.activeInspectorTab,
                        isPlaying = uiState.isPlaying,
                        timelineClips = uiState.project.clips,
                        timelineTracks = uiState.project.tracks,
                        lanePlayer = lanePlayer,
                        laneActiveByTrack = laneActiveByTrack,
                        renderProject = renderProject,
                        bypassGradeForClipId = bypassGradeForClipId
                    )
                    TransportBar(
                        playheadMs = uiState.playheadMs,
                        totalDurationMs = uiState.project.totalDurationMs,
                        fps = uiState.project.fps,
                        isPlaying = uiState.isPlaying,
                        isHdr = uiState.project.isHdr,
                        proxyEnabled = uiState.project.proxyEnabled,
                        activeTracksCount = activeVideoTracks,
                        totalTracksCount = totalVideoTracks,
                        canUndo = uiState.canUndo,
                        canRedo = uiState.canRedo,
                        onTogglePlay = onTogglePlay,
                        onStepFrames = onStepFrames,
                        onJumpStart = onJumpStart,
                        onJumpEnd = onJumpEnd,
                        onUndo = onUndo,
                        onRedo = onRedo,
                        onToggleProxy = onToggleProxy,
                        onToggleHdr = onToggleHdr,
                        previewRatio = uiState.appSettings.previewQualityRatio,
                        proxyRatio = uiState.appSettings.proxyRatio,
                        onSelectPreviewRatio = onSelectPreviewRatio,
                        onSelectProxyRatio = onSelectProxyRatio,
                        onOpenSettings = onOpenSettings
                    )
                }
            }

            val mixerPane: @Composable (Modifier) -> Unit = { mod ->
                Column(
                    modifier = mod
                        .background(colors.canvas)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Compact Platform Loudness Dropdown + Live LUFS Readout
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.card)
                                    .border(0.8.dp, colors.audioGreen.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                                    .clickable { targetMenuExpanded = true }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .testTag("sound_platform_dropdown"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Target: ${uiState.project.masterPlatformTarget.displayName}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.audioGreen,
                                    maxLines = 1
                                )
                                Text(
                                    text = uiState.project.masterPlatformTarget.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textSecondary,
                                    maxLines = 1
                                )
                                Icon(
                                    imageVector = Icons.Rounded.ArrowDropDown,
                                    contentDescription = "Select Sound Target",
                                    tint = colors.audioGreen,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = targetMenuExpanded,
                                onDismissRequest = { targetMenuExpanded = false },
                                containerColor = colors.panel
                            ) {
                                MasterPlatformTarget.entries.forEach { target ->
                                    val selected = uiState.project.masterPlatformTarget == target
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(
                                                    text = target.displayName,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = if (selected) colors.audioGreen else colors.textPrimary
                                                )
                                                Text(
                                                    text = target.subtitle,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = colors.textMuted
                                                )
                                            }
                                        },
                                        trailingIcon = if (selected) {
                                            { Icon(Icons.Rounded.Check, contentDescription = null, tint = colors.audioGreen) }
                                        } else null,
                                        onClick = {
                                            targetMenuExpanded = false
                                            onSelectPlatformTarget(target)
                                        },
                                        modifier = Modifier.testTag("master_target_${target.name.lowercase()}")
                                    )
                                }
                            }
                        }

                        Text(
                            text = String.format(
                                Locale.US,
                                "%.1f LUFS",
                                meterSnapshot.masterLufs.coerceAtLeast(-60f)
                            ),
                            style = TimecodeSmallStyle,
                            color = colors.audioGreen
                        )
                    }

                    // Main Mini-DAW Console: Scrollable Track Channel Strips + Pinned MAIN BUS
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (audioCapableTracks.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .width(200.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(colors.panel)
                                        .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(14.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Add Video or Audio tracks to mix",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textSecondary
                                    )
                                }
                            } else {
                                audioCapableTracks.forEach { track ->
                                    val levels = meterSnapshot.trackLevels[track.id] ?: (0f to 0f)
                                    val audible = !track.isMuted && (!hasAnySolo || track.isSolo)
                                    TrackChannelStrip(
                                        track = track,
                                        peakL = if (audible) levels.first else 0f,
                                        peakR = if (audible) levels.second else 0f,
                                        onVolumeChange = { onUpdateTrackVolume(track.id, it) },
                                        onPanChange = { onUpdateTrackPan(track.id, it) },
                                        onToggleMute = { onToggleTrackMute(track.id) },
                                        onToggleSolo = { onToggleTrackSolo(track.id) }
                                    )
                                }
                            }
                        }

                        MasterBusChannelStrip(
                            masterVolume = uiState.project.masterVolume,
                            peakL = meterSnapshot.masterL,
                            peakR = meterSnapshot.masterR,
                            lufs = meterSnapshot.masterLufs,
                            platformTarget = uiState.project.masterPlatformTarget,
                            onMasterVolumeChange = onUpdateMasterVolume
                        )
                    }
                }
            }

            var portraitSplitFraction by rememberSaveable { mutableFloatStateOf(0.42f) }
            var landscapeSplitFraction by rememberSaveable { mutableFloatStateOf(0.46f) }
            val density = LocalDensity.current
            val handleThicknessDp = 12.dp
            val handlePx = with(density) { handleThicknessDp.toPx() }
            var isResizingSplit by remember { mutableStateOf(false) }

            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val isLandscapeSplit = maxWidth > maxHeight && maxWidth >= 560.dp
                if (isLandscapeSplit) {
                    val usableWidthPx = (constraints.maxWidth.toFloat() - handlePx).coerceAtLeast(120f)
                    Row(modifier = Modifier.fillMaxSize()) {
                        if (uiState.isLayoutFlipped) {
                            previewPane(Modifier.weight(landscapeSplitFraction).fillMaxHeight())
                        } else {
                            mixerPane(Modifier.weight(landscapeSplitFraction).fillMaxHeight())
                        }
                        Box(
                            modifier = Modifier
                                .width(handleThicknessDp)
                                .fillMaxHeight()
                                .background(colors.canvas)
                                .pointerInput(usableWidthPx) {
                                    detectHorizontalDragGestures(
                                        onDragStart = { isResizingSplit = true },
                                        onDragEnd = { isResizingSplit = false },
                                        onDragCancel = { isResizingSplit = false },
                                        onHorizontalDrag = { change, dragAmount ->
                                            change.consume()
                                            landscapeSplitFraction =
                                                (landscapeSplitFraction + dragAmount / usableWidthPx).coerceIn(0.26f, 0.74f)
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.5.dp)
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(if (isResizingSplit) colors.accent else colors.border)
                            )
                        }
                        if (uiState.isLayoutFlipped) {
                            mixerPane(Modifier.weight(1f - landscapeSplitFraction).fillMaxHeight())
                        } else {
                            previewPane(Modifier.weight(1f - landscapeSplitFraction).fillMaxHeight())
                        }
                    }
                } else {
                    val usableHeightPx = (constraints.maxHeight.toFloat() - handlePx).coerceAtLeast(120f)
                    Column(modifier = Modifier.fillMaxSize()) {
                        if (uiState.isLayoutFlipped) {
                            mixerPane(Modifier.weight(portraitSplitFraction).fillMaxWidth())
                        } else {
                            previewPane(Modifier.weight(portraitSplitFraction).fillMaxWidth())
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(handleThicknessDp)
                                .background(colors.canvas)
                                .pointerInput(usableHeightPx) {
                                    detectVerticalDragGestures(
                                        onDragStart = { isResizingSplit = true },
                                        onDragEnd = { isResizingSplit = false },
                                        onDragCancel = { isResizingSplit = false },
                                        onVerticalDrag = { change, dragAmount ->
                                            change.consume()
                                            portraitSplitFraction =
                                                (portraitSplitFraction + dragAmount / usableHeightPx).coerceIn(0.24f, 0.72f)
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(42.dp)
                                    .height(3.5.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(if (isResizingSplit) colors.accent else colors.border)
                            )
                        }
                        if (uiState.isLayoutFlipped) {
                            previewPane(Modifier.weight(1f - portraitSplitFraction).fillMaxWidth())
                        } else {
                            mixerPane(Modifier.weight(1f - portraitSplitFraction).fillMaxWidth())
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackChannelStrip(
    track: TimelineTrack,
    peakL: Float,
    peakR: Float,
    onVolumeChange: (Float) -> Unit,
    onPanChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    onToggleSolo: () -> Unit
) {
    val colors = LocalGradenColors.current
    val stripAccent = if (track.isAudio) colors.audioGreen else colors.clipBlue
    val dbText = linearToDbString(track.volume)
    val panText = when {
        track.pan < -0.05f -> "L${(-track.pan * 100).toInt()}"
        track.pan > 0.05f -> "R${(track.pan * 100).toInt()}"
        else -> "C"
    }

    Column(
        modifier = Modifier
            .width(106.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.panel)
            .border(0.8.dp, if (track.isSolo) colors.accent else colors.borderSubtle, RoundedCornerShape(14.dp))
            .padding(8.dp)
            .testTag("mixer_strip_${track.id}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Track Header Badge
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(stripAccent.copy(alpha = 0.16f))
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = track.label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = stripAccent,
                maxLines = 1
            )
            Icon(
                imageVector = if (track.isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                contentDescription = null,
                tint = if (track.isMuted) colors.error else stripAccent,
                modifier = Modifier.size(13.dp)
            )
        }

        // Mute / Solo Console Buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (track.isMuted) colors.error.copy(alpha = 0.25f) else colors.card)
                    .border(0.7.dp, if (track.isMuted) colors.error else colors.border, RoundedCornerShape(6.dp))
                    .clickable(onClick = onToggleMute)
                    .padding(vertical = 5.dp)
                    .testTag("mixer_mute_${track.id}"),
                contentAlignment = Alignment.Center
            ) {
                Text("M", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = if (track.isMuted) colors.error else colors.textPrimary)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (track.isSolo) colors.accentContainer else colors.card)
                    .border(0.7.dp, if (track.isSolo) colors.accent else colors.border, RoundedCornerShape(6.dp))
                    .clickable(onClick = onToggleSolo)
                    .padding(vertical = 5.dp)
                    .testTag("mixer_solo_${track.id}"),
                contentAlignment = Alignment.Center
            ) {
                Text("S", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = if (track.isSolo) colors.accent else colors.textPrimary)
            }
        }

        // Stereo Pan Control
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = "Pan $panText", style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
            Slider(
                value = track.pan,
                onValueChange = onPanChange,
                valueRange = -1f..1f,
                colors = SliderDefaults.colors(
                    thumbColor = stripAccent,
                    activeTrackColor = stripAccent,
                    inactiveTrackColor = colors.border
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
                    .testTag("mixer_pan_${track.id}")
            )
        }

        // Fader + Vertical Stereo VU Meter
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            VerticalFaderSlider(
                value = track.volume,
                onValueChange = onVolumeChange,
                accentColor = stripAccent,
                modifier = Modifier
                    .fillMaxHeight()
                    .width(48.dp)
                    .testTag("mixer_fader_${track.id}")
            )
            StereoVuMeter(
                peakL = peakL,
                peakR = peakR,
                modifier = Modifier
                    .fillMaxHeight()
                    .width(20.dp)
            )
        }

        Text(
            text = dbText,
            style = TimecodeSmallStyle,
            color = colors.textPrimary
        )
    }
}

@Composable
private fun MasterBusChannelStrip(
    masterVolume: Float,
    peakL: Float,
    peakR: Float,
    lufs: Float,
    platformTarget: MasterPlatformTarget,
    onMasterVolumeChange: (Float) -> Unit
) {
    val colors = LocalGradenColors.current
    Column(
        modifier = Modifier
            .width(124.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.card)
            .border(1.1.dp, colors.accent.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
            .padding(8.dp)
            .testTag("mixer_master_strip"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(colors.accentContainer)
                .padding(vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "MAIN BUS",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = colors.accent
            )
        }

        Text(
            text = platformTarget.displayName,
            style = MaterialTheme.typography.labelSmall,
            color = colors.audioGreen,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            VerticalFaderSlider(
                value = masterVolume,
                onValueChange = onMasterVolumeChange,
                accentColor = colors.accent,
                modifier = Modifier
                    .fillMaxHeight()
                    .width(48.dp)
                    .testTag("mixer_master_fader")
            )
            StereoVuMeter(
                peakL = peakL,
                peakR = peakR,
                modifier = Modifier
                    .fillMaxHeight()
                    .width(24.dp)
            )
        }

        Text(
            text = "${linearToDbString(masterVolume)} · ${String.format(Locale.US, "%.0f", lufs)} LUFS",
            style = TimecodeSmallStyle,
            color = colors.textPrimary,
            maxLines = 1
        )
    }
}

@Composable
private fun VerticalFaderSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val colors = LocalGradenColors.current
    val liveValue by rememberUpdatedState(value.coerceIn(0f, 2f))
    val liveOnValueChange by rememberUpdatedState(onValueChange)

    Canvas(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures { pos ->
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val pad = 12.dp.toPx()
                    val usable = (h - pad * 2f).coerceAtLeast(1f)
                    val norm = (1f - ((pos.y - pad) / usable)).coerceIn(0f, 1f)
                    liveOnValueChange((norm * 2f).coerceIn(0f, 2f))
                }
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures { change, _ ->
                    change.consume()
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val pad = 12.dp.toPx()
                    val usable = (h - pad * 2f).coerceAtLeast(1f)
                    val norm = (1f - ((change.position.y - pad) / usable)).coerceIn(0f, 1f)
                    liveOnValueChange((norm * 2f).coerceIn(0f, 2f))
                }
            }
    ) {
        val padY = 12.dp.toPx()
        val usableH = (size.height - padY * 2f).coerceAtLeast(1f)
        val cx = size.width * 0.5f
        val railW = 5.dp.toPx()
        val norm = (liveValue / 2f).coerceIn(0f, 1f)
        val thumbY = padY + (1f - norm) * usableH

        // Scale tick marks (including unity 0 dB center notch at 1.0f)
        for (i in 0..8) {
            val tickY = padY + (i / 8f) * usableH
            val isUnity = i == 4
            val tickLen = if (isUnity) 14.dp.toPx() else 7.dp.toPx()
            drawLine(
                color = if (isUnity) accentColor.copy(alpha = 0.75f) else colors.border,
                start = Offset(cx - tickLen, tickY),
                end = Offset(cx - railW * 0.8f, tickY),
                strokeWidth = if (isUnity) 1.5.dp.toPx() else 1.dp.toPx()
            )
            drawLine(
                color = if (isUnity) accentColor.copy(alpha = 0.75f) else colors.border,
                start = Offset(cx + railW * 0.8f, tickY),
                end = Offset(cx + tickLen, tickY),
                strokeWidth = if (isUnity) 1.5.dp.toPx() else 1.dp.toPx()
            )
        }

        // Inactive fader groove
        drawRoundRect(
            color = colors.cardHigh,
            topLeft = Offset(cx - railW * 0.5f, padY),
            size = Size(railW, usableH),
            cornerRadius = CornerRadius(railW * 0.5f, railW * 0.5f)
        )

        // Active fill up to thumb
        val bottomY = padY + usableH
        if (bottomY > thumbY) {
            drawRoundRect(
                color = accentColor,
                topLeft = Offset(cx - railW * 0.5f, thumbY),
                size = Size(railW, bottomY - thumbY),
                cornerRadius = CornerRadius(railW * 0.5f, railW * 0.5f)
            )
        }

        // Tactile fader cap thumb
        val capW = 28.dp.toPx().coerceAtMost(size.width - 4.dp.toPx())
        val capH = 16.dp.toPx()
        drawRoundRect(
            color = colors.card,
            topLeft = Offset(cx - capW * 0.5f, thumbY - capH * 0.5f),
            size = Size(capW, capH),
            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
        )
        drawRoundRect(
            color = accentColor,
            topLeft = Offset(cx - capW * 0.5f, thumbY - capH * 0.5f),
            size = Size(capW, capH),
            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.6.dp.toPx())
        )
        drawLine(
            color = Color.White,
            start = Offset(cx - capW * 0.35f, thumbY),
            end = Offset(cx + capW * 0.35f, thumbY),
            strokeWidth = 1.6.dp.toPx()
        )
    }
}

@Composable
private fun StereoVuMeter(
    peakL: Float,
    peakR: Float,
    modifier: Modifier = Modifier
) {
    val colors = LocalGradenColors.current
    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF0A0B0E))
            .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(6.dp))
            .padding(3.dp)
    ) {
        val gap = 3.dp.toPx()
        val barW = ((size.width - gap) / 2f).coerceAtLeast(3f)
        val meterBrush = Brush.verticalGradient(
            0f to Color(0xFFEF4444),
            0.22f to Color(0xFFF59E0B),
            0.55f to Color(0xFF22C55E),
            1f to Color(0xFF15803D)
        )

        fun drawBar(x: Float, level: Float) {
            val norm = level.coerceIn(0f, 1.0f)
            val fillH = size.height * norm
            drawRoundRect(
                color = Color(0xFF1A1D24),
                topLeft = Offset(x, 0f),
                size = Size(barW, size.height),
                cornerRadius = CornerRadius(3f, 3f)
            )
            if (fillH > 1f) {
                drawRoundRect(
                    brush = meterBrush,
                    topLeft = Offset(x, size.height - fillH),
                    size = Size(barW, fillH),
                    cornerRadius = CornerRadius(3f, 3f)
                )
            }
        }

        drawBar(0f, peakL)
        drawBar(barW + gap, peakR)
    }
}

private fun linearToDbString(gain: Float): String {
    if (gain <= 0.005f) return "-∞ dB"
    val db = 20f * log10(gain)
    return String.format(Locale.US, "%+.1f dB", db)
}
