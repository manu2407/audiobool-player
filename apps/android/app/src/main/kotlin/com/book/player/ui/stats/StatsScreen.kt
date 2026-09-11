package com.book.player.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.book.player.model.BookSummary
import com.book.player.ui.components.BookPlayerBackground
import com.book.player.ui.components.GlassCard
import com.book.player.ui.library.isFinished
import com.book.player.ui.theme.BookPlayerTheme

data class ListeningStats(
    val totalBooks: Int,
    val finishedBooks: Int,
    /** Sum of saved resume positions across books (see approximations below). */
    val positionsSumMs: Long,
    val totalSizeBytes: Long
)

/**
 * Computes listening statistics from the EXISTING books table only — no DB
 * migrations, no new tables.
 *
 * Approximations (deliberate, kept cheap):
 * - **Finished** reuses [isFinished]: saved position within the last 2 s of
 *   duration ([com.book.player.ui.library.FINISHED_TAIL_MS], mirroring
 *   PlayerController's `COMPLETION_WINDOW_MS`). A book finished then partially
 *   re-listened still counts until its position drops out of the tail window.
 * - **Hours banked** is the sum of saved resume positions, NOT wall-clock
 *   listening time. Skipped chapters under-count, rewinds/re-listens
 *   over-count, and never-played books contribute zero. Good enough for a
 *   motivational total without a playback-events table.
 * - **Total size** sums `BookSummary.file_size` from the last scan; stale if
 *   files changed on disk outside a rescan.
 * - Books deleted from storage vanish from these totals (no history table).
 */
fun computeListeningStats(books: List<BookSummary>): ListeningStats {
    var finished = 0
    var positionsSum = 0L
    var sizeSum = 0L
    for (book in books) {
        sizeSum += book.file_size.coerceAtLeast(0L)
        val position = book.resume_position_ms
        if (position != null && position > 0L) positionsSum += position
        if (isFinished(book)) finished++
    }
    return ListeningStats(
        totalBooks = books.size,
        finishedBooks = finished,
        positionsSumMs = positionsSum,
        totalSizeBytes = sizeSum
    )
}

@Composable
fun StatsScreen(
    books: List<BookSummary>,
    onBackClick: () -> Unit
) {
    val stats = remember(books) { computeListeningStats(books) }

    BookPlayerBackground {
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.medium)
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = BookPlayerTheme.spacing.large, vertical = BookPlayerTheme.spacing.large),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.Default.ArrowBack,
                            contentDescription = "Back",
                            tint = BookPlayerTheme.colors.textPrimary
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Statistics",
                        style = MaterialTheme.typography.titleLarge,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                }
            }

            item {
                Text(
                    text = "Your listening so far",
                    modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large),
                    style = MaterialTheme.typography.titleSmall,
                    color = BookPlayerTheme.colors.textMuted,
                    fontWeight = FontWeight.Bold
                )
            }

            item {
                GlassCard(modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)) {
                    Column(modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)) {
                        StatRow(
                            title = "Hours banked",
                            value = formatHoursBanked(stats.positionsSumMs),
                            icon = Icons.Default.Schedule
                        )
                        Divider(color = BookPlayerTheme.colors.borderColor)
                        StatRow(
                            title = "Books finished",
                            value = stats.finishedBooks.toString(),
                            icon = Icons.Default.CheckCircle
                        )
                        Divider(color = BookPlayerTheme.colors.borderColor)
                        StatRow(
                            title = "Total books",
                            value = stats.totalBooks.toString(),
                            icon = Icons.Default.AutoStories
                        )
                        Divider(color = BookPlayerTheme.colors.borderColor)
                        StatRow(
                            title = "Library size",
                            value = formatBytes(stats.totalSizeBytes),
                            icon = Icons.Default.FolderOpen
                        )
                    }
                }
            }

            item {
                Text(
                    text = "Finished means your saved position is within the last 2 seconds. " +
                        "Hours banked adds up saved positions — skips under-count, re-listens over-count.",
                    modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large),
                    style = MaterialTheme.typography.bodySmall,
                    color = BookPlayerTheme.colors.textMuted
                )
            }

            item {
                Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.large))
            }
        }
    }
}

@Composable
private fun StatRow(
    title: String,
    value: String,
    icon: ImageVector
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = BookPlayerTheme.colors.accentPrimary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = BookPlayerTheme.colors.textPrimary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = BookPlayerTheme.colors.accentPrimary
        )
    }
}

private fun formatHoursBanked(positionMsSum: Long): String {
    val minutes = (positionMsSum.coerceAtLeast(0L) / 60_000L)
    if (minutes < 60L) return "$minutes min"
    val hours = minutes / 60L
    val remMin = minutes % 60L
    return if (remMin == 0L) "$hours h" else "$hours h $remMin min"
}

/** Same MB/GB semantics as the library's formatFileSize (1024-based, rounded). */
private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val gb = 1024L * 1024L * 1024L
    val mb = 1024L * 1024L
    return if (bytes >= gb) {
        String.format(java.util.Locale.US, "%.1f GB", bytes.toDouble() / gb)
    } else {
        val rounded = kotlin.math.round(bytes.toDouble() / mb).toLong().coerceAtLeast(1L)
        "$rounded MB"
    }
}
