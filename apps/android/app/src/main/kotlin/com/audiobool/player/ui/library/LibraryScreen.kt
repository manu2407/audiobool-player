package com.audiobool.player.ui.library

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.audiobool.player.ui.components.AudioboolBackground
import com.audiobool.player.ui.library.components.BookCard
import com.audiobool.player.ui.library.components.CategoryFilters
import com.audiobool.player.ui.library.components.LibraryTopBar
import com.audiobool.player.ui.theme.AudioboolTheme

@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onBookClick: (String) -> Unit,
    onPlayClick: (String) -> Unit,
    onFolderClick: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()

    AudioboolBackground {
        Column(modifier = Modifier.fillMaxSize()) {
            LibraryTopBar(
                searchQuery = uiState.searchQuery,
                onSearchQueryChanged = viewModel::onSearchQueryChanged,
                currentSort = uiState.sortOption,
                onSortOptionChanged = viewModel::onSortOptionChanged,
                currentViewMode = uiState.viewMode,
                onViewModeChanged = viewModel::onViewModeChanged,
                onFolderClick = onFolderClick
            )
            
            CategoryFilters(
                currentCategory = uiState.category,
                onCategoryChanged = viewModel::onCategoryChanged
            )
            
            if (uiState.scanStatus.isScanning) {
                ScanProgressBanner(uiState.scanStatus)
            }
            
            Box(modifier = Modifier.weight(1f)) {
                if (uiState.books.isEmpty() && !uiState.isLoading) {
                    EmptyLibraryView(onFolderClick)
                } else {
                    BookList(
                        books = uiState.filteredBooks,
                        viewMode = uiState.viewMode,
                        onBookClick = onBookClick,
                        onPlayClick = onPlayClick
                    )
                }
            }
        }
    }
}

@Composable
private fun BookList(
    books: List<com.audiobool.player.model.BookSummary>,
    viewMode: LibraryViewMode,
    onBookClick: (String) -> Unit,
    onPlayClick: (String) -> Unit
) {
    when (viewMode) {
        LibraryViewMode.Grid -> {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 140.dp),
                contentPadding = PaddingValues(AudioboolTheme.spacing.large),
                horizontalArrangement = Arrangement.spacedBy(AudioboolTheme.spacing.medium),
                verticalArrangement = Arrangement.spacedBy(AudioboolTheme.spacing.medium)
            ) {
                items(books) { book ->
                    BookCard(
                        book = book,
                        viewMode = viewMode,
                        onClick = { onBookClick(book.book_id) },
                        onPlayClick = { onPlayClick(book.book_id) }
                    )
                }
            }
        }
        else -> {
            LazyColumn(
                contentPadding = PaddingValues(AudioboolTheme.spacing.large),
                verticalArrangement = Arrangement.spacedBy(AudioboolTheme.spacing.medium)
            ) {
                items(books) { book ->
                    BookCard(
                        book = book,
                        viewMode = viewMode,
                        onClick = { onBookClick(book.book_id) },
                        onPlayClick = { onPlayClick(book.book_id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ScanProgressBanner(status: com.audiobool.player.repository.ScanStatus) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AudioboolTheme.spacing.large),
        color = AudioboolTheme.colors.accentPrimary.copy(alpha = 0.1f),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(AudioboolTheme.shapes.medium)
    ) {
        Column(modifier = Modifier.padding(AudioboolTheme.spacing.medium)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = AudioboolTheme.colors.accentPrimary
                )
                Spacer(modifier = Modifier.width(AudioboolTheme.spacing.small))
                Text(
                    text = "Scanning library...",
                    style = MaterialTheme.typography.labelMedium,
                    color = AudioboolTheme.colors.textPrimary
                )
            }
            if (status.currentPath != null) {
                Text(
                    text = status.currentPath ?: "",
                    style = MaterialTheme.typography.labelSmall,
                    color = AudioboolTheme.colors.textMuted,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun EmptyLibraryView(onFolderClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(AudioboolTheme.spacing.xxlarge),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.LibraryMusic,
            contentDescription = null,
            modifier = Modifier.size(80.dp),
            tint = AudioboolTheme.colors.bgElevated
        )
        Spacer(modifier = Modifier.height(AudioboolTheme.spacing.large))
        Text(
            text = "Your library is empty",
            style = MaterialTheme.typography.headlineSmall,
            color = AudioboolTheme.colors.textPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(AudioboolTheme.spacing.small))
        Text(
            text = "Connect a folder containing your audiobooks to start listening.",
            style = MaterialTheme.typography.bodyMedium,
            color = AudioboolTheme.colors.textSecondary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(AudioboolTheme.spacing.xlarge))
        Button(
            onClick = onFolderClick,
            colors = ButtonDefaults.buttonColors(containerColor = AudioboolTheme.colors.accentPrimary),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(AudioboolTheme.shapes.button)
        ) {
            Text("Choose Audiobook Folder")
        }
    }
}
