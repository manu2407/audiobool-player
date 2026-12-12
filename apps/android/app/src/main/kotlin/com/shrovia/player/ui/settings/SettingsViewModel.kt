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
    val enabledPluginIds: Set<String> = emptySet(),
    /** Kestrel streaming server pairing. */
    val kestrelEndpoint: String = KestrelPlugin.DEFAULT_ENDPOINT,
    val kestrelApiKey: String = KestrelPlugin.DEFAULT_API_KEY,
    val kestrelTailscaleShortcut: String = KestrelPlugin.DEFAULT_ENDPOINT,
    val defaultLibraryTab: String = "All",
    val onboardingLoaded: Boolean = false,
    val onboardingCompleted: Boolean = true,
    val kestrelTestResult: PluginTestResult = PluginTestResult(),
    val updateDialogInfo: KestrelPlugin.KestrelAppVersion? = null,
    val updateStatusMessage: String? = null,
    val offlineDownloads: List<OfflineDownloadItem> = emptyList(),
    val streamCacheCapMb: Int = KestrelKeys.DEFAULT_STREAM_CACHE_CAP_MB,
    val streamCacheUsedMb: Long = 0L,
    val streamDeliveryMode: com.shrovia.player.kestrel.StreamDeliveryMode =
        com.shrovia.player.kestrel.StreamDeliveryMode.SEGMENTED_30M,
    val kestrelAdvancedUi: Boolean = false,
    val audioOffloadEnabled: Boolean = true,
    val bedtimeGuardMinutes: Int = 0,
    val activeRouteSnapshot: ActiveRouteSnapshot = ActiveRouteSnapshot(),
    val speedometerSnapshot: SpeedometerSnapshot = SpeedometerSnapshot(),
    val offloadSnapshot: OffloadSnapshot = OffloadSnapshot(),
    val diagnosticsSnapshot: StreamingDiagnosticsSnapshot = StreamingDiagnosticsSnapshot(),
    val routeProbes: List<RouteProbeResult> = emptyList(),
    val isProbingRoutes: Boolean = false,
    val isRunningSpeedProbe: Boolean = false,
    val speedProbeSummary: String? = null
)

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
            _uiState.update { it.copy(offlineDownloads = items) }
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
        _uiState.update { it.copy(defaultLibraryTab = tab) }
        viewModelScope.launch {
            playbackStore.setSetting("default_library_tab", tab)
        }
    }

    private fun loadSettings() {
        viewModelScope.launch {
            // Single batched JNI round-trip instead of N individual getSetting calls.
            val all = playbackStore.getAllSettings()
            suspend fun readKey(key: String): String? =
                if (all.isNotEmpty() || key in all) all[key] else playbackStore.getSetting(key)

            val theme = readKey("theme_preset")
            val rewind = readKey("rewind_ms")?.toLongOrNull() ?: 15000L
            val marks = readKey("show_chapter_marks")?.toBooleanStrictOrNull() ?: false
            val speed = readKey("playback_speed")?.toFloatOrNull()
                ?: readKey("default_speed")?.toFloatOrNull()
                ?: 1.0f
            val skipDefault = readKey("skip_silence")?.toBooleanStrictOrNull() ?: false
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
            val defaultTab = readKey("default_library_tab") ?: "All"
            val onboardingDone = readKey("onboarding_completed") == "true"
            val cacheCapMb = readKey(KestrelKeys.STREAM_CACHE_CAP_MB_KEY)?.toIntOrNull()
                ?: KestrelKeys.DEFAULT_STREAM_CACHE_CAP_MB
            val deliveryMode = KestrelKeys.parseDeliveryMode(readKey(KestrelKeys.STREAM_DELIVERY_MODE_KEY))
            val kestrelAdvanced = readKey(KestrelKeys.KESTREL_ADVANCED_UI_KEY)?.toBooleanStrictOrNull() ?: false
            val offloadEnabled = readKey(KestrelKeys.AUDIO_OFFLOAD_ENABLED_KEY)?.toBooleanStrictOrNull() ?: true
            val bedtimeMins = readKey(KestrelKeys.BEDTIME_GUARD_MINUTES_KEY)?.toIntOrNull() ?: 0

            PlaybackService.userOffloadPreference = offloadEnabled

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
                    enabledPluginIds = enabledPlugins,
                    kestrelEndpoint = kestrelEndpoint,
                    kestrelApiKey = kestrelApiKey,
                    kestrelTailscaleShortcut = kestrelTailscaleShortcut,
                    defaultLibraryTab = defaultTab,
                    onboardingLoaded = true,
                    onboardingCompleted = onboardingDone,
                    streamCacheCapMb = cacheCapMb,
                    streamDeliveryMode = deliveryMode,
                    kestrelAdvancedUi = kestrelAdvanced,
                    audioOffloadEnabled = offloadEnabled,
                    bedtimeGuardMinutes = bedtimeMins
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
        _uiState.update { it.copy(kestrelEndpoint = endpoint) }
        viewModelScope.launch {
            playbackStore.setSetting(KestrelKeys.KESTREL_ENDPOINT_KEY, endpoint)
        }
    }

    fun saveKestrelTailscaleShortcut(endpoint: String = _uiState.value.kestrelEndpoint) {
        val normalized = endpoint.trim().trimEnd('/')
        if (normalized.isBlank()) return
        _uiState.update { it.copy(kestrelTailscaleShortcut = normalized, kestrelEndpoint = normalized) }
        viewModelScope.launch {
            playbackStore.setSetting(KestrelKeys.KESTREL_TAILSCALE_SHORTCUT_KEY, normalized)
            playbackStore.setSetting(KestrelKeys.KESTREL_ENDPOINT_KEY, normalized)
        }
    }

    fun onKestrelApiKeyChanged(key: String) {
        _uiState.update { it.copy(kestrelApiKey = key) }
        viewModelScope.launch {
            playbackStore.setSetting(KestrelKeys.KESTREL_API_KEY_KEY, key)
        }
    }

    fun testKestrelConnection(
        endpoint: String = _uiState.value.kestrelEndpoint,
        apiKey: String = _uiState.value.kestrelApiKey
    ) {
        _uiState.update { it.copy(kestrelTestResult = PluginTestResult(TestStatus.TESTING, "Connecting...")) }
        viewModelScope.launch(Dispatchers.IO) {
            val client = com.shrovia.player.ShroviaApp.getOrCreateHttpClient().newBuilder()
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(4, TimeUnit.SECONDS)
                .build()
            val result = KestrelPlugin.testConnection(client, endpoint, apiKey)
            _uiState.update { it.copy(kestrelTestResult = result) }
            if (result.status == TestStatus.SUCCESS) {
                playbackStore.setSetting(KestrelKeys.KESTREL_ENDPOINT_KEY, endpoint)
                playbackStore.setSetting(KestrelKeys.KESTREL_API_KEY_KEY, apiKey)
                val normalized = endpoint.trim().trimEnd('/')
                if (normalized.contains("100.") || normalized.contains(".ts.net")) {
                    _uiState.update { it.copy(kestrelTailscaleShortcut = normalized) }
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
        _uiState.update { it.copy(streamCacheCapMb = capMb) }
        cacheManager?.updateMaxCapMb(capMb)
        viewModelScope.launch {
            playbackStore.setSetting(KestrelKeys.STREAM_CACHE_CAP_MB_KEY, capMb.toString())
            cacheManager?.refreshUsageSnapshot()?.let { bytes ->
                _uiState.update { it.copy(streamCacheUsedMb = bytes / (1024L * 1024L)) }
            }
        }
    }

    fun refreshCacheUsage(cacheManager: ChapterCacheManager?) {
        val bytes = cacheManager?.refreshUsageSnapshot() ?: return
        _uiState.update { it.copy(streamCacheUsedMb = bytes / (1024L * 1024L)) }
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
        _uiState.update { it.copy(streamDeliveryMode = mode) }
        cacheManager?.setDeliveryMode(mode)
        viewModelScope.launch {
            playbackStore.setSetting(KestrelKeys.STREAM_DELIVERY_MODE_KEY, mode.name)
        }
    }

    fun onKestrelAdvancedUiChanged(enabled: Boolean) {
        _uiState.update { it.copy(kestrelAdvancedUi = enabled) }
        viewModelScope.launch {
            playbackStore.setSetting(KestrelKeys.KESTREL_ADVANCED_UI_KEY, enabled.toString())
        }
    }

    fun onAudioOffloadChanged(enabled: Boolean) {
        _uiState.update { it.copy(audioOffloadEnabled = enabled) }
        PlaybackService.userOffloadPreference = enabled
        PlayerRef.onRefreshOffloadPolicy?.invoke()
        viewModelScope.launch {
            playbackStore.setSetting(KestrelKeys.AUDIO_OFFLOAD_ENABLED_KEY, enabled.toString())
        }
    }

    fun onBedtimeGuardChanged(minutes: Int) {
        _uiState.update { it.copy(bedtimeGuardMinutes = minutes) }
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
