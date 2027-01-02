package com.shrovia.player.ui.settings.sections

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shrovia.player.ui.components.GlassCard
import com.shrovia.player.ui.settings.OfflineDownloadItem
import com.shrovia.player.ui.theme.ShroviaTheme
import com.shrovia.player.ui.theme.ThemePreset
import com.shrovia.player.ui.theme.badge
import com.shrovia.player.ui.theme.displayName
import com.shrovia.player.ui.theme.getThemeColors
import com.shrovia.player.ui.theme.isLight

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
