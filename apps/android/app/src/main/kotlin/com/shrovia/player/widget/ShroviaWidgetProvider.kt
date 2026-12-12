package com.shrovia.player.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.net.Uri
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.shrovia.player.ShroviaApp
import com.shrovia.player.MainActivity
import com.shrovia.player.R
import com.shrovia.player.bridge.JsonResponse
import com.shrovia.player.bridge.NativeBridge
import com.shrovia.player.model.BookSummary
import com.shrovia.player.playback.PlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Modern glassmorphic home-screen widget wired to the real library store and [PlaybackService].
 *
 * Inspired by the floating dark translucent player card:
 * - Rounded card container with dark translucent glass backdrop
 * - 14dp rounded cover artwork thumbnail (or book placeholder)
 * - Clean title and author typography
 * - Slim progress bar with current and total duration timestamps
 * - Floating tactile pill container housing rewind (15s), prominent play/pause, and forward (30s)
 * - Deeply connected to app state: even when idle or closed, shows the latest active/played book
 *   and starts playback immediately on tap.
 */
class ShroviaWidgetProvider : AppWidgetProvider() {

    private val providerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            setStaticButtons(context, appWidgetManager, appWidgetId)
        }
        val pendingResult = goAsync()
        providerScope.launch(Dispatchers.IO) {
            try {
                refreshWidgetStateAsync(context)
            } finally {
                try {
                    pendingResult.finish()
                } catch (_: Exception) {
                }
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        if (action == AppWidgetManager.ACTION_APPWIDGET_UPDATE) return

        when (action) {
            ACTION_TOGGLE, ACTION_REWIND, ACTION_FORWARD, ACTION_UPDATE_ALL -> {
                val pendingResult = goAsync()
                providerScope.launch(Dispatchers.IO) {
                    try {
                        when (action) {
                            ACTION_TOGGLE -> handleToggle(context)
                            ACTION_REWIND -> handleRewind(context)
                            ACTION_FORWARD -> handleForward(context)
                            ACTION_UPDATE_ALL -> refreshWidgetStateAsync(context)
                        }
                    } finally {
                        try {
                            pendingResult.finish()
                        } catch (_: Exception) {
                        }
                    }
                }
            }
        }
    }

    private fun setStaticButtons(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int
    ) {
        val views = RemoteViews(context.packageName, R.layout.widget_shrovia)
        views.setOnClickPendingIntent(R.id.widget_root, openAppPendingIntent(context, "root"))
        views.setOnClickPendingIntent(R.id.widget_cover, openAppPendingIntent(context, "cover"))
        views.setOnClickPendingIntent(R.id.widget_title_block, openAppPendingIntent(context, "title"))
        views.setOnClickPendingIntent(R.id.widget_title, openAppPendingIntent(context, "title"))
        views.setOnClickPendingIntent(R.id.widget_author, openAppPendingIntent(context, "author"))
        views.setOnClickPendingIntent(R.id.widget_toggle, controlPendingIntent(context, ACTION_TOGGLE, 1))
        views.setOnClickPendingIntent(R.id.widget_rewind, controlPendingIntent(context, ACTION_REWIND, 2))
        views.setOnClickPendingIntent(R.id.widget_forward, controlPendingIntent(context, ACTION_FORWARD, 3))
        try {
            manager.updateAppWidget(appWidgetId, views)
        } catch (_: Exception) {
        }
    }

    private fun openAppPendingIntent(context: Context, tag: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setAction(MainActivity.ACTION_OPEN_PLAYER)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            context,
            tag.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun controlPendingIntent(context: Context, action: String, code: Int): PendingIntent {
        val intent = Intent(context, ShroviaWidgetProvider::class.java).setAction(action)
        return PendingIntent.getBroadcast(
            context,
            code,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private suspend fun handleToggle(context: Context) {
        val controller = getActiveMediaController(context)
        val hasActiveMedia = controller != null && (
            controller.currentMediaItem != null ||
            !controller.mediaMetadata.title.isNullOrBlank()
        )

        if (controller != null && hasActiveMedia) {
            withContext(Dispatchers.Main) {
                try {
                    if (controller.isPlaying) {
                        controller.pause()
                    } else {
                        controller.play()
                    }
                } finally {
                    try {
                        controller.release()
                    } catch (_: Exception) {
                    }
                }
            }
            delay(250)
            refreshWidgetStateAsync(context)
            return
        }

        try {
            controller?.release()
        } catch (_: Exception) {
        }

        // Session is idle / empty: resolve latest active or recent book from DB
        val candidate = resolveActiveOrLatestBook(context) ?: return
        val app = context.applicationContext as? ShroviaApp ?: return
        val artworkData = loadArtworkBytes(candidate.cover_art_path, candidate.file_path)

        withContext(Dispatchers.Main) {
            app.playbackManager.loadMediaItem(
                uri = candidate.file_path,
                title = candidate.title,
                artist = candidate.author,
                startPositionMs = candidate.resume_position_ms ?: 0L,
                artworkUri = candidate.cover_art_path?.let { Uri.fromFile(File(it)) },
                artworkData = artworkData,
                album = candidate.album,
                autoPlay = true
            )
        }

        val coverBitmap = loadCoverBitmap(context, candidate.cover_art_path, candidate.file_path)
        updateAllWidgets(
            context = context,
            title = candidate.title,
            author = candidate.author ?: candidate.narrator ?: "Shrovia",
            playing = true,
            position = candidate.resume_position_ms ?: 0L,
            duration = candidate.duration_ms,
            coverBitmap = coverBitmap
        )
    }

    private suspend fun handleRewind(context: Context) {
        val controller = getActiveMediaController(context)
        val hasActiveMedia = controller != null && (
            controller.currentMediaItem != null ||
            !controller.mediaMetadata.title.isNullOrBlank()
        )

        if (controller != null && hasActiveMedia) {
            withContext(Dispatchers.Main) {
                try {
                    val target = (controller.currentPosition - 15_000L).coerceAtLeast(0L)
                    controller.seekTo(target)
                } finally {
                    try {
                        controller.release()
                    } catch (_: Exception) {
                    }
                }
            }
            delay(200)
            refreshWidgetStateAsync(context)
            return
        }

        try {
            controller?.release()
        } catch (_: Exception) {
        }

        // Idle: update position in repository and widget
        val candidate = resolveActiveOrLatestBook(context) ?: return
        val app = context.applicationContext as? ShroviaApp ?: return
        val current = candidate.resume_position_ms ?: 0L
        val target = (current - 15_000L).coerceAtLeast(0L)
        app.repository.savePlaybackState(candidate.book_id, target, candidate.duration_ms)

        val coverBitmap = loadCoverBitmap(context, candidate.cover_art_path, candidate.file_path)
        updateAllWidgets(
            context = context,
            title = candidate.title,
            author = candidate.author ?: candidate.narrator ?: "Shrovia",
            playing = false,
            position = target,
            duration = candidate.duration_ms,
            coverBitmap = coverBitmap
        )
    }

    private suspend fun handleForward(context: Context) {
        val controller = getActiveMediaController(context)
        val hasActiveMedia = controller != null && (
            controller.currentMediaItem != null ||
            !controller.mediaMetadata.title.isNullOrBlank()
        )

        if (controller != null && hasActiveMedia) {
            withContext(Dispatchers.Main) {
                try {
                    val target = controller.currentPosition + 30_000L
                    controller.seekTo(target)
                } finally {
                    try {
                        controller.release()
                    } catch (_: Exception) {
                    }
                }
            }
            delay(200)
            refreshWidgetStateAsync(context)
            return
        }

        try {
            controller?.release()
        } catch (_: Exception) {
        }

        // Idle: update position in repository and widget
        val candidate = resolveActiveOrLatestBook(context) ?: return
        val app = context.applicationContext as? ShroviaApp ?: return
        val current = candidate.resume_position_ms ?: 0L
        val target = (current + 30_000L).coerceAtMost(candidate.duration_ms)
        app.repository.savePlaybackState(candidate.book_id, target, candidate.duration_ms)

        val coverBitmap = loadCoverBitmap(context, candidate.cover_art_path, candidate.file_path)
        updateAllWidgets(
            context = context,
            title = candidate.title,
            author = candidate.author ?: candidate.narrator ?: "Shrovia",
            playing = false,
            position = target,
            duration = candidate.duration_ms,
            coverBitmap = coverBitmap
        )
    }

    private suspend fun refreshWidgetStateAsync(context: Context) {
        val manager = try {
            AppWidgetManager.getInstance(context)
        } catch (_: Exception) {
            null
        }
        val widgetIds = try {
            manager?.getAppWidgetIds(ComponentName(context, ShroviaWidgetProvider::class.java))
        } catch (_: Exception) {
            null
        }
        if (widgetIds == null || widgetIds.isEmpty()) {
            return
        }

        val controller = getActiveMediaController(context)
        val hasActiveMedia = controller != null && (
            controller.currentMediaItem != null ||
            !controller.mediaMetadata.title.isNullOrBlank()
        )

        if (controller != null && hasActiveMedia) {
            val title = controller.mediaMetadata.title?.toString()?.takeIf { it.isNotBlank() }
                ?: controller.mediaMetadata.displayTitle?.toString()
                ?: "Shrovia"
            val author = controller.mediaMetadata.artist?.toString()?.takeIf { it.isNotBlank() }
                ?: "Audiobook"
            val playing = controller.isPlaying
            val position = controller.currentPosition.coerceAtLeast(0L)
            val duration = controller.duration.takeIf { it > 0 } ?: 0L

            val density = context.resources.displayMetrics.density
            var coverBitmap: Bitmap? = null
            try {
                val data = controller.mediaMetadata.artworkData
                val uri = controller.mediaMetadata.artworkUri
                if (data != null && data.isNotEmpty()) {
                    val raw = BitmapFactory.decodeByteArray(data, 0, data.size)
                    coverBitmap = raw?.let { getRoundedCornerBitmap(it, 14f, density) }
                } else if (uri != null && uri.path != null && File(uri.path!!).exists()) {
                    coverBitmap = loadCoverBitmap(context, uri.path, null)
                }
            } catch (_: Exception) {
            }

            try {
                controller.release()
            } catch (_: Exception) {
            }

            if (coverBitmap == null) {
                val candidate = resolveActiveOrLatestBook(context)
                if (candidate != null) {
                    coverBitmap = loadCoverBitmap(context, candidate.cover_art_path, candidate.file_path)
                }
            }

            updateAllWidgets(context, title, author, playing, position, duration, coverBitmap)
            return
        }

        try {
            controller?.release()
        } catch (_: Exception) {
        }

        // Idle session: populate from real book library
        val candidate = resolveActiveOrLatestBook(context)
        if (candidate != null) {
            val coverBitmap = loadCoverBitmap(context, candidate.cover_art_path, candidate.file_path)
            updateAllWidgets(
                context = context,
                title = candidate.title,
                author = candidate.author ?: candidate.narrator ?: "Shrovia",
                playing = false,
                position = candidate.resume_position_ms ?: 0L,
                duration = candidate.duration_ms,
                coverBitmap = coverBitmap
            )
        } else {
            updateAllWidgets(
                context = context,
                title = "Shrovia",
                author = "No books in library",
                playing = false,
                position = 0L,
                duration = 0L,
                coverBitmap = null
            )
        }
    }

    private suspend fun resolveActiveOrLatestBook(context: Context): BookSummary? = withContext(Dispatchers.IO) {
        val app = context.applicationContext as? ShroviaApp ?: return@withContext null
        var list = app.repository.books.value
        if (list.isEmpty()) {
            try {
                app.repository.fetchBooks()
                list = app.repository.books.value
            } catch (_: Exception) {
            }
        }
        if (list.isEmpty()) {
            try {
                val dbPath = ShroviaApp.migrateLegacyDatabaseIfNeeded(context.filesDir).absolutePath
                NativeBridge.openLibraryStore(dbPath)
                val jsonStr = NativeBridge.listBooks()
                val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
                val parsed = json.decodeFromString<JsonResponse<List<BookSummary>>>(jsonStr)
                if (parsed.ok) {
                    list = parsed.data ?: emptyList()
                } else {
                    android.util.Log.w("ShroviaWidget", "listBooks ok=false from Rust: ${parsed.error}")
                    list = emptyList()
                }
            } catch (_: Exception) {
            }
        }
        if (list.isEmpty()) return@withContext null

        // Priority:
        // 1. Most recently listened book
        // 2. Newest added book
        // 3. First available book
        list.filter { (it.last_played_at ?: 0L) > 0L }.maxByOrNull { it.last_played_at ?: 0L }
            ?: list.maxByOrNull { it.added_at }
            ?: list.firstOrNull()
    }

    private fun loadCoverBitmap(context: Context, coverPath: String?, audioPath: String?): Bitmap? {
        val density = context.resources.displayMetrics.density
        val targetPx = (88 * density).toInt().coerceAtLeast(160)
        val raw: Bitmap? = try {
            if (!coverPath.isNullOrBlank() && File(coverPath).exists()) {
                decodeSampledBitmap(coverPath, targetPx, targetPx)
            } else if (!audioPath.isNullOrBlank() && File(audioPath).exists()) {
                val retriever = android.media.MediaMetadataRetriever()
                try {
                    retriever.setDataSource(audioPath)
                    val bytes = retriever.embeddedPicture
                    if (bytes != null && bytes.isNotEmpty()) {
                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                        var sample = 1
                        while (opts.outWidth / sample > targetPx * 2 || opts.outHeight / sample > targetPx * 2) {
                            sample *= 2
                        }
                        opts.inSampleSize = sample
                        opts.inJustDecodeBounds = false
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                    } else {
                        null
                    }
                } finally {
                    retriever.release()
                }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
        return raw?.let { getRoundedCornerBitmap(it, 14f, density) }
    }

    private fun loadArtworkBytes(coverPath: String?, audioPath: String?): ByteArray? {
        try {
            if (!coverPath.isNullOrBlank() && File(coverPath).exists()) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(coverPath, bounds)
                val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
                if (maxSide > 0) {
                    var sample = 1
                    while (maxSide / sample > 512) sample *= 2
                    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                    val bmp = BitmapFactory.decodeFile(coverPath, opts)
                    if (bmp != null) {
                        val stream = ByteArrayOutputStream()
                        bmp.compress(Bitmap.CompressFormat.JPEG, 85, stream)
                        bmp.recycle()
                        return stream.toByteArray()
                    }
                }
            }
            if (!audioPath.isNullOrBlank() && File(audioPath).exists()) {
                val retriever = android.media.MediaMetadataRetriever()
                try {
                    retriever.setDataSource(audioPath)
                    return retriever.embeddedPicture
                } finally {
                    retriever.release()
                }
            }
        } catch (_: Exception) {
        }
        return null
    }

    private fun updateAllWidgets(
        context: Context,
        title: String,
        author: String,
        playing: Boolean,
        position: Long,
        duration: Long,
        coverBitmap: Bitmap?
    ) {
        val manager = try {
            AppWidgetManager.getInstance(context)
        } catch (_: Exception) {
            return
        }
        val ids = try {
            manager.getAppWidgetIds(ComponentName(context, ShroviaWidgetProvider::class.java))
        } catch (_: Exception) {
            return
        }
        if (ids == null || ids.isEmpty()) return

        val progress = if (duration > 0) ((position.toFloat() / duration) * 100).toInt().coerceIn(0, 100) else 0

        for (appWidgetId in ids) {
            val views = RemoteViews(context.packageName, R.layout.widget_shrovia)
            views.setTextViewText(R.id.widget_title, title)
            views.setTextViewText(R.id.widget_author, author)
            views.setTextViewText(R.id.widget_time_current, formatTime(position))
            views.setTextViewText(R.id.widget_time_duration, if (duration > 0) formatTime(duration) else "--:--")
            views.setProgressBar(R.id.widget_progress, 100, progress, false)

            if (coverBitmap != null) {
                views.setImageViewBitmap(R.id.widget_cover, coverBitmap)
            } else {
                views.setImageViewResource(R.id.widget_cover, R.drawable.ic_widget_book_placeholder)
            }

            views.setImageViewResource(
                R.id.widget_toggle,
                if (playing) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
            )
            views.setImageViewResource(R.id.widget_rewind, R.drawable.ic_widget_rewind_15)
            views.setImageViewResource(R.id.widget_forward, R.drawable.ic_notif_forward_30)

            views.setOnClickPendingIntent(R.id.widget_root, openAppPendingIntent(context, "root"))
            views.setOnClickPendingIntent(R.id.widget_cover, openAppPendingIntent(context, "cover"))
            views.setOnClickPendingIntent(R.id.widget_title_block, openAppPendingIntent(context, "title"))
            views.setOnClickPendingIntent(R.id.widget_title, openAppPendingIntent(context, "title"))
            views.setOnClickPendingIntent(R.id.widget_author, openAppPendingIntent(context, "author"))
            views.setOnClickPendingIntent(R.id.widget_toggle, controlPendingIntent(context, ACTION_TOGGLE, 1))
            views.setOnClickPendingIntent(R.id.widget_rewind, controlPendingIntent(context, ACTION_REWIND, 2))
            views.setOnClickPendingIntent(R.id.widget_forward, controlPendingIntent(context, ACTION_FORWARD, 3))

            try {
                manager.updateAppWidget(appWidgetId, views)
            } catch (_: Exception) {
            }
        }
    }

    private suspend fun getActiveMediaController(context: Context): MediaController? = withContext(Dispatchers.Main) {
        try {
            val token = SessionToken(
                context,
                ComponentName(context, PlaybackService::class.java)
            )
            val future = MediaController.Builder(context, token).buildAsync()
            withTimeoutOrNull(800) {
                suspendCancellableCoroutine<MediaController> { cont ->
                    future.addListener(
                        {
                            try {
                                cont.resume(future.get())
                            } catch (e: Exception) {
                                cont.cancel(e)
                            }
                        },
                        ContextCompat.getMainExecutor(context)
                    )
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun formatTime(ms: Long): String {
        val totalSec = (ms / 1000).coerceAtLeast(0)
        val hours = totalSec / 3600
        val minutes = (totalSec % 3600) / 60
        val seconds = totalSec % 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    private fun getRoundedCornerBitmap(bitmap: Bitmap, cornerRadiusDp: Float, density: Float): Bitmap {
        val radiusPx = cornerRadiusDp * density
        val output = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = RectF(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat())
        canvas.drawRoundRect(rect, radiusPx, radiusPx, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(bitmap, 0f, 0f, paint)
        return output
    }

    private fun decodeSampledBitmap(path: String, reqWidth: Int, reqHeight: Int): Bitmap? {
        return try {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, options)
            var sampleSize = 1
            while (options.outWidth / sampleSize > reqWidth * 2 || options.outHeight / sampleSize > reqHeight * 2) {
                sampleSize *= 2
            }
            options.inSampleSize = sampleSize
            options.inJustDecodeBounds = false
            BitmapFactory.decodeFile(path, options)
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        const val ACTION_TOGGLE = "com.shrovia.player.widget.TOGGLE"
        const val ACTION_REWIND = "com.shrovia.player.widget.REWIND"
        const val ACTION_FORWARD = "com.shrovia.player.widget.FORWARD"
        const val ACTION_UPDATE_ALL = "com.shrovia.player.widget.UPDATE_ALL"

        fun triggerUpdate(context: Context) {
            try {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(ComponentName(context, ShroviaWidgetProvider::class.java))
                if (ids.isEmpty()) return
                val intent = Intent(context, ShroviaWidgetProvider::class.java).setAction(ACTION_UPDATE_ALL)
                context.sendBroadcast(intent)
            } catch (_: Exception) {
            }
        }
    }
}
