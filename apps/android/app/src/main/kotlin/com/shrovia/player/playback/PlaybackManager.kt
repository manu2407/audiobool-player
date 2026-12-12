package com.shrovia.player.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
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
    val currentItemIndex: Int = 0,
    val positionMs: Long = 0,
    val bufferedPositionMs: Long = 0,
    val durationMs: Long = 0,
    val speed: Float = 1f,
    val skipSilence: Boolean = false,
    val error: String? = null,
    val offload: OffloadSnapshot = OffloadSnapshot()
)

data class MediaTrackRequest(
    val uri: String,
    val title: String,
    val artist: String?,
    val album: String? = null,
    val artworkUri: Uri? = null,
    val artworkData: ByteArray? = null,
    val customCacheKey: String? = null,
    val bookId: String? = null,
    val trackIndex: Int = 0,
    val fileSizeBytes: Long = 0L,
    val bitrateKbps: Long = 128L,
    val contentEtag: String? = null,
    val trackDurationMs: Long = 0L,
    val totalBookDurationMs: Long = 0L
)

class PlaybackManager(context: Context) {
    private val appContext = context.applicationContext
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var attachedController: MediaController? = null
    private val controller: MediaController?
        get() = try {
            if (controllerFuture?.isDone == true && controllerFuture?.isCancelled == false) {
                controllerFuture?.get()?.takeIf { it.isConnected }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    private var pendingSeekMs: Long? = null
    private var pendingLoad: PendingPlaylistLoad? = null
    private var pendingPlayAfterConnect: Boolean = false

    private data class PendingPlaylistLoad(
        val tracks: List<MediaTrackRequest>,
        val startIndex: Int,
        val startPositionMs: Long?,
        val autoPlay: Boolean
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var positionTicker: Job? = null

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
        connectController()
    }

    private fun connectController() {
        val currentFuture = controllerFuture
        if (currentFuture != null) {
            if (!currentFuture.isDone) return
            val existing = try {
                if (!currentFuture.isCancelled) currentFuture.get()?.takeIf { it.isConnected } else null
            } catch (_: Exception) {
                null
            }
            if (existing != null) return
            MediaController.releaseFuture(currentFuture)
            controllerFuture = null
        }

        val sessionToken = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        val future = MediaController.Builder(appContext, sessionToken)
            .setListener(object : MediaController.Listener {
                override fun onDisconnected(mc: MediaController) {
                    if (attachedController === mc) {
                        attachedController = null
                    }
                    controllerFuture?.let { f ->
                        val same = try {
                            f.isDone && !f.isCancelled && f.get() === mc
                        } catch (_: Exception) {
                            false
                        }
                        if (same) {
                            MediaController.releaseFuture(f)
                            controllerFuture = null
                        }
                    }
                    stopPositionTicker()
                    _state.value = _state.value.copy(
                        isPlaying = false,
                        isBuffering = false,
                        playWhenReady = false,
                        playerState = Player.STATE_IDLE
                    )
                }
            })
            .buildAsync()
        controllerFuture = future
        future.addListener({
            setupPlayer()
            val pending = pendingLoad
            if (pending != null) {
                pendingLoad = null
                // A play tap issued while disconnected must not be lost when a
                // load was also queued: fold it into the load's autoplay.
                val shouldPlay = pending.autoPlay || pendingPlayAfterConnect
                pendingPlayAfterConnect = false
                loadMediaItems(
                    tracks = pending.tracks,
                    startIndex = pending.startIndex,
                    startPositionMs = pending.startPositionMs,
                    autoPlay = shouldPlay
                )
            } else if (pendingPlayAfterConnect) {
                pendingPlayAfterConnect = false
                controller?.play()
            }
        }, MoreExecutors.directExecutor())
    }

    private fun setupPlayer() {
        val player = controller ?: return
        if (attachedController === player) return
        attachedController = player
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
                }
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                updateState()
            }

            override fun onSkipSilenceEnabledChanged(skipSilence: Boolean) {
                _state.value = _state.value.copy(skipSilence = skipSilence)
            }

            override fun onPlayerError(error: PlaybackException) {
                // PlaybackService owns retry & tunnel recovery; surface classified status safely.
                val resumePos = player.currentPosition.takeIf { it > 0L }
                    ?: _state.value.positionMs.takeIf { it > 0L }
                    ?: pendingSeekMs
                    ?: 0L
                val classified = StreamingErrorPolicy.classify(error, currentUri)
                if (!classified.shouldAutoRetry && !classified.isRangeError) {
                    surfaceErrorMessage(classified.userMessage, resumePos)
                } else {
                    _state.value = _state.value.copy(
                        isPlaying = false,
                        isBuffering = true,
                        positionMs = resumePos,
                        error = classified.userMessage
                    )
                }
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
        scope.launch {
            PlayerRef.offloadSnapshot.collect { snap ->
                _state.value = _state.value.copy(offload = snap)
            }
        }
        scope.launch {
            PlayerRef.recoveryBanner.collect { banner ->
                _state.value = _state.value.copy(error = banner)
            }
        }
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
            currentItemIndex = player.currentMediaItemIndex.coerceAtLeast(0),
            positionMs = pos,
            bufferedPositionMs = player.bufferedPosition.coerceAtLeast(0L),
            durationMs = duration.coerceAtLeast(0),
            speed = player.playbackParameters.speed
        )
    }

    @OptIn(UnstableApi::class)
    fun loadMediaItem(
        uri: String,
        title: String,
        artist: String?,
        startPositionMs: Long? = null,
        artworkUri: Uri? = null,
        artworkData: ByteArray? = null,
        album: String? = null,
        autoPlay: Boolean = false,
        customCacheKey: String? = null
    ) {
        loadMediaItems(
            tracks = listOf(
                MediaTrackRequest(
                    uri = uri,
                    title = title,
                    artist = artist,
                    album = album,
                    artworkUri = artworkUri,
                    artworkData = artworkData,
                    customCacheKey = customCacheKey
                )
            ),
            startIndex = 0,
            startPositionMs = startPositionMs,
            autoPlay = autoPlay
        )
    }

    @OptIn(UnstableApi::class)
    fun loadMediaItems(
        tracks: List<MediaTrackRequest>,
        startIndex: Int = 0,
        startPositionMs: Long? = null,
        autoPlay: Boolean = false
    ) {
        if (tracks.isEmpty()) return
        val safeStartIdx = startIndex.coerceIn(0, tracks.lastIndex)
        val player = controller
        if (player == null) {
            pendingLoad = PendingPlaylistLoad(
                tracks = tracks,
                startIndex = safeStartIdx,
                startPositionMs = startPositionMs,
                autoPlay = autoPlay
            )
            connectController()
            return
        }
        val mediaItems = tracks.map { req ->
            val extras = android.os.Bundle().apply {
                req.bookId?.let { putString(PlaybackService.EXTRA_BOOK_ID, it) }
                putInt(PlaybackService.EXTRA_TRACK_INDEX, req.trackIndex)
                putLong(PlaybackService.EXTRA_FILE_SIZE_BYTES, req.fileSizeBytes)
                putLong(PlaybackService.EXTRA_BITRATE_KBPS, req.bitrateKbps)
                req.contentEtag?.let { putString(PlaybackService.EXTRA_CONTENT_ETAG, it) }
                putLong(PlaybackService.EXTRA_TRACK_DURATION_MS, req.trackDurationMs)
                putLong(PlaybackService.EXTRA_BOOK_DURATION_MS, req.totalBookDurationMs)
            }
            val metadata = MediaMetadata.Builder()
                .setTitle(req.title)
                .setArtist(req.artist ?: "Unknown Author")
                .setAlbumTitle(req.album)
                .setExtras(extras)
                .apply {
                    if (req.artworkUri != null) setArtworkUri(req.artworkUri)
                    if (req.artworkData != null) setArtworkData(req.artworkData, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                }
                .build()
            val bookUri = if (req.uri.startsWith("content://") || com.shrovia.player.kestrel.KestrelPlugin.isStreamingUri(req.uri)) {
                Uri.parse(req.uri)
            } else {
                Uri.fromFile(File(req.uri))
            }
            MediaItem.Builder()
                .setMediaId("${req.bookId ?: req.title}:${req.trackIndex}")
                .setUri(bookUri)
                .apply {
                    if (!req.customCacheKey.isNullOrBlank()) setCustomCacheKey(req.customCacheKey)
                }
                .setMediaMetadata(metadata)
                .build()
        }
        _state.value = _state.value.copy(error = null, currentItemIndex = safeStartIdx)
        currentUri = tracks[safeStartIdx].uri
        pendingSeekMs = startPositionMs
        PlayerRef.setRecoveryBanner(null)
        player.setMediaItems(mediaItems, safeStartIdx, (startPositionMs ?: 0L).coerceAtLeast(0L))
        player.prepare()
        if (autoPlay) {
            player.play()
        }
        prepareStartMs = android.os.SystemClock.elapsedRealtime()
    }

    /** MediaId of the controller's current item ("<bookId>:<trackIndex>"), or null if none. */
    fun currentMediaId(): String? = try {
        controller?.currentMediaItem?.mediaId
    } catch (_: Exception) {
        null
    }

    fun play() {
        val active = controller
        if (active == null) {
            pendingPlayAfterConnect = true
            connectController()
        } else {
            active.play()
        }
    }
    fun pause() {
        pendingPlayAfterConnect = false
        pendingLoad = pendingLoad?.copy(autoPlay = false)
        controller?.pause()
    }
    fun seekTo(positionMs: Long) { controller?.seekTo(positionMs) }
    fun seekTo(itemIndex: Int, positionMs: Long) { controller?.seekTo(itemIndex, positionMs.coerceAtLeast(0L)) }

    fun setSpeed(speed: Float) {
        val player = controller ?: return
        if (kotlin.math.abs(speed - 1.0f) >= 0.01f) {
            PlayerRef.onDisableOffloadBeforeChange?.invoke()
        }
        player.setPlaybackParameters(player.playbackParameters.withSpeed(speed))
        PlayerRef.onRefreshOffloadPolicy?.invoke()
    }

    fun setSkipSilence(enabled: Boolean) {
        _state.value = _state.value.copy(skipSilence = enabled)
        PlayerRef.setSkipSilence(enabled)
    }

    fun setVolume(volume: Float) {
        controller?.volume = volume
    }

    fun clearError() {
        PlayerRef.setRecoveryBanner(null)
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
