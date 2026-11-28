package com.shrovia.player.playback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shrovia.player.kestrel.KestrelKeys
import com.shrovia.player.kestrel.KestrelPlayheadMath
import com.shrovia.player.kestrel.KestrelPlugin
import com.shrovia.player.model.*
import com.shrovia.player.playback.AudioEngine
import com.shrovia.player.repository.ShroviaRepository
import com.shrovia.player.util.StoragePathResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Per-book EQ preset memory — design choice documented here.
 *
 * WHY PlayerController (not AudioEngine) owns per-book EQ:
 * - PlayerController already owns per-book lifecycle (loadBook, currentBook)
 *   and per-book persistence for speed/position via repository.
 * - AudioEngine is a hardware effect singleton: its single responsibility is
 *   applying EQ curves to the audio session and persisting the *global*
 *   preset (audio_eq_preset / audio_eq_bands). Making it aware of bookIds
 *   would couple audio effects to library domain.
 * - Therefore per-book EQ is orchestrated here: on loadBook we read
 *   eq_preset_<bookId> / eq_bands_<bookId> via repository.getSetting and
 *   transiently apply to AudioEngine (overriding global). Saving per-book
 *   also happens here when the user enables "Remember for this book".
 * - AudioEngine stays the mechanism (apply), PlayerController is the policy
 *   (when/which book). EqualizerScreen drives the toggle UI and delegates
 *   persistence to this controller when isPro.
 */

@OptIn(kotlinx.coroutines.FlowPreview::class)
class PlayerController(
    private val repository: ShroviaRepository,
    private val playbackManager: PlaybackManager,
    private val context: Context? = null
) : ViewModel() {

    companion object {
        private const val DEFAULT_REWIND_MS = 15000L
        private const val SETTING_PLAYBACK_SPEED = "playback_speed"
        private const val SETTING_SKIP_SILENCE = "skip_silence"
        private const val SETTING_REWIND_MS = "rewind_ms"
        private const val SETTING_SHOW_CHAPTER_MARKS = "show_chapter_marks"
        private const val COMPLETION_WINDOW_MS = 2000L
        private const val STALL_WATCHDOG_MS = 15_000L
        private const val STALL_REWIND_MS = 4_000L
        private const val STALL_COOLDOWN_MS = 30_000L
        // Per-book EQ keys: "eq_preset_<bookId>" stores EqPreset.name, "eq_bands_<bookId>" stores csv int levels.
        // Global keys remain "audio_eq_preset" / "audio_eq_bands" in AudioEngine; per-book overrides global on load.
        const val EQ_PRESET_PREFIX = "eq_preset_"
        const val EQ_BANDS_PREFIX = "eq_bands_"
        // Per-book overrides follow the same pattern. Trailing underscores keep
        // per-book keys disjoint from the globals ("skip_silence" vs "skip_silence_<id>").
        // Rule: Settings UI writes globals only; player UI writes per-book only.
        // Resolution everywhere is per-book ?? global ?? default.
        const val SKIP_SILENCE_BOOK_PREFIX = "skip_silence_"
        const val BOOK_SPEED_PREFIX = "book_speed_"
        private const val SETTING_EQ_PRESET_GLOBAL = "audio_eq_preset"
        private const val SETTING_EQ_BANDS_GLOBAL = "audio_eq_bands"
        // Finished-book archive (features.md Storage P1): visible BookPlayer/DataStatics/
        // folder inside the library root — cover snapshots + append-only metadata index.
        private const val ARCHIVE_ROOT_DIR = "BookPlayer/DataStatics"
        private const val ARCHIVE_COVERS_DIR = "covers"
        private const val ARCHIVE_INDEX_FILE = "archive.jsonl"
        private val archiveJson = Json { ignoreUnknownKeys = true }
    }

    /** Deep-link target from Settings (Sleep Timer / Bookmarks rows). */
    enum class PlayerSheetRequest { None, Sleep, Bookmarks }

    private val _sheetRequest = MutableStateFlow(PlayerSheetRequest.None)
    val sheetRequest = _sheetRequest.asStateFlow()

    fun requestSheet(request: PlayerSheetRequest) {
        _sheetRequest.value = request
    }

    fun consumeSheetRequest() {
        _sheetRequest.value = PlayerSheetRequest.None
    }

    private val _currentBook = MutableStateFlow<BookSummary?>(null)
    val currentBook = _currentBook.asStateFlow()

    private val _chapters = MutableStateFlow<List<Chapter>>(emptyList())
    val chapters = _chapters.asStateFlow()

    private val _showChapterMarks = MutableStateFlow(false)
    val showChapterMarks: StateFlow<Boolean> = _showChapterMarks.asStateFlow()

    private val _bookmarks = MutableStateFlow<List<Bookmark>>(emptyList())
    val bookmarks = _bookmarks.asStateFlow()

    private val _trackOffsetMs = MutableStateFlow(0L)
    private val _totalBookDurationMs = MutableStateFlow(0L)

    val playbackState: StateFlow<PlaybackState> = combine(
        playbackManager.state,
        _trackOffsetMs,
        _totalBookDurationMs
    ) { raw, offset, totalDur ->
        raw.copy(
            positionMs = (offset + raw.positionMs).coerceAtLeast(0L),
            durationMs = if (totalDur > 0L) totalDur else raw.durationMs
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, playbackManager.state.value)

    // Completion detection — one-shot per book: position ≥ duration − 2s
    private val completedBookIds = mutableSetOf<String>()
    private val _completedBook = MutableStateFlow<BookSummary?>(null)
    val completedBook: StateFlow<BookSummary?> = _completedBook.asStateFlow()

    val currentChapter = combine(playbackState, _chapters) { state, chapters ->
        chapters.find { it.start_ms <= state.positionMs && it.end_ms > state.positionMs }
            ?: chapters.lastOrNull { it.start_ms <= state.positionMs }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val sleepTimer = SleepTimer(
        context = context,
        onTimerExpired = {
            playbackManager.pause()
            savePosition(playbackState.value.positionMs)
            context?.let { com.shrovia.player.widget.ShroviaWidgetProvider.triggerUpdate(it) }
        },
        setVolume = { playbackManager.setVolume(it) }
    )
    val sleepTimerMode = sleepTimer.mode
    val sleepTimerRemaining = sleepTimer.remainingMs
    val shakeToSnoozeEnabled = sleepTimer.shakeToSnoozeEnabled

    fun setShakeToSnooze(enabled: Boolean) {
        sleepTimer.setShakeToSnoozeEnabled(enabled)
    }

    fun snoozeSleepTimer() {
        sleepTimer.snooze()
    }

    private var loadJob: Job? = null

    // Per-book EQ: whether current book has an override; default off. Pro-gated in UI.
    private val _perBookEqEnabled = MutableStateFlow(false)
    val perBookEqEnabled: StateFlow<Boolean> = _perBookEqEnabled.asStateFlow()
    // isPro gate for per-book saves — set from UI (EqualizerScreen) where entitlement is known.
    private var isProForPerBook: Boolean = true

    private val kestrelClient = com.shrovia.player.ShroviaApp.getOrCreateHttpClient()
    private var currentKestrelTracks: List<KestrelPlugin.KestrelTrack> = emptyList()
    private var currentTrackIndex: Int = 0
    private var stallWatchdogJob: Job? = null
    private var lastProgressSignature: String = ""
    private var bufferingStalled: Boolean = false
    private var lastAutoRecoveryAtMs: Long = 0L
    private var recoverJob: Job? = null
    private var cachedArtworkKey: String? = null
    private var cachedArtworkBytes: ByteArray? = null

    init {
        PlayerRef.onJumpChapter = { direction ->
            jumpToChapter(direction)
        }
        PlayerRef.onTrackEnded = {
            handleTrackEnded()
        }
        PlayerRef.onNetworkRestored = {
            onNetworkRestored()
        }
        PlayerRef.onEndpointRecoverRequested = {
            recoverWithAlternateEndpoint()
        }
        PlayerRef.onRangeErrorRecover = {
            recoverFromRangeError()
        }

        viewModelScope.launch {
            val saved = repository.getSetting(SETTING_SHOW_CHAPTER_MARKS)
            _showChapterMarks.value = saved?.toBooleanStrictOrNull() ?: false
        }

        // Periodic persistence while playing and READY (prevents saving 0ms during transient buffering).
        playbackState
            .filter {
                it.isPlaying &&
                    it.playerState == androidx.media3.common.Player.STATE_READY &&
                    it.positionMs > 0L
            }
            .map { it.positionMs }
            .distinctUntilChanged()
            .sample(2000)
            .onEach { position ->
                savePosition(position)
            }
            .launchIn(viewModelScope)

        // Silent-stall watchdog: only triggers if playback is wanted (playWhenReady),
        // Media3 stays in STATE_BUFFERING for > 15s with zero position AND buffer progress,
        // and respects a 30s cooldown so slow Tailscale seeks are never reload-looped.
        playbackState
            .onEach { st ->
                val book = _currentBook.value
                val isWantedBuffering = st.playWhenReady &&
                    st.playerState == androidx.media3.common.Player.STATE_BUFFERING &&
                    st.error == null
                val sig = "${st.positionMs}:${st.bufferedPositionMs}"
                if (!isWantedBuffering || book == null) {
                    bufferingStalled = false
                    lastProgressSignature = sig
                    stallWatchdogJob?.cancel()
                    stallWatchdogJob = null
                    return@onEach
                }
                if (sig != lastProgressSignature || stallWatchdogJob == null) {
                    lastProgressSignature = sig
                    bufferingStalled = false
                    stallWatchdogJob?.cancel()
                    stallWatchdogJob = viewModelScope.launch {
                        delay(STALL_WATCHDOG_MS)
                        val cur = playbackState.value
                        val curSig = "${cur.positionMs}:${cur.bufferedPositionMs}"
                        if (cur.playWhenReady &&
                            cur.playerState == androidx.media3.common.Player.STATE_BUFFERING &&
                            curSig == lastProgressSignature &&
                            cur.error == null
                        ) {
                            bufferingStalled = true
                            val now = android.os.SystemClock.elapsedRealtime()
                            val activeBook = _currentBook.value
                            if (activeBook != null &&
                                now - lastAutoRecoveryAtMs >= STALL_COOLDOWN_MS &&
                                isStreamingKestrelBook(activeBook) &&
                                probeKestrelHealth()
                            ) {
                                lastAutoRecoveryAtMs = now
                                recoverFromStall()
                            }
                        }
                    }
                }
            }
            .launchIn(viewModelScope)

        // Completion detection: fires "Finished — free X MB?" once per book.
        // One-shot via completedBookIds Set; observed on every playbackState emission.
        playbackState
            .onEach { state ->
                val book = _currentBook.value ?: return@onEach
                val duration = state.durationMs
                val position = state.positionMs
                if (duration <= COMPLETION_WINDOW_MS) return@onEach
                if (position <= 0L) return@onEach
                if (book.book_id in completedBookIds) return@onEach
                if (position >= duration - COMPLETION_WINDOW_MS) {
                    completedBookIds.add(book.book_id)
                    _completedBook.value = book
                    val sizeMb = book.file_size / (1024 * 1024)
                    android.util.Log.d(
                        "Completion",
                        "Finished '${book.title}' — free $sizeMb MB? (position=$position duration=$duration)"
                    )
                    // Best-effort archive snapshot; guarded internally so it can
                    // never break playback or the completion prompt.
                    viewModelScope.launch { snapshotFinishedBookArchive(book) }
                }
            }
            .launchIn(viewModelScope)

        // Restore global listening preferences.
        viewModelScope.launch {
            repository.getSetting(SETTING_PLAYBACK_SPEED)?.toFloatOrNull()?.let { speed ->
                if (speed > 0f) playbackManager.setSpeed(speed)
            }
            repository.getSetting(SETTING_SKIP_SILENCE)?.toBooleanStrictOrNull()?.let { skip ->
                playbackManager.setSkipSilence(skip)
            }
        }

        // Per-book EQ: auto-save to eq_preset_<bookId> / eq_bands_<bookId> when toggle enabled and Pro.
        // Uses AudioEngine.state as source of truth; repository.setSetting persists the CSV bands.
        viewModelScope.launch {
            AudioEngine.state.collect { state ->
                val book = _currentBook.value ?: return@collect
                if (!_perBookEqEnabled.value) return@collect
                if (!isProForPerBook) return@collect
                // Persist per-book mapping keyed by bookId via repository.setSetting (existing KV)
                repository.setSetting(EQ_PRESET_PREFIX + book.book_id, state.eqPreset.name)
                repository.setSetting(EQ_BANDS_PREFIX + book.book_id, state.eqBands.joinToString(","))
            }
        }
    }

    /** Called from UI to keep per-book gating in sync with entitlement. */
    fun setPerBookPro(isPro: Boolean) {
        isProForPerBook = isPro
    }

    /** Toggle "Remember for this book" — Pro-gated. When on, saves current EQ to per-book keys; when off, clears them. */
    fun setPerBookEqEnabled(enabled: Boolean, isPro: Boolean = isProForPerBook) {
        if (!isPro) return
        isProForPerBook = isPro
        val book = _currentBook.value ?: return
        viewModelScope.launch {
            _perBookEqEnabled.value = enabled
            if (enabled) {
                val state = AudioEngine.state.value
                // save per-book mapping keyed by bookId
                repository.setSetting(EQ_PRESET_PREFIX + book.book_id, state.eqPreset.name)
                repository.setSetting(EQ_BANDS_PREFIX + book.book_id, state.eqBands.joinToString(","))
            } else {
                // clear per-book keys — empty string treated as absent on next load
                repository.setSetting(EQ_PRESET_PREFIX + book.book_id, "")
                repository.setSetting(EQ_BANDS_PREFIX + book.book_id, "")
                // Fall back to global preset immediately
                restoreGlobalEq()
            }
        }
    }

    private suspend fun restoreGlobalEq() {
        val presetStr = repository.getSetting(SETTING_EQ_PRESET_GLOBAL) ?: AudioEngine.EqPreset.Flat.name
        val preset = try { AudioEngine.EqPreset.valueOf(presetStr) } catch (_: Exception) { AudioEngine.EqPreset.Flat }
        AudioEngine.setEqPreset(preset)
        if (preset == AudioEngine.EqPreset.Custom) {
            val bandsStr = repository.getSetting(SETTING_EQ_BANDS_GLOBAL)
            bandsStr?.split(",")?.mapNotNull { it.trim().toIntOrNull() }?.forEachIndexed { idx, lvl ->
                AudioEngine.setEqBand(idx, lvl)
            }
        }
    }

    fun loadBook(
        book: BookSummary,
        smartRewindOverrideMs: Long? = null,
        autoPlay: Boolean = false
    ) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val tapMs = android.os.SystemClock.elapsedRealtime()
            android.util.Log.d("LoadPerf", "tap: loadBook(${book.title})")
            _currentBook.value = book
            // Per-book EQ: read eq_preset_<bookId> / eq_bands_<bookId> via repository.getSetting and apply to AudioEngine,
            // overriding global preset. If no per-book value, fall back to global. Pro-gated save, but apply reads existing.
            launch {
                val perPreset = repository.getSetting(EQ_PRESET_PREFIX + book.book_id)
                val perBands = repository.getSetting(EQ_BANDS_PREFIX + book.book_id)
                val hasPerBook = !perPreset.isNullOrEmpty() || !perBands.isNullOrEmpty()
                _perBookEqEnabled.value = hasPerBook && isProForPerBook
                if (hasPerBook && isProForPerBook) {
                    // Snapshot global before transient override so we can restore KV after AudioEngine's async persist.
                    val globalPresetSnap = repository.getSetting(SETTING_EQ_PRESET_GLOBAL)
                    val globalBandsSnap = repository.getSetting(SETTING_EQ_BANDS_GLOBAL)
                    if (!perPreset.isNullOrEmpty()) {
                        try { AudioEngine.setEqPreset(AudioEngine.EqPreset.valueOf(perPreset)) } catch (_: Exception) {}
                    } else if (!perBands.isNullOrEmpty()) {
                        // Bands without preset implies Custom
                        AudioEngine.setEqPreset(AudioEngine.EqPreset.Custom)
                    }
                    if (!perBands.isNullOrEmpty()) {
                        val bands = perBands.split(",").mapNotNull { it.trim().toIntOrNull() }
                        bands.forEachIndexed { idx, lvl -> AudioEngine.setEqBand(idx, lvl) }
                    }
                    // Restore global KV after AudioEngine's setEqPreset/setEqBand async writes (which target global keys).
                    kotlinx.coroutines.delay(250)
                    if (globalPresetSnap != null) repository.setSetting(SETTING_EQ_PRESET_GLOBAL, globalPresetSnap)
                    else repository.setSetting(SETTING_EQ_PRESET_GLOBAL, AudioEngine.EqPreset.Flat.name)
                    if (globalBandsSnap != null) repository.setSetting(SETTING_EQ_BANDS_GLOBAL, globalBandsSnap)
                    else repository.setSetting(SETTING_EQ_BANDS_GLOBAL, "")
                } else {
                    // No per-book value or not Pro — fall back to global.
                    if (!hasPerBook) _perBookEqEnabled.value = false
                    restoreGlobalEq()
                }
            }
            _chapters.value = emptyList()
            _bookmarks.value = emptyList()

            launch {
                val chaptersDeferred = async { repository.fetchChapters(book.book_id) }
                val bookmarksDeferred = async { repository.fetchBookmarks(book.book_id) }
                _chapters.value = chaptersDeferred.await()
                _bookmarks.value = bookmarksDeferred.await()
            }

            // Notification/lockscreen artwork: downscaled JPEG bytes carried inline.
            // URI-only art never reaches some surfaces (private files), while
            // artworkData is embedded in the session metadata everywhere.
            val artworkData = loadArtworkData(book.cover_art_path)

            // ONE native round trip replaces three sequential JNI calls
            // (rewind setting → resume lookup → per-book speed). Served from
            // the in-memory cache whenever the library screen prefetched it.
            val cached = PlaybackPrepCache.get(book.book_id)
            val prepared = cached ?: repository.preparePlayback(book.book_id, SETTING_REWIND_MS, DEFAULT_REWIND_MS)
            prepared?.let { PlaybackPrepCache.put(book.book_id, it) }

            // Multi-track or single-track Kestrel audiobook support
            currentKestrelTracks = emptyList()
            currentTrackIndex = 0
            _trackOffsetMs.value = 0L
            _totalBookDurationMs.value = 0L
            val initialResume = if (smartRewindOverrideMs != null) {
                val baseSaved = prepared?.saved_position_ms
                    ?: playbackState.value.positionMs.takeIf { it > 0L }
                    ?: 0L
                (baseSaved - smartRewindOverrideMs).coerceAtLeast(0L)
            } else {
                prepared?.resume_position_ms ?: 0L
            }
            var effectiveUri = book.file_path
            var effectiveStartPos = initialResume

            val isKestrel = book.book_id.startsWith("kestrel-")
            var kestrelEndpoint = if (isKestrel) {
                repository.resolveFastestKestrelEndpoint() ?: resolveKestrelEndpoint()
            } else ""
            val kestrelToken = if (isKestrel) {
                repository.getSetting(KestrelKeys.KESTREL_API_KEY_KEY) ?: KestrelPlugin.DEFAULT_API_KEY
            } else ""

            if (isKestrel) {
                val realId = book.book_id.removePrefix("kestrel-")
                val downloadRecord = repository.getBookDownload(book.book_id)
                val tracks: List<KestrelPlugin.KestrelTrack> = if (downloadRecord != null && downloadRecord.tracks_json.isNotBlank()) {
                    try {
                        archiveJson.decodeFromString<List<KestrelPlugin.KestrelTrack>>(downloadRecord.tracks_json)
                    } catch (_: Exception) {
                        emptyList()
                    }
                } else {
                    var res = withContext(Dispatchers.IO) {
                        KestrelPlugin.fetchTracksResult(kestrelClient, kestrelEndpoint, kestrelToken, realId)
                    }
                    if (res !is KestrelPlugin.KestrelTracksResult.Success) {
                        // Re-race endpoints (e.g. LAN <-> Tailscale switched) before failing track resolution.
                        val alternate = repository.resolveFastestKestrelEndpoint(forceReprobe = true)
                        if (!alternate.isNullOrBlank()) {
                            kestrelEndpoint = alternate
                            res = withContext(Dispatchers.IO) {
                                KestrelPlugin.fetchTracksResult(kestrelClient, kestrelEndpoint, kestrelToken, realId)
                            }
                        }
                    }
                    when (res) {
                        is KestrelPlugin.KestrelTracksResult.Success -> res.tracks
                        is KestrelPlugin.KestrelTracksResult.HttpError -> {
                            playbackManager.surfaceExternalError(res.message)
                            return@launch
                        }
                        is KestrelPlugin.KestrelTracksResult.NetworkError -> {
                            playbackManager.surfaceExternalError(res.message)
                            return@launch
                        }
                    }
                }
                if (tracks.size > 1) {
                    currentKestrelTracks = tracks
                    val (trackIdx, offsetMs) = KestrelPlayheadMath.resolveGlobalPosition(tracks, initialResume)
                    currentTrackIndex = trackIdx
                    _trackOffsetMs.value = KestrelPlayheadMath.getAccumulatedMs(tracks, trackIdx)
                    _totalBookDurationMs.value = KestrelPlayheadMath.getTotalDurationMs(tracks).takeIf { it > 0L } ?: book.duration_ms
                    effectiveStartPos = offsetMs
                    effectiveUri = resolveKestrelTrackUri(realId, trackIdx, book.format, kestrelEndpoint, kestrelToken)
                } else {
                    currentTrackIndex = 0
                    effectiveUri = resolveKestrelTrackUri(realId, 0, book.format, kestrelEndpoint, kestrelToken)
                }
            }

            val effectiveSpeed = prepared?.playback_speed?.toFloat()?.takeIf { it > 0f }
                ?: playbackState.value.speed
            NetworkSpeedometer.configureStream(
                isLocalFile = !(effectiveUri.startsWith("http://") || effectiveUri.startsWith("https://")),
                bitrateKbps = book.bitrate_kbps,
                speed = effectiveSpeed
            )

            val effectiveArtworkUri = if (isKestrel) {
                val realId = book.book_id.removePrefix("kestrel-")
                Uri.parse(KestrelPlugin.buildCoverUrl(kestrelEndpoint, realId, kestrelToken))
            } else {
                book.cover_art_path?.let {
                    if (it.startsWith("http://") || it.startsWith("https://")) Uri.parse(it) else Uri.fromFile(File(it))
                }
            }

            if (prepared != null) {
                if (cached == null) {
                    android.util.Log.d(
                        "LoadPerf",
                        "metadata+resume done in ${android.os.SystemClock.elapsedRealtime() - tapMs} ms — handing to player"
                    )
                } else {
                    android.util.Log.d("LoadPerf", "metadata+resume served from cache")
                }
                val savedSpeed = prepared.playback_speed?.toFloat()?.takeIf { it > 0f }
                if (savedSpeed != null && abs(savedSpeed - playbackState.value.speed) > 0.01f) {
                    playbackManager.setSpeed(savedSpeed)
                }
                // Skip silence is a live engine flag (not position-critical like speed/
                // resume), so it resolves off the tap-to-play path: per-book ?? global.
                // Guarded to the loaded book so a fast book-switch can't apply stale state.
                val skipBookId = book.book_id
                viewModelScope.launch {
                    val effective = effectiveSkipSilence(skipBookId)
                    if (_currentBook.value?.book_id == skipBookId) {
                        playbackManager.setSkipSilence(effective)
                    }
                }
                playbackManager.loadMediaItem(
                    uri = effectiveUri,
                    title = book.title,
                    artist = book.author,
                    startPositionMs = effectiveStartPos,
                    artworkUri = effectiveArtworkUri,
                    artworkData = artworkData,
                    album = book.album,
                    autoPlay = autoPlay
                )
                launch {
                    repository.savePlaybackState(book.book_id, initialResume, book.duration_ms)
                }
            } else {
                // Native path unavailable: legacy fallback so playback never blocks.
                val rewindMs = smartRewindOverrideMs
                    ?: repository.getSetting(SETTING_REWIND_MS)?.toLongOrNull()
                    ?: DEFAULT_REWIND_MS
                val resume: PlaybackResume? = repository.resumePlayback(book.book_id, rewindMs)
                android.util.Log.d(
                    "LoadPerf",
                    "metadata+resume(fallback) done in ${android.os.SystemClock.elapsedRealtime() - tapMs} ms"
                )
                val initialPos = if (smartRewindOverrideMs != null) effectiveStartPos else (resume?.resume_position_ms ?: effectiveStartPos)
                playbackManager.loadMediaItem(
                    uri = effectiveUri,
                    title = book.title,
                    artist = book.author,
                    startPositionMs = initialPos,
                    artworkUri = effectiveArtworkUri,
                    artworkData = artworkData,
                    album = book.album,
                    autoPlay = autoPlay
                )
                launch {
                    repository.savePlaybackState(book.book_id, initialPos, book.duration_ms)
                }
            }
            context?.let { com.shrovia.player.widget.ShroviaWidgetProvider.triggerUpdate(it) }
        }
    }

    /** Cover art as ≤512px JPEG bytes, cached in-memory and fetched over [kestrelClient]. */
    private suspend fun loadArtworkData(coverPath: String?): ByteArray? = withContext(Dispatchers.IO) {
        try {
            if (coverPath.isNullOrBlank()) return@withContext null
            if (coverPath == cachedArtworkKey && cachedArtworkBytes != null) {
                return@withContext cachedArtworkBytes
            }
            val decoded = if (coverPath.startsWith("http://") || coverPath.startsWith("https://")) {
                try {
                    val coverClient = kestrelClient.newBuilder()
                        .connectTimeout(3, TimeUnit.SECONDS)
                        .readTimeout(4, TimeUnit.SECONDS)
                        .build()
                    val req = Request.Builder().url(coverPath).get().build()
                    coverClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use null
                        resp.body?.byteStream()?.use { stream ->
                            val bitmap = BitmapFactory.decodeStream(stream) ?: return@use null
                            val out = ByteArrayOutputStream()
                            bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
                            bitmap.recycle()
                            out.toByteArray().takeIf { it.isNotEmpty() }
                        }
                    }
                } catch (_: Exception) {
                    null
                }
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(coverPath, bounds)
                val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
                if (maxSide <= 0) return@withContext null
                var sample = 1
                while (maxSide / sample > 512) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                val bitmap = BitmapFactory.decodeFile(coverPath, opts) ?: return@withContext null
                val out = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
                bitmap.recycle()
                out.toByteArray().takeIf { it.isNotEmpty() }
            }
            if (decoded != null) {
                cachedArtworkKey = coverPath
                cachedArtworkBytes = decoded
            }
            decoded
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun resolveKestrelEndpoint(): String {
        val raw = repository.getSetting(KestrelKeys.KESTREL_ENDPOINT_KEY)
        return repository.getEffectiveKestrelEndpoint(raw)
    }

    private fun resolveKestrelTrackUri(realId: String, trackIdx: Int, format: String, endpoint: String, token: String): String {
        val localTrack = context?.let { ctx ->
            val downloadDir = File(ctx.filesDir, "downloads/kestrel/$realId")
            if (File(downloadDir, "complete.marker").exists()) {
                val f = File(downloadDir, "track_$trackIdx.$format")
                if (f.exists()) f.absolutePath else null
            } else null
        }
        return localTrack ?: KestrelPlugin.buildStreamUrl(endpoint, realId, trackIdx, token)
    }

    private fun handleTrackEnded() {
        val book = _currentBook.value ?: return
        if (currentKestrelTracks.size > 1 && currentTrackIndex + 1 < currentKestrelTracks.size) {
            currentTrackIndex++
            val globalPos = KestrelPlayheadMath.getAccumulatedMs(currentKestrelTracks, currentTrackIndex)
            _trackOffsetMs.value = globalPos
            viewModelScope.launch {
                val endpoint = resolveKestrelEndpoint()
                val token = repository.getSetting(KestrelKeys.KESTREL_API_KEY_KEY)
                    ?: KestrelPlugin.DEFAULT_API_KEY
                val realId = book.book_id.removePrefix("kestrel-")
                val trackUri = resolveKestrelTrackUri(realId, currentTrackIndex, book.format, endpoint, token)
                val artworkData = loadArtworkData(book.cover_art_path)
                playbackManager.loadMediaItem(
                    uri = trackUri,
                    title = book.title,
                    artist = book.author,
                    startPositionMs = 0L,
                    artworkUri = book.cover_art_path?.let {
                        if (it.startsWith("http://") || it.startsWith("https://")) Uri.parse(it) else Uri.fromFile(File(it))
                    },
                    artworkData = artworkData,
                    album = book.album,
                    autoPlay = true
                )
                savePosition(globalPos)
            }
        } else {
            _completedBook.value = book
        }
    }

    private fun savePosition(positionMs: Long) {
        val book = _currentBook.value ?: return
        if (positionMs <= 0) return
        val effectiveDuration = _totalBookDurationMs.value
            .takeIf { it > 0L }
            ?: playbackState.value.durationMs.coerceAtLeast(book.duration_ms)
        viewModelScope.launch {
            repository.savePlaybackState(book.book_id, positionMs, effectiveDuration)
            PlaybackPrepCache.invalidate(book.book_id)
            context?.let { com.shrovia.player.widget.ShroviaWidgetProvider.triggerUpdate(it) }
        }
    }

    fun onPlayPauseTapped() {
        val state = playbackState.value
        val stalled = state.error != null ||
            state.playerState == androidx.media3.common.Player.STATE_IDLE ||
            bufferingStalled
        if (stalled && _currentBook.value != null) {
            recoverFromStall()
        } else {
            togglePlayPause()
        }
    }

    fun togglePlayPause() {
        if (playbackState.value.isPlaying) {
            playbackManager.pause()
            savePosition(playbackState.value.positionMs)
        } else {
            playbackManager.play()
        }
        context?.let { com.shrovia.player.widget.ShroviaWidgetProvider.triggerUpdate(it) }
    }

    fun seek(positionMs: Long) {
        val book = _currentBook.value
        if (book?.book_id?.startsWith("kestrel-") == true && currentKestrelTracks.size > 1) {
            val (targetTrack, targetOffset) = KestrelPlayheadMath.resolveGlobalPosition(currentKestrelTracks, positionMs)
            if (targetTrack == currentTrackIndex) {
                playbackManager.seekTo(targetOffset)
            } else {
                currentTrackIndex = targetTrack
                _trackOffsetMs.value = KestrelPlayheadMath.getAccumulatedMs(currentKestrelTracks, targetTrack)
                viewModelScope.launch {
                    val endpoint = resolveKestrelEndpoint()
                    val token = repository.getSetting(KestrelKeys.KESTREL_API_KEY_KEY)
                        ?: KestrelPlugin.DEFAULT_API_KEY
                    val realId = book.book_id.removePrefix("kestrel-")
                    val trackUri = resolveKestrelTrackUri(realId, targetTrack, book.format, endpoint, token)
                    val artworkData = loadArtworkData(book.cover_art_path)
                    playbackManager.loadMediaItem(
                        uri = trackUri,
                        title = book.title,
                        artist = book.author,
                        startPositionMs = targetOffset,
                        artworkUri = book.cover_art_path?.let {
                            if (it.startsWith("http://") || it.startsWith("https://")) Uri.parse(it) else Uri.fromFile(File(it))
                        },
                        artworkData = artworkData,
                        album = book.album,
                        autoPlay = playbackState.value.isPlaying
                    )
                }
            }
        } else {
            playbackManager.seekTo(positionMs)
        }
    }

    fun skipBy(seconds: Int) {
        val current = playbackState.value.positionMs
        seek((current + seconds * 1000).coerceAtLeast(0))
    }

    fun jumpToChapter(direction: Int) {
        val list = _chapters.value
        if (list.isEmpty()) {
            // No chapter map available: fall back to a coarse time skip.
            skipBy(direction * 60)
            return
        }
        val position = playbackState.value.positionMs
        val index = list.indexOfFirst { it.start_ms <= position && it.end_ms > position }
            .takeIf { it >= 0 } ?: (list.indexOfLast { it.start_ms <= position })
        val target = (index + direction).coerceIn(0, list.size - 1)
        seek(list[target].start_ms)
    }

    /**
     * Player-layer speed: per-book ONLY. The global default is owned exclusively
     * by Settings (SettingsViewModel.onDefaultSpeedChanged) — this never touches
     * it, so changing speed mid-book can't silently rewrite the default.
     */
    fun setSpeedForBook(speed: Float) {
        playbackManager.setSpeed(speed)
        NetworkSpeedometer.updateSpeed(speed)
        val book = _currentBook.value ?: return
        viewModelScope.launch {
            repository.savePlaybackSpeed(book.book_id, speed.toDouble())
            _currentBook.value?.let { PlaybackPrepCache.invalidate(it.book_id) }
        }
    }

    /**
     * Single resolver for skip silence: per-book override ?? global default ?? off.
     * Both layers funnel through here, so writer and reader can never disagree
     * about precedence.
     */
    suspend fun effectiveSkipSilence(bookId: String): Boolean {
        repository.getSetting(SKIP_SILENCE_BOOK_PREFIX + bookId)?.toBooleanStrictOrNull()?.let { return it }
        return repository.getSetting(SETTING_SKIP_SILENCE)?.toBooleanStrictOrNull() ?: false
    }

    /**
     * Player-layer toggle: per-book ONLY. Applies live immediately.
     * With no book loaded there is nothing to scope to — flips live playback,
     * persists nothing.
     */
    fun setSkipSilenceForBook(enabled: Boolean) {
        playbackManager.setSkipSilence(enabled)
        val book = _currentBook.value ?: return
        viewModelScope.launch {
            repository.setSetting(SKIP_SILENCE_BOOK_PREFIX + book.book_id, enabled.toString())
        }
    }

    /**
     * Settings-layer default: global ONLY. Applies live only when the current
     * book carries no per-book override, so flipping the default never yanks
     * playback out from under an explicit per-book choice.
     */
    fun setDefaultSkipSilence(enabled: Boolean) {
        viewModelScope.launch {
            repository.setSetting(SETTING_SKIP_SILENCE, enabled.toString())
            val book = _currentBook.value
            if (book == null || repository.getSetting(SKIP_SILENCE_BOOK_PREFIX + book.book_id) == null) {
                playbackManager.setSkipSilence(enabled)
            }
        }
    }

    fun setShowChapterMarks(enabled: Boolean) {
        _showChapterMarks.value = enabled
        viewModelScope.launch {
            repository.setSetting(SETTING_SHOW_CHAPTER_MARKS, enabled.toString())
        }
    }

    fun clearError() {
        playbackManager.clearError()
    }

    private fun isStreamingKestrelBook(book: BookSummary): Boolean {
        if (!book.book_id.startsWith("kestrel-")) return false
        val realId = book.book_id.removePrefix("kestrel-")
        val downloaded = context?.let { ctx ->
            File(ctx.filesDir, "downloads/kestrel/$realId/complete.marker").exists()
        } ?: false
        return !downloaded
    }

    private suspend fun probeKestrelHealth(): Boolean = withContext(Dispatchers.IO) {
        val winner = repository.resolveFastestKestrelEndpoint()
        winner != null
    }

    private suspend fun recoverWithAlternateEndpoint(): Boolean {
        val book = _currentBook.value ?: return false
        if (!isStreamingKestrelBook(book)) return false
        if (loadJob?.isActive == true) return false
        val currentEp = resolveKestrelEndpoint()
        val better = repository.resolveFastestKestrelEndpoint(forceReprobe = true) ?: return false
        if (better == currentEp) return false
        val currentPos = playbackState.value.positionMs
        val effectiveDuration = _totalBookDurationMs.value
            .takeIf { it > 0L }
            ?: playbackState.value.durationMs.coerceAtLeast(book.duration_ms)
        if (currentPos > 0L) {
            repository.savePlaybackState(book.book_id, currentPos, effectiveDuration)
            PlaybackPrepCache.invalidate(book.book_id)
        }
        val latest = repository.books.value.find { it.book_id == book.book_id } ?: book
        loadBook(latest, smartRewindOverrideMs = STALL_REWIND_MS, autoPlay = true)
        return true
    }

    private fun recoverFromRangeError() {
        val book = _currentBook.value ?: return
        val dur = _totalBookDurationMs.value.takeIf { it > 0L } ?: book.duration_ms
        val curPos = playbackState.value.positionMs
        val safePos = if (dur > 5_000L) curPos.coerceIn(0L, dur - 5_000L) else 0L
        viewModelScope.launch {
            repository.savePlaybackState(book.book_id, safePos, dur)
            PlaybackPrepCache.invalidate(book.book_id)
            val latest = repository.books.value.find { it.book_id == book.book_id } ?: book
            loadBook(latest, smartRewindOverrideMs = 0L, autoPlay = true)
        }
    }

    private fun onNetworkRestored() {
        val book = _currentBook.value ?: return
        if (!isStreamingKestrelBook(book)) return
        val state = playbackState.value
        val needsRecovery = state.error != null ||
            state.playerState == androidx.media3.common.Player.STATE_IDLE ||
            bufferingStalled
        if (!needsRecovery) return
        if (recoverJob?.isActive == true) return
        recoverJob = viewModelScope.launch {
            if (probeKestrelHealth()) {
                recoverFromStall()
            }
        }
    }

    fun recoverFromStall() {
        val book = _currentBook.value ?: return
        if (loadJob?.isActive == true) return
        bufferingStalled = false
        playbackManager.clearError()
        val currentPos = playbackState.value.positionMs
        val effectiveDuration = _totalBookDurationMs.value
            .takeIf { it > 0L }
            ?: playbackState.value.durationMs.coerceAtLeast(book.duration_ms)
        viewModelScope.launch {
            if (currentPos > 0L) {
                repository.savePlaybackState(book.book_id, currentPos, effectiveDuration)
                PlaybackPrepCache.invalidate(book.book_id)
            }
            val latest = repository.books.value.find { it.book_id == book.book_id } ?: book
            loadBook(latest, smartRewindOverrideMs = STALL_REWIND_MS, autoPlay = true)
        }
    }

    fun retryCurrentBook() {
        recoverFromStall()
    }

    fun setSleepTimer(durationMs: Long) {
        sleepTimer.startCountdown(durationMs)
    }

    fun setSleepTimerEndOfChapter() {
        val chapter = currentChapter.value
        val remaining = chapter?.let { it.end_ms - playbackState.value.positionMs }
            ?.takeIf { it > 0 } ?: (playbackState.value.durationMs - playbackState.value.positionMs)
        sleepTimer.startEndOfChapter(remaining)
    }

    fun cancelSleepTimer() {
        sleepTimer.cancelTimer()
    }

    fun addBookmark(note: String? = null) {
        val book = _currentBook.value ?: return
        val position = playbackState.value.positionMs
        viewModelScope.launch {
            repository.addBookmark(book.book_id, position, note)
            _bookmarks.value = repository.fetchBookmarks(book.book_id)
        }
    }

    fun deleteBookmark(id: Long) {
        val book = _currentBook.value ?: return
        viewModelScope.launch {
            repository.deleteBookmark(id)
            _bookmarks.value = repository.fetchBookmarks(book.book_id)
        }
    }

    /**
     * Snapshots a finished book's cover + metadata into
     * `<libraryRoot>/BookPlayer/DataStatics/` (`covers/<fingerprint>.jpg` plus one
     * appended line in `archive.jsonl`).
     *
     * Best-effort by design: the library root may be missing (no folder picked),
     * the volume may be read-only/full, or the cover may be gone. Every step is
     * guarded so archive failures never break playback or completion UI.
     * Runs on Dispatchers.IO, fire-and-forget from the completion collector.
     */
    private suspend fun snapshotFinishedBookArchive(book: BookSummary) = withContext(Dispatchers.IO) {
        try {
            val rootPath = repository.getSelectedFolder()?.path ?: return@withContext
            val base = File(rootPath, ARCHIVE_ROOT_DIR)
            val coversDir = File(base, ARCHIVE_COVERS_DIR)
            if (!coversDir.exists() && !coversDir.mkdirs()) return@withContext
            // Fingerprints are hex from the scanner, but sanitize anyway so the
            // file name is always FAT-safe. Falls back to book_id when blank.
            val safeFingerprint = book.fingerprint.map { c ->
                if (c.isLetterOrDigit() || c == '-' || c == '_') c else '_'
            }.joinToString("").takeIf { it.isNotBlank() } ?: book.book_id
            try {
                val src = book.cover_art_path?.let { File(it) }
                val dest = File(coversDir, "$safeFingerprint.jpg")
                if (src != null && src.exists() && !dest.exists()) src.copyTo(dest)
            } catch (_: Exception) {
                // Cover snapshot is optional; metadata below still lands.
            }
            try {
                val index = File(base, ARCHIVE_INDEX_FILE)
                // archive.jsonl is an append-only log; skip when this fingerprint
                // is already indexed (e.g. user replayed the final seconds).
                val alreadyArchived = if (index.exists()) {
                    runCatching { index.readText().contains(safeFingerprint) }.getOrDefault(false)
                } else false
                if (!alreadyArchived) {
                    val entry = ArchivedBook(
                        book_id = book.book_id,
                        fingerprint = book.fingerprint,
                        title = book.title,
                        author = book.author,
                        narrator = book.narrator,
                        series = book.series,
                        duration_ms = book.duration_ms,
                        file_size = book.file_size,
                        format = book.format,
                        completed_at = System.currentTimeMillis()
                    )
                    index.appendText(archiveJson.encodeToString(ArchivedBook.serializer(), entry) + "\n")
                }
            } catch (_: Exception) {
                // Index write failed; cover snapshot (if any) still stands.
            }
        } catch (_: Throwable) {
            // Archive must never break playback.
        }
    }

    /** Consume the one-shot completion event after UI shows the Snackbar. */
    fun consumeCompleted() {
        _completedBook.value = null
    }

    /** Allow re-firing for this book on next replay (seek to start). */
    fun resetCompletion(bookId: String) {
        completedBookIds.remove(bookId)
        if (_completedBook.value?.book_id == bookId) _completedBook.value = null
    }

    /** Clear one-shot for current book — called when user seeks to start. */
    fun resetCompletionForCurrent() {
        _currentBook.value?.let { resetCompletion(it.book_id) }
    }

    suspend fun deleteFinishedBook(appContext: Context, book: BookSummary): Boolean {
        val targetContext = context ?: appContext
        val deleted = withContext(Dispatchers.IO) {
            var success = false
            try {
                val file = File(book.file_path)
                if (file.exists()) {
                    success = file.delete()
                }
            } catch (_: Throwable) {}

            if (!success) {
                try {
                    val treeUriStr = repository.getSetting("library_tree_uri")
                    if (treeUriStr != null) {
                        val treeUri = Uri.parse(treeUriStr)
                        val root = StoragePathResolver.resolveTreeUri(targetContext, treeUri)
                        if (root != null && book.file_path.startsWith(root)) {
                            val rel = book.file_path.removePrefix(root).trimStart('/')
                            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, "$rootDocId/$rel")
                            success = DocumentsContract.deleteDocument(targetContext.contentResolver, docUri)
                        }
                    }
                } catch (_: Throwable) {}
            }
            if (success) {
                repository.fetchBooks()
            }
            success
        }
        consumeCompleted()
        return deleted
    }

    override fun onCleared() {
        super.onCleared()
        stallWatchdogJob?.cancel()
        recoverJob?.cancel()
        PlayerRef.onJumpChapter = null
        PlayerRef.onNetworkRestored = null
        PlayerRef.onEndpointRecoverRequested = null
        PlayerRef.onRangeErrorRecover = null
    }
}

/**
 * One line in `BookPlayer/DataStatics/archive.jsonl`: the durable record of a
 * finished book, keyed by scanner fingerprint so it survives file renames and
 * survives the audio file itself being deleted to free storage.
 */
@Serializable
internal data class ArchivedBook(
    val book_id: String,
    val fingerprint: String,
    val title: String,
    val author: String? = null,
    val narrator: String? = null,
    val series: String? = null,
    val duration_ms: Long = 0L,
    val file_size: Long = 0L,
    val format: String? = null,
    val completed_at: Long = 0L
)
