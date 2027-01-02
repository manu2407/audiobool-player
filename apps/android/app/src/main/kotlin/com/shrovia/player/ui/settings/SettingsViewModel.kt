package com.shrovia.player.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shrovia.player.kestrel.ActiveRouteSnapshot
import com.shrovia.player.kestrel.KestrelKeys
import com.shrovia.player.kestrel.KestrelPlugin
import com.shrovia.player.kestrel.RouteProbeResult
import com.shrovia.player.playback.ChapterCacheManager
import com.shrovia.player.playback.NetworkSpeedometer
import com.shrovia.player.playback.OffloadSnapshot
import com.shrovia.player.playback.PlaybackService
import com.shrovia.player.playback.PlayerRef
import com.shrovia.player.playback.SpeedometerSnapshot
import com.shrovia.player.playback.StreamingDiagnostics
import com.shrovia.player.playback.StreamingDiagnosticsSnapshot
import com.shrovia.player.repository.ShroviaRepository
import com.shrovia.player.repository.PlaybackStore
import com.shrovia.player.repository.SettingsKeys
import com.shrovia.player.ui.theme.ThemePreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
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

data class PlaybackPrefs(
    val smartRewindMs: Long = 15000,
    val defaultSpeed: Float = 1.0f,
    val showChapterMarks: Boolean = false,
    val skipSilenceDefault: Boolean = false,
    val audioPreset: String = "Speech Clarity"
)

data class AppearancePrefs(
    val themePreset: ThemePreset = ThemePreset.MoonlitKingdom
)

data class StreamingPrefs(
    val kestrelEndpoint: String = KestrelPlugin.DEFAULT_ENDPOINT,
    val kestrelApiKey: String = KestrelPlugin.DEFAULT_API_KEY,
    val kestrelTailscaleShortcut: String = KestrelPlugin.DEFAULT_ENDPOINT,
    val kestrelTestResult: PluginTestResult = PluginTestResult(),
    val streamCacheCapMb: Int = KestrelKeys.DEFAULT_STREAM_CACHE_CAP_MB,
    val streamCacheUsedMb: Long = 0L,
    val streamDeliveryMode: com.shrovia.player.kestrel.StreamDeliveryMode =
        com.shrovia.player.kestrel.StreamDeliveryMode.SEGMENTED_30M,
    val kestrelAdvancedUi: Boolean = false,
    val audioOffloadEnabled: Boolean = true,
    val bedtimeGuardMinutes: Int = 0
)

data class StoragePrefs(
    val defaultLibraryTab: String = "All",
    val onboardingLoaded: Boolean = false,
    val onboardingCompleted: Boolean = true,
    val offlineDownloads: List<OfflineDownloadItem> = emptyList()
)

data class SettingsUiState(
    val playback: PlaybackPrefs = PlaybackPrefs(),
    val appearance: AppearancePrefs = AppearancePrefs(),
    val streaming: StreamingPrefs = StreamingPrefs(),
    val storage: StoragePrefs = StoragePrefs(),
    /** About-page Easter egg progress — found secret ids. */
    val secretsFound: Set<String> = emptySet(),
    /** True once the 5/5 crowning celebration has fired. */
    val crownedForCompletion: Boolean = false,
    val enabledPluginIds: Set<String> = emptySet(),
    val updateDialogInfo: KestrelPlugin.KestrelAppVersion? = null,
    val updateStatusMessage: String? = null,
    val activeRouteSnapshot: ActiveRouteSnapshot = ActiveRouteSnapshot(),
    val speedometerSnapshot: SpeedometerSnapshot = SpeedometerSnapshot(),
    val offloadSnapshot: OffloadSnapshot = OffloadSnapshot(),
    val diagnosticsSnapshot: StreamingDiagnosticsSnapshot = StreamingDiagnosticsSnapshot(),
    val routeProbes: List<RouteProbeResult> = emptyList(),
    val isProbingRoutes: Boolean = false,
    val isRunningSpeedProbe: Boolean = false,
    val speedProbeSummary: String? = null
) {
    // Compatibility delegates: formerly-flat grouped properties stay readable
    // as uiState.<prop> so existing screens keep compiling unchanged.
    val themePreset: ThemePreset get() = appearance.themePreset

    val smartRewindMs: Long get() = playback.smartRewindMs
    val defaultSpeed: Float get() = playback.defaultSpeed
    val showChapterMarks: Boolean get() = playback.showChapterMarks
    val skipSilenceDefault: Boolean get() = playback.skipSilenceDefault
    val audioPreset: String get() = playback.audioPreset

    val kestrelEndpoint: String get() = streaming.kestrelEndpoint
    val kestrelApiKey: String get() = streaming.kestrelApiKey
    val kestrelTailscaleShortcut: String get() = streaming.kestrelTailscaleShortcut
    val kestrelTestResult: PluginTestResult get() = streaming.kestrelTestResult
    val streamCacheCapMb: Int get() = streaming.streamCacheCapMb
    val streamCacheUsedMb: Long get() = streaming.streamCacheUsedMb
    val streamDeliveryMode: com.shrovia.player.kestrel.StreamDeliveryMode get() = streaming.streamDeliveryMode
    val kestrelAdvancedUi: Boolean get() = streaming.kestrelAdvancedUi
    val audioOffloadEnabled: Boolean get() = streaming.audioOffloadEnabled
    val bedtimeGuardMinutes: Int get() = streaming.bedtimeGuardMinutes

    val defaultLibraryTab: String get() = storage.defaultLibraryTab
    val onboardingLoaded: Boolean get() = storage.onboardingLoaded
    val onboardingCompleted: Boolean get() = storage.onboardingCompleted
    val offlineDownloads: List<OfflineDownloadItem> get() = storage.offlineDownloads
}

class SettingsViewModel(
    private val playbackStore: PlaybackStore
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        refreshSettings()
        val repo = playbackStore as? ShroviaRepository
        if (repo != null) {
            viewModelScope.launch {
                repo.activeRouteSnapshot.collect { snap ->
                    _uiState.update { it.copy(activeRouteSnapshot = snap) }
                }
            }
        }
        viewModelScope.launch {
            NetworkSpeedometer.snapshot.collect { snap ->
                _uiState.update { it.copy(speedometerSnapshot = snap) }
            }
        }
        viewModelScope.launch {
            PlayerRef.offloadSnapshot.collect { snap ->
                _uiState.update { it.copy(offloadSnapshot = snap) }
            }
        }
        viewModelScope.launch {
            StreamingDiagnostics.snapshot.collect { snap ->
                _uiState.update { it.copy(diagnosticsSnapshot = snap) }
            }
        }
    }

    fun clearStreamingDiagnostics() {
        StreamingDiagnostics.clear()
    }

    /** Re-reads all settings (used after a backup restore replaces them). */
    fun refreshSettings() {
        loadSettings()
        refreshOfflineDownloads()
    }

    fun refreshOfflineDownloads() {
        val repo = playbackStore as? ShroviaRepository ?: return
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
            _uiState.update { it.copy(storage = it.storage.copy(offlineDownloads = items)) }
        }
    }

    fun removeOfflineDownload(bookId: String) {
        val repo = playbackStore as? ShroviaRepository ?: return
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
        val repo = playbackStore as? ShroviaRepository ?: return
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
        _uiState.update { it.copy(storage = it.storage.copy(defaultLibraryTab = tab)) }
        viewModelScope.launch {
            playbackStore.setSetting(SettingsKeys.DEFAULT_LIBRARY_TAB, tab)
        }
    }

    private fun loadSettings() {
        viewModelScope.launch {
            // Single batched JNI round-trip instead of N individual getSetting calls.
            val all = playbackStore.getAllSettings()
            suspend fun readKey(key: String): String? =
                if (all.isNotEmpty() || key in all) all[key] else playbackStore.getSetting(key)

            val theme = readKey(SettingsKeys.THEME_PRESET)
            val rewind = readKey(SettingsKeys.REWIND_MS)?.toLongOrNull() ?: 15000L
            val marks = readKey(SettingsKeys.SHOW_CHAPTER_MARKS)?.toBooleanStrictOrNull() ?: false
            val speed = readKey(SettingsKeys.PLAYBACK_SPEED)?.toFloatOrNull()
                ?: readKey(SettingsKeys.DEFAULT_SPEED)?.toFloatOrNull()
                ?: 1.0f
            val skipDefault = readKey(SettingsKeys.SKIP_SILENCE)?.toBooleanStrictOrNull() ?: false
            val secrets = parseSecretsFound(readKey(SECRETS_STORE_KEY))
            val crowned = readKey(CROWNED_STORE_KEY)?.toBooleanStrictOrNull() ?: false
            val kestrelEnabled = KestrelKeys.isEnabled(
                readKey(KestrelKeys.pluginKey(KestrelKeys.PLUGIN_KESTREL))
            )
            val enabledPlugins = if (kestrelEnabled) setOf(KestrelKeys.PLUGIN_KESTREL) else emptySet()
            val kestrelEndpoint = readKey(KestrelKeys.KESTREL_ENDPOINT_KEY)
                ?: KestrelPlugin.DEFAULT_ENDPOINT
            val kestrelApiKey = readKey(KestrelKeys.KESTREL_API_KEY_KEY)
                ?: KestrelPlugin.DEFAULT_API_KEY
            val kestrelTailscaleShortcut = readKey(KestrelKeys.KESTREL_TAILSCALE_SHORTCUT_KEY)
                ?.takeIf { it.isNotBlank() }
                ?: KestrelPlugin.DEFAULT_ENDPOINT
            val defaultTab = readKey(SettingsKeys.DEFAULT_LIBRARY_TAB) ?: "All"
            val onboardingDone = readKey(SettingsKeys.ONBOARDING_COMPLETED) == "true"
            val cacheCapMb = readKey(KestrelKeys.STREAM_CACHE_CAP_MB_KEY)?.toIntOrNull()
                ?: KestrelKeys.DEFAULT_STREAM_CACHE_CAP_MB
            val deliveryMode = KestrelKeys.parseDeliveryMode(readKey(KestrelKeys.STREAM_DELIVERY_MODE_KEY))
            val kestrelAdvanced = readKey(KestrelKeys.KESTREL_ADVANCED_UI_KEY)?.toBooleanStrictOrNull() ?: false
            val offloadEnabled = readKey(KestrelKeys.AUDIO_OFFLOAD_ENABLED_KEY)?.toBooleanStrictOrNull() ?: true
            val bedtimeMins = readKey(KestrelKeys.BEDTIME_GUARD_MINUTES_KEY)?.toIntOrNull() ?: 0

            PlaybackService.userOffloadPreference = offloadEnabled

            _uiState.update { state ->
                state.copy(
                    playback = state.playback.copy(
                        smartRewindMs = rewind,
                        showChapterMarks = marks,
                        defaultSpeed = speed,
                        skipSilenceDefault = skipDefault
                    ),
                    appearance = state.appearance.copy(
                        themePreset = theme?.let {
                            when (it) {
                                "MidnightCyber" -> ThemePreset.OxfordLeather
                                "AuroraRealms" -> ThemePreset.BotanicalSage
                                else -> try { ThemePreset.valueOf(it) } catch (e: Exception) { null }
                            }
                        } ?: ThemePreset.MoonlitKingdom
                    ),
                    streaming = state.streaming.copy(
                        kestrelEndpoint = kestrelEndpoint,
                        kestrelApiKey = kestrelApiKey,
                        kestrelTailscaleShortcut = kestrelTailscaleShortcut,
                        streamCacheCapMb = cacheCapMb,
                        streamDeliveryMode = deliveryMode,
                        kestrelAdvancedUi = kestrelAdvanced,
                        audioOffloadEnabled = offloadEnabled,
                        bedtimeGuardMinutes = bedtimeMins
                    ),
                    storage = state.storage.copy(
                        defaultLibraryTab = defaultTab,
                        onboardingLoaded = true,
                        onboardingCompleted = onboardingDone
                    ),
                    secretsFound = secrets,
                    crownedForCompletion = crowned,
                    enabledPluginIds = enabledPlugins,
                )
            }
        }
    }

    fun completeOnboarding() {
        _uiState.update { it.copy(storage = it.storage.copy(onboardingLoaded = true, onboardingCompleted = true)) }
        viewModelScope.launch {
            playbackStore.setSetting(SettingsKeys.ONBOARDING_COMPLETED, "true")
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
                val lastCheck = playbackStore.getSetting(SettingsKeys.LAST_UPDATE_CHECK_MS)?.toLongOrNull() ?: 0L
                if (now - lastCheck < 24L * 60L * 60L * 1000L) return@launch
            }
            playbackStore.setSetting(SettingsKeys.LAST_UPDATE_CHECK_MS, now.toString())

            val repo = playbackStore as? ShroviaRepository
            val endpoint = repo?.resolveFastestKestrelEndpoint()
                ?: playbackStore.getSetting(KestrelKeys.KESTREL_ENDPOINT_KEY)
                    ?.takeIf { it.isNotBlank() }
                ?: _uiState.value.kestrelEndpoint
            val client = com.shrovia.player.ShroviaApp.getOrCreateHttpClient().newBuilder()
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
        _uiState.update { it.copy(appearance = it.appearance.copy(themePreset = preset)) }
        viewModelScope.launch {
            playbackStore.setSetting(SettingsKeys.THEME_PRESET, preset.name)
        }
    }

    fun onSmartRewindChanged(ms: Long) {
        _uiState.update { it.copy(playback = it.playback.copy(smartRewindMs = ms)) }
        viewModelScope.launch {
            playbackStore.setSetting(SettingsKeys.REWIND_MS, ms.toString())
        }
    }

    fun onShowChapterMarksChanged(show: Boolean) {
        _uiState.update { it.copy(playback = it.playback.copy(showChapterMarks = show)) }
        viewModelScope.launch {
            playbackStore.setSetting(SettingsKeys.SHOW_CHAPTER_MARKS, show.toString())
        }
    }

    fun onDefaultSpeedChanged(speed: Float) {
        _uiState.update { it.copy(playback = it.playback.copy(defaultSpeed = speed)) }
        viewModelScope.launch {
            playbackStore.setSetting(SettingsKeys.PLAYBACK_SPEED, speed.toString())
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
        _uiState.update { it.copy(playback = it.playback.copy(skipSilenceDefault = enabled)) }
        viewModelScope.launch {
            playbackStore.setSetting(SettingsKeys.SKIP_SILENCE, enabled.toString())
        }
    }

    fun onPluginToggled(pluginId: String, enabled: Boolean) {
        if (pluginId != KestrelKeys.PLUGIN_KESTREL) return
        val updated = if (enabled) setOf(KestrelKeys.PLUGIN_KESTREL) else emptySet()
        _uiState.update { it.copy(enabledPluginIds = updated) }
        viewModelScope.launch {
            playbackStore.setSetting(KestrelKeys.pluginKey(pluginId), enabled.toString())
            (playbackStore as? ShroviaRepository)?.fetchBooks()
        }
    }

    fun onKestrelEndpointChanged(endpoint: String) {
        _uiState.update { it.copy(streaming = it.streaming.copy(kestrelEndpoint = endpoint)) }
        viewModelScope.launch {
            playbackStore.setSetting(KestrelKeys.KESTREL_ENDPOINT_KEY, endpoint)
        }
    }

    fun saveKestrelTailscaleShortcut(endpoint: String = _uiState.value.kestrelEndpoint) {
        val normalized = endpoint.trim().trimEnd('/')
        if (normalized.isBlank()) return
        _uiState.update { it.copy(streaming = it.streaming.copy(kestrelTailscaleShortcut = normalized, kestrelEndpoint = normalized)) }
        viewModelScope.launch {
            playbackStore.setSetting(KestrelKeys.KESTREL_TAILSCALE_SHORTCUT_KEY, normalized)
            playbackStore.setSetting(KestrelKeys.KESTREL_ENDPOINT_KEY, normalized)
        }
    }

    fun onKestrelApiKeyChanged(key: String) {
        _uiState.update { it.copy(streaming = it.streaming.copy(kestrelApiKey = key)) }
        viewModelScope.launch {
            playbackStore.setSetting(KestrelKeys.KESTREL_API_KEY_KEY, key)
        }
    }

    fun testKestrelConnection(
        endpoint: String = _uiState.value.kestrelEndpoint,
        apiKey: String = _uiState.value.kestrelApiKey
    ) {
        _uiState.update { it.copy(streaming = it.streaming.copy(kestrelTestResult = PluginTestResult(TestStatus.TESTING, "Connecting..."))) }
        viewModelScope.launch(Dispatchers.IO) {
            val client = com.shrovia.player.ShroviaApp.getOrCreateHttpClient().newBuilder()
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(4, TimeUnit.SECONDS)
                .build()
            val result = KestrelPlugin.testConnection(client, endpoint, apiKey)
            _uiState.update { it.copy(streaming = it.streaming.copy(kestrelTestResult = result)) }
            if (result.status == TestStatus.SUCCESS) {
                playbackStore.setSetting(KestrelKeys.KESTREL_ENDPOINT_KEY, endpoint)
                playbackStore.setSetting(KestrelKeys.KESTREL_API_KEY_KEY, apiKey)
                val normalized = endpoint.trim().trimEnd('/')
                if (normalized.contains("100.") || normalized.contains(".ts.net")) {
                    _uiState.update { it.copy(streaming = it.streaming.copy(kestrelTailscaleShortcut = normalized)) }
                    playbackStore.setSetting(KestrelKeys.KESTREL_TAILSCALE_SHORTCUT_KEY, normalized)
                }
                onPluginToggled(KestrelKeys.PLUGIN_KESTREL, true)
                (playbackStore as? ShroviaRepository)?.let { repo ->
                    repo.resolveFastestKestrelEndpoint(forceReprobe = true)
                    repo.fetchBooks()
                }
            }
        }
    }

    fun onStreamCacheCapChanged(capMb: Int, cacheManager: ChapterCacheManager?) {
        _uiState.update { it.copy(streaming = it.streaming.copy(streamCacheCapMb = capMb)) }
        cacheManager?.updateMaxCapMb(capMb)
        viewModelScope.launch {
            playbackStore.setSetting(KestrelKeys.STREAM_CACHE_CAP_MB_KEY, capMb.toString())
            cacheManager?.refreshUsageSnapshot()?.let { bytes ->
                _uiState.update { it.copy(streaming = it.streaming.copy(streamCacheUsedMb = bytes / (1024L * 1024L))) }
            }
        }
    }

    fun refreshCacheUsage(cacheManager: ChapterCacheManager?) {
        val bytes = cacheManager?.refreshUsageSnapshot() ?: return
        _uiState.update { it.copy(streaming = it.streaming.copy(streamCacheUsedMb = bytes / (1024L * 1024L))) }
    }

    fun onClearStreamCache(cacheManager: ChapterCacheManager?) {
        cacheManager?.clearCacheSafely(keepActiveTrack = true)
        viewModelScope.launch {
            kotlinx.coroutines.delay(200)
            refreshCacheUsage(cacheManager)
        }
    }

    fun onStreamDeliveryModeChanged(
        mode: com.shrovia.player.kestrel.StreamDeliveryMode,
        cacheManager: ChapterCacheManager?
    ) {
        _uiState.update { it.copy(streaming = it.streaming.copy(streamDeliveryMode = mode)) }
        cacheManager?.setDeliveryMode(mode)
        viewModelScope.launch {
            playbackStore.setSetting(KestrelKeys.STREAM_DELIVERY_MODE_KEY, mode.name)
        }
    }

    fun onKestrelAdvancedUiChanged(enabled: Boolean) {
        _uiState.update { it.copy(streaming = it.streaming.copy(kestrelAdvancedUi = enabled)) }
        viewModelScope.launch {
            playbackStore.setSetting(KestrelKeys.KESTREL_ADVANCED_UI_KEY, enabled.toString())
        }
    }

    fun onAudioOffloadChanged(enabled: Boolean) {
        _uiState.update { it.copy(streaming = it.streaming.copy(audioOffloadEnabled = enabled)) }
        PlaybackService.userOffloadPreference = enabled
        PlayerRef.onRefreshOffloadPolicy?.invoke()
        viewModelScope.launch {
            playbackStore.setSetting(KestrelKeys.AUDIO_OFFLOAD_ENABLED_KEY, enabled.toString())
        }
    }

    fun onBedtimeGuardChanged(minutes: Int) {
        _uiState.update { it.copy(streaming = it.streaming.copy(bedtimeGuardMinutes = minutes)) }
        PlayerRef.onBedtimeGuardChanged?.invoke(minutes)
        viewModelScope.launch {
            playbackStore.setSetting(KestrelKeys.BEDTIME_GUARD_MINUTES_KEY, minutes.toString())
        }
    }

    fun probeAllKestrelRoutes() {
        val repo = playbackStore as? ShroviaRepository ?: return
        _uiState.update { it.copy(isProbingRoutes = true) }
        viewModelScope.launch(Dispatchers.IO) {
            repo.resolveFastestKestrelEndpoint(forceReprobe = true)
            val probes = repo.probeAllKestrelRoutes()
            _uiState.update { it.copy(routeProbes = probes, isProbingRoutes = false) }
        }
    }

    fun runWarmSpeedProbe() {
        val repo = playbackStore as? ShroviaRepository ?: return
        _uiState.update { it.copy(isRunningSpeedProbe = true, speedProbeSummary = null) }
        viewModelScope.launch(Dispatchers.IO) {
            val res = repo.warmSpeedProbe(1_048_576L)
            val summary = if (res != null) {
                val (ms, bps) = res
                val mbps = bps.toDouble() / (1024.0 * 1024.0)
                String.format(java.util.Locale.US, "1 MB probe: %.1f MB/s in %d ms", mbps, ms)
            } else {
                "Speed probe failed (server unreachable)"
            }
            _uiState.update { it.copy(isRunningSpeedProbe = false, speedProbeSummary = summary) }
        }
    }
}
