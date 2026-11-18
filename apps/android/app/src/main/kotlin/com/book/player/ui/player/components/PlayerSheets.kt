package com.book.player.ui.player.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.book.player.ui.theme.BookPlayerTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SheetDragHandle(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .padding(top = 10.dp, bottom = 6.dp)
            .size(width = 40.dp, height = 4.5.dp)
            .background(
                color = BookPlayerTheme.colors.textMuted.copy(alpha = 0.45f),
                shape = RoundedCornerShape(BookPlayerTheme.shapes.pill)
            )
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SpeedSheet(
    currentSpeed: Float,
    onSpeedSelected: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    var speed by remember(currentSpeed) { mutableFloatStateOf(currentSpeed) }
    val haptics = LocalHapticFeedback.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = BookPlayerTheme.colors.bgElevated,
        scrimColor = Color.Black.copy(alpha = 0.5f),
        dragHandle = { SheetDragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 32.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Speed,
                        contentDescription = null,
                        tint = BookPlayerTheme.colors.accentPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Playback Speed",
                        style = MaterialTheme.typography.titleMedium,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                }
                Text(
                    text = String.format("%.2fx", speed),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = BookPlayerTheme.colors.accentPrimary
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        val newSpeed = (speed - 0.05f).coerceIn(0.5f, 3.0f)
                        val rounded = Math.round(newSpeed * 20f) / 20f
                        speed = rounded
                        onSpeedSelected(rounded)
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                    modifier = Modifier
                        .size(36.dp)
                        .background(BookPlayerTheme.colors.bgCard, CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.Remove,
                        contentDescription = "Decrease speed 0.05x",
                        tint = BookPlayerTheme.colors.textPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Slider(
                    value = speed,
                    onValueChange = { speed = it },
                    onValueChangeFinished = { onSpeedSelected(speed) },
                    valueRange = 0.5f..3.0f,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = BookPlayerTheme.colors.accentPrimary,
                        activeTrackColor = BookPlayerTheme.colors.accentPrimary,
                        inactiveTrackColor = BookPlayerTheme.colors.bgCard,
                        activeTickColor = Color.Transparent,
                        inactiveTickColor = Color.Transparent
                    )
                )

                IconButton(
                    onClick = {
                        val newSpeed = (speed + 0.05f).coerceIn(0.5f, 3.0f)
                        val rounded = Math.round(newSpeed * 20f) / 20f
                        speed = rounded
                        onSpeedSelected(rounded)
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                    modifier = Modifier
                        .size(36.dp)
                        .background(BookPlayerTheme.colors.bgCard, CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Increase speed 0.05x",
                        tint = BookPlayerTheme.colors.textPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("0.5x", style = MaterialTheme.typography.labelSmall, color = BookPlayerTheme.colors.textMuted)
                Text("3.0x", style = MaterialTheme.typography.labelSmall, color = BookPlayerTheme.colors.textMuted)
            }

            Spacer(modifier = Modifier.height(16.dp))

            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
            ) {
                listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f).forEach { preset ->
                    val selected = (speed - preset).let { kotlin.math.abs(it) < 0.01f }
                    Surface(
                        onClick = {
                            speed = preset
                            onSpeedSelected(preset)
                        },
                        shape = RoundedCornerShape(BookPlayerTheme.shapes.pill),
                        color = if (selected) BookPlayerTheme.colors.accentPrimary else BookPlayerTheme.colors.bgCard
                    ) {
                        Text(
                            text = String.format("%.2fx", preset),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected) BookPlayerTheme.colors.onAccentPrimary else BookPlayerTheme.colors.textPrimary
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepTimerSheet(
    onSelectCountdown: (Long) -> Unit,
    onSelectEndOfChapter: () -> Unit,
    onTurnOff: () -> Unit,
    shakeToSnoozeEnabled: Boolean = true,
    onToggleShakeToSnooze: (Boolean) -> Unit = {},
    isTimerActive: Boolean = false,
    onSnoozeClick: () -> Unit = {},
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = BookPlayerTheme.colors.bgElevated,
        scrimColor = Color.Black.copy(alpha = 0.5f),
        dragHandle = { SheetDragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Bedtime,
                    contentDescription = null,
                    tint = BookPlayerTheme.colors.accentPrimary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Sleep Timer",
                    style = MaterialTheme.typography.titleMedium,
                    color = BookPlayerTheme.colors.textPrimary
                )
            }

            if (isTimerActive) {
                Surface(
                    onClick = {
                        onSnoozeClick()
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(BookPlayerTheme.shapes.card),
                    color = BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.15f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "Snooze Timer (+5m)",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = BookPlayerTheme.colors.accentSecondary
                            )
                            Text(
                                text = "Add 5 minutes and restore volume",
                                style = MaterialTheme.typography.labelSmall,
                                color = BookPlayerTheme.colors.textMuted
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.Bedtime,
                            contentDescription = null,
                            tint = BookPlayerTheme.colors.accentSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
            }

            SleepTimerOption("15 minutes") { onSelectCountdown(15 * 60 * 1000L); onDismiss() }
            SleepTimerOption("30 minutes") { onSelectCountdown(30 * 60 * 1000L); onDismiss() }
            SleepTimerOption("45 minutes") { onSelectCountdown(45 * 60 * 1000L); onDismiss() }
            SleepTimerOption("60 minutes (1 hour)") { onSelectCountdown(60 * 60 * 1000L); onDismiss() }
            SleepTimerOption("120 minutes (2 hours)") { onSelectCountdown(120 * 60 * 1000L); onDismiss() }
            SleepTimerOption("End of chapter") { onSelectEndOfChapter(); onDismiss() }

            Divider(modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp), color = BookPlayerTheme.colors.borderColor)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Shake to snooze (+5m)",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                    Text(
                        text = "Shake device gently while fading to extend",
                        style = MaterialTheme.typography.labelSmall,
                        color = BookPlayerTheme.colors.textMuted
                    )
                }
                Switch(
                    checked = shakeToSnoozeEnabled,
                    onCheckedChange = onToggleShakeToSnooze,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = BookPlayerTheme.colors.onAccentPrimary,
                        checkedTrackColor = BookPlayerTheme.colors.accentPrimary,
                        uncheckedThumbColor = BookPlayerTheme.colors.textMuted,
                        uncheckedTrackColor = BookPlayerTheme.colors.bgCard
                    )
                )
            }

            Divider(modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp), color = BookPlayerTheme.colors.borderColor)
            SleepTimerOption("Turn off", icon = Icons.Default.CheckCircle) { onTurnOff(); onDismiss() }
        }
    }
}

@Composable
private fun SleepTimerOption(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onSelect: () -> Unit
) {
    ListItem(
        headlineContent = {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = BookPlayerTheme.colors.textPrimary
            )
        },
        trailingContent = icon?.let {
            {
                Icon(
                    imageVector = it,
                    contentDescription = null,
                    tint = BookPlayerTheme.colors.accentPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        },
        modifier = Modifier.clickable(onClick = onSelect)
    )
}