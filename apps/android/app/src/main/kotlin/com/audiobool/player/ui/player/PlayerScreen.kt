package com.audiobool.player.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.audiobool.player.playback.PlayerController
import com.audiobool.player.ui.components.AudioboolBackground
import com.audiobool.player.ui.player.components.WaveformProgressBar
import com.audiobool.player.ui.player.components.ChapterSelectionSheet
import com.audiobool.player.ui.player.components.BookmarkSheet
import com.audiobool.player.ui.theme.AudioboolTheme
import java.io.File

@Composable
fun PlayerScreen(
    controller: PlayerController,
    onBackClick: () -> Unit
) {
    val book by controller.currentBook.collectAsState()
    val state by controller.playbackState.collectAsState()
    val peaks by controller.waveformPeaks.collectAsState()
    val chapters by controller.chapters.collectAsState()
    val currentChapter by controller.currentChapter.collectAsState()
    val bookmarks by controller.bookmarks.collectAsState()

    var showChapterSheet by remember { mutableStateOf(false) }
    var showBookmarkSheet by remember { mutableStateOf(false) }

    if (book == null) return

    AudioboolBackground {
        Box(modifier = Modifier.fillMaxSize()) {
            // Ambient Blur Background
            if (book?.cover_art_path != null) {
                AsyncImage(
                    model = File(book?.cover_art_path!!),
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(50.dp),
                    contentScale = ContentScale.Crop,
                    alpha = 0.3f
                )
            }
            
            // Gradient Overlay
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                AudioboolTheme.colors.bgBase.copy(alpha = 0.8f),
                                AudioboolTheme.colors.bgBase
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .padding(AudioboolTheme.spacing.large),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Close", tint = AudioboolTheme.colors.textPrimary)
                    }
                    Text(
                        text = "Now Playing",
                        style = MaterialTheme.typography.labelLarge,
                        color = AudioboolTheme.colors.textSecondary
                    )
                    IconButton(onClick = { /* More menu */ }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "More", tint = AudioboolTheme.colors.textPrimary)
                    }
                }

                Spacer(modifier = Modifier.weight(0.5f))

                // Artwork
                Surface(
                    modifier = Modifier
                        .size(300.dp)
                        .clip(RoundedCornerShape(AudioboolTheme.shapes.card)),
                    color = AudioboolTheme.colors.bgElevated,
                    tonalElevation = 12.dp
                ) {
                    if (book?.cover_art_path != null) {
                        AsyncImage(
                            model = File(book?.cover_art_path!!),
                            contentDescription = null,
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.MusicNote, contentDescription = null, modifier = Modifier.size(80.dp), tint = AudioboolTheme.colors.textMuted)
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(0.5f))

                // Metadata
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = book?.title ?: "",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = AudioboolTheme.colors.textPrimary,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = book?.author ?: "Unknown Author",
                        style = MaterialTheme.typography.titleMedium,
                        color = AudioboolTheme.colors.accentPrimary,
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(modifier = Modifier.height(AudioboolTheme.spacing.xlarge))

                // Chapter Info
                if (currentChapter != null) {
                    Text(
                        text = currentChapter?.title ?: "",
                        style = MaterialTheme.typography.labelLarge,
                        color = AudioboolTheme.colors.textSecondary,
                        modifier = Modifier.clickable { showChapterSheet = true }
                    )
                }

                Spacer(modifier = Modifier.height(AudioboolTheme.spacing.medium))

                // Waveform Seeker
                val progress = if (state.durationMs > 0) state.positionMs.toFloat() / state.durationMs else 0f
                WaveformProgressBar(
                    peaks = peaks,
                    progress = progress,
                    onSeek = { controller.seek((it * state.durationMs).toLong()) }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(formatTime(state.positionMs), style = MaterialTheme.typography.labelSmall, color = AudioboolTheme.colors.textMuted)
                    Text("-" + formatTime(state.durationMs - state.positionMs), style = MaterialTheme.typography.labelSmall, color = AudioboolTheme.colors.textMuted)
                }

                Spacer(modifier = Modifier.height(AudioboolTheme.spacing.xlarge))

                // Transport Controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { controller.skipBy(-30) }) {
                        Icon(Icons.Default.Replay30, contentDescription = "-30s", modifier = Modifier.size(32.dp), tint = AudioboolTheme.colors.textPrimary)
                    }
                    IconButton(onClick = { /* Prev Chapter */ }) {
                        Icon(Icons.Default.SkipPrevious, contentDescription = "Prev", modifier = Modifier.size(40.dp), tint = AudioboolTheme.colors.textPrimary)
                    }
                    
                    Surface(
                        modifier = Modifier
                            .size(72.dp)
                            .clickable { controller.togglePlayPause() },
                        shape = RoundedCornerShape(50),
                        color = AudioboolTheme.colors.accentHero
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = "Play/Pause",
                                modifier = Modifier.size(40.dp),
                                tint = Color.White
                            )
                        }
                    }

                    IconButton(onClick = { /* Next Chapter */ }) {
                        Icon(Icons.Default.SkipNext, contentDescription = "Next", modifier = Modifier.size(40.dp), tint = AudioboolTheme.colors.textPrimary)
                    }
                    IconButton(onClick = { controller.skipBy(30) }) {
                        Icon(Icons.Default.Forward30, contentDescription = "+30s", modifier = Modifier.size(32.dp), tint = AudioboolTheme.colors.textPrimary)
                    }
                }

                Spacer(modifier = Modifier.height(AudioboolTheme.spacing.xxlarge))

                // Bottom actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = { /* Speed Sheet */ }) {
                        Icon(Icons.Default.Speed, contentDescription = "Speed", tint = AudioboolTheme.colors.textSecondary)
                    }
                    IconButton(onClick = { showBookmarkSheet = true }) {
                        Icon(Icons.Default.Bookmark, contentDescription = "Bookmarks", tint = AudioboolTheme.colors.textSecondary)
                    }
                    IconButton(onClick = { controller.addBookmark() }) {
                        Icon(Icons.Default.AddLocation, contentDescription = "Add Bookmark", tint = AudioboolTheme.colors.accentPrimary)
                    }
                    IconButton(onClick = { /* Sleep Timer */ }) {
                        Icon(Icons.Default.Snooze, contentDescription = "Sleep Timer", tint = AudioboolTheme.colors.textSecondary)
                    }
                    IconButton(onClick = { showChapterSheet = true }) {
                        Icon(Icons.Default.List, contentDescription = "Chapters", tint = AudioboolTheme.colors.textSecondary)
                    }
                }
            }
        }

        // Sheets
        if (showChapterSheet) {
            ChapterSelectionSheet(
                chapters = chapters,
                currentChapterId = currentChapter?.chapter_id,
                onChapterClick = { 
                    controller.seek(it.start_ms)
                    showChapterSheet = false
                },
                onDismiss = { showChapterSheet = false }
            )
        }

        if (showBookmarkSheet) {
            BookmarkSheet(
                bookmarks = bookmarks,
                onBookmarkClick = {
                    controller.seek(it.position_ms)
                    showBookmarkSheet = false
                },
                onDeleteClick = { controller.deleteBookmark(it.id) },
                onDismiss = { showBookmarkSheet = false }
            )
        }
    }
}

private fun formatTime(ms: Long): String {
    val seconds = (ms / 1000) % 60
    val minutes = (ms / (1000 * 60)) % 60
    val hours = ms / (1000 * 60 * 60)
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%02d:%02d".format(minutes, seconds)
}
