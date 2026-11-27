package com.book.player.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.book.player.playback.PlayerController
import com.book.player.ui.library.components.BookCover
import com.book.player.ui.theme.BookPlayerTheme
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeChild

@Composable
fun NowPlayingBar(
    controller: PlayerController,
    onBarClick: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null
) {
    val book by controller.currentBook.collectAsState()
    val state by controller.playbackState.collectAsState()
    val currentChapter by controller.currentChapter.collectAsState()

    if (book == null) return

    val progress = if (state.durationMs > 0) {
        (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f)
    } else 0f

    // Linear easing over one tick period so the line glides instead of stepping.
    val progressFraction by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(durationMillis = 500, easing = LinearEasing),
        label = "progress"
    )

    val playTint by animateColorAsState(
        targetValue = if (state.isPlaying) BookPlayerTheme.colors.accentSecondary else BookPlayerTheme.colors.accentPrimary,
        label = "play"
    )
    val playIconTint by animateColorAsState(
        targetValue = if (state.isPlaying) BookPlayerTheme.colors.onAccentSecondary else BookPlayerTheme.colors.onAccentPrimary,
        label = "playIconTint"
    )

    val isLight = BookPlayerTheme.colors.isLightTheme
    val glassShape = RoundedCornerShape(BookPlayerTheme.shapes.miniPlayer)
    val specularBorder = androidx.compose.foundation.BorderStroke(
        width = 1.25.dp,
        brush = Brush.verticalGradient(
            colors = listOf(
                if (isLight) Color.White.copy(alpha = 0.95f) else Color.White.copy(alpha = 0.42f),
                if (isLight) Color.White.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.14f),
                if (isLight) Color(0xFFD4C8B8).copy(alpha = 0.30f) else Color.White.copy(alpha = 0.05f)
            )
        )
    )

    val frosted = hazeState?.let {
        Modifier.hazeChild(
            state = it,
            shape = glassShape,
            tint = if (isLight) Color.White.copy(alpha = 0.25f) else BookPlayerTheme.colors.bgSurface.copy(alpha = 0.35f)
        )
    } ?: Modifier

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 20.dp,
                shape = glassShape,
                ambientColor = Color.Black.copy(alpha = if (isLight) 0.10f else 0.42f),
                spotColor = Color.Black.copy(alpha = if (isLight) 0.16f else 0.55f)
            )
            .clip(glassShape)
            .then(frosted)
            .clickable(onClick = onBarClick),
        color = if (isLight) {
            Color(0xFFFBF8F3).copy(alpha = 0.89f)
        } else {
            BookPlayerTheme.colors.bgSurface.copy(alpha = 0.86f)
        },
        border = specularBorder
    ) {
        Box {
            // Thin progress line at the very top edge
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(BookPlayerTheme.colors.borderColor.copy(alpha = 0.5f))
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(progressFraction)
                    .height(2.dp)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                BookPlayerTheme.colors.accentSecondary,
                                BookPlayerTheme.colors.accentPrimary
                            )
                        )
                    )
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .padding(horizontal = BookPlayerTheme.spacing.small),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowUp,
                    contentDescription = "Expand player",
                    tint = BookPlayerTheme.colors.textSecondary,
                    modifier = Modifier
                        .size(20.dp)
                        .clickable(onClick = onBarClick)
                )

                Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.xsmall))

                BookCover(
                    coverPath = book?.cover_art_path,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(BookPlayerTheme.shapes.small))
                )

                Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.small))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = currentChapter?.let { "Chapter ${it.chapter_index + 1} · ${it.title}" }
                            ?: book?.title ?: "",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                    Text(
                        text = if (currentChapter != null) book?.title ?: "" else book?.author ?: "",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = BookPlayerTheme.colors.textSecondary
                    )
                }

                Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.small))

                Surface(
                    onClick = { controller.onPlayPauseTapped() },
                    modifier = Modifier
                        .size(34.dp)
                        .shadow(
                            elevation = 8.dp,
                            shape = RoundedCornerShape(50),
                            ambientColor = BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.35f),
                            spotColor = BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.35f)
                        ),
                    shape = RoundedCornerShape(50),
                    color = playTint
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Crossfade(
                            targetState = state.isPlaying,
                            animationSpec = tween(durationMillis = 150),
                            label = "playIcon"
                        ) { playing ->
                            Icon(
                                imageVector = if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (playing) "Pause" else "Play",
                                modifier = Modifier.size(18.dp),
                                tint = playIconTint
                            )
                        }
                    }
                }

                Icon(
                    imageVector = Icons.Default.SkipNext,
                    contentDescription = "Next chapter",
                    tint = BookPlayerTheme.colors.textPrimary,
                    modifier = Modifier
                        .padding(start = BookPlayerTheme.spacing.xsmall)
                        .size(20.dp)
                        .clickable { controller.jumpToChapter(1) }
                )
            }
        }
    }
}
