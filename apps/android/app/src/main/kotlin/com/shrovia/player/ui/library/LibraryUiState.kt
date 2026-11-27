package com.shrovia.player.ui.library

import com.shrovia.player.model.BookSummary
import com.shrovia.player.repository.ScanStatus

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
