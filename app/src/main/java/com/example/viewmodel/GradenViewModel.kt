package com.example.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.engine.AudioMatcherEngine
import com.example.engine.AudioPlaybackEngine
import com.example.engine.AudioWaveformExtractor
import com.example.engine.GpuPreviewCompositor
import com.example.engine.LayerPlaybackEngine
import com.example.render.proxy.DeviceProfiler
import com.example.render.proxy.ProxyBuilder
import com.example.render.proxy.ProxyStore
import com.example.engine.MediaPipeline
import com.example.render.export.ExportEngine
import com.example.engine.OnnxModelBundle
import com.example.engine.OnnxModelStatus
import com.example.engine.OnnxSpeechAndMaskEngine
import com.example.engine.ScopeAnalyzer
import com.example.engine.ScopeData
import com.example.engine.ShapeAndMaskEngine
import com.example.engine.SrtParserAndFontEngine
import com.example.engine.TimelineEngine
import com.example.engine.TransformMath
import com.example.engine.formatDurationShort
import com.example.model.ActiveInspectorTab
import com.example.model.AppSettings
import com.example.model.AudioInspectorSubTab
import com.example.model.AudioTransitionType
import com.example.model.BitDepthOption
import com.example.model.CaptionStylePreset
import com.example.model.ClipEffect
import com.example.model.ClipMask
import com.example.model.ClipShapeSpec
import com.example.model.ClipTransition
import com.example.model.ClipTransform
import com.example.model.ColorGrade
import com.example.model.ColorSubTab
import com.example.model.CopiedClipEffects
import com.example.model.CutSilenceSettings
import com.example.model.EffectType
import com.example.model.ExportFormat
import com.example.model.ExportSettings
import com.example.model.ExportStatus
import com.example.model.KeyCurvePoint
import com.example.model.KeyframeEase
import com.example.model.GLTransitionType
import com.example.model.GradenProject
import com.example.model.MaskScope
import com.example.model.MaskType
import com.example.model.MasterPlatformTarget
import com.example.model.MediaAsset
import com.example.model.MediaFilter
import com.example.model.MediaFolder
import com.example.model.MediaType
import com.example.model.PreviewQualityRatio
import com.example.model.ResolutionPreset
import com.example.model.ScopeMode
import com.example.model.ShapeType
import com.example.model.SocialAspectPreset
import com.example.model.TextAlignMode
import com.example.model.TimelineClip
import com.example.model.TimelineTrack
import com.example.model.TrackCategory
import com.example.model.VideoCodecOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/** One proxy job in flight, for the "Optimizing media…" indicator. */
data class ProxyUiJob(val assetId: String, val kind: ProxyStore.Kind, val percent: Int)

data class EditorUiState(
    val project: GradenProject = GradenProject(),
    val savedProjects: List<GradenProject> = emptyList(),
    val playheadMs: Long = 1250L,
    val isPlaying: Boolean = false,
    val selectedClipIds: Set<String> = emptySet(),
    val isMultiSelectMode: Boolean = false,
    val contextMenuClipId: String? = null,
    /** Clip whose keyframe-ease panel is open in the timeline bottom panel, if any. */
    val easePanelClipId: String? = null,
    val copiedEffects: CopiedClipEffects? = null,
    val activeInspectorTab: ActiveInspectorTab = ActiveInspectorTab.NONE,
    val audioInspectorSubTab: AudioInspectorSubTab = AudioInspectorSubTab.EFFECTS,
    val isEffectsGridMode: Boolean = true,
    val selectedEffectId: String? = null,
    val selectedMaskId: String? = null,
    val autoKeyframeEnabled: Boolean = false,
    val soloAuditionClipId: String? = null,
    val isSnapEnabled: Boolean = true,
    val snapGuideMs: Long? = null,
    val showTrackTypeChooser: Boolean = false,
    val showNewProjectDialog: Boolean = false,
    val isLayoutFlipped: Boolean = false,
    val timelineZoomPxPerSec: Float = 86f,
    val mediaFilter: MediaFilter = MediaFilter.ALL,
    val scopeMode: ScopeMode = ScopeMode.TIMELINE,
    val isColorWorkspaceActive: Boolean = false,
    val colorSubTab: ColorSubTab = ColorSubTab.LIFT_GAMMA,
    val bypassGrade: Boolean = false,
    val isFullscreenPreview: Boolean = false,
    val showMediaSheet: Boolean = false,
    val showSideMediaPanel: Boolean = false,
    val showProjectsSheet: Boolean = false,
    val showInfoSheet: Boolean = false,
    val showTextDialog: Boolean = false,
    val textDialogAsCaption: Boolean = false,
    val editingTextClipId: String? = null,
    val hasUnsavedChanges: Boolean = false,
    val statusToast: String? = null,
    val exportSettings: ExportSettings = ExportSettings(),
    val exportStatus: ExportStatus = ExportStatus.Idle,
    /** Proxy job currently running ((assetId, kind, percent)); null when idle. */
    val proxyJob: ProxyUiJob? = null,
    /** (assetId, kind) → attempt count for retries in flight; shown as "retrying". */
    val proxyRetries: Map<Pair<String, ProxyStore.Kind>, Int> = emptyMap(),
    val hwEncoderSupported: Boolean = true,
    val hwEncoderName: String = "Qualcomm",
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val appSettings: AppSettings = AppSettings(),
    val showSettingsDialog: Boolean = false,
    val showCaptionChooserDialog: Boolean = false,
    val audioMatchSourceClipId: String? = null,
    val onnxStatus: OnnxModelStatus = OnnxModelStatus(),
    val onnxDownloadProgress: Int? = null,
    val onnxDownloadMessage: String? = null,
    val isProcessingAiTask: Boolean = false,
    val aiTaskProgress: Int? = null,
    val aiTaskMessage: String? = null,
    val isImportingMedia: Boolean = false,
    val importProgressMessage: String? = null,
    val isInitializingApp: Boolean = true,
    val isLoadingProjectMedia: Boolean = false,
    val loadingStatusMessage: String? = null,
    val isPickingChromaColor: Boolean = false,
    val showTranscribeDialog: Boolean = false,
    val transcribeTargetClipId: String? = null,
    val aiToolsTargetClipId: String? = null,
    val showCutSilenceDialog: Boolean = false,
    val cutSilenceSettings: CutSilenceSettings = CutSilenceSettings(),
    val cutSilenceAnalysis: TimelineEngine.CutSilenceAnalysis? = null,
    val isAnalyzingSilence: Boolean = false
) {
    val showKeyframePanel: Boolean
        get() = activeInspectorTab == ActiveInspectorTab.KEYFRAMES

    val showEffectsPanel: Boolean
        get() = activeInspectorTab == ActiveInspectorTab.EFFECTS || activeInspectorTab == ActiveInspectorTab.AUDIO_MIX

    val selectedClipId: String?
        get() = selectedClipIds.firstOrNull()

    val selectedClip: TimelineClip?
        get() = project.clips.firstOrNull { it.id in selectedClipIds }

    val selectedClips: List<TimelineClip>
        get() = project.clips.filter { it.id in selectedClipIds }

    val activeGradingClip: TimelineClip?
        get() = selectedClip
            ?: project.clips.firstOrNull { it.type != MediaType.AUDIO && playheadMs >= it.startTimeMs && playheadMs < it.endTimeMs }
            ?: project.clips.firstOrNull { it.type != MediaType.AUDIO }
}

class GradenViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext

    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    private val _previewBitmap = MutableStateFlow<Bitmap?>(null)
    val previewBitmap: StateFlow<Bitmap?> = _previewBitmap.asStateFlow()

    private val _scopeData = MutableStateFlow(ScopeData())
    val scopeData: StateFlow<ScopeData> = _scopeData.asStateFlow()

    private val undoStack = ArrayDeque<GradenProject>()
    private val redoStack = ArrayDeque<GradenProject>()
    private val audioEngine = AudioPlaybackEngine()
    private val layerEngine = LayerPlaybackEngine(application)
    val laneActiveByTrack: Map<String, Int> get() = layerEngine.activeByTrack
    fun lanePlayer(trackId: String, slot: Int) = layerEngine.player(trackId, slot)

    val audioMeterSnapshot: StateFlow<AudioPlaybackEngine.AudioMeterSnapshot> = audioEngine.meterSnapshot

    private data class RenderRequest(
        val computeScopes: Boolean,
        val fastMode: Boolean,
        val generation: Long
    )

    private var playbackJob: Job? = null
    private var lastDisplayFrameMs: Long = 0L
    private var playbackHoldUntilMs: Long = 0L
    private var clockRunning: Boolean = false
    private var trimRefreshJob: Job? = null
    private var silenceScanJob: Job? = null

    /**
     * Builds playback/scrub/seekable proxies in the background, one at a time. Must be used from
     * the main thread. [onCodecPressure] releases the parked (non-active) lane slots so the
     * proxy job has a hardware codec available.
     */
    /** Assets imported during this app session; the proxy scope includes them even off-timeline. */
    private val sessionImportedAssetIds = mutableSetOf<String>()

    private val proxyBuilder = ProxyBuilder(
        context = application,
        onReady = { assetId, kind, path -> onProxyReady(assetId, kind, path) },
        onJob = { assetId, kind, percent ->
            _uiState.update {
                it.copy(
                    proxyRetries = if (kind == null) emptyMap() else it.proxyRetries,
                    proxyJob = if (kind == null || assetId.isBlank()) null else ProxyUiJob(assetId, kind, percent)
                )
            }
        },
        onRetry = { assetId, kind, attempt, _ ->
            _uiState.update {
                it.copy(proxyRetries = it.proxyRetries + ((assetId to kind) to attempt))
            }
        },
        onCodecPressure = { layerEngine.releaseIdleSlots() },
        // The TransportBar Proxy Ratio setting wins over the device tier: what the user picks
        // in the viewport panel is what gets built (and re-built when changed). The tier only
        // remains as the pre-API-level fallback inside DeviceProfiler itself.
        playSideProvider = { _ -> playShortSideForRatio(_uiState.value.appSettings.proxyRatio) }
    )

    /** PLAY proxy short side for a user-visible Proxy Ratio (1:1 keeps source size). */
    private fun playShortSideForRatio(ratio: PreviewQualityRatio): Int = when (ratio) {
        PreviewQualityRatio.RATIO_1_1 -> 1080
        PreviewQualityRatio.RATIO_1_2 -> ProxyStore.PLAY_SHORT_SIDE
        PreviewQualityRatio.RATIO_1_4 -> ProxyStore.PLAY_SHORT_SIDE_LOW
        PreviewQualityRatio.RATIO_1_8 -> 360
    }

    /**
     * Records a finished proxy in the project model and re-syncs the lanes so they pick it up.
     * PLAY proxies are stored as a `file://` URI on the asset and on its clips, which is what
     * [LayerPlaybackEngine.sourceFor] consumes. SEEKABLE paths feed the paused still path
     * ([MediaPipeline.loadClipFrameCached]) only.
     */
    private fun onProxyReady(assetId: String, kind: ProxyStore.Kind, path: String) {
        _uiState.update { state ->
            state.copy(
                project = state.project.copy(
                    assets = state.project.assets.map { a ->
                        if (a.id == assetId && kind == ProxyStore.Kind.PLAY) {
                            a.copy(proxyVideoPath = Uri.fromFile(java.io.File(path)).toString())
                        } else a
                    },
                    clips = state.project.clips.map { c ->
                        if (c.assetId == assetId && c.type == MediaType.VIDEO && kind == ProxyStore.Kind.PLAY) {
                            c.copy(proxyUriString = Uri.fromFile(java.io.File(path)).toString())
                        } else c
                    }
                ),
                hasUnsavedChanges = if (kind == ProxyStore.Kind.PLAY) true else state.hasUnsavedChanges,
                proxyRetries = state.proxyRetries - (assetId to kind)
            )
        }
        // The lanes' item keys embed the source uri, so a new proxy resyncs them onto it.
        val st = _uiState.value
        layerEngine.sync(
            project = st.project,
            playheadMs = st.playheadMs,
            playing = st.isPlaying && clockRunning,
            exact = true
        )
    }
    @Volatile private var seekEpoch: Long = 0L
    @Volatile private var pendingReanchorMs: Long? = null
    private val renderGeneration = AtomicLong(0L)
    private val renderChannel = Channel<RenderRequest>(Channel.CONFLATED)
    private var cancelExportFn: (() -> Unit)? = null

    init {
        audioEngine.init(appContext)
        startConflatedVideoRenderer()
        startAutoSaveLoop()
        viewModelScope.launch {
            try {
                _uiState.update { it.copy(loadingStatusMessage = "Loading studio settings & fonts...") }
                var loadedSettings = MediaPipeline.loadSettings(appContext)
                val scannedFonts = withContext(Dispatchers.IO) {
                    val tree = loadedSettings.customFontsTreeUri
                    if (!tree.isNullOrBlank()) {
                        SrtParserAndFontEngine.scanFontFolderTreeUri(appContext, Uri.parse(tree))
                    } else {
                        SrtParserAndFontEngine.listInstalledFonts(appContext)
                    }
                }
                if (scannedFonts.isNotEmpty() && scannedFonts != loadedSettings.uploadedFonts) {
                    loadedSettings = loadedSettings.copy(uploadedFonts = scannedFonts)
                    MediaPipeline.saveSettings(appContext, loadedSettings)
                }
                _uiState.update { it.copy(loadingStatusMessage = "Loading workspace projects...") }
                val starter = MediaPipeline.ensureStarterProject(appContext)
                val allProjects = MediaPipeline.loadAllProjects(appContext)
                val rawActiveProj = starter ?: allProjects.firstOrNull() ?: GradenProject(
                    name = "Untitled",
                    tracks = listOf(TimelineTrack("V1", "V1", TrackCategory.VIDEO, isAudio = false))
                )
                val activeProj = rawActiveProj.copy(
                    tracks = TimelineEngine.normalizeTrackOrder(rawActiveProj.tracks)
                )
                val isHevcDefault = loadedSettings.defaultExportCodec == VideoCodecOption.H265
                val (hwSupported, hwName) = MediaPipeline.detectHardwareEncoderName(isHevc = isHevcDefault)
                val onnxStatus = OnnxSpeechAndMaskEngine.getStatus(appContext, loadedSettings.selectedTranscriptionModelId)
                val initialExportSettings = MediaPipeline.defaultExportSettingsFor(activeProj, loadedSettings)
                _uiState.update {
                    it.copy(
                        project = activeProj,
                        savedProjects = allProjects,
                        selectedClipIds = emptySet(),
                        hwEncoderSupported = hwSupported,
                        hwEncoderName = hwName,
                        appSettings = loadedSettings,
                        exportSettings = initialExportSettings,
                        onnxStatus = onnxStatus,
                        loadingStatusMessage = "Preparing audio waveforms & preview..."
                    )
                }
                // Keep launch focused on the project list. Media decoding, waveforms, preview
                // rendering and proxy generation start only after the user opens a project.
            } finally {
                _uiState.update {
                    it.copy(
                        isInitializingApp = false,
                        isLoadingProjectMedia = false,
                        loadingStatusMessage = null
                    )
                }
            }
        }
    }

    private fun startAutoSaveLoop() {
        viewModelScope.launch {
            while (isActive) {
                val st = _uiState.value
                val intervalSec = st.appSettings.autoSaveIntervalSec.coerceIn(5, 300)
                delay(intervalSec * 1000L)
                val latest = _uiState.value
                if (latest.appSettings.autoSaveEnabled &&
                    latest.hasUnsavedChanges &&
                    latest.savedProjects.any { it.id == latest.project.id }
                ) {
                    withContext(Dispatchers.IO) {
                        MediaPipeline.saveProject(appContext, latest.project)
                        val all = MediaPipeline.loadAllProjects(appContext)
                        _uiState.update { cur ->
                            cur.copy(savedProjects = all, hasUnsavedChanges = false)
                        }
                    }
                }
            }
        }
    }

    /**
     * Single-flight generation-gated conflated visual render scheduler running on low-priority [videoRenderDispatcher].
     *
     * Paused-only by design: while playing, the graded lane surfaces carry the picture (see
     * `GradedVideoView`), and this scheduler produces the paused still the viewport shows at
     * rest. The still is rendered at the user's Preview Quality ratio (1:1 = full); anything
     * smaller renders through the fast path, which also decodes from the PLAY proxy when
     * proxies are on — exactly what the viewport panel promises.
     */
    private fun startConflatedVideoRenderer() {
        viewModelScope.launch {
            for (req in renderChannel) {
                val state = _uiState.value
                if (state.isPlaying) continue
                val bypassId = if (state.bypassGrade) state.activeGradingClip?.id else null
                val bmp = MediaPipeline.renderCompositeFrame(
                    context = appContext,
                    project = state.project,
                    playheadMs = state.playheadMs,
                    bypassGradeForClipId = bypassId,
                    fastPlaybackMode = state.appSettings.previewQualityRatio != PreviewQualityRatio.RATIO_1_1,
                    previewRatio = state.appSettings.previewQualityRatio,
                    proxyRatio = state.appSettings.proxyRatio
                )
                // Always publish the completed frame. On slower phones a decode can take longer
                // than one playback tick; dropping every frame whose request was superseded makes
                // the preview freeze while audio continues. The conflated channel already bounds
                // queued work to the newest request.
                _previewBitmap.value = bmp
                if (req.computeScopes && state.isColorWorkspaceActive && state.scopeMode != ScopeMode.TIMELINE) {
                    val analyzed = withContext(Dispatchers.Default) {
                        ScopeAnalyzer.analyze(bmp)
                    }
                    _scopeData.value = analyzed
                }
                if (!state.isPlaying) {
                    MediaPipeline.prefetchUpcomingFrames(
                        context = appContext,
                        project = state.project,
                        playheadMs = state.playheadMs,
                        previewRatio = state.appSettings.previewQualityRatio,
                        proxyRatio = state.appSettings.proxyRatio
                    )
                }
            }
        }
    }

    private fun commitProjectMutation(
        recordUndo: Boolean = true,
        fastMode: Boolean = false,
        pruneEmpty: Boolean = true,
        mutate: (GradenProject) -> GradenProject
    ) {
        val current = _uiState.value.project
        val mutated = mutate(current)
        val prunedTracks = if (pruneEmpty) {
            TimelineEngine.pruneEmptyTracks(mutated.tracks, mutated.clips)
        } else {
            mutated.tracks
        }
        val next = mutated.copy(tracks = prunedTracks, updatedAtMs = System.currentTimeMillis())
        if (next == current) return
        if (recordUndo) {
            undoStack.addLast(current)
            if (undoStack.size > 40) undoStack.removeFirst()
            redoStack.clear()
        }
        _uiState.update { state ->
            val validIds = state.selectedClipIds.filter { id -> next.clips.any { it.id == id } }.toSet()
            state.copy(
                project = next,
                selectedClipIds = validIds,
                hasUnsavedChanges = true,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        val st = _uiState.value
        syncPlayerLayers(exact = true)
        requestRenderFrame(
            computeScopes = st.isColorWorkspaceActive && st.scopeMode != ScopeMode.TIMELINE,
            fastMode = fastMode && st.isPlaying
        )
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        val current = _uiState.value.project
        val previous = undoStack.removeLast()
        redoStack.addLast(current)
        _uiState.update {
            it.copy(
                project = previous,
                hasUnsavedChanges = true,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        val st = _uiState.value
        syncPlayerLayers(exact = true)
        requestRenderFrame(computeScopes = st.isColorWorkspaceActive && st.scopeMode != ScopeMode.TIMELINE, fastMode = false)
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        val current = _uiState.value.project
        val restored = redoStack.removeLast()
        undoStack.addLast(current)
        _uiState.update {
            it.copy(
                project = restored,
                hasUnsavedChanges = true,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        val st = _uiState.value
        syncPlayerLayers(exact = true)
        requestRenderFrame(computeScopes = st.isColorWorkspaceActive && st.scopeMode != ScopeMode.TIMELINE, fastMode = false)
    }

    private fun syncPlayerLayers(exact: Boolean, light: Boolean = false, transportPlaying: Boolean = _uiState.value.isPlaying) {
        val state = _uiState.value
        layerEngine.sync(
            project = state.project,
            playheadMs = state.playheadMs,
            playing = transportPlaying && clockRunning,
            exact = exact,
            light = light,
            soloClipId = state.soloAuditionClipId
        )
    }

    fun onDisplayFrame(frameTimeNanos: Long) {
        if (!_uiState.value.isPlaying) return
        val now = if (frameTimeNanos > 0L) frameTimeNanos / 1_000_000L else SystemClock.elapsedRealtime()
        val dt = if (lastDisplayFrameMs == 0L) 0L else (now - lastDisplayFrameMs).coerceIn(0L, 250L)
        lastDisplayFrameMs = now
        val state = _uiState.value
        if (!state.isPlaying) return
        val total = state.project.totalDurationMs.coerceAtLeast(1L)
        var justStartedClock = false
        val nextMs = if (!clockRunning) {
            if (layerEngine.readyFor(state.project, state.playheadMs) || now >= playbackHoldUntilMs) {
                clockRunning = true
                justStartedClock = true
            }
            state.playheadMs
        } else {
            (state.playheadMs + dt).coerceAtMost(total)
        }
        if (nextMs != state.playheadMs) _uiState.update { it.copy(playheadMs = nextMs) }
        if (nextMs >= total && clockRunning) {
            pause()
            return
        }
        syncPlayerLayers(exact = justStartedClock)
    }

    fun togglePlayPause() {
        if (_uiState.value.isPlaying) pause() else play()
    }

    private fun play() {
        playbackJob?.cancel()
        pendingReanchorMs = null
        val total = _uiState.value.project.totalDurationMs.coerceAtLeast(1000L)
        if (_uiState.value.playheadMs >= total) {
            _uiState.update { it.copy(playheadMs = 0L) }
        }
        // Prepare every lane paused at the playhead first (Graden's ready barrier). The
        // display clock flips isPlaying and starts the players together once they are READY;
        // starting the players here while the clock is held makes them run ahead and freeze.
        clockRunning = false
        lastDisplayFrameMs = SystemClock.elapsedRealtime()
        playbackHoldUntilMs = SystemClock.elapsedRealtime() + 1000L
        // Paused prepare: loads/seeks every lane at the playhead without starting transport.
        syncPlayerLayers(exact = true)
        _uiState.update { it.copy(isPlaying = true) }
    }

    fun pause() {
        playbackJob?.cancel()
        pendingReanchorMs = null
        clockRunning = false
        layerEngine.pauseAll()
        _uiState.update { it.copy(isPlaying = false) }
        syncPlayerLayers(exact = true)
        requestRenderFrame(computeScopes = _uiState.value.scopeMode != ScopeMode.TIMELINE, fastMode = false)
    }

    fun hearClipAudition(clipId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        if (_uiState.value.isPlaying) {
            pause()
            return
        }
        val curPlayhead = _uiState.value.playheadMs
        if (curPlayhead < clip.startTimeMs || curPlayhead >= clip.endTimeMs - 120L) {
            _uiState.update { it.copy(playheadMs = clip.startTimeMs) }
        }
        play()
    }

    fun setSoloAudition(solo: Boolean) {
        val clipId = _uiState.value.selectedClipId
        _uiState.update { state ->
            state.copy(soloAuditionClipId = if (solo && clipId != null) clipId else null)
        }
        val st = _uiState.value
        syncPlayerLayers(exact = true)
    }

    fun seekTo(ms: Long, fastMode: Boolean = true) {
        val maxMs = _uiState.value.project.totalDurationMs.coerceAtLeast(1000L)
        val clamped = ms.coerceIn(0L, maxMs)
        if (clamped == _uiState.value.playheadMs) return
        _uiState.update { it.copy(playheadMs = clamped) }
        val st = _uiState.value
        seekEpoch++
        pendingReanchorMs = clamped
        syncPlayerLayers(exact = true, light = !st.isPlaying)
        requestRenderFrame(computeScopes = st.scopeMode != ScopeMode.TIMELINE, fastMode = false)
    }

    fun stepFrames(deltaFrames: Int) {
        pause()
        val fps = _uiState.value.project.fps.coerceAtLeast(1)
        val frameMs = (1000L / fps).coerceAtLeast(16L)
        seekTo(_uiState.value.playheadMs + deltaFrames * frameMs, fastMode = false)
    }

    fun jumpToStart() {
        pause()
        seekTo(0L, fastMode = false)
    }

    fun jumpToEnd() {
        pause()
        seekTo(_uiState.value.project.totalDurationMs, fastMode = false)
    }

    fun selectClip(clipId: String?, additive: Boolean = false) {
        _uiState.update { state ->
            if (clipId == null) {
                state.copy(
                    selectedClipIds = emptySet(),
                    isMultiSelectMode = false,
                    contextMenuClipId = null,
                    activeInspectorTab = ActiveInspectorTab.NONE,
                    selectedEffectId = null,
                    soloAuditionClipId = null,
                    isPickingChromaColor = false
                )
            } else if (additive || state.isMultiSelectMode) {
                val nextIds = if (clipId in state.selectedClipIds) {
                    state.selectedClipIds - clipId
                } else {
                    state.selectedClipIds + clipId
                }
                state.copy(
                    selectedClipIds = nextIds,
                    activeInspectorTab = if (nextIds.isEmpty()) ActiveInspectorTab.NONE else state.activeInspectorTab,
                    isPickingChromaColor = false
                )
            } else {
                val clip = state.project.clips.firstOrNull { it.id == clipId }
                val adjustedTab = when {
                    clip == null -> ActiveInspectorTab.NONE
                    clip.type == MediaType.AUDIO && (
                        state.activeInspectorTab == ActiveInspectorTab.TRANSFORM ||
                            state.activeInspectorTab == ActiveInspectorTab.KEYFRAMES
                        ) -> ActiveInspectorTab.AUDIO_MIX
                    clip.type != MediaType.AUDIO && state.activeInspectorTab == ActiveInspectorTab.AUDIO_MIX ->
                        ActiveInspectorTab.EFFECTS
                    else -> state.activeInspectorTab
                }
                state.copy(
                    selectedClipIds = setOf(clipId),
                    activeInspectorTab = adjustedTab,
                    selectedEffectId = null,
                    isPickingChromaColor = false,
                    soloAuditionClipId = if (state.soloAuditionClipId != null) clipId else null
                )
            }
        }
    }

    fun toggleMultiSelectMode() {
        _uiState.update { state ->
            val next = !state.isMultiSelectMode
            state.copy(
                isMultiSelectMode = next,
                statusToast = if (next) "Multi-select enabled: tap clips to group transform" else null
            )
        }
    }

    fun toggleClipInMultiSelect(clipId: String) {
        _uiState.update { state ->
            val nextIds = if (clipId in state.selectedClipIds) {
                state.selectedClipIds - clipId
            } else {
                state.selectedClipIds + clipId
            }
            state.copy(
                selectedClipIds = nextIds,
                isMultiSelectMode = nextIds.size > 1,
                contextMenuClipId = null
            )
        }
    }

    fun hitTestAndSelectAt(tapX: Float, tapY: Float, canvasWidth: Float, canvasHeight: Float) {
        val state = _uiState.value
        val hit = TransformMath.hitTestClips(
            tracks = state.project.tracks,
            clips = state.project.clips,
            playheadMs = state.playheadMs,
            tapX = tapX,
            tapY = tapY,
            canvasWidth = canvasWidth,
            canvasHeight = canvasHeight
        )
        if (hit != null) {
            selectClip(hit.id, additive = state.isMultiSelectMode)
        } else if (!state.isMultiSelectMode) {
            selectClip(null)
        }
    }

    fun openClipContextMenu(clipId: String) {
        _uiState.update { state ->
            val nextIds = if (clipId in state.selectedClipIds) state.selectedClipIds else setOf(clipId)
            state.copy(selectedClipIds = nextIds, contextMenuClipId = clipId)
        }
    }

    fun dismissClipContextMenu() {
        _uiState.update { it.copy(contextMenuClipId = null) }
    }

    fun setActiveInspectorTab(tab: ActiveInspectorTab) {
        _uiState.update { state ->
            val nextTab = if (state.activeInspectorTab == tab && tab != ActiveInspectorTab.NONE) {
                ActiveInspectorTab.NONE
            } else {
                tab
            }
            state.copy(
                activeInspectorTab = nextTab,
                selectedEffectId = null,
                isPickingChromaColor = false
            )
        }
    }

    fun closeInspectorTab() {
        _uiState.update {
            it.copy(
                activeInspectorTab = ActiveInspectorTab.NONE,
                selectedEffectId = null,
                isPickingChromaColor = false
            )
        }
    }

    fun setAudioInspectorSubTab(subTab: AudioInspectorSubTab) {
        _uiState.update { it.copy(audioInspectorSubTab = subTab, selectedEffectId = null) }
    }

    fun toggleEffectsGridMode() {
        _uiState.update { it.copy(isEffectsGridMode = !it.isEffectsGridMode) }
    }

    fun toggleSnap() {
        _uiState.update { state ->
            val next = !state.isSnapEnabled
            state.copy(
                isSnapEnabled = next,
                snapGuideMs = null,
                statusToast = if (next) "Magnetic snap ON" else "Magnetic snap OFF"
            )
        }
    }

    fun setShowTrackTypeChooser(show: Boolean) {
        _uiState.update { it.copy(showTrackTypeChooser = show) }
    }

    fun toggleKeyframePanel() {
        setActiveInspectorTab(ActiveInspectorTab.KEYFRAMES)
    }

    fun toggleEffectsPanel() {
        val clip = _uiState.value.selectedClip
        val tab = if (clip?.type == MediaType.AUDIO) ActiveInspectorTab.AUDIO_MIX else ActiveInspectorTab.EFFECTS
        setActiveInspectorTab(tab)
    }

    fun selectEffect(effectId: String?) {
        _uiState.update { it.copy(selectedEffectId = effectId, isPickingChromaColor = false) }
    }

    fun toggleAutoKeyframe() {
        _uiState.update { state ->
            val next = !state.autoKeyframeEnabled
            state.copy(
                autoKeyframeEnabled = next,
                statusToast = if (next) "Auto Keyframe ON" else "Auto Keyframe OFF"
            )
        }
    }

    fun toggleLayoutFlip() {
        _uiState.update { it.copy(isLayoutFlipped = !it.isLayoutFlipped) }
    }

    fun setShowNewProjectDialog(show: Boolean) {
        _uiState.update { it.copy(showNewProjectDialog = show) }
    }

    fun setTimelineZoom(pxPerSec: Float) {
        _uiState.update { it.copy(timelineZoomPxPerSec = pxPerSec.coerceIn(12f, 360f)) }
    }

    fun setMediaFilter(filter: MediaFilter) {
        _uiState.update { it.copy(mediaFilter = filter) }
    }

    fun setColorWorkspaceActive(active: Boolean) {
        if (_uiState.value.isColorWorkspaceActive == active) return
        _uiState.update { it.copy(isColorWorkspaceActive = active) }
        if (active && _uiState.value.scopeMode != ScopeMode.TIMELINE) {
            requestRenderFrame(computeScopes = true, fastMode = false)
        }
    }

    fun setScopeMode(mode: ScopeMode) {
        _uiState.update { it.copy(scopeMode = mode) }
        if (mode != ScopeMode.TIMELINE && _uiState.value.isColorWorkspaceActive) {
            requestRenderFrame(computeScopes = true, fastMode = false)
        }
    }

    fun setColorSubTab(tab: ColorSubTab) {
        _uiState.update { it.copy(colorSubTab = tab) }
    }

    fun toggleBypassGrade() {
        _uiState.update { it.copy(bypassGrade = !it.bypassGrade) }
        val st = _uiState.value
        requestRenderFrame(computeScopes = st.isColorWorkspaceActive && st.scopeMode != ScopeMode.TIMELINE, fastMode = false)
    }

    fun toggleFullscreenPreview() {
        _uiState.update { it.copy(isFullscreenPreview = !it.isFullscreenPreview) }
    }

    fun setShowMediaSheet(show: Boolean) {
        _uiState.update { it.copy(showMediaSheet = show) }
    }

    fun toggleSideMediaPanel() {
        _uiState.update { it.copy(showSideMediaPanel = !it.showSideMediaPanel) }
    }

    fun setShowProjectsSheet(show: Boolean) {
        _uiState.update { it.copy(showProjectsSheet = show) }
    }

    fun setShowInfoSheet(show: Boolean) {
        _uiState.update { it.copy(showInfoSheet = show) }
    }

    fun openTextDialog(asCaption: Boolean = false, editClipId: String? = null) {
        _uiState.update {
            it.copy(
                showTextDialog = true,
                textDialogAsCaption = asCaption,
                editingTextClipId = editClipId
            )
        }
    }

    fun setShowTextDialog(show: Boolean) {
        _uiState.update { it.copy(showTextDialog = show, editingTextClipId = null) }
    }

    fun clearToast() {
        _uiState.update { it.copy(statusToast = null) }
    }

    fun toggleProxyMode() {
        commitProjectMutation(recordUndo = false, pruneEmpty = false) { proj ->
            proj.copy(proxyEnabled = !proj.proxyEnabled)
        }
    }

    fun toggleHdrMode() {
        commitProjectMutation(recordUndo = false, pruneEmpty = false) { proj ->
            proj.copy(isHdr = !proj.isHdr)
        }
    }

    fun setShowSettingsDialog(show: Boolean) {
        _uiState.update { it.copy(showSettingsDialog = show) }
    }

    fun updateProxyRatio(ratio: PreviewQualityRatio) {
        val nextSettings = _uiState.value.appSettings.copy(proxyRatio = ratio)
        _uiState.update { it.copy(appSettings = nextSettings, statusToast = "Proxy ratio set to ${ratio.label}") }
        MediaPipeline.saveSettings(appContext, nextSettings)
        // The new size is a new file name: re-enqueue so PLAY proxies rebuild at the chosen
        // size (the old size keeps serving playback until the new one lands).
        ensureProxyVideosForProject()
        requestRenderFrame(computeScopes = false, fastMode = false)
    }

    fun updatePreviewQualityRatio(ratio: PreviewQualityRatio) {
        val nextSettings = _uiState.value.appSettings.copy(previewQualityRatio = ratio)
        _uiState.update { it.copy(appSettings = nextSettings, statusToast = "Preview quality set to ${ratio.label}") }
        MediaPipeline.saveSettings(appContext, nextSettings)
        requestRenderFrame(computeScopes = false, fastMode = false)
    }

    fun updateCustomProjectsDir(treeUri: Uri?) {
        val label = if (treeUri != null) MediaPipeline.resolveTreeDisplayName(appContext, treeUri) else "App Storage (Private)"
        val nextSettings = _uiState.value.appSettings.copy(
            customProjectsTreeUri = treeUri?.toString(),
            customProjectsPathLabel = label
        )
        MediaPipeline.saveSettings(appContext, nextSettings)
        _uiState.update { it.copy(appSettings = nextSettings, statusToast = "Projects folder: $label") }
    }

    fun updateCustomExportsDir(treeUri: Uri?) {
        val label = if (treeUri != null) MediaPipeline.resolveTreeDisplayName(appContext, treeUri) else "Movies / Cut Weaver"
        val nextSettings = _uiState.value.appSettings.copy(
            customExportsTreeUri = treeUri?.toString(),
            customExportsPathLabel = label
        )
        MediaPipeline.saveSettings(appContext, nextSettings)
        _uiState.update { it.copy(appSettings = nextSettings, statusToast = "Exports folder: $label") }
    }

    fun setAutoSaveEnabled(enabled: Boolean) {
        val nextSettings = _uiState.value.appSettings.copy(autoSaveEnabled = enabled)
        MediaPipeline.saveSettings(appContext, nextSettings)
        _uiState.update {
            it.copy(
                appSettings = nextSettings,
                statusToast = if (enabled) "Auto-save enabled (${nextSettings.autoSaveIntervalSec}s)" else "Auto-save paused"
            )
        }
    }

    fun setAutoSaveIntervalSec(seconds: Int) {
        val clamped = seconds.coerceIn(5, 300)
        val nextSettings = _uiState.value.appSettings.copy(autoSaveIntervalSec = clamped)
        MediaPipeline.saveSettings(appContext, nextSettings)
        _uiState.update {
            it.copy(appSettings = nextSettings, statusToast = "Auto-save interval: ${clamped}s")
        }
    }

    fun setDefaultImageDuration(durationMs: Long) {
        val clamped = durationMs.coerceIn(500L, 120_000L)
        val nextSettings = _uiState.value.appSettings.copy(defaultImageDurationMs = clamped)
        MediaPipeline.saveSettings(appContext, nextSettings)
        val secLabel = String.format("%.1fs", clamped / 1000f)
        _uiState.update {
            it.copy(appSettings = nextSettings, statusToast = "Default photo duration: $secLabel")
        }
    }

    fun selectTranscriptionModel(modelId: String) {
        val nextSettings = _uiState.value.appSettings.copy(selectedTranscriptionModelId = modelId)
        MediaPipeline.saveSettings(appContext, nextSettings)
        val status = OnnxSpeechAndMaskEngine.getStatus(appContext, modelId)
        val spec = OnnxSpeechAndMaskEngine.specForId(modelId)
        _uiState.update {
            it.copy(
                appSettings = nextSettings,
                onnxStatus = status,
                statusToast = "Active AI model: ${spec.displayName}"
            )
        }
    }

    fun setConvertMediaToEditFriendly(enabled: Boolean) {
        val nextSettings = _uiState.value.appSettings.copy(convertMediaToEditFriendly = enabled)
        MediaPipeline.saveSettings(appContext, nextSettings)
        _uiState.update {
            it.copy(
                appSettings = nextSettings,
                statusToast = if (enabled) "Edit-Friendly conversion enabled on import" else "Direct original video import enabled"
            )
        }
    }


    fun updateDefaultExportSettings(
        format: ExportFormat = _uiState.value.appSettings.defaultExportFormat,
        codec: VideoCodecOption = _uiState.value.appSettings.defaultExportCodec,
        resolution: ResolutionPreset = _uiState.value.appSettings.defaultExportResolution,
        fps: Int = _uiState.value.appSettings.defaultExportFps,
        masterTarget: MasterPlatformTarget = _uiState.value.appSettings.defaultMasterPlatformTarget,
        normalizeAudio: Boolean = _uiState.value.appSettings.defaultNormalizeAudio
    ) {
        val nextSettings = _uiState.value.appSettings.copy(
            defaultExportFormat = format,
            defaultExportCodec = codec,
            defaultExportResolution = resolution,
            defaultExportFps = fps.coerceIn(15, 120),
            defaultMasterPlatformTarget = masterTarget,
            defaultNormalizeAudio = normalizeAudio
        )
        MediaPipeline.saveSettings(appContext, nextSettings)
        val (hwSupported, hwName) = MediaPipeline.detectHardwareEncoderName(isHevc = codec == VideoCodecOption.H265)
        val syncedExport = MediaPipeline.defaultExportSettingsFor(_uiState.value.project, nextSettings)
        _uiState.update {
            it.copy(
                appSettings = nextSettings,
                exportSettings = syncedExport,
                hwEncoderSupported = hwSupported,
                hwEncoderName = hwName,
                statusToast = "Saved default export profile"
            )
        }
    }

    fun setShowCaptionChooserDialog(show: Boolean) {
        _uiState.update { it.copy(showCaptionChooserDialog = show) }
    }

    fun openTranscribeDialog(targetClipId: String? = null) {
        _uiState.update {
            it.copy(
                showCaptionChooserDialog = false,
                showTranscribeDialog = true,
                transcribeTargetClipId = targetClipId
            )
        }
    }

    fun dismissTranscribeDialog() {
        _uiState.update { it.copy(showTranscribeDialog = false, transcribeTargetClipId = null) }
    }

    fun openAiToolsDialog(clipId: String) {
        _uiState.update {
            it.copy(
                aiToolsTargetClipId = clipId,
                contextMenuClipId = null,
                selectedClipIds = setOf(clipId)
            )
        }
    }

    fun dismissAiToolsDialog() {
        _uiState.update { it.copy(aiToolsTargetClipId = null) }
    }

    fun openCutSilenceDialog(clipId: String) {
        val currentSettings = _uiState.value.cutSilenceSettings
        _uiState.update {
            it.copy(
                aiToolsTargetClipId = null,
                contextMenuClipId = null,
                selectedClipIds = setOf(clipId),
                showCutSilenceDialog = true,
                cutSilenceAnalysis = null,
                isAnalyzingSilence = true
            )
        }
        scanClipSilence(clipId, currentSettings, debounceMs = 0L)
    }

    fun dismissCutSilenceDialog() {
        silenceScanJob?.cancel()
        _uiState.update {
            it.copy(
                showCutSilenceDialog = false,
                cutSilenceAnalysis = null,
                isAnalyzingSilence = false
            )
        }
    }

    fun updateCutSilenceSettings(settings: CutSilenceSettings) {
        val clipId = _uiState.value.selectedClipId ?: return
        _uiState.update {
            it.copy(
                cutSilenceSettings = settings,
                isAnalyzingSilence = true
            )
        }
        scanClipSilence(clipId, settings, debounceMs = 110L)
    }

    private fun scanClipSilence(clipId: String, settings: CutSilenceSettings, debounceMs: Long) {
        silenceScanJob?.cancel()
        silenceScanJob = viewModelScope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId }
            if (clip == null) {
                _uiState.update { it.copy(isAnalyzingSilence = false, cutSilenceAnalysis = null) }
                return@launch
            }
            val analysis = withContext(Dispatchers.IO) {
                val srcSpanMs = (clip.durationMs * clip.speed).toLong().coerceAtLeast(250L)
                val pcm = if (clip.uriString.isNotBlank()) {
                    OnnxSpeechAndMaskEngine.extractMono16kAudio(
                        context = appContext,
                        uriString = clip.uriString,
                        trimStartMs = clip.trimStartMs,
                        durationMs = srcSpanMs
                    )
                } else {
                    FloatArray(0)
                }
                if (pcm.isNotEmpty()) {
                    TimelineEngine.analyzeSilenceFromMono16kPcm(
                        samples = pcm,
                        sampleRate = 16000,
                        settings = settings
                    )
                } else {
                    val peaks = clip.waveformPeaks.ifEmpty {
                        if (clip.uriString.isNotBlank()) {
                            AudioWaveformExtractor.extractPeaks(
                                uriString = clip.uriString,
                                durationMsHint = clip.sourceDurationMs.coerceAtLeast(clip.durationMs),
                                context = appContext
                            )
                        } else emptyList()
                    }
                    TimelineEngine.analyzeSilenceFromPeaks(
                        peaks = peaks,
                        clipDurationMs = clip.durationMs,
                        settings = settings
                    )
                }
            }
            _uiState.update { st ->
                if (st.showCutSilenceDialog && st.selectedClipId == clipId) {
                    st.copy(cutSilenceAnalysis = analysis, isAnalyzingSilence = false)
                } else st
            }
        }
    }

    fun applyCutSilentSpace() {
        val state = _uiState.value
        val clip = state.selectedClip ?: return
        val analysis = state.cutSilenceAnalysis ?: return
        val settings = state.cutSilenceSettings
        if (analysis.silenceSpans.isEmpty() || analysis.totalRemovedMs < 120L) {
            _uiState.update {
                it.copy(
                    showCutSilenceDialog = false,
                    statusToast = "No silent gaps met the threshold in ${clip.name}"
                )
            }
            return
        }
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            val nextClips = TimelineEngine.applySilenceCutToClip(
                tracks = proj.tracks,
                clips = proj.clips,
                clipId = clip.id,
                analysis = analysis,
                rippleClose = settings.rippleClose
            )
            proj.copy(clips = nextClips)
        }
        _uiState.update {
            it.copy(
                showCutSilenceDialog = false,
                cutSilenceAnalysis = null,
                isAnalyzingSilence = false,
                statusToast = "Cut ${analysis.silenceSpans.size} silent gap${if (analysis.silenceSpans.size == 1) "" else "s"} (${formatDurationShort(analysis.totalRemovedMs)} removed)"
            )
        }
        refreshMissingThumbnails()
    }

    fun triggerPlaceholderAiTool(toolName: String) {
        _uiState.update {
            it.copy(
                aiToolsTargetClipId = null,
                statusToast = "$toolName is coming soon"
            )
        }
    }

    fun applyAiBackgroundBlur(clipId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        if (clip.type == MediaType.AUDIO) {
            _uiState.update {
                it.copy(
                    aiToolsTargetClipId = null,
                    statusToast = "Background blur applies to video or image clips"
                )
            }
            return
        }
        val dur = clip.durationMs.coerceAtLeast(400L)
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else {
                    val updatedMasks = if (c.masks.any { it.type == MaskType.MAGIC_AI && it.scope == MaskScope.ISOLATE_EFFECTS }) {
                        c.masks.map { m ->
                            if (m.type == MaskType.MAGIC_AI && m.scope == MaskScope.ISOLATE_EFFECTS) {
                                m.copy(enabled = true, inverted = true, feather = 0.28f, rangeStartMs = 0L, rangeEndMs = dur)
                            } else m
                        }
                    } else {
                        c.masks + ClipMask(
                            type = MaskType.MAGIC_AI,
                            enabled = true,
                            scope = MaskScope.ISOLATE_EFFECTS,
                            inverted = true,
                            feather = 0.28f,
                            rangeStartMs = 0L,
                            rangeEndMs = dur
                        )
                    }
                    val updatedEffects = if (c.effects.any { it.type == EffectType.DRIFT_BLUR }) {
                        c.effects.map { e ->
                            if (e.type == EffectType.DRIFT_BLUR) {
                                e.copy(enabled = true, intensity = 0.68f, presetName = "Portrait Bokeh")
                            } else e
                        }
                    } else {
                        c.effects + ClipEffect(
                            type = EffectType.DRIFT_BLUR,
                            enabled = true,
                            intensity = 0.68f,
                            secondaryParam = 0.45f,
                            tertiaryParam = 0.35f,
                            presetName = "Portrait Bokeh",
                            rangeStartMs = 0L,
                            rangeEndMs = dur
                        )
                    }
                    c.copy(masks = updatedMasks, effects = updatedEffects)
                }
            })
        }
        _uiState.update {
            it.copy(
                aiToolsTargetClipId = null,
                selectedClipIds = setOf(clipId),
                activeInspectorTab = ActiveInspectorTab.MASKS,
                statusToast = "Applied AI Auto Background Blur"
            )
        }
    }

    private suspend fun prepareProjectMediaAndPreview(proj: GradenProject) {
        extractMissingWaveformsForProject(proj)
        val audioUris = proj.clips
            .filter { (it.type == MediaType.AUDIO || it.type == MediaType.VIDEO) && it.uriString.isNotBlank() }
            .map { it.uriString }
        val state = _uiState.value
        val bypassId = if (state.bypassGrade) state.activeGradingClip?.id else null
        val initBmp = MediaPipeline.renderCompositeFrame(
            context = appContext,
            project = _uiState.value.project,
            playheadMs = _uiState.value.playheadMs,
            bypassGradeForClipId = bypassId,
            fastPlaybackMode = false,
            previewRatio = state.appSettings.previewQualityRatio,
            proxyRatio = state.appSettings.proxyRatio
        )
        _previewBitmap.value = initBmp
        requestRenderFrame(
            computeScopes = state.isColorWorkspaceActive && state.scopeMode != ScopeMode.TIMELINE,
            fastMode = false
        )
    }

    private fun prefetchAudioForProject(proj: GradenProject) {
        val uris = proj.clips
            .filter { (it.type == MediaType.AUDIO || it.type == MediaType.VIDEO) && it.uriString.isNotBlank() }
            .map { it.uriString }
        audioEngine.prefetchAudioUris(uris)
    }

    fun requestMatchAudioClip(clipId: String?) {
        _uiState.update { it.copy(audioMatchSourceClipId = clipId, contextMenuClipId = null) }
    }

    fun matchAudioClipToReference(audioClipId: String, referenceClipId: String) {
        val state = _uiState.value
        val audioClip = state.project.clips.firstOrNull { it.id == audioClipId } ?: return
        val refClip = state.project.clips.firstOrNull { it.id == referenceClipId } ?: return
        _uiState.update {
            it.copy(
                audioMatchSourceClipId = null,
                isProcessingAiTask = true,
                statusToast = "Matching ${audioClip.name} waveform..."
            )
        }
        viewModelScope.launch {
            val match = AudioMatcherEngine.matchAudioClipToReference(appContext, audioClip, refClip)
            val targetIdx = _uiState.value.project.tracks.indexOfFirst { it.id == audioClip.trackId }
            commitProjectMutation { proj ->
                val (nextTracks, nextClips) = TimelineEngine.moveClipWithAutoTrack(
                    tracks = proj.tracks,
                    clips = proj.clips,
                    clipId = audioClipId,
                    desiredStartMs = match.targetStartMs,
                    targetTrackSlotIndex = if (targetIdx >= 0) targetIdx else proj.tracks.lastIndex
                )
                proj.copy(tracks = nextTracks, clips = nextClips)
            }
            val pct = (match.confidence * 100f).toInt().coerceIn(0, 100)
            val sign = if (match.offsetMs >= 0L) "+${match.offsetMs}" else "${match.offsetMs}"
            _uiState.update {
                it.copy(
                    isProcessingAiTask = false,
                    selectedClipIds = setOf(audioClipId),
                    statusToast = "Synced ${audioClip.name} (${sign}ms · ${pct}% match)"
                )
            }
        }
    }

    private fun ensureTrackForCategory(
        tracks: List<TimelineTrack>,
        category: TrackCategory,
        preferTop: Boolean = false
    ): Pair<List<TimelineTrack>, TimelineTrack> {
        val existing = if (preferTop) tracks.firstOrNull { it.category == category }
        else tracks.lastOrNull { it.category == category }
        if (existing != null) return tracks to existing

        val created = TimelineEngine.createTrackForCategory(tracks, category)
        val updated = when (category) {
            TrackCategory.AUDIO -> tracks + created
            TrackCategory.TEXT, TrackCategory.SHAPE -> listOf(created) + tracks
            TrackCategory.VIDEO -> {
                val firstAudio = tracks.indexOfFirst { it.isAudio }
                if (firstAudio >= 0) tracks.toMutableList().apply { add(firstAudio, created) }
                else tracks + created
            }
        }
        return updated to created
    }

    fun importMediaUris(uris: List<Uri>, forcedType: MediaType? = null, addToTimeline: Boolean = true) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val settings = _uiState.value.appSettings
            _uiState.update {
                it.copy(
                    isImportingMedia = true,
                    importProgressMessage = "Importing 1/${uris.size}..."
                )
            }
            val imported = mutableListOf<MediaAsset>()
            try {
                uris.forEachIndexed { idx, uri ->
                    // "Convert to edit-friendly" now means: also keep a seekable stream copy.
                    val prefix = if (settings.convertMediaToEditFriendly) "Optimizing" else "Importing"
                    _uiState.update {
                        it.copy(importProgressMessage = "$prefix ${idx + 1}/${uris.size}...")
                    }
                    val importedAsset = MediaPipeline.importMediaUri(appContext, uri, forcedType, settings)
                    if (importedAsset != null) {
                        // Profile the playback tier now (one short decode on IO): it selects the
                        // PLAY proxy size and is recorded on the asset for every later open.
                        val tiered = if (importedAsset.type == MediaType.VIDEO) {
                            withContext(Dispatchers.IO) {
                                val tier = runCatching {
                                    DeviceProfiler.profile(
                                        appContext,
                                        Uri.parse(importedAsset.uriString),
                                        importedAsset
                                    ).tier
                                }.getOrDefault(DeviceProfiler.TIER_540)
                                importedAsset.copy(tier = tier)
                            }
                        } else importedAsset
                        imported.add(tiered)
                    }
                }
                if (imported.isEmpty()) {
                    _uiState.update { it.copy(statusToast = "Could not import selected media.") }
                    return@launch
                }
                commitProjectMutation { proj ->
                    val updatedAssets = imported + proj.assets
                    if (!addToTimeline || imported.size > 1) {
                        proj.copy(assets = updatedAssets)
                    } else {
                        val asset = imported.first()
                        val (nextTracks, nextClips, _) = insertAssetAtTime(
                            tracks = proj.tracks,
                            clips = proj.clips,
                            asset = asset,
                            desiredStartMs = _uiState.value.playheadMs,
                            explicitTrackId = null
                        )
                        proj.copy(assets = updatedAssets, tracks = nextTracks, clips = nextClips)
                    }
                }
                _uiState.update { it.copy(importProgressMessage = "Preparing audio waveforms & playback...") }
                extractMissingWaveformsForProject(_uiState.value.project)
                val importedAudioUris = imported
                    .filter { (it.type == MediaType.AUDIO || it.hasAudio) && it.uriString.isNotBlank() }
                    .map { it.uriString }
                refreshMissingThumbnails()
                sessionImportedAssetIds.addAll(imported.map { it.id })
                ensureProxyVideosForProject(imported.filter { it.type == MediaType.VIDEO })
                _uiState.update {
                    it.copy(
                        showMediaSheet = false,
                        statusToast = if (imported.size > 1) {
                            "Imported ${imported.size} files to Media Bin"
                        } else {
                            "Imported ${imported.first().name}"
                        }
                    )
                }
            } finally {
                _uiState.update {
                    it.copy(isImportingMedia = false, importProgressMessage = null)
                }
            }
        }
    }

    fun deleteMediaAssets(assetIds: Set<String>) {
        if (assetIds.isEmpty()) return
        val projBefore = _uiState.value.project
        val deletedAssets = projBefore.assets.filter { it.id in assetIds }
        if (deletedAssets.isEmpty()) return

        // Stop any proxy work for the deleted assets and remove their proxy files.
        proxyBuilder.cancel(deletedAssets.map { it.id }.toSet())
        viewModelScope.launch(Dispatchers.IO) {
            val dir = ProxyStore.dir(appContext.filesDir)
            deletedAssets.forEach { ProxyStore.deleteFor(dir, it.id, it.durationMs) }
        }

        commitProjectMutation(pruneEmpty = false) { proj ->
            proj.copy(assets = proj.assets.filterNot { it.id in assetIds })
        }

        // Safely clean up orphaned internal media/proxy/thumb files not referenced by any remaining clip or project
        viewModelScope.launch(Dispatchers.IO) {
            val allProj = MediaPipeline.loadAllProjects(appContext) + _uiState.value.project
            val referencedPaths = HashSet<String>()
            for (p in allProj) {
                for (a in p.assets) {
                    Uri.parse(a.uriString).path?.let(referencedPaths::add)
                    a.thumbnailPath?.let(referencedPaths::add)
                    a.proxyPath?.let(referencedPaths::add)
                    a.proxyVideoPath?.let { Uri.parse(it).path?.let(referencedPaths::add) }
                }
                for (c in p.clips) {
                    Uri.parse(c.uriString).path?.let(referencedPaths::add)
                    c.proxyUriString?.let { Uri.parse(it).path?.let(referencedPaths::add) }
                    referencedPaths.addAll(c.thumbnailPaths)
                }
            }
            for (dead in deletedAssets) {
                listOfNotNull(
                    Uri.parse(dead.uriString).path,
                    dead.thumbnailPath,
                    dead.proxyPath,
                    dead.proxyVideoPath?.let { Uri.parse(it).path }
                ).forEach { p ->
                    if (p !in referencedPaths && (p.contains("/graden_media/") || p.contains("/graden_thumbs/") || p.contains("/graden_proxies/"))) {
                        runCatching { File(p).delete() }
                    }
                }
            }
        }

        _uiState.update {
            it.copy(statusToast = "Deleted ${deletedAssets.size} item${if (deletedAssets.size > 1) "s" else ""} from Media Bin")
        }
    }

    fun createMediaFolder(name: String) {
        val clean = name.trim()
        if (clean.isBlank()) return
        val folder = MediaFolder(name = clean)
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(mediaFolders = proj.mediaFolders + folder)
        }
        _uiState.update { it.copy(statusToast = "Created folder \"$clean\"") }
    }

    fun deleteMediaFolder(folderId: String) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(
                mediaFolders = proj.mediaFolders.filterNot { it.id == folderId },
                assets = proj.assets.map { a -> if (a.folderId == folderId) a.copy(folderId = null) else a }
            )
        }
        _uiState.update { it.copy(statusToast = "Removed folder (files moved to Root)") }
    }

    fun moveMediaAssetsToFolder(assetIds: Set<String>, folderId: String?) {
        if (assetIds.isEmpty()) return
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(assets = proj.assets.map { a ->
                if (a.id in assetIds) a.copy(folderId = folderId) else a
            })
        }
        val destName = _uiState.value.project.mediaFolders.firstOrNull { it.id == folderId }?.name ?: "Root"
        _uiState.update {
            it.copy(statusToast = "Moved ${assetIds.size} item${if (assetIds.size > 1) "s" else ""} to $destName")
        }
    }

    /**
     * Queues every proxy the project still needs (SCRUB + PLAY per video). The builder reports
     * proxies that already exist on disk immediately, so this is cheap on every open. Imported
     * assets are profiled for their playback tier first (one short decode each, off main).
     *
     * Scope is deliberately narrow: only assets actually on the timeline, plus assets imported
     * during this app session. Media sitting unused in the bin is not optimized until it is
     * placed on the timeline (or re-imported), which keeps proxy work off files the user may
     * never use.
     */
    private fun ensureProxyVideosForProject(targetAssets: List<MediaAsset>? = null) {
        val project = _uiState.value.project
        val timelineAssetIds = project.clips.map { it.assetId }.toSet()
        val scoped = (targetAssets ?: project.assets.filter {
            it.id in timelineAssetIds || it.id in sessionImportedAssetIds
        })
        val candidates = scoped
            .filter { it.type == MediaType.VIDEO && it.uriString.isNotBlank() }
        if (candidates.isEmpty()) return
        val known = _uiState.value.project.assets.associateBy { it.id }
        val dir = ProxyStore.dir(appContext.filesDir)
        val seekableOnImport = _uiState.value.appSettings.convertMediaToEditFriendly
        for (asset in candidates) {
            val current = known[asset.id] ?: asset
            val side = DeviceProfiler.proxyShortSide(current.tier)
            if (ProxyStore.existing(dir, current.id, current.durationMs, ProxyStore.Kind.PLAY, side) == null &&
                proxyBuilder.isGivenUp(current.id, current.durationMs, ProxyStore.Kind.PLAY, side)
            ) continue
            proxyBuilder.enqueue(current, clipByClip = targetAssets != null)
            // "Convert to edit-friendly" now means: also keep a seekable stream copy, built on
            // demand for assets whose original cannot be seeked exactly.
            if (seekableOnImport) proxyBuilder.makeSeekable(current)
        }
        // Reclaim proxies of assets no longer in the project.
        val liveIds = _uiState.value.project.assets.map { it.id }.toSet()
        val liveDurations = _uiState.value.project.assets.associate { it.id to it.durationMs }
        viewModelScope.launch(Dispatchers.IO) {
            ProxyStore.cleanupOrphans(dir, liveIds, liveDurations)
        }
    }

    fun addAssetToTimeline(asset: MediaAsset, explicitTrackId: String? = null) {
        var addedId: String? = null
        commitProjectMutation { proj ->
            val (nextTracks, nextClips, placed) = insertAssetAtTime(
                tracks = proj.tracks,
                clips = proj.clips,
                asset = asset,
                desiredStartMs = _uiState.value.playheadMs,
                explicitTrackId = explicitTrackId
            )
            addedId = placed.id
            proj.copy(tracks = nextTracks, clips = nextClips)
        }
        _uiState.update {
            it.copy(
                selectedClipIds = setOfNotNull(addedId),
                showMediaSheet = false
            )
        }
        refreshMissingThumbnails()
        // Placing an asset on the timeline brings it into proxy scope.
        if (asset.type == MediaType.VIDEO) ensureProxyVideosForProject(listOf(asset))
    }

    /**
     * Drops an asset dragged from Media Bin directly onto a timeline slot index & time position.
     * Automatically spawns a matching category track when dropped above/between mismatched tracks
     * or over an existing clip, and creates linked Video+Audio clips when asset.hasAudio == true.
     */
    fun dropAssetOnTimeline(
        asset: MediaAsset,
        targetTrackSlotIndex: Int,
        dropTimeMs: Long
    ) {
        val safeStart = dropTimeMs.coerceAtLeast(0L)
        var droppedId: String? = null
        commitProjectMutation { proj ->
            val category = when (asset.type) {
                MediaType.AUDIO -> TrackCategory.AUDIO
                MediaType.TEXT, MediaType.CAPTION -> TrackCategory.TEXT
                MediaType.SHAPE -> TrackCategory.SHAPE
                MediaType.VIDEO, MediaType.IMAGE -> TrackCategory.VIDEO
            }
            var tracks = proj.tracks
            val destTrack: TimelineTrack = if (targetTrackSlotIndex in tracks.indices) {
                val cand = tracks[targetTrackSlotIndex]
                val overlaps = proj.clips.any {
                    it.trackId == cand.id && safeStart < it.endTimeMs && (safeStart + asset.durationMs) > it.startTimeMs
                }
                if (cand.category == category && !cand.isLocked && !overlaps) {
                    cand
                } else {
                    val created = TimelineEngine.createTrackForCategory(tracks, category)
                    val insertIdx = if (category == TrackCategory.AUDIO) {
                        (targetTrackSlotIndex + 1).coerceIn(0, tracks.size)
                    } else {
                        targetTrackSlotIndex.coerceIn(0, tracks.size)
                    }
                    tracks = tracks.toMutableList().apply { add(insertIdx, created) }
                    created
                }
            } else {
                val created = TimelineEngine.createTrackForCategory(tracks, category)
                tracks = if (targetTrackSlotIndex < 0 && category != TrackCategory.AUDIO) {
                    listOf(created) + tracks
                } else {
                    tracks + created
                }
                created
            }

            val (nextTracks, nextClips, placed) = insertAssetAtTime(
                tracks = tracks,
                clips = proj.clips,
                asset = asset,
                desiredStartMs = safeStart,
                explicitTrackId = destTrack.id
            )
            droppedId = placed.id
            proj.copy(tracks = nextTracks, clips = nextClips)
        }
        _uiState.update {
            it.copy(
                selectedClipIds = setOfNotNull(droppedId),
                showMediaSheet = false,
                statusToast = "Dropped ${asset.name}"
            )
        }
        refreshMissingThumbnails()
    }

    private fun insertAssetAtTime(
        tracks: List<TimelineTrack>,
        clips: List<TimelineClip>,
        asset: MediaAsset,
        desiredStartMs: Long,
        explicitTrackId: String?
    ): Triple<List<TimelineTrack>, List<TimelineClip>, TimelineClip> {
        val linkId = if (asset.type == MediaType.VIDEO && asset.hasAudio) UUID.randomUUID().toString() else null
        val dur = asset.durationMs.coerceAtLeast(1500L)
        val anchorStart = desiredStartMs.coerceAtLeast(0L)

        val rawClip = TimelineClip(
            assetId = asset.id,
            name = asset.name,
            uriString = asset.uriString,
            proxyUriString = asset.proxyPath,
            type = asset.type,
            trackId = explicitTrackId ?: "V1",
            startTimeMs = anchorStart,
            durationMs = dur,
            sourceDurationMs = dur,
            sourceWidth = asset.width,
            sourceHeight = asset.height,
            linkedGroupId = linkId,
            transform = ClipTransform(),
            thumbnailPaths = listOfNotNull(asset.thumbnailPath),
            waveformPeaks = asset.waveformPeaks
        )
        val (tracksWithMain, clipsWithMain, placedMain) = TimelineEngine.placeAtTimeWithAutoTrack(
            tracks = tracks,
            clips = clips,
            candidate = rawClip,
            explicitTrackId = explicitTrackId,
            preferLowestVisualForLink = (linkId != null)
        )
        val finalMain = if (placedMain.trackId != "V1" && asset.type != MediaType.AUDIO &&
            asset.type != MediaType.TEXT && asset.type != MediaType.CAPTION && linkId == null
        ) {
            placedMain.copy(transform = ClipTransform(scale = 0.55f, offsetX = 0f, offsetY = 0f))
        } else placedMain

        var updatedTracks = tracksWithMain
        var updatedClips = clipsWithMain.map { if (it.id == finalMain.id) finalMain else it }

        // Spawn linked Audio clip strictly at playhead / main start on the adjacent top audio track
        if (linkId != null) {
            val rawAudio = TimelineClip(
                assetId = asset.id,
                name = "${asset.name.substringBeforeLast('.')} (Audio)",
                uriString = asset.uriString,
                type = MediaType.AUDIO,
                trackId = "A1",
                startTimeMs = finalMain.startTimeMs,
                durationMs = finalMain.durationMs,
                sourceDurationMs = finalMain.sourceDurationMs,
                linkedGroupId = linkId,
                waveformPeaks = asset.waveformPeaks
            )
            val (nextTracksAudio, nextClipsAudio, _) = TimelineEngine.placeAtTimeWithAutoTrack(
                tracks = updatedTracks,
                clips = updatedClips,
                candidate = rawAudio,
                explicitTrackId = null,
                preferLowestVisualForLink = true
            )
            updatedTracks = nextTracksAudio
            updatedClips = nextClipsAudio
        }

        return Triple(TimelineEngine.normalizeTrackOrder(updatedTracks), updatedClips, finalMain)
    }

    private fun refreshMissingThumbnails() {
        viewModelScope.launch {
            val currentClips = _uiState.value.project.clips
            val needsThumbs = currentClips.filter {
                it.thumbnailPaths.size <= 1 && it.type == MediaType.VIDEO && it.uriString.isNotBlank()
            }
            for (clip in needsThumbs) {
                val strip = MediaPipeline.extractClipFilmstrip(appContext, clip, 4)
                if (strip.isNotEmpty()) {
                    _uiState.update { state ->
                        state.copy(
                            project = state.project.copy(
                                clips = state.project.clips.map { c ->
                                    if (c.id == clip.id) c.copy(thumbnailPaths = strip) else c
                                }
                            )
                        )
                    }
                }
            }
        }
        refreshMissingWaveforms()
    }

    private suspend fun extractMissingWaveformsForProject(proj: GradenProject) {
        val needsClips = proj.clips.filter {
            it.type == MediaType.AUDIO &&
                (it.waveformPeaks.isEmpty() || it.waveformPeaks.all { p -> p <= 0.001f }) &&
                it.uriString.isNotBlank()
        }
        val needsAssets = proj.assets.filter {
            it.hasAudio &&
                (it.waveformPeaks.isEmpty() || it.waveformPeaks.all { p -> p <= 0.001f }) &&
                it.uriString.isNotBlank()
        }
        val uris = (needsClips.map { it.uriString to it.sourceDurationMs } +
            needsAssets.map { it.uriString to it.durationMs }).distinctBy { it.first }
        for ((uriStr, durMs) in uris) {
            val peaks = AudioWaveformExtractor.extractPeaks(
                uriString = uriStr,
                durationMsHint = durMs,
                context = appContext
            )
            if (peaks.isNotEmpty() && peaks.any { p -> p > 0.001f }) {
                _uiState.update { state ->
                    state.copy(
                        project = state.project.copy(
                            assets = state.project.assets.map { a ->
                                if (a.uriString == uriStr &&
                                    (a.waveformPeaks.isEmpty() || a.waveformPeaks.all { p -> p <= 0.001f })
                                ) a.copy(waveformPeaks = peaks) else a
                            },
                            clips = state.project.clips.map { c ->
                                if (c.uriString == uriStr &&
                                    (c.waveformPeaks.isEmpty() || c.waveformPeaks.all { p -> p <= 0.001f })
                                ) c.copy(waveformPeaks = peaks) else c
                            }
                        )
                    )
                }
            }
        }
    }

    private fun refreshMissingWaveforms() {
        viewModelScope.launch {
            extractMissingWaveformsForProject(_uiState.value.project)
        }
    }

    fun addOrUpdateTextOverlay(text: String, colorHex: Long = 0xFFFFFFFF) {
        if (text.isBlank()) return
        val editId = _uiState.value.editingTextClipId
        if (editId != null) {
            commitProjectMutation { proj ->
                proj.copy(clips = proj.clips.map { c ->
                    if (c.id == editId) c.copy(name = text.take(18), textContent = text, textColorHex = colorHex)
                    else c
                })
            }
            _uiState.update { it.copy(showTextDialog = false, editingTextClipId = null) }
            return
        }

        val asCaption = _uiState.value.textDialogAsCaption
        val mediaType = if (asCaption) MediaType.CAPTION else MediaType.TEXT
        var createdId: String? = null
        commitProjectMutation { proj ->
            val asset = MediaAsset(
                name = text.take(18),
                uriString = "",
                type = mediaType,
                durationMs = 3500L
            )
            val rawClip = TimelineClip(
                assetId = asset.id,
                name = text.take(18),
                uriString = "",
                type = mediaType,
                trackId = "T1",
                startTimeMs = _uiState.value.playheadMs,
                durationMs = 3500L,
                sourceDurationMs = 3500L,
                sourceWidth = proj.width,
                sourceHeight = proj.height,
                textContent = text,
                textColorHex = colorHex
            )
            val (nextTracks, nextClips, placed) = TimelineEngine.placeAtTimeWithAutoTrack(
                tracks = proj.tracks,
                clips = proj.clips,
                candidate = rawClip
            )
            createdId = placed.id
            proj.copy(
                assets = listOf(asset) + proj.assets,
                tracks = nextTracks,
                clips = nextClips
            )
        }
        _uiState.update {
            it.copy(
                selectedClipIds = setOfNotNull(createdId),
                activeInspectorTab = if (asCaption) ActiveInspectorTab.TEXT_STYLE else it.activeInspectorTab,
                showTextDialog = false,
                editingTextClipId = null
            )
        }
    }

    fun addGraphicBadgeClip(label: String = "Lower 3rd") {
        var createdId: String? = null
        commitProjectMutation { proj ->
            val asset = MediaAsset(
                name = label,
                uriString = "",
                type = MediaType.SHAPE,
                durationMs = 3500L
            )
            val rawClip = TimelineClip(
                assetId = asset.id,
                name = label,
                uriString = "",
                type = MediaType.SHAPE,
                trackId = "S1",
                startTimeMs = _uiState.value.playheadMs,
                durationMs = 3500L,
                sourceDurationMs = 3500L,
                sourceWidth = proj.width,
                sourceHeight = proj.height
            )
            val (nextTracks, nextClips, placed) = TimelineEngine.placeAtTimeWithAutoTrack(
                tracks = proj.tracks,
                clips = proj.clips,
                candidate = rawClip
            )
            createdId = placed.id
            proj.copy(
                assets = listOf(asset) + proj.assets,
                tracks = nextTracks,
                clips = nextClips
            )
        }
        _uiState.update { it.copy(selectedClipIds = setOfNotNull(createdId)) }
    }

    fun splitSelectedClipAtPlayhead() {
        val clip = _uiState.value.selectedClip ?: return
        val playhead = _uiState.value.playheadMs
        if (playhead <= clip.startTimeMs + 150L || playhead >= clip.endTimeMs - 150L) {
            _uiState.update { it.copy(statusToast = "Move playhead inside the clip to split.") }
            return
        }
        val beforeIds = _uiState.value.project.clips.map { it.id }.toSet()
        commitProjectMutation { proj ->
            proj.copy(clips = TimelineEngine.splitClipAt(proj.clips, clip.id, playhead))
        }
        val rightId = _uiState.value.project.clips.firstOrNull { it.id !in beforeIds && it.trackId == clip.trackId }?.id
        _uiState.update {
            it.copy(
                selectedClipIds = setOfNotNull(rightId ?: clip.id),
                contextMenuClipId = null,
                statusToast = "Split at playhead"
            )
        }
        refreshMissingThumbnails()
    }

    fun copyClipEffects(clipId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val isAudio = clip.type == MediaType.AUDIO
        val copied = if (isAudio) {
            CopiedClipEffects(
                isAudioSource = true,
                sourceClipName = clip.name,
                effects = clip.effects.filter { it.type.isAudioEffect },
                eqLowDb = clip.eqLowDb,
                eqMidDb = clip.eqMidDb,
                eqHighDb = clip.eqHighDb,
                pitchSemitones = clip.pitchSemitones,
                pan = clip.pan,
                fadeInMs = clip.fadeInMs,
                fadeOutMs = clip.fadeOutMs,
                transitionIn = clip.transitionIn,
                transitionOut = clip.transitionOut
            )
        } else {
            CopiedClipEffects(
                isAudioSource = false,
                sourceClipName = clip.name,
                effects = clip.effects.filter { !it.type.isAudioEffect },
                colorGrade = clip.colorGrade,
                chromaKeyColorHex = clip.chromaKeyColorHex,
                masks = clip.masks,
                transitionIn = clip.transitionIn,
                transitionOut = clip.transitionOut
            )
        }
        _uiState.update {
            it.copy(
                copiedEffects = copied,
                contextMenuClipId = null,
                statusToast = "Copied effects from ${clip.name}"
            )
        }
    }

    fun pasteClipEffects(clipId: String) {
        val copied = _uiState.value.copiedEffects ?: return
        val destClip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val isDestAudio = destClip.type == MediaType.AUDIO
        if (copied.isAudioSource != isDestAudio) {
            _uiState.update {
                it.copy(
                    contextMenuClipId = null,
                    statusToast = if (copied.isAudioSource) "Copied audio effects can only paste onto Audio clips"
                    else "Copied visual effects cannot paste onto Audio clips"
                )
            }
            return
        }
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else {
                    val dur = c.durationMs.coerceAtLeast(300L)
                    val clonedFx = copied.effects.map { fx ->
                        fx.copy(
                            id = UUID.randomUUID().toString(),
                            rangeStartMs = fx.rangeStartMs.coerceIn(0L, (dur - 150L).coerceAtLeast(0L)),
                            rangeEndMs = fx.rangeEndMs.coerceIn(150L.coerceAtMost(dur), dur)
                        )
                    }
                    if (isDestAudio) {
                        val preservedVisual = c.effects.filterNot { it.type.isAudioEffect }
                        c.copy(
                            effects = preservedVisual + clonedFx,
                            eqLowDb = copied.eqLowDb,
                            eqMidDb = copied.eqMidDb,
                            eqHighDb = copied.eqHighDb,
                            pitchSemitones = copied.pitchSemitones,
                            pan = copied.pan,
                            fadeInMs = copied.fadeInMs.coerceIn(0L, dur / 2),
                            fadeOutMs = copied.fadeOutMs.coerceIn(0L, dur / 2),
                            transitionIn = copied.transitionIn,
                            transitionOut = copied.transitionOut
                        )
                    } else {
                        val preservedAudio = c.effects.filter { it.type.isAudioEffect }
                        val clonedMasks = copied.masks.map { m ->
                            m.copy(
                                id = UUID.randomUUID().toString(),
                                rangeStartMs = m.rangeStartMs.coerceIn(0L, (dur - 150L).coerceAtLeast(0L)),
                                rangeEndMs = m.rangeEndMs.coerceIn(150L.coerceAtMost(dur), dur)
                            )
                        }
                        c.copy(
                            effects = preservedAudio + clonedFx,
                            colorGrade = copied.colorGrade ?: c.colorGrade,
                            chromaKeyColorHex = copied.chromaKeyColorHex ?: c.chromaKeyColorHex,
                            masks = clonedMasks,
                            transitionIn = copied.transitionIn,
                            transitionOut = copied.transitionOut
                        )
                    }
                }
            })
        }
        _uiState.update {
            it.copy(
                contextMenuClipId = null,
                statusToast = "Pasted effects from ${copied.sourceClipName}"
            )
        }
    }

    fun duplicateSelectedClip() {
        val clip = _uiState.value.selectedClip ?: return
        val copy = clip.copy(
            id = UUID.randomUUID().toString(),
            startTimeMs = clip.endTimeMs,
            linkedGroupId = null
        )
        val placed = TimelineEngine.placeClipNonOverlapping(_uiState.value.project.clips, copy)
        commitProjectMutation { proj -> proj.copy(clips = proj.clips + placed) }
        _uiState.update { it.copy(selectedClipIds = setOf(placed.id), contextMenuClipId = null) }
    }

    fun unlinkClip(clipId: String) {
        val target = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val gid = target.linkedGroupId ?: return
        commitProjectMutation { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.linkedGroupId == gid) c.copy(linkedGroupId = null) else c
            })
        }
        _uiState.update { it.copy(contextMenuClipId = null, statusToast = "Unlinked Video & Audio") }
    }

    fun deleteSelectedClip() {
        val ids = _uiState.value.selectedClipIds
        if (ids.isEmpty()) return
        commitProjectMutation { proj ->
            proj.copy(clips = proj.clips.filterNot { it.id in ids })
        }
        _uiState.update {
            it.copy(
                selectedClipIds = emptySet(),
                contextMenuClipId = null,
                activeInspectorTab = ActiveInspectorTab.NONE,
                selectedEffectId = null
            )
        }
    }

    fun rippleDeleteSelectedClip() {
        val clip = _uiState.value.selectedClip ?: return
        commitProjectMutation { proj ->
            proj.copy(clips = TimelineEngine.rippleDelete(proj.tracks, proj.clips, clip.id))
        }
        _uiState.update {
            it.copy(
                selectedClipIds = emptySet(),
                contextMenuClipId = null,
                activeInspectorTab = ActiveInspectorTab.NONE,
                selectedEffectId = null,
                statusToast = "Ripple deleted ${clip.name}"
            )
        }
    }

    fun moveClipTrack(clipId: String, deltaTrack: Int) {
        val state = _uiState.value
        val curIdx = state.project.tracks.indexOfFirst { it.id == state.project.clips.firstOrNull { c -> c.id == clipId }?.trackId }
        if (curIdx < 0) return
        val clip = state.project.clips.first { it.id == clipId }
        moveClipWithVerticalTarget(clipId, clip.startTimeMs, curIdx + deltaTrack)
        _uiState.update { it.copy(contextMenuClipId = null) }
    }

    fun trimClipEdges(clipId: String, deltaStartMs: Long, deltaEndMs: Long) {
        commitProjectMutation(recordUndo = false, fastMode = true) { proj ->
            proj.copy(clips = TimelineEngine.trimClipNonOverlapping(proj.clips, clipId, deltaStartMs, deltaEndMs))
        }
        trimRefreshJob?.cancel()
        trimRefreshJob = viewModelScope.launch {
            delay(280L)
            refreshMissingThumbnails()
        }
    }

    fun moveClipStart(clipId: String, newStartMs: Long) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        commitProjectMutation(recordUndo = false, fastMode = true) { proj ->
            proj.copy(
                clips = TimelineEngine.moveClipGroupNonOverlapping(
                    clips = proj.clips,
                    clipId = clipId,
                    desiredStartMs = newStartMs,
                    targetTrackId = clip.trackId
                )
            )
        }
    }

    fun updateDragSnapPreview(clipId: String, candidateStartMs: Long) {
        val st = _uiState.value
        val clip = st.project.clips.firstOrNull { it.id == clipId } ?: return
        val (_, guide) = TimelineEngine.snapStartTime(
            clips = st.project.clips,
            movingClipId = clipId,
            desiredStartMs = candidateStartMs,
            clipDurationMs = clip.durationMs,
            playheadMs = st.playheadMs,
            snapEnabled = st.isSnapEnabled
        )
        if (st.snapGuideMs != guide) {
            _uiState.update { it.copy(snapGuideMs = guide) }
        }
    }

    fun clearDragSnapPreview() {
        if (_uiState.value.snapGuideMs != null) {
            _uiState.update { it.copy(snapGuideMs = null) }
        }
    }

    fun moveClipWithVerticalTarget(clipId: String, newStartMs: Long, targetTrackSlotIndex: Int) {
        val state = _uiState.value
        val moving = state.project.clips.firstOrNull { it.id == clipId } ?: return
        val (snappedStartMs, _) = TimelineEngine.snapStartTime(
            clips = state.project.clips,
            movingClipId = clipId,
            desiredStartMs = newStartMs,
            clipDurationMs = moving.durationMs,
            playheadMs = state.playheadMs,
            snapEnabled = state.isSnapEnabled
        )
        _uiState.update { it.copy(snapGuideMs = null) }
        commitProjectMutation(recordUndo = true, fastMode = true) { proj ->
            val (nextTracks, nextClips) = TimelineEngine.moveClipWithAutoTrack(
                tracks = proj.tracks,
                clips = proj.clips,
                clipId = clipId,
                desiredStartMs = snappedStartMs,
                targetTrackSlotIndex = targetTrackSlotIndex
            )
            proj.copy(tracks = nextTracks, clips = nextClips)
        }
    }

    fun applyGroupTransformDelta(
        deltaX: Float = 0f,
        deltaY: Float = 0f,
        scaleMultiplier: Float = 1f,
        deltaRotationDeg: Float = 0f
    ) {
        val state = _uiState.value
        val ids = state.selectedClipIds
        if (ids.isEmpty()) return
        val playhead = state.playheadMs
        val autoKf = state.autoKeyframeEnabled
        commitProjectMutation(recordUndo = false, fastMode = true, pruneEmpty = false) { proj ->
            proj.copy(
                clips = TransformMath.applyGroupTransformDelta(
                    clips = proj.clips,
                    selectedIds = ids,
                    playheadMs = playhead,
                    deltaX = deltaX,
                    deltaY = deltaY,
                    scaleMultiplier = scaleMultiplier,
                    deltaRotationDeg = deltaRotationDeg,
                    autoKeyframe = autoKf
                )
            )
        }
    }

    fun updateClipTransform(clipId: String, transform: ClipTransform) {
        val st = _uiState.value
        val playhead = st.playheadMs
        val autoKf = st.autoKeyframeEnabled
        commitProjectMutation(recordUndo = false, fastMode = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { clip ->
                if (clip.id != clipId) clip
                else if (clip.keyframes.isNotEmpty() || autoKf) {
                    // Exact-time upsert (no snap): dragging at a new playhead must create a new
                    // keyframe, not rewrite the previous one within the toggle snap window.
                    TransformMath.upsertKeyframe(clip, playhead, transform, snapMs = 0L)
                } else {
                    clip.copy(transform = transform)
                }
            })
        }
    }

    fun updateClipOpacity(clipId: String, opacity: Float) {
        val playhead = _uiState.value.playheadMs
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val eval = TransformMath.evaluateAt(clip, playhead).copy(opacity = opacity.coerceIn(0f, 1f))
        updateClipTransform(clipId, eval)
    }

    fun resetClipTransform(clipId: String) {
        val playhead = _uiState.value.playheadMs
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { clip ->
                if (clip.id != clipId) clip
                else if (clip.keyframes.isNotEmpty()) {
                    TransformMath.upsertKeyframe(clip, playhead, ClipTransform())
                } else {
                    clip.copy(transform = ClipTransform())
                }
            })
        }
        _uiState.update { it.copy(contextMenuClipId = null) }
    }

    fun toggleKeyframeAtPlayhead(clipId: String) {
        val playhead = _uiState.value.playheadMs
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { clip ->
                if (clip.id == clipId) TransformMath.toggleKeyframeAt(clip, playhead) else clip
            })
        }
    }

    /** Opens the keyframe-ease panel for [clipId] when the playhead is between two keyframes. */
    fun openEasePanel(clipId: String) {
        _uiState.update {
            it.copy(contextMenuClipId = null, easePanelClipId = if (it.easePanelClipId == clipId) null else clipId)
        }
    }

    fun closeEasePanel() {
        _uiState.update { it.copy(easePanelClipId = null) }
    }

    /**
     * Applies an ease (kind or preset curve) to the keyframe segment the playhead is currently
     * in: the segment-start keyframe carries the easing, per the reference model.
     */
    fun setKeyframeEaseAtPlayhead(clipId: String, ease: KeyframeEase, curvePoints: List<KeyCurvePoint>?) {
        val playhead = _uiState.value.playheadMs
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { clip ->
                if (clip.id != clipId) clip
                else {
                    val segment = TransformMath.segmentAt(clip, playhead)
                    if (segment != null) {
                        TransformMath.withSegmentEase(clip, segment.first.timeOffsetMs, ease, curvePoints)
                    } else clip
                }
            })
        }
    }

    fun jumpToPrevKeyframe(clipId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val localMs = _uiState.value.playheadMs - clip.startTimeMs
        val prev = clip.keyframes.sortedBy { it.timeOffsetMs }.lastOrNull { it.timeOffsetMs < localMs - 85L }
        if (prev != null) seekTo(clip.startTimeMs + prev.timeOffsetMs, fastMode = false)
    }

    fun jumpToNextKeyframe(clipId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val localMs = _uiState.value.playheadMs - clip.startTimeMs
        val next = clip.keyframes.sortedBy { it.timeOffsetMs }.firstOrNull { it.timeOffsetMs > localMs + 85L }
        if (next != null) seekTo(clip.startTimeMs + next.timeOffsetMs, fastMode = false)
    }

    // --- Effects CRUD, Clip-Range Slider & Keyframing ---

    fun addEffectToSelectedClip(type: EffectType) {
        val clip = _uiState.value.selectedClip ?: return
        val existing = clip.effects.firstOrNull { it.type == type }
        if (existing != null) {
            _uiState.update {
                it.copy(
                    selectedEffectId = existing.id,
                    activeInspectorTab = if (clip.type == MediaType.AUDIO) ActiveInspectorTab.AUDIO_MIX else ActiveInspectorTab.EFFECTS
                )
            }
            return
        }
        val newEffect = ClipEffect(
            type = type,
            enabled = true,
            intensity = if (type == EffectType.CHROMA_KEY) 0.50f else 0.65f,
            secondaryParam = if (type == EffectType.CHROMA_KEY) 0.42f else 0.45f,
            tertiaryParam = 0.35f,
            rangeStartMs = 0L,
            rangeEndMs = clip.durationMs.coerceAtLeast(400L)
        )
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id == clip.id) c.copy(effects = c.effects + newEffect) else c
            })
        }
        _uiState.update {
            it.copy(
                selectedEffectId = newEffect.id,
                activeInspectorTab = if (clip.type == MediaType.AUDIO) ActiveInspectorTab.AUDIO_MIX else ActiveInspectorTab.EFFECTS
            )
        }
    }

    fun toggleEffectTypeSwitch(clipId: String, type: EffectType) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val existing = clip.effects.firstOrNull { it.type == type }
        if (existing != null) {
            toggleEffectEnabled(clipId, existing.id)
        } else {
            val newEffect = ClipEffect(
                type = type,
                enabled = true,
                intensity = 0.65f,
                rangeStartMs = 0L,
                rangeEndMs = clip.durationMs.coerceAtLeast(400L)
            )
            commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
                proj.copy(clips = proj.clips.map { c ->
                    if (c.id == clipId) c.copy(effects = c.effects + newEffect) else c
                })
            }
        }
    }

    fun openEffectDetail(clipId: String, type: EffectType) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val existing = clip.effects.firstOrNull { it.type == type }
        if (existing != null) {
            _uiState.update { it.copy(selectedEffectId = existing.id) }
        } else {
            val newEffect = ClipEffect(
                type = type,
                enabled = true,
                intensity = 0.65f,
                rangeStartMs = 0L,
                rangeEndMs = clip.durationMs.coerceAtLeast(400L)
            )
            commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
                proj.copy(clips = proj.clips.map { c ->
                    if (c.id == clipId) c.copy(effects = c.effects + newEffect) else c
                })
            }
            _uiState.update { it.copy(selectedEffectId = newEffect.id) }
        }
    }

    fun updateEffectParams(
        clipId: String,
        effectId: String,
        intensity: Float? = null,
        secondaryParam: Float? = null,
        tertiaryParam: Float? = null,
        presetName: String? = null
    ) {
        val st = _uiState.value
        val playhead = st.playheadMs
        val autoKf = st.autoKeyframeEnabled
        commitProjectMutation(recordUndo = false, fastMode = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else {
                    val localMs = (playhead - c.startTimeMs).coerceIn(0L, c.durationMs)
                    c.copy(effects = c.effects.map { eff ->
                        if (eff.id != effectId) eff
                        else {
                            val isNonePreset = presetName.equals("None", ignoreCase = true)
                            val nextEnabled = when {
                                isNonePreset -> false
                                presetName != null -> true
                                intensity != null && intensity > 0.01f -> true
                                else -> eff.enabled
                            }
                            val hasKfs = eff.keyframes.isNotEmpty() || autoKf
                            val (eval1, eval2, eval3) = if (hasKfs) {
                                TransformMath.evaluateEffectParamsRaw(eff, localMs)
                            } else {
                                Triple(eff.intensity, eff.secondaryParam, eff.tertiaryParam)
                            }
                            val next1 = intensity?.coerceIn(0f, 1f) ?: eval1
                            val next2 = secondaryParam?.coerceIn(0f, 1f) ?: eval2
                            val next3 = tertiaryParam?.coerceIn(0f, 1f) ?: eval3
                            val base = eff.copy(
                                enabled = nextEnabled,
                                intensity = next1,
                                secondaryParam = next2,
                                tertiaryParam = next3,
                                presetName = presetName ?: eff.presetName
                            )
                            if (hasKfs) {
                                TransformMath.upsertEffectKeyframe(
                                    effect = base,
                                    localMs = localMs,
                                    intensity = next1,
                                    secondaryParam = next2,
                                    tertiaryParam = next3
                                )
                            } else {
                                base
                            }
                        }
                    })
                }
            })
        }
    }

    fun resetEffect(clipId: String, effectId: String) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else c.copy(effects = c.effects.map { eff ->
                    if (eff.id == effectId) eff.copy(
                        intensity = 0.5f,
                        secondaryParam = 0.45f,
                        tertiaryParam = 0.35f,
                        presetName = "Default",
                        keyframes = emptyList()
                    ) else eff
                })
            })
        }
    }

    fun removeEffect(clipId: String, effectId: String) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id == clipId) c.copy(effects = c.effects.filterNot { it.id == effectId }) else c
            })
        }
        _uiState.update { state ->
            state.copy(selectedEffectId = if (state.selectedEffectId == effectId) null else state.selectedEffectId)
        }
    }

    fun toggleEffectEnabled(clipId: String, effectId: String) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else c.copy(effects = c.effects.map { e -> if (e.id == effectId) e.copy(enabled = !e.enabled) else e })
            })
        }
    }

    fun updateEffectIntensity(clipId: String, effectId: String, intensity: Float) {
        val st = _uiState.value
        val playhead = st.playheadMs
        val autoKf = st.autoKeyframeEnabled
        commitProjectMutation(recordUndo = false, fastMode = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else {
                    val localMs = (playhead - c.startTimeMs).coerceIn(0L, c.durationMs)
                    c.copy(effects = c.effects.map { eff ->
                        if (eff.id != effectId) eff
                        else if (eff.keyframes.isNotEmpty() || autoKf) {
                            val (_, cur2, cur3) = TransformMath.evaluateEffectParamsRaw(eff, localMs)
                            TransformMath.upsertEffectKeyframe(
                                effect = eff,
                                localMs = localMs,
                                intensity = intensity,
                                secondaryParam = cur2,
                                tertiaryParam = cur3
                            )
                        } else {
                            eff.copy(intensity = intensity.coerceIn(0f, 1f))
                        }
                    })
                }
            })
        }
    }

    fun updateEffectRange(clipId: String, effectId: String, rangeStartMs: Long, rangeEndMs: Long) {
        commitProjectMutation(recordUndo = false, fastMode = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else c.copy(effects = c.effects.map { eff ->
                    if (eff.id != effectId) eff
                    else {
                        val s = rangeStartMs.coerceIn(0L, (c.durationMs - 150L).coerceAtLeast(0L))
                        val e = rangeEndMs.coerceIn((s + 150L).coerceAtMost(c.durationMs), c.durationMs)
                        eff.copy(rangeStartMs = s, rangeEndMs = e)
                    }
                })
            })
        }
    }

    fun toggleEffectKeyframeAtPlayhead(clipId: String, effectId: String) {
        val playhead = _uiState.value.playheadMs
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else {
                    val localMs = (playhead - c.startTimeMs).coerceIn(0L, c.durationMs)
                    c.copy(effects = c.effects.map { eff ->
                        if (eff.id == effectId) TransformMath.toggleEffectKeyframeAt(eff, localMs) else eff
                    })
                }
            })
        }
    }

    fun jumpToPrevEffectKeyframe(clipId: String, effectId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val eff = clip.effects.firstOrNull { it.id == effectId } ?: return
        val localMs = _uiState.value.playheadMs - clip.startTimeMs
        val prev = eff.keyframes.sortedBy { it.timeOffsetMs }.lastOrNull { it.timeOffsetMs < localMs - 85L }
        if (prev != null) seekTo(clip.startTimeMs + prev.timeOffsetMs, fastMode = false)
    }

    fun jumpToNextEffectKeyframe(clipId: String, effectId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val eff = clip.effects.firstOrNull { it.id == effectId } ?: return
        val localMs = _uiState.value.playheadMs - clip.startTimeMs
        val next = eff.keyframes.sortedBy { it.timeOffsetMs }.firstOrNull { it.timeOffsetMs > localMs + 85L }
        if (next != null) seekTo(clip.startTimeMs + next.timeOffsetMs, fastMode = false)
    }

    // --- Audio & Speed Tools ---

    fun toggleClipMute(clipId: String) {
        commitProjectMutation(pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { clip ->
                if (clip.id == clipId) clip.copy(muted = !clip.muted) else clip
            })
        }
    }

    fun updateClipVolume(clipId: String, volume: Float) {
        commitProjectMutation(recordUndo = false, fastMode = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id == clipId) c.copy(volume = volume.coerceIn(0f, 2f), muted = volume <= 0.01f) else c
            })
        }
    }

    fun updateClipPan(clipId: String, pan: Float) {
        commitProjectMutation(recordUndo = false, fastMode = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id == clipId) c.copy(pan = pan.coerceIn(-1f, 1f)) else c
            })
        }
    }

    fun updateClipFade(clipId: String, fadeInMs: Long, fadeOutMs: Long) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id == clipId) c.copy(
                    fadeInMs = fadeInMs.coerceIn(0L, c.durationMs / 2),
                    fadeOutMs = fadeOutMs.coerceIn(0L, c.durationMs / 2)
                ) else c
            })
        }
    }

    fun updateAudioEq(clipId: String, lowDb: Float, midDb: Float, highDb: Float) {
        commitProjectMutation(recordUndo = false, fastMode = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id == clipId) c.copy(
                    eqLowDb = lowDb.coerceIn(-12f, 12f),
                    eqMidDb = midDb.coerceIn(-12f, 12f),
                    eqHighDb = highDb.coerceIn(-12f, 12f)
                ) else c
            })
        }
    }

    fun updateAudioPitch(clipId: String, semitones: Float) {
        commitProjectMutation(recordUndo = false, fastMode = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id == clipId) c.copy(pitchSemitones = semitones.coerceIn(-12f, 12f)) else c
            })
        }
    }

    fun setClipTransition(clipId: String, transition: ClipTransition?, isOut: Boolean = false) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else {
                    val sanitized = transition
                        ?.takeIf { it.type != GLTransitionType.NONE || it.audioType != AudioTransitionType.NONE }
                        ?.let {
                            it.copy(durationMs = it.durationMs.coerceIn(200L, (c.durationMs / 2).coerceAtLeast(300L)))
                        }
                    if (isOut) c.copy(transitionOut = sanitized) else c.copy(transitionIn = sanitized)
                }
            })
        }
    }

    fun cycleClipSpeed(clipId: String) {
        val speeds = listOf(0.5f, 1.0f, 1.5f, 2.0f)
        commitProjectMutation(pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { clip ->
                if (clip.id == clipId) {
                    val idx = speeds.indexOfFirst { kotlin.math.abs(it - clip.speed) < 0.05f }
                    val nextSpeed = speeds[(idx + 1) % speeds.size]
                    val newDur = ((clip.sourceDurationMs - clip.trimStartMs) / nextSpeed).toLong().coerceAtLeast(400L)
                    clip.copy(speed = nextSpeed, durationMs = newDur)
                } else clip
            })
        }
    }

    fun toggleTrackLock(trackId: String) {
        commitProjectMutation(pruneEmpty = false) { proj ->
            proj.copy(tracks = proj.tracks.map { t ->
                if (t.id == trackId) t.copy(isLocked = !t.isLocked) else t
            })
        }
    }

    fun toggleTrackVisible(trackId: String) {
        commitProjectMutation(pruneEmpty = false) { proj ->
            proj.copy(tracks = proj.tracks.map { t ->
                if (t.id == trackId) t.copy(isVisible = !t.isVisible) else t
            })
        }
    }

    fun toggleTrackMute(trackId: String) {
        commitProjectMutation(pruneEmpty = false) { proj ->
            proj.copy(tracks = proj.tracks.map { t ->
                if (t.id == trackId) t.copy(isMuted = !t.isMuted) else t
            })
        }
    }

    fun renameTrack(trackId: String, newLabel: String) {
        val clean = newLabel.trim().take(24)
        if (clean.isBlank()) return
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(tracks = TimelineEngine.renameTrack(proj.tracks, trackId, clean))
        }
        _uiState.update { it.copy(statusToast = "Track renamed to $clean") }
    }

    fun moveTrackLayerUp(trackId: String) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(tracks = TimelineEngine.moveTrackLayer(proj.tracks, trackId, moveUp = true))
        }
    }

    fun moveTrackLayerDown(trackId: String) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(tracks = TimelineEngine.moveTrackLayer(proj.tracks, trackId, moveUp = false))
        }
    }

    fun addTrack(isAudio: Boolean) {
        addTrackOfCategory(if (isAudio) TrackCategory.AUDIO else TrackCategory.VIDEO)
    }

    fun addTrackOfCategory(category: TrackCategory) {
        var addedLabel = ""
        commitProjectMutation(pruneEmpty = false) { proj ->
            val newTrack = TimelineEngine.createTrackForCategory(proj.tracks, category, keepWhileEmpty = true)
            addedLabel = newTrack.label
            val updated = when (category) {
                TrackCategory.AUDIO -> proj.tracks + newTrack
                TrackCategory.TEXT, TrackCategory.SHAPE -> listOf(newTrack) + proj.tracks
                TrackCategory.VIDEO -> {
                    val firstAudio = proj.tracks.indexOfFirst { it.isAudio }
                    if (firstAudio >= 0) proj.tracks.toMutableList().apply { add(firstAudio, newTrack) }
                    else proj.tracks + newTrack
                }
            }
            proj.copy(tracks = TimelineEngine.normalizeTrackOrder(updated))
        }
        _uiState.update {
            it.copy(
                showTrackTypeChooser = false,
                statusToast = "Added ${category.displayName} track $addedLabel"
            )
        }
    }

    fun updateColorGrade(clipId: String, grade: ColorGrade, recordUndo: Boolean = false) {
        commitProjectMutation(recordUndo = recordUndo, fastMode = !recordUndo, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id == clipId) c.copy(colorGrade = grade) else c
            })
        }
    }

    fun resetColorGrade(clipId: String) {
        updateColorGrade(clipId, ColorGrade(), recordUndo = true)
    }

    fun saveProjectNow() {
        viewModelScope.launch(Dispatchers.IO) {
            MediaPipeline.saveProject(appContext, _uiState.value.project)
            val all = MediaPipeline.loadAllProjects(appContext)
            _uiState.update {
                it.copy(
                    savedProjects = all,
                    hasUnsavedChanges = false,
                    statusToast = "Saved ${_uiState.value.project.name}.cwaiver"
                )
            }
        }
    }

    fun createNewProject(
        name: String,
        aspectPreset: SocialAspectPreset = SocialAspectPreset.LANDSCAPE_16_9,
        fps: Int = 30
    ) {
        viewModelScope.launch {
            val cleanName = name.trim().ifBlank { "Cut Weaver ${aspectPreset.ratioLabel}" }
            val fresh = GradenProject(
                name = cleanName,
                fps = fps,
                width = aspectPreset.width,
                height = aspectPreset.height,
                aspectLabel = aspectPreset.ratioLabel,
                proxyEnabled = true,
                tracks = listOf(
                    TimelineTrack("V1", "V1", TrackCategory.VIDEO, isAudio = false)
                ),
                assets = _uiState.value.project.assets.map { it.copy(fromOtherProject = true) }
            )
            withContext(Dispatchers.IO) { MediaPipeline.saveProject(appContext, fresh) }
            val all = withContext(Dispatchers.IO) { MediaPipeline.loadAllProjects(appContext) }
            undoStack.clear()
            redoStack.clear()
            _uiState.update {
                it.copy(
                    project = fresh,
                    savedProjects = all,
                    playheadMs = 0L,
                    selectedClipIds = emptySet(),
                    showProjectsSheet = false,
                    showNewProjectDialog = false,
                    exportSettings = it.exportSettings.copy(fps = fps, customWidth = aspectPreset.width, customHeight = aspectPreset.height),
                    hasUnsavedChanges = false,
                    canUndo = false,
                    canRedo = false
                )
            }
            val stColor = _uiState.value.isColorWorkspaceActive && _uiState.value.scopeMode != ScopeMode.TIMELINE
            requestRenderFrame(computeScopes = stColor, fastMode = false)
        }
    }

    fun openProject(projectId: String) {
        val rawTarget = _uiState.value.savedProjects.firstOrNull { it.id == projectId } ?: return
        val target = rawTarget.copy(tracks = TimelineEngine.normalizeTrackOrder(rawTarget.tracks))
        pause()
        undoStack.clear()
        redoStack.clear()
        _uiState.update {
            it.copy(
                project = target,
                playheadMs = 0L,
                selectedClipIds = emptySet(),
                activeInspectorTab = ActiveInspectorTab.NONE,
                selectedEffectId = null,
                showProjectsSheet = false,
                hasUnsavedChanges = false,
                canUndo = false,
                canRedo = false,
                isLoadingProjectMedia = true,
                loadingStatusMessage = "Loading ${target.name}..."
            )
        }
        viewModelScope.launch {
            try {
                prepareProjectMediaAndPreview(target)
                refreshMissingThumbnails()
                ensureProxyVideosForProject()
            } finally {
                _uiState.update { it.copy(isLoadingProjectMedia = false, loadingStatusMessage = null) }
            }
        }
    }

    fun importProjectUri(uri: Uri, onResult: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingProjectMedia = true,
                    loadingStatusMessage = "Importing project package..."
                )
            }
            try {
                val rawImported = MediaPipeline.importProjectFromUri(appContext, uri)
                if (rawImported == null) {
                    _uiState.update { it.copy(statusToast = "Could not import project file (.cwaiver)") }
                    onResult(false)
                    return@launch
                }
                val imported = rawImported.copy(tracks = TimelineEngine.normalizeTrackOrder(rawImported.tracks))
                val all = withContext(Dispatchers.IO) { MediaPipeline.loadAllProjects(appContext) }
                undoStack.clear()
                redoStack.clear()
                _uiState.update {
                    it.copy(
                        project = imported,
                        savedProjects = all,
                        playheadMs = 0L,
                        selectedClipIds = emptySet(),
                        activeInspectorTab = ActiveInspectorTab.NONE,
                        loadingStatusMessage = "Preparing waveforms & audio cache...",
                        statusToast = "Imported ${imported.name}"
                    )
                }
                prepareProjectMediaAndPreview(imported)
                refreshMissingThumbnails()
                ensureProxyVideosForProject()
                onResult(true)
            } finally {
                _uiState.update { it.copy(isLoadingProjectMedia = false, loadingStatusMessage = null) }
            }
        }
    }

    fun renameProject(projectId: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            val target = _uiState.value.savedProjects.firstOrNull { it.id == projectId } ?: return@launch
            val renamed = target.copy(name = trimmed, updatedAtMs = System.currentTimeMillis())
            withContext(Dispatchers.IO) { MediaPipeline.saveProject(appContext, renamed) }
            val all = withContext(Dispatchers.IO) { MediaPipeline.loadAllProjects(appContext) }
            _uiState.update { state ->
                state.copy(
                    project = if (state.project.id == projectId) renamed else state.project,
                    savedProjects = all,
                    statusToast = "Renamed to $trimmed"
                )
            }
        }
    }

    fun duplicateProject(projectId: String) {
        viewModelScope.launch {
            val target = _uiState.value.savedProjects.firstOrNull { it.id == projectId } ?: return@launch
            val copyProj = target.copy(
                id = UUID.randomUUID().toString(),
                name = "${target.name} Copy",
                updatedAtMs = System.currentTimeMillis()
            )
            withContext(Dispatchers.IO) { MediaPipeline.saveProject(appContext, copyProj) }
            val all = withContext(Dispatchers.IO) { MediaPipeline.loadAllProjects(appContext) }
            _uiState.update {
                it.copy(savedProjects = all, statusToast = "Duplicated ${target.name}")
            }
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            val remaining = withContext(Dispatchers.IO) {
                MediaPipeline.deleteProject(appContext, projectId)
                MediaPipeline.loadAllProjects(appContext)
            }
            val deletingCurrent = _uiState.value.project.id == projectId
            if (deletingCurrent) {
                pause()
                undoStack.clear()
                redoStack.clear()
                val nextActive = remaining.firstOrNull() ?: GradenProject(
                    name = "Untitled",
                    tracks = listOf(TimelineTrack("V1", "V1", TrackCategory.VIDEO, isAudio = false))
                )
                _uiState.update {
                    it.copy(
                        project = nextActive,
                        savedProjects = remaining,
                        playheadMs = 0L,
                        selectedClipIds = emptySet(),
                        activeInspectorTab = ActiveInspectorTab.NONE,
                        selectedEffectId = null,
                        hasUnsavedChanges = false,
                        canUndo = false,
                        canRedo = false,
                        showProjectsSheet = if (remaining.isEmpty()) false else it.showProjectsSheet,
                        statusToast = if (remaining.isEmpty()) "All projects deleted" else "Deleted project"
                    )
                }
                requestRenderFrame(computeScopes = false, fastMode = false)
            } else {
                _uiState.update {
                    it.copy(
                        savedProjects = remaining,
                        statusToast = "Deleted project"
                    )
                }
            }
        }
    }


    fun updateExportCodec(codec: VideoCodecOption) {
        val (hwSupported, hwName) = MediaPipeline.detectHardwareEncoderName(isHevc = codec == VideoCodecOption.H265)
        _uiState.update {
            it.copy(
                exportSettings = it.exportSettings.copy(codec = codec),
                hwEncoderSupported = hwSupported,
                hwEncoderName = hwName
            )
        }
    }


    fun updateExportResolution(preset: ResolutionPreset) {
        val bitrate = when (preset) {
            ResolutionPreset.P720 -> 6
            ResolutionPreset.TIMELINE -> 11
            ResolutionPreset.P1440 -> 18
            ResolutionPreset.UHD_4K -> 35
            ResolutionPreset.UHD_8K -> 80
            ResolutionPreset.CUSTOM -> _uiState.value.exportSettings.bitrateMbps
        }
        val proj = _uiState.value.project
        _uiState.update {
            it.copy(
                exportSettings = it.exportSettings.copy(
                    resolutionPreset = preset,
                    bitrateMbps = bitrate,
                    customWidth = if (preset == ResolutionPreset.TIMELINE) proj.width else it.exportSettings.customWidth,
                    customHeight = if (preset == ResolutionPreset.TIMELINE) proj.height else it.exportSettings.customHeight
                )
            )
        }
    }

    fun updateCustomResolution(width: Int, height: Int) {
        _uiState.update {
            it.copy(
                exportSettings = it.exportSettings.copy(
                    resolutionPreset = ResolutionPreset.CUSTOM,
                    customWidth = width,
                    customHeight = height
                )
            )
        }
    }

    fun updateExportFps(fps: Int) {
        _uiState.update { it.copy(exportSettings = it.exportSettings.copy(fps = fps)) }
    }

    fun updateExportMasterTarget(target: MasterPlatformTarget) {
        _uiState.update { it.copy(exportSettings = it.exportSettings.copy(masterPlatformTarget = target)) }
    }

    fun toggleExportNormalizeAudio() {
        _uiState.update { it.copy(exportSettings = it.exportSettings.copy(normalizeAudio = !it.exportSettings.normalizeAudio)) }
    }

    // --- Parametric Shapes ---

    fun addShapeClip(shapeType: ShapeType) {
        var createdId: String? = null
        commitProjectMutation { proj ->
            val spec = ClipShapeSpec(type = shapeType)
            val rawClip = TimelineClip(
                assetId = "shape-${shapeType.name}",
                name = shapeType.displayName,
                uriString = "",
                type = MediaType.SHAPE,
                trackId = "S1",
                startTimeMs = _uiState.value.playheadMs,
                durationMs = 3500L,
                sourceDurationMs = 3500L,
                sourceWidth = proj.width,
                sourceHeight = proj.height,
                shapeSpec = spec
            )
            val (nextTracks, nextClips, placed) = TimelineEngine.placeAtTimeWithAutoTrack(
                tracks = proj.tracks,
                clips = proj.clips,
                candidate = rawClip
            )
            createdId = placed.id
            proj.copy(tracks = nextTracks, clips = nextClips)
        }
        _uiState.update {
            it.copy(
                selectedClipIds = setOfNotNull(createdId),
                activeInspectorTab = ActiveInspectorTab.SHAPE,
                statusToast = "Added ${shapeType.displayName}"
            )
        }
    }

    fun updateClipShape(clipId: String, spec: ClipShapeSpec) {
        val st = _uiState.value
        val playhead = st.playheadMs
        val autoKf = st.autoKeyframeEnabled
        commitProjectMutation(recordUndo = false, fastMode = false, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else {
                    val localMs = (playhead - c.startTimeMs).coerceIn(0L, c.durationMs)
                    val nextSpec = if (spec.keyframes.isNotEmpty() || autoKf) {
                        ShapeAndMaskEngine.upsertShapeKeyframe(spec, localMs)
                    } else spec
                    c.copy(shapeSpec = nextSpec, name = nextSpec.type.displayName)
                }
            })
        }
    }

    fun toggleShapeKeyframeAtPlayhead(clipId: String) {
        val playhead = _uiState.value.playheadMs
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId || c.shapeSpec == null) c
                else {
                    val localMs = (playhead - c.startTimeMs).coerceIn(0L, c.durationMs)
                    c.copy(shapeSpec = ShapeAndMaskEngine.toggleShapeKeyframeAt(c.shapeSpec, localMs))
                }
            })
        }
    }

    fun jumpToPrevShapeKeyframe(clipId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val kfs = clip.shapeSpec?.keyframes ?: return
        val localMs = _uiState.value.playheadMs - clip.startTimeMs
        val prev = kfs.sortedBy { it.timeOffsetMs }.lastOrNull { it.timeOffsetMs < localMs - 85L }
        if (prev != null) seekTo(clip.startTimeMs + prev.timeOffsetMs, fastMode = false)
    }

    fun jumpToNextShapeKeyframe(clipId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val kfs = clip.shapeSpec?.keyframes ?: return
        val localMs = _uiState.value.playheadMs - clip.startTimeMs
        val next = kfs.sortedBy { it.timeOffsetMs }.firstOrNull { it.timeOffsetMs > localMs + 85L }
        if (next != null) seekTo(clip.startTimeMs + next.timeOffsetMs, fastMode = false)
    }

    // --- Chroma Key & Preview Eyedropper ---

    fun updateChromaKeyColor(clipId: String, colorHex: Long) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id == clipId) c.copy(chromaKeyColorHex = colorHex) else c
            })
        }
    }

    fun toggleChromaColorPicker() {
        val hasSelected = _uiState.value.selectedClip != null
        _uiState.update { state ->
            val next = hasSelected && !state.isPickingChromaColor
            state.copy(
                isPickingChromaColor = next,
                statusToast = if (next) "Tap or drag on preview to pick chroma key color" else null
            )
        }
    }

    fun pickChromaColorFromPreview(argbHex: Long) {
        val clipId = _uiState.value.selectedClipId
        if (clipId != null) {
            commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
                proj.copy(clips = proj.clips.map { c ->
                    if (c.id == clipId) c.copy(chromaKeyColorHex = argbHex) else c
                })
            }
        }
        val rgbHexStr = String.format("#%06X", (argbHex.toInt() and 0xFFFFFF))
        _uiState.update {
            it.copy(
                isPickingChromaColor = false,
                statusToast = "Chroma Key color set to $rgbHexStr"
            )
        }
    }

    // --- Multi-Layer Masking Engine ---

    fun selectMask(maskId: String?) {
        _uiState.update { it.copy(selectedMaskId = maskId) }
    }

    fun addMaskToClip(clipId: String, type: MaskType) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val mask = ClipMask(
            type = type,
            rangeStartMs = 0L,
            rangeEndMs = clip.durationMs.coerceAtLeast(400L)
        )
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id == clipId) c.copy(masks = c.masks + mask) else c
            })
        }
        _uiState.update { it.copy(selectedMaskId = mask.id, activeInspectorTab = ActiveInspectorTab.MASKS) }
    }

    fun updateClipMask(clipId: String, mask: ClipMask) {
        val st = _uiState.value
        val playhead = st.playheadMs
        val autoKf = st.autoKeyframeEnabled
        commitProjectMutation(recordUndo = false, fastMode = false, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else {
                    val localMs = (playhead - c.startTimeMs).coerceIn(0L, c.durationMs)
                    val nextMask = if (mask.keyframes.isNotEmpty() || autoKf) {
                        ShapeAndMaskEngine.upsertMaskKeyframe(mask, localMs)
                    } else mask
                    c.copy(masks = c.masks.map { m -> if (m.id == mask.id) nextMask else m })
                }
            })
        }
    }

    fun removeClipMask(clipId: String, maskId: String) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id == clipId) c.copy(masks = c.masks.filterNot { it.id == maskId }) else c
            })
        }
        _uiState.update { state ->
            state.copy(selectedMaskId = if (state.selectedMaskId == maskId) null else state.selectedMaskId)
        }
    }

    fun toggleMaskKeyframeAtPlayhead(clipId: String, maskId: String) {
        val playhead = _uiState.value.playheadMs
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else {
                    val localMs = (playhead - c.startTimeMs).coerceIn(0L, c.durationMs)
                    c.copy(masks = c.masks.map { m ->
                        if (m.id == maskId) ShapeAndMaskEngine.toggleMaskKeyframeAt(m, localMs) else m
                    })
                }
            })
        }
    }

    fun jumpToPrevMaskKeyframe(clipId: String, maskId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val mask = clip.masks.firstOrNull { it.id == maskId } ?: return
        val localMs = _uiState.value.playheadMs - clip.startTimeMs
        val prev = mask.keyframes.sortedBy { it.timeOffsetMs }.lastOrNull { it.timeOffsetMs < localMs - 85L }
        if (prev != null) seekTo(clip.startTimeMs + prev.timeOffsetMs, fastMode = false)
    }

    fun jumpToNextMaskKeyframe(clipId: String, maskId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val mask = clip.masks.firstOrNull { it.id == maskId } ?: return
        val localMs = _uiState.value.playheadMs - clip.startTimeMs
        val next = mask.keyframes.sortedBy { it.timeOffsetMs }.firstOrNull { it.timeOffsetMs > localMs + 85L }
        if (next != null) seekTo(clip.startTimeMs + next.timeOffsetMs, fastMode = false)
    }

    fun runMotionTrackMask(clipId: String, maskId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val mask = clip.masks.firstOrNull { it.id == maskId } ?: return
        _uiState.update { it.copy(isProcessingAiTask = true, statusToast = "Tracking region across frames...") }
        viewModelScope.launch {
            val kfs = withContext(Dispatchers.Default) {
                ShapeAndMaskEngine.trackMotionRegionAcrossClip(
                    context = appContext,
                    clip = clip,
                    seedCenterX = mask.centerX,
                    seedCenterY = mask.centerY,
                    regionW = mask.width,
                    regionH = mask.height
                )
            }
            commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
                proj.copy(clips = proj.clips.map { c ->
                    if (c.id != clipId) c
                    else c.copy(masks = c.masks.map { m ->
                        if (m.id == maskId) m.copy(keyframes = kfs) else m
                    })
                })
            }
            _uiState.update {
                it.copy(isProcessingAiTask = false, statusToast = "Tracked ${kfs.size} motion keyframes")
            }
        }
    }

    // --- YouTube Captions, Custom Fonts & ONNX Speech Engine ---

    fun updateClipTextStyle(
        clipId: String,
        preset: CaptionStylePreset? = null,
        textScale: Float? = null,
        align: TextAlignMode? = null,
        isBold: Boolean? = null,
        isItalic: Boolean? = null,
        textColorHex: Long? = null,
        bgColorHex: Long? = null,
        highlightColorHex: Long? = null,
        fontName: String? = null,
        fontFilePath: String? = null
    ) {
        commitProjectMutation(recordUndo = false, fastMode = false, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else {
                    val wordTimings = c.wordTimings.ifEmpty {
                        SrtParserAndFontEngine.computeWordTimings(c.textContent.ifBlank { c.name }, c.durationMs)
                    }
                    c.copy(
                        textStylePreset = preset ?: c.textStylePreset,
                        textScale = textScale?.coerceIn(0.45f, 3.0f) ?: c.textScale,
                        textAlign = align ?: c.textAlign,
                        textIsBold = isBold ?: c.textIsBold,
                        textIsItalic = isItalic ?: c.textIsItalic,
                        textColorHex = textColorHex ?: c.textColorHex,
                        textBgColorHex = bgColorHex ?: c.textBgColorHex,
                        textHighlightColorHex = highlightColorHex ?: c.textHighlightColorHex,
                        fontName = fontName ?: c.fontName,
                        fontFilePath = fontFilePath ?: c.fontFilePath,
                        wordTimings = wordTimings
                    )
                }
            })
        }
    }

    fun uploadCustomFontFolderUri(treeUri: Uri) {
        viewModelScope.launch {
            val label = MediaPipeline.resolveTreeDisplayName(appContext, treeUri)
            _uiState.update { it.copy(statusToast = "Scanning $label for .ttf/.otf fonts...") }
            val scanned = withContext(Dispatchers.IO) {
                SrtParserAndFontEngine.scanFontFolderTreeUri(appContext, treeUri)
            }
            val nextSettings = _uiState.value.appSettings.copy(
                customFontsTreeUri = treeUri.toString(),
                customFontsPathLabel = label,
                uploadedFonts = scanned
            )
            MediaPipeline.saveSettings(appContext, nextSettings)
            _uiState.update {
                it.copy(
                    appSettings = nextSettings,
                    statusToast = if (scanned.isEmpty()) "No .ttf/.otf fonts found in $label" else "Imported ${scanned.size} fonts from $label"
                )
            }
        }
    }

    fun uploadCustomFontUri(uri: Uri) {
        viewModelScope.launch {
            val entry = withContext(Dispatchers.IO) {
                SrtParserAndFontEngine.importCustomFontUri(appContext, uri)
            }
            if (entry == null) {
                _uiState.update { it.copy(statusToast = "Could not load .ttf/.otf font file") }
                return@launch
            }
            val nextFonts = (_uiState.value.appSettings.uploadedFonts.filterNot { it.filePath == entry.filePath } + entry)
            val nextSettings = _uiState.value.appSettings.copy(uploadedFonts = nextFonts)
            MediaPipeline.saveSettings(appContext, nextSettings)
            _uiState.update { it.copy(appSettings = nextSettings, statusToast = "Installed font: ${entry.name}") }

            val selId = _uiState.value.selectedClipId
            if (selId != null) {
                updateClipTextStyle(selId, fontName = entry.name, fontFilePath = entry.filePath)
            }
        }
    }

    fun importSrtFileUri(uri: Uri) {
        viewModelScope.launch {
            val rawText = withContext(Dispatchers.IO) {
                runCatching {
                    appContext.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
            }
            if (rawText.isNullOrBlank()) {
                _uiState.update { it.copy(statusToast = "Could not read .srt file") }
                return@launch
            }
            var count = 0
            var firstClipId: String? = null
            commitProjectMutation { proj ->
                val (_, baseTrack) = ensureTrackForCategory(proj.tracks, TrackCategory.TEXT, preferTop = true)
                val parsed = SrtParserAndFontEngine.parseSrtContent(rawText, baseTrack.id)
                count = parsed.size
                var nextTracks = proj.tracks
                var nextClips = proj.clips
                for (c in parsed) {
                    val (t2, c2, placed) = TimelineEngine.placeAtTimeWithAutoTrack(
                        tracks = nextTracks,
                        clips = nextClips,
                        candidate = c
                    )
                    nextTracks = t2
                    nextClips = c2
                    if (firstClipId == null) firstClipId = placed.id
                }
                proj.copy(tracks = nextTracks, clips = nextClips)
            }
            _uiState.update { state ->
                state.copy(
                    selectedClipIds = if (firstClipId != null) setOf(firstClipId!!) else state.selectedClipIds,
                    activeInspectorTab = if (firstClipId != null) ActiveInspectorTab.TEXT_STYLE else state.activeInspectorTab,
                    statusToast = "Imported $count SRT captions"
                )
            }
        }
    }

    fun runAutoCaptionsOnTimeline(
        selectedClipIds: Set<String>? = null,
        modelId: String? = null
    ) {
        val state = _uiState.value
        val project = state.project
        val chosenModelId = modelId ?: state.appSettings.selectedTranscriptionModelId
        if (modelId != null && modelId != state.appSettings.selectedTranscriptionModelId) {
            selectTranscriptionModel(modelId)
        }
        val allCandidates = project.clips.filter {
            (it.type == MediaType.AUDIO || it.type == MediaType.VIDEO) && it.uriString.isNotBlank()
        }
        val audioClips = if (!selectedClipIds.isNullOrEmpty()) {
            allCandidates.filter { it.id in selectedClipIds }
        } else {
            allCandidates
        }
        if (audioClips.isEmpty()) {
            _uiState.update { it.copy(statusToast = "Select at least one video or audio clip to transcribe") }
            return
        }
        _uiState.update {
            it.copy(
                showTranscribeDialog = false,
                isProcessingAiTask = true,
                aiTaskProgress = 0,
                aiTaskMessage = "Preparing speech transcription..."
            )
        }
        viewModelScope.launch {
            val targetTrack = project.tracks.firstOrNull { it.category == TrackCategory.TEXT }
                ?: TimelineEngine.createTrackForCategory(project.tracks, TrackCategory.TEXT)
            val result = OnnxSpeechAndMaskEngine.transcribeClips(
                context = appContext,
                audioClips = audioClips,
                targetTrackId = targetTrack.id,
                modelId = chosenModelId,
                onProgress = { pct, msg ->
                    _uiState.update { it.copy(aiTaskProgress = pct, aiTaskMessage = msg) }
                }
            )
            var firstClipId: String? = null
            if (result.captions.isNotEmpty()) {
                commitProjectMutation { proj ->
                    var nextTracks = proj.tracks
                    var nextClips = proj.clips
                    for (c in result.captions) {
                        val (t2, c2, placed) = TimelineEngine.placeAtTimeWithAutoTrack(
                            tracks = nextTracks,
                            clips = nextClips,
                            candidate = c
                        )
                        nextTracks = t2
                        nextClips = c2
                        if (firstClipId == null) firstClipId = placed.id
                    }
                    proj.copy(tracks = nextTracks, clips = nextClips)
                }
            }
            val msg = when {
                result.captions.isNotEmpty() ->
                    "Transcribed ${result.captions.size} speech caption${if (result.captions.size > 1) "s" else ""}"
                else -> result.errorMessage ?: "No audible speech transcribed from selected clips"
            }
            _uiState.update { st ->
                st.copy(
                    isProcessingAiTask = false,
                    aiTaskProgress = null,
                    aiTaskMessage = null,
                    selectedClipIds = if (firstClipId != null) setOf(firstClipId!!) else st.selectedClipIds,
                    activeInspectorTab = if (firstClipId != null) ActiveInspectorTab.TEXT_STYLE else st.activeInspectorTab,
                    statusToast = msg
                )
            }
        }
    }

    fun downloadTranscriptionModel(modelId: String) {
        val spec = OnnxSpeechAndMaskEngine.specForId(modelId)
        _uiState.update {
            it.copy(onnxDownloadProgress = 0, onnxDownloadMessage = "Downloading ${spec.displayName}...")
        }
        viewModelScope.launch {
            val res = OnnxSpeechAndMaskEngine.downloadTranscriptionModel(appContext, modelId) { pct, msg ->
                _uiState.update { it.copy(onnxDownloadProgress = pct, onnxDownloadMessage = msg) }
            }
            res.onSuccess { status ->
                val nextSettings = _uiState.value.appSettings.copy(selectedTranscriptionModelId = modelId)
                MediaPipeline.saveSettings(appContext, nextSettings)
                _uiState.update {
                    it.copy(
                        appSettings = nextSettings,
                        onnxStatus = status,
                        onnxDownloadProgress = null,
                        onnxDownloadMessage = null,
                        statusToast = "${spec.displayName} ready & active"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        onnxDownloadProgress = null,
                        onnxDownloadMessage = null,
                        statusToast = "Download failed: ${err.localizedMessage ?: "Network error"}"
                    )
                }
            }
        }
    }

    fun deleteTranscriptionModel(modelId: String) {
        val curActive = _uiState.value.appSettings.selectedTranscriptionModelId
        val status = OnnxSpeechAndMaskEngine.deleteTranscriptionModel(appContext, modelId, curActive)
        val nextSettings = _uiState.value.appSettings.copy(
            selectedTranscriptionModelId = status.activeTranscriptionModelId
        )
        MediaPipeline.saveSettings(appContext, nextSettings)
        _uiState.update {
            it.copy(
                appSettings = nextSettings,
                onnxStatus = status,
                statusToast = "Removed ${OnnxSpeechAndMaskEngine.specForId(modelId).displayName}"
            )
        }
    }

    fun downloadOnnxBundle(bundle: OnnxModelBundle) {
        if (bundle == OnnxModelBundle.WHISPER_TINY_INT8) {
            downloadTranscriptionModel("whisper_tiny_en")
            return
        }
        _uiState.update { it.copy(onnxDownloadProgress = 0, onnxDownloadMessage = "Starting download...") }
        viewModelScope.launch {
            val res = OnnxSpeechAndMaskEngine.downloadModelBundle(appContext, bundle) { pct, msg ->
                _uiState.update { it.copy(onnxDownloadProgress = pct, onnxDownloadMessage = msg) }
            }
            res.onSuccess { status ->
                val fullStatus = OnnxSpeechAndMaskEngine.getStatus(
                    appContext,
                    _uiState.value.appSettings.selectedTranscriptionModelId
                )
                _uiState.update {
                    it.copy(
                        onnxStatus = fullStatus.copy(
                            magicMaskDownloaded = status.magicMaskDownloaded,
                            magicMaskSizeMb = status.magicMaskSizeMb
                        ),
                        onnxDownloadProgress = null,
                        onnxDownloadMessage = null,
                        statusToast = "${bundle.displayName} ready on-device"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        onnxDownloadProgress = null,
                        onnxDownloadMessage = null,
                        statusToast = "Download failed: ${err.localizedMessage ?: "Network error"}"
                    )
                }
            }
        }
    }

    fun deleteOnnxModels() {
        val status = OnnxSpeechAndMaskEngine.deleteAllModels(appContext)
        _uiState.update { it.copy(onnxStatus = status, statusToast = "Cleared downloaded ONNX models") }
    }

    // --- Fairlight Audio Mastering Mixer ---

    fun updateTrackVolume(trackId: String, volume: Float) {
        commitProjectMutation(recordUndo = false, fastMode = false, pruneEmpty = false) { proj ->
            proj.copy(tracks = proj.tracks.map { t ->
                if (t.id == trackId) t.copy(volume = volume.coerceIn(0f, 2.0f)) else t
            })
        }
    }

    fun updateTrackPan(trackId: String, pan: Float) {
        commitProjectMutation(recordUndo = false, fastMode = false, pruneEmpty = false) { proj ->
            proj.copy(tracks = proj.tracks.map { t ->
                if (t.id == trackId) t.copy(pan = pan.coerceIn(-1f, 1f)) else t
            })
        }
    }

    fun toggleTrackSolo(trackId: String) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(tracks = proj.tracks.map { t ->
                if (t.id == trackId) t.copy(isSolo = !t.isSolo) else t
            })
        }
    }

    fun updateMasterVolume(volume: Float) {
        commitProjectMutation(recordUndo = false, fastMode = false, pruneEmpty = false) { proj ->
            proj.copy(masterVolume = volume.coerceIn(0f, 2.0f))
        }
    }

    fun updateMasterPlatformTarget(target: MasterPlatformTarget) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(masterPlatformTarget = target)
        }
        _uiState.update {
            it.copy(
                exportSettings = it.exportSettings.copy(masterPlatformTarget = target),
                statusToast = "Sound target: ${target.displayName} (${target.subtitle})"
            )
        }
    }

    fun startExport() {
        val state = _uiState.value
        cancelExportFn?.invoke()
        // An export needs every hardware codec the phone has; hold proxy jobs while it runs.
        proxyBuilder.held = true
        layerEngine.releaseIdleSlots()
        cancelExportFn = ExportEngine(appContext).start(
            project = state.project,
            settings = state.exportSettings,
            appSettings = state.appSettings,
            onStatus = { status ->
                _uiState.update { it.copy(exportStatus = status) }
                if (status is ExportStatus.Completed || status is ExportStatus.Failed) {
                    proxyBuilder.held = false
                }
            }
        )
    }

    fun cancelExport() {
        cancelExportFn?.invoke()
        cancelExportFn = null
        proxyBuilder.held = false
        _uiState.update { it.copy(exportStatus = ExportStatus.Idle) }
    }

    fun dismissExportStatus() {
        _uiState.update { it.copy(exportStatus = ExportStatus.Idle) }
    }

    private fun requestRenderFrame(computeScopes: Boolean, fastMode: Boolean) {
        val gen = renderGeneration.incrementAndGet()
        renderChannel.trySend(RenderRequest(computeScopes = computeScopes, fastMode = fastMode, generation = gen))
    }

    override fun onCleared() {
        renderChannel.close()
        cancelExportFn?.invoke()
        proxyBuilder.release()
        audioEngine.releaseAll()
        layerEngine.releaseAll()
        GpuPreviewCompositor.release()
        super.onCleared()
    }
}
