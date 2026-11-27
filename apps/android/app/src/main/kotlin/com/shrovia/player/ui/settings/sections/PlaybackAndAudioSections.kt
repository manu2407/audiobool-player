package com.shrovia.player.ui.settings.sections

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Headset
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.shrovia.player.ui.components.GlassCard
import com.shrovia.player.ui.components.SegmentItem
import com.shrovia.player.ui.components.TactileSegmentedPillRow
import com.shrovia.player.ui.components.TactileSwitch
import com.shrovia.player.ui.settings.SettingsUiState
import com.shrovia.player.ui.settings.SettingsViewModel
import com.shrovia.player.ui.theme.ShroviaTheme

@Composable
internal fun PlaybackSection(
    uiState: SettingsUiState,
    speedLabel: String,
    rewindLabel: String,
    viewModel: SettingsViewModel,
    onShowSpeedDialog: () -> Unit,
    onShowSmartRewindDialog: () -> Unit,
    onShowChapterMarksChanged: ((Boolean) -> Unit)?,
    onBack: () -> Unit
) {
    SubScreen(
        title = "Playback",
        subtitle = "Speed, rewind & timers",
        onBack = onBack
    ) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = ShroviaTheme.spacing.large)) {
                SettingsItem(
                    title = "Playback Speed",
                    subtitle = "Default speed",
                    value = speedLabel,
                    icon = Icons.Default.Speed,
                    onClick = onShowSpeedDialog
                )
                val speedPillItems = remember {
                    listOf(1.0f, 1.25f, 1.5f, 1.75f, 2.0f).map { SegmentItem(it, "${it}x") }
                }
                TactileSegmentedPillRow(
                    items = speedPillItems,
                    selectedItem = uiState.defaultSpeed,
                    onItemSelected = { viewModel.onDefaultSpeedChanged(it) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 58.dp, bottom = 12.dp)
                )
                SettingsDivider()
                SettingsItem(
                    title = "Smart Rewind",
                    subtitle = "Rewind on resume",
                    value = rewindLabel,
                    icon = Icons.Default.Replay,
                    onClick = onShowSmartRewindDialog
                )
                val rewindPillItems = remember {
                    listOf(
                        SegmentItem(0L, "Off"),
                        SegmentItem(5_000L, "5s"),
                        SegmentItem(10_000L, "10s"),
                        SegmentItem(15_000L, "15s"),
                        SegmentItem(30_000L, "30s")
                    )
                }
                TactileSegmentedPillRow(
                    items = rewindPillItems,
                    selectedItem = uiState.smartRewindMs,
                    onItemSelected = { viewModel.onSmartRewindChanged(it) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 58.dp, bottom = 12.dp)
                )
                SettingsDivider()
                SettingsItem(
                    title = "Chapter Marks",
                    subtitle = "Show chapter dividers",
                    icon = Icons.Default.Bookmarks,
                    onClick = {
                        val next = !uiState.showChapterMarks
                        viewModel.onShowChapterMarksChanged(next)
                        onShowChapterMarksChanged?.invoke(next)
                    },
                    trailing = {
                        TactileSwitch(
                            checked = uiState.showChapterMarks,
                            onCheckedChange = {
                                viewModel.onShowChapterMarksChanged(it)
                                onShowChapterMarksChanged?.invoke(it)
                            }
                        )
                    }
                )
            }
        }
    }
}

@Composable
internal fun AudioSection(
    uiState: SettingsUiState,
    eqValue: String,
    enhValue: String,
    viewModel: SettingsViewModel,
    onEqualizerClick: () -> Unit,
    onEnhancementsClick: () -> Unit,
    onMediaButtonsClick: () -> Unit,
    onSkipSilenceDefaultChanged: ((Boolean) -> Unit)?,
    onBack: () -> Unit
) {
    SubScreen(
        title = "Audio",
        subtitle = "Tuned for narration",
        onBack = onBack
    ) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = ShroviaTheme.spacing.large)) {
                SettingsItem(
                    title = "Equalizer",
                    subtitle = "Audiobook-tailored presets for your taste",
                    value = eqValue,
                    icon = Icons.Default.Equalizer,
                    onClick = onEqualizerClick
                )
                SettingsDivider()
                SettingsItem(
                    title = "Audio Enhancements",
                    subtitle = "Loudness, clarity and normalization",
                    value = enhValue,
                    icon = Icons.Default.Tune,
                    onClick = onEnhancementsClick
                )
                SettingsDivider()
                SettingsItem(
                    title = "Skip Silence",
                    subtitle = "Trim quiet pauses · default for new books",
                    icon = Icons.Default.FastForward,
                    onClick = {
                        val next = !uiState.skipSilenceDefault
                        viewModel.onSkipSilenceDefaultChanged(next)
                        onSkipSilenceDefaultChanged?.invoke(next)
                    },
                    trailing = {
                        TactileSwitch(
                            checked = uiState.skipSilenceDefault,
                            onCheckedChange = {
                                viewModel.onSkipSilenceDefaultChanged(it)
                                onSkipSilenceDefaultChanged?.invoke(it)
                            }
                        )
                    }
                )
                SettingsDivider()
                SettingsItem(
                    title = "Headphone Controls",
                    subtitle = "Single, double and triple click actions",
                    icon = Icons.Default.Headset,
                    onClick = onMediaButtonsClick
                )
            }
        }
    }
}
