package com.book.player.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.book.player.playback.AudioEngine
import com.book.player.ui.components.AudioboolBackground
import com.book.player.ui.components.GlassCard
import com.book.player.ui.theme.BookPlayerTheme
import com.book.player.ui.theme.ThemePreset

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onFolderClick: () -> Unit = {},
    onRepairClick: () -> Unit = {},
    onAudioOutputClick: () -> Unit = {},
    onEqualizerClick: () -> Unit = {},
    onEnhancementsClick: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsState()
    val audioState by AudioEngine.state.collectAsState()
    val scrollState = rememberScrollState()

    AudioboolBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = BookPlayerTheme.spacing.medium)
                .verticalScroll(scrollState)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = BookPlayerTheme.spacing.small)
                    .padding(top = BookPlayerTheme.spacing.xlarge, bottom = BookPlayerTheme.spacing.large),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Settings",
                    style = BookPlayerTheme.typography.serifHeader,
                    color = BookPlayerTheme.colors.textPrimary
                )
                Spacer(modifier = Modifier.weight(1f))
                Surface(
                    shape = CircleShape,
                    color = BookPlayerTheme.colors.bgCard,
                    border = BorderStroke(1.dp, BookPlayerTheme.colors.borderColor)
                ) {
                    Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = BookPlayerTheme.colors.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Profile banner
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(BookPlayerTheme.spacing.large),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .shadow(
                                elevation = 10.dp,
                                shape = CircleShape,
                                ambientColor = BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.5f),
                                spotColor = BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.5f)
                            )
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        BookPlayerTheme.colors.accentSecondary,
                                        BookPlayerTheme.colors.accentHero
                                    )
                                ),
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoStories,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.medium))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "AUDIOBOOL",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = BookPlayerTheme.colors.textPrimary
                        )
                        Text(
                            text = "Your personal listening space",
                            style = MaterialTheme.typography.bodySmall,
                            color = BookPlayerTheme.colors.textMuted
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = null,
                        tint = BookPlayerTheme.colors.textMuted,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.xlarge))

            // Theming
            SectionTitle("Theming")
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(BookPlayerTheme.spacing.large)) {
                    Text(
                        text = "Theme",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                    Text(
                        text = "Choose your preferred theme",
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPlayerTheme.colors.textMuted
                    )
                    Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.medium))
                    ThemeCarousel(
                        selected = uiState.themePreset,
                        onSelected = viewModel::onThemeChanged
                    )
                }
            }

            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.large))

            SectionTitle("Playback")
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)) {
                    SettingsItem(
                        title = "Playback Speed",
                        subtitle = "Default speed, skip intervals",
                        value = "${uiState.defaultSpeed}x",
                        icon = Icons.Default.Speed,
                        onClick = {}
                    )
                    SettingsDivider()
                    SettingsItem(
                        title = "Smart Rewind",
                        subtitle = "Seconds to rewind on resume",
                        value = "${uiState.smartRewindMs / 1000}s",
                        icon = Icons.Default.Replay,
                        onClick = {}
                    )
                    SettingsDivider()
                    SettingsItem(
                        title = "Sleep Timer",
                        subtitle = "Set a timer to stop playback",
                        value = "Off",
                        icon = Icons.Default.Bedtime,
                        onClick = {}
                    )
                    SettingsDivider()
                    SettingsItem(
                        title = "Bookmarks & Notes",
                        subtitle = "Manage your bookmarks and notes",
                        icon = Icons.Default.Bookmark,
                        onClick = {}
                    )
                }
            }

            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.large))

            SectionTitle("Library")
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)) {
                    SettingsItem(
                        title = "Library Management",
                        subtitle = "Scan, organize and backup your library",
                        icon = Icons.Default.FolderOpen,
                        onClick = onFolderClick
                    )
                    SettingsDivider()
                    SettingsItem(
                        title = "Repair Audiobooks",
                        subtitle = "Analyze and fix M4B metadata & structure",
                        icon = Icons.Default.Build,
                        onClick = onRepairClick
                    )
                    SettingsDivider()
                    SettingsItem(
                        title = "Clean Up Library",
                        subtitle = "Remove duplicates and invalid files",
                        icon = Icons.Default.Delete,
                        destructive = true,
                        onClick = {}
                    )
                }
            }

            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.large))

            SectionTitle("Audio")
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)) {
                    SettingsItem(
                        title = "Audio Output",
                        subtitle = "Headphones, Bluetooth, and output settings",
                        value = audioState.activeOutput?.uppercase() ?: "Auto",
                        icon = Icons.Default.VolumeUp,
                        onClick = onAudioOutputClick
                    )
                    SettingsDivider()
                    SettingsItem(
                        title = "Equalizer",
                        subtitle = "Adjust audio for your preference",
                        value = audioState.eqPreset.displayName,
                        icon = Icons.Default.Equalizer,
                        onClick = onEqualizerClick
                    )
                    SettingsDivider()
                    SettingsItem(
                        title = "Audio Enhancements",
                        subtitle = "Loudness, clarity, and normalization",
                        value = if (audioState.loudnessEnabled || audioState.bassBoostEnabled) "On" else "Off",
                        icon = Icons.Default.Tune,
                        onClick = onEnhancementsClick
                    )
                }
            }

            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.large))

            SectionTitle("General")
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)) {
                    SettingsItem(
                        title = "General",
                        subtitle = "Language, notifications, updates",
                        icon = Icons.Default.Settings,
                        onClick = {}
                    )
                    SettingsDivider()
                    SettingsItem(
                        title = "Privacy",
                        subtitle = "Privacy policy and data handling",
                        icon = Icons.Default.PrivacyTip,
                        onClick = {}
                    )
                    SettingsDivider()
                    SettingsItem(
                        title = "About Audiobool",
                        subtitle = "Version 0.1.0 · Built with passion",
                        icon = Icons.Default.Info,
                        onClick = {}
                    )
                }
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = BookPlayerTheme.colors.accentPrimary,
        modifier = Modifier.padding(start = BookPlayerTheme.spacing.small, bottom = BookPlayerTheme.spacing.small)
    )
}

@Composable
private fun SettingsDivider() {
    Divider(color = BookPlayerTheme.colors.borderColor)
}

@Composable
private fun ThemeCarousel(
    selected: ThemePreset,
    onSelected: (ThemePreset) -> Unit
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.medium)
    ) {
        items(ThemePreset.values()) { preset ->
            ThemeCard(
                preset = preset,
                isSelected = preset == selected,
                onClick = { onSelected(preset) }
            )
        }
    }
}

@Composable
private fun ThemeCard(
    preset: ThemePreset,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val name = preset.name.replace("([a-z])([A-Z])".toRegex(), "$1 $2")

    Surface(
        modifier = Modifier
            .width(110.dp)
            .clickable(onClick = onClick),
        color = if (isSelected) BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.14f) else BookPlayerTheme.colors.bgSurface,
        shape = RoundedCornerShape(BookPlayerTheme.shapes.medium),
        border = if (isSelected) BorderStroke(2.dp, BookPlayerTheme.colors.accentSecondary) else BorderStroke(1.dp, BookPlayerTheme.colors.borderColor)
    ) {
        Column(
            modifier = Modifier.padding(BookPlayerTheme.spacing.medium),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(getPresetColor(preset), RoundedCornerShape(10.dp))
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = name,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                color = if (isSelected) BookPlayerTheme.colors.textPrimary else BookPlayerTheme.colors.textSecondary,
                maxLines = 1
            )
        }
    }
}

private fun getPresetColor(preset: ThemePreset): Color {
    return when (preset) {
        ThemePreset.MoonlitKingdom -> Color(0xFF0D1230)
        ThemePreset.ParchmentSaga -> Color(0xFFF5EEDC)
        ThemePreset.AuroraRealms -> Color(0xFF120E2E)
        ThemePreset.Obsidian -> Color(0xFF0F1115)
        ThemePreset.MidnightCyber -> Color(0xFF08090E)
        ThemePreset.NordicSlate -> Color(0xFF0F172A)
        ThemePreset.SunsetEmber -> Color(0xFF180E10)
        ThemePreset.OledBlack -> Color(0xFF000000)
    }
}

@Composable
private fun SettingsItem(
    title: String,
    subtitle: String,
    icon: ImageVector,
    value: String? = null,
    destructive: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(
                    if (destructive) Color(0xFF7F1D1D).copy(alpha = 0.4f) else BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.12f),
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (destructive) Color(0xFFFCA5A5) else BookPlayerTheme.colors.accentPrimary,
                modifier = Modifier.size(17.dp)
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = if (destructive) Color(0xFFFECACA) else BookPlayerTheme.colors.textPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = BookPlayerTheme.colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (trailing != null) {
            trailing()
        } else {
            if (value != null) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = BookPlayerTheme.colors.accentPrimary,
                    modifier = Modifier.padding(end = BookPlayerTheme.spacing.small)
                )
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = BookPlayerTheme.colors.textMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}