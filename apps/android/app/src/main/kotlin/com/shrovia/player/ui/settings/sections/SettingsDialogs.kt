package com.shrovia.player.ui.settings.sections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shrovia.player.ui.settings.CleanupReport
import com.shrovia.player.ui.theme.ShroviaTheme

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
