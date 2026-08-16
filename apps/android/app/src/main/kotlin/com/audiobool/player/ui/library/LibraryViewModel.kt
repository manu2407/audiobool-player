package com.audiobool.player.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.audiobool.player.model.BookSummary
import com.audiobool.player.repository.LibraryRepository
import com.audiobool.player.repository.PlaybackStore
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class LibraryViewModel(
    private val repository: LibraryRepository,
    private val playbackStore: PlaybackStore
) : ViewModel() {

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                repository.books,
                repository.scanStatus,
                _uiState.map { it.searchQuery }.distinctUntilChanged(),
                _uiState.map { it.sortOption }.distinctUntilChanged(),
                _uiState.map { it.category }.distinctUntilChanged()
            ) { books, scanStatus, query, sort, category ->
                val filtered = filterAndSortBooks(books, query, sort, category)
                _uiState.value.copy(
                    books = books,
                    filteredBooks = filtered,
                    scanStatus = scanStatus
                )
            }.collect { newState ->
                _uiState.update { newState }
            }
        }
        
        // Restore view mode from settings
        viewModelScope.launch {
            val savedMode = playbackStore.getSetting("library_view_mode")
            if (savedMode != null) {
                try {
                    _uiState.update { it.copy(viewMode = LibraryViewMode.valueOf(savedMode)) }
                } catch (e: Exception) { }
            }
        }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun onSortOptionChanged(sort: SortOption) {
        _uiState.update { it.copy(sortOption = sort) }
    }

    fun onCategoryChanged(category: LibraryCategory) {
        _uiState.update { it.copy(category = category) }
    }

    fun onViewModeChanged(mode: LibraryViewMode) {
        _uiState.update { it.copy(viewMode = mode) }
        viewModelScope.launch {
            playbackStore.setSetting("library_view_mode", mode.name)
        }
    }

    fun refreshBooks() {
        viewModelScope.launch {
            repository.fetchBooks()
        }
    }

    private fun filterAndSortBooks(
        books: List<BookSummary>,
        query: String,
        sort: SortOption,
        category: LibraryCategory
    ): List<BookSummary> {
        return books
            .asSequence()
            .filter { book ->
                val matchesQuery = if (query.isBlank()) true else {
                    book.title.contains(query, ignoreCase = true) ||
                    (book.author?.contains(query, ignoreCase = true) == true)
                }
                
                val matchesCategory = when (category) {
                    LibraryCategory.All -> true
                    LibraryCategory.InProgress -> {
                        // Logic for in progress (pos > 0 && pos < duration)
                        // This might need resume info from repository if not in BookSummary
                        // For now just return true or implement simple logic if last_played_at is present
                        book.last_played_at != null
                    }
                    LibraryCategory.Finished -> false // Need progress info
                    LibraryCategory.Favorites -> false // Need favorites info
                }
                
                matchesQuery && matchesCategory
            }
            .sortedWith(when (sort) {
                SortOption.RecentlyAdded -> compareByDescending { it.added_at }
                SortOption.Title -> compareBy { it.title }
                SortOption.Author -> compareBy { it.author ?: "" }
                SortOption.Duration -> compareByDescending { it.duration_ms }
            })
            .toList()
    }
}
