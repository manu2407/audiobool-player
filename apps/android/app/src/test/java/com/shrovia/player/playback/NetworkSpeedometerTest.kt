package com.shrovia.player.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkSpeedometerTest {

    @Test
    fun `fast LAN link gets 3-minute burst window with 1-minute refill hysteresis`() {
        // 128 kbps audio = 16 KB/s; 5 MB/s LAN (> 300x safety ratio, 12ms RTT)
        val plan = NetworkSpeedometer.computeBufferPlan(
            latencyMs = 12L,
            throughputBps = 5L * 1024L * 1024L,
            streamBitrateKbps = 128L,
            playbackSpeed = 1.0f,
            isLocalFile = false
        )
        assertEquals(SpeedometerTier.LAN_FAST, plan.tier)
        assertEquals(180_000, plan.maxBufferMs) // 3 minutes target buffer
        assertEquals(60_000, plan.minBufferMs)  // refill triggered once 2m consumed (1m left)
        assertEquals(1_500, plan.bufferForPlaybackMs)
        assertEquals(12 * 1024 * 1024, plan.targetBufferBytes)
    }

    @Test
    fun `ram ceiling strictly caps high bitrate streams under 12 MiB`() {
        // 1024 kbps PCM/lossless stream at 1.5x speed = 192 KB/s drain -> 12 MiB holds ~64s
        val plan = NetworkSpeedometer.computeBufferPlan(
            latencyMs = 15L,
            throughputBps = 20L * 1024L * 1024L,
            streamBitrateKbps = 1024L,
            playbackSpeed = 1.5f,
            isLocalFile = false
        )
        assertEquals(12 * 1024 * 1024, plan.targetBufferBytes)
        assertTrue(plan.maxBufferMs in 50_000..70_000)
        assertTrue(plan.minBufferMs < plan.maxBufferMs)
    }

    @Test
    fun `high RTT or constrained link increases jitter protection and caps max buffer`() {
        val plan = NetworkSpeedometer.computeBufferPlan(
            latencyMs = 600L,
            throughputBps = 35_000L,
            streamBitrateKbps = 128L,
            playbackSpeed = 1.0f,
            isLocalFile = false
        )
        assertEquals(SpeedometerTier.CONSTRAINED, plan.tier)
        assertEquals(60_000, plan.maxBufferMs)
        assertTrue(plan.bufferForPlaybackAfterRebufferMs >= 9_000)
        assertEquals(10_000, plan.backBufferDurationMs)
    }

    @Test
    fun `local files use minimal 2 MiB RAM budget`() {
        val plan = NetworkSpeedometer.computeBufferPlan(
            latencyMs = 0L,
            throughputBps = 0L,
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
