package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.engine.AudioWaveformExtractor
import com.example.engine.OnnxSpeechAndMaskEngine
import com.example.engine.formatDurationShort
import com.example.model.ActiveInspectorTab
import com.example.model.AudioInspectorSubTab
import com.example.model.CaptionStylePreset
import com.example.model.ClipMask
import com.example.model.ClipShapeSpec
import com.example.model.ClipTransition
import com.example.model.ClipTransform
import com.example.model.CutSilenceSettings
import com.example.model.EffectType
import com.example.model.MaskType
import com.example.model.MediaAsset
import com.example.model.MediaFilter
import com.example.model.MediaType
import com.example.model.PreviewQualityRatio
import com.example.model.ShapeType
import com.example.model.SocialAspectPreset
import com.example.model.TextAlignMode
import com.example.model.TimelineClip
import com.example.model.TrackCategory
import com.example.ui.components.InspectorWorkspacePanel
import com.example.ui.components.MediaBinPanel
import com.example.ui.components.MultiTrackTimeline
import com.example.ui.components.NewProjectSetupDialog
import com.example.ui.components.PreviewViewport
import com.example.ui.components.TimelineDropMetrics
import com.example.ui.components.TransportBar
import com.example.render.RenderProject
import com.example.ui.theme.LocalGradenColors
import com.example.viewmodel.EditorUiState
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    uiState: EditorUiState,
    previewBitmap: Bitmap?,
    isWideLayout: Boolean,
    onDisplayFrame: (Long) -> Unit = {},
    lanePlayer: ((String, Int) -> androidx.media3.exoplayer.ExoPlayer?)? = null,
    laneActiveByTrack: Map<String, Int> = emptyMap(),
    renderProject: RenderProject? = null,
    bypassGradeForClipId: String? = null,
    onOpenColorGrade: () -> Unit,
    onOpenMastering: () -> Unit = {},
    onOpenExport: () -> Unit,
    onImportVisualMedia: () -> Unit,
    onImportAudio: () -> Unit,
    onTogglePlay: () -> Unit,
    onExitToHome: () -> Unit,
    onStepFrames: (Int) -> Unit,
    onJumpStart: () -> Unit,
    onJumpEnd: () -> Unit,
    onSeek: (Long) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleProxy: () -> Unit,
    onToggleHdr: () -> Unit,
    onToggleSnap: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onToggleLayoutFlip: () -> Unit,
    onSetShowMediaSheet: (Boolean) -> Unit,
    onSetShowProjectsSheet: (Boolean) -> Unit,
    onSetShowNewProjectDialog: (Boolean) -> Unit,
    onSetShowInfoSheet: (Boolean) -> Unit,
    onOpenTextDialog: (Boolean, String?) -> Unit,
    onCloseTextDialog: () -> Unit,
    onSelectClip: (String?, Boolean) -> Unit,
    onToggleMultiSelectMode: () -> Unit,
    onToggleClipMultiSelect: (String) -> Unit,
    onHitTestTap: (Float, Float, Float, Float) -> Unit,
    onLongPressClip: (String) -> Unit,
    onDismissContextMenu: () -> Unit,
    onDragSnapPreview: (String, Long) -> Unit,
    onClearDragSnapPreview: () -> Unit,
    onMoveClipWithTrack: (String, Long, Int) -> Unit,
    onTrimClip: (String, Long, Long) -> Unit,
    onMoveClipTrack: (String, Int) -> Unit,
    onZoomChange: (Float) -> Unit,
    onApplyGroupTransformDelta: (Float, Float, Float, Float) -> Unit,
    onOpenInspectorTab: (ActiveInspectorTab) -> Unit,
    onCloseInspectorTab: () -> Unit,
    onToggleAutoKeyframe: () -> Unit,
    onSelectAudioSubTab: (AudioInspectorSubTab) -> Unit,
    onToggleEffectsGridMode: () -> Unit,
    onHearClip: (String) -> Unit,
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
    onToggleChromaPicker: () -> Unit = {},
    onChromaColorPicked: (Long) -> Unit = {},
    onSelectMask: (String?) -> Unit = {},
    onAddMask: (MaskType) -> Unit = {},
    onUpdateMask: (String, ClipMask) -> Unit = { _, _ -> },
    onRemoveMask: (String) -> Unit = {},
    onToggleMaskKeyframe: (String) -> Unit = {},
    onPrevMaskKeyframe: (String) -> Unit = {},
    onNextMaskKeyframe: (String) -> Unit = {},
    onMotionTrackMask: (String) -> Unit = {},
    onAddShape: (ShapeType) -> Unit = {},
    onUpdateShape: (ClipShapeSpec) -> Unit = {},
    onToggleShapeKeyframe: () -> Unit = {},
    onPrevShapeKeyframe: () -> Unit = {},
    onNextShapeKeyframe: () -> Unit = {},
    onImportSrtClick: () -> Unit = {},
    onRunAutoCaptionsClick: () -> Unit = {},
    onOpenTranscribeDialog: (String?) -> Unit = {},
    onDismissTranscribeDialog: () -> Unit = {},
    onConfirmTranscribeClips: (Set<String>, String) -> Unit = { _, _ -> },
    onDownloadTranscriptionModel: (String) -> Unit = {},
    onOpenAiTools: (String) -> Unit = {},
    onDismissAiTools: () -> Unit = {},
    onOpenCutSilence: (String) -> Unit = {},
    onDismissCutSilence: () -> Unit = {},
    onUpdateCutSilenceSettings: (CutSilenceSettings) -> Unit = {},
    onApplyCutSilence: () -> Unit = {},
    onApplyAiBackgroundBlur: (String) -> Unit = {},
    onPlaceholderAiTool: (String) -> Unit = {},
    onCopyEffectsClick: (String) -> Unit = {},
    onPasteEffectsClick: (String) -> Unit = {},
    onDeleteMediaAssets: (Set<String>) -> Unit = {},
    onCreateMediaFolder: (String) -> Unit = {},
    onDeleteMediaFolder: (String) -> Unit = {},
    onMoveMediaAssetsToFolder: (Set<String>, String?) -> Unit = { _, _ -> },
    onUploadCustomFontClick: () -> Unit = {},
    onUpdateTextStyle: (
        CaptionStylePreset?, Float?, TextAlignMode?, Boolean?, Boolean?,
        Long?, Long?, Long?, String?, String?
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _ -> },
    onUpdateTransform: (ClipTransform) -> Unit,
    onUpdateVolume: (Float) -> Unit,
    onUpdatePan: (Float) -> Unit = {},
    onUpdateFade: (Long, Long) -> Unit,
    onUpdateEq: (Float, Float, Float) -> Unit,
    onUpdatePitch: (Float) -> Unit,
    onSetTransition: (ClipTransition?, Boolean) -> Unit,
    onToggleKeyframeAtPlayhead: () -> Unit,
    onOpenEasePanel: (String) -> Unit = {},
    onSetKeyframeEase: (String, com.example.model.KeyframeEase, List<com.example.model.KeyCurvePoint>?) -> Unit = { _, _, _ -> },
    onCloseEasePanel: () -> Unit = {},
    onPrevKeyframe: () -> Unit,
    onNextKeyframe: () -> Unit,
    onResetTransform: () -> Unit,
    onToggleTrackLock: (String) -> Unit,
    onToggleTrackVisible: (String) -> Unit,
    onToggleTrackMute: (String) -> Unit,
    onAddTrackOfCategory: (TrackCategory) -> Unit,
    onRenameTrack: (String, String) -> Unit = { _, _ -> },
    onMoveTrackLayerUp: (String) -> Unit = {},
    onMoveTrackLayerDown: (String) -> Unit = {},
    onOpenCaptionChooser: () -> Unit = {},
    onDismissCaptionChooser: () -> Unit = {},
    onMatchAudioClipClick: (String) -> Unit = {},
    onConfirmMatchAudio: (String, String) -> Unit = { _, _ -> },
    onDismissMatchAudio: () -> Unit = {},
    onSplitClip: () -> Unit,
    onRippleDeleteClip: () -> Unit,
    onCycleSpeed: () -> Unit,
    onToggleClipMute: () -> Unit,
    onUnlinkClip: (String) -> Unit,
    onDuplicateClip: () -> Unit,
    onDeleteClip: () -> Unit,
    onFilterChange: (MediaFilter) -> Unit,
    onAddAssetToTimeline: (MediaAsset) -> Unit,
    onDropAssetOnTimeline: (MediaAsset, Int, Long) -> Unit,
    onAddOrUpdateTextOverlay: (String, Long) -> Unit,
    onSaveProject: () -> Unit,
    onCreateProject: (String, SocialAspectPreset, Int) -> Unit,
    onOpenProject: (String) -> Unit,
    onDeleteProject: (String) -> Unit,
    onOpenSettings: () -> Unit = {},
    onUpdateProxyRatio: (PreviewQualityRatio) -> Unit = {},
    onUpdatePreviewRatio: (PreviewQualityRatio) -> Unit = {},
    onClearToast: () -> Unit
) {
    val latestIsPlaying by androidx.compose.runtime.rememberUpdatedState(uiState.isPlaying)
    LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos { frameNanos -> if (latestIsPlaying) onDisplayFrame(frameNanos) }
        }
    }

    val colors = LocalGradenColors.current
    val snackbarHostState = remember { SnackbarHostState() }

    // Screen-wide Drag-and-Drop state for Media Bin -> Timeline Tracks
    var rootOffsetInWindow by remember { mutableStateOf(Offset.Zero) }
    var draggingAsset by remember { mutableStateOf<MediaAsset?>(null) }
    var dragRootOffset by remember { mutableStateOf(Offset.Zero) }
    var dropMetrics by remember { mutableStateOf(TimelineDropMetrics()) }

    val currentHoverDrop = remember(draggingAsset, dragRootOffset, dropMetrics, uiState.project.tracks.size) {
        draggingAsset?.let { dropMetrics.hitTestDropSlot(dragRootOffset, uiState.project.tracks.size) }
    }

    LaunchedEffect(uiState.statusToast) {
        val msg = uiState.statusToast
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            onClearToast()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { rootOffsetInWindow = it.positionInRoot() }
    ) {
        Scaffold(
            containerColor = colors.canvas,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { innerPadding ->
            var portraitSplitFraction by rememberSaveable { mutableFloatStateOf(0.39f) }
            var landscapeSplitFraction by rememberSaveable { mutableFloatStateOf(0.48f) }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.canvas)
                    .padding(innerPadding)
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .windowInsetsPadding(WindowInsets.navigationBars)
            ) {
                EditorTopBar(
                    projectName = uiState.project.name,
                    aspectLabel = uiState.project.aspectLabel,
                    fps = uiState.project.fps,
                    hasUnsavedChanges = uiState.hasUnsavedChanges,
                    isSnapEnabled = uiState.isSnapEnabled,
                    isMediaOpen = uiState.showMediaSheet,
                    isLayoutFlipped = uiState.isLayoutFlipped,
                    onExitClick = onExitToHome,
                    onProjectsClick = { onSetShowProjectsSheet(true) },
                    onSnapClick = onToggleSnap,
                    onMediaClick = { onSetShowMediaSheet(!uiState.showMediaSheet) },
                    onInfoClick = { onSetShowInfoSheet(true) },
                    onSaveClick = onSaveProject,
                    onExportClick = onOpenExport,
                    onLayoutFlipClick = onToggleLayoutFlip
                )

                if (uiState.isFullscreenPreview) {
                    PreviewViewport(
                        bitmap = previewBitmap,
                        projectWidth = uiState.project.width,
                        projectHeight = uiState.project.height,
                        playheadMs = uiState.playheadMs,
                        selectedClips = uiState.selectedClips,
                        hasAnyClips = uiState.project.clips.isNotEmpty(),
                        isFullscreen = true,
                        onToggleFullscreen = onToggleFullscreen,
                        onHitTestTap = onHitTestTap,
                        onApplyGroupTransformDelta = onApplyGroupTransformDelta,
                        onImportMediaClick = onImportVisualMedia,
                        modifier = Modifier.weight(1f),
                        activeInspectorTab = uiState.activeInspectorTab,
                        selectedMaskId = uiState.selectedMaskId,
                        onUpdateClipMask = onUpdateMask,
                        isPickingChromaColor = uiState.isPickingChromaColor,
                        onChromaColorPicked = onChromaColorPicked,
                        isPlaying = uiState.isPlaying,
                        timelineClips = uiState.project.clips,
                        videoTrackOrder = uiState.project.tracks.filter { !it.isAudio && it.isVisible }.map { it.id },
                        timelineTracks = uiState.project.tracks,
                        lanePlayer = lanePlayer,
                        laneActiveByTrack = laneActiveByTrack,
                        renderProject = renderProject,
                        bypassGradeForClipId = bypassGradeForClipId
                    )
                } else {
                    val activeVideoTracks = uiState.project.tracks.count { !it.isAudio && it.isVisible }
                    val totalVideoTracks = uiState.project.tracks.count { !it.isAudio }

                    BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        val isLandscapeSplit = (maxWidth > maxHeight && maxWidth >= 560.dp) || isWideLayout && maxWidth > maxHeight

                        val timelinePane: @Composable (Modifier) -> Unit = { mod ->
                            val inspectorClip = uiState.selectedClip
                            if (uiState.activeInspectorTab != ActiveInspectorTab.NONE && inspectorClip != null) {
                                InspectorWorkspacePanel(
                                    clip = inspectorClip,
                                    playheadMs = uiState.playheadMs,
                                    isPlaying = uiState.isPlaying,
                                    activeTab = uiState.activeInspectorTab,
                                    audioSubTab = uiState.audioInspectorSubTab,
                                    isGridMode = uiState.isEffectsGridMode,
                                    selectedEffectId = uiState.selectedEffectId,
                                    selectedMaskId = uiState.selectedMaskId,
                                    uploadedFonts = uiState.appSettings.uploadedFonts,
                                    isProcessingAiTask = uiState.isProcessingAiTask,
                                    autoKeyframeEnabled = uiState.autoKeyframeEnabled,
                                    isSoloAudition = uiState.soloAuditionClipId == inspectorClip.id,
                                    onClose = onCloseInspectorTab,
                                    onTogglePlay = onTogglePlay,
                                    onSeek = onSeek,
                                    onToggleAutoKeyframe = onToggleAutoKeyframe,
                                    onSelectTab = onOpenInspectorTab,
                                    onSelectAudioSubTab = onSelectAudioSubTab,
                                    onToggleGridMode = onToggleEffectsGridMode,
                                    onHearClip = { onHearClip(inspectorClip.id) },
                                    onSetSoloAudition = onSetSoloAudition,
                                    onToggleEffectSwitch = onToggleEffectSwitch,
                                    onOpenEffectDetail = onOpenEffectDetail,
                                    onBackFromEffectDetail = onBackFromEffectDetail,
                                    onResetEffect = onResetEffect,
                                    onRemoveEffect = onRemoveEffect,
                                    onUpdateEffectIntensity = onUpdateEffectIntensity,
                                    onUpdateEffectParams = onUpdateEffectParams,
                                    onUpdateEffectRange = onUpdateEffectRange,
                                    onToggleEffectKeyframe = onToggleEffectKeyframe,
                                    onPrevEffectKeyframe = onPrevEffectKeyframe,
                                    onNextEffectKeyframe = onNextEffectKeyframe,
                                    onUpdateChromaKeyColor = onUpdateChromaKeyColor,
                                    isPickingChromaColor = uiState.isPickingChromaColor,
                                    onToggleChromaPicker = onToggleChromaPicker,
                                    onSelectMask = onSelectMask,
                                    onAddMask = onAddMask,
                                    onUpdateMask = { mask -> onUpdateMask(inspectorClip.id, mask) },
                                    onRemoveMask = onRemoveMask,
                                    onToggleMaskKeyframe = onToggleMaskKeyframe,
                                    onPrevMaskKeyframe = onPrevMaskKeyframe,
                                    onNextMaskKeyframe = onNextMaskKeyframe,
                                    onMotionTrackMask = onMotionTrackMask,
                                    onUpdateShape = onUpdateShape,
                                    onToggleShapeKeyframe = onToggleShapeKeyframe,
                                    onPrevShapeKeyframe = onPrevShapeKeyframe,
                                    onNextShapeKeyframe = onNextShapeKeyframe,
                                    onEditTextCopy = { onOpenTextDialog(inspectorClip.type == com.example.model.MediaType.CAPTION, inspectorClip.id) },
                                    onImportSrtClick = onImportSrtClick,
                                    onAutoCaptionClick = { onOpenTranscribeDialog(null) },
                                    onUploadCustomFontClick = onUploadCustomFontClick,
                                    onUpdateTextStyle = onUpdateTextStyle,
                                    onUpdateTransform = onUpdateTransform,
                                    onResetTransform = onResetTransform,
                                    onToggleKeyframeAtPlayhead = onToggleKeyframeAtPlayhead,
                                    onPrevKeyframe = onPrevKeyframe,
                                    onNextKeyframe = onNextKeyframe,
                                    onUpdateVolume = onUpdateVolume,
                                    onUpdatePan = onUpdatePan,
                                    onToggleClipMute = onToggleClipMute,
                                    onUpdateFade = onUpdateFade,
                                    onUpdateEq = onUpdateEq,
                                    onUpdatePitch = onUpdatePitch,
                                    onCycleSpeed = onCycleSpeed,
                                    onSetTransition = onSetTransition,
                                    modifier = mod
                                )
                            } else {
                                MultiTrackTimeline(
                                    tracks = uiState.project.tracks,
                                    clips = uiState.project.clips,
                                    playheadMs = uiState.playheadMs,
                                    totalDurationMs = uiState.project.totalDurationMs,
                                    fps = uiState.project.fps,
                                    selectedClipIds = uiState.selectedClipIds,
                                    isMultiSelectMode = uiState.isMultiSelectMode,
                                    contextMenuClipId = uiState.contextMenuClipId,
                                    activeInspectorTab = uiState.activeInspectorTab,
                                    zoomPxPerSec = uiState.timelineZoomPxPerSec,
                                    snapGuideMs = uiState.snapGuideMs,
                                    compactMode = false,
                                    externalDragAsset = draggingAsset,
                                    externalDropSlotIndex = currentHoverDrop?.first,
                                    onDropMetricsChanged = { dropMetrics = it },
                                    onSeek = { ms -> onSeek(ms) },
                                    onSelectClip = onSelectClip,
                                    onToggleMultiSelectMode = onToggleMultiSelectMode,
                                    onToggleClipMultiSelect = onToggleClipMultiSelect,
                                    onLongPressClip = onLongPressClip,
                                    onDismissContextMenu = onDismissContextMenu,
                                    onDragSnapPreview = onDragSnapPreview,
                                    onClearDragSnapPreview = onClearDragSnapPreview,
                                    onMoveClipWithTrack = onMoveClipWithTrack,
                                    onTrimClip = onTrimClip,
                                    onMoveClipTrack = onMoveClipTrack,
                                    onZoomChange = onZoomChange,
                                    onToggleTrackLock = onToggleTrackLock,
                                    onToggleTrackVisible = onToggleTrackVisible,
                                    onToggleTrackMute = onToggleTrackMute,
                                    onAddTrackOfCategory = onAddTrackOfCategory,
                                    onRenameTrack = onRenameTrack,
                                    onMoveTrackLayerUp = onMoveTrackLayerUp,
                                    onMoveTrackLayerDown = onMoveTrackLayerDown,
                                    onAddMediaClick = { onSetShowMediaSheet(!uiState.showMediaSheet) },
                                    onAddTextClick = { onOpenTextDialog(false, null) },
                                    onAddCaptionClick = onOpenCaptionChooser,
                                    onAddShapeClick = onAddShape,
                                    onImportAudioClick = onImportAudio,
                                    onEditTextClick = { clip -> onOpenTextDialog(clip.type == com.example.model.MediaType.CAPTION, clip.id) },
                                    onSplitClick = onSplitClip,
                                    onRippleDeleteClick = onRippleDeleteClip,
                                    onOpenColorClick = onOpenColorGrade,
                                    onOpenMasteringClick = onOpenMastering,
                                    onOpenExportClick = onOpenExport,
                                    onOpenInspectorTab = onOpenInspectorTab,
                                    onToggleKeyframeAtPlayhead = onToggleKeyframeAtPlayhead,
                                    onOpenEasePanel = onOpenEasePanel,
                                    easePanelClipId = uiState.easePanelClipId,
                                    onSetKeyframeEase = onSetKeyframeEase,
                                    onCloseEasePanel = onCloseEasePanel,
                                    onResetTransform = onResetTransform,
                                    onCycleSpeedClick = onCycleSpeed,
                                    onToggleClipMuteClick = onToggleClipMute,
                                    onUnlinkClick = onUnlinkClip,
                                    onMatchAudioClipClick = onMatchAudioClipClick,
                                    hasCopiedEffects = uiState.copiedEffects != null,
                                    copiedEffectsIsAudio = uiState.copiedEffects?.isAudioSource,
                                    onCopyEffectsClick = onCopyEffectsClick,
                                    onPasteEffectsClick = onPasteEffectsClick,
                                    onTranscribeClipClick = { clipId -> onOpenTranscribeDialog(clipId) },
                                    onOpenAiToolsClick = onOpenAiTools,
                                    onDuplicateClick = onDuplicateClip,
                                    onDeleteClick = onDeleteClip,
                                    modifier = mod
                                )
                            }
                        }

                        val mediaBinDock: @Composable (Modifier) -> Unit = { mod ->
                            MediaBinPanel(
                                assets = uiState.project.assets,
                                folders = uiState.project.mediaFolders,
                                filter = uiState.mediaFilter,
                                onFilterChange = onFilterChange,
                                onImportVisualMedia = onImportVisualMedia,
                                onImportAudio = onImportAudio,
                                onAddTextClick = { onOpenTextDialog(false, null) },
                                onAssetClick = onAddAssetToTimeline,
                                onAssetDragStart = { asset, rootPos ->
                                    draggingAsset = asset
                                    dragRootOffset = rootPos
                                },
                                onAssetDragMove = { rootPos ->
                                    dragRootOffset = rootPos
                                },
                                onAssetDragEnd = {
                                    val asset = draggingAsset
                                    val drop = currentHoverDrop
                                    draggingAsset = null
                                    if (asset != null && drop != null) {
                                        onDropAssetOnTimeline(asset, drop.first, drop.second)
                                    }
                                },
                                onDeleteAssets = onDeleteMediaAssets,
                                onCreateFolder = onCreateMediaFolder,
                                onDeleteFolder = onDeleteMediaFolder,
                                onMoveAssetsToFolder = onMoveMediaAssetsToFolder,
                                onClosePanel = { onSetShowMediaSheet(false) },
                                isImportingMedia = uiState.isImportingMedia,
                                importProgressMessage = uiState.importProgressMessage,
                                modifier = mod
                            )
                        }

                        val previewWithTransport: @Composable (Modifier) -> Unit = { mod ->
                            Column(modifier = mod) {
                                if (uiState.showMediaSheet) {
                                    // Clicking Folder replaces Preview Viewport and fills the full viewport space cleanly
                                    mediaBinDock(Modifier.weight(1f).fillMaxWidth())
                                } else {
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
                                        onImportMediaClick = onImportVisualMedia,
                                        modifier = Modifier.weight(1f).fillMaxWidth(),
                                        activeInspectorTab = uiState.activeInspectorTab,
                                        selectedMaskId = uiState.selectedMaskId,
                                        onUpdateClipMask = onUpdateMask,
                                        isPickingChromaColor = uiState.isPickingChromaColor,
                                        onChromaColorPicked = onChromaColorPicked,
                                        isPlaying = uiState.isPlaying,
                                        timelineClips = uiState.project.clips,
                                        videoTrackOrder = uiState.project.tracks.filter { !it.isAudio && it.isVisible }.map { it.id },
                        timelineTracks = uiState.project.tracks,
                        lanePlayer = lanePlayer,
                        laneActiveByTrack = laneActiveByTrack,
                        renderProject = renderProject,
                        bypassGradeForClipId = bypassGradeForClipId
                                    )
                                }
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
                                    onSelectPreviewRatio = onUpdatePreviewRatio,
                                    onSelectProxyRatio = onUpdateProxyRatio,
                                    onOpenSettings = onOpenSettings
                                )
                            }
                        }

                        val density = LocalDensity.current
                        val handleThicknessDp = 14.dp
                        val handlePx = with(density) { handleThicknessDp.toPx() }
                        var isResizingSplit by remember { mutableStateOf(false) }

                        if (isLandscapeSplit) {
                            val usableWidthPx = (constraints.maxWidth.toFloat() - handlePx).coerceAtLeast(120f)
                            // Landscape Split: Resizable & supports Layout Flip (Left Timeline <-> Right Preview)
                            Row(modifier = Modifier.fillMaxSize()) {
                                if (uiState.isLayoutFlipped) {
                                    previewWithTransport(Modifier.weight(landscapeSplitFraction).fillMaxHeight())
                                } else {
                                    timelinePane(Modifier.weight(landscapeSplitFraction).fillMaxHeight())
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
                                                        (landscapeSplitFraction + dragAmount / usableWidthPx)
                                                            .coerceIn(0.22f, 0.78f)
                                                }
                                            )
                                        }
                                        .testTag("workspace_resize_handle"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(1.dp)
                                            .fillMaxHeight()
                                            .background(colors.borderSubtle)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .width(3.5.dp)
                                            .height(40.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(if (isResizingSplit) colors.accent else colors.border)
                                    )
                                }

                                if (uiState.isLayoutFlipped) {
                                    timelinePane(Modifier.weight(1f - landscapeSplitFraction).fillMaxHeight())
                                } else {
                                    previewWithTransport(Modifier.weight(1f - landscapeSplitFraction).fillMaxHeight())
                                }
                            }
                        } else {
                            val usableHeightPx = (constraints.maxHeight.toFloat() - handlePx).coerceAtLeast(120f)
                            // Portrait Split: Resizable & supports Layout Flip (Preview Top <-> Timeline Top)
                            Column(modifier = Modifier.fillMaxSize()) {
                                if (uiState.isLayoutFlipped) {
                                    timelinePane(Modifier.weight(portraitSplitFraction).fillMaxWidth())
                                } else {
                                    previewWithTransport(Modifier.weight(portraitSplitFraction).fillMaxWidth())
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
                                                        (portraitSplitFraction + dragAmount / usableHeightPx)
                                                            .coerceIn(0.22f, 0.78f)
                                                }
                                            )
                                        }
                                        .testTag("workspace_resize_handle"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(1.dp)
                                            .background(colors.borderSubtle)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .width(42.dp)
                                            .height(3.5.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(if (isResizingSplit) colors.accent else colors.border)
                                    )
                                }

                                if (uiState.isLayoutFlipped) {
                                    previewWithTransport(Modifier.weight(1f - portraitSplitFraction).fillMaxWidth())
                                } else {
                                    timelinePane(Modifier.weight(1f - portraitSplitFraction).fillMaxWidth())
                                }
                            }
                        }
                    }
                }
            }
        }

        // Floating Drag Ghost Chip during Media Bin -> Timeline Drag-and-Drop
        val activeDragAsset = draggingAsset
        if (activeDragAsset != null) {
            val localGhostOffset = dragRootOffset - rootOffsetInWindow
            Row(
                modifier = Modifier
                    .zIndex(50f)
                    .offset {
                        IntOffset(
                            (localGhostOffset.x - 44f).roundToInt(),
                            (localGhostOffset.y - 30f).roundToInt()
                        )
                    }
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (currentHoverDrop != null) colors.accent else colors.panel)
                    .border(1.4.dp, Color.White, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = activeDragAsset.name,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (currentHoverDrop != null) MaterialTheme.colorScheme.onPrimary else colors.textPrimary,
                    maxLines = 1
                )
                if (currentHoverDrop != null) {
                    Text(
                        text = "• Drop",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        }

        // Proxy progress: non-blocking banner while a background proxy job runs. Compose it
        // below the import/AI loader so the two never stack on top of each other. Shown only
        // when no import/AI loader is up, to avoid competing banners.
        val proxyJob = uiState.proxyJob
        val showImportLoader = (uiState.isImportingMedia && !uiState.showMediaSheet) || uiState.isProcessingAiTask
        if (proxyJob != null && !showImportLoader) {
            val assetName = uiState.project.assets.firstOrNull { it.id == proxyJob.assetId }?.name
            val kindLabel = when (proxyJob.kind) {
                com.example.render.proxy.ProxyStore.Kind.SCRUB -> "Scrub proxy"
                com.example.render.proxy.ProxyStore.Kind.PLAY -> "Playback proxy"
                com.example.render.proxy.ProxyStore.Kind.SEEKABLE -> "Seekable copy"
            }
            val retryAttempt = uiState.proxyRetries[proxyJob.assetId to proxyJob.kind]
            val label = buildString {
                append("Optimizing media")
                if (assetName != null) append(" · $assetName")
                append(" · $kindLabel")
                if (retryAttempt != null) append(" · retrying (try ${retryAttempt + 1})")
            }
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 56.dp, start = 16.dp, end = 16.dp)
                    .zIndex(39f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.panel.copy(alpha = 0.92f))
                    .border(0.9.dp, colors.border, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp)
                    .testTag("proxy_job_banner"),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Movie,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (proxyJob.percent > 0) "$label (${proxyJob.percent}%)" else label,
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                LinearProgressIndicator(
                    progress = { (proxyJob.percent / 100f).coerceIn(0f, 1f) },
                    color = colors.textSecondary,
                    trackColor = colors.cardHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                )
            }
        }

        // Top Floating Progress Loader for Media Import & AI Transcription
        if ((uiState.isImportingMedia && !uiState.showMediaSheet) || uiState.isProcessingAiTask) {
            val isAi = uiState.isProcessingAiTask
            val loaderMessage = when {
                isAi -> uiState.aiTaskMessage ?: "Processing on-device AI..."
                else -> uiState.importProgressMessage ?: "Importing media..."
            }
            val pct = if (isAi) uiState.aiTaskProgress else null
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 56.dp, start = 16.dp, end = 16.dp)
                    .zIndex(40f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.panel.copy(alpha = 0.96f))
                    .border(0.9.dp, colors.accent.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp)
                    .testTag(if (isAi) "ai_task_loader_banner" else "media_import_loader_banner"),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (isAi) Icons.Rounded.AutoAwesome else Icons.Rounded.FileUpload,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (pct != null) "$loaderMessage ($pct%)" else loaderMessage,
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (pct != null) {
                    LinearProgressIndicator(
                        progress = { (pct / 100f).coerceIn(0f, 1f) },
                        color = colors.accent,
                        trackColor = colors.cardHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                    )
                } else {
                    LinearProgressIndicator(
                        color = colors.accent,
                        trackColor = colors.cardHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                    )
                }
            }
        }
    }

    // Projects Hub Sheet
    if (uiState.showProjectsSheet) {
        ProjectsSheet(
            currentProjectId = uiState.project.id,
            projects = uiState.savedProjects,
            onDismiss = { onSetShowProjectsSheet(false) },
            onRequestNewProject = {
                onSetShowProjectsSheet(false)
                onSetShowNewProjectDialog(true)
            },
            onOpenProject = onOpenProject,
            onDeleteProject = onDeleteProject
        )
    }

    // New Project Setup Dialog with Social Media Ratios & Frame Rates
    if (uiState.showNewProjectDialog) {
        NewProjectSetupDialog(
            defaultIndex = uiState.savedProjects.size + 1,
            onDismiss = { onSetShowNewProjectDialog(false) },
            onCreate = onCreateProject
        )
    }

    // Project Info Sheet
    if (uiState.showInfoSheet) {
        AlertDialog(
            onDismissRequest = { onSetShowInfoSheet(false) },
            containerColor = colors.panel,
            title = { Text(uiState.project.name, color = colors.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    InfoLine("Canvas Aspect", "${uiState.project.aspectLabel} (${uiState.project.width} × ${uiState.project.height})")
                    InfoLine("Frame Rate", "${uiState.project.fps} fps")
                    InfoLine("Total Duration", formatDurationShort(uiState.project.totalDurationMs))
                    InfoLine("Tracks / Clips", "${uiState.project.tracks.size} tracks · ${uiState.project.clips.size} clips")
                    InfoLine("Proxy Editing", if (uiState.project.proxyEnabled) "Enabled (Fast)" else "Native")
                    InfoLine("HW Encoder", "${if (uiState.hwEncoderSupported) "HW" else "SW"} · ${uiState.hwEncoderName}")
                }
            },
            confirmButton = {
                TextButton(onClick = { onSetShowInfoSheet(false) }) {
                    Text("Close", color = colors.accent)
                }
            }
        )
    }

    // Add / Edit Text or Caption Overlay Dialog
    if (uiState.showTextDialog) {
        val editingClip: TimelineClip? = uiState.project.clips.firstOrNull { it.id == uiState.editingTextClipId }
        AddTextOverlayDialog(
            initialText = editingClip?.textContent ?: "",
            initialColor = editingClip?.textColorHex ?: 0xFFFFFFFF,
            isCaption = uiState.textDialogAsCaption,
            isEditing = editingClip != null,
            onDismiss = onCloseTextDialog,
            onConfirm = onAddOrUpdateTextOverlay
        )
    }

    // Caption Workflow Chooser Dialog (Import .SRT, Auto-Generate AI, or Manual Caption)
    if (uiState.showCaptionChooserDialog) {
        AlertDialog(
            onDismissRequest = onDismissCaptionChooser,
            containerColor = colors.panel,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.ClosedCaption, contentDescription = null, tint = colors.accent)
                    Text("Add Captions", color = colors.textPrimary)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Choose how to add subtitles. Captions will appear on a caption track and open Style & Fonts right away.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                    CaptionChooserRow(
                        icon = Icons.Rounded.AutoAwesome,
                        title = "Auto-Generate Captions (AI)",
                        subtitle = "Choose clips & transcribe speech with Whisper AI",
                        tint = colors.audioGreen,
                        testTag = "caption_chooser_auto"
                    ) {
                        onDismissCaptionChooser()
                        onOpenTranscribeDialog(null)
                    }
                    CaptionChooserRow(
                        icon = Icons.Rounded.FileUpload,
                        title = "Import .SRT File",
                        subtitle = "Load timed subtitle blocks from disk",
                        tint = colors.clipBlue,
                        testTag = "caption_chooser_srt"
                    ) {
                        onDismissCaptionChooser()
                        onImportSrtClick()
                    }
                    CaptionChooserRow(
                        icon = Icons.Rounded.Edit,
                        title = "Type Manual Caption",
                        subtitle = "Create a styled subtitle block at the playhead",
                        tint = colors.accent,
                        testTag = "caption_chooser_manual"
                    ) {
                        onDismissCaptionChooser()
                        onOpenTextDialog(true, null)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissCaptionChooser) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }

    // Audio Match ("Match to...") Reference Clip Picker Dialog
    val matchSourceId = uiState.audioMatchSourceClipId
    if (matchSourceId != null) {
        val sourceClip = uiState.project.clips.firstOrNull { it.id == matchSourceId }
        val candidates = remember(uiState.project.clips, matchSourceId) {
            uiState.project.clips.filter {
                it.id != matchSourceId && (it.type == MediaType.VIDEO || it.type == MediaType.AUDIO)
            }
        }
        AlertDialog(
            onDismissRequest = onDismissMatchAudio,
            containerColor = colors.panel,
            title = {
                Column {
                    Text("Match Audio Waveform", color = colors.textPrimary)
                    if (sourceClip != null) {
                        Text(
                            text = "Align \"${sourceClip.name}\" to reference clip:",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            },
            text = {
                if (candidates.isEmpty()) {
                    Text(
                        text = "Add another video or audio clip on the timeline to align against.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.height(220.dp)
                    ) {
                        items(candidates, key = { it.id }) { ref ->
                            val trackLabel = uiState.project.tracks.firstOrNull { it.id == ref.trackId }?.label ?: ""
                            val isVideo = ref.type == MediaType.VIDEO
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.card)
                                    .border(0.7.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                                    .clickable { onConfirmMatchAudio(matchSourceId, ref.id) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                                    .testTag("match_audio_candidate_${ref.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (isVideo) Icons.Rounded.VideoFile else Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = if (isVideo) colors.clipBlue else colors.audioGreen,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = ref.name,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "$trackLabel · Start ${formatDurationShort(ref.startTimeMs)} · ${formatDurationShort(ref.durationMs)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.textSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissMatchAudio) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }

    // Whisper AI Model & Clip Selection Dialog for Auto-Captions
    if (uiState.showTranscribeDialog) {
        val avClips = remember(uiState.project.clips) {
            uiState.project.clips.filter {
                (it.type == MediaType.AUDIO || it.type == MediaType.VIDEO) && it.uriString.isNotBlank()
            }
        }
        var chosenModelId by remember(uiState.appSettings.selectedTranscriptionModelId) {
            mutableStateOf(uiState.appSettings.selectedTranscriptionModelId)
        }
        var chosenClipIds by remember(
            uiState.showTranscribeDialog,
            uiState.transcribeTargetClipId,
            uiState.selectedClipId,
            avClips
        ) {
            val targetId = uiState.transcribeTargetClipId ?: uiState.selectedClipId
            val preselected = targetId?.takeIf { id -> avClips.any { it.id == id } }
            mutableStateOf(
                if (preselected != null) setOf(preselected) else avClips.map { it.id }.toSet()
            )
        }
        val selectedModelDownloaded = chosenModelId in uiState.onnxStatus.downloadedModelIds
        val isDownloading = uiState.onnxDownloadProgress != null

        AlertDialog(
            onDismissRequest = onDismissTranscribeDialog,
            containerColor = colors.panel,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = colors.accent)
                    Text("Transcribe Speech", color = colors.textPrimary)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "1. Select Speech Model",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textPrimary
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OnnxSpeechAndMaskEngine.WHISPER_MODELS.forEach { spec ->
                            val isSelected = spec.id == chosenModelId
                            val isReady = spec.id in uiState.onnxStatus.downloadedModelIds
                            val sizeMb = uiState.onnxStatus.modelSizesMb[spec.id] ?: spec.approxSizeMb.toFloat()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSelected) colors.accentContainer else colors.card)
                                    .border(
                                        0.8.dp,
                                        if (isSelected) colors.accent else colors.borderSubtle,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable { chosenModelId = spec.id }
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                                    .testTag("transcribe_model_${spec.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = spec.displayName,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isSelected) colors.accent else colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${spec.subtitle} · ${String.format("%.0f", sizeMb)} MB",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (isReady) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = "Downloaded",
                                        tint = colors.audioGreen,
                                        modifier = Modifier.size(18.dp)
                                    )
                                } else {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(colors.accent.copy(alpha = 0.16f))
                                            .border(0.7.dp, colors.accent, RoundedCornerShape(8.dp))
                                            .clickable(enabled = !isDownloading) {
                                                chosenModelId = spec.id
                                                onDownloadTranscriptionModel(spec.id)
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                            .testTag("download_transcribe_model_${spec.id}"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Download,
                                            contentDescription = "Download model",
                                            tint = colors.accent,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "Get",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.accent
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (isDownloading) {
                        val dlPct = uiState.onnxDownloadProgress ?: 0
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "${uiState.onnxDownloadMessage ?: "Downloading model..."} ($dlPct%)",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.accent
                            )
                            LinearProgressIndicator(
                                progress = { (dlPct / 100f).coerceIn(0f, 1f) },
                                color = colors.accent,
                                trackColor = colors.cardHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                            )
                        }
                    }

                    Text(
                        text = "2. Select Timeline Clips (${chosenClipIds.size}/${avClips.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textPrimary
                    )
                    if (avClips.isEmpty()) {
                        Text(
                            text = "Add at least one video or audio clip to the timeline first.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.height(145.dp)
                        ) {
                            items(avClips, key = { it.id }) { clip ->
                                val checked = clip.id in chosenClipIds
                                val trackLabel = uiState.project.tracks.firstOrNull { it.id == clip.trackId }?.label ?: ""
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (checked) colors.accentContainer.copy(alpha = 0.45f) else colors.card)
                                        .clickable {
                                            chosenClipIds = if (checked) {
                                                chosenClipIds - clip.id
                                            } else {
                                                chosenClipIds + clip.id
                                            }
                                        }
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                        .testTag("transcribe_clip_${clip.id}"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = { isChecked ->
                                            chosenClipIds = if (isChecked) {
                                                chosenClipIds + clip.id
                                            } else {
                                                chosenClipIds - clip.id
                                            }
                                        },
                                        colors = CheckboxDefaults.colors(
                                            checkedColor = colors.accent,
                                            uncheckedColor = colors.textSecondary
                                        )
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = clip.name,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colors.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "$trackLabel · ${formatDurationShort(clip.durationMs)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.textSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (!selectedModelDownloaded && !isDownloading) {
                        Text(
                            text = "Download the selected Whisper model above before transcribing.",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.error
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { onConfirmTranscribeClips(chosenClipIds, chosenModelId) },
                    enabled = chosenClipIds.isNotEmpty() && selectedModelDownloaded && !isDownloading && !uiState.isProcessingAiTask,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.testTag("confirm_transcribe_clips_button")
                ) {
                    Text("Transcribe (${chosenClipIds.size})")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissTranscribeDialog) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }

    // Clip-Context AI Tools Hub (functional + badged upcoming placeholders)
    val aiTargetId = uiState.aiToolsTargetClipId
    if (aiTargetId != null) {
        val targetClip = uiState.project.clips.firstOrNull { it.id == aiTargetId }
        if (targetClip != null) {
            val isAv = (targetClip.type == MediaType.AUDIO || targetClip.type == MediaType.VIDEO) &&
                targetClip.uriString.isNotBlank()
            val isVisual = targetClip.type == MediaType.VIDEO ||
                targetClip.type == MediaType.IMAGE ||
                targetClip.type == MediaType.SHAPE

            AlertDialog(
                onDismissRequest = onDismissAiTools,
                containerColor = colors.panel,
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = colors.accent)
                        Column(modifier = Modifier.weight(1f)) {
                            Text("AI Tools", color = colors.textPrimary)
                            Text(
                                text = "${targetClip.name} · ${targetClip.type.name}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.verticalScroll(rememberScrollState())
                    ) {
                        AiToolActionRow(
                            icon = Icons.Rounded.ContentCut,
                            title = "Cut Silent Space",
                            subtitle = if (isAv) {
                                "Detect pauses via RMS threshold & slice clip seamlessly"
                            } else {
                                "Available on video or audio clips with sound"
                            },
                            tint = colors.audioGreen,
                            enabled = isAv,
                            badge = if (isAv) "Ready" else "Audio/Video",
                            testTag = "ai_tool_cut_silence",
                            onClick = { onOpenCutSilence(targetClip.id) }
                        )
                        if (isAv) {
                            AiToolActionRow(
                                icon = Icons.Rounded.ClosedCaption,
                                title = "Transcribe Speech",
                                subtitle = "Generate timed captions using Whisper ONNX models",
                                tint = colors.clipBlue,
                                enabled = true,
                                badge = "Ready",
                                testTag = "ai_tool_transcribe",
                                onClick = {
                                    onDismissAiTools()
                                    onOpenTranscribeDialog(targetClip.id)
                                }
                            )
                        }
                        if (isVisual) {
                            AiToolActionRow(
                                icon = Icons.Rounded.Person,
                                title = "Magic Subject Cutout",
                                subtitle = "Isolate foreground subject with U2Netp matte mask",
                                tint = colors.textPurple,
                                enabled = true,
                                badge = "Ready",
                                testTag = "ai_tool_magic_cutout",
                                onClick = {
                                    onDismissAiTools()
                                    onAddMask(MaskType.MAGIC_AI)
                                }
                            )
                            AiToolActionRow(
                                icon = Icons.Rounded.BlurOn,
                                title = "AI Auto Background Blur",
                                subtitle = "Soften background behind foreground subject automatically",
                                tint = colors.clipBlue,
                                enabled = true,
                                badge = "Ready",
                                testTag = "ai_tool_background_blur",
                                onClick = { onApplyAiBackgroundBlur(targetClip.id) }
                            )
                        }

                        HorizontalDivider(color = colors.borderSubtle, modifier = Modifier.padding(vertical = 2.dp))

                        AiToolActionRow(
                            icon = Icons.Rounded.Mic,
                            title = "AI Voice Isolate Studio",
                            subtitle = "Separate dialogue cleanly from background noise & music",
                            tint = colors.accent,
                            enabled = true,
                            badge = "Soon",
                            testTag = "ai_tool_placeholder_voice_isolate",
                            onClick = { onPlaceholderAiTool("AI Voice Isolate Studio") }
                        )
                        AiToolActionRow(
                            icon = Icons.Rounded.CropFree,
                            title = "AI Auto Reframe",
                            subtitle = "Track speaker motion for 9:16, 1:1 & 16:9 exports",
                            tint = colors.accent,
                            enabled = true,
                            badge = "Soon",
                            testTag = "ai_tool_placeholder_auto_reframe",
                            onClick = { onPlaceholderAiTool("AI Auto Reframe") }
                        )
                        AiToolActionRow(
                            icon = Icons.Rounded.Movie,
                            title = "AI Smart B-Roll Suggest",
                            subtitle = "Match cutaway moments directly from your Media Bin",
                            tint = colors.accent,
                            enabled = true,
                            badge = "Soon",
                            testTag = "ai_tool_placeholder_smart_broll",
                            onClick = { onPlaceholderAiTool("AI Smart B-Roll Suggest") }
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = onDismissAiTools,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text("Close", color = colors.textSecondary)
                    }
                }
            )
        }
    }

    // Cut Silent Space Settings & Live RMS Analysis Dialog
    if (uiState.showCutSilenceDialog && uiState.selectedClip != null) {
        val targetClip = uiState.selectedClip!!
        val settings = uiState.cutSilenceSettings
        val analysis = uiState.cutSilenceAnalysis
        val canApply = !uiState.isAnalyzingSilence &&
            analysis != null &&
            analysis.silenceSpans.isNotEmpty() &&
            analysis.totalRemovedMs >= 120L

        AlertDialog(
            onDismissRequest = onDismissCutSilence,
            containerColor = colors.panel,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.ContentCut, contentDescription = null, tint = colors.audioGreen)
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Cut Silent Space", color = colors.textPrimary)
                        Text(
                            text = targetClip.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    if (uiState.isAnalyzingSilence) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.card)
                                .padding(10.dp)
                        ) {
                            Text(
                                text = "Scanning audio energy...",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.accent
                            )
                            LinearProgressIndicator(
                                color = colors.accent,
                                trackColor = colors.cardHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                            )
                        }
                    } else if (analysis != null) {
                        val waveSourceClip = remember(targetClip, uiState.project.clips) {
                            if (targetClip.waveformPeaks.isNotEmpty()) {
                                targetClip
                            } else if (targetClip.linkedGroupId != null) {
                                uiState.project.clips.firstOrNull {
                                    it.linkedGroupId == targetClip.linkedGroupId && it.waveformPeaks.isNotEmpty()
                                } ?: targetClip
                            } else {
                                targetClip
                            }
                        }
                        val vizBars = remember(waveSourceClip) {
                            AudioWaveformExtractor.sliceWaveformForClip(
                                sourcePeaks = waveSourceClip.waveformPeaks,
                                trimStartMs = waveSourceClip.trimStartMs,
                                clipDurationMs = waveSourceClip.durationMs,
                                speed = waveSourceClip.speed,
                                sourceDurationMs = waveSourceClip.sourceDurationMs,
                                targetBars = 72
                            )
                        }
                        val vizDurMs = analysis.sourceDurationMs.coerceAtLeast(targetClip.durationMs).coerceAtLeast(1L)
                        val thresholdLinear = remember(settings.thresholdDb) {
                            Math.pow(10.0, settings.thresholdDb / 20.0).toFloat().coerceIn(0.02f, 0.9f)
                        }

                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.card)
                                .border(
                                    0.8.dp,
                                    if (canApply) colors.audioGreen.copy(alpha = 0.6f) else colors.borderSubtle,
                                    RoundedCornerShape(10.dp)
                                )
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .testTag("cut_silence_waveform_visualizer")
                        ) {
                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                val w = size.width
                                val h = size.height
                                if (w <= 4f || h <= 4f) return@Canvas

                                // Highlight detected silent pause spans
                                analysis.silenceSpans.forEach { span ->
                                    val sx = ((span.startMs.toFloat() / vizDurMs.toFloat()) * w).coerceIn(0f, w)
                                    val ex = ((span.endMs.toFloat() / vizDurMs.toFloat()) * w).coerceIn(sx, w)
                                    if (ex > sx) {
                                        drawRect(
                                            color = colors.error.copy(alpha = 0.20f),
                                            topLeft = Offset(sx, 0f),
                                            size = Size(ex - sx, h)
                                        )
                                    }
                                }

                                // Threshold reference line
                                val threshY = h - (thresholdLinear.coerceIn(0.04f, 0.92f) * (h - 4.dp.toPx()))
                                drawLine(
                                    color = colors.accent.copy(alpha = 0.65f),
                                    start = Offset(0f, threshY),
                                    end = Offset(w, threshY),
                                    strokeWidth = 1.dp.toPx()
                                )

                                // Thin vertical waveform bars colored green (voiced) vs red (cut silence)
                                val count = vizBars.size.coerceAtLeast(1)
                                val step = w / count.toFloat()
                                val barW = 1.5.dp.toPx().coerceAtMost(step * 0.58f)
                                val maxRise = (h - 4.dp.toPx()).coerceAtLeast(4f)
                                for (i in 0 until count) {
                                    val frac = (i + 0.5f) / count.toFloat()
                                    val ms = (frac * vizDurMs).toLong()
                                    val isSilent = analysis.silenceSpans.any { ms in it.startMs..it.endMs }
                                    val amp = vizBars[i].coerceIn(0.05f, 1f)
                                    val barH = (amp * maxRise).coerceAtLeast(3.dp.toPx())
                                    val x = i * step + step * 0.5f
                                    drawLine(
                                        color = if (isSilent) colors.error.copy(alpha = 0.55f) else colors.audioGreen,
                                        start = Offset(x, h),
                                        end = Offset(x, h - barH),
                                        strokeWidth = barW,
                                        cap = StrokeCap.Round
                                    )
                                }
                            }

                            Text(
                                text = if (canApply) {
                                    "Removed ${formatDurationShort(analysis.totalRemovedMs)} (${analysis.silenceSpans.size} pauses) · Kept ${analysis.keptSegments.size} segments"
                                } else {
                                    "No pauses matched. Raise Threshold (dB) or lower Min Pause."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (canApply) colors.textPrimary else colors.textSecondary
                            )
                        }
                    }

                    // Threshold (dB)
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Silence Threshold", style = MaterialTheme.typography.labelMedium, color = colors.textPrimary)
                            Text("${settings.thresholdDb.roundToInt()} dB", style = MaterialTheme.typography.labelMedium, color = colors.accent)
                        }
                        Slider(
                            value = settings.thresholdDb,
                            onValueChange = { v ->
                                onUpdateCutSilenceSettings(settings.copy(thresholdDb = v.roundToInt().toFloat()))
                            },
                            valueRange = -55f..-15f,
                            colors = SliderDefaults.colors(
                                thumbColor = colors.accent,
                                activeTrackColor = colors.accent,
                                inactiveTrackColor = colors.cardHigh
                            ),
                            modifier = Modifier.testTag("cut_silence_threshold_slider")
                        )
                    }

                    // Minimum Silence Duration (ms)
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Min Pause Length", style = MaterialTheme.typography.labelMedium, color = colors.textPrimary)
                            Text("${settings.minSilenceMs} ms", style = MaterialTheme.typography.labelMedium, color = colors.accent)
                        }
                        Slider(
                            value = settings.minSilenceMs.toFloat(),
                            onValueChange = { v ->
                                onUpdateCutSilenceSettings(settings.copy(minSilenceMs = ((v / 25f).roundToInt() * 25L).coerceIn(200L, 2000L)))
                            },
                            valueRange = 200f..2000f,
                            colors = SliderDefaults.colors(
                                thumbColor = colors.accent,
                                activeTrackColor = colors.accent,
                                inactiveTrackColor = colors.cardHigh
                            ),
                            modifier = Modifier.testTag("cut_silence_min_pause_slider")
                        )
                    }

                    // Edge Padding (ms)
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Speech Edge Padding", style = MaterialTheme.typography.labelMedium, color = colors.textPrimary)
                            Text("${settings.paddingMs} ms", style = MaterialTheme.typography.labelMedium, color = colors.accent)
                        }
                        Slider(
                            value = settings.paddingMs.toFloat(),
                            onValueChange = { v ->
                                onUpdateCutSilenceSettings(settings.copy(paddingMs = ((v / 10f).roundToInt() * 10L).coerceIn(0L, 300L)))
                            },
                            valueRange = 0f..300f,
                            colors = SliderDefaults.colors(
                                thumbColor = colors.accent,
                                activeTrackColor = colors.accent,
                                inactiveTrackColor = colors.cardHigh
                            ),
                            modifier = Modifier.testTag("cut_silence_padding_slider")
                        )
                    }

                    // Ripple Close Gaps Toggle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.card)
                            .clickable {
                                onUpdateCutSilenceSettings(settings.copy(rippleClose = !settings.rippleClose))
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Ripple Close Gaps", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                            Text(
                                text = "Pack voiced segments together & keep linked audio synced",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary
                            )
                        }
                        Switch(
                            checked = settings.rippleClose,
                            onCheckedChange = { checked ->
                                onUpdateCutSilenceSettings(settings.copy(rippleClose = checked))
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                checkedTrackColor = colors.accent
                            ),
                            modifier = Modifier.testTag("cut_silence_ripple_switch")
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = onApplyCutSilence,
                    enabled = canApply,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.audioGreen,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("confirm_cut_silence_button")
                ) {
                    Text(
                        if (analysis != null && analysis.silenceSpans.isNotEmpty()) {
                            "Cut ${analysis.silenceSpans.size} Gaps"
                        } else {
                            "Apply Cut"
                        }
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissCutSilence,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun AiToolActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color,
    enabled: Boolean,
    badge: String,
    testTag: String,
    onClick: () -> Unit
) {
    val colors = LocalGradenColors.current
    val isSoon = badge == "Soon"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .background(if (enabled) colors.card else colors.card.copy(alpha = 0.5f))
            .border(
                width = 0.7.dp,
                color = if (enabled && !isSoon) tint.copy(alpha = 0.55f) else colors.borderSubtle,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(tint.copy(alpha = if (enabled) 0.16f else 0.08f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = if (enabled) tint else colors.textMuted,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (enabled) colors.textPrimary else colors.textMuted
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            if (isSoon) colors.cardHigh
                            else tint.copy(alpha = 0.18f)
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSoon) colors.textSecondary else tint
                    )
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary
            )
        }
    }
}

@Composable
private fun EditorTopBar(
    projectName: String,
    aspectLabel: String,
    fps: Int,
    hasUnsavedChanges: Boolean,
    isSnapEnabled: Boolean,
    isMediaOpen: Boolean,
    isLayoutFlipped: Boolean,
    onExitClick: () -> Unit,
    onProjectsClick: () -> Unit,
    onSnapClick: () -> Unit,
    onMediaClick: () -> Unit,
    onInfoClick: () -> Unit,
    onSaveClick: () -> Unit,
    onExportClick: () -> Unit,
    onLayoutFlipClick: () -> Unit
) {
    val colors = LocalGradenColors.current
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(colors.canvas)
            .padding(horizontal = 4.dp)
    ) {
        val isCompactWidth = maxWidth < 430.dp
        val actionWidth = if (isCompactWidth) 31.dp else 38.dp
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(34.dp)
                        .fillMaxHeight()
                        .clickable(onClick = onExitClick)
                        .testTag("topbar_projects_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Back to Home",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onProjectsClick)
                        .padding(horizontal = 2.dp)
                ) {
                    Text(
                        text = projectName,
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$aspectLabel · $fps fps",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Clip
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (isCompactWidth) 1.dp else 3.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(actionWidth)
                        .fillMaxHeight()
                        .clickable(onClick = onSnapClick)
                        .testTag("topbar_snap_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Box {
                        Icon(
                            imageVector = rememberMagnetSnapIcon(),
                            contentDescription = if (isSnapEnabled) "Magnetic Snap Enabled" else "Magnetic Snap Disabled",
                            tint = if (isSnapEnabled) colors.accent else colors.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                        if (isSnapEnabled) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(colors.accent)
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .width(actionWidth)
                        .fillMaxHeight()
                        .clickable(onClick = onMediaClick)
                        .testTag("topbar_media_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = "Media Bin",
                        tint = if (isMediaOpen) colors.accent else colors.textPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .width(actionWidth)
                        .fillMaxHeight()
                        .clickable(onClick = onInfoClick)
                        .testTag("topbar_info_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = "Project Info",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .width(actionWidth)
                        .fillMaxHeight()
                        .clickable(onClick = onSaveClick)
                        .testTag("topbar_save_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Box {
                        Icon(
                            imageVector = Icons.Rounded.Save,
                            contentDescription = "Save Project",
                            tint = colors.textPrimary,
                            modifier = Modifier.size(17.dp)
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (hasUnsavedChanges) colors.accent else colors.audioGreen)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .width(actionWidth)
                        .fillMaxHeight()
                        .clickable(onClick = onExportClick)
                        .testTag("topbar_export_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.IosShare,
                        contentDescription = "Export Video",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(17.dp)
                    )
                }

                // Always-available Layout Flip button (swaps Timeline <-> Preview sides)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .padding(start = 2.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isLayoutFlipped) colors.accentContainer else colors.card)
                        .border(
                            0.7.dp,
                            if (isLayoutFlipped) colors.accent else colors.border,
                            RoundedCornerShape(8.dp)
                        )
                        .clickable(onClick = onLayoutFlipClick)
                        .padding(horizontal = if (isCompactWidth) 6.dp else 8.dp, vertical = 6.dp)
                        .testTag("topbar_layout_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SwapHoriz,
                        contentDescription = "Flip Workspace Layout",
                        tint = if (isLayoutFlipped) colors.accent else colors.textPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = if (isCompactWidth) "Flip" else "Layout",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isLayoutFlipped) colors.accent else colors.textPrimary
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProjectsSheet(
    currentProjectId: String,
    projects: List<com.example.model.GradenProject>,
    onDismiss: () -> Unit,
    onRequestNewProject: () -> Unit,
    onOpenProject: (String) -> Unit,
    onDeleteProject: (String) -> Unit
) {
    val colors = LocalGradenColors.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.panel
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Cut Weaver Projects",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.textPrimary
                )
                Button(
                    onClick = onRequestNewProject,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("open_new_project_dialog_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("New Project")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = colors.borderSubtle)
            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.height(280.dp)
            ) {
                items(projects, key = { it.id }) { proj ->
                    val isCurrent = proj.id == currentProjectId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isCurrent) colors.accentContainer else colors.card)
                            .border(
                                0.8.dp,
                                if (isCurrent) colors.accent else colors.borderSubtle,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable { onOpenProject(proj.id) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = proj.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (isCurrent) colors.accent else colors.textPrimary
                            )
                            Text(
                                text = "${proj.aspectLabel} · ${proj.width}×${proj.height} · ${proj.fps}fps · ${proj.clips.size} clips",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )
                        }
                        IconButton(
                            onClick = { onDeleteProject(proj.id) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete project",
                                tint = colors.error
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    val colors = LocalGradenColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        Text(value, style = MaterialTheme.typography.labelMedium, color = colors.textPrimary)
    }
}

@Composable
private fun AddTextOverlayDialog(
    initialText: String,
    initialColor: Long,
    isCaption: Boolean,
    isEditing: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String, Long) -> Unit
) {
    val colors = LocalGradenColors.current
    var text by remember(initialText) { mutableStateOf(initialText) }
    var selectedColor by remember(initialColor) { mutableLongStateOf(initialColor) }
    val swatches = listOf(0xFFFFFFFF, 0xFFFF9100, 0xFF3B82F6, 0xFF22C55E, 0xFFEF4444)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.panel,
        title = {
            Text(
                text = when {
                    isEditing -> "Edit Text"
                    isCaption -> "Add Caption"
                    else -> "Add Text Layer"
                },
                color = colors.textPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = {
                        Text(
                            if (isCaption) "Subtitle or caption..." else "Title or overlay text...",
                            color = colors.textMuted
                        )
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    )
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    swatches.forEach { hex ->
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .border(
                                    width = if (selectedColor == hex) 2.dp else 0.5.dp,
                                    color = if (selectedColor == hex) colors.accent else colors.border,
                                    shape = CircleShape
                                )
                                .clickable { selectedColor = hex }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(text, selectedColor) },
                enabled = text.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.testTag("confirm_add_text_button")
            ) {
                Text(if (isEditing) "Save" else "Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.textSecondary)
            }
        }
    )
}

@Composable
private fun CaptionChooserRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color,
    testTag: String,
    onClick: () -> Unit
) {
    val colors = LocalGradenColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.card)
            .border(0.7.dp, tint.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(tint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = title, tint = tint, modifier = Modifier.size(18.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
            Text(text = subtitle, style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
        }
    }
}

@Composable
private fun rememberMagnetSnapIcon(): ImageVector = remember {
    ImageVector.Builder(
        name = "MagnetSnap",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        // Horseshoe magnet U-body + pole tips
        path(
            fill = SolidColor(Color.Black),
            pathFillType = PathFillType.NonZero
        ) {
            moveTo(5f, 3f)
            lineTo(9f, 3f)
            lineTo(9f, 7f)
            lineTo(5f, 7f)
            close()
            moveTo(15f, 3f)
            lineTo(19f, 3f)
            lineTo(19f, 7f)
            lineTo(15f, 7f)
            close()
            moveTo(5f, 8.5f)
            lineTo(9f, 8.5f)
            lineTo(9f, 13.5f)
            curveTo(9f, 15.16f, 10.34f, 16.5f, 12f, 16.5f)
            curveTo(13.66f, 16.5f, 15f, 15.16f, 15f, 13.5f)
            lineTo(15f, 8.5f)
            lineTo(19f, 8.5f)
            lineTo(19f, 13.5f)
            curveTo(19f, 17.37f, 15.87f, 20.5f, 12f, 20.5f)
            curveTo(8.13f, 20.5f, 5f, 17.37f, 5f, 13.5f)
            close()
        }
    }.build()
}
