package com.audiobool.player.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.audiobool.player.model.BookSummary
import com.audiobool.player.repository.LibraryRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class HistoryUiState(
    val recentBooks: List<BookSummary> = emptyList(),
    val totalBooks: Int = 0,
    val inProgressCount: Int = 0,
    val finishedCount: Int = 0
)

class HistoryViewModel(
    private val repository: LibraryRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(HistoryUiState())
    val uiState: StateFlow<HistoryUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.books.collect { books ->
                val recent = books.filter { it.last_played_at != null }
                    .sortedByDescending { it.last_played_at }
                
                _uiState.update { state ->
                    state.copy(
                        recentBooks = recent,
                        totalBooks = books.size,
                        inProgressCount = recent.size, // Simple logic for now
                        finishedCount = 0 // Needs more data from resume loader logic
                    )
                }
            }
        }
    }
}
