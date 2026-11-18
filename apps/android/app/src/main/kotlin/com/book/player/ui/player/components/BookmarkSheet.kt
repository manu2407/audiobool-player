package com.book.player.ui.player.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.book.player.model.Bookmark
import com.book.player.playback.PlayerController
import com.book.player.ui.components.GlassCard
import com.book.player.ui.theme.BookPlayerTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun BookmarkSheet(
    bookmarks: List<Bookmark>,
    onBookmarkClick: (Bookmark) -> Unit,
    onDeleteClick: (Bookmark) -> Unit,
    onDismiss: () -> Unit,
    isPro: Boolean = true,
    onProClick: () -> Unit = {},
    controller: PlayerController? = null
) {
    // Pro gating line: Free ≤10 bookmarks/book, Pro unlimited
    val isGated = !isPro && bookmarks.size >= 10
    val displayedCount = if (!isPro) bookmarks.size.coerceAtMost(10) else bookmarks.size
    val visibleBookmarks = if (!isPro && bookmarks.size > 10) bookmarks.take(10) else bookmarks

    // Bookmark preview scrub state — plays ±3s around bookmark before jumping
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var previewJob by remember { mutableStateOf<Job?>(null) }
    var previewingId by remember { mutableStateOf<Long?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var noteDraft by remember { mutableStateOf("") }

    // Helper: previewBookmark(bookmark) { seek(previewStart); play(); delay 3000; pause(); seek(original) } via coroutine
    fun previewBookmark(bookmark: Bookmark) {
        val ctrl = controller ?: return
        previewJob?.cancel()
        previewJob = scope.launch {
            try {
                val original = ctrl.playbackState.value.positionMs
                val previewStart = (bookmark.position_ms - 1500L).coerceAtLeast(0L)
                previewingId = bookmark.id
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                ctrl.seek(previewStart)
                val wasPlaying = ctrl.playbackState.value.isPlaying
                if (!wasPlaying) ctrl.togglePlayPause() // play
                delay(3000)
                if (ctrl.playbackState.value.isPlaying) ctrl.togglePlayPause() // pause
                ctrl.seek(original)
            } finally {
                previewingId = null
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { previewJob?.cancel() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = BookPlayerTheme.colors.bgSurface,
        dragHandle = { SheetDragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 32.dp)
        ) {
            // Header: title + count (10 vs actual when not Pro) + Pro badge
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = BookPlayerTheme.spacing.large)
                    .padding(top = BookPlayerTheme.spacing.small, bottom = BookPlayerTheme.spacing.small),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Bookmarks",
                        style = MaterialTheme.typography.titleLarge,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                    Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.small))
                    Text(
                        text = if (!isPro) "$displayedCount/10" else "$displayedCount",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isGated) BookPlayerTheme.colors.accentSecondary else BookPlayerTheme.colors.textMuted
                    )
                }
                if (isGated) {
                    Surface(
                        shape = RoundedCornerShape(BookPlayerTheme.shapes.pill),
                        color = BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.15f),
                        border = BorderStroke(1.dp, BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.30f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = BookPlayerTheme.colors.accentSecondary,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Pro",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = BookPlayerTheme.colors.accentSecondary
                            )
                        }
                    }
                }
            }

            // Add Bookmark button — gated at 10, otherwise opens note dialog
            Button(
                onClick = { if (isGated) onProClick() else showAddDialog = true },
                enabled = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = BookPlayerTheme.spacing.large)
                    .padding(bottom = BookPlayerTheme.spacing.small),
                shape = RoundedCornerShape(BookPlayerTheme.shapes.button),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BookPlayerTheme.colors.accentSecondary,
                    contentColor = BookPlayerTheme.colors.onAccentSecondary,
                    disabledContainerColor = BookPlayerTheme.colors.bgCard,
                    disabledContentColor = BookPlayerTheme.colors.textMuted
                ),
                contentPadding = PaddingValues(vertical = 10.dp)
            ) {
                if (isGated) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.small))
                }
                Text(
                    text = if (isGated) "Add Bookmark — Pro" else "Add Bookmark",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (showAddDialog) {
                AlertDialog(
                    onDismissRequest = { showAddDialog = false },
                    title = { Text("Add Bookmark") },
                    text = {
                        OutlinedTextField(
                            value = noteDraft,
                            onValueChange = { noteDraft = it },
                            placeholder = { Text("Note (optional)") },
                            singleLine = false,
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            controller?.addBookmark(noteDraft.takeIf { it.isNotBlank() })
                            noteDraft = ""
                            showAddDialog = false
                        }) { Text("Save") }
                    },
                    dismissButton = {
                        TextButton(onClick = { showAddDialog = false }) { Text("Cancel") }
                    }
                )
            }

            // Inline GlassCard lock when Free hits cap
            if (isGated) {
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = BookPlayerTheme.spacing.large)
                        .padding(bottom = BookPlayerTheme.spacing.medium)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(BookPlayerTheme.spacing.medium),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = BookPlayerTheme.colors.accentSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.small))
                            Text(
                                text = "Unlimited bookmarks is Pro — 10/10",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = BookPlayerTheme.colors.textPrimary
                            )
                        }
                        Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.medium))
                        Button(
                            onClick = onProClick,
                            shape = RoundedCornerShape(BookPlayerTheme.shapes.button),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = BookPlayerTheme.colors.accentSecondary,
                                contentColor = BookPlayerTheme.colors.onAccentSecondary
                            ),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "See Pro",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            if (visibleBookmarks.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("No bookmarks yet", color = BookPlayerTheme.colors.textMuted)
                }
            } else {
                LazyColumn {
                    items(visibleBookmarks) { bookmark ->
                        val isPreviewing = previewingId == bookmark.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = { onBookmarkClick(bookmark) },
                                    onLongClick = { previewBookmark(bookmark) }
                                )
                                .padding(BookPlayerTheme.spacing.large),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = formatTime(bookmark.position_ms),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (isPreviewing) BookPlayerTheme.colors.accentSecondary else BookPlayerTheme.colors.textPrimary
                                )
                                if (bookmark.note != null) {
                                    Text(
                                        text = bookmark.note,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = BookPlayerTheme.colors.textSecondary
                                    )
                                }
                                if (isPreviewing) {
                                    Text(
                                        text = "Previewing…",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = BookPlayerTheme.colors.accentSecondary
                                    )
                                }
                            }
                            // Preview button — explicit trigger in addition to long-press
                            if (controller != null) {
                                IconButton(onClick = { previewBookmark(bookmark) }) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = "Preview",
                                        tint = if (isPreviewing) BookPlayerTheme.colors.accentSecondary else BookPlayerTheme.colors.textSecondary
                                    )
                                }
                            }
                            IconButton(onClick = { onDeleteClick(bookmark) }) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Delete",
                                    tint = BookPlayerTheme.colors.statusError
                                )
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
