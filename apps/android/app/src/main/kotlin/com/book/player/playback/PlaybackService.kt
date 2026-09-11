package com.book.player.playback

import android.content.Intent
import android.view.KeyEvent
import androidx.core.content.IntentCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.book.player.BookPlayerApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val buttonRouter = MediaButtonRouter(::executeAction)

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        AudioEngine.onPlayerReady(player)
        PlayerRef.player = player

        // Load slot mappings once; MediaButtonSettings.set() keeps the cache fresh
        // afterwards when the remap screen persists a change.
        serviceScope.launch {
            MediaButtonSettings.load((application as BookPlayerApp).repository)
        }

        mediaSession = MediaSession.Builder(this, player)
            .setCallback(mediaButtonCallback)
            .build()
    }

    /**
     * Intercepts only the toggle-style codes (PLAY_PAUSE toggle + wired HEADSETHOOK).
     * Everything else — including discrete PLAY/PAUSE keys — falls through to the
     * default handling so standard Bluetooth transport controls keep working.
     */
    private val mediaButtonCallback = object : MediaSession.Callback {
        override fun onMediaButtonEvent(
            mediaSession: MediaSession,
            controllerInfo: MediaSession.ControllerInfo,
            intent: Intent
        ): Boolean {
            val event = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
            if (event != null &&
                event.action == KeyEvent.ACTION_DOWN &&
                event.repeatCount == 0 &&
                (event.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ||
                    event.keyCode == KeyEvent.KEYCODE_HEADSETHOOK)
            ) {
                buttonRouter.onButtonClick()
                return true
            }
            return super.onMediaButtonEvent(mediaSession, controllerInfo, intent)
        }
    }

    // Runs on the main thread: router callbacks fire from the main-looper handler,
    // and onMediaButtonEvent is delivered on the session's main thread.
    private fun executeAction(action: MediaButtonAction) {
        val player = PlayerRef.player ?: return
        when (action) {
            MediaButtonAction.PLAY_PAUSE -> if (player.isPlaying) player.pause() else player.play()
            MediaButtonAction.SKIP_FORWARD_30 -> seekBy(player, SKIP_FORWARD_MS)
            MediaButtonAction.SKIP_BACK_15 -> seekBy(player, -SKIP_BACK_MS)
            MediaButtonAction.NEXT_CHAPTER -> PlayerRef.onJumpChapter?.invoke(1) ?: seekBy(player, SKIP_FORWARD_MS)
            MediaButtonAction.PREV_CHAPTER -> PlayerRef.onJumpChapter?.invoke(-1) ?: seekBy(player, -SKIP_BACK_MS)
            MediaButtonAction.CYCLE_SPEED -> cycleSpeed(player)
        }
    }

    private fun seekBy(player: ExoPlayer, deltaMs: Long) {
        player.seekTo((player.currentPosition + deltaMs).coerceAtLeast(0))
    }

    private fun cycleSpeed(player: ExoPlayer) {
        // Wrapping upward cycle; custom speeds snap to the next step above.
        // Not persisted here — per-book speed persistence lives elsewhere.
        val current = player.playbackParameters.speed
        val next = SPEED_STEPS.firstOrNull { it > current + 0.01f } ?: SPEED_STEPS.first()
        player.setPlaybackParameters(player.playbackParameters.withSpeed(next))
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onDestroy() {
        buttonRouter.cancel()
        serviceScope.cancel()
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        AudioEngine.release()
        PlayerRef.player = null
        super.onDestroy()
    }

    companion object {
        private const val SKIP_FORWARD_MS = 30_000L
        private const val SKIP_BACK_MS = 15_000L
        private val SPEED_STEPS = floatArrayOf(1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
    }
}
