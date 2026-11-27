package com.shrovia.player.ui.repair

import android.app.Application
import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shrovia.player.bridge.M4bBookInfo
import com.shrovia.player.bridge.M4bToolBridge
import com.shrovia.player.model.BookSummary
import com.shrovia.player.repository.ShroviaRepository
import com.shrovia.player.repository.LibraryRepository
import com.shrovia.player.util.StoragePathResolver
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import java.io.File

enum class RepairPhase {
    Idle,
    Analyzing,
    InspectingMetadata,
    InspectingChapters,
    Repairing,
    Done,
    Error
}

data class RepairUiState(
    val books: List<BookSummary> = emptyList(),
    val selectedBook: BookSummary? = null,
    val phase: RepairPhase = RepairPhase.Idle,
    val info: M4bBookInfo? = null,
    val repairedPath: String? = null,
    val replaceError: String? = null,
    val errorMessage: String? = null
)

class RepairViewModel(
    private val repository: ShroviaRepository,
    private val application: Application
) : ViewModel() {

    private val _uiState = MutableStateFlow(RepairUiState())
    val uiState: StateFlow<RepairUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.books.collect { books ->
                val m4bBooks = books.filter { it.format.equals("m4b", ignoreCase = true) }
                _uiState.update {
                    val selectedStillExists = it.selectedBook?.let { selected ->
                        m4bBooks.any { b -> b.book_id == selected.book_id }
                    } ?: false
                    it.copy(
                        books = m4bBooks,
                        selectedBook = if (selectedStillExists) it.selectedBook else m4bBooks.firstOrNull()
                    )
                }
            }
        }
    }

    fun selectBook(book: BookSummary) {
        _uiState.update { it.copy(selectedBook = book, phase = RepairPhase.Idle, info = null, repairedPath = null, errorMessage = null) }
    }

    fun runRepair() {
        val book = _uiState.value.selectedBook ?: return
        viewModelScope.launch {
            val input = book.file_path
            val stem = input.removeSuffix(".m4b")
            val output = "$stem.fixed.m4b"

            _uiState.update { it.copy(phase = RepairPhase.Analyzing, info = null, repairedPath = null, errorMessage = null) }
            delay(1100)

            val info = withContext(Dispatchers.IO) { M4bToolBridge.inspect(input) }
            if (info == null) {
                val error = withContext(Dispatchers.IO) { M4bToolBridge.inspectError(input) }
                _uiState.update {
                    it.copy(
                        phase = RepairPhase.Error,
                        errorMessage = error?.reason ?: "Could not analyze this file. It may not be a valid M4B audiobook."
                    )
                }
                return@launch
            }

            _uiState.update { it.copy(phase = RepairPhase.InspectingMetadata, info = info) }
            delay(800)
            _uiState.update { it.copy(phase = RepairPhase.InspectingChapters) }
            delay(600)

            _uiState.update { it.copy(phase = RepairPhase.Repairing) }
            val result = withContext(Dispatchers.IO) {
                File(output).delete()
                M4bToolBridge.fix(input, output)
            }

            result.fold(
                onSuccess = { repaired ->
                    _uiState.update {
                        it.copy(phase = RepairPhase.Done, repairedPath = output, info = repaired)
                    }
                    repository.fetchBooks()
                },
                onFailure = { e ->
                    val error = withContext(Dispatchers.IO) { M4bToolBridge.fixError(input, output) }
                    _uiState.update {
                        it.copy(
                            phase = RepairPhase.Error,
                            errorMessage = error?.reason ?: e.message ?: "Repair failed."
                        )
                    }
                }
            )
        }
    }

    fun resetRepair() {
        _uiState.update { it.copy(phase = RepairPhase.Idle, info = null, repairedPath = null, errorMessage = null) }
    }

    fun refreshLibrary() {
        viewModelScope.launch {
            repository.fetchBooks()
        }
    }

    fun replaceOriginal() {
        val fixed = _uiState.value.repairedPath ?: return
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                val fixedFile = File(fixed)
                if (!fixedFile.exists()) return@withContext Pair(fixed, "The repaired copy is missing.")
                val folder = fixedFile.parentFile ?: return@withContext Pair(fixed, "Could not locate the repaired copy's folder.")
                var stem = fixed.removeSuffix(".m4b")
                while (stem.endsWith(".fixed")) stem = stem.removeSuffix(".fixed")

                val treeUri = repository.getSetting("library_tree_uri")
                    ?.let { runCatching { Uri.parse(it) }.getOrNull() }
                    ?.takeIf { it.scheme == "content" }
                if (treeUri == null) {
                    return@withContext Pair(
                        fixed,
                        "This needs folder access. Pick your library folder once from Settings, then try again."
                    )
                }
                val root = StoragePathResolver.resolveTreeUri(application, treeUri)
                if (root == null || !fixedFile.absolutePath.startsWith(root)) {
                    return@withContext Pair(fixed, "The repaired copy is outside your granted library folder.")
                }
                val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
                    ?: return@withContext Pair(fixed, "Could not read your library folder access.")
                val resolver = application.contentResolver

                fun docUri(path: String): Uri? {
                    val rel = path.removePrefix(root).trimStart('/')
                    return DocumentsContract.buildDocumentUriUsingTree(treeUri, "$rootDocId/$rel")
                }

                folder.listFiles()?.forEach { f ->
                    if (f.name == "$stem.m4b" || f.name.startsWith("$stem.fixed")) {
                        if (f.absolutePath == fixedFile.absolutePath) return@forEach
                        docUri(f.absolutePath)?.let { uri ->
                            runCatching { DocumentsContract.deleteDocument(resolver, uri) }
                        }
                    }
                }

                val fixedUri = docUri(fixedFile.absolutePath)
                    ?: return@withContext Pair(fixed, "Could not resolve the repaired copy.")
                val renamed = runCatching {
                    DocumentsContract.renameDocument(resolver, fixedUri, "$stem.m4b")
                }.getOrNull()
                if (renamed == null) return@withContext Pair(fixed, "Could not move the repaired copy into place.")
                Pair("$folder/$stem.m4b", null)
            }
            if (outcome.second == null) {
                _uiState.update { it.copy(repairedPath = outcome.first, replaceError = null) }
                repository.fetchBooks()
            } else {
                _uiState.update { it.copy(replaceError = outcome.second) }
            }
        }
    }
}