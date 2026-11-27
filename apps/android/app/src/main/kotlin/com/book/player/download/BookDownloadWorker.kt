package com.book.player.download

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
import com.book.player.BookPlayerApp
import com.book.player.discovery.DiscoveryKeys
import com.book.player.discovery.plugins.KestrelPlugin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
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

        val app = applicationContext as? BookPlayerApp ?: return Result.failure()
        val repository = app.repository
        val downloadManager = app.downloadManager
        val httpClient = BookPlayerApp.getOrCreateHttpClient().newBuilder()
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
            val endpoint = repository.getEffectiveKestrelEndpoint(
                repository.getSetting(DiscoveryKeys.KESTREL_ENDPOINT_KEY)
            )
            val token = repository.getSetting(DiscoveryKeys.KESTREL_API_KEY_KEY)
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
                val tempFile = File(targetDir, "track_${track.index}.$formatExt.part")

                if (trackFile.exists() && trackFile.length() > 0L) {
                    totalBytesDownloaded += trackFile.length()
                    val progress = ((idx + 1).toFloat() / totalTracks.toFloat()).coerceIn(0f, 0.99f)
                    downloadManager.reportState(bookId, DownloadState.InProgress(progress, idx + 1, totalTracks))
                    continue
                }

                val req = Request.Builder().url(streamUrl).get().build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw java.io.IOException("Failed downloading track ${track.index}: HTTP ${resp.code}")
                    }
                    val body = resp.body ?: throw java.io.IOException("Empty body for track ${track.index}")
                    val trackContentLength = body.contentLength()
                    var trackBytesRead = 0L

                    body.byteStream().use { input ->
                        FileOutputStream(tempFile).use { output ->
                            val buffer = ByteArray(32 * 1024)
                            var read: Int
                            while (input.read(buffer).also { read = it } != -1) {
                                if (!currentCoroutineContext().isActive || isStopped) {
                                    throw CancellationException("Download cancelled")
                                }
                                output.write(buffer, 0, read)
                                trackBytesRead += read
                                totalBytesDownloaded += read

                                val trackFraction = if (trackContentLength > 0) {
                                    trackBytesRead.toFloat() / trackContentLength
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
                            output.flush()
                        }
                    }
                }

                if (tempFile.exists()) {
                    tempFile.renameTo(trackFile)
                }
            }

            File(targetDir, "complete.marker")
                .writeText("completed_at=${System.currentTimeMillis()}\ntracks=$totalTracks")

            val tracksJson = json.encodeToString(ListSerializer(KestrelPlugin.KestrelTrack.serializer()), tracks)
            val chapters = try {
                KestrelPlugin.getChapters(httpClient, endpoint, token, bookId)
            } catch (_: Exception) {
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

            downloadManager.reportState(bookId, DownloadState.Completed(targetDir))
            Log.d("BookDownloadWorker", "Successfully downloaded $bookId ($totalTracks tracks, $totalBytesDownloaded bytes)")
            return Result.success()
        } catch (_: CancellationException) {
            if (targetDir.exists() && !File(targetDir, "complete.marker").exists()) {
                targetDir.deleteRecursively()
            }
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
        private const val CHANNEL_ID = "bookplayer_downloads"
        private const val NOTIF_ID_BASE = 4100

        fun workName(bookId: String): String = "download_$bookId"
    }
}
