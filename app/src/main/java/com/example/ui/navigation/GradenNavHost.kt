package com.example.ui.navigation

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Theaters
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.model.MediaType
import com.example.render.RenderProject
import com.example.ui.screens.ColorScreen
import com.example.ui.screens.EditorScreen
import com.example.ui.screens.ExportScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MasteringScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.LocalGradenColors
import com.example.viewmodel.GradenViewModel
import kotlinx.serialization.Serializable

@Serializable
object HomeRoute

@Serializable
object EditorRoute

@Serializable
object ColorRoute

@Serializable
object ExportRoute

@Serializable
object SettingsRoute

@Serializable
object MasteringRoute

@Composable
fun GradenNavHost(
    widthSizeClass: WindowWidthSizeClass,
    viewModel: GradenViewModel = viewModel()
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val currentBackStackEntry by navController.currentBackStackEntryAsState()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val previewBitmap by viewModel.previewBitmap.collectAsStateWithLifecycle()
    val scopeData by viewModel.scopeData.collectAsStateWithLifecycle()
    val meterSnapshot by viewModel.audioMeterSnapshot.collectAsStateWithLifecycle()

    // One frozen snapshot + grade-bypass target shared by every preview surface, so preview and
    // export evaluate the same layer stack. Rebuilt only when the project or bypass toggle changes.
    val renderProject = remember(uiState.project) { RenderProject.freeze(uiState.project) }
    val bypassGradeForClipId = if (uiState.bypassGrade) uiState.activeGradingClip?.id else null

    LaunchedEffect(currentBackStackEntry) {
        val inColor = currentBackStackEntry?.destination?.hasRoute<ColorRoute>() == true
        viewModel.setColorWorkspaceActive(inColor)
    }

    val isWideLayout = widthSizeClass != WindowWidthSizeClass.Compact

    val visualPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
            viewModel.importMediaUris(uris, forcedType = null, addToTimeline = true)
        }
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importMediaUris(uris, forcedType = MediaType.AUDIO, addToTimeline = true)
        }
    }

    val importProjectLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importProjectUri(uri) { success ->
                if (success) {
                    navController.navigate(EditorRoute) { launchSingleTop = true }
                }
            }
        }
    }

    val fontFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.uploadCustomFontFolderUri(uri)
        }
    }

    val srtPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importSrtFileUri(uri)
        }
    }

    val projectsFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            viewModel.updateCustomProjectsDir(uri)
        }
    }

    val exportsFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            viewModel.updateCustomExportsDir(uri)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = HomeRoute
        ) {
        composable<HomeRoute> {
            HomeScreen(
                projects = uiState.savedProjects,
                showNewProjectDialog = uiState.showNewProjectDialog,
                appSettings = uiState.appSettings,
                statusToast = uiState.statusToast,
                onSetShowNewProjectDialog = viewModel::setShowNewProjectDialog,
                onOpenSettings = { navController.navigate(SettingsRoute) { launchSingleTop = true } },
                onCreateProject = { name, aspect, fps ->
                    viewModel.createNewProject(name, aspect, fps)
                    navController.navigate(EditorRoute) { launchSingleTop = true }
                },
                onImportProjectClick = {
                    importProjectLauncher.launch(arrayOf("application/json", "application/octet-stream", "*/*"))
                },
                onOpenProject = { projectId ->
                    viewModel.openProject(projectId)
                    navController.navigate(EditorRoute) { launchSingleTop = true }
                },
                onRenameProject = viewModel::renameProject,
                onDuplicateProject = viewModel::duplicateProject,
                onDeleteProject = viewModel::deleteProject,
                onClearToast = viewModel::clearToast
            )
        }

        composable<EditorRoute> {
            EditorScreen(
                uiState = uiState,
                previewBitmap = previewBitmap,
                isWideLayout = isWideLayout,
                onDisplayFrame = viewModel::onDisplayFrame,
                lanePlayer = viewModel::lanePlayer,
                laneActiveByTrack = viewModel.laneActiveByTrack,
                renderProject = renderProject,
                bypassGradeForClipId = bypassGradeForClipId,
                onOpenColorGrade = { navController.navigate(ColorRoute) },
                onOpenMastering = { navController.navigate(MasteringRoute) },
                onOpenExport = { navController.navigate(ExportRoute) },
                onImportVisualMedia = {
                    visualPickerLauncher.launch(arrayOf("*/*"))
                },
                onImportAudio = {
                    audioPickerLauncher.launch("audio/*")
                },
                onTogglePlay = viewModel::togglePlayPause,
                onExitToHome = {
                    viewModel.pause()
                    viewModel.saveProjectNow()
                    if (!navController.popBackStack(HomeRoute, inclusive = false)) {
                        navController.navigate(HomeRoute) { launchSingleTop = true }
                    }
                },
                onStepFrames = viewModel::stepFrames,
                onJumpStart = viewModel::jumpToStart,
                onJumpEnd = viewModel::jumpToEnd,
                onSeek = { ms -> viewModel.seekTo(ms) },
                onUndo = viewModel::undo,
                onRedo = viewModel::redo,
                onToggleProxy = viewModel::toggleProxyMode,
                onToggleHdr = viewModel::toggleHdrMode,
                onToggleSnap = viewModel::toggleSnap,
                onToggleFullscreen = viewModel::toggleFullscreenPreview,
                onToggleLayoutFlip = viewModel::toggleLayoutFlip,
                onSetShowMediaSheet = viewModel::setShowMediaSheet,
                onSetShowProjectsSheet = viewModel::setShowProjectsSheet,
                onSetShowNewProjectDialog = viewModel::setShowNewProjectDialog,
                onSetShowInfoSheet = viewModel::setShowInfoSheet,
                onOpenTextDialog = viewModel::openTextDialog,
                onCloseTextDialog = { viewModel.setShowTextDialog(false) },
                onSelectClip = viewModel::selectClip,
                onToggleMultiSelectMode = viewModel::toggleMultiSelectMode,
                onToggleClipMultiSelect = viewModel::toggleClipInMultiSelect,
                onHitTestTap = viewModel::hitTestAndSelectAt,
                onLongPressClip = viewModel::openClipContextMenu,
                onDismissContextMenu = viewModel::dismissClipContextMenu,
                onDragSnapPreview = viewModel::updateDragSnapPreview,
                onClearDragSnapPreview = viewModel::clearDragSnapPreview,
                onMoveClipWithTrack = viewModel::moveClipWithVerticalTarget,
                onTrimClip = viewModel::trimClipEdges,
                onMoveClipTrack = viewModel::moveClipTrack,
                onZoomChange = viewModel::setTimelineZoom,
                onApplyGroupTransformDelta = viewModel::applyGroupTransformDelta,
                onOpenInspectorTab = viewModel::setActiveInspectorTab,
                onCloseInspectorTab = viewModel::closeInspectorTab,
                onToggleAutoKeyframe = viewModel::toggleAutoKeyframe,
                onSelectAudioSubTab = viewModel::setAudioInspectorSubTab,
                onToggleEffectsGridMode = viewModel::toggleEffectsGridMode,
                onHearClip = viewModel::hearClipAudition,
                onSetSoloAudition = viewModel::setSoloAudition,
                onToggleEffectSwitch = { type ->
                    uiState.selectedClip?.let { viewModel.toggleEffectTypeSwitch(it.id, type) }
                },
                onOpenEffectDetail = { type ->
                    uiState.selectedClip?.let { viewModel.openEffectDetail(it.id, type) }
                },
                onBackFromEffectDetail = { viewModel.selectEffect(null) },
                onResetEffect = { effId ->
                    uiState.selectedClip?.let { viewModel.resetEffect(it.id, effId) }
                },
                onRemoveEffect = { effId ->
                    uiState.selectedClip?.let { viewModel.removeEffect(it.id, effId) }
                },
                onUpdateEffectIntensity = { effId, intensity ->
                    uiState.selectedClip?.let { viewModel.updateEffectIntensity(it.id, effId, intensity) }
                },
                onUpdateEffectParams = { effId, p1, p2, p3, preset ->
                    uiState.selectedClip?.let { viewModel.updateEffectParams(it.id, effId, p1, p2, p3, preset) }
                },
                onUpdateEffectRange = { effId, startMs, endMs ->
                    uiState.selectedClip?.let { viewModel.updateEffectRange(it.id, effId, startMs, endMs) }
                },
                onToggleEffectKeyframe = { effId ->
                    uiState.selectedClip?.let { viewModel.toggleEffectKeyframeAtPlayhead(it.id, effId) }
                },
                onPrevEffectKeyframe = { effId ->
                    uiState.selectedClip?.let { viewModel.jumpToPrevEffectKeyframe(it.id, effId) }
                },
                onNextEffectKeyframe = { effId ->
                    uiState.selectedClip?.let { viewModel.jumpToNextEffectKeyframe(it.id, effId) }
                },
                onUpdateChromaKeyColor = { hex ->
                    uiState.selectedClip?.let { viewModel.updateChromaKeyColor(it.id, hex) }
                },
                onToggleChromaPicker = viewModel::toggleChromaColorPicker,
                onChromaColorPicked = viewModel::pickChromaColorFromPreview,
                onSelectMask = viewModel::selectMask,
                onAddMask = { type ->
                    uiState.selectedClip?.let { viewModel.addMaskToClip(it.id, type) }
                },
                onUpdateMask = viewModel::updateClipMask,
                onRemoveMask = { maskId ->
                    uiState.selectedClip?.let { viewModel.removeClipMask(it.id, maskId) }
                },
                onToggleMaskKeyframe = { maskId ->
                    uiState.selectedClip?.let { viewModel.toggleMaskKeyframeAtPlayhead(it.id, maskId) }
                },
                onPrevMaskKeyframe = { maskId ->
                    uiState.selectedClip?.let { viewModel.jumpToPrevMaskKeyframe(it.id, maskId) }
                },
                onNextMaskKeyframe = { maskId ->
                    uiState.selectedClip?.let { viewModel.jumpToNextMaskKeyframe(it.id, maskId) }
                },
                onMotionTrackMask = { maskId ->
                    uiState.selectedClip?.let { viewModel.runMotionTrackMask(it.id, maskId) }
                },
                onAddShape = viewModel::addShapeClip,
                onUpdateShape = { spec ->
                    uiState.selectedClip?.let { viewModel.updateClipShape(it.id, spec) }
                },
                onToggleShapeKeyframe = {
                    uiState.selectedClip?.let { viewModel.toggleShapeKeyframeAtPlayhead(it.id) }
                },
                onPrevShapeKeyframe = {
                    uiState.selectedClip?.let { viewModel.jumpToPrevShapeKeyframe(it.id) }
                },
                onNextShapeKeyframe = {
                    uiState.selectedClip?.let { viewModel.jumpToNextShapeKeyframe(it.id) }
                },
                onImportSrtClick = {
                    srtPickerLauncher.launch(arrayOf("application/x-subrip", "text/plain", "*/*"))
                },
                onRunAutoCaptionsClick = { viewModel.runAutoCaptionsOnTimeline() },
                onOpenTranscribeDialog = viewModel::openTranscribeDialog,
                onDismissTranscribeDialog = viewModel::dismissTranscribeDialog,
                onConfirmTranscribeClips = { clipIds, modelId ->
                    viewModel.runAutoCaptionsOnTimeline(clipIds, modelId)
                },
                onDownloadTranscriptionModel = viewModel::downloadTranscriptionModel,
                onOpenAiTools = viewModel::openAiToolsDialog,
                onDismissAiTools = viewModel::dismissAiToolsDialog,
                onOpenCutSilence = viewModel::openCutSilenceDialog,
                onDismissCutSilence = viewModel::dismissCutSilenceDialog,
                onUpdateCutSilenceSettings = viewModel::updateCutSilenceSettings,
                onApplyCutSilence = viewModel::applyCutSilentSpace,
                onApplyAiBackgroundBlur = viewModel::applyAiBackgroundBlur,
                onPlaceholderAiTool = viewModel::triggerPlaceholderAiTool,
                onCopyEffectsClick = viewModel::copyClipEffects,
                onPasteEffectsClick = viewModel::pasteClipEffects,
                onDeleteMediaAssets = viewModel::deleteMediaAssets,
                onCreateMediaFolder = viewModel::createMediaFolder,
                onDeleteMediaFolder = viewModel::deleteMediaFolder,
                onMoveMediaAssetsToFolder = viewModel::moveMediaAssetsToFolder,
                onUploadCustomFontClick = {
                    fontFolderLauncher.launch(null)
                },
                onUpdateTextStyle = { preset, textScale, align, bold, italic, textHex, bgHex, hiHex, fontName, fontPath ->
                    uiState.selectedClip?.let {
                        viewModel.updateClipTextStyle(
                            clipId = it.id,
                            preset = preset,
                            textScale = textScale,
                            align = align,
                            isBold = bold,
                            isItalic = italic,
                            textColorHex = textHex,
                            bgColorHex = bgHex,
                            highlightColorHex = hiHex,
                            fontName = fontName,
                            fontFilePath = fontPath
                        )
                    }
                },
                onUpdateTransform = { transform ->
                    uiState.selectedClip?.let { viewModel.updateClipTransform(it.id, transform) }
                },
                onUpdateVolume = { vol ->
                    uiState.selectedClip?.let { viewModel.updateClipVolume(it.id, vol) }
                },
                onUpdatePan = { pan ->
                    uiState.selectedClip?.let { viewModel.updateClipPan(it.id, pan) }
                },
                onUpdateFade = { fadeIn, fadeOut ->
                    uiState.selectedClip?.let { viewModel.updateClipFade(it.id, fadeIn, fadeOut) }
                },
                onUpdateEq = { low, mid, high ->
                    uiState.selectedClip?.let { viewModel.updateAudioEq(it.id, low, mid, high) }
                },
                onUpdatePitch = { semitones ->
                    uiState.selectedClip?.let { viewModel.updateAudioPitch(it.id, semitones) }
                },
                onSetTransition = { transition, isOut ->
                    uiState.selectedClip?.let { viewModel.setClipTransition(it.id, transition, isOut) }
                },
                onToggleKeyframeAtPlayhead = {
                    uiState.selectedClip?.let { viewModel.toggleKeyframeAtPlayhead(it.id) }
                },
                onOpenEasePanel = { clipId -> viewModel.openEasePanel(clipId) },
                onSetKeyframeEase = { clipId, ease, curve -> viewModel.setKeyframeEaseAtPlayhead(clipId, ease, curve) },
                onCloseEasePanel = { viewModel.closeEasePanel() },
                onPrevKeyframe = {
                    uiState.selectedClip?.let { viewModel.jumpToPrevKeyframe(it.id) }
                },
                onNextKeyframe = {
                    uiState.selectedClip?.let { viewModel.jumpToNextKeyframe(it.id) }
                },
                onResetTransform = {
                    uiState.selectedClips.forEach { viewModel.resetClipTransform(it.id) }
                },
                onToggleTrackLock = viewModel::toggleTrackLock,
                onToggleTrackVisible = viewModel::toggleTrackVisible,
                onToggleTrackMute = viewModel::toggleTrackMute,
                onAddTrackOfCategory = viewModel::addTrackOfCategory,
                onRenameTrack = viewModel::renameTrack,
                onMoveTrackLayerUp = viewModel::moveTrackLayerUp,
                onMoveTrackLayerDown = viewModel::moveTrackLayerDown,
                onOpenCaptionChooser = { viewModel.setShowCaptionChooserDialog(true) },
                onDismissCaptionChooser = { viewModel.setShowCaptionChooserDialog(false) },
                onMatchAudioClipClick = viewModel::requestMatchAudioClip,
                onConfirmMatchAudio = viewModel::matchAudioClipToReference,
                onDismissMatchAudio = { viewModel.requestMatchAudioClip(null) },
                onSplitClip = viewModel::splitSelectedClipAtPlayhead,
                onRippleDeleteClip = viewModel::rippleDeleteSelectedClip,
                onCycleSpeed = {
                    uiState.selectedClip?.let { viewModel.cycleClipSpeed(it.id) }
                },
                onToggleClipMute = {
                    uiState.selectedClip?.let { viewModel.toggleClipMute(it.id) }
                },
                onUnlinkClip = viewModel::unlinkClip,
                onDuplicateClip = viewModel::duplicateSelectedClip,
                onDeleteClip = viewModel::deleteSelectedClip,
                onFilterChange = viewModel::setMediaFilter,
                onAddAssetToTimeline = { asset -> viewModel.addAssetToTimeline(asset) },
                onDropAssetOnTimeline = viewModel::dropAssetOnTimeline,
                onAddOrUpdateTextOverlay = viewModel::addOrUpdateTextOverlay,
                onSaveProject = viewModel::saveProjectNow,
                onCreateProject = viewModel::createNewProject,
                onOpenProject = viewModel::openProject,
                onDeleteProject = viewModel::deleteProject,
                onOpenSettings = { navController.navigate(SettingsRoute) { launchSingleTop = true } },
                onUpdateProxyRatio = viewModel::updateProxyRatio,
                onUpdatePreviewRatio = viewModel::updatePreviewQualityRatio,
                onClearToast = viewModel::clearToast
            )
        }

        composable<SettingsRoute> {
            SettingsScreen(
                appSettings = uiState.appSettings,
                onnxStatus = uiState.onnxStatus,
                onnxDownloadProgress = uiState.onnxDownloadProgress,
                onnxDownloadMessage = uiState.onnxDownloadMessage,
                onBack = { navController.popBackStack() },
                onSelectProxyRatio = viewModel::updateProxyRatio,
                onSelectPreviewRatio = viewModel::updatePreviewQualityRatio,
                onPickProjectsFolder = { projectsFolderLauncher.launch(null) },
                onResetProjectsFolder = { viewModel.updateCustomProjectsDir(null) },
                onPickExportsFolder = { exportsFolderLauncher.launch(null) },
                onResetExportsFolder = { viewModel.updateCustomExportsDir(null) },
                onUploadCustomFont = {
                    fontFolderLauncher.launch(null)
                },
                onToggleAutoSave = viewModel::setAutoSaveEnabled,
                onSelectAutoSaveInterval = viewModel::setAutoSaveIntervalSec,
                onSetDefaultImageDuration = viewModel::setDefaultImageDuration,
                onSelectTranscriptionModel = viewModel::selectTranscriptionModel,
                onDownloadTranscriptionModel = viewModel::downloadTranscriptionModel,
                onDeleteTranscriptionModel = viewModel::deleteTranscriptionModel,
                onToggleEditFriendlyImport = viewModel::setConvertMediaToEditFriendly,
                onUpdateDefaultExport = { fmt, codec, res, fps, masterTarget, normalizeAudio ->
                    viewModel.updateDefaultExportSettings(
                        format = fmt,
                        codec = codec,
                        resolution = res,
                        fps = fps,
                        masterTarget = masterTarget,
                        normalizeAudio = normalizeAudio
                    )
                },
                onDownloadOnnxBundle = viewModel::downloadOnnxBundle,
                onDeleteOnnxModels = viewModel::deleteOnnxModels
            )
        }

        composable<MasteringRoute> {
            MasteringScreen(
                uiState = uiState,
                previewBitmap = previewBitmap,
                meterSnapshot = meterSnapshot,
                lanePlayer = viewModel::lanePlayer,
                laneActiveByTrack = viewModel.laneActiveByTrack,
                renderProject = renderProject,
                bypassGradeForClipId = bypassGradeForClipId,
                onDone = { navController.popBackStack() },
                onTogglePlay = viewModel::togglePlayPause,
                onStepFrames = viewModel::stepFrames,
                onJumpStart = viewModel::jumpToStart,
                onJumpEnd = viewModel::jumpToEnd,
                onUndo = viewModel::undo,
                onRedo = viewModel::redo,
                onToggleProxy = viewModel::toggleProxyMode,
                onToggleHdr = viewModel::toggleHdrMode,
                onSelectPreviewRatio = viewModel::updatePreviewQualityRatio,
                onSelectProxyRatio = viewModel::updateProxyRatio,
                onOpenSettings = { navController.navigate(SettingsRoute) { launchSingleTop = true } },
                onToggleFullscreen = viewModel::toggleFullscreenPreview,
                onHitTestTap = viewModel::hitTestAndSelectAt,
                onApplyGroupTransformDelta = viewModel::applyGroupTransformDelta,
                onUpdateTrackVolume = viewModel::updateTrackVolume,
                onUpdateTrackPan = viewModel::updateTrackPan,
                onToggleTrackMute = viewModel::toggleTrackMute,
                onToggleTrackSolo = viewModel::toggleTrackSolo,
                onUpdateMasterVolume = viewModel::updateMasterVolume,
                onSelectPlatformTarget = viewModel::updateMasterPlatformTarget
            )
        }

        composable<ColorRoute> {
            ColorScreen(
                uiState = uiState,
                previewBitmap = previewBitmap,
                scopeData = scopeData,
                lanePlayer = viewModel::lanePlayer,
                laneActiveByTrack = viewModel.laneActiveByTrack,
                renderProject = renderProject,
                bypassGradeForClipId = bypassGradeForClipId,
                onDone = { navController.popBackStack() },
                onUndo = viewModel::undo,
                onRedo = viewModel::redo,
                onToggleBypass = viewModel::toggleBypassGrade,
                onResetGrade = {
                    uiState.activeGradingClip?.let { viewModel.resetColorGrade(it.id) }
                },
                onSetScopeMode = viewModel::setScopeMode,
                onSetColorSubTab = viewModel::setColorSubTab,
                onUpdateGrade = viewModel::updateColorGrade,
                onTogglePlay = viewModel::togglePlayPause,
                onStepFrames = viewModel::stepFrames,
                onJumpStart = viewModel::jumpToStart,
                onJumpEnd = viewModel::jumpToEnd,
                onSeek = { ms -> viewModel.seekTo(ms, fastMode = false) },
                onSelectClip = viewModel::selectClip,
                onHitTestTap = viewModel::hitTestAndSelectAt,
                onMoveClipWithTrack = viewModel::moveClipWithVerticalTarget,
                onTrimClip = viewModel::trimClipEdges,
                onZoomChange = viewModel::setTimelineZoom,
                onToggleFullscreen = viewModel::toggleFullscreenPreview,
                onApplyGroupTransformDelta = viewModel::applyGroupTransformDelta
            )
        }

        composable<ExportRoute> {
            ExportScreen(
                uiState = uiState,
                onClose = { navController.popBackStack() },
                onSelectCodec = viewModel::updateExportCodec,
                onSelectResolution = viewModel::updateExportResolution,
                onUpdateCustomResolution = viewModel::updateCustomResolution,
                onSelectFps = viewModel::updateExportFps,
                onSelectMasterTarget = viewModel::updateExportMasterTarget,
                onToggleNormalizeAudio = viewModel::toggleExportNormalizeAudio,
                onPickExportsFolder = { exportsFolderLauncher.launch(null) },
                onResetExportsFolder = { viewModel.updateCustomExportsDir(null) },
                onRenderClick = viewModel::startExport,
                onCancelExport = viewModel::cancelExport,
                onDismissExportStatus = viewModel::dismissExportStatus
            )
        }
        }

        if (uiState.isInitializingApp || uiState.isLoadingProjectMedia) {
            val colors = LocalGradenColors.current
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.canvas.copy(alpha = if (uiState.isInitializingApp) 1f else 0.90f))
                    .testTag("cut_waiver_loading_overlay"),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 320.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(colors.panel)
                        .border(0.9.dp, colors.border, RoundedCornerShape(22.dp))
                        .padding(horizontal = 28.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(Brush.linearGradient(listOf(colors.accent, colors.accentPressed))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Theaters,
                            contentDescription = "Cut Weaver",
                            tint = Color.Black,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Text(
                        text = "Cut Weaver",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary
                    )
                    CircularProgressIndicator(
                        color = colors.accent,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(30.dp)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = uiState.loadingStatusMessage ?: "Preparing studio...",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }
            }
        }
    }
}
