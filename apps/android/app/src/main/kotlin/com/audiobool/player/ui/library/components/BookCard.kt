package com.audiobool.player.ui.library.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.audiobool.player.model.BookSummary
import com.audiobool.player.ui.library.LibraryViewMode
import com.audiobool.player.ui.theme.AudioboolTheme
import java.io.File

@Composable
fun BookCard(
    book: BookSummary,
    viewMode: LibraryViewMode,
    onClick: () -> Unit,
    onPlayClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    when (viewMode) {
        LibraryViewMode.Grid -> GridBookCard(book, onClick, onPlayClick, modifier)
        LibraryViewMode.List -> ListBookCard(book, onClick, onPlayClick, modifier)
        LibraryViewMode.Compact -> CompactBookCard(book, onClick, onPlayClick, modifier)
    }
}

@Composable
private fun GridBookCard(
    book: BookSummary,
    onClick: () -> Unit,
    onPlayClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(AudioboolTheme.shapes.card),
        colors = CardDefaults.cardColors(containerColor = AudioboolTheme.colors.bgCard)
    ) {
        Column {
            Box(modifier = Modifier.aspectRatio(1f)) {
                BookCover(
                    coverPath = book.cover_art_path,
                    modifier = Modifier.fillMaxSize()
                )
                
                // Play button overlay
                IconButton(
                    onClick = onPlayClick,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(AudioboolTheme.spacing.small)
                        .size(40.dp)
                        .background(
                            color = AudioboolTheme.colors.accentHero,
                            shape = RoundedCornerShape(50)
                        )
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Play",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            
            Column(modifier = Modifier.padding(AudioboolTheme.spacing.small)) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = AudioboolTheme.colors.textPrimary
                )
                Text(
                    text = book.author ?: "Unknown Author",
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = AudioboolTheme.colors.textSecondary
                )
            }
        }
    }
}

@Composable
private fun ListBookCard(
    book: BookSummary,
    onClick: () -> Unit,
    onPlayClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(AudioboolTheme.shapes.card),
        colors = CardDefaults.cardColors(containerColor = AudioboolTheme.colors.bgCard)
    ) {
        Row(
            modifier = Modifier
                .padding(AudioboolTheme.spacing.small)
                .height(80.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BookCover(
                coverPath = book.cover_art_path,
                modifier = Modifier
                    .size(80.dp)
                    .clip(RoundedCornerShape(AudioboolTheme.shapes.medium))
            )
            
            Spacer(modifier = Modifier.width(AudioboolTheme.spacing.medium))
            
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = AudioboolTheme.colors.textPrimary
                )
                Text(
                    text = book.author ?: "Unknown Author",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = AudioboolTheme.colors.textSecondary
                )
                
                Spacer(modifier = Modifier.height(4.dp))
                
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Badge(
                        containerColor = AudioboolTheme.colors.accentPrimary.copy(alpha = 0.2f),
                        contentColor = AudioboolTheme.colors.accentPrimary
                    ) {
                        Text(text = book.format.uppercase(), style = MaterialTheme.typography.labelSmall)
                    }
                    Spacer(modifier = Modifier.width(AudioboolTheme.spacing.small))
                    Text(
                        text = formatDuration(book.duration_ms),
                        style = MaterialTheme.typography.labelSmall,
                        color = AudioboolTheme.colors.textMuted
                    )
                }
            }
            
            IconButton(
                onClick = onPlayClick,
                modifier = Modifier
                    .size(48.dp)
                    .background(
                        color = AudioboolTheme.colors.accentHero,
                        shape = RoundedCornerShape(50)
                    )
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Play",
                    tint = Color.White
                )
            }
        }
    }
}

@Composable
private fun CompactBookCard(
    book: BookSummary,
    onClick: () -> Unit,
    onPlayClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Similar to List but smaller and without badges
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(AudioboolTheme.shapes.medium),
        colors = CardDefaults.cardColors(containerColor = AudioboolTheme.colors.bgCard)
    ) {
        Row(
            modifier = Modifier
                .padding(AudioboolTheme.spacing.xsmall)
                .height(48.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BookCover(
                coverPath = book.cover_art_path,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(AudioboolTheme.shapes.small))
            )
            
            Spacer(modifier = Modifier.width(AudioboolTheme.spacing.small))
            
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = AudioboolTheme.colors.textPrimary
                )
                Text(
                    text = book.author ?: "Unknown Author",
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = AudioboolTheme.colors.textSecondary
                )
            }
            
            IconButton(onClick = onPlayClick) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Play",
                    tint = AudioboolTheme.colors.accentHero
                )
            }
        }
    }
}

@Composable
fun BookCover(
    coverPath: String?,
    modifier: Modifier = Modifier
) {
    if (coverPath != null && File(coverPath).exists()) {
        AsyncImage(
            model = File(coverPath),
            contentDescription = null,
            modifier = modifier,
            contentScale = ContentScale.Crop
        )
    } else {
        Box(
            modifier = modifier.background(AudioboolTheme.colors.bgElevated),
            contentAlignment = Alignment.Center
        ) {
            // Placeholder icon
            Icon(
                imageVector = Icons.Default.PlayArrow, // Replace with book icon later
                contentDescription = null,
                tint = AudioboolTheme.colors.textMuted,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

private fun formatDuration(ms: Long): String {
    val totalSeconds = ms / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
}
