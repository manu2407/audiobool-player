package com.shrovia.player.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.shrovia.player.ShroviaApp
import com.shrovia.player.kestrel.KestrelKeys
import com.shrovia.player.kestrel.KestrelPlugin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

class BookDownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    override suspend fun doWork(): Result {
        val bookId = inputData.getString(KEY_BOOK_ID)?.takeIf { it.isNotBlank() } ?: return Result.failure()
        val title = inputData.getString(KEY_TITLE) ?: bookId.removePrefix("kestrel-")
        val format = inputData.getString(KEY_FORMAT) ?: "m4b"
        val durationMs = inputData.getLong(KEY_DURATION_MS, 0L)

        val app = applicationContext as? ShroviaApp ?: return Result.failure()
        val repository = app.repository
        val downloadManager = app.downloadManager
        val httpClient = ShroviaApp.getOrCreateStreamingHttpClient().newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()

        ensureChannel()
        setForeground(createForegroundInfo(bookId, title, 0, 1, 1))
        downloadManager.reportState(bookId, DownloadState.InProgress(0f, 0, 1))

        val targetDir = downloadManager.getDownloadDir(bookId)
        try {
            if (File(targetDir, "complete.marker").exists()) {
                downloadManager.reportState(bookId, DownloadState.Completed(targetDir))
                return Result.success()
            }

            val realId = bookId.removePrefix("kestrel-")
            val endpoint = repository.resolveFastestKestrelEndpoint()
                ?: repository.getEffectiveKestrelEndpoint(repository.getSetting(KestrelKeys.KESTREL_ENDPOINT_KEY))
            val token = repository.getSetting(KestrelKeys.KESTREL_API_KEY_KEY)
                ?: KestrelPlugin.DEFAULT_API_KEY

            if (!targetDir.exists()) {
                targetDir.mkdirs()
            }

            val tracks = KestrelPlugin.getTracks(httpClient, endpoint, token, realId).ifEmpty {
                listOf(
                    KestrelPlugin.KestrelTrack(
                        index = 0,
                        format = format,
                        durationSec = durationMs / 1000L
                    )
                )
            }
            repository.cacheKestrelTracks(bookId, tracks)

            val totalTracks = tracks.size
            var totalBytesDownloaded = 0L
            var lastNotifyMs = 0L

            for ((idx, track) in tracks.withIndex()) {
                if (!currentCoroutineContext().isActive || isStopped) {
                    throw CancellationException("Download cancelled")
                }
                val streamUrl = KestrelPlugin.buildStreamUrl(endpoint, realId, track.index, token)
                val formatExt = if (track.format.isNotBlank()) track.format else format
                val trackFile = File(targetDir, "track_${track.index}.$formatExt")

                if (trackFile.exists() && trackFile.length() > 0L) {
                    totalBytesDownloaded += trackFile.length()
                    val progress = ((idx + 1).toFloat() / totalTracks.toFloat()).coerceIn(0f, 0.99f)
                    downloadManager.reportState(bookId, DownloadState.InProgress(progress, idx + 1, totalTracks))
                    continue
                }

                val partFileName = DownloadResumeHelper.buildPartFileName(track.index, formatExt, track.contentEtag)
                val tempFile = File(targetDir, partFileName)
                DownloadResumeHelper.cleanupStalePartFiles(targetDir, track.index, partFileName)

                DownloadResumeHelper.downloadTrackResumable(
                    httpClient = httpClient,
                    streamUrl = streamUrl,
                    etagRaw = track.contentEtag,
                    tempFile = tempFile,
                    destFile = trackFile,
                    isCancelled = { !currentCoroutineContext().isActive || isStopped },
                    onBytesTransferred = { bytesWritten, expectedTotal ->
                        val trackFraction = if (expectedTotal > 0L) {
                            (bytesWritten.toFloat() / expectedTotal.toFloat()).coerceIn(0f, 1f)
                        } else {
                            0.5f
                        }
                        val overallProgress = ((idx.toFloat() + trackFraction) / totalTracks.toFloat())
                            .coerceIn(0f, 0.99f)
                        downloadManager.reportState(
                            bookId,
                            DownloadState.InProgress(overallProgress, idx + 1, totalTracks)
                        )
                        val now = System.currentTimeMillis()
                        if (now - lastNotifyMs >= 500L) {
                            lastNotifyMs = now
                            val pct = (overallProgress * 100).toInt()
                            setProgress(workDataOf(KEY_PROGRESS to overallProgress))
                            setForegroundAsync(createForegroundInfo(bookId, title, pct, idx + 1, totalTracks))
                        }
                    }
                )
                totalBytesDownloaded += trackFile.length()
            }

            val tracksJson = json.encodeToString(ListSerializer(KestrelPlugin.KestrelTrack.serializer()), tracks)
            val chapters = try {
                KestrelPlugin.getChapters(httpClient, endpoint, token, bookId)
            } catch (e: Exception) {
                Log.w("BookDownloadWorker", "Failed to fetch chapters for $bookId", e)
                emptyList()
            }
            if (chapters.isNotEmpty()) {
                repository.saveChapters(bookId, chapters)
            }
            repository.saveBookDownload(
                bookId = bookId,
                localDir = targetDir.absolutePath,
                tracksJson = tracksJson,
                totalBytes = totalBytesDownloaded
            )

            File(targetDir, "complete.marker")
                .writeText("completed_at=${System.currentTimeMillis()}\ntracks=$totalTracks")

            downloadManager.reportState(bookId, DownloadState.Completed(targetDir))
            Log.d("BookDownloadWorker", "Successfully downloaded $bookId ($totalTracks tracks, $totalBytesDownloaded bytes)")
            return Result.success()
        } catch (_: CancellationException) {
            // Keep .part files so a later downloadBook() resumes (Range/
            // If-Range) instead of restarting from zero; system stops
            // (constraints/network loss) land here too and must not wipe
            // resumable progress. Explicit Remove deletes the copy instead.
            downloadManager.reportState(bookId, DownloadState.Idle)
            Log.d("BookDownloadWorker", "Cancelled download for $bookId")
            return Result.failure()
        } catch (e: Exception) {
            Log.e("BookDownloadWorker", "Error downloading book $bookId (attempt $runAttemptCount)", e)
            return if (runAttemptCount < 2) {
                Result.retry()
            } else {
                downloadManager.reportState(
                    bookId,
                    DownloadState.Failed(e.localizedMessage ?: "Download failed")
                )
                Result.failure()
            }
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Offline Audiobook Downloads",
                    NotificationManager.IMPORTANCE_LOW
                )
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun createForegroundInfo(
        bookId: String,
        title: String,
        percent: Int,
        trackIndex: Int,
        totalTracks: Int
    ): ForegroundInfo {
        val subtitle = if (totalTracks > 1) {
            "Track $trackIndex of $totalTracks · $percent%"
        } else {
            "$percent% downloaded"
        }
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Downloading $title")
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, percent.coerceIn(0, 100), percent == 0)
            .build()

        val notifId = NOTIF_ID_BASE + (bookId.hashCode() and 0x0FFF)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notifId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notifId, notification)
        }
    }

    companion object {
        const val WORK_TAG = "kestrel_download"
        const val KEY_BOOK_ID = "book_id"
        const val KEY_TITLE = "title"
        const val KEY_FORMAT = "format"
        const val KEY_DURATION_MS = "duration_ms"
        const val KEY_PROGRESS = "progress"
        private const val CHANNEL_ID = "shrovia_downloads"
        private const val NOTIF_ID_BASE = 4100

        fun workName(bookId: String): String = "download_$bookId"
    }
}

internal object DownloadResumeHelper {
    private val CONTENT_RANGE_TOTAL_RE = Regex("""bytes\s+(?:\*|\d+-\d+)/(\d+)""")

    fun buildPartFileName(trackIndex: Int, formatExt: String, contentEtag: String?): String {
        val etagShort = contentEtag
            ?.trim()
            ?.trim('"')
            ?.replace(Regex("[^A-Za-z0-9_-]"), "")
            ?.take(12)
            ?.ifBlank { null }
            ?: "noetag"
        return "track_${trackIndex}_${formatExt}_$etagShort.part"
    }

    fun cleanupStalePartFiles(dir: File, trackIndex: Int, keepName: String) {
        val prefix = "track_${trackIndex}_"
        dir.listFiles()?.forEach { child ->
            if (child.name.startsWith(prefix) && child.name.endsWith(".part") && child.name != keepName) {
                child.delete()
            }
        }
    }

    fun parseContentRangeTotal(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        return CONTENT_RANGE_TOTAL_RE.find(header.trim())
            ?.groupValues
            ?.getOrNull(1)
            ?.toLongOrNull()
    }

    suspend fun downloadTrackResumable(
        httpClient: OkHttpClient,
        streamUrl: String,
        etagRaw: String?,
        tempFile: File,
        destFile: File,
        isCancelled: suspend () -> Boolean,
        onBytesTransferred: suspend (writtenTotal: Long, expectedTotal: Long) -> Unit
    ) {
        val cleanEtag = etagRaw?.trim()?.trim('"')?.takeIf { it.isNotBlank() }

        for (attempt in 0..1) {
            val existingBytes = if (tempFile.exists()) tempFile.length() else 0L
            val reqBuilder = Request.Builder().url(streamUrl).get()
            if (existingBytes > 0L) {
                reqBuilder.header("Range", "bytes=$existingBytes-")
                if (cleanEtag != null) {
                    reqBuilder.header("If-Range", "\"$cleanEtag\"")
                }
            }

            var shouldRetryFresh = false
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                when (resp.code) {
                    416 -> {
                        val total = parseContentRangeTotal(resp.header("Content-Range"))
                        if (total != null && existingBytes == total && existingBytes > 0L) {
                            if (!tempFile.renameTo(destFile)) {
                                throw IOException("Failed to finalize completed track ${destFile.name}")
                            }
                            return
                        }
                        tempFile.delete()
                        if (attempt == 0) {
                            shouldRetryFresh = true
                        } else {
                            throw IOException("Range not satisfiable (HTTP 416) for ${destFile.name}")
                        }
                    }
                    206, 200 -> {
                        val append = resp.code == 206 && existingBytes > 0L
                        val body = resp.body ?: throw IOException("Empty body for ${destFile.name}")
                        val bodyLen = body.contentLength()
                        val startOffset = if (append) existingBytes else 0L
                        val expectedTotal = if (append) {
                            parseContentRangeTotal(resp.header("Content-Range"))
                                ?: if (bodyLen > 0L) startOffset + bodyLen else -1L
                        } else {
                            bodyLen
                        }

                        var transferred = startOffset
                        body.byteStream().use { input ->
                            FileOutputStream(tempFile, append).use { output ->
                                val buffer = ByteArray(32 * 1024)
                                var read: Int
                                while (input.read(buffer).also { read = it } != -1) {
                                    if (isCancelled()) {
                                        throw CancellationException("Download cancelled")
                                    }
                                    output.write(buffer, 0, read)
                                    transferred += read
                                    onBytesTransferred(transferred, expectedTotal)
                                }
                                output.flush()
                            }
                        }
                        if (expectedTotal > 0L && tempFile.length() < expectedTotal) {
                            throw IOException("Incomplete download (${tempFile.length()}/$expectedTotal bytes) for ${destFile.name}")
                        }
                        if (destFile.exists()) destFile.delete()
                        if (!tempFile.renameTo(destFile)) {
                            throw IOException("Failed moving ${tempFile.name} to ${destFile.name}")
                        }
                        return
                    }
                    else -> throw IOException("Failed downloading ${destFile.name}: HTTP ${resp.code}")
                }
            }
            if (!shouldRetryFresh) break
        }
    }
}
