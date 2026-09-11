package com.book.player.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.book.player.BookPlayerApp
import com.book.player.playback.MediaButtonAction
import com.book.player.playback.MediaButtonSettings
import com.book.player.playback.MediaButtonSlot
import com.book.player.ui.components.BookPlayerBackground
import com.book.player.ui.components.GlassCard
import com.book.player.ui.theme.BookPlayerTheme
import kotlinx.coroutines.launch

/**
 * Standalone remapping screen (not yet wired into navigation): tap a slot row to
 * cycle its [MediaButtonAction]; each change updates the live cache immediately
 * and persists through the repository.
 */
@Composable
fun MediaButtonRemapScreen(onBackClick: () -> Unit) {
    val repository = (LocalContext.current.applicationContext as BookPlayerApp).repository
    val scope = rememberCoroutineScope()

    var single by remember { mutableStateOf(MediaButtonSettings.single) }
    var double by remember { mutableStateOf(MediaButtonSettings.double) }
    var triple by remember { mutableStateOf(MediaButtonSettings.triple) }

    fun cycle(current: MediaButtonAction): MediaButtonAction {
        val values = MediaButtonAction.entries
        return values[(current.ordinal + 1) % values.size]
    }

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
                        text = "Headphone Controls",
                        style = MaterialTheme.typography.titleLarge,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                }
            }

            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = BookPlayerTheme.spacing.large),
                    verticalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.small)
                ) {
                    Text(
                        text = "Click Mappings",
                        style = MaterialTheme.typography.titleSmall,
                        color = BookPlayerTheme.colors.textMuted,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Tap a row to change what that click pattern does.",
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPlayerTheme.colors.textMuted
                    )
                }
            }

            item {
                GlassCard(modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(BookPlayerTheme.spacing.large),
                        verticalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.large)
                    ) {
                        RemapRow(
                            slot = MediaButtonSlot.SINGLE,
                            current = single,
                            onClick = {
                                val next = cycle(single)
                                single = next
                                scope.launch { MediaButtonSettings.set(repository, MediaButtonSlot.SINGLE, next) }
                            }
                        )
                        RemapRow(
                            slot = MediaButtonSlot.DOUBLE,
                            current = double,
                            onClick = {
                                val next = cycle(double)
                                double = next
                                scope.launch { MediaButtonSettings.set(repository, MediaButtonSlot.DOUBLE, next) }
                            }
                        )
                        RemapRow(
                            slot = MediaButtonSlot.TRIPLE,
                            current = triple,
                            onClick = {
                                val next = cycle(triple)
                                triple = next
                                scope.launch { MediaButtonSettings.set(repository, MediaButtonSlot.TRIPLE, next) }
                            }
                        )
                    }
                }
            }

            item {
                Text(
                    text = "Chapter jumps fall back to time skips until a book's chapters are loaded. " +
                        "A single click may wait briefly (~0.3s) so multi-click patterns can be detected.",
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
private fun RemapRow(
    slot: MediaButtonSlot,
    current: MediaButtonAction,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = slot.label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
            color = BookPlayerTheme.colors.textPrimary
        )
        Text(
            text = current.displayName,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = BookPlayerTheme.colors.accentPrimary
        )
        Icon(
            imageVector = Icons.Default.ChevronRight,
            contentDescription = null,
            tint = BookPlayerTheme.colors.textMuted
        )
    }
}
