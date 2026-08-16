package com.audiobool.player.ui.player.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.audiobool.player.model.Chapter
import com.audiobool.player.ui.theme.AudioboolTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChapterSelectionSheet(
    chapters: List<Chapter>,
    currentChapterId: String?,
    onChapterClick: (Chapter) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = AudioboolTheme.colors.bgSurface,
        scrimColor = Color.Black.copy(alpha = 0.5f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 32.dp)
        ) {
            Text(
                text = "Chapters",
                style = MaterialTheme.typography.titleLarge,
                color = AudioboolTheme.colors.textPrimary,
                modifier = Modifier.padding(AudioboolTheme.spacing.large)
            )

            LazyColumn {
                items(chapters) { chapter ->
                    val isSelected = chapter.chapter_id == currentChapterId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onChapterClick(chapter) }
                            .background(if (isSelected) AudioboolTheme.colors.accentPrimary.copy(alpha = 0.1f) else Color.Transparent)
                            .padding(AudioboolTheme.spacing.large),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = chapter.title,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) AudioboolTheme.colors.accentPrimary else AudioboolTheme.colors.textPrimary
                            )
                            Text(
                                text = formatTime(chapter.start_ms),
                                style = MaterialTheme.typography.bodySmall,
                                color = AudioboolTheme.colors.textMuted
                            )
                        }
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .background(AudioboolTheme.colors.accentPrimary, RoundedCornerShape(50))
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatTime(ms: Long): String {
    val seconds = (ms / 1000) % 60
    val minutes = (ms / (1000 * 60)) % 60
    val hours = ms / (1000 * 60 * 60)
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%02d:%02d".format(minutes, seconds)
}
