package com.shrovia.player.playback

import androidx.media3.exoplayer.ExoPlayer

/**
 * Same-process handle to the service's ExoPlayer for controls that MediaController
 * does not expose in media3 1.3.0 (e.g. skip-silence).
 */
object PlayerRef {
    var player: ExoPlayer? = null
    var onJumpChapter: ((Int) -> Unit)? = null
    var onTrackEnded: (() -> Unit)? = null
    var onNetworkRestored: (() -> Unit)? = null
    var onEndpointRecoverRequested: (suspend () -> Boolean)? = null
    var onRangeErrorRecover: (() -> Unit)? = null

    fun setSkipSilence(enabled: Boolean) {
        player?.setSkipSilenceEnabled(enabled)
    }
}
