package com.shrovia.player.ui.home

import android.os.Build
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shrovia.player.model.BookSummary
import com.shrovia.player.util.isBookFinished
import com.shrovia.player.ui.components.ShroviaBackground
import com.shrovia.player.ui.components.ShroviaLogo
import com.shrovia.player.ui.library.components.BookCover
import com.shrovia.player.ui.theme.ShroviaTheme
import java.util.Calendar

private data class HomeSeriesGroup(
    val name: String,
    val books: List<BookSummary>,
    val activeBook: BookSummary,
    val progress: Float
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    books: List<BookSummary>,
    onPlayBook: (BookSummary) -> Unit,
    onOpenDetails: (BookSummary) -> Unit = onPlayBook
) {
    val scrollState = rememberScrollState()
    var selectedSeries by remember { mutableStateOf<HomeSeriesGroup?>(null) }

    val heroBook = remember(books) {
        books.filter { (it.last_played_at ?: 0L) > 0L }
            .maxByOrNull { it.last_played_at ?: 0L }
            ?: books.maxByOrNull { it.added_at }
    }

    val topTwoSeries = remember(books) {
        books.filter { !it.series.isNullOrBlank() }
            .groupBy { it.series!!.trim() }
            .map { (name, group) ->
                val sorted = group.sortedWith(
                    compareBy<BookSummary> { it.series_position ?: Double.MAX_VALUE }
                        .thenBy { it.title.lowercase() }
                )
                val active = sorted
                    .filter { (it.last_played_at ?: 0L) > 0L }
                    .maxByOrNull { it.last_played_at ?: 0L }
                    ?: sorted.first()
                val totalDur = sorted.sumOf { it.duration_ms.coerceAtLeast(0L) }
                val totalPos = sorted.sumOf { (it.resume_position_ms ?: 0L).coerceAtLeast(0L) }
                val pct = if (totalDur > 0L) (totalPos.toFloat() / totalDur.toFloat()).coerceIn(0f, 1f) else 0f
                HomeSeriesGroup(name = name, books = sorted, activeBook = active, progress = pct)
            }
            .sortedWith(
                compareByDescending<HomeSeriesGroup> { group ->
                    group.books.maxOfOrNull { it.last_played_at ?: 0L } ?: 0L
                }.thenByDescending { group ->
                    group.books.maxOfOrNull { it.added_at } ?: 0L
                }
            )
            .take(2)
    }

    val topTwoSingles = remember(books) {
        val standalones = books.filter { it.series.isNullOrBlank() }
        val comparator = compareByDescending<BookSummary> { it.last_played_at ?: 0L }
            .thenByDescending { it.added_at }
        val serverSingles = standalones
            .filter { it.book_id.startsWith("kestrel-") }
            .sortedWith(comparator)
        val localSingles = standalones
            .filter { !it.book_id.startsWith("kestrel-") }
            .sortedWith(comparator)
        (serverSingles + localSingles).take(2)
    }

    val totalHours = remember(books) {
        val ms = books.sumOf { (it.resume_position_ms ?: 0L).coerceAtLeast(0L) }
        (ms / 3_600_000L).toInt()
    }
    val finishedCount = remember(books) {
        books.count { isBookFinished(it.resume_position_ms ?: 0L, it.duration_ms) }
    }
    val inProgressCount = remember(books) {
        books.count {
            val pos = it.resume_position_ms ?: 0L
            pos > 0L && !isBookFinished(pos, it.duration_ms)
        }
    }

    val sessionLabel = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "Morning Session"
            in 12..16 -> "Afternoon Session"
            in 17..20 -> "Evening Session"
            else -> "Night Session"
        }
    }

    selectedSeries?.let { series ->
        ModalBottomSheet(
            onDismissRequest = { selectedSeries = null },
            containerColor = ShroviaTheme.colors.bgElevated,
            contentColor = ShroviaTheme.colors.textPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ShroviaTheme.spacing.large)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = series.name,
                    style = ShroviaTheme.typography.serifTitle,
                    color = ShroviaTheme.colors.textPrimary
                )
                Text(
                    text = "${series.books.size} ${if (series.books.size == 1) "Book" else "Books"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = ShroviaTheme.colors.textMuted
                )
                Spacer(modifier = Modifier.height(4.dp))
                LazyColumn(
                    modifier = Modifier.heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(series.books, key = { it.book_id }) { book ->
                        val posMs = (book.resume_position_ms ?: 0L).coerceAtLeast(0L)
                        val pct = if (book.duration_ms > 0L) ((posMs * 100) / book.duration_ms).toInt() else 0
                        Surface(
                            onClick = {
                                selectedSeries = null
                                onPlayBook(book)
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = ShroviaTheme.colors.bgCard,
                            border = BorderStroke(1.dp, ShroviaTheme.colors.borderColor)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                BookCover(
                                    coverPath = book.cover_art_path,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = book.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = ShroviaTheme.colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "$pct% · ${formatHomeDuration(book.duration_ms)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ShroviaTheme.colors.textMuted
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Play",
                                    tint = ShroviaTheme.colors.accentPrimary
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    ShroviaBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = ShroviaTheme.spacing.large)
                .padding(top = ShroviaTheme.spacing.xlarge, bottom = ShroviaTheme.glass.playerBar),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = sessionLabel.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        color = ShroviaTheme.colors.accentPrimary
                    )
                    Text(
                        text = "Home",
                        style = ShroviaTheme.typography.serifHeader,
                        color = ShroviaTheme.colors.textPrimary
                    )
                }
                ShroviaLogo(size = 40.dp)
            }

            // 1. TOP: Artwork-backed Resume Hero Card
            heroBook?.let { book ->
                HeroResumeCard(
                    book = book,
                    onPlay = { onPlayBook(book) },
                    onCardClick = { onOpenDetails(book) }
                )
            }

            // 2. MIDDLE: Silent 2 Series + 2 Singles (zero headings)
            if (topTwoSeries.isNotEmpty() || topTwoSingles.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (topTwoSeries.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            topTwoSeries.forEach { series ->
                                HomeSeriesCard(
                                    series = series,
                                    onClick = { selectedSeries = series },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (topTwoSeries.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }

                    if (topTwoSingles.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            topTwoSingles.forEach { book ->
                                HomeSingleCard(
                                    book = book,
                                    onClick = { onPlayBook(book) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (topTwoSingles.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            // 3. BOTTOM: Animated Listening Stats
            AnimatedStatsRow(
                totalHours = totalHours,
                finishedCount = finishedCount,
                inProgressCount = inProgressCount,
                totalBooks = books.size
            )
        }
    }
}

@Composable
private fun HeroResumeCard(
    book: BookSummary,
    onPlay: () -> Unit,
    onCardClick: () -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    val specularRim = BorderStroke(
        width = 1.dp,
        brush = Brush.verticalGradient(
            0.00f to Color.White.copy(alpha = 0.95f),
            0.18f to Color.White.copy(alpha = 0.25f),
            0.80f to Color.White.copy(alpha = 0.04f),
            1.00f to Color.White.copy(alpha = 0.20f)
        )
    )
    val posMs = (book.resume_position_ms ?: 0L).coerceAtLeast(0L)
    val progress = if (book.duration_ms > 0L) (posMs.toFloat() / book.duration_ms.toFloat()).coerceIn(0f, 1f) else 0f
    val remainingMs = (book.duration_ms - posMs).coerceAtLeast(0L)
    val accent = ShroviaTheme.colors.accentPrimary

    Surface(
        onClick = onCardClick,
        shape = shape,
        color = Color.Transparent,
        border = specularRim,
        modifier = Modifier
            .fillMaxWidth()
            .shadow(12.dp, shape, ambientColor = Color.Black.copy(alpha = 0.45f))
            .clip(shape)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0.00f to Color.White.copy(alpha = 0.25f),
                        0.28f to Color(0xB3182234),
                        1.00f to Color(0xEB0B101A)
                    )
                )
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .alpha(0.50f)
                        .blur(34.dp)
                ) {
                    BookCover(
                        coverPath = book.cover_art_path,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            0.0f to Color(0xCC0B101A),
                            1.0f to Color(0x990B101A)
                        )
                    )
            )
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    BookCover(
                        coverPath = book.cover_art_path,
                        modifier = Modifier
                            .size(88.dp)
                            .shadow(8.dp, RoundedCornerShape(16.dp))
                            .clip(RoundedCornerShape(16.dp))
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (posMs > 0L) "CONTINUE" else "UP NEXT",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = accent
                        )
                        Text(
                            text = book.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = book.author ?: book.series ?: "Audiobook",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF94A3B8),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (posMs > 0L) "${(progress * 100).toInt()}% · ${formatHomeDuration(remainingMs)} left"
                            else formatHomeDuration(book.duration_ms),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFCBD5E1),
                            maxLines = 1
                        )
                    }
                    Surface(
                        onClick = onPlay,
                        shape = CircleShape,
                        color = accent,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "Resume",
                                tint = ShroviaTheme.colors.onAccentPrimary,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                }
                LinearProgressIndicator(
                    progress = progress,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(50)),
                    color = accent,
                    trackColor = Color.White.copy(alpha = 0.16f)
                )
            }
        }
    }
}

@Composable
private fun HomeSeriesCard(
    series: HomeSeriesGroup,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    HomeGlassGridCard(
        coverPath = series.activeBook.cover_art_path,
        badgeText = "${series.books.size} ${if (series.books.size == 1) "Book" else "Books"}",
        title = series.name,
        subtitle = "${(series.progress * 100).toInt()}% · ${series.activeBook.title}",
        progress = series.progress,
        onClick = onClick,
        modifier = modifier
    )
}

@Composable
private fun HomeSingleCard(
    book: BookSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isStream = book.book_id.startsWith("kestrel-")
    val posMs = (book.resume_position_ms ?: 0L).coerceAtLeast(0L)
    val progress = if (book.duration_ms > 0L) (posMs.toFloat() / book.duration_ms.toFloat()).coerceIn(0f, 1f) else 0f
    HomeGlassGridCard(
        coverPath = book.cover_art_path,
        badgeText = if (isStream) "Stream" else "Local",
        title = book.title,
        subtitle = if (posMs > 0L) "${(progress * 100).toInt()}% · ${formatHomeDuration(book.duration_ms)}"
        else formatHomeDuration(book.duration_ms),
        progress = progress,
        onClick = onClick,
        modifier = modifier
    )
}

@Composable
private fun HomeGlassGridCard(
    coverPath: String?,
    badgeText: String,
    title: String,
    subtitle: String,
    progress: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(22.dp)
    val specularRim = BorderStroke(
        width = 1.dp,
        brush = Brush.verticalGradient(
            0.00f to Color.White.copy(alpha = 0.95f),
            0.18f to Color.White.copy(alpha = 0.25f),
            0.80f to Color.White.copy(alpha = 0.02f),
            1.00f to Color.White.copy(alpha = 0.20f)
        )
    )
    val accent = ShroviaTheme.colors.accentPrimary

    Surface(
        onClick = onClick,
        shape = shape,
        color = Color.Transparent,
        border = specularRim,
        modifier = modifier
            .shadow(10.dp, shape, ambientColor = Color.Black.copy(alpha = 0.45f))
            .clip(shape)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0.00f to Color.White.copy(alpha = 0.25f),
                        0.28f to Color(0xB3182234),
                        1.00f to Color(0xE60B101A)
                    )
                )
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .alpha(0.42f)
                        .blur(34.dp)
                ) {
                    BookCover(coverPath = coverPath, modifier = Modifier.fillMaxSize())
                }
            }
            Column(modifier = Modifier.padding(10.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF0F172A))
                ) {
                    BookCover(coverPath = coverPath, modifier = Modifier.fillMaxSize())
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.Black.copy(alpha = 0.48f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = progress,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(50)),
                    color = accent,
                    trackColor = Color.White.copy(alpha = 0.14f)
                )
                Spacer(modifier = Modifier.height(7.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF94A3B8),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun AnimatedStatsRow(
    totalHours: Int,
    finishedCount: Int,
    inProgressCount: Int,
    totalBooks: Int
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    val animHours by animateIntAsState(
        targetValue = if (visible) totalHours else 0,
        animationSpec = tween(durationMillis = 750, easing = FastOutSlowInEasing),
        label = "animHours"
    )
    val animFinished by animateIntAsState(
        targetValue = if (visible) finishedCount else 0,
        animationSpec = tween(durationMillis = 750, easing = FastOutSlowInEasing),
        label = "animFinished"
    )
    val animActive by animateIntAsState(
        targetValue = if (visible) inProgressCount else 0,
        animationSpec = tween(durationMillis = 750, easing = FastOutSlowInEasing),
        label = "animActive"
    )
    val animFill by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing),
        label = "animFill"
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AnimatedStatTile(
            value = "${animHours}h",
            label = "Listened",
            fill = if (totalHours > 0) (animFill * 0.78f).coerceIn(0f, 1f) else 0f,
            modifier = Modifier.weight(1f)
        )
        AnimatedStatTile(
            value = "$animActive",
            label = "In Progress",
            fill = if (inProgressCount > 0 && totalBooks > 0) {
                (animFill * (inProgressCount.toFloat() / totalBooks).coerceAtLeast(0.18f)).coerceIn(0f, 1f)
            } else {
                0f
            },
            modifier = Modifier.weight(1f)
        )
        AnimatedStatTile(
            value = "$animFinished",
            label = "Finished",
            fill = if (finishedCount > 0 && totalBooks > 0) {
                (animFill * (finishedCount.toFloat() / totalBooks).coerceAtLeast(0.18f)).coerceIn(0f, 1f)
            } else {
                0f
            },
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun AnimatedStatTile(
    value: String,
    label: String,
    fill: Float,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = ShroviaTheme.colors.bgCard,
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.30f),
                    Color.White.copy(alpha = 0.05f)
                )
            )
        )
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = ShroviaTheme.colors.textPrimary,
                maxLines = 1
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = ShroviaTheme.colors.textMuted,
                maxLines = 1
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(50))
                    .background(ShroviaTheme.colors.borderColor)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fill)
                        .fillMaxHeight()
                        .background(ShroviaTheme.colors.accentPrimary)
                )
            }
        }
    }
}

private fun formatHomeDuration(ms: Long): String {
    val totalMinutes = (ms / 60_000L).coerceAtLeast(0L)
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return if (hours > 0L) "${hours}h ${minutes}m" else "${minutes}m"
}
