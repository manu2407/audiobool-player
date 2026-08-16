package com.audiobool.player.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.audiobool.player.model.BookSummary
import com.audiobool.player.ui.components.AudioboolBackground
import com.audiobool.player.ui.library.components.BookCover
import com.audiobool.player.ui.theme.AudioboolTheme

@Composable
fun HistoryScreen(
    viewModel: HistoryViewModel,
    onBookClick: (BookSummary) -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()

    AudioboolBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(AudioboolTheme.spacing.large)
        ) {
            Text(
                text = "History",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = AudioboolTheme.colors.textPrimary
            )
            
            Spacer(modifier = Modifier.height(AudioboolTheme.spacing.large))

            // Stats Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AudioboolTheme.spacing.medium)
            ) {
                StatCard("Total", uiState.totalBooks.toString(), Modifier.weight(1f))
                StatCard("In Progress", uiState.inProgressCount.toString(), Modifier.weight(1f))
                StatCard("Finished", uiState.finishedCount.toString(), Modifier.weight(1f))
            }

            Spacer(modifier = Modifier.height(AudioboolTheme.spacing.xlarge))

            Text(
                text = "Recently Played",
                style = MaterialTheme.typography.titleMedium,
                color = AudioboolTheme.colors.textSecondary
            )

            Spacer(modifier = Modifier.height(AudioboolTheme.spacing.medium))

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(AudioboolTheme.spacing.medium),
                modifier = Modifier.fillMaxSize()
            ) {
                if (uiState.recentBooks.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("No history yet", color = AudioboolTheme.colors.textMuted)
                        }
                    }
                } else {
                    items(uiState.recentBooks) { book ->
                        HistoryBookItem(book, onClick = { onBookClick(book) })
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = AudioboolTheme.colors.bgSurface,
        shape = RoundedCornerShape(AudioboolTheme.shapes.medium)
    ) {
        Column(
            modifier = Modifier.padding(AudioboolTheme.spacing.medium),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = value, style = MaterialTheme.typography.titleLarge, color = AudioboolTheme.colors.accentPrimary, fontWeight = FontWeight.Bold)
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = AudioboolTheme.colors.textMuted)
        }
    }
}

@Composable
private fun HistoryBookItem(book: BookSummary, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        color = AudioboolTheme.colors.bgCard,
        shape = RoundedCornerShape(AudioboolTheme.shapes.card)
    ) {
        Row(
            modifier = Modifier.padding(AudioboolTheme.spacing.small),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BookCover(
                coverPath = book.cover_art_path,
                modifier = Modifier
                    .size(60.dp)
                    .clip(RoundedCornerShape(AudioboolTheme.shapes.small))
            )
            
            Spacer(modifier = Modifier.width(AudioboolTheme.spacing.medium))
            
            Column(modifier = Modifier.weight(1f)) {
                Text(text = book.title, style = MaterialTheme.typography.bodyLarge, color = AudioboolTheme.colors.textPrimary, maxLines = 1)
                Text(text = book.author ?: "Unknown", style = MaterialTheme.typography.bodySmall, color = AudioboolTheme.colors.textSecondary)
            }
        }
    }
}
