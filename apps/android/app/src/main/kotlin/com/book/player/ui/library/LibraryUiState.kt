package com.book.player.ui.library

import com.book.player.model.BookSummary
import com.book.player.repository.ScanStatus

enum class LibraryViewMode {
    Grid,
    List,
    Compact
}

enum class SortOption {
    SeriesOrder,
    RecentlyAdded,
    Title,
    Author,
    Duration,
    Size
}

enum class LibraryCategory {
    All,
    Local,
    Streaming,
    Favorites,
    InProgress,
    Finished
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
