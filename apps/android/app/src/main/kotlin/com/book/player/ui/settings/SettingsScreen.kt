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
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.border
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.book.player.playback.AudioEngine
import com.book.player.ui.components.AudioboolBackground
import com.book.player.ui.components.GlassCard
import com.book.player.ui.theme.BookPlayerTheme
import com.book.player.ui.theme.ThemePreset
import com.book.player.ui.theme.badge
import com.book.player.ui.theme.description
import com.book.player.ui.theme.displayName
import com.book.player.ui.theme.getThemeColors
import com.book.player.ui.theme.harmonyType
import com.book.player.ui.theme.isLight

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onFolderClick: () -> Unit = {},
    onRepairClick: () -> Unit = {},
    onEqualizerClick: () -> Unit = {},
    onEnhancementsClick: () -> Unit = {},
    onMediaButtonsClick: () -> Unit = {},
    onPaywallClick: () -> Unit = {},
    onDonateClick: () -> Unit = {},
    onWhyProClick: () -> Unit = {},
    onStatsClick: () -> Unit = {},
    onBackupClick: () -> Unit = {},
    onRestoreClick: () -> Unit = {},
    isProForAudio: Boolean = true,
    onShowChapterMarksChanged: ((Boolean) -> Unit)? = null
) {
    val uiState by viewModel.uiState.collectAsState()
    val audioState by AudioEngine.state.collectAsState()
    val scrollState = rememberScrollState()
    var showSmartRewindDialog by remember { mutableStateOf(false) }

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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Theme",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = BookPlayerTheme.colors.textPrimary
                            )
                            Text(
                                text = "Choose your preferred aesthetic",
                                style = MaterialTheme.typography.bodySmall,
                                color = BookPlayerTheme.colors.textMuted
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.4f))
                        ) {
                            Text(
                                text = "${uiState.themePreset.displayName} · ${uiState.themePreset.harmonyType}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = BookPlayerTheme.colors.accentSecondary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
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
                        value = if (uiState.smartRewindMs == 0L) "Off" else "${uiState.smartRewindMs / 1000}s",
                        icon = Icons.Default.Replay,
                        onClick = { showSmartRewindDialog = true }
                    )
                    SettingsDivider()
                    SettingsItem(
                        title = "Chapter Marks",
                        subtitle = "Show chapter dividers on player seekbar",
                        icon = Icons.Default.Bookmarks,
                        trailing = {
                            Switch(
                                checked = uiState.showChapterMarks,
                                onCheckedChange = {
                                    viewModel.onShowChapterMarksChanged(it)
                                    onShowChapterMarksChanged?.invoke(it)
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = BookPlayerTheme.colors.accentPrimary,
                                    uncheckedThumbColor = BookPlayerTheme.colors.textMuted,
                                    uncheckedTrackColor = BookPlayerTheme.colors.bgCard
                                )
                            )
                        }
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
                        subtitle = if (isProForAudio) "Analyze and fix M4B metadata & structure" else "Pro feature · tap to see",
                        icon = Icons.Default.Build,
                        onClick = onRepairClick,
                        trailing = if (!isProForAudio) {
                            { ProLockBadge() }
                        } else null
                    )
                    SettingsDivider()
                    SettingsItem(
                        title = "Clean Up Library",
                        subtitle = "Remove duplicates and invalid files",
                        icon = Icons.Default.Delete,
                        destructive = true,
                        onClick = {}
                    )
                    SettingsDivider()
                    SettingsItem(
                        title = "Statistics",
                        subtitle = "Hours banked, finished books, library size",
                        icon = Icons.Default.BarChart,
                        onClick = onStatsClick
                    )
                    SettingsDivider()
                    SettingsItem(
                        title = "Backup library data",
                        subtitle = "Save positions, bookmarks and settings to a file",
                        icon = Icons.Default.Save,
                        onClick = onBackupClick
                    )
                    SettingsDivider()
                    SettingsItem(
                        title = "Restore",
                        subtitle = "Restore positions, bookmarks and settings from a file",
                        icon = Icons.Default.Restore,
                        onClick = onRestoreClick
                    )
                }
            }

            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.large))

            SectionTitle("Audio")
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)) {
                    SettingsItem(
                        title = "Equalizer",
                        subtitle = if (isProForAudio) "Adjust audio for your preference" else "Pro feature · tap to see",
                        value = if (isProForAudio) audioState.eqPreset.displayName else null,
                        icon = Icons.Default.Equalizer,
                        onClick = onEqualizerClick,
                        trailing = if (!isProForAudio) {
                            { ProLockBadge() }
                        } else null
                    )
                    SettingsDivider()
                    SettingsItem(
                        title = "Audio Enhancements",
                        subtitle = if (isProForAudio) "Loudness, clarity, and normalization" else "Pro feature · tap to see",
                        value = if (isProForAudio) {
                            if (audioState.loudnessEnabled || audioState.bassBoostEnabled) "On" else "Off"
                        } else null,
                        icon = Icons.Default.Tune,
                        onClick = onEnhancementsClick,
                        trailing = if (!isProForAudio) {
                            { ProLockBadge() }
                        } else null
                    )
                    SettingsDivider()
                    SettingsItem(
                        title = "Headset Buttons",
                        subtitle = "Single, double, and triple click actions",
                        icon = Icons.Default.Headset,
                        onClick = onMediaButtonsClick
                    )
                }
            }

            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.large))

            SectionTitle("Audiobool Pro")
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SettingsItem(
                    title = "BookPlayer Pro",
                    subtitle = "Buy once, own forever — unlock everything",
                    icon = Icons.Default.WorkspacePremium,
                    onClick = onPaywallClick
                )
            }

            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.large))

            SectionTitle("Support")
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)) {
                    SettingsItem(
                        title = "Why Pro?",
                        subtitle = "See what Pro unlocks & why it matters — support the project",
                        icon = Icons.Default.Star,
                        onClick = onWhyProClick
                    )
                    SettingsDivider()
                    SettingsItem(
                        title = "Donate",
                        subtitle = "Support indie development — optional, never required",
                        icon = Icons.Default.VolunteerActivism,
                        onClick = onDonateClick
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

        if (showSmartRewindDialog) {
            AlertDialog(
                onDismissRequest = { showSmartRewindDialog = false },
                containerColor = BookPlayerTheme.colors.bgElevated,
                title = {
                    Text(
                        text = "Smart Rewind",
                        style = MaterialTheme.typography.titleMedium,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                },
                text = {
                    Column {
                        Text(
                            text = "Rewinds slightly when resuming after being paused, so you never miss a sentence.",
                            style = MaterialTheme.typography.bodySmall,
                            color = BookPlayerTheme.colors.textMuted
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        listOf(
                            0L to "Off (0s)",
                            5_000L to "5 seconds",
                            10_000L to "10 seconds",
                            15_000L to "15 seconds (Default)",
                            30_000L to "30 seconds"
                        ).forEach { (ms, label) ->
                            val selected = uiState.smartRewindMs == ms
                            Surface(
                                onClick = {
                                    viewModel.onSmartRewindChanged(ms)
                                    showSmartRewindDialog = false
                                },
                                shape = RoundedCornerShape(BookPlayerTheme.shapes.small),
                                color = if (selected) BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.15f) else Color.Transparent,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp, horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (selected) BookPlayerTheme.colors.accentPrimary else BookPlayerTheme.colors.textPrimary,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                    )
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            tint = BookPlayerTheme.colors.accentPrimary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showSmartRewindDialog = false }) {
                        Text("Cancel", color = BookPlayerTheme.colors.textSecondary)
                    }
                }
            )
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
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(vertical = 4.dp)
    ) {
        items(ThemePreset.entries.toTypedArray()) { preset ->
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
    val presetColors = getThemeColors(preset)
    val haptic = LocalHapticFeedback.current

    val cardBorderColor by animateColorAsState(
        targetValue = if (isSelected) BookPlayerTheme.colors.accentSecondary else BookPlayerTheme.colors.borderColor,
        label = "border"
    )
    val cardBgColor by animateColorAsState(
        targetValue = if (isSelected) BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.12f) else BookPlayerTheme.colors.bgSurface,
        label = "bg"
    )

    Surface(
        modifier = Modifier
            .width(156.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
        color = cardBgColor,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(if (isSelected) 2.dp else 1.dp, cardBorderColor)
    ) {
        Column(
            modifier = Modifier.padding(10.dp)
        ) {
            // Miniature Theme Canvas Preview Box
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(86.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(presetColors.bgBase)
                    .border(1.dp, presetColors.borderColor, RoundedCornerShape(12.dp))
                    .padding(8.dp)
            ) {
                // Top Tag & Check indicator
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(presetColors.accentPrimary.copy(alpha = 0.20f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = preset.badge,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp, fontWeight = FontWeight.Bold),
                            color = presetColors.accentPrimary
                        )
                    }

                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(BookPlayerTheme.colors.accentSecondary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = BookPlayerTheme.colors.onAccentSecondary,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }

                // Mini Mock UI Surface inside Preview
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(presetColors.bgCard)
                        .border(0.5.dp, presetColors.borderColor, RoundedCornerShape(8.dp))
                        .padding(horizontal = 7.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Mini Title & Progress representation
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Box(
                                modifier = Modifier
                                    .width(42.dp)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(presetColors.textPrimary.copy(alpha = 0.85f))
                            )
                            Box(
                                modifier = Modifier
                                    .width(26.dp)
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(1.5.dp))
                                    .background(presetColors.accentHero)
                            )
                        }

                        // Mini Play / Accent Button
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(presetColors.accentSecondary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = presetColors.onAccentSecondary,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(9.dp))

            // Theme Name
            Text(
                text = preset.displayName,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                color = if (isSelected) BookPlayerTheme.colors.textPrimary else BookPlayerTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(2.dp))

            // Color Theory Harmony
            Text(
                text = preset.harmonyType,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                color = presetColors.accentPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(2.dp))

            // Theme Vibe Description
            Text(
                text = preset.description,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.5.sp),
                color = BookPlayerTheme.colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ProLockBadge() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(BookPlayerTheme.shapes.pill),
            color = BookPlayerTheme.colors.accentSecondary,
            border = BorderStroke(1.dp, BookPlayerTheme.colors.accentSecondary)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = "PRO",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
        Icon(
            imageVector = Icons.Default.ChevronRight,
            contentDescription = null,
            tint = BookPlayerTheme.colors.textMuted,
            modifier = Modifier.size(18.dp)
        )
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
                    if (destructive) BookPlayerTheme.colors.statusError.copy(alpha = if (BookPlayerTheme.colors.isLightTheme) 0.12f else 0.22f) else BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.12f),
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (destructive) BookPlayerTheme.colors.statusError else BookPlayerTheme.colors.accentPrimary,
                modifier = Modifier.size(17.dp)
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = if (destructive) BookPlayerTheme.colors.statusError else BookPlayerTheme.colors.textPrimary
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