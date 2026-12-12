package com.shrovia.player.playback

import com.shrovia.player.kestrel.StreamDeliveryMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkSpeedometerTest {

    @Test
    fun `30m segmented mode uses compact RAM window under 12 MiB`() {
        val plan = NetworkSpeedometer.computeBufferPlan(
            streamBitrateKbps = 128L,
            playbackSpeed = 1.0f,
            isLocalFile = false,
            deliveryMode = StreamDeliveryMode.SEGMENTED_30M
        )
        assertEquals(SpeedometerTier.SEGMENTED_30M, plan.tier)
        assertEquals(120_000, plan.maxBufferMs)
        assertEquals(30_000, plan.minBufferMs)
        assertEquals(1_500, plan.bufferForPlaybackMs)
        assertEquals(12 * 1024 * 1024, plan.targetBufferBytes)
    }

    @Test
    fun `ram ceiling strictly caps high bitrate streams under 12 MiB`() {
        // 1024 kbps PCM/lossless stream at 1.5x speed = 192 KB/s drain -> 12 MiB holds ~64s
        val plan = NetworkSpeedometer.computeBufferPlan(
            streamBitrateKbps = 1024L,
            playbackSpeed = 1.5f,
            isLocalFile = false,
            deliveryMode = StreamDeliveryMode.LIVE_STREAM
        )
        assertEquals(12 * 1024 * 1024, plan.targetBufferBytes)
        assertTrue(plan.maxBufferMs in 50_000..70_000)
        assertTrue(plan.minBufferMs < plan.maxBufferMs)
    }

    @Test
    fun `live stream mode holds generous 8-minute network cushion`() {
        val plan = NetworkSpeedometer.computeBufferPlan(
            streamBitrateKbps = 128L,
            playbackSpeed = 1.0f,
            isLocalFile = false,
            deliveryMode = StreamDeliveryMode.LIVE_STREAM
        )
        assertEquals(SpeedometerTier.LIVE_STREAM, plan.tier)
        assertEquals(480_000, plan.maxBufferMs)
        assertEquals(180_000, plan.minBufferMs)
        assertEquals(10_000, plan.bufferForPlaybackAfterRebufferMs)
    }

    @Test
    fun `local files use minimal 2 MiB RAM budget`() {
        val plan = NetworkSpeedometer.computeBufferPlan(
            streamBitrateKbps = 256L,
            playbackSpeed = 2.0f,
            isLocalFile = true
        )
        assertEquals(SpeedometerTier.LOCAL, plan.tier)
        assertEquals(2 * 1024 * 1024, plan.targetBufferBytes)
        assertEquals(20_000, plan.maxBufferMs)
        assertEquals(5_000, plan.backBufferDurationMs)
    }
}
