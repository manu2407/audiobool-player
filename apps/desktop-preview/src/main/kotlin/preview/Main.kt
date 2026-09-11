package preview

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay30
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.book.player.ui.player.components.SlimSeekBar
import com.book.player.ui.theme.BookPlayerTheme
import com.book.player.ui.theme.ThemePreset
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.isActive
import kotlin.math.abs
import kotlin.math.sin

private fun fakePeaks(count: Int): List<Float> {
    val out = ArrayList<Float>(count)
    for (i in 0 until count) {
        val t = i.toDouble() / count
        val envelope = 0.25 + 0.75 * abs(sin(t * Math.PI))
        val phrase = (0.5 + 0.5 * sin(t * 23.0)) * (0.5 + 0.5 * sin(t * 7.0))
        val detail = ((Math.random() * 2.0 - 1.0) * 0.25)
        out.add((envelope * phrase + detail).toFloat().coerceIn(0.03f, 1f))
    }
    return out
}

/** Mirrors the real PlayerController: position ticks every 500ms while playing. */
private class SimulatedBook {
    val durationMs: Long = 6L * 3_600_000L + 12L * 60_000L
    val peaks: List<Float> = fakePeaks(4000)
    val chapters: List<Pair<Long, Long>> = List(14) { i ->
        (durationMs / 14 * i) to (durationMs / 14 * (i + 1))
    }

    var positionMs by mutableLongStateOf(2L * 3_600_000L + 845_000L)
    var playing by mutableStateOf(true)
    var speed by mutableFloatStateOf(1f)

    val progress: Float get() = positionMs.toFloat() / durationMs

    suspend fun tick() {
        while (coroutineContext.isActive) {
            kotlinx.coroutines.delay(500)
            if (playing) {
                positionMs += (500 * speed).toLong()
                if (positionMs >= durationMs) positionMs = 0
            }
        }
    }

    fun chapterIndex(): Int =
        chapters.indexOfFirst { positionMs >= it.first && positionMs < it.second }
            .takeIf { it >= 0 } ?: 0

    fun jumpBy(direction: Int) {
        val target = (chapterIndex() + direction).coerceIn(0, chapters.size - 1)
        positionMs = chapters[target].first
    }

    fun cycleSpeed() {
        speed = when (speed) {
            1f -> 1.25f
            1.25f -> 1.5f
            1.5f -> 2f
            else -> 1f
        }
    }
}

@Composable
private fun GlassCard(
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    Surface(
        onClick = onClick ?: {},
        enabled = onClick != null,
        modifier = modifier,
        shape = RoundedCornerShape(BookPlayerTheme.shapes.card),
        color = BookPlayerTheme.colors.bgGlass,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
    ) {
        Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp), content = content)
    }
}

@Composable
private fun PanelAction(
    icon: ImageVector,
    label: String,
    value: String? = null,
    active: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) BookPlayerTheme.colors.accentPrimary else BookPlayerTheme.colors.textSecondary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = value ?: label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (active) BookPlayerTheme.colors.accentPrimary else BookPlayerTheme.colors.textPrimary,
            maxLines = 1
        )
        if (value != null) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = BookPlayerTheme.colors.textMuted
            )
        }
    }
}

@Composable
private fun PlayerUxDemo(book: SimulatedBook) {
    val progress = book.progress
    val chapterIdx = book.chapterIndex()

    // Artwork glow follows playing state, like PlayerArtwork on Android.
    val glow by animateFloatAsState(
        targetValue = if (book.playing) 34f else 12f,
        animationSpec = tween(400),
        label = "glow"
    )
    val playTint by animateColorAsState(
        targetValue = if (book.playing) BookPlayerTheme.colors.accentSecondary else BookPlayerTheme.colors.accentPrimary,
        label = "playTint"
    )

    Box(modifier = Modifier.fillMaxSize().background(BookPlayerTheme.colors.bgBase)) {
        // Desktop preview: soft static glow (fluid runs only on device via AGSL).
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(140.dp)
                .blur(32.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.18f),
                            Color.Transparent
                        )
                    )
                )
        )

        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(18.dp))
            Text(
                "NOW PLAYING",
                style = MaterialTheme.typography.labelMedium,
                color = BookPlayerTheme.colors.textSecondary
            )

            Spacer(Modifier.height(22.dp))

            // Artwork placeholder
            Box(
                modifier = Modifier
                    .size(width = 190.dp, height = 285.dp)
                    .shadow(
                        elevation = glow.dp,
                        shape = RoundedCornerShape(BookPlayerTheme.shapes.card),
                        ambientColor = BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.5f),
                        spotColor = BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.5f)
                    )
                    .clip(RoundedCornerShape(BookPlayerTheme.shapes.card))
                    .background(
                        Brush.verticalGradient(
                            listOf(BookPlayerTheme.colors.bgElevated, BookPlayerTheme.colors.bgCard)
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Mother of\nLearning",
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Serif),
                    color = BookPlayerTheme.colors.textMuted,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(Modifier.height(20.dp))

            Text(
                "Arc 3 — Mother of Learning",
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Serif),
                color = BookPlayerTheme.colors.textPrimary,
                textAlign = TextAlign.Center
            )
            Text(
                "nobody103 · Narrated by Jack Douglas",
                style = MaterialTheme.typography.bodyMedium,
                color = BookPlayerTheme.colors.accentPrimary
            )

            Spacer(Modifier.height(18.dp))

            // Single chapter card
            GlassCard(onClick = {}, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Chapter ${chapterIdx + 1} of ${book.chapters.size}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = BookPlayerTheme.colors.accentSecondary
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Chapter ${chapterIdx + 1}: Whispers of the Loop",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = BookPlayerTheme.colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = BookPlayerTheme.colors.textMuted,
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(Modifier.height(20.dp))

            SlimSeekBar(
                progress = progress,
                onSeek = { book.positionMs = (it * book.durationMs).toLong() },
                modifier = Modifier.fillMaxWidth()
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatTime(book.positionMs), style = MaterialTheme.typography.labelSmall, color = BookPlayerTheme.colors.textSecondary)
                Text("-" + formatTime(book.durationMs - book.positionMs), style = MaterialTheme.typography.labelSmall, color = BookPlayerTheme.colors.textMuted)
            }

            Spacer(Modifier.height(16.dp))

            // Transport controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TransportIcon(Icons.Default.Replay30, "Rewind 30s", 28.dp) { book.positionMs = (book.positionMs - 30_000).coerceAtLeast(0) }
                TransportIcon(Icons.Default.SkipPrevious, "Previous chapter", 34.dp) { book.jumpBy(-1) }
                Surface(
                    onClick = { book.playing = !book.playing },
                    modifier = Modifier
                        .size(74.dp)
                        .shadow(
                            elevation = 20.dp,
                            shape = RoundedCornerShape(50),
                            ambientColor = playTint.copy(alpha = 0.5f),
                            spotColor = playTint.copy(alpha = 0.5f)
                        ),
                    shape = RoundedCornerShape(50),
                    color = playTint
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (book.playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "Play/Pause",
                            modifier = Modifier.size(38.dp),
                            tint = Color.White
                        )
                    }
                }
                TransportIcon(Icons.Default.SkipNext, "Next chapter", 34.dp) { book.jumpBy(1) }
                TransportIcon(Icons.Default.Forward30, "Forward 30s", 28.dp) { book.positionMs = (book.positionMs + 30_000).coerceAtMost(book.durationMs) }
            }

            Spacer(Modifier.height(18.dp))

            // Action panel
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                PanelAction(Icons.Default.Speed, "Speed", value = "${book.speed}x", modifier = Modifier.weight(1f)) { book.cycleSpeed() }
                VerticalDivider()
                PanelAction(Icons.Default.Bedtime, "Sleep", modifier = Modifier.weight(1f)) {}
                VerticalDivider()
                PanelAction(Icons.Default.BookmarkBorder, "Bookmarks", modifier = Modifier.weight(1f)) {}
            }

            Spacer(Modifier.height(10.dp))
            Text(
                "KMP desktop preview — drag the seekbar, use transport controls; playback is simulated.",
                style = MaterialTheme.typography.labelSmall,
                color = BookPlayerTheme.colors.textMuted,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun VerticalDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(34.dp)
            .background(Color.White.copy(alpha = 0.08f))
    )
}

@Composable
private fun TransportIcon(icon: ImageVector, description: String, size: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    Icon(
        imageVector = icon,
        contentDescription = description,
        tint = BookPlayerTheme.colors.textPrimary,
        modifier = Modifier
            .size(size)
            .clickable(onClick = onClick)
    )
}

private fun formatTime(ms: Long): String {
    val seconds = (ms / 1000) % 60
    val minutes = (ms / (1000 * 60)) % 60
    val hours = ms / (1000 * 60 * 60)
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%02d:%02d".format(minutes, seconds)
}

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "BookPlayer — Player UX preview (KMP desktop)",
        state = rememberWindowState(width = 430.dp, height = 900.dp)
    ) {
        BookPlayerTheme(preset = ThemePreset.Obsidian) {
            val book = remember { SimulatedBook() }
            LaunchedEffect(Unit) { book.tick() }
            PlayerUxDemo(book)
        }
    }
}
