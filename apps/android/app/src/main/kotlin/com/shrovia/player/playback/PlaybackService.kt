package com.shrovia.player.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Bundle
import android.view.KeyEvent
import androidx.core.content.IntentCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.shrovia.player.MainActivity
import com.shrovia.player.R
import com.shrovia.player.ShroviaApp
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val buttonRouter = MediaButtonRouter(::executeAction)

    override fun onCreate() {
        super.onCreate()
        // Must be installed before the session is created: the notification
        // manager captures the provider on first use, and swapping the field
        // afterwards has no effect on the already-built manager.
        setMediaNotificationProvider(
            BookNotificationProvider(this, listOf(rewindButton(), forwardButton()))
        )
        val httpFactory = DefaultHttpDataSource.Factory()
            .setConnectTimeoutMs(8_000)
            .setReadTimeoutMs(12_000)
            .setTransferListener(NetworkSpeedometer)
            .setAllowCrossProtocolRedirects(true)
        val dataSourceFactory = DefaultDataSource.Factory(this, httpFactory)
        val extractorsFactory = DefaultExtractorsFactory()
            .setMp3ExtractorFlags(Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)
            .setLoadErrorHandlingPolicy(AdaptiveLoadErrorPolicy())
        val loadControl = AdaptiveAudioLoadControl()

        val player = ExoPlayer.Builder(this)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(mediaSourceFactory)
            .setWakeMode(C.WAKE_MODE_LOCAL)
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

        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                com.shrovia.player.widget.ShroviaWidgetProvider.triggerUpdate(this@PlaybackService)
            }

            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                val uriStr = mediaItem?.localConfiguration?.uri?.toString().orEmpty()
                val isStream = uriStr.startsWith("http://") || uriStr.startsWith("https://")
                player.setWakeMode(if (isStream) C.WAKE_MODE_NETWORK else C.WAKE_MODE_LOCAL)
                com.shrovia.player.widget.ShroviaWidgetProvider.triggerUpdate(this@PlaybackService)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                com.shrovia.player.widget.ShroviaWidgetProvider.triggerUpdate(this@PlaybackService)
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                com.shrovia.player.widget.ShroviaWidgetProvider.triggerUpdate(this@PlaybackService)
            }
        })

        // Load slot mappings once; MediaButtonSettings.set() keeps the cache fresh
        // afterwards when the remap screen persists a change.
        serviceScope.launch {
            MediaButtonSettings.load((application as ShroviaApp).repository)
        }

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(buildSessionActivity())
            .setCallback(mediaButtonCallback)
            .build()
        // Audiobook-appropriate shade/lockscreen actions alongside the default
        // transport: tapping the notification body deep-links to the Player
        // screen via the session activity above.
        mediaSession?.setCustomLayout(listOf(rewindButton(), forwardButton()))

        registerNetworkObserver()
    }

    private fun registerNetworkObserver() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        connectivityManager = cm
        val activeNetworks = java.util.Collections.synchronizedSet(mutableSetOf<Network>())
        var networkLost = false
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                activeNetworks.add(network)
                if (networkLost) {
                    networkLost = false
                    serviceScope.launch { PlayerRef.onNetworkRestored?.invoke() }
                }
            }

            override fun onLost(network: Network) {
                activeNetworks.remove(network)
                if (activeNetworks.isEmpty()) {
                    networkLost = true
                }
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                    activeNetworks.add(network)
                    if (networkLost) {
                        networkLost = false
                        serviceScope.launch { PlayerRef.onNetworkRestored?.invoke() }
                    }
                }
            }
        }
        networkCallback = callback
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        try {
            cm.registerNetworkCallback(request, callback)
        } catch (_: Exception) {
            networkCallback = null
        }
    }

    /**
     * Appends the ±30s audiobook actions to every notification update.
     * Uses the designed [DefaultMediaNotificationProvider.getMediaButtons]
     * extension point: the base list already carries play/pause/prev/next,
     * we only guarantee our custom buttons survive regardless of what
     * controller-synced custom layout the manager happens to hold.
     */
    private class BookNotificationProvider(
        context: Context,
        private val audiobookActions: List<CommandButton>
    ) : DefaultMediaNotificationProvider(context) {

        override fun getMediaButtons(
            session: MediaSession,
            playerCommands: Player.Commands,
            customLayout: ImmutableList<CommandButton>,
            showPauseButton: Boolean
        ): ImmutableList<CommandButton> {
            val merged = super
                .getMediaButtons(session, playerCommands, customLayout, showPauseButton)
                .toMutableList()
            for (button in audiobookActions) {
                val action = button.sessionCommand?.customAction
                if (action != null && merged.none { it.sessionCommand?.customAction == action }) {
                    merged.add(button)
                }
            }
            return ImmutableList.copyOf(merged)
        }
    }

    /** Tapping the notification/lockscreen player opens the in-app Player. */
    private fun buildSessionActivity(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java)
            .setAction(MainActivity.ACTION_OPEN_PLAYER)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun rewindButton(): CommandButton = CommandButton.Builder()
        .setDisplayName("Back 30 seconds")
        .setSessionCommand(SessionCommand(ACTION_REWIND_30, Bundle.EMPTY))
        .setIconResId(R.drawable.ic_notif_rewind_30)
        .build()

    private fun forwardButton(): CommandButton = CommandButton.Builder()
        .setDisplayName("Forward 30 seconds")
        .setSessionCommand(SessionCommand(ACTION_FORWARD_30, Bundle.EMPTY))
        .setIconResId(R.drawable.ic_notif_forward_30)
        .build()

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

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            val player = PlayerRef.player
            if (player != null) {
                when (customCommand.customAction) {
                    ACTION_REWIND_30 -> seekBy(player, -NOTIF_SKIP_MS)
                    ACTION_FORWARD_30 -> seekBy(player, NOTIF_SKIP_MS)
                    else -> return super.onCustomCommand(session, controller, customCommand, args)
                }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            return super.onCustomCommand(session, controller, customCommand, args)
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
        networkCallback?.let { cb ->
            try {
                connectivityManager?.unregisterNetworkCallback(cb)
            } catch (_: Exception) {}
        }
        networkCallback = null
        connectivityManager = null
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
        // Shade/lockscreen custom actions mirror the in-app ±30s transport.
        private const val NOTIF_SKIP_MS = 30_000L
        private const val ACTION_REWIND_30 = "com.shrovia.player.action.REWIND_30"
        private const val ACTION_FORWARD_30 = "com.shrovia.player.action.FORWARD_30"
        private val SPEED_STEPS = floatArrayOf(1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
    }
}
