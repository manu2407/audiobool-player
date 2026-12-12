package com.shrovia.player.playback

import com.shrovia.player.kestrel.StreamDeliveryMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamUiSummaryTest {

    @Test
    fun `player stream bar reflects 30m ready segment and 50 percent next-segment state`() {
        val seg0 = SegmentSnapshot(
            index = 0,
            startMs = 0L,
            endMs = 1_800_000L,
            cachedBytes = 28_800_000L,
            totalBytes = 28_800_000L,
            state = SegmentDisplayState.READY,
            isCurrent = true
        )
        val seg1 = SegmentSnapshot(
            index = 1,
            startMs = 1_800_000L,
            endMs = 3_600_000L,
            cachedBytes = 14_400_000L,
            totalBytes = 28_800_000L,
            state = SegmentDisplayState.DOWNLOADING,
            isCurrent = false
        )
        val speed = SpeedometerSnapshot(
            latencyMs = 24L,
            throughputBps = 2_097_152L,
            bitrateKbps = 128L,
            isLocalSource = false,
            tier = SpeedometerTier.SEGMENTED_30M,
            plan = NetworkSpeedometer.computeBufferPlan(deliveryMode = StreamDeliveryMode.SEGMENTED_30M)
        )
        val diag = StreamingDiagnosticsSnapshot(
            playerStateLabel = "READY",
            positionMs = 900_000L, // 15m -> 50% of 30m seg
            bufferedAheadMs = 18_000L,
            diskCachedAheadMs = 900_000L,
            readySegmentCount = 1,
            totalSegmentCount = 49,
            activeSegmentIndex = 0,
            segments = listOf(seg0, seg1),
            audioStructure = StreamAudioStructure(segmentDurationMs = 1_800_000L)
        )

        val model = StreamUiSummary.buildPlayerBar(speed, diag)
        assertTrue(model.isSegmentedMode)
        assertTrue(model.showHalfwayMarker)
        assertEquals(StreamHealthLevel.ACTIVE, model.healthLevel)
        assertTrue(model.headline.contains("Seg 2/49 downloading"))
        assertTrue(model.headline.contains("50%"))
        assertEquals("24 ms · 2.0 MB/s", model.networkTag)
        assertEquals(0.5f, model.playheadInSegmentFraction, 0.01f)
        assertEquals(1.0f, model.cachedInSegmentFraction, 0.01f)
        assertTrue(model.nextDetail.contains("Downloading 50%"))
    }

    @Test
    fun `player stream bar switches cleanly for live stream mode`() {
        val speed = SpeedometerSnapshot(
            latencyMs = 45L,
            throughputBps = 524_288L,
            bitrateKbps = 128L,
            isLocalSource = false,
            tier = SpeedometerTier.LIVE_STREAM,
            plan = NetworkSpeedometer.computeBufferPlan(deliveryMode = StreamDeliveryMode.LIVE_STREAM)
        )
        val diag = StreamingDiagnosticsSnapshot(
            playerStateLabel = "READY",
            bufferedAheadMs = 60_000L
        )

        val model = StreamUiSummary.buildPlayerBar(speed, diag)
        assertFalse(model.isSegmentedMode)
        assertFalse(model.showHalfwayMarker)
        assertEquals(StreamHealthLevel.GOOD, model.healthLevel)
        assertEquals("Live Stream · 60s buffered", model.headline)
        assertEquals("45 ms · 512 KB/s", model.networkTag)
    }

    @Test
    fun `storage summary computes dual cache split, readable path, and tight cap warning`() {
        val diag = StreamingDiagnosticsSnapshot(
            readySegmentCount = 2,
            totalSegmentCount = 49,
            segments = listOf(
                SegmentSnapshot(0, 0L, 1_800_000L, 45L * 1024L * 1024L, 45L * 1024L * 1024L, SegmentDisplayState.READY, true)
            ),
            audioStructure = StreamAudioStructure(
                bookTitle = "Return of the Runebound Professor 2",
                containerFormat = "M4B",
                codecLabel = "AAC",
                sampleRateHz = 44_100L,
                channels = 2,
                bitrateKbps = 200L,
                durationMs = 86_400_000L,
                segmentDurationMs = 1_800_000L,
                sourceKindLabel = "Server 30m Index"
            ),
            storageSummary = StreamStorageSummary(
                cacheDirectoryPath = "/data/user/0/com.SHROVIA.player/cache/kestrel_stream_cache",
                indexDirectoryPath = "/data/user/0/com.SHROVIA.player/cache/kestrel_seek_index",
                activeTrackCachedBytes = 45L * 1024L * 1024L,
                totalStreamCacheBytes = 55L * 1024L * 1024L,
                maxStreamCacheBytes = 64L * 1024L * 1024L
            )
        )

        val storage = StreamUiSummary.buildStorageSummary(
            diag = diag,
            fallbackCapMb = 64,
            fallbackUsedMb = 55,
            deliveryMode = StreamDeliveryMode.SEGMENTED_30M
        )
        assertEquals(45L * 1024L * 1024L, storage.activeBookBytes)
        assertEquals(10L * 1024L * 1024L, storage.otherBooksBytes)
        assertEquals("App Cache / kestrel_stream_cache", storage.readableLocation)
        assertEquals("M4B · AAC · 200 kbps · 44.1 kHz", storage.audioSpecSummary)
        assertEquals("49 × 30m segments (Server 30m Index)", storage.segmentRuleSummary)
        assertTrue(storage.isTightCapWarning)

        // Even at ordinary 128 kbps (~28.8 MB/seg), 64 MB cap must flag tight-cap warning for dual 30m chunks
        val diag128 = diag.copy(audioStructure = diag.audioStructure.copy(bitrateKbps = 128L))
        val storage128 = StreamUiSummary.buildStorageSummary(
            diag = diag128,
            fallbackCapMb = 64,
            fallbackUsedMb = 29,
            deliveryMode = StreamDeliveryMode.SEGMENTED_30M
        )
        assertTrue(storage128.isTightCapWarning)
    }

    @Test
    fun `server 30m segment planner installs N immediately and waits until 50 percent before N+1`() {
        val segs = listOf(
            RollingSegment(0, 0L, 1_800_000L, 0L, 28_800_000L, SegmentCacheState.NOT_CACHED),
            RollingSegment(1, 1_800_000L, 3_600_000L, 28_800_000L, 28_800_000L, SegmentCacheState.NOT_CACHED)
        )
        // Before Seg 0 is cached, download Seg 0 in full immediately
        val initialEval = RollingSegmentPlanner.evaluateHorizon(segs, currentPosMs = 10_000L)
        assertNotNull(initialEval.nextSegmentToFetch)
        assertEquals(0, initialEval.nextSegmentToFetch!!.index)

        // Once Seg 0 is READY, do NOT fetch Seg 1 while playhead < 50% (15m = 900,000ms)
        val afterSeg0 = listOf(segs[0].copy(state = SegmentCacheState.READY), segs[1])
        val beforeHalf = RollingSegmentPlanner.evaluateHorizon(afterSeg0, currentPosMs = 899_000L)
        assertNull(beforeHalf.nextSegmentToFetch)
        assertEquals(1, beforeHalf.readySegmentCount)

        // At >= 50% (15m), immediately schedule Seg 1
        val atHalf = RollingSegmentPlanner.evaluateHorizon(afterSeg0, currentPosMs = 900_000L)
        assertNotNull(atHalf.nextSegmentToFetch)
        assertEquals(1, atHalf.nextSegmentToFetch!!.index)
    }
}
