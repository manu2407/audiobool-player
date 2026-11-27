package com.shrovia.player.ui.history

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shrovia.player.model.BookSummary
import com.shrovia.player.ui.components.ShroviaBackground
import com.shrovia.player.ui.components.SegmentItem
import com.shrovia.player.ui.components.TactileSegmentedPillRow
import com.shrovia.player.ui.library.components.BookCover
import com.shrovia.player.ui.theme.ShroviaTheme
import java.util.concurrent.TimeUnit

private enum class HistoryFilter(val label: String) {
    All("All"),
    Today("Today"),
    Yesterday("Yesterday"),
    SevenDays("7 Days"),
    ThirtyDays("30 Days")
}

@Composable
fun HistoryScreen(
    viewModel: HistoryViewModel,
    onBookClick: (BookSummary) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf(HistoryFilter.All) }

    ShroviaBackground {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ShroviaTheme.spacing.large)
                    .padding(top = ShroviaTheme.spacing.xlarge, bottom = ShroviaTheme.spacing.medium),
                verticalAlignment = Alignment.Top
            ) {
                Column {
                    Text(
                        text = "History",
                        style = ShroviaTheme.typography.serifHeader,
                        color = ShroviaTheme.colors.textPrimary
                    )
                    Text(
                        text = "Your listening journey",
                        style = MaterialTheme.typography.bodyLarge,
                        color = ShroviaTheme.colors.textMuted
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                Surface(
                    shape = CircleShape,
                    color = ShroviaTheme.colors.bgCard,
                    border = BorderStroke(1.dp, ShroviaTheme.colors.borderColor)
                ) {
                    Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = null,
                            tint = ShroviaTheme.colors.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Filter chips: tactile segmented row with continuous sliding pill
            val items = remember {
                HistoryFilter.values().map { f ->
                    SegmentItem(f, f.label)
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ShroviaTheme.spacing.large),
                contentAlignment = Alignment.CenterStart
            ) {
                TactileSegmentedPillRow(
                    items = items,
                    selectedItem = filter,
                    onItemSelected = { filter = it },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(ShroviaTheme.spacing.medium))

            // Top 3-tile Liquid Glass listening summary bar
            if (uiState.recentBooks.isNotEmpty()) {
                val totalPlayedMs = uiState.recentBooks.sumOf { (it.resume_position_ms ?: 0L).coerceAtLeast(0L) }
                val finishedCount = uiState.recentBooks.count {
                    it.duration_ms > 0L && (it.resume_position_ms ?: 0L) >= (it.duration_ms * 0.95).toLong()
                }
                val activeCount = uiState.recentBooks.size
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ShroviaTheme.spacing.large)
                        .padding(bottom = ShroviaTheme.spacing.medium),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HistoryStatTile(
                        value = formatDuration(totalPlayedMs),
                        label = "Listened",
                        modifier = Modifier.weight(1f)
                    )
                    HistoryStatTile(
                        value = "$finishedCount",
                        label = "Finished",
                        modifier = Modifier.weight(1f)
                    )
                    HistoryStatTile(
                        value = "$activeCount",
                        label = "Books",
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Timeline content
            val filtered = uiState.recentBooks.filter { book ->
                val lastPlayed = book.last_played_at ?: return@filter false
                val ageDays = TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis() - lastPlayed)
                when (filter) {
                    HistoryFilter.All -> true
                    HistoryFilter.Today -> ageDays == 0L
                    HistoryFilter.Yesterday -> ageDays == 1L
                    HistoryFilter.SevenDays -> ageDays in 0..7
                    HistoryFilter.ThirtyDays -> ageDays in 0..30
                }
            }

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = null,
                            tint = ShroviaTheme.colors.textMuted.copy(alpha = 0.6f),
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Start a book in Library",
                            style = MaterialTheme.typography.titleSmall,
                            color = ShroviaTheme.colors.textSecondary
                        )
                        Text(
                            text = "Your listening journal will appear here",
                            style = MaterialTheme.typography.bodySmall,
                            color = ShroviaTheme.colors.textMuted
                        )
                    }
                }
            } else {
                HistoryTimeline(
                    books = filtered,
                    onBookClick = onBookClick
                )
            }
        }
    }
}

@Composable
private fun HistoryTimeline(
    books: List<BookSummary>,
    onBookClick: (BookSummary) -> Unit
) {
    val now = System.currentTimeMillis()
    val today = books.filter { TimeUnit.MILLISECONDS.toDays(now - (it.last_played_at ?: 0)) == 0L }
    val yesterday = books.filter { TimeUnit.MILLISECONDS.toDays(now - (it.last_played_at ?: 0)) == 1L }
    val earlier = books.filter { TimeUnit.MILLISECONDS.toDays(now - (it.last_played_at ?: 0)) > 1L }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = ShroviaTheme.spacing.large, end = ShroviaTheme.spacing.large, bottom = ShroviaTheme.glass.playerBar)
    ) {
        item {
            TimelineSection(
                title = "Today",
                books = today,
                first = true,
                onBookClick = onBookClick
            )
        }
        item {
            TimelineSection(
                title = "Yesterday",
                books = yesterday,
                onBookClick = onBookClick
            )
        }
        item {
            TimelineSection(
                title = "Earlier",
                books = earlier,
                onBookClick = onBookClick
            )
        }
    }
}

@Composable
private fun TimelineSection(
    title: String,
    books: List<BookSummary>,
    first: Boolean = false,
    onBookClick: (BookSummary) -> Unit
) {
    if (books.isEmpty()) return

    Column(modifier = Modifier.fillMaxWidth()) {
        // Timeline line + dot header
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
        ) {
            Box(
                modifier = Modifier
                    .offset(x = 9.dp)
                    .width(2.dp)
                    .fillMaxHeight()
                    .align(Alignment.CenterStart)
                    .background(ShroviaTheme.colors.borderColor)
            )
            Box(
                modifier = Modifier
                    .offset(x = 4.dp)
                    .size(12.dp)
                    .align(Alignment.CenterStart)
                    .background(
                        color = if (first) ShroviaTheme.colors.accentSecondary else ShroviaTheme.colors.bgBase,
                        shape = CircleShape
                    )
                    .border(
                        width = 2.dp,
                        color = if (first) ShroviaTheme.colors.accentSecondary else ShroviaTheme.colors.borderColor,
                        shape = CircleShape
                    )
            )
        }

        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = ShroviaTheme.colors.textMuted,
            modifier = Modifier.padding(start = 28.dp, bottom = 12.dp)
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 28.dp),
            verticalArrangement = Arrangement.spacedBy(ShroviaTheme.spacing.large)
        ) {
            books.forEach { book ->
                HistoryTimelineItem(book, onClick = { onBookClick(book) })
            }
        }

        Spacer(modifier = Modifier.height(28.dp))
    }
}

@Composable
private fun HistoryTimelineItem(
    book: BookSummary,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Dot on the line
        Box(
            modifier = Modifier
                .padding(end = 14.dp)
                .size(8.dp)
                .background(
                    color = ShroviaTheme.colors.accentSecondary,
                    shape = CircleShape
                )
                .shadow(
                    elevation = 4.dp,
                    shape = CircleShape,
                    ambientColor = ShroviaTheme.colors.accentSecondary.copy(alpha = 0.6f),
                    spotColor = ShroviaTheme.colors.accentSecondary.copy(alpha = 0.6f)
                )
        )

        BookCover(
            coverPath = book.cover_art_path,
            modifier = Modifier
                .size(68.dp)
                .clip(RoundedCornerShape(ShroviaTheme.shapes.small))
        )

        Spacer(modifier = Modifier.width(ShroviaTheme.spacing.medium))

        val posMs = (book.resume_position_ms ?: 0L).coerceAtLeast(0L)
        val progress = if (book.duration_ms > 0L) (posMs.toFloat() / book.duration_ms.toFloat()).coerceIn(0f, 1f) else 0f
        val pct = (progress * 100).toInt()

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = book.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = ShroviaTheme.colors.textPrimary
            )
            Text(
                text = "$pct% · ${book.author ?: "Unknown"}",
                style = MaterialTheme.typography.bodySmall,
                color = ShroviaTheme.colors.accentPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = progress,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(50)),
                color = ShroviaTheme.colors.accentSecondary,
                trackColor = ShroviaTheme.colors.borderColor
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = timeAgo(book.last_played_at) + " · " + formatDuration(book.duration_ms),
                style = MaterialTheme.typography.labelSmall,
                color = ShroviaTheme.colors.textMuted,
                maxLines = 1
            )
        }

        Spacer(modifier = Modifier.width(ShroviaTheme.spacing.small))

        Surface(
            onClick = onClick,
            modifier = Modifier.size(38.dp),
            shape = CircleShape,
            color = ShroviaTheme.colors.bgCard,
            border = BorderStroke(1.dp, ShroviaTheme.colors.accentSecondary.copy(alpha = 0.6f))
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Play",
                    tint = ShroviaTheme.colors.textPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun HistoryStatTile(
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = ShroviaTheme.colors.bgCard,
        border = BorderStroke(
            width = 1.dp,
            brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.25f),
                    Color.White.copy(alpha = 0.04f)
                )
            )
        )
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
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
        }
    }
}

private fun timeAgo(ts: Long?): String {
    if (ts == null) return "Never"
    val minutes = TimeUnit.MILLISECONDS.toMinutes(System.currentTimeMillis() - ts)
    return when {
        minutes < 1 -> "Just now"
        minutes < 60 -> "${minutes}m ago"
        minutes < 60 * 24 -> "${minutes / 60}h ago"
        else -> "${minutes / (60 * 24)}d ago"
    }
}

private fun formatDuration(ms: Long): String {
    val totalSeconds = ms / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
}