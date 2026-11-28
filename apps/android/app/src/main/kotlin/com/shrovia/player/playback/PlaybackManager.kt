package com.shrovia.player.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.C
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

data class PlaybackState(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val playWhenReady: Boolean = false,
    val playerState: Int = Player.STATE_IDLE,
    val positionMs: Long = 0,
    val bufferedPositionMs: Long = 0,
    val durationMs: Long = 0,
    val speed: Float = 1f,
    val skipSilence: Boolean = false,
    val error: String? = null
)

class PlaybackManager(context: Context) {
    private val appContext = context.applicationContext
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private val controller: MediaController? get() = if (controllerFuture?.isDone == true) controllerFuture?.get() else null
    private var pendingSeekMs: Long? = null
    private var pendingLoad: PendingLoad? = null

    private data class PendingLoad(
        val uri: String,
        val title: String,
        val artist: String?,
        val startPositionMs: Long?,
        val artworkUri: Uri? = null,
        val artworkData: ByteArray? = null,
        val album: String? = null,
        val autoPlay: Boolean = false
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var positionTicker: Job? = null

    /** Auto-recovery attempts for the current media item; reset on READY/new load. */
    private var autoRetryCount = 0

    /** Wall-clock stamp when the current media item was handed to the player. */
    private var prepareStartMs = 0L

    @Volatile
    private var currentUri: String? = null

    @Volatile
    private var uiVisible = true

    private val _state = MutableStateFlow(PlaybackState())
    val state = _state.asStateFlow()

    init {
        androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : androidx.lifecycle.DefaultLifecycleObserver {
                override fun onStart(owner: androidx.lifecycle.LifecycleOwner) { uiVisible = true }
                override fun onStop(owner: androidx.lifecycle.LifecycleOwner) { uiVisible = false }
            }
        )
        val sessionToken = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(appContext, sessionToken).buildAsync()
        controllerFuture?.addListener({
            setupPlayer()
            pendingLoad?.let { pending ->
                pendingLoad = null
                loadMediaItem(
                    uri = pending.uri,
                    title = pending.title,
                    artist = pending.artist,
                    startPositionMs = pending.startPositionMs,
                    artworkUri = pending.artworkUri,
                    artworkData = pending.artworkData,
                    album = pending.album,
                    autoPlay = pending.autoPlay
                )
            }
        }, MoreExecutors.directExecutor())
    }

    private fun setupPlayer() {
        val player = controller ?: return
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updateState()
                if (isPlaying) startPositionTicker() else stopPositionTicker()
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                updateState()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                updateState()
                if (playbackState == Player.STATE_READY) {
                    autoRetryCount = 0
                    if (prepareStartMs > 0) {
                        android.util.Log.d(
                            "LoadPerf",
                            "player READY in ${android.os.SystemClock.elapsedRealtime() - prepareStartMs} ms"
                        )
                        prepareStartMs = 0
                    }
                    pendingSeekMs?.let {
                        player.seekTo(it)
                        pendingSeekMs = null
                    }
                } else if (playbackState == Player.STATE_ENDED) {
                    PlayerRef.onTrackEnded?.invoke()
                }
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                updateState()
            }

            override fun onSkipSilenceEnabledChanged(skipSilence: Boolean) {
                _state.value = _state.value.copy(skipSilence = skipSilence)
            }

            override fun onPlayerError(error: PlaybackException) {
                val resumePos = player.currentPosition.takeIf { it > 0L }
                    ?: _state.value.positionMs.takeIf { it > 0L }
                    ?: pendingSeekMs
                    ?: 0L
                val classified = StreamingErrorPolicy.classify(error, currentUri)

                if (classified.isRangeError && PlayerRef.onRangeErrorRecover != null) {
                    autoRetryCount++
                    if (autoRetryCount <= 2) {
                        _state.value = _state.value.copy(isPlaying = false, isBuffering = true, error = null)
                        scope.launch { PlayerRef.onRangeErrorRecover?.invoke() }
                        return
                    }
                }

                // Preserve exact resume position across transient network/IO hiccups;
                // never call seekToDefaultPosition() which resets to Chapter 1 (0:00).
                if (classified.shouldAutoRetry && autoRetryCount < 3) {
                    autoRetryCount++
                    val attempt = autoRetryCount
                    val ctrl = controller ?: run {
                        surfaceErrorMessage(classified.userMessage, resumePos)
                        return
                    }
                    _state.value = _state.value.copy(
                        isPlaying = false,
                        isBuffering = true,
                        positionMs = resumePos,
                        error = null
                    )
                    scope.launch {
                        if (classified.shouldReprobeEndpoints) {
                            val switched = try {
                                PlayerRef.onEndpointRecoverRequested?.invoke() ?: false
                            } catch (_: Exception) {
                                false
                            }
                            if (switched) return@launch
                        }
                        delay(1000L * attempt)
                        pendingSeekMs = resumePos
                        if (resumePos > 0L) ctrl.seekTo(resumePos)
                        ctrl.prepare()
                        ctrl.play()
                    }
                    return
                }
                surfaceErrorMessage(classified.userMessage, resumePos)
            }

            private fun surfaceErrorMessage(message: String, preservedPosMs: Long = _state.value.positionMs) {
                stopPositionTicker()
                _state.value = _state.value.copy(
                    isPlaying = false,
                    isBuffering = false,
                    playerState = controller?.playbackState ?: Player.STATE_IDLE,
                    positionMs = preservedPosMs.coerceAtLeast(0L),
                    error = message
                )
            }
        })
        // Re-apply preferences in case the service player came up after this manager.
        PlayerRef.setSkipSilence(_state.value.skipSilence)
        updateState()
    }

    private fun startPositionTicker() {
        if (positionTicker?.isActive == true) return
        positionTicker = scope.launch {
            while (isActive) {
                // Foreground: smooth 500 ms UI updates. Background/screen-off:
                // slow to 5 s — enough for the resume-point save sampler while
                // skipping pointless state emissions nobody renders.
                delay(if (uiVisible) 500 else 5_000)
                updateState()
            }
        }
    }

    private fun stopPositionTicker() {
        positionTicker?.cancel()
        positionTicker = null
    }

    private fun updateState() {
        val player = controller ?: return
        val duration = player.duration.takeIf { it != C.TIME_UNSET } ?: _state.value.durationMs
        val pos = if (player.playbackState == Player.STATE_IDLE && _state.value.error != null) {
            _state.value.positionMs
        } else {
            player.currentPosition.coerceAtLeast(0)
        }
        _state.value = _state.value.copy(
            isPlaying = player.isPlaying,
            isBuffering = player.playbackState == Player.STATE_BUFFERING,
            playWhenReady = player.playWhenReady,
            playerState = player.playbackState,
            positionMs = pos,
            bufferedPositionMs = player.bufferedPosition.coerceAtLeast(0L),
            durationMs = duration.coerceAtLeast(0),
            speed = player.playbackParameters.speed
        )
    }

    fun loadMediaItem(
        uri: String,
        title: String,
        artist: String?,
        startPositionMs: Long? = null,
        artworkUri: Uri? = null,
        artworkData: ByteArray? = null,
        album: String? = null,
        autoPlay: Boolean = false
    ) {
        val player = controller
        if (player == null) {
            // Controller still connecting; replay once it is ready instead of dropping the request.
            pendingLoad = PendingLoad(
                uri = uri,
                title = title,
                artist = artist,
                startPositionMs = startPositionMs,
                artworkUri = artworkUri,
                artworkData = artworkData,
                album = album,
                autoPlay = autoPlay
            )
            return
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setArtworkUri(artworkUri)
            .apply {
                if (artworkData != null) setArtworkData(artworkData, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
            }
            .build()
        val bookUri = if (uri.startsWith("content://") || uri.startsWith("http://") || uri.startsWith("https://")) {
            Uri.parse(uri)
        } else {
            Uri.fromFile(File(uri))
        }
        val mediaItem = MediaItem.Builder()
            .setUri(bookUri)
            .setMediaMetadata(metadata)
            .build()
        _state.value = _state.value.copy(error = null)
        currentUri = uri
        pendingSeekMs = startPositionMs
        autoRetryCount = 0
        player.setMediaItem(mediaItem)
        if (startPositionMs != null && startPositionMs > 0L) {
            player.seekTo(startPositionMs)
        }
        player.prepare()
        if (autoPlay) {
            player.play()
        }
        prepareStartMs = android.os.SystemClock.elapsedRealtime()
    }

    fun play() { controller?.play() }
    fun pause() { controller?.pause() }
    fun seekTo(positionMs: Long) { controller?.seekTo(positionMs) }

    fun setSpeed(speed: Float) {
        val player = controller ?: return
        player.setPlaybackParameters(player.playbackParameters.withSpeed(speed))
    }

    fun setSkipSilence(enabled: Boolean) {
        _state.value = _state.value.copy(skipSilence = enabled)
        PlayerRef.setSkipSilence(enabled)
    }

    fun setVolume(volume: Float) {
        controller?.volume = volume
    }

    fun clearError() {
        _state.value = _state.value.copy(error = null)
    }

    fun surfaceExternalError(message: String) {
        stopPositionTicker()
        _state.value = _state.value.copy(
            isPlaying = false,
            isBuffering = false,
            error = message
        )
    }

    fun release() {
        stopPositionTicker()
        scope.cancel()
        controllerFuture?.let {
            MediaController.releaseFuture(it)
        }
        controllerFuture = null
    }
}
