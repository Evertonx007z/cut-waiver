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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.engine.estimateExportSizeBytes
import com.example.engine.formatBytesHuman
import com.example.engine.formatTimecode
import com.example.model.BitDepthOption
import com.example.model.ExportFormat
import com.example.model.ExportStatus
import com.example.model.MasterPlatformTarget
import com.example.model.ResolutionPreset
import com.example.model.VideoCodecOption
import com.example.ui.theme.LocalGradenColors
import com.example.ui.theme.TimecodeSmallStyle
import com.example.viewmodel.EditorUiState

@Composable
fun ExportScreen(
    uiState: EditorUiState,
    onClose: () -> Unit,
    onSelectCodec: (VideoCodecOption) -> Unit,
    onSelectResolution: (ResolutionPreset) -> Unit,
    onUpdateCustomResolution: (Int, Int) -> Unit,
    onSelectFps: (Int) -> Unit,
    onSelectMasterTarget: (MasterPlatformTarget) -> Unit = {},
    onToggleNormalizeAudio: () -> Unit = {},
    onPickExportsFolder: () -> Unit = {},
    onResetExportsFolder: () -> Unit = {},
    onRenderClick: () -> Unit,
    onCancelExport: () -> Unit,
    onDismissExportStatus: () -> Unit
) {
    val colors = LocalGradenColors.current
    val settings = uiState.exportSettings
    val estBytes = estimateExportSizeBytes(uiState.project.totalDurationMs, settings.bitrateMbps)

    var customWText by remember(settings.customWidth) { mutableStateOf(settings.customWidth.toString()) }
    var customHText by remember(settings.customHeight) { mutableStateOf(settings.customHeight.toString()) }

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
                .windowInsetsPadding(WindowInsets.navigationBars),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Bar matching Graden Screen 4
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("export_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close Export",
                        tint = colors.textPrimary
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Column {
                    Text(
                        text = "Export",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "${uiState.project.name} · ${formatTimecode(uiState.project.totalDurationMs, settings.fps)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }
            }

            // Scrollable Settings Body
            Column(
                modifier = Modifier
                    .weight(1f)
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Format: MP4 only. MOV would need a real QuickTime muxer; the exporter rejects
                // it rather than writing MP4 bytes under a .mov name.
                SettingRow(label = "Format") {
                    Text(
                        text = "MP4",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textPrimary
                    )
                }

                // Location Row: default is Movies/Cut Weaver (MediaStore). Tapping opens the
                // system folder picker; a chosen tree receives an extra copy at render end.
                SettingRow(label = "Location") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = uiState.appSettings.customExportsPathLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (uiState.appSettings.customExportsTreeUri != null) {
                            TextButton(onClick = onResetExportsFolder) {
                                Text("Default", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                            }
                        }
                        TextButton(onClick = onPickExportsFolder) {
                            Text("Change", style = MaterialTheme.typography.labelMedium, color = colors.accent)
                        }
                    }
                }

                HorizontalDivider(color = colors.borderSubtle)

                Text(
                    text = "VIDEO",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textMuted
                )

                // Codec: H.264 / H.265
                SettingRow(label = "Codec") {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        VideoCodecOption.entries.forEach { codec ->
                            SegmentedPill(
                                label = codec.label,
                                selected = settings.codec == codec,
                                onClick = { onSelectCodec(codec) },
                                testTag = "export_codec_${codec.label.lowercase()}"
                            )
                        }
                    }
                }

                // Encoder: HW Qualcomm
                SettingRow(label = "Encoder") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(colors.audioGreenContainer)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (uiState.hwEncoderSupported) "HW" else "SW",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.audioGreen
                            )
                        }
                        Text(
                            text = uiState.hwEncoderName,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textPrimary
                        )
                    }
                }

                // Bit depth: 8-bit only. 10-bit/HDR encode is deferred; the setting is not
                // offered rather than silently ignored.
                SettingRow(label = "Bit depth") {
                    Text(
                        text = "8-bit",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textPrimary
                    )
                }

                val effectiveW = if (settings.resolutionPreset == ResolutionPreset.TIMELINE) uiState.project.width else settings.effectiveWidth
                val effectiveH = if (settings.resolutionPreset == ResolutionPreset.TIMELINE) uiState.project.height else settings.effectiveHeight

                // Resolution Header + Grid
                SettingRow(label = "Resolution") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "$effectiveW × $effectiveH",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textPrimary
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(colors.card)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = settings.resolutionPreset.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary
                            )
                        }
                    }
                }

                if (effectiveW != uiState.project.width || effectiveH != uiState.project.height) {
                    Text(
                        text = "Auto-scaling element positions & keyframes from ${uiState.project.width}×${uiState.project.height} → ${effectiveW}×${effectiveH}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.accent
                    )
                }

                // 3-column Resolution Presets Grid matching Graden
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ResolutionPresetCard(
                            preset = ResolutionPreset.TIMELINE,
                            overrideSublabel = "${uiState.project.width}×${uiState.project.height}",
                            selected = settings.resolutionPreset == ResolutionPreset.TIMELINE,
                            onClick = { onSelectResolution(ResolutionPreset.TIMELINE) },
                            modifier = Modifier.weight(1f)
                        )
                        ResolutionPresetCard(
                            preset = ResolutionPreset.P720,
                            selected = settings.resolutionPreset == ResolutionPreset.P720,
                            onClick = { onSelectResolution(ResolutionPreset.P720) },
                            modifier = Modifier.weight(1f)
                        )
                        ResolutionPresetCard(
                            preset = ResolutionPreset.P1440,
                            selected = settings.resolutionPreset == ResolutionPreset.P1440,
                            onClick = { onSelectResolution(ResolutionPreset.P1440) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ResolutionPresetCard(
                            preset = ResolutionPreset.UHD_4K,
                            selected = settings.resolutionPreset == ResolutionPreset.UHD_4K,
                            onClick = { onSelectResolution(ResolutionPreset.UHD_4K) },
                            modifier = Modifier.weight(1f)
                        )
                        ResolutionPresetCard(
                            preset = ResolutionPreset.UHD_8K,
                            selected = settings.resolutionPreset == ResolutionPreset.UHD_8K,
                            onClick = { onSelectResolution(ResolutionPreset.UHD_8K) },
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }

                // Custom Width x Height Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Custom",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                        modifier = Modifier.width(64.dp)
                    )
                    OutlinedTextField(
                        value = customWText,
                        onValueChange = { raw ->
                            customWText = raw.filter { it.isDigit() }.take(4)
                            val w = customWText.toIntOrNull()
                            val h = customHText.toIntOrNull() ?: settings.customHeight
                            if (w != null && w >= 320) onUpdateCustomResolution(w, h)
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.border,
                            focusedTextColor = colors.textPrimary,
                            unfocusedTextColor = colors.textPrimary
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Text("×", color = colors.textMuted)
                    OutlinedTextField(
                        value = customHText,
                        onValueChange = { raw ->
                            customHText = raw.filter { it.isDigit() }.take(4)
                            val w = customWText.toIntOrNull() ?: settings.customWidth
                            val h = customHText.toIntOrNull()
                            if (h != null && h >= 240) onUpdateCustomResolution(w, h)
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.border,
                            focusedTextColor = colors.textPrimary,
                            unfocusedTextColor = colors.textPrimary
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }

                // Frame rate Row
                SettingRow(label = "Frame rate") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = colors.textMuted,
                            modifier = Modifier.size(14.dp)
                        )
                        listOf(24, 30, 60).forEach { fpsOpt ->
                            SegmentedPill(
                                label = "$fpsOpt fps",
                                selected = settings.fps == fpsOpt,
                                onClick = { onSelectFps(fpsOpt) },
                                testTag = "export_fps_$fpsOpt"
                            )
                        }
                    }
                }

                HorizontalDivider(color = colors.borderSubtle)

                Text(
                    text = "AUDIO MASTERING",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textMuted
                )

                SettingRow(label = "Auto-Normalize Audio") {
                    Switch(
                        checked = settings.normalizeAudio,
                        onCheckedChange = { onToggleNormalizeAudio() },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                            checkedTrackColor = colors.audioGreen,
                            uncheckedTrackColor = colors.card
                        ),
                        modifier = Modifier.testTag("export_normalize_audio_switch")
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Platform Target (${settings.masterPlatformTarget.subtitle})",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MasterPlatformTarget.entries.forEach { target ->
                            val selected = settings.masterPlatformTarget == target
                            Column(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) colors.audioGreenContainer else colors.card)
                                    .border(
                                        width = if (selected) 1.2.dp else 0.6.dp,
                                        color = if (selected) colors.audioGreen else colors.borderSubtle,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .clickable { onSelectMasterTarget(target) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                    .testTag("export_master_target_${target.name.lowercase()}")
                            ) {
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
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
            }

            // Bottom Sticky Render Bar matching Graden Screen 4
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.panel)
                    .border(0.6.dp, colors.borderSubtle)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val barW = if (settings.resolutionPreset == ResolutionPreset.TIMELINE) uiState.project.width else settings.effectiveWidth
                val barH = if (settings.resolutionPreset == ResolutionPreset.TIMELINE) uiState.project.height else settings.effectiveHeight
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${settings.codec.label} · ${barW}×${barH} · ${settings.fps} fps",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "${settings.bitrateMbps} Mbps · ≈ ${formatBytesHuman(estBytes)} · ${if (settings.normalizeAudio) settings.masterPlatformTarget.displayName else "Raw Audio"}",
                        style = TimecodeSmallStyle,
                        color = colors.textSecondary
                    )
                }

                Button(
                    onClick = onRenderClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(48.dp)
                        .testTag("export_render_button")
                ) {
                    Text(
                        text = "Render",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }
            }
        }
    }

    // Export Progress / Result Dialog
    when (val status = uiState.exportStatus) {
        is ExportStatus.Rendering -> {
            AlertDialog(
                onDismissRequest = {},
                containerColor = colors.panel,
                title = { Text("Rendering Video", color = colors.textPrimary) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(status.stageLabel, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                        LinearProgressIndicator(
                            progress = { (status.progressPercent / 100f).coerceIn(0f, 1f) },
                            color = colors.accent,
                            trackColor = colors.card,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "${status.progressPercent}%" +
                                (status.estimatedRemainingMs?.let { etaMs ->
                                    val secs = (etaMs / 1000L).coerceAtLeast(1L)
                                    val m = secs / 60
                                    val s = secs % 60
                                    if (m > 0) " · ~${m}m ${s}s remaining" else " · ~${s}s remaining"
                                } ?: ""),
                            style = TimecodeSmallStyle,
                            color = colors.accent
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = onCancelExport) {
                        Text("Cancel", color = colors.error)
                    }
                }
            )
        }

        is ExportStatus.Completed -> {
            AlertDialog(
                onDismissRequest = onDismissExportStatus,
                containerColor = colors.panel,
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = colors.audioGreen,
                        modifier = Modifier.size(32.dp)
                    )
                },
                title = { Text("Export Complete", color = colors.textPrimary) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Saved to ${uiState.appSettings.customExportsPathLabel} (${formatBytesHuman(status.fileSizeBytes)})",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary
                        )
                        Text(
                            text = status.outputPath,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textMuted
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = onDismissExportStatus,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Text("Done")
                    }
                }
            )
        }

        is ExportStatus.Failed -> {
            AlertDialog(
                onDismissRequest = onDismissExportStatus,
                containerColor = colors.panel,
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = colors.error,
                        modifier = Modifier.size(32.dp)
                    )
                },
                title = { Text("Export Failed", color = colors.textPrimary) },
                text = {
                    Text(status.message, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                },
                confirmButton = {
                    TextButton(onClick = onDismissExportStatus) {
                        Text("OK", color = colors.accent)
                    }
                }
            )
        }

        ExportStatus.Idle -> Unit
    }
}

@Composable
private fun SettingRow(
    label: String,
    content: @Composable () -> Unit
) {
    val colors = LocalGradenColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary
        )
        content()
    }
}

@Composable
private fun SegmentedPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val colors = LocalGradenColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) colors.accent else colors.card)
            .border(0.6.dp, if (selected) colors.accent else colors.border, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
            .testTag(testTag)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else colors.textPrimary
        )
    }
}

@Composable
private fun ResolutionPresetCard(
    preset: ResolutionPreset,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    overrideSublabel: String? = null
) {
    val colors = LocalGradenColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) colors.accentContainer else colors.card)
            .border(
                width = if (selected) 1.2.dp else 0.6.dp,
                color = if (selected) colors.accent else colors.borderSubtle,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 8.dp)
            .testTag("export_res_${preset.name.lowercase()}"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = preset.label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) colors.accent else colors.textPrimary
        )
        Text(
            text = overrideSublabel ?: preset.sublabel,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textMuted
        )
    }
}
