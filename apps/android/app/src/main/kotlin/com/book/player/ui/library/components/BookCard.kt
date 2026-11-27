package com.book.player.ui.library.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.book.player.ui.theme.BookPlayerTheme
import java.io.File

@Composable
fun StreamBadge(modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.18f),
        border = BorderStroke(0.5.dp, BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.4f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.CloudQueue,
                contentDescription = null,
                tint = BookPlayerTheme.colors.accentPrimary,
                modifier = Modifier.size(10.dp)
            )
            Spacer(modifier = Modifier.width(3.dp))
            Text(
                text = "STREAM",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                color = BookPlayerTheme.colors.accentPrimary
            )
        }
    }
}

@Composable
fun BookCover(
    coverPath: String?,
    modifier: Modifier = Modifier
) {
    val isHttp = remember(coverPath) {
        coverPath != null && (coverPath.startsWith("http://") || coverPath.startsWith("https://"))
    }
    val hasLocalFile = remember(coverPath) {
        coverPath != null && !isHttp && File(coverPath).exists()
    }

    if (isHttp || hasLocalFile) {
        val model = remember(coverPath, isHttp) {
            if (isHttp) coverPath else File(coverPath!!)
        }
        AsyncImage(
            model = model,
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
