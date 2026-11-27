package com.shrovia.player.playback

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.max
import kotlin.math.sqrt

enum class SleepTimerMode {
    Off,
    Countdown,
    EndOfChapter
}

class SleepTimer(
    private val context: Context? = null,
    private val onTimerExpired: () -> Unit,
    private val setVolume: (Float) -> Unit,
    private val onSnooze: ((Long) -> Unit)? = null
) : SensorEventListener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var timerJob: Job? = null

    private val _mode = MutableStateFlow(SleepTimerMode.Off)
    val mode = _mode.asStateFlow()

    private val _remainingMs = MutableStateFlow(0L)
    val remainingMs = _remainingMs.asStateFlow()

    private val _shakeToSnoozeEnabled = MutableStateFlow(true)
    val shakeToSnoozeEnabled = _shakeToSnoozeEnabled.asStateFlow()

    // Fade-out duration: last 10s ramp volume 1.0 → 0.0 via ExoPlayer volume
    private val fadeOutDurationMs = 10_000L
    private val defaultSnoozeMs = 5 * 60 * 1000L // 5 minutes

    private var sensorManager: SensorManager? = null
    private var accelerometer: Sensor? = null
    private var lastShakeTime = 0L

    init {
        context?.let { ctx ->
            sensorManager = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        }
    }

    fun setShakeToSnoozeEnabled(enabled: Boolean) {
        _shakeToSnoozeEnabled.value = enabled
        if (!enabled) {
            unregisterShakeListener()
        } else if (_mode.value != SleepTimerMode.Off) {
            registerShakeListener()
        }
    }

    fun snooze(snoozeMs: Long = defaultSnoozeMs) {
        if (_mode.value == SleepTimerMode.Off) return
        _remainingMs.value += snoozeMs
        setVolume(1.0f) // restore volume if in fading window
        onSnooze?.invoke(_remainingMs.value)
    }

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
        registerShakeListener()
        timerJob?.cancel()
        timerJob = scope.launch {
            // Ensure full volume at start of timer
            setVolume(1.0f)
            while (_remainingMs.value > 0) {
                delay(500)
                _remainingMs.value = max(0L, _remainingMs.value - 500)
                if (_remainingMs.value <= fadeOutDurationMs) {
                    // Fade logic line — linear ramp 1.0 → 0.0 every 500ms in last 10s
                    val volume = (_remainingMs.value / fadeOutDurationMs.toFloat()).coerceIn(0f, 1f)
                    setVolume(volume)
                } else {
                    setVolume(1.0f)
                }
            }
            setVolume(0f)
            onTimerExpired()
            cancelTimer()
        }
    }

    fun cancelTimer() {
        unregisterShakeListener()
        timerJob?.cancel()
        _mode.value = SleepTimerMode.Off
        _remainingMs.value = 0L
        setVolume(1.0f)
    }

    private fun registerShakeListener() {
        if (!_shakeToSnoozeEnabled.value) return
        sensorManager?.let { sm ->
            accelerometer?.let { acc ->
                sm.registerListener(this, acc, SensorManager.SENSOR_DELAY_UI)
            }
        }
    }

    private fun unregisterShakeListener() {
        sensorManager?.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || _mode.value == SleepTimerMode.Off || !_shakeToSnoozeEnabled.value) return
        if (event.sensor.type != Sensor.TYPE_ACCELEROMETER) return

        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        val gX = x / SensorManager.GRAVITY_EARTH
        val gY = y / SensorManager.GRAVITY_EARTH
        val gZ = z / SensorManager.GRAVITY_EARTH
        val gForce = sqrt((gX * gX + gY * gY + gZ * gZ).toDouble()).toFloat()

        // Threshold of 2.2g indicates an intentional shake
        if (gForce > 2.2f) {
            val now = System.currentTimeMillis()
            if (now - lastShakeTime > 2500L) { // 2.5s debounce
                lastShakeTime = now
                snooze(defaultSnoozeMs)
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
