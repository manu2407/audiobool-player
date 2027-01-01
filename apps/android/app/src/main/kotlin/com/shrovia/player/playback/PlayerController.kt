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
        private const val STALL_REWIND_MS = 4_000L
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
    private var cachedArtworkKey: String? = null
    private var cachedArtworkBytes: ByteArray? = null

    @Volatile
    private var isScreenInteractive: Boolean = true

    @Volatile
    private var lastPeriodicFlushElapsedMs: Long = 0L

    @Volatile
    private var bedtimeGuardMinutes: Int = 0

    @Volatile
    private var continuousPlayStartedAtMs: Long = 0L

    @Volatile
    private var wasPlayingLastTick: Boolean = false

    private var autoCacheCheckJob: Job? = null

    init {
        PlayerRef.vmHasCurrentBook = false
        PlayerRef.onJumpChapter = { direction ->
            jumpToChapter(direction)
        }
        PlayerRef.onFlushPositionSync = {
            flushPositionSync()
        }
        PlayerRef.onScreenInteractiveChanged = { interactive ->
            isScreenInteractive = interactive
        }
        PlayerRef.onBedtimeGuardChanged = { mins ->
            bedtimeGuardMinutes = mins
            if (playbackState.value.isPlaying && mins > 0) {
                continuousPlayStartedAtMs = android.os.SystemClock.elapsedRealtime()
            } else if (mins <= 0) {
                continuousPlayStartedAtMs = 0L
            }
        }

        // Keep multi-track offset in sync when PlaybackService advances tracks natively.
        playbackManager.state
            .onEach { raw ->
                val tracks = currentKestrelTracks
                if (tracks.size > 1 && raw.currentItemIndex in tracks.indices && raw.currentItemIndex != currentTrackIndex) {
                    currentTrackIndex = raw.currentItemIndex
                    _trackOffsetMs.value = KestrelPlayheadMath.getAccumulatedMs(tracks, raw.currentItemIndex)
                }
            }
            .launchIn(viewModelScope)

        viewModelScope.launch {
            val saved = repository.getSetting(SETTING_SHOW_CHAPTER_MARKS)
            _showChapterMarks.value = saved?.toBooleanStrictOrNull() ?: false
            bedtimeGuardMinutes = repository.getSetting(KestrelKeys.BEDTIME_GUARD_MINUTES_KEY)?.toIntOrNull() ?: 0
        }

        // Immediate WAL flush whenever playback pauses/drops (becoming-noisy, focus loss, etc.).
        playbackState
            .onEach { st ->
                val nowElapsed = android.os.SystemClock.elapsedRealtime()
                if (wasPlayingLastTick && !st.isPlaying && st.positionMs > 0L) {
                    savePosition(st.positionMs)
                    lastPeriodicFlushElapsedMs = nowElapsed
                }
                if (st.isPlaying && !wasPlayingLastTick) {
                    if (continuousPlayStartedAtMs == 0L) {
                        continuousPlayStartedAtMs = nowElapsed
                    }
                } else if (!st.isPlaying) {
                    continuousPlayStartedAtMs = 0L
                }
                wasPlayingLastTick = st.isPlaying

                // Bedtime continuous-play guard: pause unattended overnight sessions cleanly.
                val guardMins = bedtimeGuardMinutes
                if (guardMins > 0 && st.isPlaying && continuousPlayStartedAtMs > 0L) {
                    val elapsedPlayMs = nowElapsed - continuousPlayStartedAtMs
                    if (elapsedPlayMs >= guardMins * 60_000L) {
                        continuousPlayStartedAtMs = 0L
                        playbackManager.pause()
                        savePosition(st.positionMs)
                    }
                }
            }
            .launchIn(viewModelScope)

        // Active WAL flush cadence: 2.5 min while sleeping in hardware offload with screen off;
        // otherwise keep tight 2s active persistence cadence. (Network recovery lives in PlaybackService.)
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
                val nowElapsed = android.os.SystemClock.elapsedRealtime()
                val minIntervalMs = if (!isScreenInteractive && PlayerRef.isSleepingForOffload) {
                    150_000L // 2.5 minutes during screen-off hardware offload sleep
                } else {
                    0L
                }
                if (nowElapsed - lastPeriodicFlushElapsedMs >= minIntervalMs) {
                    lastPeriodicFlushElapsedMs = nowElapsed
                    savePosition(position)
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
                    // Only prompt to delete local phone audiobooks — server books
                    // (streamed or downloaded from Kestrel) should not show the delete prompt.
                    if (!KestrelPlugin.isStreamingUri(book.file_path)) {
                        _completedBook.value = book
                        val sizeMb = book.file_size / (1024 * 1024)
                        android.util.Log.d(
                            "Completion",
                            "Finished '${book.title}' — free $sizeMb MB? (position=$position duration=$duration)"
                        )
                    } else {
                        android.util.Log.d(
                            "Completion",
                            "Finished server book '${book.title}' — skipping delete prompt (position=$position duration=$duration)"
                        )
                    }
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
            PlayerRef.vmHasCurrentBook = true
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
            var customCacheKey: String? = null
            var activeTrackSizeBytes: Long = book.file_size

            val isKestrel = book.book_id.startsWith("kestrel-")
            var kestrelEndpoint = ""
            val kestrelToken = if (isKestrel) {
                repository.getSetting(KestrelKeys.KESTREL_API_KEY_KEY) ?: KestrelPlugin.DEFAULT_API_KEY
            } else ""

            // Start cover fetch/decode now so it overlaps the endpoint/track
            // resolution below instead of delaying first audio after it.
            val artworkDeferred = async {
                loadArtworkData(repository.resolveCoverModel(book, kestrelToken))
            }

            if (isKestrel) {
                val realId = book.book_id.removePrefix("kestrel-")
                val downloadRecord = repository.getBookDownload(book.book_id)
                val isDownloadedLocally = context?.let { ctx ->
                    File(ctx.filesDir, "downloads/kestrel/$realId/complete.marker").exists()
                } == true
                val cachedTracks = repository.getCachedKestrelTracks(book.book_id)

                val tracks: List<KestrelPlugin.KestrelTrack> = when {
                    downloadRecord != null && downloadRecord.tracks_json.isNotBlank() -> {
                        try {
                            withContext(Dispatchers.IO) {
                                archiveJson.decodeFromString<List<KestrelPlugin.KestrelTrack>>(downloadRecord.tracks_json)
                            }
                        } catch (_: Exception) {
                            cachedTracks ?: listOf(KestrelPlugin.KestrelTrack(index = 0, format = book.format, sizeBytes = book.file_size, durationSec = (book.duration_ms / 1000L).coerceAtLeast(0L)))
                        }
                    }
                    isDownloadedLocally -> {
                        cachedTracks ?: listOf(KestrelPlugin.KestrelTrack(index = 0, format = book.format, sizeBytes = book.file_size, durationSec = (book.duration_ms / 1000L).coerceAtLeast(0L)))
                    }
                    !cachedTracks.isNullOrEmpty() -> {
                        // Tracks already cached: the logical kestrel:// URIs built
                        // below don't depend on probing, so skip the live ping
                        // (up to ~1.4s) and use the in-memory endpoint.
                        kestrelEndpoint = repository.getEffectiveKestrelEndpoint(null)
                        cachedTracks
                    }
                    else -> {
                        kestrelEndpoint = repository.resolveFastestKestrelEndpoint() ?: resolveKestrelEndpoint()
                        var res = withContext(Dispatchers.IO) {
                            KestrelPlugin.fetchTracksResult(kestrelClient, kestrelEndpoint, kestrelToken, realId)
                        }
                        if (res !is KestrelPlugin.KestrelTracksResult.Success) {
                            val alternate = repository.resolveFastestKestrelEndpoint(forceReprobe = true)
                            if (!alternate.isNullOrBlank()) {
                                kestrelEndpoint = alternate
                                res = withContext(Dispatchers.IO) {
                                    KestrelPlugin.fetchTracksResult(kestrelClient, kestrelEndpoint, kestrelToken, realId)
                                }
                            }
                        }
                        when (res) {
                            is KestrelPlugin.KestrelTracksResult.Success -> {
                                repository.cacheKestrelTracks(book.book_id, res.tracks)
                                res.tracks
                            }
                            is KestrelPlugin.KestrelTracksResult.HttpError -> {
                                playbackManager.surfaceExternalError(res.message)
                                return@launch
                            }
                            is KestrelPlugin.KestrelTracksResult.NetworkError -> {
                                // Offline-first: never block playback on catalog /tracks when offline;
                                // synthesize track 0 so local cache / downloads / buffered playback proceed.
                                listOf(KestrelPlugin.KestrelTrack(index = 0, format = book.format, sizeBytes = book.file_size, durationSec = (book.duration_ms / 1000L).coerceAtLeast(0L)))
                            }
                        }
                    }
                }
                if (!isDownloadedLocally && kestrelEndpoint.isBlank()) {
                    kestrelEndpoint = repository.resolveFastestKestrelEndpoint() ?: resolveKestrelEndpoint()
                }
                val chosenTrack: KestrelPlugin.KestrelTrack?
                if (tracks.size > 1) {
                    currentKestrelTracks = tracks
                    val (trackIdx, offsetMs) = KestrelPlayheadMath.resolveGlobalPosition(tracks, initialResume)
                    currentTrackIndex = trackIdx
                    chosenTrack = tracks.getOrNull(trackIdx)
                    _trackOffsetMs.value = KestrelPlayheadMath.getAccumulatedMs(tracks, trackIdx)
                    _totalBookDurationMs.value = KestrelPlayheadMath.getTotalDurationMs(tracks).takeIf { it > 0L } ?: book.duration_ms
                    effectiveStartPos = offsetMs
                    effectiveUri = resolveKestrelTrackUri(realId, trackIdx, book.format)
                } else {
                    currentTrackIndex = 0
                    chosenTrack = tracks.firstOrNull()
                    effectiveUri = resolveKestrelTrackUri(realId, 0, book.format)
                }
                activeTrackSizeBytes = chosenTrack?.sizeBytes?.takeIf { it > 0L } ?: book.file_size
                if (KestrelPlugin.isStreamingUri(effectiveUri)) {
                    customCacheKey = KestrelKeys.kestrelCacheKey(book.book_id, currentTrackIndex, chosenTrack?.contentEtag)
                }
            } else {
                autoCacheCheckJob?.cancel()
            }

            val effectiveSpeed = prepared?.playback_speed?.toFloat()?.takeIf { it > 0f }
                ?: playbackState.value.speed
            updateStreamCacheTarget(
                book = if (KestrelPlugin.isStreamingUri(effectiveUri)) book else null,
                trackIndex = currentTrackIndex,
                contentEtag = if (isKestrel) repository.getCachedTrackMetaSync(book.book_id, currentTrackIndex)?.contentEtag else null,
                fileSizeBytes = activeTrackSizeBytes,
                speed = effectiveSpeed
            )
            NetworkSpeedometer.configureStream(
                isLocalFile = !KestrelPlugin.isStreamingUri(effectiveUri),
                bitrateKbps = book.bitrate_kbps,
                speed = effectiveSpeed
            )

            bedtimeGuardMinutes = repository.getSetting(KestrelKeys.BEDTIME_GUARD_MINUTES_KEY)?.toIntOrNull() ?: 0
            continuousPlayStartedAtMs = if (autoPlay) android.os.SystemClock.elapsedRealtime() else 0L

            val artworkData = artworkDeferred.await()
            val effectiveArtworkUri = resolveArtworkUri(book, kestrelToken)

            fun buildTrackRequests(startPosMs: Long): Pair<List<MediaTrackRequest>, Long> {
                if (!isKestrel) {
                    return listOf(
                        MediaTrackRequest(
                            uri = effectiveUri,
                            title = book.title,
                            artist = book.author,
                            album = book.album,
                            artworkUri = effectiveArtworkUri,
                            artworkData = artworkData,
                            bookId = book.book_id,
                            trackIndex = 0,
                            fileSizeBytes = book.file_size,
                            bitrateKbps = book.bitrate_kbps?.takeIf { it > 0L } ?: 128L,
                            trackDurationMs = book.duration_ms,
                            totalBookDurationMs = book.duration_ms
                        )
                    ) to startPosMs
                }
                val realId = book.book_id.removePrefix("kestrel-")
                val tracks = if (currentKestrelTracks.size > 1) {
                    currentKestrelTracks
                } else {
                    val single = repository.getCachedTrackMetaSync(book.book_id, 0)
                        ?: KestrelPlugin.KestrelTrack(
                            index = 0,
                            format = book.format,
                            sizeBytes = activeTrackSizeBytes,
                            durationSec = (book.duration_ms / 1000L).coerceAtLeast(0L)
                        )
                    listOf(single)
                }
                val totalDur = KestrelPlayheadMath.getTotalDurationMs(tracks).takeIf { it > 0L } ?: book.duration_ms
                val reqs = tracks.mapIndexed { idx, t ->
                    val uriForTrack = resolveKestrelTrackUri(realId, idx, book.format)
                    val keyForTrack = if (KestrelPlugin.isStreamingUri(uriForTrack)) {
                        KestrelKeys.kestrelCacheKey(book.book_id, idx, t.contentEtag)
                    } else null
                    MediaTrackRequest(
                        uri = uriForTrack,
                        title = book.title,
                        artist = book.author,
                        album = book.album,
                        artworkUri = effectiveArtworkUri,
                        artworkData = artworkData,
                        customCacheKey = keyForTrack,
                        bookId = book.book_id,
                        trackIndex = idx,
                        fileSizeBytes = t.sizeBytes.takeIf { it > 0L } ?: if (idx == 0) activeTrackSizeBytes else 0L,
                        bitrateKbps = book.bitrate_kbps?.takeIf { it > 0L } ?: 128L,
                        contentEtag = t.contentEtag,
                        trackDurationMs = (t.durationSec * 1000L).coerceAtLeast(0L),
                        totalBookDurationMs = totalDur
                    )
                }
                return reqs to startPosMs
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
                val (requests, itemStartPos) = buildTrackRequests(effectiveStartPos)
                playbackManager.loadMediaItems(
                    tracks = requests,
                    startIndex = currentTrackIndex,
                    startPositionMs = itemStartPos,
                    autoPlay = autoPlay
                )
                launch {
                    // Persist the pre-rewind saved position, not the rewound
                    // resume point: saving the rewound value here would creep
                    // the resume point backward by the rewind on every open.
                    val positionToPersist = if (smartRewindOverrideMs != null) {
                        initialResume
                    } else {
                        prepared.saved_position_ms ?: initialResume
                    }
                    repository.savePlaybackState(book.book_id, positionToPersist, book.duration_ms)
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
                val (requests, itemStartPos) = buildTrackRequests(initialPos)
                playbackManager.loadMediaItems(
                    tracks = requests,
                    startIndex = currentTrackIndex,
                    startPositionMs = itemStartPos,
                    autoPlay = autoPlay
                )
                launch {
                    // As in the prepared branch: persist the pre-rewind saved
                    // position so open→close cannot creep the resume point.
                    val positionToPersist = if (smartRewindOverrideMs != null) {
                        initialPos
                    } else {
                        resume?.saved_position_ms ?: initialPos
                    }
                    repository.savePlaybackState(book.book_id, positionToPersist, book.duration_ms)
                }
            }
            context?.let { com.shrovia.player.widget.ShroviaWidgetProvider.triggerUpdate(it) }
        }
    }

    /**
     * Adopts the book already loaded in the service player (e.g. after the
     * activity/VM was recreated while playback continued) without reloading
     * it. Returns true when the player has a current item for a known book.
     */
    fun adoptPlayingBookIfPresent(): Boolean {
        val mediaId = playbackManager.currentMediaId() ?: return false
        val bookId = mediaId.substringBeforeLast(":").takeIf { it.isNotBlank() } ?: return false
        if (_currentBook.value?.book_id == bookId) {
            PlayerRef.vmHasCurrentBook = true
            return true
        }
        val book = repository.books.value.firstOrNull { it.book_id == bookId } ?: return false
        _currentBook.value = book
        PlayerRef.vmHasCurrentBook = true
        _totalBookDurationMs.value = book.duration_ms
        _chapters.value = emptyList()
        _bookmarks.value = emptyList()
        viewModelScope.launch {
            val chaptersDeferred = async { repository.fetchChapters(book.book_id) }
            val bookmarksDeferred = async { repository.fetchBookmarks(book.book_id) }
            _chapters.value = chaptersDeferred.await()
            _bookmarks.value = bookmarksDeferred.await()
        }
        return true
    }

    private fun resolveArtworkUri(book: BookSummary, token: String?): Uri? {
        val model = repository.resolveCoverModel(book, token) ?: return null
        // SystemUI/MediaSession surfaces cannot open app-private file:// URIs and rely
        // on inline artworkData bytes; only expose HTTP(S) URIs when uncached.
        return if (model.startsWith("http://") || model.startsWith("https://")) {
            Uri.parse(model)
        } else {
            null
        }
    }

    private fun flushPositionSync(): Boolean {
        val book = _currentBook.value ?: return false
        // Only save when the VM's book is the one actually loaded in the player
        // (mediaId is "<bookId>:<trackIndex>"); otherwise return false so the
        // service persists from the active item's extras instead of this VM
        // overwriting the wrong book's timestamp with a stale position.
        val mediaId = playbackManager.currentMediaId()
        if (mediaId == null || !mediaId.startsWith("${book.book_id}:")) return false
        val state = playbackState.value
        val pos = state.positionMs
        val dur = _totalBookDurationMs.value.takeIf { it > 0L }
            ?: state.durationMs.coerceAtLeast(book.duration_ms)
        if (pos > 0L) {
            repository.savePlaybackStateBlocking(book.book_id, pos, dur)
            return true
        }
        return false
    }

    /** Cover art as ≤512px JPEG bytes, cached in-memory and fetched over [kestrelClient]. */
    private suspend fun loadArtworkData(coverPath: String?): ByteArray? = withContext(Dispatchers.IO) {
        try {
            if (coverPath.isNullOrBlank()) return@withContext null
            val resolvedCover = if (KestrelPlugin.isKestrelLogicalUri(coverPath)) {
                repository.resolveKestrelUrl(coverPath)
            } else {
                coverPath
            }
            if (resolvedCover == cachedArtworkKey && cachedArtworkBytes != null) {
                return@withContext cachedArtworkBytes
            }
            val decoded = if (KestrelPlugin.isStreamingUri(resolvedCover)) {
                try {
                    val coverClient = kestrelClient.newBuilder()
                        .connectTimeout(3, TimeUnit.SECONDS)
                        .readTimeout(4, TimeUnit.SECONDS)
                        .build()
                    val req = Request.Builder().url(resolvedCover).get().build()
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
                cachedArtworkKey = resolvedCover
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

    private fun updateStreamCacheTarget(
        book: BookSummary?,
        trackIndex: Int,
        contentEtag: String?,
        fileSizeBytes: Long,
        speed: Float
    ) {
        val cacheMgr = (context?.applicationContext as? com.shrovia.player.ShroviaApp)?.chapterCacheManager ?: return
        cacheMgr.updateActiveStreamTarget(
            bookId = book?.book_id,
            trackIndex = trackIndex,
            contentEtag = contentEtag,
            fileSizeBytes = fileSizeBytes,
            bitrateKbps = book?.bitrate_kbps ?: 128L,
            speed = speed,
            durationMs = book?.duration_ms ?: 0L,
            format = book?.format ?: "m4b",
            bookTitle = book?.title.orEmpty()
        )
    }

    private fun scheduleLanAutoCacheCheck(book: BookSummary, totalBookBytes: Long) {
        autoCacheCheckJob?.cancel()
        autoCacheCheckJob = viewModelScope.launch(Dispatchers.IO) {
            delay(3_000L)
            if (_currentBook.value?.book_id != book.book_id) return@launch
            val st = playbackState.value
            if (!st.isPlaying && !st.playWhenReady) return@launch
            if (repository.isLanAutoCacheEligible(totalBookBytes)) {
                val app = context?.applicationContext as? com.shrovia.player.ShroviaApp ?: return@launch
                if (!app.downloadManager.isBookDownloaded(book.book_id)) {
                    android.util.Log.i("Shrovia", "Local-first auto-download started for ${book.title} (${totalBookBytes / (1024 * 1024)} MB)")
                    app.downloadManager.downloadBook(book)
                }
            }
        }
    }

    private fun resolveKestrelTrackUri(realId: String, trackIdx: Int, format: String): String {
        val localTrack = context?.let { ctx ->
            val downloadDir = File(ctx.filesDir, "downloads/kestrel/$realId")
            if (File(downloadDir, "complete.marker").exists()) {
                val f = File(downloadDir, "track_$trackIdx.$format")
                if (f.exists()) f.absolutePath else null
            } else null
        }
        return localTrack ?: KestrelPlugin.buildLogicalStreamUri(realId, trackIdx)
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
            state.playerState == androidx.media3.common.Player.STATE_IDLE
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
        if (playbackState.value.isPlaying) {
            continuousPlayStartedAtMs = android.os.SystemClock.elapsedRealtime()
        }
        val book = _currentBook.value
        if (book?.book_id?.startsWith("kestrel-") == true && currentKestrelTracks.size > 1) {
            val (targetTrack, targetOffset) = KestrelPlayheadMath.resolveGlobalPosition(currentKestrelTracks, positionMs)
            if (targetTrack == currentTrackIndex) {
                playbackManager.seekTo(targetOffset)
            } else {
                currentTrackIndex = targetTrack
                _trackOffsetMs.value = KestrelPlayheadMath.getAccumulatedMs(currentKestrelTracks, targetTrack)
                playbackManager.seekTo(targetTrack, targetOffset)
            }
        } else {
            playbackManager.seekTo(positionMs)
        }
        savePosition(positionMs)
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

    fun recoverFromStall() {
        val book = _currentBook.value ?: return
        if (loadJob?.isActive == true) return
        playbackManager.clearError()
        val hasLoadedPlaylist = (PlayerRef.player?.mediaItemCount ?: 0) > 0
        if (hasLoadedPlaylist && PlayerRef.onRecoverPlayback != null) {
            PlayerRef.onRecoverPlayback?.invoke()
            return
        }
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
        autoCacheCheckJob?.cancel()
        // Never let an armed sleep timer outlive this VM: its scope is not
        // tied to viewModelScope, so without this it would later fade/pause
        // whatever is playing while the UI shows the timer as Off.
        sleepTimer.cancelTimer()
        PlayerRef.vmHasCurrentBook = false
        PlayerRef.onJumpChapter = null
        PlayerRef.onFlushPositionSync = null
        PlayerRef.onScreenInteractiveChanged = null
        PlayerRef.onBedtimeGuardChanged = null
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
