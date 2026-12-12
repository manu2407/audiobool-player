package com.shrovia.player.playback

enum class SupervisorState {
    IDLE,
    PLAYING,
    RECONNECTING,
    USER_PAUSED,
    ENDED,
    FATAL
}

/**
 * Explicit playback recovery state machine tracking user play/pause intent,
 * audio-becoming-noisy / focus-loss preemption, and reconnect transitions independently
 * of ExoPlayer's transient `playWhenReady` flag or `STATE_IDLE` demotion.
 */
class PlaybackRecoveryStateMachine {
    @Volatile
    var state: SupervisorState = SupervisorState.IDLE
        private set

    @Volatile
    var userIntentToPlay: Boolean = false
        private set

    @Volatile
    var retryCount: Int = 0
        private set

    @Volatile
    var reconnectingSinceMs: Long = 0L
        private set

    fun onPlayRequested(nowMs: Long = System.currentTimeMillis()) {
        userIntentToPlay = true
        if (state == SupervisorState.IDLE ||
            state == SupervisorState.USER_PAUSED ||
            state == SupervisorState.ENDED ||
            state == SupervisorState.FATAL
        ) {
            state = SupervisorState.PLAYING
            retryCount = 0
            reconnectingSinceMs = 0L
        }
    }

    fun onPlayingReady() {
        retryCount = 0
        reconnectingSinceMs = 0L
        if (userIntentToPlay) {
            state = SupervisorState.PLAYING
        }
    }

    fun onUserPausedOrStopped(ended: Boolean = false) {
        userIntentToPlay = false
        retryCount = 0
        reconnectingSinceMs = 0L
        state = if (ended) SupervisorState.ENDED else SupervisorState.USER_PAUSED
    }

    /**
     * Guards against blasting audio through phone speakers after Bluetooth/headphone
     * disconnect or permanent audio-focus loss during an outage/reconnect window.
     */
    fun onBecomingNoisyOrFocusLoss(): Boolean {
        val wasActiveOrReconnecting = userIntentToPlay ||
            state == SupervisorState.PLAYING ||
            state == SupervisorState.RECONNECTING
        userIntentToPlay = false
        retryCount = 0
        reconnectingSinceMs = 0L
        state = SupervisorState.USER_PAUSED
        return wasActiveOrReconnecting
    }

    fun onRetryableError(nowMs: Long): SupervisorState {
        if (!userIntentToPlay) return state
        retryCount += 1
        if (state != SupervisorState.RECONNECTING) {
            reconnectingSinceMs = nowMs
        }
        state = SupervisorState.RECONNECTING
        return state
    }

    fun onFatalError(isTerminalAuthOrFormat: Boolean, nowMs: Long = System.currentTimeMillis()): SupervisorState {
        return if (isTerminalAuthOrFormat || !userIntentToPlay) {
            userIntentToPlay = false
            retryCount = 0
            reconnectingSinceMs = 0L
            state = SupervisorState.FATAL
            state
        } else {
            if (reconnectingSinceMs == 0L) reconnectingSinceMs = nowMs
            state = SupervisorState.RECONNECTING
            state
        }
    }

    fun onMediaItemChanged(newIntentToPlay: Boolean) {
        retryCount = 0
        reconnectingSinceMs = 0L
        userIntentToPlay = newIntentToPlay
        state = if (newIntentToPlay) SupervisorState.PLAYING else SupervisorState.IDLE
    }

    fun shouldAutoResumeOnRecovery(): Boolean =
        userIntentToPlay && state == SupervisorState.RECONNECTING
}
