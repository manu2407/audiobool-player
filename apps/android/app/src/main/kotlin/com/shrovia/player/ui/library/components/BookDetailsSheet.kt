package com.shrovia.player.ui.library.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shrovia.player.download.DownloadState
import com.shrovia.player.model.BookSummary
import com.shrovia.player.ui.library.formatDuration
import com.shrovia.player.ui.library.formatFileSize
import com.shrovia.player.ui.library.isFinished
import com.shrovia.player.ui.theme.ShroviaTheme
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
    onDismiss: () -> Unit,
    downloadState: DownloadState = DownloadState.Idle,
    isDownloaded: Boolean = false,
    onDownloadClick: (() -> Unit)? = null,
    onCancelDownloadClick: (() -> Unit)? = null,
    onRemoveDownloadClick: (() -> Unit)? = null,
    onToggleFinishedClick: (() -> Unit)? = null,
    loadBookDetails: (suspend (String) -> BookSummary?)? = null
) {
    var fullBook by remember(book.book_id) { mutableStateOf(book) }
    LaunchedEffect(book.book_id) {
        if (loadBookDetails != null && fullBook.description == null && fullBook.publisher == null) {
            loadBookDetails(book.book_id)?.let { fullBook = it }
        }
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ShroviaTheme.colors.bgElevated
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ShroviaTheme.spacing.large)
                .padding(bottom = ShroviaTheme.spacing.xlarge)
                .navigationBarsPadding()
        ) {
            Text(
                text = fullBook.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = ShroviaTheme.colors.textPrimary
            )
            fullBook.author?.takeIf { it.isNotBlank() }?.let {
                Text(
                    text = "by $it",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ShroviaTheme.colors.textSecondary
                )
            }
            Spacer(modifier = Modifier.height(ShroviaTheme.spacing.medium))

            DetailsRow(label = "Narrator", value = fullBook.narrator?.takeIf { it.isNotBlank() })
            DetailsRow(label = "Series", value = fullBook.series?.takeIf { it.isNotBlank() })
            DetailsRow(label = "Publisher", value = fullBook.publisher?.takeIf { it.isNotBlank() })
            DetailsRow(label = "Genre", value = fullBook.genre?.takeIf { it.isNotBlank() })
            DetailsRow(label = "Year", value = fullBook.year?.takeIf { it.isNotBlank() })
            DetailsRow(label = "Description", value = fullBook.description?.takeIf { it.isNotBlank() })
            DetailsRow(label = "Duration", value = formatDuration(fullBook.duration_ms))
            val finishedNow = isFinished(fullBook)
            val statusLabel = when {
                finishedNow -> "Finished ✓"
                (fullBook.resume_position_ms ?: 0L) > 0L -> "In Progress"
                else -> "Unplayed"
            }
            DetailsRow(label = "Status", value = statusLabel)
            DetailsRow(
                label = "Audio",
                value = formatAudioSpecs(fullBook.format, fullBook.bitrate_kbps, fullBook.sample_rate_hz)
            )
            DetailsRow(label = "File size", value = formatFileSize(fullBook.file_size))
            DetailsRow(label = "Added", value = formatAddedDate(fullBook.added_at))
            DetailsRow(label = "File", value = fullBook.file_path.takeIf { it.isNotBlank() })

            if (fullBook.book_id.startsWith("kestrel-") && (onDownloadClick != null || onRemoveDownloadClick != null)) {
                Spacer(modifier = Modifier.height(16.dp))
                when (downloadState) {
                    is DownloadState.InProgress -> {
                        val pct = (downloadState.progress * 100).toInt()
                        Text(
                            text = "Downloading track ${downloadState.currentTrack} of ${downloadState.totalTracks} ($pct%)",
                            style = MaterialTheme.typography.bodySmall,
                            color = ShroviaTheme.colors.textSecondary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = downloadState.progress,
                            modifier = Modifier.fillMaxWidth(),
                            color = ShroviaTheme.colors.accentPrimary
                        )
                        if (onCancelDownloadClick != null) {
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = onCancelDownloadClick,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Cancel Download")
                            }
                        }
                    }
                    else -> {
                        if (isDownloaded || downloadState is DownloadState.Completed) {
                            Text(
                                text = "Available offline",
                                style = MaterialTheme.typography.labelMedium,
                                color = ShroviaTheme.colors.accentPrimary
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            if (onRemoveDownloadClick != null) {
                                OutlinedButton(
                                    onClick = onRemoveDownloadClick,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error
                                    )
                                ) {
                                    Text("Remove Download")
                                }
                            }
                        } else if (onDownloadClick != null) {
                            if (downloadState is DownloadState.Failed) {
                                Text(
                                    text = downloadState.reason,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                            }
                            Button(
                                onClick = onDownloadClick,
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ShroviaTheme.colors.accentPrimary,
                                    contentColor = ShroviaTheme.colors.onAccentPrimary
                                )
                            ) {
                                Text("Download for Offline")
                            }
                        }
                    }
                }
            }
            if (onToggleFinishedClick != null) {
                Spacer(modifier = Modifier.height(10.dp))
                val finishedNow = isFinished(fullBook)
                OutlinedButton(
                    onClick = {
                        onToggleFinishedClick()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (finishedNow) "Mark as Unfinished" else "Mark as Finished ✓")
                }
            }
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
            color = ShroviaTheme.colors.textMuted,
            modifier = Modifier.weight(0.32f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = ShroviaTheme.colors.textPrimary,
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
