package com.shrovia.player.playback

import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class OffloadSnapshot(
    val userEnabled: Boolean = true,
    val policyAllowsOffload: Boolean = false,
    val isOffloadedPlayback: Boolean = false,
    val isSleepingForOffload: Boolean = false,
    val bypassReason: String? = null
)

/**
 * Same-process handle to the service's ExoPlayer for controls that MediaController
 * does not expose in media3 1.3.0 (e.g. skip-silence, offload policy, flush, recovery).
 */
object PlayerRef {
    var player: ExoPlayer? = null
    var onJumpChapter: ((Int) -> Unit)? = null
    /** Returns true only when the VM actually persisted the active book's position. */
    var onFlushPositionSync: (() -> Boolean)? = null

    /** True while a PlayerController holds a current book (its sampler saves on IO). */
    @Volatile
    var vmHasCurrentBook: Boolean = false
    var onDisableOffloadBeforeChange: (() -> Unit)? = null
    var onRefreshOffloadPolicy: (() -> Unit)? = null
    var onCancelPrefetch: (() -> Unit)? = null
    var onScreenInteractiveChanged: ((Boolean) -> Unit)? = null
    var onBedtimeGuardChanged: ((Int) -> Unit)? = null
    var onRecoverPlayback: (() -> Unit)? = null

    private val _offloadSnapshot = MutableStateFlow(OffloadSnapshot())
    val offloadSnapshot: StateFlow<OffloadSnapshot> = _offloadSnapshot.asStateFlow()

    private val _recoveryBanner = MutableStateFlow<String?>(null)
    val recoveryBanner: StateFlow<String?> = _recoveryBanner.asStateFlow()

    @Volatile
    var isSleepingForOffload: Boolean = false
        private set

    fun updateOffloadSnapshot(snapshot: OffloadSnapshot) {
        isSleepingForOffload = snapshot.isSleepingForOffload
        _offloadSnapshot.value = snapshot
    }

    fun setRecoveryBanner(message: String?) {
        _recoveryBanner.value = message
    }

    fun setSkipSilence(enabled: Boolean) {
        if (enabled) {
            onDisableOffloadBeforeChange?.invoke()
        }
        player?.setSkipSilenceEnabled(enabled)
        onRefreshOffloadPolicy?.invoke()
    }
}
