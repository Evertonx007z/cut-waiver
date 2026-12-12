package com.example.ui.components

import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BlurCircular
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Camera
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Diamond
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Flare
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.NoiseControlOff
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Vignette
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.DspAudioEngine
import com.example.engine.TransformMath
import com.example.engine.formatDurationShort
import com.example.model.ActiveInspectorTab
import com.example.model.AudioInspectorSubTab
import com.example.model.AudioTransitionType
import com.example.model.CaptionStylePreset
import com.example.model.ClipEffect
import com.example.model.ClipMask
import com.example.model.ClipShapeSpec
import com.example.model.ClipTransition
import com.example.model.ClipTransform
import com.example.model.CustomFontEntry
import com.example.model.EffectType
import com.example.model.GLTransitionType
import com.example.model.MaskType
import com.example.model.MediaType
import com.example.model.TextAlignMode
import com.example.model.TimelineClip
import com.example.ui.theme.LocalGradenColors
import java.util.Locale
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

private data class EffectPreset(
    val name: String,
    val p1: Float,
    val p2: Float,
    val p3: Float
)

@Composable
fun InspectorWorkspacePanel(
    clip: TimelineClip,
    playheadMs: Long,
    isPlaying: Boolean,
    activeTab: ActiveInspectorTab,
    audioSubTab: AudioInspectorSubTab,
    isGridMode: Boolean,
    selectedEffectId: String?,
    selectedMaskId: String? = null,
    uploadedFonts: List<CustomFontEntry> = emptyList(),
    isProcessingAiTask: Boolean = false,
    autoKeyframeEnabled: Boolean,
    isSoloAudition: Boolean,
    onClose: () -> Unit,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleAutoKeyframe: () -> Unit,
    onSelectTab: (ActiveInspectorTab) -> Unit,
    onSelectAudioSubTab: (AudioInspectorSubTab) -> Unit,
    onToggleGridMode: () -> Unit,
    onHearClip: () -> Unit,
    onSetSoloAudition: (Boolean) -> Unit,
    onToggleEffectSwitch: (EffectType) -> Unit,
    onOpenEffectDetail: (EffectType) -> Unit,
    onBackFromEffectDetail: () -> Unit,
    onResetEffect: (String) -> Unit,
    onRemoveEffect: (String) -> Unit,
    onUpdateEffectIntensity: (String, Float) -> Unit,
    onUpdateEffectParams: (String, Float?, Float?, Float?, String?) -> Unit,
    onUpdateEffectRange: (String, Long, Long) -> Unit,
    onToggleEffectKeyframe: (String) -> Unit,
    onPrevEffectKeyframe: (String) -> Unit,
    onNextEffectKeyframe: (String) -> Unit,
    onUpdateChromaKeyColor: (Long) -> Unit = {},
    isPickingChromaColor: Boolean = false,
    onToggleChromaPicker: () -> Unit = {},
    onSelectMask: (String?) -> Unit = {},
    onAddMask: (MaskType) -> Unit = {},
    onUpdateMask: (ClipMask) -> Unit = {},
    onRemoveMask: (String) -> Unit = {},
    onToggleMaskKeyframe: (String) -> Unit = {},
    onPrevMaskKeyframe: (String) -> Unit = {},
    onNextMaskKeyframe: (String) -> Unit = {},
    onMotionTrackMask: (String) -> Unit = {},
    onUpdateShape: (ClipShapeSpec) -> Unit = {},
    onToggleShapeKeyframe: () -> Unit = {},
    onPrevShapeKeyframe: () -> Unit = {},
    onNextShapeKeyframe: () -> Unit = {},
    onEditTextCopy: () -> Unit = {},
    onImportSrtClick: () -> Unit = {},
    onAutoCaptionClick: () -> Unit = {},
    onUploadCustomFontClick: () -> Unit = {},
    onUpdateTextStyle: (
        CaptionStylePreset?, Float?, TextAlignMode?, Boolean?, Boolean?,
        Long?, Long?, Long?, String?, String?
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _ -> },
    onUpdateTransform: (ClipTransform) -> Unit,
    onResetTransform: () -> Unit,
    onToggleKeyframeAtPlayhead: () -> Unit,
    onPrevKeyframe: () -> Unit,
    onNextKeyframe: () -> Unit,
    onUpdateVolume: (Float) -> Unit,
    onUpdatePan: (Float) -> Unit = {},
    onToggleClipMute: () -> Unit,
    onUpdateFade: (Long, Long) -> Unit,
    onUpdateEq: (Float, Float, Float) -> Unit,
    onUpdatePitch: (Float) -> Unit,
    onCycleSpeed: () -> Unit,
    onSetTransition: (ClipTransition?, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalGradenColors.current
    val isAudio = clip.type == MediaType.AUDIO
    val selectedEffect = clip.effects.firstOrNull { it.id == selectedEffectId }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Top Inspector Header Bar (Done / Timeline + Clip badge + Hear clip if audio)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.accent)
                        .clickable(onClick = onClose)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .testTag("inspector_done_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back to Timeline",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Timeline",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }

                Text(
                    text = clip.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val showAutoInHeader = !isAudio && (
                    activeTab == ActiveInspectorTab.EFFECTS ||
                        activeTab == ActiveInspectorTab.TRANSFORM ||
                        activeTab == ActiveInspectorTab.KEYFRAMES
                    ) || (isAudio && audioSubTab == AudioInspectorSubTab.EFFECTS)
                if (showAutoInHeader) {
                    AutoKeyframeToggleButton(
                        enabled = autoKeyframeEnabled,
                        accentColor = if (isAudio) colors.audioGreen else colors.accent,
                        onClick = onToggleAutoKeyframe,
                        testTag = "inspector_header_auto_keyframe"
                    )
                }
                if (isAudio) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.panel)
                            .border(0.8.dp, colors.audioGreen, RoundedCornerShape(16.dp))
                            .clickable(onClick = onHearClip)
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                            .testTag("inspector_hear_clip_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Hear clip",
                            tint = colors.audioGreen,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isPlaying) "Pause" else "Hear clip",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.audioGreen
                        )
                    }
                }
            }
        }

        // Sub-mode switcher row
        if (isAudio) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.panel)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SegmentedPill(
                    label = "This sound alone",
                    selected = isSoloAudition,
                    accentColor = colors.audioGreen,
                    onClick = { onSetSoloAudition(true) },
                    modifier = Modifier.weight(1f),
                    testTag = "audio_solo_on"
                )
                SegmentedPill(
                    label = "With background sounds",
                    selected = !isSoloAudition,
                    accentColor = colors.audioGreen,
                    onClick = { onSetSoloAudition(false) },
                    modifier = Modifier.weight(1f),
                    testTag = "audio_solo_off"
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                AudioInspectorSubTab.entries.forEach { tab ->
                    val label = when (tab) {
                        AudioInspectorSubTab.MIX -> "Mix"
                        AudioInspectorSubTab.EQUALISER -> "EQ"
                        AudioInspectorSubTab.PITCH -> "Pitch"
                        AudioInspectorSubTab.EFFECTS -> "FX"
                    }
                    SegmentedPill(
                        label = label,
                        selected = activeTab != ActiveInspectorTab.TRANSITION && audioSubTab == tab,
                        accentColor = colors.audioGreen,
                        onClick = {
                            if (activeTab == ActiveInspectorTab.TRANSITION) {
                                onSelectTab(ActiveInspectorTab.AUDIO_MIX)
                            }
                            onSelectAudioSubTab(tab)
                        },
                        modifier = Modifier.weight(1f),
                        testTag = "audio_subtab_${tab.name.lowercase()}"
                    )
                }
                SegmentedPill(
                    label = "Trans",
                    selected = activeTab == ActiveInspectorTab.TRANSITION,
                    accentColor = colors.accent,
                    onClick = {
                        if (activeTab != ActiveInspectorTab.TRANSITION) {
                            onSelectTab(ActiveInspectorTab.TRANSITION)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    testTag = "audio_subtab_transition"
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                val visualTabs = buildList {
                    if (clip.shapeSpec != null) add(ActiveInspectorTab.SHAPE to "Shape")
                    if (clip.type == MediaType.TEXT || clip.type == MediaType.CAPTION) add(ActiveInspectorTab.TEXT_STYLE to "Style")
                    add(ActiveInspectorTab.EFFECTS to "FX")
                    add(ActiveInspectorTab.MASKS to "Masks")
                    add(ActiveInspectorTab.TRANSFORM to "Xform")
                    add(ActiveInspectorTab.KEYFRAMES to "Key")
                    add(ActiveInspectorTab.TRANSITION to "Trans")
                }
                visualTabs.forEach { (tab, label) ->
                    SegmentedPill(
                        label = label,
                        selected = activeTab == tab,
                        accentColor = colors.accent,
                        onClick = { onSelectTab(tab) },
                        testTag = "visual_tab_${tab.name.lowercase()}"
                    )
                }
            }
        }

        // Always-available Clip Playhead Scrubber & Range Bar (since timeline is hidden while editing)
        val rangeTargetEffect = selectedEffect
            ?: if ((!isAudio && activeTab == ActiveInspectorTab.EFFECTS) ||
                (isAudio && audioSubTab == AudioInspectorSubTab.EFFECTS)
            ) {
                clip.effects.firstOrNull { it.enabled } ?: clip.effects.firstOrNull()
            } else null

        ClipPreviewRangeScrubberBar(
            clip = clip,
            playheadMs = playheadMs,
            isPlaying = isPlaying,
            accentColor = if (isAudio) colors.audioGreen else colors.accent,
            activeRangeEffect = rangeTargetEffect,
            onTogglePlay = if (isAudio) onHearClip else onTogglePlay,
            onSeek = onSeek,
            onUpdateEffectRange = { effId, s, e -> onUpdateEffectRange(effId, s, e) }
        )

        // Main Settings Workspace Body
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (isAudio) {
                if (activeTab == ActiveInspectorTab.TRANSITION) {
                    GLTransitionInspectorPane(
                        clip = clip,
                        isGridMode = isGridMode,
                        onToggleGridMode = onToggleGridMode,
                        onSetTransition = onSetTransition
                    )
                } else when (audioSubTab) {
                    AudioInspectorSubTab.MIX -> AudioMixPane(
                        clip = clip,
                        onUpdateVolume = onUpdateVolume,
                        onUpdatePan = onUpdatePan,
                        onToggleMute = onToggleClipMute,
                        onUpdateFade = onUpdateFade,
                        onCycleSpeed = onCycleSpeed
                    )
                    AudioInspectorSubTab.EQUALISER -> AudioEqualiserPane(
                        clip = clip,
                        onUpdateEq = onUpdateEq
                    )
                    AudioInspectorSubTab.PITCH -> AudioPitchPane(
                        clip = clip,
                        onUpdatePitch = onUpdatePitch,
                        onCycleSpeed = onCycleSpeed
                    )
                    AudioInspectorSubTab.EFFECTS -> {
                        if (selectedEffect != null) {
                            EffectDetailPane(
                                clip = clip,
                                effect = selectedEffect,
                                playheadMs = playheadMs,
                                autoKeyframeEnabled = autoKeyframeEnabled,
                                accentColor = colors.audioGreen,
                                onToggleAutoKeyframe = onToggleAutoKeyframe,
                                onBack = onBackFromEffectDetail,
                                onReset = { onResetEffect(selectedEffect.id) },
                                onToggleEnabled = { onToggleEffectSwitch(selectedEffect.type) },
                                onRemove = { onRemoveEffect(selectedEffect.id) },
                                onUpdateIntensity = { onUpdateEffectIntensity(selectedEffect.id, it) },
                                onUpdateParams = { p1, p2, p3, preset ->
                                    onUpdateEffectParams(selectedEffect.id, p1, p2, p3, preset)
                                },
                                onUpdateRange = { s, e -> onUpdateEffectRange(selectedEffect.id, s, e) },
                                onToggleKeyframe = { onToggleEffectKeyframe(selectedEffect.id) },
                                onPrevKeyframe = { onPrevEffectKeyframe(selectedEffect.id) },
                                onNextKeyframe = { onNextEffectKeyframe(selectedEffect.id) }
                            )
                        } else {
                            EffectsCatalogPane(
                                clip = clip,
                                isAudio = true,
                                isGridMode = isGridMode,
                                accentColor = colors.audioGreen,
                                onToggleViewMode = onToggleGridMode,
                                onToggleSwitch = onToggleEffectSwitch,
                                onOpenDetail = onOpenEffectDetail
                            )
                        }
                    }
                }
            } else {
                when (activeTab) {
                    ActiveInspectorTab.MASKS -> MaskInspectorPane(
                        clip = clip,
                        playheadMs = playheadMs,
                        selectedMaskId = selectedMaskId,
                        autoKeyframeEnabled = autoKeyframeEnabled,
                        isProcessingAiTask = isProcessingAiTask,
                        onSelectMask = onSelectMask,
                        onAddMask = onAddMask,
                        onUpdateMask = onUpdateMask,
                        onRemoveMask = onRemoveMask,
                        onToggleMaskKeyframe = onToggleMaskKeyframe,
                        onPrevMaskKeyframe = onPrevMaskKeyframe,
                        onNextMaskKeyframe = onNextMaskKeyframe,
                        onMotionTrackMask = onMotionTrackMask
                    )
                    ActiveInspectorTab.SHAPE -> ShapeInspectorPane(
                        clip = clip,
                        playheadMs = playheadMs,
                        autoKeyframeEnabled = autoKeyframeEnabled,
                        onUpdateShape = onUpdateShape,
                        onToggleShapeKeyframe = onToggleShapeKeyframe,
                        onPrevShapeKeyframe = onPrevShapeKeyframe,
                        onNextShapeKeyframe = onNextShapeKeyframe
                    )
                    ActiveInspectorTab.TEXT_STYLE -> TextStyleInspectorPane(
                        clip = clip,
                        uploadedFonts = uploadedFonts,
                        isProcessingAiTask = isProcessingAiTask,
                        onEditTextClick = onEditTextCopy,
                        onImportSrtClick = onImportSrtClick,
                        onRunAutoCaptionsClick = onAutoCaptionClick,
                        onUploadCustomFontClick = onUploadCustomFontClick,
                        onUpdateTextStyle = onUpdateTextStyle
                    )
                    ActiveInspectorTab.TRANSFORM -> TransformInspectorPane(
                        clip = clip,
                        playheadMs = playheadMs,
                        autoKeyframeEnabled = autoKeyframeEnabled,
                        onToggleAutoKeyframe = onToggleAutoKeyframe,
                        onUpdateTransform = onUpdateTransform,
                        onToggleKeyframe = onToggleKeyframeAtPlayhead,
                        onPrevKeyframe = onPrevKeyframe,
                        onNextKeyframe = onNextKeyframe,
                        onResetTransform = onResetTransform
                    )
                    ActiveInspectorTab.KEYFRAMES -> KeyframeInspectorPane(
                        clip = clip,
                        playheadMs = playheadMs,
                        autoKeyframeEnabled = autoKeyframeEnabled,
                        onToggleAutoKeyframe = onToggleAutoKeyframe,
                        onToggleKeyframe = onToggleKeyframeAtPlayhead,
                        onPrevKeyframe = onPrevKeyframe,
                        onNextKeyframe = onNextKeyframe,
                        onUpdateTransform = onUpdateTransform,
                        onResetTransform = onResetTransform
                    )
                    ActiveInspectorTab.TRANSITION -> GLTransitionInspectorPane(
                        clip = clip,
                        isGridMode = isGridMode,
                        onToggleGridMode = onToggleGridMode,
                        onSetTransition = onSetTransition
                    )
                    else -> {
                        if (selectedEffect != null) {
                            EffectDetailPane(
                                clip = clip,
                                effect = selectedEffect,
                                playheadMs = playheadMs,
                                autoKeyframeEnabled = autoKeyframeEnabled,
                                accentColor = colors.accent,
                                onToggleAutoKeyframe = onToggleAutoKeyframe,
                                onBack = onBackFromEffectDetail,
                                onReset = { onResetEffect(selectedEffect.id) },
                                onToggleEnabled = { onToggleEffectSwitch(selectedEffect.type) },
                                onRemove = { onRemoveEffect(selectedEffect.id) },
                                onUpdateIntensity = { onUpdateEffectIntensity(selectedEffect.id, it) },
                                onUpdateParams = { p1, p2, p3, preset ->
                                    onUpdateEffectParams(selectedEffect.id, p1, p2, p3, preset)
                                },
                                onUpdateRange = { s, e -> onUpdateEffectRange(selectedEffect.id, s, e) },
                                onToggleKeyframe = { onToggleEffectKeyframe(selectedEffect.id) },
                                onPrevKeyframe = { onPrevEffectKeyframe(selectedEffect.id) },
                                onNextKeyframe = { onNextEffectKeyframe(selectedEffect.id) },
                                onUpdateChromaKeyColor = onUpdateChromaKeyColor,
                                isPickingChromaColor = isPickingChromaColor,
                                onToggleChromaPicker = onToggleChromaPicker
                            )
                        } else {
                            EffectsCatalogPane(
                                clip = clip,
                                isAudio = false,
                                isGridMode = isGridMode,
                                accentColor = colors.accent,
                                onToggleViewMode = onToggleGridMode,
                                onToggleSwitch = onToggleEffectSwitch,
                                onOpenDetail = onOpenEffectDetail
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EffectsCatalogPane(
    clip: TimelineClip,
    isAudio: Boolean,
    isGridMode: Boolean,
    accentColor: Color,
    onToggleViewMode: () -> Unit,
    onToggleSwitch: (EffectType) -> Unit,
    onOpenDetail: (EffectType) -> Unit
) {
    val colors = LocalGradenColors.current
    val itemsList = EffectType.entries.filter { it.isAudioEffect == isAudio }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (isAudio) "Audio Effects (${clip.effects.count { it.enabled }} active)"
                else "Visual Effects (${clip.effects.count { it.enabled }} active)",
                style = MaterialTheme.typography.labelLarge,
                color = colors.textSecondary
            )
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.card)
                    .border(0.6.dp, colors.border, RoundedCornerShape(10.dp))
                    .clickable(onClick = onToggleViewMode)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag("effects_view_mode_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = if (isGridMode) Icons.AutoMirrored.Rounded.List else Icons.Rounded.GridView,
                    contentDescription = "Switch Grid or List",
                    tint = accentColor,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = if (isGridMode) "List" else "Grid",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textPrimary
                )
            }
        }

        if (isGridMode) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 110.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(itemsList, key = { it.name }) { effType ->
                    val attached = clip.effects.firstOrNull { it.type == effType }
                    val isEnabled = attached?.enabled == true
                    val badgeColor = effectBadgeColor(effType)

                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isEnabled) colors.cardHigh else colors.panel)
                            .border(
                                width = if (isEnabled) 1.2.dp else 0.6.dp,
                                color = if (isEnabled) accentColor else colors.borderSubtle,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable { onOpenDetail(effType) }
                            .padding(10.dp)
                            .testTag("effect_grid_card_${effType.name.lowercase()}"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(badgeColor.copy(alpha = 0.22f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = effectIcon(effType),
                                    contentDescription = effType.displayName,
                                    tint = badgeColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Switch(
                                checked = isEnabled,
                                onCheckedChange = { onToggleSwitch(effType) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                    checkedTrackColor = accentColor,
                                    uncheckedTrackColor = colors.cardHigh,
                                    uncheckedThumbColor = colors.textSecondary
                                ),
                                modifier = Modifier
                                    .height(24.dp)
                                    .testTag("effect_switch_${effType.name.lowercase()}")
                            )
                        }
                        Column {
                            Text(
                                text = effType.displayName,
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isEnabled) "${((attached?.intensity ?: 0.6f) * 100).toInt()}% · ${attached?.presetName ?: "On"}" else "Off",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isEnabled) accentColor else colors.textMuted,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(itemsList, key = { it.name }) { effType ->
                    val attached = clip.effects.firstOrNull { it.type == effType }
                    val isEnabled = attached?.enabled == true
                    val badgeColor = effectBadgeColor(effType)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isEnabled) colors.cardHigh else colors.panel)
                            .border(
                                width = if (isEnabled) 1.dp else 0.5.dp,
                                color = if (isEnabled) accentColor else colors.borderSubtle,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { onOpenDetail(effType) }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .testTag("effect_list_row_${effType.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(badgeColor.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = effectIcon(effType),
                                contentDescription = effType.displayName,
                                tint = badgeColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = effType.displayName,
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.textPrimary
                            )
                            Text(
                                text = effType.description,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Switch(
                            checked = isEnabled,
                            onCheckedChange = { onToggleSwitch(effType) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                checkedTrackColor = accentColor,
                                uncheckedTrackColor = colors.cardHigh,
                                uncheckedThumbColor = colors.textSecondary
                            ),
                            modifier = Modifier.height(24.dp)
                        )
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Edit ${effType.displayName}",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EffectDetailPane(
    clip: TimelineClip,
    effect: ClipEffect,
    playheadMs: Long,
    autoKeyframeEnabled: Boolean,
    accentColor: Color,
    onToggleAutoKeyframe: () -> Unit,
    onBack: () -> Unit,
    onReset: () -> Unit,
    onToggleEnabled: () -> Unit,
    onRemove: () -> Unit,
    onUpdateIntensity: (Float) -> Unit,
    onUpdateParams: (Float?, Float?, Float?, String?) -> Unit,
    onUpdateRange: (Long, Long) -> Unit,
    onToggleKeyframe: () -> Unit,
    onPrevKeyframe: () -> Unit,
    onNextKeyframe: () -> Unit,
    onUpdateChromaKeyColor: (Long) -> Unit = {},
    isPickingChromaColor: Boolean = false,
    onToggleChromaPicker: () -> Unit = {}
) {
    val colors = LocalGradenColors.current
    val badgeColor = effectBadgeColor(effect.type)
    val clipLocalMs = TransformMath.clampClipLocalMs(clip, playheadMs)
    val hasKfHere = TransformMath.hasEffectKeyframeNear(effect, clipLocalMs)
    val (activeVal1, activeVal2, activeVal3) = TransformMath.evaluateEffectParamsRaw(effect, clipLocalMs)
    val presets = presetsForEffect(effect.type)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Detail Header: << Icon Title  [Auto◆] [Reset] [Switch] [Trash]
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(colors.card)
                        .clickable(onClick = onBack)
                        .testTag("effect_detail_back"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back to Effects",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(badgeColor.copy(alpha = 0.24f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = effectIcon(effect.type),
                        contentDescription = null,
                        tint = badgeColor,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Text(
                    text = effect.type.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AutoKeyframeToggleButton(
                    enabled = autoKeyframeEnabled,
                    accentColor = accentColor,
                    onClick = onToggleAutoKeyframe,
                    testTag = "effect_auto_keyframe_toggle"
                )
                Icon(
                    imageVector = Icons.Rounded.RestartAlt,
                    contentDescription = "Reset effect",
                    tint = colors.textSecondary,
                    modifier = Modifier
                        .size(20.dp)
                        .clickable(onClick = onReset)
                )
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Remove effect",
                    tint = colors.error,
                    modifier = Modifier
                        .size(20.dp)
                        .clickable(onClick = onRemove)
                )
                Switch(
                    checked = effect.enabled,
                    onCheckedChange = { onToggleEnabled() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = accentColor
                    ),
                    modifier = Modifier.height(24.dp)
                )
            }
        }

        Text(
            text = effect.type.description,
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary
        )

        // Response / Transfer Curve Graph
        EffectResponseCurveCanvas(
            effect = effect,
            evalIntensity = activeVal1,
            curveColor = badgeColor,
            modifier = Modifier
                .fillMaxWidth()
                .height(82.dp)
        )

        // Presets Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Presets",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted
            )
            presets.forEach { preset ->
                val isActive = if (preset.name == "None") {
                    !effect.enabled || effect.presetName == "None"
                } else {
                    effect.enabled && effect.presetName == preset.name
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isActive) accentColor.copy(alpha = 0.22f) else colors.card)
                        .border(
                            0.8.dp,
                            if (isActive) accentColor else colors.borderSubtle,
                            RoundedCornerShape(14.dp)
                        )
                        .clickable {
                            onUpdateParams(preset.p1, preset.p2, preset.p3, preset.name)
                        }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .testTag("effect_preset_${preset.name.lowercase()}")
                ) {
                    Text(
                        text = preset.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isActive) accentColor else colors.textPrimary
                    )
                }
            }
        }

        if (effect.type == EffectType.CHROMA_KEY) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Screen Key Color", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(Color(clip.chromaKeyColorHex))
                                .border(1.4.dp, Color.White, CircleShape)
                        )
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isPickingChromaColor) colors.accent else colors.card)
                                .border(
                                    0.8.dp,
                                    if (isPickingChromaColor) colors.accent else colors.border,
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable(onClick = onToggleChromaPicker)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("chromakey_eyedropper_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Colorize,
                                contentDescription = "Pick color from preview",
                                tint = if (isPickingChromaColor) MaterialTheme.colorScheme.onPrimary else colors.accent,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (isPickingChromaColor) "Tap Preview" else "Pick Color",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isPickingChromaColor) MaterialTheme.colorScheme.onPrimary else colors.textPrimary
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        0xFF00D64BL,
                        0xFF0066FFL,
                        0xFF06B6D4L,
                        0xFFEC4899L,
                        0xFF101010L
                    ).forEach { hex ->
                        val isSel = clip.chromaKeyColorHex == hex
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .border(if (isSel) 2.dp else 0.7.dp, if (isSel) Color.White else colors.border, CircleShape)
                                .clickable { onUpdateChromaKeyColor(hex) }
                                .testTag("chromakey_color_${hex.toString(16)}")
                        )
                    }
                }
            }
        }

        // All Effect Parameters have inline [ < ◆ > ] Keyframe controls matching Opacity bar
        KeyframeableSliderRow(
            label = effect.type.param1Label,
            valueText = "${(activeVal1 * 100).toInt()}%",
            value = activeVal1,
            hasKeyframeHere = hasKfHere,
            keyframeCount = effect.keyframes.size,
            accentColor = accentColor,
            onValueChange = onUpdateIntensity,
            onToggleKeyframe = onToggleKeyframe,
            onPrevKeyframe = onPrevKeyframe,
            onNextKeyframe = onNextKeyframe,
            onResetValue = { onUpdateIntensity(0.5f) },
            testTagPrefix = "effect_param1"
        )

        KeyframeableSliderRow(
            label = effect.type.param2Label,
            valueText = "${(activeVal2 * 100).toInt()}%",
            value = activeVal2,
            hasKeyframeHere = hasKfHere,
            keyframeCount = effect.keyframes.size,
            accentColor = accentColor,
            onValueChange = { onUpdateParams(null, it, null, "Custom") },
            onToggleKeyframe = onToggleKeyframe,
            onPrevKeyframe = onPrevKeyframe,
            onNextKeyframe = onNextKeyframe,
            onResetValue = { onUpdateParams(null, 0.45f, null, "Custom") },
            testTagPrefix = "effect_param2"
        )

        KeyframeableSliderRow(
            label = effect.type.param3Label,
            valueText = "${(activeVal3 * 100).toInt()}%",
            value = activeVal3,
            hasKeyframeHere = hasKfHere,
            keyframeCount = effect.keyframes.size,
            accentColor = accentColor,
            onValueChange = { onUpdateParams(null, null, it, "Custom") },
            onToggleKeyframe = onToggleKeyframe,
            onPrevKeyframe = onPrevKeyframe,
            onNextKeyframe = onNextKeyframe,
            onResetValue = { onUpdateParams(null, null, 0.35f, "Custom") },
            testTagPrefix = "effect_param3"
        )

        // Active Clip Range Slider
        val maxDurF = clip.durationMs.coerceAtLeast(400L).toFloat()
        Column {
            Text(
                text = "Active Clip Range · ${formatDurationShort(effect.rangeStartMs)} – ${formatDurationShort(effect.rangeEndMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary
            )
            RangeSlider(
                value = effect.rangeStartMs.toFloat().coerceIn(0f, maxDurF)..
                    effect.rangeEndMs.toFloat().coerceIn(0f, maxDurF),
                onValueChange = { range -> onUpdateRange(range.start.toLong(), range.endInclusive.toLong()) },
                valueRange = 0f..maxDurF,
                colors = SliderDefaults.colors(
                    thumbColor = accentColor,
                    activeTrackColor = accentColor,
                    inactiveTrackColor = colors.border
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .testTag("effect_clip_range_slider")
            )
        }
    }
}

@Composable
private fun EffectResponseCurveCanvas(
    effect: ClipEffect,
    evalIntensity: Float,
    curveColor: Color,
    modifier: Modifier = Modifier
) {
    val colors = LocalGradenColors.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(colors.panel)
            .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
            .padding(8.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val steps = 4
            for (i in 0..steps) {
                val y = (i / steps.toFloat()) * size.height
                drawLine(colors.borderSubtle, Offset(0f, y), Offset(size.width, y), strokeWidth = 0.8.dp.toPx())
                val x = (i / steps.toFloat()) * size.width
                drawLine(colors.borderSubtle, Offset(x, 0f), Offset(x, size.height), strokeWidth = 0.8.dp.toPx())
            }
            // Linear unity reference diagonal
            drawLine(
                color = colors.textMuted.copy(alpha = 0.35f),
                start = Offset(0f, size.height),
                end = Offset(size.width, 0f),
                strokeWidth = 1.dp.toPx()
            )
            val path = Path()
            val samples = 40
            for (i in 0..samples) {
                val nx = i / samples.toFloat()
                val ny = when (effect.type) {
                    EffectType.COMPRESSOR, EffectType.LIMITER -> {
                        val thresh = 1f - evalIntensity * 0.7f
                        val ratio = 1f + effect.secondaryParam * 7f
                        if (nx <= thresh) nx else thresh + (nx - thresh) / ratio
                    }
                    EffectType.NOISE_REDUCTION, EffectType.VOICE_ISOLATION, EffectType.REMOVE_SILENCE -> {
                        val gate = evalIntensity * 0.45f
                        if (nx < gate) nx * 0.25f else (nx - gate * 0.75f) / (1f - gate * 0.75f).coerceAtLeast(0.2f)
                    }
                    else -> {
                        val gamma = 1.5f - evalIntensity * 0.9f
                        (nx.pow(gamma) * (0.55f + 0.45f * effect.secondaryParam) +
                            0.12f * effect.tertiaryParam * sin(nx * Math.PI.toFloat())).coerceIn(0f, 1f)
                    }
                }.coerceIn(0f, 1f)
                val px = nx * size.width
                val py = size.height - ny * size.height
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            drawPath(
                path = path,
                color = if (effect.enabled) curveColor else colors.textMuted,
                style = Stroke(width = 2.4.dp.toPx())
            )
        }
    }
}

@Composable
private fun AudioMixPane(
    clip: TimelineClip,
    onUpdateVolume: (Float) -> Unit,
    onUpdatePan: (Float) -> Unit,
    onToggleMute: () -> Unit,
    onUpdateFade: (Long, Long) -> Unit,
    onCycleSpeed: () -> Unit
) {
    val colors = LocalGradenColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (clip.muted) colors.error.copy(alpha = 0.2f) else colors.card)
                    .border(0.6.dp, if (clip.muted) colors.error else colors.border, RoundedCornerShape(10.dp))
                    .clickable(onClick = onToggleMute)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = if (clip.muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = "Mute clip",
                    tint = if (clip.muted) colors.error else colors.audioGreen,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (clip.muted) "Muted" else "Audio On",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textPrimary
                )
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.card)
                    .border(0.6.dp, colors.border, RoundedCornerShape(10.dp))
                    .clickable(onClick = onCycleSpeed)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Speed,
                    contentDescription = "Clip speed",
                    tint = colors.audioGreen,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Speed ${clip.speed}x",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textPrimary
                )
            }
        }

        LabeledSliderRow(
            label = "Clip Volume",
            valueText = "${(clip.volume * 100).toInt()}%",
            value = clip.volume,
            valueRange = 0f..2f,
            onValueChange = onUpdateVolume,
            accentColor = colors.audioGreen
        )

        val panPct = (clip.pan * 100).toInt()
        val panLabel = when {
            panPct < -3 -> "${-panPct}% L"
            panPct > 3 -> "${panPct}% R"
            else -> "Center"
        }
        LabeledSliderRow(
            label = "Stereo Pan",
            valueText = panLabel,
            value = clip.pan,
            valueRange = -1f..1f,
            onValueChange = onUpdatePan,
            accentColor = colors.audioGreen
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(-1f to "Hard L", -0.45f to "Left", 0f to "Center", 0.45f to "Right", 1f to "Hard R").forEach { (pVal, lbl) ->
                val active = kotlin.math.abs(clip.pan - pVal) < 0.08f
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (active) colors.audioGreenContainer else colors.card)
                        .border(0.7.dp, if (active) colors.audioGreen else colors.borderSubtle, RoundedCornerShape(8.dp))
                        .clickable { onUpdatePan(pVal) }
                        .padding(vertical = 5.dp)
                        .testTag("clip_pan_preset_${lbl.lowercase().replace(" ", "_")}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(lbl, style = MaterialTheme.typography.labelSmall, color = if (active) colors.audioGreen else colors.textPrimary)
                }
            }
        }

        val maxFade = (clip.durationMs / 2L).coerceAtLeast(500L).toFloat()
        LabeledSliderRow(
            label = "Fade In",
            valueText = formatDurationShort(clip.fadeInMs),
            value = clip.fadeInMs.toFloat().coerceIn(0f, maxFade),
            valueRange = 0f..maxFade,
            onValueChange = { onUpdateFade(it.toLong(), clip.fadeOutMs) },
            accentColor = colors.audioGreen
        )
        LabeledSliderRow(
            label = "Fade Out",
            valueText = formatDurationShort(clip.fadeOutMs),
            value = clip.fadeOutMs.toFloat().coerceIn(0f, maxFade),
            valueRange = 0f..maxFade,
            onValueChange = { onUpdateFade(clip.fadeInMs, it.toLong()) },
            accentColor = colors.audioGreen
        )
    }
}

@Composable
private fun AudioEqualiserPane(
    clip: TimelineClip,
    onUpdateEq: (Float, Float, Float) -> Unit
) {
    val colors = LocalGradenColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // EQ Frequency Curve Canvas
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(74.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.panel)
                .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                .padding(8.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val midY = size.height / 2f
                drawLine(colors.border, Offset(0f, midY), Offset(size.width, midY), strokeWidth = 1.dp.toPx())
                val path = Path()
                val samples = 36
                for (i in 0..samples) {
                    val nx = i / samples.toFloat()
                    val lowW = (1f - nx * 2f).coerceIn(0f, 1f)
                    val midW = 1f - kotlin.math.abs(nx - 0.5f) * 2f
                    val highW = ((nx - 0.5f) * 2f).coerceIn(0f, 1f)
                    val db = clip.eqLowDb * lowW + clip.eqMidDb * midW + clip.eqHighDb * highW
                    val py = (midY - (db / 12f) * (size.height * 0.44f)).coerceIn(2f, size.height - 2f)
                    val px = nx * size.width
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                drawPath(path, color = colors.audioGreen, style = Stroke(width = 2.4.dp.toPx()))
            }
        }

        // EQ Presets
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val eqPresets = listOf(
                "None" to Triple(0f, 0f, 0f),
                "Voice" to Triple(-3f, 4.5f, 3f),
                "Bass+" to Triple(6f, 0f, 1f),
                "Bright" to Triple(-1f, 2f, 5.5f)
            )
            eqPresets.forEach { (name, vals) ->
                val active = kotlin.math.abs(clip.eqLowDb - vals.first) < 0.25f &&
                    kotlin.math.abs(clip.eqMidDb - vals.second) < 0.25f &&
                    kotlin.math.abs(clip.eqHighDb - vals.third) < 0.25f
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) colors.audioGreenContainer else colors.card)
                        .border(0.7.dp, if (active) colors.audioGreen else colors.borderSubtle, RoundedCornerShape(10.dp))
                        .clickable { onUpdateEq(vals.first, vals.second, vals.third) }
                        .padding(vertical = 6.dp)
                        .testTag("eq_preset_${name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(name, style = MaterialTheme.typography.labelSmall, color = if (active) colors.audioGreen else colors.textPrimary)
                }
            }
        }

        LabeledSliderRow(
            label = "Low (100Hz)",
            valueText = String.format(Locale.US, "%+.1f dB", clip.eqLowDb),
            value = clip.eqLowDb,
            valueRange = -12f..12f,
            onValueChange = { onUpdateEq(it, clip.eqMidDb, clip.eqHighDb) },
            accentColor = colors.audioGreen
        )
        LabeledSliderRow(
            label = "Mid (1kHz)",
            valueText = String.format(Locale.US, "%+.1f dB", clip.eqMidDb),
            value = clip.eqMidDb,
            valueRange = -12f..12f,
            onValueChange = { onUpdateEq(clip.eqLowDb, it, clip.eqHighDb) },
            accentColor = colors.audioGreen
        )
        LabeledSliderRow(
            label = "High (8kHz)",
            valueText = String.format(Locale.US, "%+.1f dB", clip.eqHighDb),
            value = clip.eqHighDb,
            valueRange = -12f..12f,
            onValueChange = { onUpdateEq(clip.eqLowDb, clip.eqMidDb, it) },
            accentColor = colors.audioGreen
        )
    }
}

@Composable
private fun AudioPitchPane(
    clip: TimelineClip,
    onUpdatePitch: (Float) -> Unit,
    onCycleSpeed: () -> Unit
) {
    val colors = LocalGradenColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        LabeledSliderRow(
            label = "Pitch Shift",
            valueText = String.format(Locale.US, "%+.1f st", clip.pitchSemitones),
            value = clip.pitchSemitones,
            valueRange = -12f..12f,
            onValueChange = onUpdatePitch,
            accentColor = colors.audioGreen
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(0f to "None", -4f to "Deep -4", 4f to "Bright +4", 7f to "Chip +7").forEach { (st, lbl) ->
                val active = kotlin.math.abs(clip.pitchSemitones - st) < 0.3f
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) colors.audioGreenContainer else colors.card)
                        .border(0.8.dp, if (active) colors.audioGreen else colors.borderSubtle, RoundedCornerShape(10.dp))
                        .clickable { onUpdatePitch(st) }
                        .padding(vertical = 7.dp)
                        .testTag("pitch_preset_${lbl.lowercase().replace(" ", "_")}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(lbl, style = MaterialTheme.typography.labelSmall, color = if (active) colors.audioGreen else colors.textPrimary)
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(colors.card)
                .border(0.6.dp, colors.border, RoundedCornerShape(10.dp))
                .clickable(onClick = onCycleSpeed)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Playback Speed", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
            Text("${clip.speed}x (Tap to cycle)", style = MaterialTheme.typography.labelMedium, color = colors.audioGreen)
        }
    }
}

@Composable
private fun TransformInspectorPane(
    clip: TimelineClip,
    playheadMs: Long,
    autoKeyframeEnabled: Boolean,
    onToggleAutoKeyframe: () -> Unit,
    onUpdateTransform: (ClipTransform) -> Unit,
    onToggleKeyframe: () -> Unit,
    onPrevKeyframe: () -> Unit,
    onNextKeyframe: () -> Unit,
    onResetTransform: () -> Unit
) {
    val colors = LocalGradenColors.current
    val eval = TransformMath.evaluateAt(clip, playheadMs)
    val hasKfHere = TransformMath.hasKeyframeNear(clip, playheadMs)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Keyframe bar with Auto-Keyframe toggle + Reset
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Transform & Opacity", style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AutoKeyframeToggleButton(
                    enabled = autoKeyframeEnabled,
                    accentColor = colors.accent,
                    onClick = onToggleAutoKeyframe,
                    testTag = "transform_auto_keyframe_toggle"
                )
                Icon(
                    imageVector = Icons.Rounded.RestartAlt,
                    contentDescription = "Reset transform",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp).clickable(onClick = onResetTransform)
                )
            }
        }

        KeyframeableSliderRow(
            label = "Position X",
            valueText = "${(eval.offsetX * 1920).toInt()} px",
            value = eval.offsetX,
            valueRange = -0.8f..0.8f,
            hasKeyframeHere = hasKfHere,
            keyframeCount = clip.keyframes.size,
            accentColor = colors.accent,
            onValueChange = { onUpdateTransform(eval.copy(offsetX = it)) },
            onToggleKeyframe = onToggleKeyframe,
            onPrevKeyframe = onPrevKeyframe,
            onNextKeyframe = onNextKeyframe,
            onResetValue = { onUpdateTransform(eval.copy(offsetX = 0f)) },
            testTagPrefix = "transform_pos_x"
        )
        KeyframeableSliderRow(
            label = "Position Y",
            valueText = "${(eval.offsetY * 1080).toInt()} px",
            value = eval.offsetY,
            valueRange = -0.8f..0.8f,
            hasKeyframeHere = hasKfHere,
            keyframeCount = clip.keyframes.size,
            accentColor = colors.accent,
            onValueChange = { onUpdateTransform(eval.copy(offsetY = it)) },
            onToggleKeyframe = onToggleKeyframe,
            onPrevKeyframe = onPrevKeyframe,
            onNextKeyframe = onNextKeyframe,
            onResetValue = { onUpdateTransform(eval.copy(offsetY = 0f)) },
            testTagPrefix = "transform_pos_y"
        )
        KeyframeableSliderRow(
            label = "Scale",
            valueText = "${(eval.scale * 100).toInt()}%",
            value = eval.scale,
            valueRange = 0.15f..3.5f,
            hasKeyframeHere = hasKfHere,
            keyframeCount = clip.keyframes.size,
            accentColor = colors.accent,
            onValueChange = { onUpdateTransform(eval.copy(scale = it)) },
            onToggleKeyframe = onToggleKeyframe,
            onPrevKeyframe = onPrevKeyframe,
            onNextKeyframe = onNextKeyframe,
            onResetValue = { onUpdateTransform(eval.copy(scale = 1f)) },
            testTagPrefix = "transform_scale"
        )
        KeyframeableSliderRow(
            label = "Opacity",
            valueText = "${(eval.opacity * 100).toInt()}%",
            value = eval.opacity,
            valueRange = 0f..1f,
            hasKeyframeHere = hasKfHere,
            keyframeCount = clip.keyframes.size,
            accentColor = colors.accent,
            onValueChange = { onUpdateTransform(eval.copy(opacity = it)) },
            onToggleKeyframe = onToggleKeyframe,
            onPrevKeyframe = onPrevKeyframe,
            onNextKeyframe = onNextKeyframe,
            onResetValue = { onUpdateTransform(eval.copy(opacity = 1f)) },
            testTagPrefix = "transform_opacity"
        )
        KeyframeableSliderRow(
            label = "Rotation",
            valueText = String.format(Locale.US, "%.1f°", eval.rotationDeg),
            value = eval.rotationDeg,
            valueRange = -180f..180f,
            hasKeyframeHere = hasKfHere,
            keyframeCount = clip.keyframes.size,
            accentColor = colors.accent,
            onValueChange = { onUpdateTransform(eval.copy(rotationDeg = it)) },
            onToggleKeyframe = onToggleKeyframe,
            onPrevKeyframe = onPrevKeyframe,
            onNextKeyframe = onNextKeyframe,
            onResetValue = { onUpdateTransform(eval.copy(rotationDeg = 0f)) },
            testTagPrefix = "transform_rotation"
        )

        // Rotate 90° pills
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Rotate 90°", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0f, 90f, 180f, -90f).forEach { deg ->
                    val selected = kotlin.math.abs(eval.rotationDeg - deg) < 1f
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) colors.textPrimary else colors.card)
                            .border(0.6.dp, colors.border, RoundedCornerShape(8.dp))
                            .clickable { onUpdateTransform(eval.copy(rotationDeg = deg)) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("rotate_pill_${deg.toInt()}")
                    ) {
                        Text(
                            text = "${deg.toInt()}°",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) colors.canvas else colors.textPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KeyframeInspectorPane(
    clip: TimelineClip,
    playheadMs: Long,
    autoKeyframeEnabled: Boolean,
    onToggleAutoKeyframe: () -> Unit,
    onToggleKeyframe: () -> Unit,
    onPrevKeyframe: () -> Unit,
    onNextKeyframe: () -> Unit,
    onUpdateTransform: (ClipTransform) -> Unit,
    onResetTransform: () -> Unit
) {
    val colors = LocalGradenColors.current
    val eval = TransformMath.evaluateAt(clip, playheadMs)
    val hasKfHere = TransformMath.hasKeyframeNear(clip, playheadMs)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        KeyframeInspectorStrip(
            clip = clip,
            playheadMs = playheadMs,
            onToggleKeyframe = onToggleKeyframe,
            onPrevKeyframe = onPrevKeyframe,
            onNextKeyframe = onNextKeyframe,
            onOpacityChange = { onUpdateTransform(eval.copy(opacity = it)) },
            onResetTransform = onResetTransform
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (clip.keyframes.isEmpty()) "No keyframes yet"
                else "${clip.keyframes.size} keyframe(s)",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AutoKeyframeToggleButton(
                    enabled = autoKeyframeEnabled,
                    accentColor = colors.accent,
                    onClick = onToggleAutoKeyframe,
                    testTag = "keyframe_auto_keyframe_toggle"
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (hasKfHere) colors.accentContainer else colors.card)
                        .border(0.8.dp, if (hasKfHere) colors.accent else colors.border, RoundedCornerShape(10.dp))
                        .clickable(onClick = onToggleKeyframe)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = if (hasKfHere) "Remove ◆" else "Add ◆",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hasKfHere) colors.accent else colors.textPrimary
                    )
                }
            }
        }

        KeyframeableSliderRow(
            label = "Position X",
            valueText = "${(eval.offsetX * 1920).toInt()} px",
            value = eval.offsetX,
            valueRange = -0.8f..0.8f,
            hasKeyframeHere = hasKfHere,
            keyframeCount = clip.keyframes.size,
            accentColor = colors.accent,
            onValueChange = { onUpdateTransform(eval.copy(offsetX = it)) },
            onToggleKeyframe = onToggleKeyframe,
            onPrevKeyframe = onPrevKeyframe,
            onNextKeyframe = onNextKeyframe,
            onResetValue = { onUpdateTransform(eval.copy(offsetX = 0f)) },
            testTagPrefix = "kf_pos_x"
        )
        KeyframeableSliderRow(
            label = "Position Y",
            valueText = "${(eval.offsetY * 1080).toInt()} px",
            value = eval.offsetY,
            valueRange = -0.8f..0.8f,
            hasKeyframeHere = hasKfHere,
            keyframeCount = clip.keyframes.size,
            accentColor = colors.accent,
            onValueChange = { onUpdateTransform(eval.copy(offsetY = it)) },
            onToggleKeyframe = onToggleKeyframe,
            onPrevKeyframe = onPrevKeyframe,
            onNextKeyframe = onNextKeyframe,
            onResetValue = { onUpdateTransform(eval.copy(offsetY = 0f)) },
            testTagPrefix = "kf_pos_y"
        )
        KeyframeableSliderRow(
            label = "Scale",
            valueText = "${(eval.scale * 100).toInt()}%",
            value = eval.scale,
            valueRange = 0.15f..3.5f,
            hasKeyframeHere = hasKfHere,
            keyframeCount = clip.keyframes.size,
            accentColor = colors.accent,
            onValueChange = { onUpdateTransform(eval.copy(scale = it)) },
            onToggleKeyframe = onToggleKeyframe,
            onPrevKeyframe = onPrevKeyframe,
            onNextKeyframe = onNextKeyframe,
            onResetValue = { onUpdateTransform(eval.copy(scale = 1f)) },
            testTagPrefix = "kf_scale"
        )
        KeyframeableSliderRow(
            label = "Rotation",
            valueText = "${eval.rotationDeg.toInt()}°",
            value = eval.rotationDeg,
            valueRange = -180f..180f,
            hasKeyframeHere = hasKfHere,
            keyframeCount = clip.keyframes.size,
            accentColor = colors.accent,
            onValueChange = { onUpdateTransform(eval.copy(rotationDeg = it)) },
            onToggleKeyframe = onToggleKeyframe,
            onPrevKeyframe = onPrevKeyframe,
            onNextKeyframe = onNextKeyframe,
            onResetValue = { onUpdateTransform(eval.copy(rotationDeg = 0f)) },
            testTagPrefix = "kf_rotation"
        )
    }
}

@Composable
private fun GLTransitionInspectorPane(
    clip: TimelineClip,
    isGridMode: Boolean = true,
    onToggleGridMode: () -> Unit = {},
    onSetTransition: (ClipTransition?, Boolean) -> Unit
) {
    val colors = LocalGradenColors.current
    val isAudio = clip.type == MediaType.AUDIO
    var isOutMode by remember(clip.id) { mutableStateOf(false) }
    var transitionGroup by remember(clip.id) { mutableStateOf("All") }
    val activeSlot = if (isOutMode) clip.transitionOut else clip.transitionIn
    val defaultAudioType = if (isAudio) AudioTransitionType.NONE else AudioTransitionType.CROSSFADE
    val current = activeSlot ?: ClipTransition(type = GLTransitionType.NONE, audioType = defaultAudioType)
    val slotConfigured = if (isAudio) current.audioType != AudioTransitionType.NONE else current.type != GLTransitionType.NONE || current.audioType != AudioTransitionType.NONE

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Header + In / Out Transition Slot Switcher + Grid/List Mode Toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.width(124.dp)
            ) {
                SegmentedPill(
                    label = if (clip.transitionIn != null) "In •" else "In",
                    selected = !isOutMode,
                    accentColor = if (isAudio) colors.audioGreen else colors.accent,
                    onClick = { isOutMode = false },
                    modifier = Modifier.weight(1f),
                    testTag = "transition_mode_in"
                )
                SegmentedPill(
                    label = if (clip.transitionOut != null) "Out •" else "Out",
                    selected = isOutMode,
                    accentColor = if (isAudio) colors.audioGreen else colors.accent,
                    onClick = { isOutMode = true },
                    modifier = Modifier.weight(1f),
                    testTag = "transition_mode_out"
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (isAudio) {
                        "Audio ${if (isOutMode) "Out" else "In"} · ${current.audioType.displayName}"
                    } else {
                        "${if (isOutMode) "Out" else "In"} · ${current.type.displayName}"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isAudio) colors.audioGreen else colors.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.panel)
                        .border(0.6.dp, colors.border, RoundedCornerShape(8.dp))
                        .clickable(onClick = onToggleGridMode)
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag("transition_view_mode_toggle")
                ) {
                    Icon(
                        imageVector = if (isGridMode) Icons.AutoMirrored.Rounded.List else Icons.Rounded.GridView,
                        contentDescription = if (isGridMode) "Switch to List view" else "Switch to Grid view",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }

        if (slotConfigured) {
            val maxTrMs = (clip.durationMs / 2L).coerceAtLeast(400L).toFloat()
            LabeledSliderRow(
                label = "Duration",
                valueText = formatDurationShort(current.durationMs),
                value = current.durationMs.toFloat().coerceIn(200f, maxTrMs),
                valueRange = 200f..maxTrMs,
                onValueChange = { ms -> onSetTransition(current.copy(durationMs = ms.toLong()), isOutMode) },
                accentColor = if (isAudio) colors.audioGreen else colors.accent
            )
            if (!isAudio && current.type == GLTransitionType.DIRECTIONAL_WIPE) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0f to "Right", 90f to "Down", 180f to "Left", -90f to "Up").forEach { (ang, lbl) ->
                        val active = kotlin.math.abs(current.angleDeg - ang) < 1f
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) colors.accentContainer else colors.card)
                                .border(0.6.dp, if (active) colors.accent else colors.border, RoundedCornerShape(8.dp))
                                .clickable { onSetTransition(current.copy(angleDeg = ang), isOutMode) }
                                .padding(vertical = 5.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(lbl, style = MaterialTheme.typography.labelSmall, color = if (active) colors.accent else colors.textPrimary)
                        }
                    }
                }
            }
        }

        if (isAudio) {
            // Audio Transitions in full dark Studio Grid or List cards matching Visual Transitions
            if (isGridMode) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 112.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(AudioTransitionType.entries, key = { it.name }) { aType ->
                        val sel = current.audioType == aType
                        val cardTint = audioTransitionColor(aType)
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (sel) colors.audioGreenContainer else colors.panel)
                                .border(
                                    width = if (sel) 1.3.dp else 0.6.dp,
                                    color = if (sel) colors.audioGreen else colors.borderSubtle,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    if (aType == AudioTransitionType.NONE) {
                                        onSetTransition(null, isOutMode)
                                    } else {
                                        onSetTransition(
                                            current.copy(
                                                audioType = aType,
                                                durationMs = current.durationMs.coerceIn(250L, (clip.durationMs / 2).coerceAtLeast(300L))
                                            ),
                                            isOutMode
                                        )
                                    }
                                }
                                .padding(10.dp)
                                .testTag("audio_transition_${aType.name.lowercase()}"),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(cardTint.copy(alpha = 0.18f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = audioTransitionIcon(aType),
                                        contentDescription = aType.displayName,
                                        tint = if (sel) colors.audioGreen else cardTint,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Text(
                                    text = if (isOutMode) "OUT" else "IN",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (sel) colors.audioGreen else colors.textMuted
                                )
                            }
                            Text(
                                text = aType.displayName,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (sel) colors.audioGreen else colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = aType.description,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textMuted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(AudioTransitionType.entries, key = { it.name }) { aType ->
                        val sel = current.audioType == aType
                        val cardTint = audioTransitionColor(aType)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (sel) colors.audioGreenContainer else colors.panel)
                                .border(
                                    width = if (sel) 1.3.dp else 0.6.dp,
                                    color = if (sel) colors.audioGreen else colors.borderSubtle,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    if (aType == AudioTransitionType.NONE) {
                                        onSetTransition(null, isOutMode)
                                    } else {
                                        onSetTransition(
                                            current.copy(
                                                audioType = aType,
                                                durationMs = current.durationMs.coerceIn(250L, (clip.durationMs / 2).coerceAtLeast(300L))
                                            ),
                                            isOutMode
                                        )
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("audio_transition_${aType.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(cardTint.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = audioTransitionIcon(aType),
                                    contentDescription = aType.displayName,
                                    tint = if (sel) colors.audioGreen else cardTint,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = aType.displayName,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (sel) colors.audioGreen else colors.textPrimary,
                                    maxLines = 1
                                )
                                Text(
                                    text = aType.description,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = if (sel) "Active" else "Apply",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (sel) colors.audioGreen else colors.textMuted
                            )
                        }
                    }
                }
            }
        } else {
            // Audio Curve quick chips on Video clips + GL Visual Transitions Grid/List
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AudioTransitionType.entries.forEach { aType ->
                    val sel = current.audioType == aType
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sel) colors.audioGreenContainer else colors.card)
                            .border(
                                width = if (sel) 1.2.dp else 0.6.dp,
                                color = if (sel) colors.audioGreen else colors.borderSubtle,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                onSetTransition(
                                    current.copy(
                                        audioType = aType,
                                        durationMs = current.durationMs.coerceIn(250L, (clip.durationMs / 2).coerceAtLeast(300L))
                                    ),
                                    isOutMode
                                )
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                            .testTag("audio_transition_${aType.name.lowercase()}")
                    ) {
                        Text(
                            text = aType.displayName,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (sel) colors.audioGreen else colors.textPrimary
                        )
                    }
                }
            }

            // Category filter chips (graden-style): All + transition categories.
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                (listOf("All") + GLTransitionType.entries.map { it.category }.distinct()).forEach { g ->
                    val sel = transitionGroup == g
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (sel) colors.accent else colors.card)
                            .clickable { transitionGroup = g }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("transition_group_${g.lowercase()}")
                    ) {
                        Text(
                            g,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (sel) MaterialTheme.colorScheme.onPrimary else colors.textPrimary
                        )
                    }
                }
            }

            if (isGridMode) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 104.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(GLTransitionType.entries.filter { transitionGroup == "All" || it.category == transitionGroup }, key = { it.name }) { trType ->
                        val selected = current.type == trType
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) colors.accentContainer else colors.panel)
                                .border(
                                    width = if (selected) 1.3.dp else 0.6.dp,
                                    color = if (selected) colors.accent else colors.borderSubtle,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    if (trType == GLTransitionType.NONE && current.audioType == AudioTransitionType.NONE) {
                                        onSetTransition(null, isOutMode)
                                    } else {
                                        onSetTransition(
                                            current.copy(
                                                type = trType,
                                                durationMs = current.durationMs.coerceIn(250L, (clip.durationMs / 2).coerceAtLeast(300L))
                                            ),
                                            isOutMode
                                        )
                                    }
                                }
                                .padding(10.dp)
                                .testTag("gl_transition_${trType.shaderName}"),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (trType == GLTransitionType.NONE) {
                                Box(
                                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 10f),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CompareArrows,
                                        contentDescription = trType.displayName,
                                        tint = if (selected) colors.accent else colors.clipBlue,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            } else {
                                TransitionMiniature(
                                    type = trType,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .testTag("gl_transition_preview_${trType.shaderName}")
                                )
                            }
                            Text(
                                text = trType.displayName,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) colors.accent else colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(GLTransitionType.entries, key = { it.name }) { trType ->
                        val selected = current.type == trType
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) colors.accentContainer else colors.panel)
                                .border(
                                    width = if (selected) 1.3.dp else 0.6.dp,
                                    color = if (selected) colors.accent else colors.borderSubtle,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    if (trType == GLTransitionType.NONE && current.audioType == AudioTransitionType.NONE) {
                                        onSetTransition(null, isOutMode)
                                    } else {
                                        onSetTransition(
                                            current.copy(
                                                type = trType,
                                                durationMs = current.durationMs.coerceIn(250L, (clip.durationMs / 2).coerceAtLeast(300L))
                                            ),
                                            isOutMode
                                        )
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("gl_transition_${trType.shaderName}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CompareArrows,
                                    contentDescription = trType.displayName,
                                    tint = if (selected) colors.accent else colors.clipBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = trType.displayName,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) colors.accent else colors.textPrimary
                                )
                            }
                            Text(
                                text = trType.category,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) colors.accent else colors.textMuted
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun audioTransitionIcon(type: AudioTransitionType): ImageVector = when (type) {
    AudioTransitionType.NONE -> Icons.AutoMirrored.Rounded.VolumeOff
    AudioTransitionType.CROSSFADE -> Icons.Rounded.CompareArrows
    AudioTransitionType.EQUAL_POWER -> Icons.Rounded.GraphicEq
    AudioTransitionType.EXP_FADE -> Icons.AutoMirrored.Rounded.VolumeUp
    AudioTransitionType.TAPE_STOP -> Icons.Rounded.Speed
    AudioTransitionType.FILTER_SWEEP -> Icons.Rounded.Waves
    AudioTransitionType.ECHO_OUT -> Icons.Rounded.AutoAwesome
}

private fun audioTransitionColor(type: AudioTransitionType): Color = when (type) {
    AudioTransitionType.NONE -> Color(0xFF94A3B8)
    AudioTransitionType.CROSSFADE -> Color(0xFF22C55E)
    AudioTransitionType.EQUAL_POWER -> Color(0xFF38BDF8)
    AudioTransitionType.EXP_FADE -> Color(0xFF10B981)
    AudioTransitionType.TAPE_STOP -> Color(0xFFF59E0B)
    AudioTransitionType.FILTER_SWEEP -> Color(0xFF8B5CF6)
    AudioTransitionType.ECHO_OUT -> Color(0xFFEC4899)
}

@Composable
private fun SegmentedPill(
    label: String,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String
) {
    val colors = LocalGradenColors.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) accentColor.copy(alpha = 0.22f) else colors.card)
            .border(
                width = if (selected) 1.dp else 0.5.dp,
                color = if (selected) accentColor else colors.borderSubtle,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) accentColor else colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AutoKeyframeToggleButton(
    enabled: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    testTag: String
) {
    val colors = LocalGradenColors.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (enabled) accentColor.copy(alpha = 0.22f) else colors.panel)
            .border(
                width = if (enabled) 1.dp else 0.7.dp,
                color = if (enabled) accentColor else colors.border,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Diamond,
            contentDescription = "Auto Keyframe",
            tint = if (enabled) accentColor else colors.textSecondary,
            modifier = Modifier.size(12.dp)
        )
        Text(
            text = if (enabled) "Auto On" else "Auto",
            style = MaterialTheme.typography.labelSmall,
            color = if (enabled) accentColor else colors.textSecondary
        )
    }
}

@Composable
private fun ClipPreviewRangeScrubberBar(
    clip: TimelineClip,
    playheadMs: Long,
    isPlaying: Boolean,
    accentColor: Color,
    activeRangeEffect: ClipEffect?,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onUpdateEffectRange: (String, Long, Long) -> Unit
) {
    val colors = LocalGradenColors.current
    val maxDurF = clip.durationMs.coerceAtLeast(400L).toFloat()
    val localMs = TransformMath.clampClipLocalMs(clip, playheadMs)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.panel)
            .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(colors.card)
                    .border(0.7.dp, colors.border, CircleShape)
                    .clickable(onClick = onTogglePlay)
                    .testTag("inspector_clip_play_toggle"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Pause preview" else "Play clip preview",
                    tint = accentColor,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = formatDurationShort(localMs),
                style = MaterialTheme.typography.labelSmall,
                color = accentColor
            )
            Slider(
                value = localMs.toFloat().coerceIn(0f, maxDurF),
                onValueChange = { posF ->
                    onSeek(TransformMath.clipScrubToTimelineMs(clip, posF.toLong()))
                },
                valueRange = 0f..maxDurF,
                colors = SliderDefaults.colors(
                    thumbColor = accentColor,
                    activeTrackColor = accentColor,
                    inactiveTrackColor = colors.border
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(24.dp)
                    .testTag("inspector_clip_scrubber_slider")
            )
            Text(
                text = formatDurationShort(clip.durationMs),
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted
            )
        }

        if (activeRangeEffect != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Range",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted
                )
                RangeSlider(
                    value = activeRangeEffect.rangeStartMs.toFloat().coerceIn(0f, maxDurF)..
                        activeRangeEffect.rangeEndMs.toFloat().coerceIn(0f, maxDurF),
                    onValueChange = { range ->
                        onUpdateEffectRange(
                            activeRangeEffect.id,
                            range.start.toLong(),
                            range.endInclusive.toLong()
                        )
                    },
                    valueRange = 0f..maxDurF,
                    colors = SliderDefaults.colors(
                        thumbColor = accentColor,
                        activeTrackColor = accentColor.copy(alpha = 0.75f),
                        inactiveTrackColor = colors.borderSubtle
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(22.dp)
                        .testTag("inspector_active_effect_range_slider")
                )
                Text(
                    text = "${formatDurationShort(activeRangeEffect.rangeStartMs)}–${formatDurationShort(activeRangeEffect.rangeEndMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary
                )
            }
        }
    }
}

@Composable
private fun KeyframeableSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    hasKeyframeHere: Boolean,
    keyframeCount: Int,
    accentColor: Color,
    onValueChange: (Float) -> Unit,
    onToggleKeyframe: () -> Unit,
    onPrevKeyframe: () -> Unit,
    onNextKeyframe: () -> Unit,
    onResetValue: (() -> Unit)? = null,
    testTagPrefix: String
) {
    val colors = LocalGradenColors.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Left: label + value readout
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.labelSmall,
                    color = accentColor
                )
            }
            // Right: [ < ] [ ◆ + Key ] [ > ] [ ↻ ] matching Opacity bar style
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChevronLeft,
                    contentDescription = "Previous keyframe",
                    tint = colors.textSecondary,
                    modifier = Modifier
                        .size(18.dp)
                        .clickable(onClick = onPrevKeyframe)
                        .testTag("${testTagPrefix}_kf_prev")
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (hasKeyframeHere) colors.accentContainer else colors.panel)
                        .border(
                            0.7.dp,
                            if (hasKeyframeHere) accentColor else colors.border,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable(onClick = onToggleKeyframe)
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                        .testTag("${testTagPrefix}_kf_toggle"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Diamond,
                        contentDescription = "Toggle keyframe",
                        tint = if (hasKeyframeHere) accentColor else colors.textSecondary,
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = if (hasKeyframeHere) "Keyed" else if (keyframeCount > 0) "Key ($keyframeCount)" else "+ Key",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hasKeyframeHere) accentColor else colors.textPrimary
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = "Next keyframe",
                    tint = colors.textSecondary,
                    modifier = Modifier
                        .size(18.dp)
                        .clickable(onClick = onNextKeyframe)
                        .testTag("${testTagPrefix}_kf_next")
                )
                if (onResetValue != null) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = "Reset $label",
                        tint = colors.textMuted,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable(onClick = onResetValue)
                    )
                }
            }
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = colors.border
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                .testTag("${testTagPrefix}_slider")
        )
    }
}

@Composable
private fun LabeledSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    onValueChange: (Float) -> Unit,
    accentColor: Color
) {
    val colors = LocalGradenColors.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = label, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
            Text(text = valueText, style = MaterialTheme.typography.labelSmall, color = accentColor)
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = colors.border
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
        )
    }
}

private fun effectIcon(type: EffectType): ImageVector = when (type) {
    EffectType.DRIFT_BLUR -> Icons.Rounded.BlurOn
    EffectType.CINEMA_DOF -> Icons.Rounded.CenterFocusStrong
    EffectType.GLOW -> Icons.Rounded.Flare
    EffectType.VIGNETTE -> Icons.Rounded.Vignette
    EffectType.FILM_GRAIN -> Icons.Rounded.Grain
    EffectType.CHROMATIC -> Icons.Rounded.Camera
    EffectType.ZOOM_DRIFT -> Icons.Rounded.ZoomIn
    EffectType.SHARPEN -> Icons.Rounded.AutoFixHigh
    EffectType.CHROMA_KEY -> Icons.Rounded.Colorize
    EffectType.GLITCH_VHS -> Icons.Rounded.Tv
    EffectType.RADIAL_BLUR -> Icons.Rounded.BlurCircular
    EffectType.PIXELATE -> Icons.Rounded.GridOn
    EffectType.MIRROR_FLIP -> Icons.Rounded.Flip
    EffectType.POSTERIZE -> Icons.Rounded.Contrast
    EffectType.EQ_PARAMETRIC -> Icons.Rounded.Equalizer
    EffectType.NOISE_REDUCTION -> Icons.Rounded.NoiseControlOff
    EffectType.NOISE_GATE -> Icons.Rounded.NoiseControlOff
    EffectType.VOICE_ISOLATION -> Icons.Rounded.RecordVoiceOver
    EffectType.REMOVE_SILENCE -> Icons.Rounded.GraphicEq
    EffectType.COMPRESSOR -> Icons.Rounded.Compress
    EffectType.LIMITER -> Icons.Rounded.Tune
    EffectType.DE_ESS -> Icons.Rounded.Equalizer
    EffectType.AUTO_DUCK -> Icons.Rounded.SurroundSound
    EffectType.AUDIO_REVERB -> Icons.Rounded.AutoAwesome
    EffectType.AUDIO_ECHO -> Icons.Rounded.GraphicEq
    EffectType.CHORUS -> Icons.Rounded.Waves
    EffectType.FLANGER -> Icons.Rounded.Waves
    EffectType.PHASER -> Icons.Rounded.Waves
    EffectType.SATURATION -> Icons.Rounded.Flare
    EffectType.STEREO_WIDENER -> Icons.Rounded.SurroundSound
    EffectType.TRANSIENT_SHAPER -> Icons.Rounded.Compress
    EffectType.PITCH_SHIFTER -> Icons.Rounded.Tune
    EffectType.AUDIO_FADE -> Icons.Rounded.OpenWith
}

private fun effectBadgeColor(type: EffectType): Color = when (type) {
    EffectType.NOISE_REDUCTION, EffectType.VOICE_ISOLATION, EffectType.NOISE_GATE -> Color(0xFF06B6D4)
    EffectType.COMPRESSOR, EffectType.LIMITER, EffectType.TRANSIENT_SHAPER -> Color(0xFF8B5CF6)
    EffectType.AUDIO_REVERB, EffectType.AUDIO_ECHO, EffectType.CHORUS -> Color(0xFF3B82F6)
    EffectType.FLANGER, EffectType.PHASER, EffectType.STEREO_WIDENER -> Color(0xFF0EA5E9)
    EffectType.EQ_PARAMETRIC, EffectType.AUTO_DUCK, EffectType.DE_ESS -> Color(0xFF22C55E)
    EffectType.SATURATION, EffectType.PITCH_SHIFTER -> Color(0xFFF97316)
    EffectType.REMOVE_SILENCE, EffectType.AUDIO_FADE -> Color(0xFF10B981)
    EffectType.CINEMA_DOF, EffectType.DRIFT_BLUR, EffectType.RADIAL_BLUR -> Color(0xFFFF9100)
    EffectType.GLOW, EffectType.VIGNETTE -> Color(0xFFF59E0B)
    EffectType.CHROMATIC, EffectType.SHARPEN, EffectType.GLITCH_VHS -> Color(0xFFEC4899)
    EffectType.FILM_GRAIN, EffectType.ZOOM_DRIFT, EffectType.MIRROR_FLIP -> Color(0xFF6366F1)
    EffectType.CHROMA_KEY -> Color(0xFF22C55E)
    EffectType.PIXELATE, EffectType.POSTERIZE -> Color(0xFF14B8A6)
}

private fun presetsForEffect(type: EffectType): List<EffectPreset> {
    val presets = if (type.isAudioEffect) {
        DspAudioEngine.presetsForEffect(type).map { (name, vals) ->
            EffectPreset(name, vals.first, vals.second, vals.third)
        }
    } else {
        listOf(
            EffectPreset("Subtle", 0.30f, 0.40f, 0.30f),
            EffectPreset("Cinema", 0.58f, 0.55f, 0.45f),
            EffectPreset("Studio", 0.75f, 0.65f, 0.50f),
            EffectPreset("Dramatic", 0.90f, 0.78f, 0.65f)
        )
    }
    return listOf(EffectPreset("None", 0f, 0f, 0f)) + presets
}

/**
 * Live miniature of a transition, looping: the two bundled photos (outgoing → incoming)
 * shaped by the geometric approximation of the transition (`TransitionPreview.looks`),
 * mirroring the reference picker's tiles. The real shader runs at rest and in export;
 * this shows the movement so the choice can be made visually.
 */
@Composable
private fun TransitionMiniature(
    type: GLTransitionType,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val fromImg = remember { decodeTransitionPhoto(context, com.example.R.drawable.transition_preview_a) }
    val toImg = remember { decodeTransitionPhoto(context, com.example.R.drawable.transition_preview_b) }
    val loop = androidx.compose.animation.core.rememberInfiniteTransition(label = type.shaderName)
    val progress by loop.animateFloat(
        0f, 1f,
        androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.keyframes {
                durationMillis = 1900
                0f at 350
                1f at 1450
            }
        ),
        label = "progress"
    )
    androidx.compose.foundation.Canvas(modifier = modifier.aspectRatio(16f / 10f)) {
        val (fromLook, toLook) = com.example.engine.TransitionPreview.looks(type, progress)
        drawRect(color = androidx.compose.ui.graphics.Color(if (toLook.backdrop != 0) toLook.backdrop else 0xFF0B0C10.toInt()))
        val order = if (toLook.onTop || fromLook.onTop) {
            listOf(toImg to toLook, fromImg to fromLook)
        } else {
            listOf(fromImg to fromLook, toImg to toLook)
        }
        for ((img, look) in order) {
            if (img == null) continue
            withTransform({
                translate(look.tx * size.width, look.ty * size.height)
                rotate(look.rot)
                scale(look.sx, look.sy)
            }) {
                val mask = androidx.compose.ui.graphics.Path().apply {
                    if (look.circle >= 0f) {
                        val r = look.circle * size.height / 2f
                        addOval(
                            androidx.compose.ui.geometry.Rect(
                                androidx.compose.ui.geometry.Offset(size.width / 2 - r, size.height / 2 - r),
                                androidx.compose.ui.geometry.Size(r * 2, r * 2)
                            )
                        )
                    } else {
                        addRect(
                            androidx.compose.ui.geometry.Rect(
                                look.left * size.width, look.top * size.height,
                                look.right * size.width, look.bottom * size.height
                            )
                        )
                    }
                }
                clipPath(mask) {
                    drawImage(
                        image = img,
                        dstOffset = androidx.compose.ui.unit.IntOffset.Zero,
                        alpha = look.alpha.coerceIn(0f, 1f),
                        dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt())
                    )
                }
            }
        }
    }
}

private fun decodeTransitionPhoto(
    context: android.content.Context,
    resId: Int
): androidx.compose.ui.graphics.ImageBitmap? = runCatching {
    val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 }
    val bmp = android.graphics.BitmapFactory.decodeResource(context.resources, resId, opts) ?: return null
    bmp.asImageBitmap()
}.getOrNull()
