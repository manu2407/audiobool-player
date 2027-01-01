package com.shrovia.player.ui.player.fluid

/**
 * Ambient state machine (spec #18/#22/#23). Owns time, smoothed audio
 * features and the frame-rate policy; produces nothing but scalars.
 * The GPU does the pixels; this whole tick is far below the 0.5 ms budget.
 */
class AmbientEngine {

    var time = 0f
        private set

    private var energy = 0.35f
    private var bass = 0.30f
    private var energyTarget = 0.35f
    private var bassTarget = 0.30f

    var playing = false
        private set

    private var pausedElapsed = 0f

    /** Reduced-motion hook (spec: respect accessibility). */
    var motionScale = 1f

    fun setPlaying(value: Boolean) {
        if (playing == value) return
        playing = value
        if (!value) pausedElapsed = 0f
    }

    /** Raw loudness 0..1 for the current playback position; EMA'd here. */
    fun setAudioTarget(raw: Float) {
        val v = raw.coerceIn(0f, 1f)
        energyTarget = v
        bassTarget = v
    }

    /**
     * Advance state by dt seconds. Call at ~30 Hz while active.
     * Smoothing constants follow spec #19 (bass slower than overall).
     */
    fun tick(dt: Float) {
        val step = dt.coerceIn(0f, 0.2f) * motionScale
        time += step * (if (playing) 1f else 0.25f)

        val aE = minOf(1f, step * 3.0f)   // overall alpha ~0.1 at 30 Hz
        val aB = minOf(1f, step * 1.4f)   // bass breathes slower
        energy += (energyTarget - energy) * aE
        bass += (bassTarget - bass) * aB

        if (!playing) pausedElapsed += dt
    }

    fun energyF(): Float = energy
    fun bassF(): Float = bass

    /**
     * Frame-rate policy (spec #22/#23):
     *   playing + visible -> 30
     *   paused + visible  -> 8 during a short grace, then frozen (0)
     *   not composed      -> loop is cancelled entirely by Compose
     */
    fun targetFps(): Int = when {
        playing -> ACTIVE_FPS
        pausedElapsed < FREEZE_AFTER_S -> PAUSED_FPS
        else -> 0
    }

    companion object {
        const val ACTIVE_FPS = 30
        const val PAUSED_FPS = 8
        const val FREEZE_AFTER_S = 4f
    }
}
