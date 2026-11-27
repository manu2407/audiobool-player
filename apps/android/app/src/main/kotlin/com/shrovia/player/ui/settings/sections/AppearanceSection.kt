package com.shrovia.player.ui.settings.sections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shrovia.player.ui.components.GlassCard
import com.shrovia.player.ui.components.SegmentItem
import com.shrovia.player.ui.components.TactileBadge
import com.shrovia.player.ui.components.TactileSegmentedPillRow
import com.shrovia.player.ui.settings.SettingsUiState
import com.shrovia.player.ui.settings.SettingsViewModel
import com.shrovia.player.ui.theme.ShroviaTheme
import com.shrovia.player.ui.theme.ThemePreset
import com.shrovia.player.ui.theme.description
import com.shrovia.player.ui.theme.displayName
import com.shrovia.player.ui.theme.harmonyType
import com.shrovia.player.ui.theme.isFunky
import com.shrovia.player.ui.theme.isLight

@Composable
internal fun AppearanceSection(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    onBack: () -> Unit
) {
    SubScreen(
        title = "Appearance",
        subtitle = "Themes for every mood",
        onBack = onBack
    ) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(ShroviaTheme.spacing.large)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Theme",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = ShroviaTheme.colors.textPrimary
                        )
                        Text(
                            text = "Choose your preferred aesthetic",
                            style = MaterialTheme.typography.bodySmall,
                            color = ShroviaTheme.colors.textMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    TactileBadge(text = uiState.themePreset.displayName, isAccent = true)
                }

                var selectedCategory by remember { mutableStateOf("All") }
                val categories = remember {
                    listOf(
                        SegmentItem("All", "All"),
                        SegmentItem("Dark", "Dark"),
                        SegmentItem("Light", "Light"),
                        SegmentItem("OLED", "OLED"),
                        SegmentItem("Funky", "Funky")
                    )
                }
                val filteredPresets = remember(selectedCategory) {
                    when (selectedCategory) {
                        "Dark" -> ThemePreset.entries.filter { !it.isLight && it != ThemePreset.OledBlack }
                        "Light" -> ThemePreset.entries.filter { it.isLight }
                        "OLED" -> ThemePreset.entries.filter { it == ThemePreset.OledBlack }
                        "Funky" -> ThemePreset.entries.filter { it.isFunky }
                        else -> ThemePreset.entries.toList()
                    }
                }

                Spacer(modifier = Modifier.height(ShroviaTheme.spacing.medium))
                TactileSegmentedPillRow(
                    items = categories,
                    selectedItem = selectedCategory,
                    onItemSelected = { selectedCategory = it },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(ShroviaTheme.spacing.medium))
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    filteredPresets.chunked(2).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            row.forEach { preset ->
                                ThemeCard(
                                    preset = preset,
                                    isSelected = preset == uiState.themePreset,
                                    onClick = { viewModel.onThemeChanged(preset) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (row.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(ShroviaTheme.spacing.medium))
                Text(
                    text = uiState.themePreset.harmonyType + " · " + uiState.themePreset.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = ShroviaTheme.colors.textMuted,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
