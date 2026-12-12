package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.model.AppSettings
import com.example.model.PreviewQualityRatio
import com.example.ui.theme.LocalGradenColors

@Composable
fun SettingsDialog(
    appSettings: AppSettings,
    onDismiss: () -> Unit,
    onSelectProxyRatio: (PreviewQualityRatio) -> Unit,
    onSelectPreviewRatio: (PreviewQualityRatio) -> Unit,
    onPickProjectsFolder: () -> Unit,
    onResetProjectsFolder: () -> Unit,
    onPickExportsFolder: () -> Unit,
    onResetExportsFolder: () -> Unit
) {
    val colors = LocalGradenColors.current

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = colors.panel,
            shape = RoundedCornerShape(22.dp),
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .border(0.8.dp, colors.border, RoundedCornerShape(22.dp))
                .testTag("settings_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = "Cut Weaver Settings",
                            tint = colors.accent,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = "Studio Settings",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = colors.textPrimary
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("settings_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close Settings",
                            tint = colors.textSecondary
                        )
                    }
                }

                // Preview Quality Ratio Section
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Speed,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Preview Quality Ratio",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.textPrimary
                        )
                    }
                    Text(
                        text = "Used when Native mode is active (${appSettings.previewQualityRatio.subtitle}).",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                    RatioSelectorRow(
                        selected = appSettings.previewQualityRatio,
                        onSelect = onSelectPreviewRatio,
                        tagPrefix = "settings_preview_ratio"
                    )
                }

                // Proxy Ratio Section
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Speed,
                            contentDescription = null,
                            tint = colors.clipBlue,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Proxy Resolution Ratio",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.textPrimary
                        )
                    }
                    Text(
                        text = "Used when Proxy toggle is ON (${appSettings.proxyRatio.subtitle}).",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                    RatioSelectorRow(
                        selected = appSettings.proxyRatio,
                        onSelect = onSelectProxyRatio,
                        tagPrefix = "settings_proxy_ratio"
                    )
                }

                HorizontalDivider(color = colors.borderSubtle)

                // Separate Custom Storage Folders (SAF OpenDocumentTree)
                Text(
                    text = "Storage Locations",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary
                )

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

                Spacer(modifier = Modifier.height(2.dp))

                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .height(48.dp)
                        .testTag("settings_done_button")
                ) {
                    Text(
                        text = "Done",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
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
                    .background(if (isSelected) colors.accentContainer else colors.card)
                    .border(
                        width = if (isSelected) 1.3.dp else 0.7.dp,
                        color = if (isSelected) colors.accent else colors.borderSubtle,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .clickable { onSelect(ratio) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = ratio.label,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isSelected) colors.accent else colors.textPrimary,
                    modifier = Modifier.testTag("${tagPrefix}_${ratio.label}")
                )
            }
        }
    }
}

@Composable
private fun StorageLocationRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
            .clip(RoundedCornerShape(14.dp))
            .background(colors.card)
            .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = colors.accent,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = colors.textPrimary
            )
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
                Icon(
                    imageVector = Icons.Rounded.RestartAlt,
                    contentDescription = "Reset $title folder",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(colors.panel)
                .border(0.8.dp, colors.border, RoundedCornerShape(10.dp))
                .clickable(onClick = onPick)
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag(pickTag)
        ) {
            Text(
                text = "Folder",
                style = MaterialTheme.typography.labelMedium,
                color = colors.accent
            )
        }
    }
}
