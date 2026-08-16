package com.audiobool.player.playback

import android.content.ComponentName
import android.content.Context
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PlaybackState(
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val speed: Float = 1f
)

class PlaybackManager(context: Context) {
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private val controller: MediaController? get() = if (controllerFuture?.isDone == true) controllerFuture?.get() else null

    private val _state = MutableStateFlow(PlaybackState())
    val state = _state.asStateFlow()

    init {
        val sessionToken = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(context, sessionToken).buildAsync()
        controllerFuture?.addListener({
            setupPlayer()
        }, MoreExecutors.directExecutor())
    }

    private fun setupPlayer() {
        val player = controller ?: return
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updateState()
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
            }
        })
    }

    private fun updateState() {
        val player = controller ?: return
        _state.value = PlaybackState(
            isPlaying = player.isPlaying,
            positionMs = player.currentPosition,
            durationMs = player.duration,
            speed = player.playbackParameters.speed
        )
    }

    fun play() = controller?.play()
    fun pause() = controller?.pause()
    fun seekTo(positionMs: Long) = controller?.seekTo(positionMs)
    fun setSpeed(speed: Float) = controller?.setPlaybackParameters(controller?.playbackParameters?.withSpeed(speed) ?: return)

    fun release() {
        controllerFuture?.let {
            MediaController.releaseFuture(it)
        }
    }
}
