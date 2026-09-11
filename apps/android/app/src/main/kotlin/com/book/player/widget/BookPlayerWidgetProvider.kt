package com.book.player.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.book.player.MainActivity
import com.book.player.R
import com.book.player.playback.PlaybackService

/**
 * 4x1 home-screen widget wired to the [PlaybackService] media session.
 *
 * - Title/author + play state refresh from the live MediaController whenever
 *   the widget updates or a widget button is pressed.
 * - Buttons route back here as broadcasts; we connect briefly, issue
 *   play/pause or ±30s seek, then refresh. Every step is guarded so a dead
 *   service or missing session degrades to "open app", never a crash.
 * - updatePeriodMillis=0: no polling. PlaybackService-driven refresh (e.g.
 *   on track change) is a follow-up; tap-to-refresh happens on every press.
 */
class BookPlayerWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            setStaticButtons(context, appWidgetManager, appWidgetId)
        }
        refreshFromSession(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_TOGGLE, ACTION_REWIND, ACTION_FORWARD -> handleControl(context, intent.action)
        }
    }

    private fun setStaticButtons(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int
    ) {
        val views = RemoteViews(context.packageName, R.layout.widget_book_player)
        // Tapping the text block opens the app; buttons send control broadcasts.
        views.setOnClickPendingIntent(
            R.id.widget_title,
            openAppPendingIntent(context, "title")
        )
        views.setOnClickPendingIntent(
            R.id.widget_author,
            openAppPendingIntent(context, "author")
        )
        views.setOnClickPendingIntent(
            R.id.widget_toggle,
            controlPendingIntent(context, ACTION_TOGGLE, 1)
        )
        views.setOnClickPendingIntent(
            R.id.widget_rewind,
            controlPendingIntent(context, ACTION_REWIND, 2)
        )
        views.setOnClickPendingIntent(
            R.id.widget_forward,
            controlPendingIntent(context, ACTION_FORWARD, 3)
        )
        try {
            manager.updateAppWidget(appWidgetId, views)
        } catch (_: Exception) {
            // Stale widget id — safe to ignore.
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
        val intent = Intent(context, BookPlayerWidgetProvider::class.java).setAction(action)
        return PendingIntent.getBroadcast(
            context,
            code,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun handleControl(context: Context, action: String?) {
        connectController(context) { controller ->
            try {
                when (action) {
                    ACTION_TOGGLE -> if (controller.isPlaying) controller.pause() else controller.play()
                    ACTION_REWIND -> controller.seekTo((controller.currentPosition - 30_000L).coerceAtLeast(0))
                    ACTION_FORWARD -> controller.seekTo(controller.currentPosition + 30_000L)
                }
            } catch (_: Exception) {
            } finally {
                try {
                    controller.release()
                } catch (_: Exception) {
                }
            }
            // Let the seek/play settle, then repaint from the session.
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                { refreshFromSession(context) },
                350
            )
        }
    }

    private fun refreshFromSession(context: Context) {
        connectController(context) { controller ->
            val title = try {
                controller.mediaMetadata.title?.toString()?.takeIf { it.isNotBlank() }
                    ?: controller.mediaMetadata.displayTitle?.toString()
                    ?: "BookPlayer"
            } catch (_: Exception) {
                "BookPlayer"
            }
            val author = try {
                controller.mediaMetadata.artist?.toString()?.takeIf { it.isNotBlank() }
                    ?: "Nothing playing"
            } catch (_: Exception) {
                "Nothing playing"
            }
            val playing = try {
                controller.isPlaying
            } catch (_: Exception) {
                false
            }
            try {
                controller.release()
            } catch (_: Exception) {
            }
            updateAllWidgets(context, title, author, playing)
        }
    }

    private fun updateAllWidgets(context: Context, title: String, author: String, playing: Boolean) {
        val manager = try {
            AppWidgetManager.getInstance(context)
        } catch (_: Exception) {
            return
        }
        val ids = try {
            manager.getAppWidgetIds(ComponentName(context, BookPlayerWidgetProvider::class.java))
        } catch (_: Exception) {
            return
        }
        for (appWidgetId in ids) {
            val views = RemoteViews(context.packageName, R.layout.widget_book_player)
            views.setTextViewText(R.id.widget_title, title)
            views.setTextViewText(R.id.widget_author, author)
            views.setImageViewResource(
                R.id.widget_toggle,
                if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
            )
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

    private fun connectController(context: Context, block: (MediaController) -> Unit) {
        try {
            val token = SessionToken(
                context,
                ComponentName(context, PlaybackService::class.java)
            )
            val future = MediaController.Builder(context, token).buildAsync()
            future.addListener(
                {
                    val controller = try {
                        future.get()
                    } catch (_: Exception) {
                        return@addListener
                    }
                    try {
                        block(controller)
                    } catch (_: Exception) {
                        try {
                            controller.release()
                        } catch (_: Exception) {
                        }
                    }
                },
                ContextCompat.getMainExecutor(context)
            )
        } catch (_: Exception) {
            // No session (app never started): widget keeps last text, taps open app.
        }
    }

    companion object {
        const val ACTION_TOGGLE = "com.book.player.widget.TOGGLE"
        const val ACTION_REWIND = "com.book.player.widget.REWIND"
        const val ACTION_FORWARD = "com.book.player.widget.FORWARD"
    }
}
