package com.book.player.ui.player.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.book.player.model.Chapter
import com.book.player.ui.theme.BookPlayerTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChapterSelectionSheet(
    chapters: List<Chapter>,
    currentChapterId: String?,
    onChapterClick: (Chapter) -> Unit,
    onDismiss: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val filteredChapters = remember(chapters, searchQuery) {
        if (searchQuery.isBlank()) chapters
        else {
            val q = searchQuery.trim().lowercase()
            chapters.filter {
                it.title.lowercase().contains(q) ||
                "chapter ${it.chapter_index + 1}".contains(q) ||
                "${it.chapter_index + 1}".contains(q)
            }
        }
    }

    val listState = rememberLazyListState()

    // Auto-scroll to currently playing chapter on launch
    LaunchedEffect(currentChapterId) {
        if (searchQuery.isBlank() && currentChapterId != null) {
            val index = chapters.indexOfFirst { it.chapter_id == currentChapterId }
            if (index >= 0) {
                listState.scrollToItem((index - 1).coerceAtLeast(0))
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = BookPlayerTheme.colors.bgSurface,
        scrimColor = Color.Black.copy(alpha = 0.5f),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = { SheetDragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
        ) {
            // Header Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = BookPlayerTheme.spacing.large, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Chapters",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                    Text(
                        text = "${chapters.size} chapters",
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPlayerTheme.colors.textMuted
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close",
                        tint = BookPlayerTheme.colors.textSecondary
                    )
                }
            }

            // Search Bar
            if (chapters.size > 5) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = BookPlayerTheme.spacing.large)
                        .padding(bottom = 12.dp)
                ) {
                    TextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        placeholder = {
                            Text(
                                text = "Search ${chapters.size} chapters...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = BookPlayerTheme.colors.textMuted
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = BookPlayerTheme.colors.textMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(
                                        imageVector = Icons.Default.Clear,
                                        contentDescription = "Clear search",
                                        tint = BookPlayerTheme.colors.textMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = BookPlayerTheme.colors.bgCard,
                            unfocusedContainerColor = BookPlayerTheme.colors.bgCard,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            cursorColor = BookPlayerTheme.colors.accentPrimary,
                            focusedTextColor = BookPlayerTheme.colors.textPrimary,
                            unfocusedTextColor = BookPlayerTheme.colors.textPrimary
                        ),
                        shape = RoundedCornerShape(BookPlayerTheme.shapes.pill),
                        singleLine = true
                    )
                }
            }

            // Chapters List
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 500.dp),
                contentPadding = PaddingValues(horizontal = BookPlayerTheme.spacing.large, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(filteredChapters, key = { _, ch -> ch.chapter_id }) { _, chapter ->
                    val isSelected = chapter.chapter_id == currentChapterId
                    val durationMs = (chapter.end_ms - chapter.start_ms).coerceAtLeast(0L)

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onChapterClick(chapter) },
                        color = if (isSelected) BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.12f)
                                else Color.Transparent,
                        border = if (isSelected) BorderStroke(1.dp, BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.35f))
                                 else null,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Chapter index badge or Now Playing audio wave icon
                            if (isSelected) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .background(
                                            BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.20f),
                                            CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.GraphicEq,
                                        contentDescription = "Playing",
                                        tint = BookPlayerTheme.colors.accentPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .background(BookPlayerTheme.colors.bgCard, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${chapter.chapter_index + 1}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = BookPlayerTheme.colors.textMuted
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            // Chapter Title and Timestamps
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = chapter.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) BookPlayerTheme.colors.accentPrimary else BookPlayerTheme.colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = formatTime(chapter.start_ms),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = BookPlayerTheme.colors.textMuted
                                    )
                                    if (durationMs > 0L) {
                                        Text(
                                            text = " • ${formatChapterDuration(durationMs)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = BookPlayerTheme.colors.textMuted
                                        )
                                    }
                                }
                            }

                            if (isSelected) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(BookPlayerTheme.shapes.pill),
                                    color = BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.18f)
                                ) {
                                    Text(
                                        text = "Playing",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = BookPlayerTheme.colors.accentPrimary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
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

private fun formatChapterDuration(ms: Long): String {
    val totalMinutes = (ms / 60000).toInt()
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return when {
        hours > 0 && minutes > 0 -> "${hours}h ${minutes}m"
        hours > 0 -> "${hours}h"
        minutes > 0 -> "${minutes}m"
        else -> "${ms / 1000}s"
    }
}
