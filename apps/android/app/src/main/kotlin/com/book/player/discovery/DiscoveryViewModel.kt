package com.book.player.discovery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.book.player.discovery.download.ArchiveFiles
import com.book.player.discovery.download.SafDownload
import com.book.player.discovery.plugins.RavebsdPlugin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

data class DiscoveryUiState(
    val query: String = "",
    val selectedSource: String = DiscoveryKeys.PLUGIN_LIBRIVOX,
    val results: List<DiscoveryBook> = emptyList(),
    val isLoading: Boolean = false,
    val searched: Boolean = false,
    /** Non-null when the last search failed (offline, DNS, TLS). */
    val error: String? = null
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
    private val http: OkHttpClient = DiscoveryRepository.defaultClient(),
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
    private val downloadJobs = mutableMapOf<String, Job>()

    /** Keyed by "$sourceId:$remoteId". */
    private val _downloads = MutableStateFlow<Map<String, DownloadUiState>>(emptyMap())
    val downloads: StateFlow<Map<String, DownloadUiState>> = _downloads.asStateFlow()

    /** Pending size-confirmation dialog. */
    private val _confirm = MutableStateFlow<PendingDownload?>(null)
    val confirm: StateFlow<PendingDownload?> = _confirm.asStateFlow()

    /** Item detail sheet (RaveBSD: resolves the magnet/direct link on open). */
    private val _details = MutableStateFlow<BookDetailsState?>(null)
    val details: StateFlow<BookDetailsState?> = _details.asStateFlow()

    fun onQueryChanged(q: String) {
        _uiState.update { it.copy(query = q, error = null) }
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
            _uiState.update { it.copy(isLoading = true, error = null) }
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
