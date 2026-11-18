package com.book.player.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.book.player.discovery.DiscoveryKeys
import com.book.player.discovery.DiscoveryVisibility
import com.book.player.discovery.plugins.RavebsdPlugin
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
    val crownedForCompletion: Boolean = false,
    // --- Clean-V0 Discover gate (all OFF by default) ---
    val discoveryEnabled: Boolean = false,
    val enabledPluginIds: Set<String> = emptySet(),
    /** Loopback bridge address; API key itself is never persisted here. */
    val bridgeEndpoint: String = "http://127.0.0.1:8080",
    /** RaveBSD pairing. Stored on-device so searches keep working after a restart. */
    val ravebsdEndpoint: String = RavebsdPlugin.DEFAULT_ENDPOINT,
    val ravebsdApiKey: String = RavebsdPlugin.DEFAULT_API_KEY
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
            val masterRaw = playbackStore.getSetting(DiscoveryKeys.DISCOVERY_ENABLED_MASTER)
            val enabledPlugins = DiscoveryKeys.CLEAN_PLUGIN_IDS.filter { id ->
                DiscoveryVisibility.isEnabled(playbackStore.getSetting(DiscoveryKeys.pluginKey(id)))
            }.toSet()
            val bridgeEndpoint = playbackStore.getSetting(BRIDGE_ENDPOINT_KEY) ?: "http://127.0.0.1:8080"
            val ravebsdEndpoint = playbackStore.getSetting(DiscoveryKeys.RAVEBSD_ENDPOINT_KEY)
                ?: RavebsdPlugin.DEFAULT_ENDPOINT
            val ravebsdApiKey = playbackStore.getSetting(DiscoveryKeys.RAVEBSD_API_KEY_KEY)
                ?: RavebsdPlugin.DEFAULT_API_KEY

            _uiState.update { state ->
                state.copy(
                    themePreset = theme?.let {
                        when (it) {
                            "MidnightCyber" -> ThemePreset.OxfordLeather
                            "AuroraRealms" -> ThemePreset.BotanicalSage
                            else -> try { ThemePreset.valueOf(it) } catch (e: Exception) { null }
                        }
                    } ?: ThemePreset.MoonlitKingdom,
                    smartRewindMs = rewind,
                    showChapterMarks = marks,
                    defaultSpeed = speed,
                    skipSilenceDefault = skipDefault,
                    secretsFound = secrets,
                    crownedForCompletion = crowned,
                    discoveryEnabled = DiscoveryVisibility.isDiscoveryVisible(masterRaw, enabledPlugins),
                    enabledPluginIds = enabledPlugins,
                    bridgeEndpoint = bridgeEndpoint,
                    ravebsdEndpoint = ravebsdEndpoint,
                    ravebsdApiKey = ravebsdApiKey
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

    /**
     * Toggles one clean-V0 plugin and keeps the master flag consistent
     * (master = any plugin enabled). Discover visibility derives from both.
     */
    fun onPluginToggled(pluginId: String, enabled: Boolean) {
        if (pluginId !in DiscoveryKeys.CLEAN_PLUGIN_IDS) return
        val updated = _uiState.value.enabledPluginIds.toMutableSet().apply {
            if (enabled) add(pluginId) else remove(pluginId)
        }
        val master = DiscoveryVisibility.recomputedMaster(updated)
        _uiState.update { it.copy(enabledPluginIds = updated, discoveryEnabled = master) }
        viewModelScope.launch {
            playbackStore.setSetting(DiscoveryKeys.pluginKey(pluginId), enabled.toString())
            playbackStore.setSetting(DiscoveryKeys.DISCOVERY_ENABLED_MASTER, master.toString())
        }
    }

    fun onBridgeEndpointChanged(endpoint: String) {
        _uiState.update { it.copy(bridgeEndpoint = endpoint) }
        viewModelScope.launch {
            playbackStore.setSetting(BRIDGE_ENDPOINT_KEY, endpoint)
        }
    }

    fun onRavebsdEndpointChanged(endpoint: String) {
        _uiState.update { it.copy(ravebsdEndpoint = endpoint) }
        viewModelScope.launch {
            playbackStore.setSetting(DiscoveryKeys.RAVEBSD_ENDPOINT_KEY, endpoint)
        }
    }

    fun onRavebsdApiKeyChanged(key: String) {
        _uiState.update { it.copy(ravebsdApiKey = key) }
        viewModelScope.launch {
            playbackStore.setSetting(DiscoveryKeys.RAVEBSD_API_KEY_KEY, key)
        }
    }

    companion object {
        /** Loopback-only bridge address; the API key itself is never stored. */
        const val BRIDGE_ENDPOINT_KEY = "bridge_endpoint"
    }
}
