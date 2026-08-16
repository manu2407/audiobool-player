package com.audiobool.player.playback

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.audiobool.player.model.BookSummary
import com.audiobool.player.model.Chapter
import com.audiobool.player.repository.AudioboolRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

class PlayerController(
    private val repository: AudioboolRepository,
    private val playbackManager: PlaybackManager
) : ViewModel() {

    private val _currentBook = MutableStateFlow<BookSummary?>(null)
    val currentBook = _currentBook.asStateFlow()

    private val _chapters = MutableStateFlow<List<Chapter>>(emptyList())
    val chapters = _chapters.asStateFlow()

    val playbackState = playbackManager.state

    private var persistenceJob: Job? = null

    init {
        // Debounced persistence
        playbackState
            .map { it.positionMs }
            .distinctUntilChanged()
            .debounce(1000)
            .onEach { position ->
                savePosition(position)
            }
            .launchIn(viewModelScope)
    }

    fun loadBook(book: BookSummary) {
        viewModelScope.launch {
            _currentBook.value = book
            val bookChapters = repository.fetchChapters(book.book_id)
            _chapters.value = bookChapters

            // Resume logic with smart rewind
            val resume = repository.resumePlayback(book.book_id, 15000) // Default 15s smart rewind
            
            // In Media3, we'd set the media item and seek
            // For now, assume PlaybackManager can handle MediaItem
            // We need to expose a method to set the media item in PlaybackManager
        }
    }

    private fun savePosition(positionMs: Long) {
        val book = _currentBook.value ?: return
        viewModelScope.launch {
            repository.savePlaybackState(book.book_id, positionMs, playbackState.value.durationMs)
        }
    }

    fun togglePlayPause() {
        if (playbackState.value.isPlaying) {
            playbackManager.pause()
        } else {
            playbackManager.play()
        }
    }

    fun seek(positionMs: Long) {
        playbackManager.seekTo(positionMs)
    }

    fun skipBy(seconds: Int) {
        val current = playbackState.value.positionMs
        seek(current + seconds * 1000)
    }
}
