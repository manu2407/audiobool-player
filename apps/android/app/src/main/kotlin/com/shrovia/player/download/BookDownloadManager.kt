package com.shrovia.player.download

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.shrovia.player.model.BookSummary
import com.shrovia.player.repository.ShroviaRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

sealed class DownloadState {
    object Idle : DownloadState()
    data class InProgress(val progress: Float, val currentTrack: Int, val totalTracks: Int) : DownloadState()
    data class Completed(val localDir: File) : DownloadState()
    data class Failed(val reason: String) : DownloadState()
}

class BookDownloadManager(
    private val context: Context,
    private val repository: ShroviaRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val workManager by lazy { WorkManager.getInstance(context.applicationContext) }

    private val _downloadStates = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    val downloadStates: StateFlow<Map<String, DownloadState>> = _downloadStates.asStateFlow()

    internal fun reportState(bookId: String, state: DownloadState) {
        _downloadStates.update { it + (bookId to state) }
    }

    fun getDownloadDir(bookId: String): File {
        val realId = bookId.removePrefix("kestrel-")
        return File(context.filesDir, "downloads/kestrel/$realId")
    }

    fun isBookDownloaded(bookId: String): Boolean {
        val dir = getDownloadDir(bookId)
        return File(dir, "complete.marker").exists()
    }

    fun getLocalTrackFile(bookId: String, trackIndex: Int, format: String = "m4b"): File? {
        val dir = getDownloadDir(bookId)
        if (!File(dir, "complete.marker").exists()) return null
        val preferred = File(dir, "track_$trackIndex.$format")
        if (preferred.exists() && preferred.length() > 0L) return preferred
        return dir.listFiles { _, name -> name.startsWith("track_$trackIndex.") }
            ?.firstOrNull { it.isFile && it.length() > 0L }
    }

    fun cancelDownload(bookId: String) {
        workManager.cancelUniqueWork(BookDownloadWorker.workName(bookId))
        // Keep .part files: cancelling pauses the download and a later tap
        // resumes via Range/If-Range instead of restarting from zero.
        // Explicit Remove (removeDownloadById) is what deletes the copy.
        reportState(bookId, DownloadState.Idle)
    }

    fun downloadBook(book: BookSummary) {
        val bookId = book.book_id
        if (isBookDownloaded(bookId)) {
            reportState(bookId, DownloadState.Completed(getDownloadDir(bookId)))
            return
        }

        val current = _downloadStates.value[bookId]
        if (current is DownloadState.InProgress) return

        reportState(bookId, DownloadState.InProgress(0f, 0, 1))

        val request = OneTimeWorkRequestBuilder<BookDownloadWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setInputData(
                workDataOf(
                    BookDownloadWorker.KEY_BOOK_ID to bookId,
                    BookDownloadWorker.KEY_TITLE to book.title,
                    BookDownloadWorker.KEY_FORMAT to book.format,
                    BookDownloadWorker.KEY_DURATION_MS to book.duration_ms
                )
            )
            .addTag(BookDownloadWorker.WORK_TAG)
            .build()

        workManager.enqueueUniqueWork(
            BookDownloadWorker.workName(bookId),
            ExistingWorkPolicy.KEEP,
            request
        )

        scope.launch {
            workManager.getWorkInfosForUniqueWorkFlow(BookDownloadWorker.workName(bookId))
                .collect { infos ->
                    val info = infos.firstOrNull() ?: return@collect
                    when (info.state) {
                        WorkInfo.State.ENQUEUED -> {
                            if (_downloadStates.value[bookId] !is DownloadState.InProgress) {
                                reportState(bookId, DownloadState.InProgress(0f, 0, 1))
                            }
                        }
                        WorkInfo.State.SUCCEEDED -> {
                            val dir = getDownloadDir(bookId)
                            if (File(dir, "complete.marker").exists()) {
                                reportState(bookId, DownloadState.Completed(dir))
                            }
                        }
                        WorkInfo.State.CANCELLED -> {
                            reportState(bookId, DownloadState.Idle)
                        }
                        WorkInfo.State.FAILED -> {
                            if (_downloadStates.value[bookId] !is DownloadState.Failed) {
                                reportState(bookId, DownloadState.Failed("Download failed"))
                            }
                        }
                        else -> {}
                    }
                }
        }
    }

    fun removeDownload(book: BookSummary) {
        removeDownloadById(book.book_id)
    }

    fun removeDownloadById(bookId: String) {
        workManager.cancelUniqueWork(BookDownloadWorker.workName(bookId))
        scope.launch {
            try {
                val targetDir = getDownloadDir(bookId)
                if (targetDir.exists()) {
                    targetDir.deleteRecursively()
                }
                repository.removeBookDownload(bookId)
                repository.fetchBooks()
                reportState(bookId, DownloadState.Idle)
                Log.d("BookDownloadManager", "Removed download for $bookId")
            } catch (e: Exception) {
                Log.e("BookDownloadManager", "Error removing download for $bookId", e)
            }
        }
    }
}
