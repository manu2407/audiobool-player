package com.book.player.discovery

import android.media.MediaPlayer
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.book.player.bridge.JsonResponse
import com.book.player.bridge.NativeBridge
import com.book.player.model.BookSummary
import com.book.player.discovery.catalog.CatalogBook
import com.book.player.discovery.catalog.DiscoverFeed
import com.book.player.discovery.catalog.ItunesCatalogPlugin
import com.book.player.discovery.catalog.LibexCatalogPlugin
import com.book.player.discovery.catalog.ResolvedRelease
import com.book.player.discovery.download.ArchiveFiles
import com.book.player.discovery.download.SafDownload
import com.book.player.discovery.plugins.RavebsdPlugin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

/**
 * Dedicated full-page view destinations. Kept for navigation compatibility;
 * Neo-Find is now the front page rather than a sub-page.
 */
enum class DiscoverSubPage {
    SERIES_SAGAS,
    CONNECTED_READS,
    NEO_FIND
}

enum class DismissAction {
    LISTENED,
    HIDDEN
}

data class DiscoveryUiState(
    /** Whether the screen is in active multi-source search mode. */
    val isSearching: Boolean = false,
    val activeSubPage: DiscoverSubPage? = null,
    val query: String = "",
    val selectedSource: String = DiscoveryKeys.PLUGIN_LIBEX,
    val results: List<DiscoveryBook> = emptyList(),
    val isLoading: Boolean = false,
    val searched: Boolean = false,
    /** Non-null when the last search failed (offline, DNS, TLS). */
    val error: String? = null,

    /** Feed computed natively from the live/cached catalog + real library. */
    val discoverFeed: DiscoverFeed? = null,
    val savedBooks: List<CatalogBook> = emptyList(),

    val dismissedBookIds: Set<String> = emptySet(),
    val listenedBookIds: Set<String> = emptySet(),
    val snackbarMessage: String? = null,
    val lastDismissedBook: CatalogBook? = null,
    val lastDismissAction: DismissAction? = null,

    /** Inline 30-second audio audition preview state. */
    val playingPreviewUrl: String? = null,
    val isPreviewPlaying: Boolean = false,

    /** Tier 2 On-Demand Audio Release resolution state for a picked catalog book. */
    val resolvingBook: CatalogBook? = null,
    val candidateReleases: List<ResolvedRelease> = emptyList(),
    val isResolving: Boolean = false,

    /** Neo-Find live discovery state (the primary Discover experience). */
    val neoFindGenre: String = "Trending",
    val neoFindQuery: String = "",
    val neoFindPersonalized: Boolean = true,
    val neoFindBooks: List<CatalogBook> = emptyList(),
    val neoFindRawBooks: List<CatalogBook> = emptyList(),
    val neoFindLoading: Boolean = true,
    val neoFindError: String? = null,
    /** True while the visible books came from the SQLite cache. */
    val neoFindFromCache: Boolean = false,
    val neoFindSearched: Boolean = false,
    /** True when both the live request and the cache are unavailable. */
    val isOffline: Boolean = false,
    val isRefreshing: Boolean = false,

    /** Dedicated Book Page view state for a selected book. */
    val selectedBookPage: CatalogBook? = null
)

/** Bottom-sheet state for one picked result. */
data class BookDetailsState(
    val book: DiscoveryBook,
    val loading: Boolean = false,
    val resolved: RavebsdPlugin.ResolvedLink? = null,
    val error: String? = null,
    /** False when repeating the same request cannot help (expired result id). */
    val canRetry: Boolean = true
)

class DiscoveryViewModel(
    private val repository: DiscoveryRepository,
    private val http: OkHttpClient = DiscoveryRepository.catalogClient(),
    /**
     * Persisted SAF tree-URI grant (`library_tree_uri` setting), or null when
     * the user never picked a folder. Writes MUST go through this grant —
     * raw File writes fail with EPERM under scoped storage.
     */
    private val libraryTreeUri: (suspend () -> String?) = { null },
    private val contentResolver: () -> android.content.ContentResolver,
    /** Called after a file lands, so the library list refreshes. */
    private val onLibraryChanged: () -> Unit = {}
) : ViewModel() {

    private val _uiState = MutableStateFlow(DiscoveryUiState())
    val uiState: StateFlow<DiscoveryUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null
    private var homeJob: Job? = null
    private var neoFindJob: Job? = null
    private var neoRankJob: Job? = null
    private val downloadJobs = mutableMapOf<String, Job>()
    private var mediaPlayer: MediaPlayer? = null
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /** Keyed by "$sourceId:$remoteId". */
    private val _downloads = MutableStateFlow<Map<String, DownloadUiState>>(emptyMap())
    val downloads: StateFlow<Map<String, DownloadUiState>> = _downloads.asStateFlow()

    /** Pending size-confirmation dialog. */
    private val _confirm = MutableStateFlow<PendingDownload?>(null)
    val confirm: StateFlow<PendingDownload?> = _confirm.asStateFlow()

    /** Item detail sheet (RaveBSD: resolves the magnet/direct link on open). */
    private val _details = MutableStateFlow<BookDetailsState?>(null)
    val details: StateFlow<BookDetailsState?> = _details.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            loadSuppressionSettingsInternal()
            restoreSavedBooksInternal()
            refreshHome()
        }
    }

    // ---- SQLite live-catalog cache ----

    private fun readCachedBooks(categoryKey: String): List<CatalogBook>? {
        val raw = NativeBridge.cachedJson(categoryKey) ?: return null
        return try {
            json.decodeFromString<List<CatalogBook>>(raw).takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }

    private fun writeCachedBooks(categoryKey: String, books: List<CatalogBook>) {
        if (books.isEmpty()) return
        try {
            NativeBridge.cacheJson(categoryKey, json.encodeToString(books))
        } catch (_: Exception) {
            // Cache writes must never break discovery.
        }
    }

    private fun genreCacheKey(genre: String): String =
        "genre." + genre.trim().lowercase().replace(Regex("[^a-z0-9]+"), "_")

    private fun searchCacheKey(query: String): String =
        "search." + query.trim().lowercase().replace(Regex("[^a-z0-9]+"), "_")

    private fun loadSuppressionSettingsInternal() {
        val dismissedJson = try {
            NativeBridge.setting(DiscoveryKeys.DISMISSED_BOOK_IDS_KEY)
        } catch (_: Exception) { null }
        val listenedJson = try {
            NativeBridge.setting(DiscoveryKeys.LISTENED_BOOK_IDS_KEY)
        } catch (_: Exception) { null }

        val dismissed = parseIdSet(dismissedJson)
        val listened = parseIdSet(listenedJson)

        _uiState.update {
            it.copy(
                dismissedBookIds = dismissed,
                listenedBookIds = listened
            )
        }
    }

    private fun restoreSavedBooksInternal() {
        val cached = readCachedBooks(CACHE_SAVED_BOOKS) ?: return
        _uiState.update { it.copy(savedBooks = cached) }
    }

    private fun parseIdSet(jsonStr: String?): Set<String> {
        if (jsonStr.isNullOrBlank()) return emptySet()
        return try {
            if (jsonStr.contains("\"data\"")) {
                val resp = json.decodeFromString<com.book.player.bridge.JsonResponse<String>>(jsonStr)
                val raw = resp.data ?: return emptySet()
                json.decodeFromString<List<String>>(raw).toSet()
            } else {
                json.decodeFromString<List<String>>(jsonStr).toSet()
            }
        } catch (_: Exception) {
            emptySet()
        }
    }

    /**
     * Loads the Discover home catalog: cached live results first, then a
     * background refresh from LibexDB. If both are unavailable the UI gets an
     * honest offline state — never a fabricated book list.
     */
    fun loadDiscoverFeed(currentBookId: String? = null, forceRemote: Boolean = false) {
        homeJob?.cancel()
        homeJob = viewModelScope.launch(Dispatchers.IO) {
            refreshHome(currentBookId, forceRemote)
        }
    }

    private fun applyBooksToBrowsingState(books: List<CatalogBook>) {
        _uiState.update { state ->
            if (state.neoFindGenre.equals("Trending", ignoreCase = true) && state.neoFindQuery.isBlank()) {
                state.copy(
                    neoFindRawBooks = books,
                    neoFindLoading = false,
                    neoFindError = null,
                    neoFindSearched = false
                )
            } else {
                state
            }
        }
    }

    private fun applyNativeFeed(
        catalog: List<CatalogBook>,
        currentBookId: String?,
        savedIds: List<String>
    ) {
        val feed = try {
            NativeBridge.updateCatalogFeed(catalog, currentBookId, savedIds)
        } catch (_: Throwable) {
            null
        } ?: return

        val dismissed = _uiState.value.dismissedBookIds
        val listened = _uiState.value.listenedBookIds
        _uiState.update {
            it.copy(
                discoverFeed = feed.copy(
                    heroSpotlight = feed.heroSpotlight.filter { book -> book.id !in dismissed && book.id !in listened },
                    seriesContinuations = feed.seriesContinuations.filter { cont -> cont.nextBook.id !in dismissed && cont.nextBook.id !in listened },
                    connectedReads = feed.connectedReads.filter { book -> book.id !in dismissed && book.id !in listened }
                )
            )
        }
    }

    private suspend fun refreshHome(currentBookId: String? = null, forceRemote: Boolean = false) {
        val savedIds = _uiState.value.savedBooks.map { it.id }
        val cached = readCachedBooks(CACHE_HOME_CATALOG)
        val hadCached = cached != null

        if (cached != null) {
            // Paint the cached catalog immediately; the network refresh below
            // replaces it when it succeeds.
            applyBooksToBrowsingState(cached)
            applyNativeFeed(cached, currentBookId, savedIds)
            _uiState.update { it.copy(neoFindFromCache = true, isOffline = false) }
            reapplyNeoFindRanking()
        }

        _uiState.update { it.copy(isRefreshing = true) }

        var networkFailed = false
        val live = try {
            LibexCatalogPlugin.getTrending(http, limit = 40)
        } catch (_: Exception) {
            networkFailed = true
            null
        }

        if (!currentCoroutineContext().isActive) return

        if (live != null && live.isNotEmpty()) {
            writeCachedBooks(CACHE_HOME_CATALOG, live)
            writeCachedBooks(genreCacheKey("Trending"), live)
            applyBooksToBrowsingState(live)
            applyNativeFeed(live, currentBookId, savedIds)
            _uiState.update {
                it.copy(
                    neoFindLoading = false,
                    neoFindError = null,
                    neoFindFromCache = false,
                    isOffline = false,
                    isRefreshing = false
                )
            }
            reapplyNeoFindRanking()
        } else {
            _uiState.update {
                it.copy(
                    isRefreshing = false,
                    // Keep the cached catalog on screen, but be honest that
                    // the background refresh failed.
                    isOffline = networkFailed,
                    neoFindLoading = false,
                    neoFindFromCache = hadCached && it.neoFindGenre.equals("Trending", ignoreCase = true) && it.neoFindQuery.isBlank(),
                    neoFindError = when {
                        !hadCached && networkFailed -> OFFLINE_MESSAGE
                        !hadCached -> "No audiobooks are available right now."
                        else -> null
                    },
                    neoFindRawBooks = if (!hadCached && it.neoFindQuery.isBlank()) emptyList() else it.neoFindRawBooks,
                    neoFindBooks = if (!hadCached && it.neoFindQuery.isBlank()) emptyList() else it.neoFindBooks
                )
            }
            reapplyNeoFindRanking()
        }
    }

    // ---- Suppression: Already Listened & Hide / Don't Recommend ----

    fun markAsListened(book: CatalogBook) {
        val updated = _uiState.value.listenedBookIds + book.id
        _uiState.update {
            it.copy(
                listenedBookIds = updated,
                lastDismissedBook = book,
                lastDismissAction = DismissAction.LISTENED,
                snackbarMessage = "Marked as listened: ${book.title}"
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            val jsonArray = json.encodeToString(updated.toList())
            NativeBridge.setSetting(DiscoveryKeys.LISTENED_BOOK_IDS_KEY, jsonArray)
            reapplyNeoFindRanking()
        }
    }

    fun hideBook(book: CatalogBook) {
        val updated = _uiState.value.dismissedBookIds + book.id
        _uiState.update {
            it.copy(
                dismissedBookIds = updated,
                lastDismissedBook = book,
                lastDismissAction = DismissAction.HIDDEN,
                snackbarMessage = "Hidden from Discover: ${book.title}"
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            val jsonArray = json.encodeToString(updated.toList())
            NativeBridge.setSetting(DiscoveryKeys.DISMISSED_BOOK_IDS_KEY, jsonArray)
            reapplyNeoFindRanking()
        }
    }

    fun undoLastDismiss() {
        val book = _uiState.value.lastDismissedBook ?: return
        val action = _uiState.value.lastDismissAction
        val nextListened = if (action == DismissAction.LISTENED) _uiState.value.listenedBookIds - book.id else _uiState.value.listenedBookIds
        val nextDismissed = if (action == DismissAction.HIDDEN) _uiState.value.dismissedBookIds - book.id else _uiState.value.dismissedBookIds

        _uiState.update {
            it.copy(
                listenedBookIds = nextListened,
                dismissedBookIds = nextDismissed,
                lastDismissedBook = null,
                lastDismissAction = null,
                snackbarMessage = "Restored: ${book.title}"
            )
        }

        viewModelScope.launch(Dispatchers.IO) {
            if (action == DismissAction.LISTENED) {
                NativeBridge.setSetting(DiscoveryKeys.LISTENED_BOOK_IDS_KEY, json.encodeToString(nextListened.toList()))
            } else if (action == DismissAction.HIDDEN) {
                NativeBridge.setSetting(DiscoveryKeys.DISMISSED_BOOK_IDS_KEY, json.encodeToString(nextDismissed.toList()))
            }
            reapplyNeoFindRanking()
        }
    }

    fun clearSnackbarMessage() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    // ---- Search and Hub Mode Navigation ----

    fun onQueryChanged(q: String) {
        _uiState.update { it.copy(query = q, error = null) }
    }

    fun startSearch(initialQuery: String = "") {
        _uiState.update {
            it.copy(
                isSearching = true,
                query = initialQuery.ifBlank { it.query },
                error = null
            )
        }
        if (_uiState.value.query.isNotBlank()) {
            search()
        }
    }

    fun exitSearch() {
        stopVoiceSample()
        _uiState.update {
            it.copy(
                isSearching = false,
                query = "",
                results = emptyList(),
                searched = false,
                error = null
            )
        }
    }

    fun openSubPage(page: DiscoverSubPage) {
        stopVoiceSample()
        _uiState.update { it.copy(activeSubPage = page) }
        if (page == DiscoverSubPage.NEO_FIND && _uiState.value.neoFindRawBooks.isEmpty()) {
            loadNeoFindBooks()
        }
    }

    fun closeSubPage() {
        _uiState.update { it.copy(activeSubPage = null) }
    }

    // ---- Dedicated Book Page Navigation ----

    fun openBookPage(book: CatalogBook) {
        stopVoiceSample()
        _uiState.update { it.copy(selectedBookPage = book) }
    }

    fun closeBookPage() {
        _uiState.update { it.copy(selectedBookPage = null) }
    }

    // ---- Neo-Find live exploration (primary Discover experience) ----

    fun selectNeoFindGenre(genre: String) {
        neoFindJob?.cancel()
        _uiState.update {
            it.copy(
                neoFindGenre = genre,
                neoFindQuery = "",
                neoFindSearched = false,
                neoFindError = null,
                neoFindFromCache = false
            )
        }
        loadNeoFindBooks()
    }

    fun toggleNeoFindPersonalization() {
        val next = !_uiState.value.neoFindPersonalized
        _uiState.update { it.copy(neoFindPersonalized = next) }
        reapplyNeoFindRanking()
    }

    fun onNeoFindQueryChanged(query: String) {
        _uiState.update { it.copy(neoFindQuery = query) }
    }

    /**
     * Refreshes both the live home catalog (which also feeds BookPage's
     * connected shelf) and the currently visible Neo-Find view.
     */
    fun refreshDiscover() {
        loadDiscoverFeed(forceRemote = true)
        val state = _uiState.value
        if (state.neoFindQuery.isNotBlank() ||
            !state.neoFindGenre.equals("Trending", ignoreCase = true)
        ) {
            retryNeoFind()
        }
    }

    /** Retry the current query/genre after an offline or empty state. */
    fun retryNeoFind() {
        if (_uiState.value.neoFindQuery.isNotBlank()) {
            executeNeoFindSearch()
        } else {
            loadNeoFindBooks()
        }
    }

    fun executeNeoFindSearch() {
        val query = _uiState.value.neoFindQuery.trim()
        if (query.isBlank()) {
            loadNeoFindBooks()
            return
        }
        neoFindJob?.cancel()
        neoFindJob = viewModelScope.launch(Dispatchers.IO) {
            val cacheKey = searchCacheKey(query)
            val cached = readCachedBooks(cacheKey)
            if (cached != null) {
                _uiState.update {
                    it.copy(
                        neoFindRawBooks = cached,
                        neoFindLoading = false,
                        neoFindError = null,
                        neoFindFromCache = true,
                        neoFindSearched = true
                    )
                }
                reapplyNeoFindRanking()
            } else {
                _uiState.update {
                    it.copy(
                        neoFindLoading = true,
                        neoFindError = null,
                        neoFindFromCache = false,
                        neoFindSearched = true
                    )
                }
            }

            var libexFailed = false
            val libex = try {
                LibexCatalogPlugin.searchLive(http, query, limit = 30)
            } catch (_: Exception) {
                libexFailed = true
                emptyList()
            }
            var itunesFailed = false
            val fallback = if (libex.isEmpty()) {
                try {
                    ItunesCatalogPlugin.searchStrict(http, query, limit = 30)
                } catch (_: Exception) {
                    itunesFailed = true
                    emptyList()
                }
            } else {
                emptyList()
            }
            val fresh = if (libex.isNotEmpty()) libex else fallback
            // Only "offline" when every attempted provider actually failed.
            // A successful empty response is an honest zero-result state.
            val networkFailed = libexFailed && itunesFailed

            if (!isActive) return@launch

            if (fresh.isNotEmpty()) {
                writeCachedBooks(cacheKey, fresh)
                _uiState.update {
                    it.copy(
                        neoFindRawBooks = fresh,
                        neoFindLoading = false,
                        neoFindError = null,
                        neoFindFromCache = false,
                        neoFindSearched = true,
                        isOffline = false
                    )
                }
                reapplyNeoFindRanking()
            } else if (cached == null) {
                _uiState.update {
                    it.copy(
                        neoFindRawBooks = emptyList(),
                        neoFindBooks = emptyList(),
                        neoFindLoading = false,
                        neoFindSearched = true,
                        isOffline = networkFailed,
                        neoFindError = if (networkFailed) OFFLINE_MESSAGE else "No audiobooks found for \"$query\"."
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        neoFindLoading = false,
                        neoFindFromCache = true,
                        isOffline = networkFailed,
                        neoFindError = null
                    )
                }
            }
        }
    }

    fun loadNeoFindBooks() {
        val genre = _uiState.value.neoFindGenre
        neoFindJob?.cancel()
        neoFindJob = viewModelScope.launch(Dispatchers.IO) {
            val cacheKey = genreCacheKey(genre)
            val cached = readCachedBooks(cacheKey)
            if (cached != null) {
                _uiState.update {
                    it.copy(
                        neoFindRawBooks = cached,
                        neoFindLoading = false,
                        neoFindError = null,
                        neoFindFromCache = true,
                        neoFindSearched = false
                    )
                }
                reapplyNeoFindRanking()
            } else {
                _uiState.update {
                    it.copy(
                        neoFindLoading = true,
                        neoFindError = null,
                        neoFindFromCache = false,
                        neoFindSearched = false
                    )
                }
            }

            var libexFailed = false
            val libex = try {
                LibexCatalogPlugin.getTopByGenre(http, genre, limit = 40)
            } catch (_: Exception) {
                libexFailed = true
                emptyList()
            }
            var itunesFailed = false
            val fallback = if (libex.isEmpty()) {
                val term = NeoFindEngine.GENRES.firstOrNull {
                    it.first.equals(genre, ignoreCase = true)
                }?.second ?: genre
                try {
                    ItunesCatalogPlugin.searchStrict(http, term, limit = 30)
                } catch (_: Exception) {
                    itunesFailed = true
                    emptyList()
                }
            } else {
                emptyList()
            }
            val fresh = if (libex.isNotEmpty()) libex else fallback
            val networkFailed = libexFailed && itunesFailed

            if (!isActive) return@launch

            if (fresh.isNotEmpty()) {
                writeCachedBooks(cacheKey, fresh)
                _uiState.update {
                    it.copy(
                        neoFindRawBooks = fresh,
                        neoFindLoading = false,
                        neoFindError = null,
                        neoFindFromCache = false,
                        neoFindSearched = false,
                        isOffline = false
                    )
                }
                reapplyNeoFindRanking()
            } else if (cached == null) {
                _uiState.update {
                    it.copy(
                        neoFindRawBooks = emptyList(),
                        neoFindBooks = emptyList(),
                        neoFindLoading = false,
                        neoFindSearched = false,
                        isOffline = networkFailed,
                        neoFindError = if (networkFailed) OFFLINE_MESSAGE else "No audiobooks found for \"$genre\"."
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        neoFindLoading = false,
                        neoFindFromCache = true,
                        isOffline = networkFailed,
                        neoFindError = null
                    )
                }
            }
        }
    }

    private fun reapplyNeoFindRanking() {
        val raw = _uiState.value.neoFindRawBooks
        neoRankJob?.cancel()
        neoRankJob = viewModelScope.launch(Dispatchers.IO) {
            val libraryBooks = getLibraryBooks()
            if (!isActive) return@launch
            val state = _uiState.value
            val processed = NeoFindEngine.processBooks(
                rawBooks = raw,
                libraryBooks = libraryBooks,
                isPersonalized = state.neoFindPersonalized,
                dismissedIds = state.dismissedBookIds,
                listenedIds = state.listenedBookIds
            )
            _uiState.update { it.copy(neoFindBooks = processed) }
        }
    }

    private fun getLibraryBooks(): List<BookSummary> {
        return try {
            val result = NativeBridge.listBooks()
            val resp = json.decodeFromString<JsonResponse<List<BookSummary>>>(result)
            if (resp.ok) resp.data ?: emptyList() else emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private companion object {
        const val CACHE_HOME_CATALOG = "discover.catalog"
        const val CACHE_SAVED_BOOKS = "saved.books"
        const val OFFLINE_MESSAGE =
            "Check your connection and try again. Saved audiobooks are always available."
    }

    fun onSearchByNarrator(narratorName: String) {
        stopVoiceSample()
        _uiState.update {
            it.copy(
                isSearching = true,
                query = narratorName,
                selectedSource = DiscoveryKeys.PLUGIN_LIBEX,
                error = null
            )
        }
        searchNarrator(narratorName)
    }

    fun onSearchByAuthor(authorName: String) {
        stopVoiceSample()
        _uiState.update {
            it.copy(
                isSearching = true,
                query = authorName,
                selectedSource = DiscoveryKeys.PLUGIN_LIBEX,
                error = null
            )
        }
        searchAuthor(authorName)
    }

    fun searchNarrator(narratorName: String) {
        val q = narratorName.trim()
        if (q.isBlank()) return
        val source = _uiState.value.selectedSource
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true, isLoading = true, error = null) }
            try {
                val books = repository.searchNarrator(source, q)
                _uiState.update { it.copy(results = books, isLoading = false, searched = true) }
            } catch (e: RavebsdPlugin.RavebsdException) {
                _uiState.update {
                    it.copy(
                        results = emptyList(),
                        isLoading = false,
                        searched = true,
                        error = e.message
                    )
                }
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        results = emptyList(),
                        isLoading = false,
                        searched = true,
                        error = "Couldn't reach the catalog. Check your connection."
                    )
                }
            }
        }
    }

    fun searchAuthor(authorName: String) {
        val q = authorName.trim()
        if (q.isBlank()) return
        val source = _uiState.value.selectedSource
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true, isLoading = true, error = null) }
            try {
                val books = repository.searchAuthor(source, q)
                _uiState.update { it.copy(results = books, isLoading = false, searched = true) }
            } catch (e: RavebsdPlugin.RavebsdException) {
                _uiState.update {
                    it.copy(
                        results = emptyList(),
                        isLoading = false,
                        searched = true,
                        error = e.message
                    )
                }
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        results = emptyList(),
                        isLoading = false,
                        searched = true,
                        error = "Couldn't reach the catalog. Check your connection."
                    )
                }
            }
        }
    }

    fun onSourceSelected(sourceId: String) {
        if (sourceId == _uiState.value.selectedSource) return
        _uiState.update {
            it.copy(selectedSource = sourceId, results = emptyList(), searched = false, error = null)
        }
        // Auto re-run when the user already typed something.
        if (_uiState.value.query.isNotBlank()) search()
    }

    fun search() {
        val q = _uiState.value.query.trim()
        if (q.isBlank()) return
        val source = _uiState.value.selectedSource
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true, isLoading = true, error = null) }
            try {
                val books = repository.search(source, q)
                _uiState.update { it.copy(results = books, isLoading = false, searched = true) }
            } catch (e: RavebsdPlugin.RavebsdException) {
                // A rejected key / definitive server answer: show the real reason.
                _uiState.update {
                    it.copy(
                        results = emptyList(),
                        isLoading = false,
                        searched = true,
                        error = e.message
                    )
                }
            } catch (_: DiscoveryException) {
                _uiState.update {
                    it.copy(
                        results = emptyList(),
                        isLoading = false,
                        searched = true,
                        error = "Couldn't reach the source. Check your connection and try again — your library is untouched."
                    )
                }
            }
        }
    }

    // ---- Saved / Wishlist Audiobooks ----

    fun toggleSaveBook(book: CatalogBook) {
        val current = _uiState.value.savedBooks
        val next = if (current.any { it.id == book.id }) {
            current.filterNot { it.id == book.id }
        } else {
            current + book
        }
        _uiState.update { it.copy(savedBooks = next) }
        // Persist the wishlist locally so it is available offline and on the
        // next launch without another catalog request.
        viewModelScope.launch(Dispatchers.IO) {
            try {
                NativeBridge.cacheJson(CACHE_SAVED_BOOKS, json.encodeToString(next))
            } catch (_: Exception) {
                // Non-fatal: saving still works for this session.
            }
        }
    }

    // ---- 30-Second Voice Preview Audition ----

    fun playVoiceSample(url: String?) {
        if (url.isNullOrBlank()) return

        if (_uiState.value.playingPreviewUrl == url && _uiState.value.isPreviewPlaying) {
            stopVoiceSample()
            return
        }

        stopVoiceSample()

        try {
            val player = MediaPlayer().apply {
                setDataSource(url)
                setOnPreparedListener { mp ->
                    mp.start()
                    _uiState.update { it.copy(playingPreviewUrl = url, isPreviewPlaying = true) }
                }
                setOnCompletionListener {
                    _uiState.update { it.copy(playingPreviewUrl = null, isPreviewPlaying = false) }
                }
                setOnErrorListener { _, _, _ ->
                    _uiState.update { it.copy(playingPreviewUrl = null, isPreviewPlaying = false) }
                    true
                }
                prepareAsync()
            }
            mediaPlayer = player
        } catch (_: Exception) {
            _uiState.update { it.copy(playingPreviewUrl = null, isPreviewPlaying = false) }
        }
    }

    fun stopVoiceSample() {
        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        } catch (_: Exception) {}
        mediaPlayer = null
        _uiState.update { it.copy(playingPreviewUrl = null, isPreviewPlaying = false) }
    }

    // ---- Tier 2 On-Demand Audio Release Resolver ----

    fun resolveBookAudio(book: CatalogBook) {
        _uiState.update {
            it.copy(
                resolvingBook = book,
                isResolving = true,
                candidateReleases = emptyList()
            )
        }
        viewModelScope.launch {
            try {
                val primaryQuery = book.toRavebsdQuery()
                // If a title+author query finds nothing (or only the wrong
                // volumes), retry with the bare series/title. Tracker search
                // engines vary in how they treat author punctuation.
                val fallbackQuery = (book.series?.name ?: book.title).trim()
                val queries = listOf(primaryQuery, fallbackQuery)
                    .filter { it.isNotBlank() }
                    .distinct()

                var verified: List<ResolvedRelease> = emptyList()
                for (query in queries) {
                    val rawHits = try {
                        repository.search(DiscoveryKeys.PLUGIN_RAVEBSD, query)
                    } catch (_: Exception) {
                        emptyList()
                    }
                    val scored = rawHits.mapNotNull { hit ->
                        NativeBridge.scoreRelease(
                            canonicalTitle = book.title,
                            canonicalAuthor = book.author,
                            canonicalNarrator = book.narrator,
                            canonicalSeries = book.series?.name,
                            canonicalVolume = book.series?.position ?: 0,
                            releaseId = hit.remoteId,
                            sourceName = "RaveBSD",
                            rawTitle = hit.title,
                            magnetUrl = null,
                            directUrl = null,
                            seeders = -1
                        )
                    }
                    // A release that names a different volume is a different
                    // book. Only verified releases are shown: an unverified
                    // title is usually a wrong volume or an unrelated edition.
                    verified = scored.filter { it.isVerified }
                    if (verified.isNotEmpty()) break
                }

                val ranked = verified.sortedWith(
                    compareByDescending<ResolvedRelease> { it.isVerified }
                        // One omnibus folder holds nearly the whole series, so a
                        // covering collection outranks a thin single-volume listing.
                        .thenByDescending { it.collectionCovers }
                        .thenByDescending { it.usabilityScore }
                        .thenByDescending { it.matchConfidence }
                        .thenByDescending { it.seeders ?: 0 }
                )

                _uiState.update {
                    it.copy(
                        candidateReleases = ranked,
                        isResolving = false
                    )
                }
            } catch (_: Exception) {
                _uiState.update { it.copy(isResolving = false) }
            }
        }
    }

    fun dismissResolving() {
        _uiState.update {
            it.copy(
                resolvingBook = null,
                candidateReleases = emptyList(),
                isResolving = false
            )
        }
    }

    // ---- Downloads (LibriVox + Archive.org single-file items only) ----

    fun downloadKey(book: DiscoveryBook): String = "${book.sourceId}:${book.remoteId}"

    /**
     * Row tap. RaveBSD items open a sheet and resolve the real link; other
     * sources keep their existing row actions (no detail sheet).
     */
    fun onBookClick(book: DiscoveryBook) {
        if (book.sourceId != DiscoveryKeys.PLUGIN_RAVEBSD) return
        _details.value = BookDetailsState(book = book, loading = true)
        viewModelScope.launch {
            val next = try {
                val link = repository.resolveRavebsd(book.remoteId)
                BookDetailsState(book = book, loading = false, resolved = link)
            } catch (e: RavebsdPlugin.RavebsdException) {
                BookDetailsState(
                    book = book,
                    loading = false,
                    error = e.message,
                    canRetry = e.retryable
                )
            } catch (_: Exception) {
                BookDetailsState(
                    book = book,
                    loading = false,
                    error = "Couldn't read this item's links. Check your connection and try again."
                )
            }
            _details.update { current ->
                if (current?.book?.remoteId == book.remoteId) next else current
            }
        }
    }

    fun dismissDetails() {
        _details.value = null
    }

    /** Tap on a row's download button: needs a library folder first. */
    fun onDownloadClick(book: DiscoveryBook, onNeedFolder: () -> Unit) {
        if (book.sourceId != DiscoveryKeys.PLUGIN_LIBRIVOX &&
            book.sourceId != DiscoveryKeys.PLUGIN_ARCHIVE_ORG
        ) return
        val key = downloadKey(book)
        if (_downloads.value[key] is DownloadUiState.Downloading) {
            downloadJobs[key]?.cancel() // second tap cancels
            return
        }
        viewModelScope.launch {
            val treeUri = libraryTreeUri()
            if (treeUri.isNullOrBlank()) {
                onNeedFolder()
                return@launch
            }
            _downloads.update { it + (key to DownloadUiState.Resolving) }
            try {
                val listing = withContext(Dispatchers.IO) {
                    ArchiveFiles.listAudio(http, book.remoteId)
                }
                if (listing.restricted) {
                    _downloads.update {
                        it + (key to DownloadUiState.Failed(
                            "This item isn't freely downloadable from the archive. Try another edition."
                        ))
                    }
                    return@launch
                }
                val files = listing.files
                when (val pick = ArchiveFiles.pick(files)) {
                    is ArchiveFiles.Pick.Single -> {
                        val subfolder = ArchiveFiles.safeSegment(book.title)
                        val fileName = ArchiveFiles.safeSegment(pick.file.name, 120)
                        val alreadyThere = withContext(Dispatchers.IO) {
                            SafDownload.exists(contentResolver(), treeUri, subfolder, fileName)
                        }
                        if (alreadyThere) {
                            _downloads.update { it + (key to DownloadUiState.Done("$subfolder/$fileName")) }
                            onLibraryChanged()
                        } else {
                            _confirm.value = PendingDownload(book, pick.file, subfolder, fileName)
                        }
                    }
                    is ArchiveFiles.Pick.Multi ->
                        _downloads.update {
                            it + (key to DownloadUiState.MultiPart(pick.files.size))
                        }
                    is ArchiveFiles.Pick.None ->
                        _downloads.update {
                            it + (key to DownloadUiState.Failed("No playable audio found for this item."))
                        }
                }
                if (_downloads.value[key] is DownloadUiState.Resolving) {
                    _downloads.update { it - key }
                }
            } catch (_: Exception) {
                _downloads.update {
                    it + (key to DownloadUiState.Failed("Couldn't reach the archive. Try again on Wi-Fi."))
                }
            }
        }
    }

    fun dismissConfirm() {
        _confirm.value?.let { pending ->
            val key = downloadKey(pending.book)
            if (_downloads.value[key] is DownloadUiState.Resolving) {
                _downloads.update { it - key }
            }
        }
        _confirm.value = null
    }

    fun confirmDownload() {
        val pending = _confirm.value ?: return
        _confirm.value = null
        val key = downloadKey(pending.book)
        val url = ArchiveFiles.downloadUrl(pending.book.remoteId, pending.file.name)
        val job = viewModelScope.launch {
            _downloads.update { it + (key to DownloadUiState.Downloading(0f)) }
            try {
                val treeUri = libraryTreeUri()
                    ?: throw com.book.player.discovery.download.DownloadException("No library folder")
                SafDownload.download(
                    contentResolver(), http, url, treeUri,
                    pending.subfolder, pending.fileName
                ) { read, total ->
                    val frac = if (total > 0) (read.toFloat() / total).coerceIn(0f, 1f) else -1f
                    _downloads.update { cur ->
                        if (cur[key] is DownloadUiState.Downloading) {
                            cur + (key to DownloadUiState.Downloading(frac))
                        } else cur
                    }
                }
                _downloads.update {
                    it + (key to DownloadUiState.Done("${pending.subfolder}/${pending.fileName}"))
                }
                onLibraryChanged()
            } catch (e: kotlinx.coroutines.CancellationException) {
                _downloads.update { it - key }
                throw e // keep cancellation cooperative
            } catch (e: Exception) {
                val msg = if (e is com.book.player.discovery.download.RestrictedException) {
                    "This item isn't freely downloadable from the archive. Try another edition."
                } else {
                    "Download failed. Your library is untouched."
                }
                _downloads.update { it + (key to DownloadUiState.Failed(msg)) }
            }
        }
        downloadJobs[key] = job
        job.invokeOnCompletion { downloadJobs.remove(key) }
    }

    fun dismissDownloadState(book: DiscoveryBook) {
        _downloads.update { it - downloadKey(book) }
    }

    override fun onCleared() {
        super.onCleared()
        stopVoiceSample()
    }
}

/** One file the user agreed to fetch (confirm dialog state). */
data class PendingDownload(
    val book: DiscoveryBook,
    val file: ArchiveFiles.IaFile,
    val subfolder: String,
    val fileName: String
) {
    val sizeLabel: String = ArchiveFiles.formatBytes(file.size)
}

sealed interface DownloadUiState {
    object Resolving : DownloadUiState
    data class Downloading(val fraction: Float) : DownloadUiState // -1 = unknown size
    data class Done(val path: String) : DownloadUiState
    data class Failed(val message: String) : DownloadUiState
    /** Item has N audio parts; V1 only fetches single-file items. */
    data class MultiPart(val parts: Int) : DownloadUiState
}
