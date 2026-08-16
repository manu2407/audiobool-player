package com.audiobool.player.ui.library

import com.audiobool.player.model.BookSummary
import com.audiobool.player.repository.ScanStatus

enum class LibraryViewMode {
    Grid,
    List,
    Compact
}

enum class SortOption {
    RecentlyAdded,
    Title,
    Author,
    Duration
}

enum class LibraryCategory {
    All,
    InProgress,
    Finished,
    Favorites
}

data class LibraryUiState(
    val books: List<BookSummary> = emptyList(),
    val filteredBooks: List<BookSummary> = emptyList(),
    val searchQuery: String = "",
    val sortOption: SortOption = SortOption.RecentlyAdded,
    val viewMode: LibraryViewMode = LibraryViewMode.List,
    val category: LibraryCategory = LibraryCategory.All,
    val scanStatus: ScanStatus = ScanStatus(),
    val isLoading: Boolean = false
)
