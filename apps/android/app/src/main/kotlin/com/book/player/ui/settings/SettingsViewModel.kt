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
    val showChapterMarks: Boolean = false,
    /** Global skip-silence default. Per-book choices (player menu) override this. */
    val skipSilenceDefault: Boolean = false,
    /** About-page Easter egg progress — found secret ids. */
    val secretsFound: Set<String> = emptySet(),
    /** True once the 5/5 crowning celebration has fired. */
    val crownedForCompletion: Boolean = false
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
            val speed = playbackStore.getSetting("playback_speed")?.toFloatOrNull()
                ?: playbackStore.getSetting("default_speed")?.toFloatOrNull()
                ?: 1.0f
            val skipDefault = playbackStore.getSetting("skip_silence")?.toBooleanStrictOrNull() ?: false
            val secrets = parseSecretsFound(playbackStore.getSetting(SECRETS_STORE_KEY))
            val crowned = playbackStore.getSetting(CROWNED_STORE_KEY)?.toBooleanStrictOrNull() ?: false

            _uiState.update { state ->
                state.copy(
                    themePreset = theme?.let { try { ThemePreset.valueOf(it) } catch(e: Exception) { null } } ?: ThemePreset.MoonlitKingdom,
                    smartRewindMs = rewind,
                    showChapterMarks = marks,
                    defaultSpeed = speed,
                    skipSilenceDefault = skipDefault,
                    secretsFound = secrets,
                    crownedForCompletion = crowned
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

    fun onDefaultSpeedChanged(speed: Float) {
        _uiState.update { it.copy(defaultSpeed = speed) }
        viewModelScope.launch {
            playbackStore.setSetting("playback_speed", speed.toString())
        }
    }

    /** Records an About-page Easter egg. Idempotent — repeats are no-ops. */
    fun markSecretFound(id: String) {
        val current = _uiState.value.secretsFound
        if (id in current) return
        val updated = withSecretFound(current, id)
        _uiState.update { it.copy(secretsFound = current + id) }
        viewModelScope.launch {
            playbackStore.setSetting(SECRETS_STORE_KEY, updated)
        }
    }

    /** Fires the one-time 5/5 crowning. Idempotent — repeats are no-ops. */
    fun markCrownedForCompletion() {
        if (_uiState.value.crownedForCompletion) return
        _uiState.update { it.copy(crownedForCompletion = true) }
        viewModelScope.launch {
            playbackStore.setSetting(CROWNED_STORE_KEY, true.toString())
        }
    }

    fun onSkipSilenceDefaultChanged(enabled: Boolean) {
        _uiState.update { it.copy(skipSilenceDefault = enabled) }
        viewModelScope.launch {
            playbackStore.setSetting("skip_silence", enabled.toString())
        }
    }
}
