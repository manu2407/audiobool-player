package com.book.player.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.book.player.repository.PlaybackStore
import com.book.player.ui.theme.ThemePreset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val themePreset: ThemePreset = ThemePreset.MoonlitKingdom,
    val smartRewindMs: Long = 15000,
    val audioPreset: String = "Speech Clarity",
    val defaultSpeed: Float = 1.0f,
    val showChapterMarks: Boolean = false
)

class SettingsViewModel(
    private val playbackStore: PlaybackStore
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        refreshSettings()
    }

    /** Re-reads all settings (used after a backup restore replaces them). */
    fun refreshSettings() {
        loadSettings()
    }

    private fun loadSettings() {
        viewModelScope.launch {
            val theme = playbackStore.getSetting("theme_preset")
            val rewind = playbackStore.getSetting("rewind_ms")?.toLongOrNull() ?: 15000L
            val marks = playbackStore.getSetting("show_chapter_marks")?.toBooleanStrictOrNull() ?: false
            
            _uiState.update { state ->
                state.copy(
                    themePreset = theme?.let { try { ThemePreset.valueOf(it) } catch(e: Exception) { null } } ?: ThemePreset.MoonlitKingdom,
                    smartRewindMs = rewind,
                    showChapterMarks = marks
                )
            }
        }
    }

    fun onThemeChanged(preset: ThemePreset) {
        _uiState.update { it.copy(themePreset = preset) }
        viewModelScope.launch {
            playbackStore.setSetting("theme_preset", preset.name)
        }
    }

    fun onSmartRewindChanged(ms: Long) {
        _uiState.update { it.copy(smartRewindMs = ms) }
        viewModelScope.launch {
            playbackStore.setSetting("rewind_ms", ms.toString())
        }
    }

    fun onShowChapterMarksChanged(show: Boolean) {
        _uiState.update { it.copy(showChapterMarks = show) }
        viewModelScope.launch {
            playbackStore.setSetting("show_chapter_marks", show.toString())
        }
    }
}
