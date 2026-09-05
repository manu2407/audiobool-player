package com.book.player.ui.library.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.book.player.ui.theme.BookPlayerTheme
import java.io.File

@Composable
fun BookCover(
    coverPath: String?,
    modifier: Modifier = Modifier
) {
    // Cached per composition: stat-ing the file on every recomposition/scroll frame is wasted IO.
    val hasFile = remember(coverPath) { coverPath != null && File(coverPath).exists() }
    if (hasFile) {
        AsyncImage(
            model = remember(coverPath) { File(coverPath!!) },
            contentDescription = null,
            modifier = modifier,
            contentScale = ContentScale.Crop
        )
    } else {
        Box(
            modifier = modifier.background(
                Brush.linearGradient(
                    colors = listOf(
                        BookPlayerTheme.colors.bgElevated,
                        BookPlayerTheme.colors.bgCard
                    )
                )
            ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.AutoStories,
                contentDescription = null,
                tint = BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.6f),
                modifier = Modifier.size(28.dp)
            )
        }
    }
}
