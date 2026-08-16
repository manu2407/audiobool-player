package com.audiobool.player.playback

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.max

enum class SleepTimerMode {
    Off,
    Countdown,
    EndOfChapter
}

class SleepTimer(
    private val onTimerExpired: () -> Unit,
    private val setVolume: (Float) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var timerJob: Job? = null

    private val _mode = MutableStateFlow(SleepTimerMode.Off)
    val mode = _mode.asStateFlow()

    private val _remainingMs = MutableStateFlow(0L)
    val remainingMs = _remainingMs.asStateFlow()

    fun startCountdown(durationMs: Long) {
        _mode.value = SleepTimerMode.Countdown
        _remainingMs.value = durationMs
        startTimer()
    }

    fun startEndOfChapter(remainingInChapterMs: Long) {
        _mode.value = SleepTimerMode.EndOfChapter
        _remainingMs.value = remainingInChapterMs
        startTimer()
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = scope.launch {
            while (_remainingMs.value > 0) {
                delay(1000)
                _remainingMs.value = max(0, _remainingMs.value - 1000)
                
                // Volume fade in the last 30 seconds
                if (_remainingMs.value <= 30000) {
                    val volume = 0.15f + (0.85f * (_remainingMs.value / 30000f))
                    setVolume(volume)
                }
            }
            onTimerExpired()
            cancelTimer()
        }
    }

    fun cancelTimer() {
        timerJob?.cancel()
        _mode.value = SleepTimerMode.Off
        _remainingMs.value = 0
        setVolume(1.0f)
    }
}
