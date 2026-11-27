package com.shrovia.player.ui.settings.sections

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.shrovia.player.ui.components.GlassCard
import com.shrovia.player.ui.settings.SettingsUiState
import com.shrovia.player.ui.settings.SettingsViewModel
import com.shrovia.player.ui.theme.ShroviaTheme

@Composable
internal fun LibraryStorageSection(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    onFolderClick: () -> Unit,
    onRepairClick: () -> Unit,
    onStatsClick: () -> Unit,
    onBackupClick: () -> Unit,
    onRestoreClick: () -> Unit,
    onOpenCleanup: () -> Unit,
    onBack: () -> Unit
) {
    SubScreen(
        title = "Library & Storage",
        subtitle = "Books, repairs & backups",
        onBack = onBack
    ) {
        var showDefaultTabDialog by remember { mutableStateOf(false) }
        val defaultTabLabel = when (uiState.defaultLibraryTab) {
            "Local" -> "Local"
            "Streaming", "Stream" -> "Stream"
            "Favorites" -> "Favorites"
            "InProgress" -> "In Progress"
            "Finished" -> "Completed"
            else -> "All"
        }
        if (showDefaultTabDialog) {
            val tabOptions = listOf(
                "All" to "All",
                "Local" to "Local",
                "Streaming" to "Stream",
                "Favorites" to "Favorites",
                "InProgress" to "In Progress",
                "Finished" to "Completed"
            )
            AlertDialog(
                onDismissRequest = { showDefaultTabDialog = false },
                containerColor = ShroviaTheme.colors.bgElevated,
                title = { Text("Default Library Tab", style = MaterialTheme.typography.titleMedium, color = ShroviaTheme.colors.textPrimary) },
                text = {
                    Column {
                        tabOptions.forEach { (key, label) ->
                            val selected = uiState.defaultLibraryTab == key || (key == "Streaming" && uiState.defaultLibraryTab == "Stream")
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.onDefaultLibraryTabChanged(key)
                                        showDefaultTabDialog = false
                                    }
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = {
                                        viewModel.onDefaultLibraryTabChanged(key)
                                        showDefaultTabDialog = false
                                    }
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(label, style = MaterialTheme.typography.bodyMedium, color = ShroviaTheme.colors.textPrimary)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showDefaultTabDialog = false }) {
                        Text("Close", color = ShroviaTheme.colors.accentPrimary)
                    }
                }
            )
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = ShroviaTheme.spacing.large)) {
                SettingsItem("Default Library Tab", "Opens on \"$defaultTabLabel\"", Icons.Default.GridView, onClick = { showDefaultTabDialog = true })
                SettingsDivider()
                SettingsItem("Local Folders", "Scan device folders", Icons.Default.FolderOpen, onClick = onFolderClick)
                SettingsDivider()
                SettingsItem("Fix Book Files", "Repair M4B chapters & tags", Icons.Default.Build, onClick = onRepairClick)
                SettingsDivider()
                SettingsItem("Statistics", "Hours & finished books", Icons.Default.BarChart, onClick = onStatsClick)
            }
        }
        Spacer(modifier = Modifier.height(ShroviaTheme.spacing.large))
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = ShroviaTheme.spacing.large)) {
                SettingsItem("Backup", "Export backup (.json)", Icons.Default.Save, onClick = onBackupClick)
                SettingsDivider()
                SettingsItem("Restore & Legacy Import", "Backup .json, bookplayer.sqlite, archive.jsonl", Icons.Default.Restore, onClick = onRestoreClick)
                SettingsDivider()
                SettingsItem("Clean Up Library", "Remove missing entries", Icons.Default.Delete, onClick = onOpenCleanup)
            }
        }
        Spacer(modifier = Modifier.height(ShroviaTheme.spacing.large))
        OfflineStorageCard(
            downloads = uiState.offlineDownloads,
            onRemoveBook = { viewModel.removeOfflineDownload(it) },
            onClearAll = { viewModel.clearAllOfflineDownloads() }
        )
    }
}
