package com.book.player.ui.library.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.book.player.model.BookSummary
import com.book.player.ui.library.formatDuration
import com.book.player.ui.library.formatFileSize
import com.book.player.ui.theme.BookPlayerTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Per-book "Details" bottom sheet opened from the Grid/List overflow menus.
 * Every row is optional except the title: null/blank fields are hidden, never
 * shown as "null" or empty space.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookDetailsSheet(
    book: BookSummary,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = BookPlayerTheme.colors.bgElevated
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = BookPlayerTheme.spacing.large)
                .padding(bottom = BookPlayerTheme.spacing.xlarge)
                .navigationBarsPadding()
        ) {
            Text(
                text = book.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = BookPlayerTheme.colors.textPrimary
            )
            book.author?.takeIf { it.isNotBlank() }?.let {
                Text(
                    text = "by $it",
                    style = MaterialTheme.typography.bodyMedium,
                    color = BookPlayerTheme.colors.textSecondary
                )
            }
            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.medium))

            DetailsRow(label = "Narrator", value = book.narrator?.takeIf { it.isNotBlank() })
            DetailsRow(label = "Series", value = book.series?.takeIf { it.isNotBlank() })
            DetailsRow(label = "Publisher", value = book.publisher?.takeIf { it.isNotBlank() })
            DetailsRow(label = "Genre", value = book.genre?.takeIf { it.isNotBlank() })
            DetailsRow(label = "Year", value = book.year?.takeIf { it.isNotBlank() })
            DetailsRow(label = "Description", value = book.description?.takeIf { it.isNotBlank() })
            DetailsRow(label = "Duration", value = formatDuration(book.duration_ms))
            DetailsRow(
                label = "Audio",
                value = formatAudioSpecs(book.format, book.bitrate_kbps, book.sample_rate_hz)
            )
            DetailsRow(label = "File size", value = formatFileSize(book.file_size))
            DetailsRow(label = "Added", value = formatAddedDate(book.added_at))
            DetailsRow(label = "File", value = book.file_path.takeIf { it.isNotBlank() })
        }
    }
}

@Composable
private fun DetailsRow(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Row(modifier = Modifier
        .fillMaxWidth()
        .padding(vertical = 5.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = BookPlayerTheme.colors.textMuted,
            modifier = Modifier.weight(0.32f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = BookPlayerTheme.colors.textPrimary,
            modifier = Modifier.weight(0.68f)
        )
    }
}

/**
 * "M4B • 128 kbps • 44.1 kHz" from whatever parts are known. Format is always
 * present; bitrate/sample-rate append only when known.
 */
internal fun formatAudioSpecs(format: String, bitrateKbps: Long?, sampleRateHz: Long?): String {
    val parts = mutableListOf(format.uppercase(Locale.US))
    if (bitrateKbps != null && bitrateKbps > 0) parts += "$bitrateKbps kbps"
    if (sampleRateHz != null && sampleRateHz > 0) {
        val khz = sampleRateHz / 1000.0
        val rendered = if (khz == kotlin.math.floor(khz)) "${khz.toLong()}" else String.format(Locale.US, "%.1f", khz)
        parts += "$rendered kHz"
    }
    return parts.joinToString(" • ")
}

/** "12 Sep 2026" style date for the Added row. */
internal fun formatAddedDate(addedAtMs: Long): String =
    SimpleDateFormat("d MMM yyyy", Locale.US).format(Date(addedAtMs))
