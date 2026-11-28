package com.shrovia.player.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.Allocator
import androidx.media3.exoplayer.upstream.DefaultAllocator

/**
 * Hysteresis-driven audio [LoadControl] coupled to [NetworkSpeedometer]:
 * - Fills in bounded bursts up to `maxBufferMs` (capped strictly by `targetBufferBytes`),
 *   then latches loading OFF so Wi-Fi/cellular radios can sleep until buffered depth falls
 *   to `minBufferMs` (e.g., fetch 3 min -> play 2 min idle -> refill at 1 min left).
 * - Continuously evicts played audio past `backBufferDurationMs` to cap RAM.
 */
@Suppress("DEPRECATION")
@OptIn(UnstableApi::class)
class AdaptiveAudioLoadControl(
    private val planProvider: () -> AdaptiveBufferPlan = { NetworkSpeedometer.currentPlan() }
) : LoadControl {

    private val allocator = DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE)

    @Volatile
    private var targetBufferBytes: Int = NetworkSpeedometer.LOCAL_PLAN.targetBufferBytes

    @Volatile
    private var isLoading: Boolean = false

    override fun onPrepared() {
        reset(resetAllocator = false)
    }

    override fun onTracksSelected(
        timeline: Timeline,
        mediaPeriodId: MediaSource.MediaPeriodId,
        renderers: Array<Renderer>,
        trackGroups: TrackGroupArray,
        trackSelections: Array<ExoTrackSelection>
    ) {
        targetBufferBytes = planProvider().targetBufferBytes
        allocator.setTargetBufferSize(targetBufferBytes)
    }

    override fun onStopped() {
        reset(resetAllocator = true)
    }

    override fun onReleased() {
        reset(resetAllocator = true)
    }

    override fun getAllocator(): Allocator = allocator

    override fun getBackBufferDurationUs(): Long = planProvider().backBufferDurationMs * 1_000L

    override fun retainBackBufferFromKeyframe(): Boolean = false

    override fun shouldContinueLoading(
        playbackPositionUs: Long,
        bufferedDurationUs: Long,
        playbackSpeed: Float
    ): Boolean {
        val plan = planProvider()
        if (plan.targetBufferBytes != targetBufferBytes) {
            targetBufferBytes = plan.targetBufferBytes
            allocator.setTargetBufferSize(targetBufferBytes)
        }
        val targetBytesReached = allocator.totalBytesAllocated >= targetBufferBytes
        if (targetBytesReached) {
            isLoading = false
            return false
        }

        val effectiveSpeed = playbackSpeed.coerceAtLeast(1f)
        val minBufferUs = (plan.minBufferMs * 1_000L * effectiveSpeed).toLong()
        val maxBufferUs = (plan.maxBufferMs * 1_000L * effectiveSpeed).toLong()

        isLoading = when {
            bufferedDurationUs < minBufferUs -> true
            bufferedDurationUs >= maxBufferUs -> false
            else -> isLoading // Hysteresis band: stay sleeping when draining, stay filling when fetching
        }
        return isLoading
    }

    override fun shouldStartPlayback(
        timeline: Timeline,
        mediaPeriodId: MediaSource.MediaPeriodId,
        bufferedDurationUs: Long,
        playbackSpeed: Float,
        rebuffering: Boolean,
        targetLiveOffsetUs: Long
    ): Boolean {
        val plan = planProvider()
        val requiredMs = if (rebuffering) {
            plan.bufferForPlaybackAfterRebufferMs
        } else {
            plan.bufferForPlaybackMs
        }
        val requiredUs = (requiredMs * 1_000L * playbackSpeed.coerceAtLeast(1f)).toLong()
        return requiredUs <= 0L ||
            bufferedDurationUs >= requiredUs ||
            allocator.totalBytesAllocated >= targetBufferBytes
    }

    private fun reset(resetAllocator: Boolean) {
        isLoading = false
        targetBufferBytes = planProvider().targetBufferBytes
        if (resetAllocator) {
            allocator.reset()
        }
    }
}
