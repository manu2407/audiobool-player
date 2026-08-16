package com.audiobool.player.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.audiobool.player.playback.PlayerController
import com.audiobool.player.ui.library.components.BookCover
import com.audiobool.player.ui.theme.AudioboolTheme

@Composable
fun NowPlayingBar(
    controller: PlayerController,
    onBarClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val book by controller.currentBook.collectAsState()
    val state by controller.playbackState.collectAsState()

    if (book == null) return

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(68.dp)
            .padding(horizontal = AudioboolTheme.spacing.medium)
            .clip(RoundedCornerShape(AudioboolTheme.shapes.miniPlayer))
            .clickable(onClick = onBarClick),
        color = AudioboolTheme.colors.bgSurface,
        tonalElevation = 8.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = AudioboolTheme.spacing.small),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BookCover(
                coverPath = book?.cover_art_path,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(AudioboolTheme.shapes.small))
            )

            Spacer(modifier = Modifier.width(AudioboolTheme.spacing.medium))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = book?.title ?: "",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = AudioboolTheme.colors.textPrimary
                )
                Text(
                    text = book?.author ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = AudioboolTheme.colors.textSecondary
                )
            }

            IconButton(onClick = { controller.togglePlayPause() }) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (state.isPlaying) "Pause" else "Play",
                    tint = AudioboolTheme.colors.accentPrimary
                )
            }
        }

        // Progress line
        val progress = if (state.durationMs > 0) state.positionMs.toFloat() / state.durationMs else 0f
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 2.dp),
            contentAlignment = Alignment.BottomStart
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .height(2.dp)
                    .background(AudioboolTheme.colors.accentPrimary)
            )
        }
    }
}
