package com.book.player.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.book.player.discovery.DiscoveryKeys
import com.book.player.discovery.DiscoveryVisibility
import com.book.player.discovery.plugins.KestrelPlugin
import com.book.player.discovery.plugins.RavebsdPlugin
import com.book.player.repository.PlaybackStore
import com.book.player.repository.BookPlayerRepository
import com.book.player.ui.theme.ThemePreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

enum class TestStatus {
    IDLE,
    TESTING,
    SUCCESS,
    WARNING,
    ERROR
}

data class PluginTestResult(
    val status: TestStatus = TestStatus.IDLE,
    val message: String = ""
)

data class OfflineDownloadItem(
    val bookId: String,
    val title: String,
    val totalBytes: Long,
    val localDir: String,
    val downloadedAt: Long
)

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
    /** Loopback bridge address and optional companion auth key. */
    val bridgeEndpoint: String = "http://127.0.0.1:8080",
    val bridgeApiKey: String = "",
    /** RaveBSD pairing. Stored on-device so searches keep working after a restart. */
    val ravebsdEndpoint: String = RavebsdPlugin.DEFAULT_ENDPOINT,
    val ravebsdApiKey: String = RavebsdPlugin.DEFAULT_API_KEY,
    /** Kestrel streaming server pairing. */
    val kestrelEndpoint: String = KestrelPlugin.DEFAULT_ENDPOINT,
    val kestrelApiKey: String = KestrelPlugin.DEFAULT_API_KEY,
    val kestrelTailscaleShortcut: String = KestrelPlugin.DEFAULT_ENDPOINT,
    val defaultLibraryTab: String = "All",
    val onboardingLoaded: Boolean = false,
    val onboardingCompleted: Boolean = true,
    val ravebsdTestResult: PluginTestResult = PluginTestResult(),
    val bridgeTestResult: PluginTestResult = PluginTestResult(),
    val kestrelTestResult: PluginTestResult = PluginTestResult(),
    val updateDialogInfo: KestrelPlugin.KestrelAppVersion? = null,
    val updateStatusMessage: String? = null,
    val offlineDownloads: List<OfflineDownloadItem> = emptyList()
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
        refreshOfflineDownloads()
    }

    fun refreshOfflineDownloads() {
        val repo = playbackStore as? BookPlayerRepository ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val records = repo.listBookDownloads()
            val booksById = repo.books.value.associateBy { it.book_id }
            val items = records.map { rec ->
                OfflineDownloadItem(
                    bookId = rec.book_id,
                    title = booksById[rec.book_id]?.title ?: rec.book_id.removePrefix("kestrel-"),
                    totalBytes = rec.total_bytes,
                    localDir = rec.local_dir,
                    downloadedAt = rec.downloaded_at
                )
            }
            _uiState.update { it.copy(offlineDownloads = items) }
        }
    }

    fun removeOfflineDownload(bookId: String) {
        val repo = playbackStore as? BookPlayerRepository ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val match = _uiState.value.offlineDownloads.find { it.bookId == bookId }
            if (match != null && match.localDir.isNotBlank()) {
                try {
                    java.io.File(match.localDir).deleteRecursively()
                } catch (_: Exception) {}
            }
            repo.removeBookDownload(bookId)
            repo.fetchBooks()
            refreshOfflineDownloads()
        }
    }

    fun clearAllOfflineDownloads() {
        val repo = playbackStore as? BookPlayerRepository ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val items = _uiState.value.offlineDownloads
            items.forEach { item ->
                if (item.localDir.isNotBlank()) {
                    try {
                        java.io.File(item.localDir).deleteRecursively()
                    } catch (_: Exception) {}
                }
                repo.removeBookDownload(item.bookId)
            }
            repo.fetchBooks()
            refreshOfflineDownloads()
        }
    }

    fun onDefaultLibraryTabChanged(tab: String) {
        _uiState.update { it.copy(defaultLibraryTab = tab) }
        viewModelScope.launch {
            playbackStore.setSetting("default_library_tab", tab)
        }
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
            val bridgeApiKey = playbackStore.getSetting(BRIDGE_API_KEY_KEY) ?: ""
            val ravebsdEndpoint = playbackStore.getSetting(DiscoveryKeys.RAVEBSD_ENDPOINT_KEY)
                ?: RavebsdPlugin.DEFAULT_ENDPOINT
            val ravebsdApiKey = playbackStore.getSetting(DiscoveryKeys.RAVEBSD_API_KEY_KEY)
                ?: RavebsdPlugin.DEFAULT_API_KEY
            val kestrelEndpoint = playbackStore.getSetting(DiscoveryKeys.KESTREL_ENDPOINT_KEY)
                ?: KestrelPlugin.DEFAULT_ENDPOINT
            val kestrelApiKey = playbackStore.getSetting(DiscoveryKeys.KESTREL_API_KEY_KEY)
                ?: KestrelPlugin.DEFAULT_API_KEY
            val kestrelTailscaleShortcut = playbackStore.getSetting(DiscoveryKeys.KESTREL_TAILSCALE_SHORTCUT_KEY)
                ?.takeIf { it.isNotBlank() }
                ?: KestrelPlugin.DEFAULT_ENDPOINT
            val defaultTab = playbackStore.getSetting("default_library_tab") ?: "All"
            val onboardingDone = playbackStore.getSetting("onboarding_completed") == "true"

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
                    bridgeApiKey = bridgeApiKey,
                    ravebsdEndpoint = ravebsdEndpoint,
                    ravebsdApiKey = ravebsdApiKey,
                    kestrelEndpoint = kestrelEndpoint,
                    kestrelApiKey = kestrelApiKey,
                    kestrelTailscaleShortcut = kestrelTailscaleShortcut,
                    defaultLibraryTab = defaultTab,
                    onboardingLoaded = true,
                    onboardingCompleted = onboardingDone
                )
            }
        }
    }

    fun completeOnboarding() {
        _uiState.update { it.copy(onboardingLoaded = true, onboardingCompleted = true) }
        viewModelScope.launch {
            playbackStore.setSetting("onboarding_completed", "true")
        }
    }

    fun dismissUpdateDialog() {
        _uiState.update { it.copy(updateDialogInfo = null) }
    }

    fun clearUpdateStatusMessage() {
        _uiState.update { it.copy(updateStatusMessage = null) }
    }

    fun checkForAppUpdate(currentVersionCode: Int, manual: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            if (!manual) {
                val lastCheck = playbackStore.getSetting("last_update_check_ms")?.toLongOrNull() ?: 0L
                if (now - lastCheck < 24L * 60L * 60L * 1000L) return@launch
            }
            playbackStore.setSetting("last_update_check_ms", now.toString())

            val endpoint = playbackStore.getSetting(DiscoveryKeys.KESTREL_ENDPOINT_KEY)
                ?.takeIf { it.isNotBlank() }
                ?: _uiState.value.kestrelEndpoint
            val client = com.book.player.BookPlayerApp.getOrCreateHttpClient().newBuilder()
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(4, TimeUnit.SECONDS)
                .build()
            val result = KestrelPlugin.checkForUpdate(client, endpoint, currentVersionCode)
            if (result.hasUpdate && result.info != null) {
                _uiState.update { it.copy(updateDialogInfo = result.info, updateStatusMessage = null) }
            } else if (manual) {
                val msg = if (result.error != null) {
                    "Could not check for updates (${result.error})"
                } else {
                    "You're on the latest version (${result.info?.versionName ?: "current"})"
                }
                _uiState.update { it.copy(updateStatusMessage = msg) }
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
            if (pluginId == DiscoveryKeys.PLUGIN_KESTREL) {
                (playbackStore as? BookPlayerRepository)?.fetchBooks()
            }
        }
    }

    fun onBridgeEndpointChanged(endpoint: String) {
        _uiState.update { it.copy(bridgeEndpoint = endpoint) }
        viewModelScope.launch {
            playbackStore.setSetting(BRIDGE_ENDPOINT_KEY, endpoint)
        }
    }

    fun onBridgeApiKeyChanged(key: String) {
        _uiState.update { it.copy(bridgeApiKey = key) }
        viewModelScope.launch {
            playbackStore.setSetting(BRIDGE_API_KEY_KEY, key)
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

    fun onKestrelEndpointChanged(endpoint: String) {
        _uiState.update { it.copy(kestrelEndpoint = endpoint) }
        viewModelScope.launch {
            playbackStore.setSetting(DiscoveryKeys.KESTREL_ENDPOINT_KEY, endpoint)
        }
    }

    fun saveKestrelTailscaleShortcut(endpoint: String = _uiState.value.kestrelEndpoint) {
        val normalized = endpoint.trim().trimEnd('/')
        if (normalized.isBlank()) return
        _uiState.update { it.copy(kestrelTailscaleShortcut = normalized, kestrelEndpoint = normalized) }
        viewModelScope.launch {
            playbackStore.setSetting(DiscoveryKeys.KESTREL_TAILSCALE_SHORTCUT_KEY, normalized)
            playbackStore.setSetting(DiscoveryKeys.KESTREL_ENDPOINT_KEY, normalized)
        }
    }

    fun onKestrelApiKeyChanged(key: String) {
        _uiState.update { it.copy(kestrelApiKey = key) }
        viewModelScope.launch {
            playbackStore.setSetting(DiscoveryKeys.KESTREL_API_KEY_KEY, key)
        }
    }

    fun testKestrelConnection(
        endpoint: String = _uiState.value.kestrelEndpoint,
        apiKey: String = _uiState.value.kestrelApiKey
    ) {
        _uiState.update { it.copy(kestrelTestResult = PluginTestResult(TestStatus.TESTING, "Connecting...")) }
        viewModelScope.launch(Dispatchers.IO) {
            val client = com.book.player.BookPlayerApp.getOrCreateHttpClient().newBuilder()
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(4, TimeUnit.SECONDS)
                .build()
            val result = KestrelPlugin.testConnection(client, endpoint, apiKey)
            _uiState.update { it.copy(kestrelTestResult = result) }
            if (result.status == TestStatus.SUCCESS) {
                playbackStore.setSetting(DiscoveryKeys.KESTREL_ENDPOINT_KEY, endpoint)
                playbackStore.setSetting(DiscoveryKeys.KESTREL_API_KEY_KEY, apiKey)
                val normalized = endpoint.trim().trimEnd('/')
                if (normalized.contains("100.") || normalized.contains(".ts.net")) {
                    _uiState.update { it.copy(kestrelTailscaleShortcut = normalized) }
                    playbackStore.setSetting(DiscoveryKeys.KESTREL_TAILSCALE_SHORTCUT_KEY, normalized)
                }
                onPluginToggled(DiscoveryKeys.PLUGIN_KESTREL, true)
                (playbackStore as? BookPlayerRepository)?.fetchBooks()
            }
        }
    }

    fun testRavebsdConnection(
        endpoint: String = _uiState.value.ravebsdEndpoint,
        apiKey: String = _uiState.value.ravebsdApiKey
    ) {
        _uiState.update { it.copy(ravebsdTestResult = PluginTestResult(TestStatus.TESTING, "Connecting...")) }
        viewModelScope.launch(Dispatchers.IO) {
            val root = endpoint.trim().trimEnd('/')
            if (!root.startsWith("http://") && !root.startsWith("https://")) {
                _uiState.update {
                    it.copy(ravebsdTestResult = PluginTestResult(TestStatus.ERROR, "URL must start with http:// or https://"))
                }
                return@launch
            }
            val client = com.book.player.BookPlayerApp.getOrCreateHttpClient().newBuilder()
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(4, TimeUnit.SECONDS)
                .build()

            try {
                // Check health endpoint
                var healthOk = false
                try {
                    client.newCall(Request.Builder().url("$root/health").get().build()).execute().use { resp ->
                        healthOk = resp.isSuccessful
                    }
                } catch (_: Exception) {}

                // Test search endpoint with key if provided
                var searchCode: Int? = null
                var errorDetail: String? = null
                try {
                    val searchReq = Request.Builder()
                        .url("$root/api/v1/search?q=test&mode=audiobooks&kind=audio")
                        .apply {
                            if (apiKey.isNotBlank()) header("X-API-Key", apiKey.trim())
                        }
                        .get()
                        .build()
                    client.newCall(searchReq).execute().use { resp ->
                        searchCode = resp.code
                    }
                } catch (e: Exception) {
                    errorDetail = e.localizedMessage
                }

                val result = when {
                    searchCode == 200 -> PluginTestResult(TestStatus.SUCCESS, "Connected & Authenticated (200 OK)")
                    searchCode == 401 -> PluginTestResult(TestStatus.WARNING, "Reachable, but API key was rejected (401)")
                    healthOk && apiKey.isBlank() -> PluginTestResult(TestStatus.WARNING, "Server reachable (200 OK) · API key needed")
                    healthOk -> PluginTestResult(TestStatus.SUCCESS, "Server reachable (200 OK)")
                    searchCode != null -> PluginTestResult(TestStatus.ERROR, "Server returned HTTP $searchCode")
                    else -> PluginTestResult(TestStatus.ERROR, errorDetail ?: "Cannot reach server at $root")
                }
                _uiState.update { it.copy(ravebsdTestResult = result) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(ravebsdTestResult = PluginTestResult(TestStatus.ERROR, e.localizedMessage ?: "Connection failed"))
                }
            }
        }
    }

    fun testBridgeConnection(
        endpoint: String = _uiState.value.bridgeEndpoint,
        apiKey: String = _uiState.value.bridgeApiKey
    ) {
        _uiState.update { it.copy(bridgeTestResult = PluginTestResult(TestStatus.TESTING, "Connecting...")) }
        viewModelScope.launch(Dispatchers.IO) {
            val root = endpoint.trim().trimEnd('/')
            if (!root.startsWith("http://") && !root.startsWith("https://")) {
                _uiState.update {
                    it.copy(bridgeTestResult = PluginTestResult(TestStatus.ERROR, "URL must start with http:// or https://"))
                }
                return@launch
            }
            val client = com.book.player.BookPlayerApp.getOrCreateHttpClient().newBuilder()
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(4, TimeUnit.SECONDS)
                .build()

            try {
                var code: Int? = null
                var errDetail: String? = null
                try {
                    val req = Request.Builder()
                        .url("$root/health")
                        .apply {
                            if (apiKey.isNotBlank()) {
                                header("Authorization", "Bearer ${apiKey.trim()}")
                                header("X-API-Key", apiKey.trim())
                            }
                        }
                        .get()
                        .build()
                    client.newCall(req).execute().use { resp ->
                        code = resp.code
                    }
                } catch (e: Exception) {
                    errDetail = e.localizedMessage
                }

                val result = when {
                    code == 200 -> PluginTestResult(TestStatus.SUCCESS, "Bridge Connected (200 OK)")
                    code == 401 -> PluginTestResult(TestStatus.WARNING, "Bridge reachable, token rejected (401)")
                    code != null -> PluginTestResult(TestStatus.SUCCESS, "Bridge responding (HTTP $code)")
                    else -> {
                        var rootCode: Int? = null
                        try {
                            client.newCall(Request.Builder().url(root).get().build()).execute().use { resp ->
                                rootCode = resp.code
                            }
                        } catch (_: Exception) {}
                        if (rootCode != null) {
                            PluginTestResult(TestStatus.SUCCESS, "Bridge responding (HTTP $rootCode)")
                        } else {
                            PluginTestResult(TestStatus.ERROR, errDetail ?: "Cannot connect to $root")
                        }
                    }
                }
                _uiState.update { it.copy(bridgeTestResult = result) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(bridgeTestResult = PluginTestResult(TestStatus.ERROR, e.localizedMessage ?: "Connection failed"))
                }
            }
        }
    }

    companion object {
        const val BRIDGE_ENDPOINT_KEY = "bridge_endpoint"
        const val BRIDGE_API_KEY_KEY = "bridge_api_key"
    }
}
