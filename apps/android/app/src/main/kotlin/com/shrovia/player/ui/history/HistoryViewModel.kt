package com.shrovia.player.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shrovia.player.model.BookSummary
import com.shrovia.player.repository.ShroviaRepository
import com.shrovia.player.repository.LibraryRepository
import com.shrovia.player.util.isBookFinished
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

                val repo = repository as? ShroviaRepository
                var finished = 0
                var inProgress = 0
                for (book in recent) {
                    val savedPos = book.resume_position_ms
                    val duration = book.duration_ms
                    if (savedPos != null && duration > 0L) {
                        if (isBookFinished(savedPos, duration)) finished++ else inProgress++
                    } else {
                        val resume = repo?.resumePlayback(book.book_id, 0L)
                        if (resume != null && resume.duration_ms > 0) {
                            if (isBookFinished(resume.saved_position_ms, resume.duration_ms)) finished++ else inProgress++
                        } else {
                            inProgress++
                        }
                    }
                }

                _uiState.update { state ->
                    state.copy(
                        recentBooks = recent,
                        totalBooks = books.size,
                        inProgressCount = inProgress,
                        finishedCount = finished
                    )
                }
            }
        }
    }
}
