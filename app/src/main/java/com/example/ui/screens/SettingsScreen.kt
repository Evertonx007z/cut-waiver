package com.example.ui.screens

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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FontDownload
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VideoSettings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.OnnxModelBundle
import com.example.engine.OnnxModelStatus
import com.example.engine.OnnxSpeechAndMaskEngine
import com.example.model.AppSettings
import com.example.model.ExportFormat
import com.example.model.MasterPlatformTarget
import com.example.model.PreviewQualityRatio
import com.example.model.ResolutionPreset
import com.example.model.VideoCodecOption
import com.example.ui.theme.LocalGradenColors
import java.util.Locale

private enum class SettingsTab(val label: String, val icon: ImageVector) {
    GENERAL("General", Icons.Rounded.Settings),
    AI("AI Models", Icons.Rounded.AutoAwesome),
    RENDERING("Rendering", Icons.Rounded.Speed),
    EXPORT("Export", Icons.Rounded.IosShare)
}

@Composable
fun SettingsScreen(
    appSettings: AppSettings,
    onnxStatus: OnnxModelStatus,
    onnxDownloadProgress: Int?,
    onnxDownloadMessage: String?,
    onBack: () -> Unit,
    onSelectProxyRatio: (PreviewQualityRatio) -> Unit,
    onSelectPreviewRatio: (PreviewQualityRatio) -> Unit,
    onPickProjectsFolder: () -> Unit,
    onResetProjectsFolder: () -> Unit,
    onPickExportsFolder: () -> Unit,
    onResetExportsFolder: () -> Unit,
    onUploadCustomFont: () -> Unit,
    onToggleAutoSave: (Boolean) -> Unit = {},
    onSelectAutoSaveInterval: (Int) -> Unit = {},
    onSetDefaultImageDuration: (Long) -> Unit = {},
    onSelectTranscriptionModel: (String) -> Unit = {},
    onDownloadTranscriptionModel: (String) -> Unit = {},
    onDeleteTranscriptionModel: (String) -> Unit = {},
    onToggleEditFriendlyImport: (Boolean) -> Unit = {},
    onUpdateDefaultExport: (
        ExportFormat,
        VideoCodecOption,
        ResolutionPreset,
        Int,
        MasterPlatformTarget,
        Boolean
    ) -> Unit = { _, _, _, _, _, _ -> },
    onDownloadOnnxBundle: (OnnxModelBundle) -> Unit,
    onDeleteOnnxModels: () -> Unit
) {
    val colors = LocalGradenColors.current
    var selectedTab by rememberSaveable { mutableStateOf(SettingsTab.GENERAL) }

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
                .testTag("settings_screen_root"),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.panel)
                    .border(0.5.dp, colors.borderSubtle)
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = colors.textPrimary
                        )
                    }
                    Column {
                        Text(
                            text = "Cut Weaver Settings",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = colors.textPrimary
                        )
                        Text(
                            text = "General · AI Models · Rendering · Default Export",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textSecondary
                        )
                    }
                }
                Button(
                    onClick = onBack,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("settings_done_button")
                ) {
                    Text("Done", style = MaterialTheme.typography.labelLarge)
                }
            }

            // 4-Tab Bar (General / AI / Rendering / Export)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.panel.copy(alpha = 0.72f))
                    .border(0.5.dp, colors.borderSubtle)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingsTab.entries.forEach { tab ->
                    val isSelected = selectedTab == tab
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSelected) colors.accentContainer else colors.card)
                            .border(
                                width = if (isSelected) 1.2.dp else 0.6.dp,
                                color = if (isSelected) colors.accent else colors.borderSubtle,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { selectedTab = tab }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                            .testTag("settings_tab_${tab.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                            tint = if (isSelected) colors.accent else colors.textSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = if (isSelected) colors.accent else colors.textPrimary
                        )
                    }
                }
            }

            // Tab Body
            Column(
                modifier = Modifier
                    .weight(1f)
                    .widthIn(max = 700.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                when (selectedTab) {
                    SettingsTab.GENERAL -> {
                        // Default Imported Photo / Image Duration
                        SectionCard(
                            title = "Default Imported Image Duration",
                            icon = Icons.Rounded.Image,
                            tint = colors.clipBlue
                        ) {
                            val secStr = String.format(Locale.US, "%.1fs", appSettings.defaultImageDurationMs / 1000f)
                            Text(
                                text = "Still images added from Files will use $secStr as their initial timeline length.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(2000L, 3000L, 5000L, 8000L, 10000L).forEach { durMs ->
                                    val isSelected = appSettings.defaultImageDurationMs == durMs
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (isSelected) colors.accentContainer else colors.panel)
                                            .border(
                                                width = if (isSelected) 1.3.dp else 0.7.dp,
                                                color = if (isSelected) colors.accent else colors.borderSubtle,
                                                shape = RoundedCornerShape(12.dp)
                                            )
                                            .clickable { onSetDefaultImageDuration(durMs) }
                                            .padding(vertical = 8.dp)
                                            .testTag("settings_img_dur_${durMs / 1000}s"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "${durMs / 1000}s",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                            color = if (isSelected) colors.accent else colors.textPrimary
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Custom Step ($secStr)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.textSecondary
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SmallStepChip("-0.5s") {
                                        onSetDefaultImageDuration((appSettings.defaultImageDurationMs - 500L).coerceAtLeast(500L))
                                    }
                                    SmallStepChip("+0.5s") {
                                        onSetDefaultImageDuration((appSettings.defaultImageDurationMs + 500L).coerceAtMost(120_000L))
                                    }
                                }
                            }
                        }

                        // Auto-Save (5s default)
                        SectionCard(title = "Auto-Save (.cwaiver)", icon = Icons.Rounded.Save, tint = colors.audioGreen) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Background Auto-Save",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.textPrimary
                                    )
                                    Text(
                                        text = "Automatically saves edits every ${appSettings.autoSaveIntervalSec}s while editing.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textSecondary
                                    )
                                }
                                Switch(
                                    checked = appSettings.autoSaveEnabled,
                                    onCheckedChange = onToggleAutoSave,
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = colors.canvas,
                                        checkedTrackColor = colors.audioGreen,
                                        uncheckedThumbColor = colors.textSecondary,
                                        uncheckedTrackColor = colors.panel
                                    ),
                                    modifier = Modifier.testTag("settings_autosave_switch")
                                )
                            }

                            if (appSettings.autoSaveEnabled) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(5, 10, 30, 60).forEach { sec ->
                                        val isSelected = appSettings.autoSaveIntervalSec == sec
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .minimumInteractiveComponentSize()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(if (isSelected) colors.audioGreenContainer else colors.panel)
                                                .border(
                                                    width = if (isSelected) 1.3.dp else 0.7.dp,
                                                    color = if (isSelected) colors.audioGreen else colors.borderSubtle,
                                                    shape = RoundedCornerShape(12.dp)
                                                )
                                                .clickable { onSelectAutoSaveInterval(sec) }
                                                .padding(vertical = 8.dp)
                                                .testTag("settings_autosave_interval_${sec}s"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "${sec}s",
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                                color = if (isSelected) colors.audioGreen else colors.textPrimary
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Storage Locations
                        SectionCard(title = "Storage Folders (SAF)", icon = Icons.Rounded.FolderOpen, tint = colors.clipBlue) {
                            StorageLocationRow(
                                icon = Icons.Rounded.FolderOpen,
                                title = "Project Files (.cwaiver)",
                                pathLabel = appSettings.customProjectsPathLabel,
                                hasCustomTree = appSettings.customProjectsTreeUri != null,
                                onPick = onPickProjectsFolder,
                                onReset = onResetProjectsFolder,
                                pickTag = "settings_pick_projects_folder",
                                resetTag = "settings_reset_projects_folder"
                            )

                            StorageLocationRow(
                                icon = Icons.Rounded.Movie,
                                title = "Exported Videos (.mp4 / .mov)",
                                pathLabel = appSettings.customExportsPathLabel,
                                hasCustomTree = appSettings.customExportsTreeUri != null,
                                onPick = onPickExportsFolder,
                                onReset = onResetExportsFolder,
                                pickTag = "settings_pick_exports_folder",
                                resetTag = "settings_reset_exports_folder"
                            )
                        }

                        // Custom Typography Folder (.ttf / .otf)
                        SectionCard(title = "Custom Font Folder (.ttf / .otf)", icon = Icons.Rounded.FontDownload, tint = colors.accent) {
                            Text(
                                text = "Select a folder containing .ttf or .otf fonts. Cut Weaver scans it at startup and previews every font live.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )
                            Text(
                                text = "Folder: ${appSettings.customFontsPathLabel} (${appSettings.uploadedFonts.size} fonts)",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (appSettings.customFontsTreeUri != null) colors.accent else colors.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Button(
                                onClick = onUploadCustomFont,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.cardHigh,
                                    contentColor = colors.accent
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("settings_upload_font_button")
                            ) {
                                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Select Font Folder")
                            }
                        }
                    }

                    SettingsTab.AI -> {
                        SectionCard(
                            title = "Whisper Speech Transcription Models (4 Models)",
                            icon = Icons.Rounded.AutoAwesome,
                            tint = colors.audioGreen
                        ) {
                            Text(
                                text = "Choose any quantized on-device Whisper ONNX model. Downloaded models run 100% locally for real speech-to-text captions.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )

                            if (onnxDownloadProgress != null) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "${onnxDownloadMessage ?: "Downloading..."} ($onnxDownloadProgress%)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.accent
                                    )
                                    LinearProgressIndicator(
                                        progress = { (onnxDownloadProgress / 100f).coerceIn(0f, 1f) },
                                        color = colors.accent,
                                        trackColor = colors.panel,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }

                            OnnxSpeechAndMaskEngine.WHISPER_MODELS.forEach { spec ->
                                val isDownloaded = spec.id in onnxStatus.downloadedModelIds
                                val isSelected = appSettings.selectedTranscriptionModelId == spec.id
                                val sizeMb = onnxStatus.modelSizesMb[spec.id]
                                WhisperModelRow(
                                    title = spec.displayName,
                                    subtitle = if (isDownloaded && sizeMb != null) {
                                        String.format(Locale.US, "%s · Ready (%.1f MB)", spec.subtitle, sizeMb)
                                    } else {
                                        "${spec.subtitle} · ~${spec.approxSizeMb} MB"
                                    },
                                    isDownloaded = isDownloaded,
                                    isSelected = isSelected,
                                    busy = onnxDownloadProgress != null,
                                    onSelect = { onSelectTranscriptionModel(spec.id) },
                                    onDownload = { onDownloadTranscriptionModel(spec.id) },
                                    onDelete = { onDeleteTranscriptionModel(spec.id) },
                                    testTag = "settings_whisper_${spec.id}"
                                )
                            }
                        }

                        SectionCard(
                            title = "Magic Subject Segmentation",
                            icon = Icons.Rounded.AutoAwesome,
                            tint = colors.clipBlue
                        ) {
                            OnnxModelBundleRow(
                                title = OnnxModelBundle.MAGIC_MASK_U2NETP.displayName,
                                subtitle = if (onnxStatus.magicMaskDownloaded) {
                                    String.format(Locale.US, "Ready · %.1f MB on disk", onnxStatus.magicMaskSizeMb)
                                } else {
                                    "~4.7 MB · Foreground subject AI cutout matte"
                                },
                                downloaded = onnxStatus.magicMaskDownloaded,
                                busy = onnxDownloadProgress != null,
                                onDownload = { onDownloadOnnxBundle(OnnxModelBundle.MAGIC_MASK_U2NETP) },
                                testTag = "settings_download_u2netp"
                            )

                            if (onnxStatus.whisperDownloaded || onnxStatus.magicMaskDownloaded) {
                                HorizontalDivider(color = colors.borderSubtle)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    TextButton(
                                        onClick = onDeleteOnnxModels,
                                        modifier = Modifier.testTag("settings_delete_onnx_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Clear ONNX Models",
                                            tint = colors.error,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Remove All Downloaded Models", color = colors.error)
                                    }
                                }
                            }
                        }
                    }

                    SettingsTab.RENDERING -> {
                        SectionCard(title = "Playback & Proxy Resolution", icon = Icons.Rounded.Speed, tint = colors.accent) {
                            Text(
                                text = "Paused frames always render at crisp 1:1 native quality so color, effects, masks, and shapes preview cleanly. Active playback uses these ratios.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Native Playback Ratio (${appSettings.previewQualityRatio.subtitle})",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.textPrimary
                                )
                                RatioSelectorRow(
                                    selected = appSettings.previewQualityRatio,
                                    onSelect = onSelectPreviewRatio,
                                    tagPrefix = "settings_preview_ratio"
                                )
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Proxy Playback Ratio (${appSettings.proxyRatio.subtitle})",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.textPrimary
                                )
                                RatioSelectorRow(
                                    selected = appSettings.proxyRatio,
                                    onSelect = onSelectProxyRatio,
                                    tagPrefix = "settings_proxy_ratio"
                                )
                            }
                        }

                        SectionCard(
                            title = "Edit-Friendly Video Pipeline",
                            icon = Icons.Rounded.VideoSettings,
                            tint = colors.audioGreen
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Also keep a seekable MP4 copy of imported videos",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.textPrimary
                                    )
                                    Text(
                                        text = "Lightweight playback and scrub proxies are always built in the background. This additionally keeps a stream-copied, exactly-seekable copy of each import, which makes some fragmented or content:// sources frame-accurate at rest. The original is never replaced.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textSecondary
                                    )
                                }
                                Switch(
                                    checked = appSettings.convertMediaToEditFriendly,
                                    onCheckedChange = onToggleEditFriendlyImport,
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = colors.canvas,
                                        checkedTrackColor = colors.audioGreen,
                                        uncheckedThumbColor = colors.textSecondary,
                                        uncheckedTrackColor = colors.panel
                                    ),
                                    modifier = Modifier.testTag("settings_edit_friendly_switch")
                                )
                            }

                        }
                    }

                    SettingsTab.EXPORT -> {
                        SectionCard(
                            title = "Default Video Export Profile",
                            icon = Icons.Rounded.IosShare,
                            tint = colors.accent
                        ) {
                            Text(
                                text = "New projects inherit these defaults on the Export screen.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )

                            SettingPillGroup(
                                label = "Video Codec",
                                options = VideoCodecOption.entries,
                                selected = appSettings.defaultExportCodec,
                                labelOf = { it.label },
                                onSelect = {
                                    onUpdateDefaultExport(
                                        appSettings.defaultExportFormat,
                                        it,
                                        appSettings.defaultExportResolution,
                                        appSettings.defaultExportFps,
                                        appSettings.defaultMasterPlatformTarget,
                                        appSettings.defaultNormalizeAudio
                                    )
                                }
                            )

                            SettingPillGroup(
                                label = "Default Resolution",
                                options = listOf(ResolutionPreset.TIMELINE, ResolutionPreset.P720, ResolutionPreset.P1440, ResolutionPreset.UHD_4K),
                                selected = appSettings.defaultExportResolution,
                                labelOf = { it.label },
                                onSelect = {
                                    onUpdateDefaultExport(
                                        appSettings.defaultExportFormat,
                                        appSettings.defaultExportCodec,
                                        it,
                                        appSettings.defaultExportFps,
                                        appSettings.defaultMasterPlatformTarget,
                                        appSettings.defaultNormalizeAudio
                                    )
                                }
                            )

                            SettingPillGroup(
                                label = "Frame Rate",
                                options = listOf(24, 30, 60),
                                selected = appSettings.defaultExportFps,
                                labelOf = { "${it} fps" },
                                onSelect = {
                                    onUpdateDefaultExport(
                                        appSettings.defaultExportFormat,
                                        appSettings.defaultExportCodec,
                                        appSettings.defaultExportResolution,
                                        it,
                                        appSettings.defaultMasterPlatformTarget,
                                        appSettings.defaultNormalizeAudio
                                    )
                                }
                            )
                        }

                        SectionCard(
                            title = "Default Loudness Mastering",
                            icon = Icons.Rounded.GraphicEq,
                            tint = colors.audioGreen
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Auto-Normalize Audio on Export",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.textPrimary
                                    )
                                    Text(
                                        text = "Applies Fairlight true-peak ceiling & platform LUFS target.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textSecondary
                                    )
                                }
                                Switch(
                                    checked = appSettings.defaultNormalizeAudio,
                                    onCheckedChange = {
                                        onUpdateDefaultExport(
                                            appSettings.defaultExportFormat,
                                            appSettings.defaultExportCodec,
                                            appSettings.defaultExportResolution,
                                            appSettings.defaultExportFps,
                                            appSettings.defaultMasterPlatformTarget,
                                            it
                                        )
                                    },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = colors.canvas,
                                        checkedTrackColor = colors.audioGreen,
                                        uncheckedThumbColor = colors.textSecondary,
                                        uncheckedTrackColor = colors.panel
                                    )
                                )
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                MasterPlatformTarget.entries.forEach { target ->
                                    val isSelected = appSettings.defaultMasterPlatformTarget == target
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (isSelected) colors.audioGreenContainer else colors.panel)
                                            .border(
                                                width = if (isSelected) 1.2.dp else 0.6.dp,
                                                color = if (isSelected) colors.audioGreen else colors.borderSubtle,
                                                shape = RoundedCornerShape(10.dp)
                                            )
                                            .clickable {
                                                onUpdateDefaultExport(
                                                    appSettings.defaultExportFormat,
                                                    appSettings.defaultExportCodec,
                                                    appSettings.defaultExportResolution,
                                                    appSettings.defaultExportFps,
                                                    target,
                                                    appSettings.defaultNormalizeAudio
                                                )
                                            }
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = target.displayName,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (isSelected) colors.audioGreen else colors.textPrimary
                                        )
                                        Text(
                                            text = target.subtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.textSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun SmallStepChip(label: String, onClick: () -> Unit) {
    val colors = LocalGradenColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(colors.panel)
            .border(0.7.dp, colors.border, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = colors.accent)
    }
}

@Composable
private fun <T> SettingPillGroup(
    label: String,
    options: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit
) {
    val colors = LocalGradenColors.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { opt ->
                val isSelected = opt == selected
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSelected) colors.accentContainer else colors.panel)
                        .border(
                            width = if (isSelected) 1.2.dp else 0.7.dp,
                            color = if (isSelected) colors.accent else colors.borderSubtle,
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable { onSelect(opt) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = labelOf(opt),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isSelected) colors.accent else colors.textPrimary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun WhisperModelRow(
    title: String,
    subtitle: String,
    isDownloaded: Boolean,
    isSelected: Boolean,
    busy: Boolean,
    onSelect: () -> Unit,
    onDownload: () -> Unit,
    onDelete: () -> Unit,
    testTag: String
) {
    val colors = LocalGradenColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isSelected) colors.accentContainer.copy(alpha = 0.45f) else colors.panel)
            .border(
                width = if (isSelected) 1.2.dp else 0.6.dp,
                color = when {
                    isSelected -> colors.accent
                    isDownloaded -> colors.audioGreen.copy(alpha = 0.55f)
                    else -> colors.borderSubtle
                },
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onSelect)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = if (isDownloaded) Icons.Rounded.CheckCircle else Icons.Rounded.Download,
            contentDescription = title,
            tint = if (isDownloaded) colors.audioGreen else colors.accent,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (isSelected) {
                    Text(
                        text = "ACTIVE",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.accent
                    )
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (isDownloaded) {
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete $title",
                    tint = colors.error,
                    modifier = Modifier.size(18.dp)
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.accentContainer)
                    .border(0.8.dp, colors.accent, RoundedCornerShape(10.dp))
                    .clickable(enabled = !busy) { onDownload() }
                    .padding(horizontal = 10.dp, vertical = 7.dp)
                    .testTag("${testTag}_download")
            ) {
                Text(
                    text = "Download",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.accent
                )
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    icon: ImageVector,
    tint: Color,
    content: @Composable () -> Unit
) {
    val colors = LocalGradenColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(colors.card)
            .border(0.8.dp, colors.borderSubtle, RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(tint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(17.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary
            )
        }
        content()
    }
}

@Composable
private fun RatioSelectorRow(
    selected: PreviewQualityRatio,
    onSelect: (PreviewQualityRatio) -> Unit,
    tagPrefix: String
) {
    val colors = LocalGradenColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        PreviewQualityRatio.entries.forEach { ratio ->
            val isSelected = selected == ratio
            Box(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isSelected) colors.accentContainer else colors.panel)
                    .border(
                        width = if (isSelected) 1.3.dp else 0.7.dp,
                        color = if (isSelected) colors.accent else colors.borderSubtle,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .clickable { onSelect(ratio) }
                    .padding(vertical = 10.dp)
                    .testTag("${tagPrefix}_${ratio.label}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = ratio.label,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isSelected) colors.accent else colors.textPrimary
                )
            }
        }
    }
}

@Composable
private fun StorageLocationRow(
    icon: ImageVector,
    title: String,
    pathLabel: String,
    hasCustomTree: Boolean,
    onPick: () -> Unit,
    onReset: () -> Unit,
    pickTag: String,
    resetTag: String
) {
    val colors = LocalGradenColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.panel)
            .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(icon, contentDescription = title, tint = colors.accent, modifier = Modifier.size(19.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
            Text(
                text = pathLabel,
                style = MaterialTheme.typography.bodySmall,
                color = if (hasCustomTree) colors.accent else colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (hasCustomTree) {
            IconButton(
                onClick = onReset,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(36.dp)
                    .testTag(resetTag)
            ) {
                Icon(Icons.Rounded.RestartAlt, contentDescription = "Reset $title", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
            }
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(colors.card)
                .border(0.8.dp, colors.border, RoundedCornerShape(10.dp))
                .clickable(onClick = onPick)
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag(pickTag)
        ) {
            Text(text = "Folder", style = MaterialTheme.typography.labelMedium, color = colors.accent)
        }
    }
}

@Composable
private fun OnnxModelBundleRow(
    title: String,
    subtitle: String,
    downloaded: Boolean,
    busy: Boolean,
    onDownload: () -> Unit,
    testTag: String
) {
    val colors = LocalGradenColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.panel)
            .border(0.6.dp, if (downloaded) colors.audioGreen.copy(alpha = 0.6f) else colors.borderSubtle, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = if (downloaded) Icons.Rounded.CheckCircle else Icons.Rounded.Download,
            contentDescription = title,
            tint = if (downloaded) colors.audioGreen else colors.accent,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
            Text(text = subtitle, style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(if (downloaded) colors.audioGreenContainer else colors.accentContainer)
                .border(0.8.dp, if (downloaded) colors.audioGreen else colors.accent, RoundedCornerShape(10.dp))
                .clickable(enabled = !busy) { onDownload() }
                .padding(horizontal = 10.dp, vertical = 7.dp)
                .testTag(testTag)
        ) {
            Text(
                text = if (downloaded) "Update" else "Download",
                style = MaterialTheme.typography.labelMedium,
                color = if (downloaded) colors.audioGreen else colors.accent
            )
        }
    }
}
