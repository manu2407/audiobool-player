package com.shrovia.player.ui.settings.sections

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.shrovia.player.ui.components.GlassCard
import com.shrovia.player.ui.components.TactileBadge
import com.shrovia.player.ui.settings.CleanupReport
import com.shrovia.player.ui.settings.OfflineDownloadItem
import com.shrovia.player.ui.theme.ShroviaTheme
import com.shrovia.player.ui.theme.ThemePreset
import com.shrovia.player.ui.theme.badge
import com.shrovia.player.ui.theme.displayName
import com.shrovia.player.ui.theme.getThemeColors
import com.shrovia.player.ui.theme.isLight

internal data class InfoMessage(val title: String, val message: String)

/** Drill-down destinations inside Settings — hub first, like a real settings app. */
internal sealed interface SettingsDestination {
    object Hub : SettingsDestination
    object Appearance : SettingsDestination
    object Playback : SettingsDestination
    object Library : SettingsDestination
    object Audio : SettingsDestination
    object AboutHelp : SettingsDestination
    object Preferences : SettingsDestination
    object About : SettingsDestination
    object Plugins : SettingsDestination
}

internal fun formatDownloadBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) String.format("%.2f GB", mb / 1024.0) else String.format("%.1f MB", mb)
}

@Composable
internal fun SubScreen(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val scrollState = rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = ShroviaTheme.spacing.medium)
            .verticalScroll(scrollState)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ShroviaTheme.spacing.small)
                .padding(top = ShroviaTheme.spacing.xlarge, bottom = ShroviaTheme.spacing.medium),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val isLight = ShroviaTheme.colors.isLightTheme
            val backBg = if (isLight) Color(0xFFFBF8F3) else ShroviaTheme.colors.bgSurface
            val specularBorder = BorderStroke(
                width = 1.25.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        if (isLight) Color.White.copy(alpha = 0.90f) else Color.White.copy(alpha = 0.22f),
                        if (isLight) Color.Black.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.40f)
                    )
                )
            )
            Surface(
                shape = CircleShape,
                color = backBg,
                border = specularBorder,
                modifier = Modifier.shadow(
                    elevation = 3.dp,
                    shape = CircleShape,
                    ambientColor = if (isLight) Color.Black.copy(alpha = 0.04f) else Color.Black.copy(alpha = 0.35f),
                    spotColor = if (isLight) Color.Black.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.55f)
                )
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = Icons.Default.ArrowBack,
                        contentDescription = "Back",
                        tint = ShroviaTheme.colors.textPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = ShroviaTheme.typography.serifHeader.copy(fontSize = 28.sp, lineHeight = 34.sp),
                    color = ShroviaTheme.colors.textPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = ShroviaTheme.colors.textMuted
                )
            }
        }
        content()
        Spacer(modifier = Modifier.height(150.dp))
    }
}

@Composable
internal fun SettingsDivider() {
    Divider(
        color = ShroviaTheme.colors.borderColor,
        thickness = 1.dp,
        modifier = Modifier.padding(start = 58.dp)
    )
}

@Composable
internal fun SettingsItem(
    title: String,
    subtitle: String,
    icon: ImageVector,
    value: String? = null,
    destructive: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val iconBg = if (destructive) {
        ShroviaTheme.colors.statusError.copy(alpha = if (ShroviaTheme.colors.isLightTheme) 0.12f else 0.22f)
    } else {
        ShroviaTheme.colors.accentSecondary.copy(alpha = 0.12f)
    }
    val iconTint = if (destructive) {
        ShroviaTheme.colors.statusError
    } else {
        ShroviaTheme.colors.accentPrimary
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .background(iconBg, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (destructive) ShroviaTheme.colors.statusError else ShroviaTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = ShroviaTheme.colors.textMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 17.sp
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        if (trailing != null) {
            trailing()
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (value != null) {
                    TactileBadge(
                        text = value,
                        isAccent = true
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                }
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = ShroviaTheme.colors.textMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
internal fun OfflineStorageCard(
    downloads: List<OfflineDownloadItem>,
    onRemoveBook: (String) -> Unit,
    onClearAll: () -> Unit
) {
    val totalBytes = downloads.sumOf { it.totalBytes }
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(ShroviaTheme.spacing.large)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Offline Storage",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = ShroviaTheme.colors.textPrimary
                    )
                    Text(
                        text = if (downloads.isEmpty()) {
                            "No downloaded books stored offline"
                        } else {
                            "${downloads.size} downloaded · ${formatDownloadBytes(totalBytes)} total"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = ShroviaTheme.colors.textMuted
                    )
                }
                if (downloads.isNotEmpty()) {
                    TextButton(onClick = onClearAll) {
                        Text(
                            text = "Clear All",
                            color = ShroviaTheme.colors.accentSecondary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (downloads.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                downloads.forEachIndexed { idx, item ->
                    if (idx > 0) SettingsDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = ShroviaTheme.colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = formatDownloadBytes(item.totalBytes),
                                style = MaterialTheme.typography.labelSmall,
                                color = ShroviaTheme.colors.textMuted
                            )
                        }
                        IconButton(onClick = { onRemoveBook(item.bookId) }) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Delete offline download",
                                tint = ShroviaTheme.colors.textMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ThemeCard(
    preset: ThemePreset,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val presetColors = getThemeColors(preset)
    val haptic = LocalHapticFeedback.current
    val isLight = ShroviaTheme.colors.isLightTheme

    val cardBorderBrush = if (isSelected) {
        if (preset == ThemePreset.TokyoCassette) {
            Brush.horizontalGradient(listOf(ShroviaTheme.colors.accentSecondary, ShroviaTheme.colors.accentPrimary))
        } else {
            Brush.verticalGradient(listOf(ShroviaTheme.colors.accentSecondary, ShroviaTheme.colors.accentPrimary))
        }
    } else {
        if (preset == ThemePreset.TokyoCassette) {
            Brush.verticalGradient(listOf(presetColors.accentSecondary.copy(alpha = 0.40f), presetColors.accentPrimary.copy(alpha = 0.20f)))
        } else {
            Brush.verticalGradient(
                listOf(
                    if (isLight) Color.White.copy(alpha = 0.90f) else Color.White.copy(alpha = 0.20f),
                    if (isLight) Color.Black.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.35f)
                )
            )
        }
    }
    val cardBgColor = if (isSelected) {
        ShroviaTheme.colors.accentSecondary.copy(alpha = if (isLight) 0.12f else 0.18f)
    } else {
        if (isLight) Color(0xFFFBF8F3) else ShroviaTheme.colors.bgSurface
    }

    Surface(
        modifier = modifier
            .shadow(
                elevation = if (isSelected) 5.dp else 2.5.dp,
                shape = RoundedCornerShape(16.dp),
                ambientColor = if (isSelected) ShroviaTheme.colors.accentSecondary.copy(alpha = 0.25f) else Color.Black.copy(alpha = 0.12f),
                spotColor = if (isSelected) ShroviaTheme.colors.accentSecondary.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.20f)
            )
            .clip(RoundedCornerShape(16.dp))
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
        color = cardBgColor,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(if (isSelected) 2.dp else 1.25.dp, cardBorderBrush)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(86.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(presetColors.bgBase)
                    .border(1.dp, presetColors.borderColor, RoundedCornerShape(12.dp))
                    .padding(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val isFunky = preset == ThemePreset.TokyoCassette
                    val badgeMod = if (isFunky) {
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Brush.horizontalGradient(listOf(presetColors.accentPrimary.copy(alpha = 0.30f), presetColors.accentSecondary.copy(alpha = 0.30f))))
                            .border(0.75.dp, presetColors.accentSecondary.copy(alpha = 0.70f), RoundedCornerShape(50))
                    } else {
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(presetColors.accentPrimary.copy(alpha = 0.20f))
                    }
                    Box(modifier = badgeMod.padding(horizontal = 6.dp, vertical = 2.dp)) {
                        Text(
                            text = preset.badge,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp, fontWeight = FontWeight.Bold),
                            color = if (isFunky) presetColors.accentSecondary else presetColors.accentPrimary,
                            maxLines = 1
                        )
                    }

                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(ShroviaTheme.colors.accentSecondary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = ShroviaTheme.colors.onAccentSecondary,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }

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
                        if (preset == ThemePreset.TokyoCassette) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(presetColors.accentPrimary.copy(alpha = 0.35f)).border(0.75.dp, presetColors.accentPrimary, CircleShape))
                                Box(modifier = Modifier.width(26.dp).height(3.dp).clip(RoundedCornerShape(1.5.dp)).background(Brush.horizontalGradient(listOf(presetColors.accentPrimary, presetColors.accentSecondary))))
                                Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(presetColors.accentSecondary.copy(alpha = 0.35f)).border(0.75.dp, presetColors.accentSecondary, CircleShape))
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Box(modifier = Modifier.width(42.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(presetColors.textPrimary.copy(alpha = 0.85f)))
                                Box(modifier = Modifier.width(26.dp).height(3.dp).clip(RoundedCornerShape(1.5.dp)).background(presetColors.accentHero))
                            }
                        }
                        Box(
                            modifier = Modifier.size(18.dp).clip(CircleShape).background(presetColors.accentSecondary),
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

            Text(
                text = preset.displayName,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                color = if (isSelected) ShroviaTheme.colors.textPrimary else ShroviaTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun SmartRewindDialog(
    selectedMs: Long,
    onSelect: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ShroviaTheme.colors.bgElevated,
        shape = RoundedCornerShape(ShroviaTheme.shapes.dialog),
        title = { Text("Smart Rewind", style = MaterialTheme.typography.titleMedium, color = ShroviaTheme.colors.textPrimary) },
        text = {
            Column {
                Text(
                    text = "Rewinds slightly when resuming after being paused, so you never miss a sentence.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ShroviaTheme.colors.textMuted
                )
                Spacer(modifier = Modifier.height(14.dp))
                listOf(
                    0L to "Off (0s)",
                    5_000L to "5 seconds",
                    10_000L to "10 seconds",
                    15_000L to "15 seconds (Default)",
                    30_000L to "30 seconds"
                ).forEach { (ms, label) ->
                    val selected = selectedMs == ms
                    OptionSelectionRow(label = label, selected = selected, onClick = { onSelect(ms) })
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = ShroviaTheme.colors.textSecondary) } }
    )
}

@Composable
internal fun SpeedDialog(
    selectedSpeed: Float,
    onSelect: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ShroviaTheme.colors.bgElevated,
        shape = RoundedCornerShape(ShroviaTheme.shapes.dialog),
        title = { Text("Default Playback Speed", style = MaterialTheme.typography.titleMedium, color = ShroviaTheme.colors.textPrimary) },
        text = {
            Column {
                Text(
                    text = "Applied to new books. You can still change speed per book in the Player.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ShroviaTheme.colors.textMuted
                )
                Spacer(modifier = Modifier.height(14.dp))
                listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f).forEach { speed ->
                    val label = "${speed}x" + if (speed == 1.0f) " (Default)" else ""
                    OptionSelectionRow(label = label, selected = selectedSpeed == speed, onClick = { onSelect(speed) })
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = ShroviaTheme.colors.textSecondary) } }
    )
}

@Composable
private fun OptionSelectionRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(ShroviaTheme.shapes.small),
        color = if (selected) ShroviaTheme.colors.accentSecondary.copy(alpha = 0.15f) else Color.Transparent,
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
                color = if (selected) ShroviaTheme.colors.accentPrimary else ShroviaTheme.colors.textPrimary,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = ShroviaTheme.colors.accentPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
internal fun LibraryCleanupDialog(
    bookCount: Int,
    isAnalyzing: Boolean,
    report: CleanupReport?,
    onRescan: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ShroviaTheme.colors.bgElevated,
        shape = RoundedCornerShape(ShroviaTheme.shapes.dialog),
        title = { Text("Clean up library", style = MaterialTheme.typography.titleMedium, color = ShroviaTheme.colors.textPrimary) },
        text = {
            Column {
                if (isAnalyzing || report == null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = ShroviaTheme.colors.accentPrimary, strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Analyzing $bookCount books…", style = MaterialTheme.typography.bodySmall, color = ShroviaTheme.colors.textMuted)
                    }
                } else if (report.isClean) {
                    Text(
                        text = "Library looks clean — no missing files or duplicates found in $bookCount books.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ShroviaTheme.colors.textMuted
                    )
                } else {
                    if (report.invalid.isNotEmpty()) {
                        Text(
                            text = "${report.invalid.size} entr${if (report.invalid.size == 1) "y points" else "ies point"} to missing files — cleared automatically on rescan. Your audio files are never deleted.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ShroviaTheme.colors.textSecondary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        report.invalid.take(3).forEach { book ->
                            Text("• ${book.title}", style = MaterialTheme.typography.bodySmall, color = ShroviaTheme.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (report.invalid.size > 3) {
                            Text("+ ${report.invalid.size - 3} more", style = MaterialTheme.typography.labelSmall, color = ShroviaTheme.colors.textMuted)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    if (report.duplicateGroups.isNotEmpty()) {
                        Text(
                            text = "${report.duplicateCount} possible duplicate${if (report.duplicateCount == 1) "" else "s"} in ${report.duplicateGroups.size} group${if (report.duplicateGroups.size == 1) "" else "s"} — review and delete extras from the Library. Clean Up never deletes audio itself.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ShroviaTheme.colors.textSecondary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        report.duplicateGroups.take(2).forEach { group ->
                            Text("• ${group.first().title} (${group.size} copies)", style = MaterialTheme.typography.bodySmall, color = ShroviaTheme.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = {
            val canRescan = !isAnalyzing && report != null && !report.isClean
            TextButton(onClick = onRescan, enabled = canRescan) {
                Text(
                    "Rescan now",
                    color = if (canRescan) ShroviaTheme.colors.accentPrimary else ShroviaTheme.colors.textMuted,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close", color = ShroviaTheme.colors.textSecondary) } }
    )
}

@Composable
internal fun SettingsInfoDialog(
    dialog: InfoMessage,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ShroviaTheme.colors.bgElevated,
        shape = RoundedCornerShape(ShroviaTheme.shapes.dialog),
        title = { Text(dialog.title, style = MaterialTheme.typography.titleMedium, color = ShroviaTheme.colors.textPrimary) },
        text = { Text(dialog.message, style = MaterialTheme.typography.bodySmall, color = ShroviaTheme.colors.textSecondary, lineHeight = 20.sp) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Got it", color = ShroviaTheme.colors.accentPrimary, fontWeight = FontWeight.Bold) } }
    )
}
