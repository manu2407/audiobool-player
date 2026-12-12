package com.shrovia.player.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PriorityTaskManager
import androidx.media3.common.util.UnstableApi
import com.shrovia.player.kestrel.KestrelPlugin
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(UnstableApi::class)
class StreamingArchitectureTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `stage 1 diagnostic store persists rolling events, bounds file growth, and survives reload`() {
        val logFile = tempFolder.newFile("streaming_diagnostics.jsonl")
        val store = DiagnosticEventStore(maxInMemoryEvents = 4, maxPersistedLines = 6, trimTargetLines = 4)
        store.attachFile(logFile)

        repeat(8) { i ->
            store.append(
                DiagnosticEvent(
                    timestampMs = 1_000L + i,
                    category = DiagnosticCategory.PREFETCH.name,
                    message = "Event $i"
                )
            )
        }

        val inMemory = store.snapshotEvents()
        assertEquals(4, inMemory.size)
        assertEquals("Event 7", inMemory.first().message)

        // Simulate app/service restart reloading the persisted JSONL file
        val reloaded = DiagnosticEventStore(maxInMemoryEvents = 4, maxPersistedLines = 6, trimTargetLines = 4)
        val restored = reloaded.attachFile(logFile)
        assertEquals(4, restored.size)
        assertEquals("Event 7", restored.first().message)
        assertEquals("Event 4", restored.last().message)

        assertTrue(reloaded.clear().isEmpty())
        assertEquals("", logFile.readText())
    }

    @Test
    fun `stage 2 shared PriorityTaskManager blocks preload when playback priority is active`() {
        val manager = PriorityTaskManager()
        manager.add(ChapterCacheManager.PRIORITY_PRELOAD)

        // With no playback active, preload proceeds
        assertTrue(manager.proceedNonBlocking(ChapterCacheManager.PRIORITY_PRELOAD))

        // Active playback registers higher priority (0 > -3000) -> preload yields
        manager.add(ChapterCacheManager.PRIORITY_PLAYBACK)
        assertFalse(manager.proceedNonBlocking(ChapterCacheManager.PRIORITY_PRELOAD))

        var threwPriorityTooLow = false
        try {
            manager.proceedOrThrow(ChapterCacheManager.PRIORITY_PRELOAD)
        } catch (_: PriorityTaskManager.PriorityTooLowException) {
            threwPriorityTooLow = true
        }
        assertTrue(threwPriorityTooLow)

        // Once playback finishes upstream load, preload proceeds again
        manager.remove(ChapterCacheManager.PRIORITY_PLAYBACK)
        assertTrue(manager.proceedNonBlocking(ChapterCacheManager.PRIORITY_PRELOAD))
        manager.remove(ChapterCacheManager.PRIORITY_PRELOAD)
    }

    @Test
    fun `stage 3 m4b seek index maps windows, enforces version etag isolation, and persists clean versions`() {
        val indexDir = tempFolder.newFolder("seek_idx")
        val store = M4bSeekIndexStore(indexDir)
        val anchors = listOf(
            SeekAnchor(timeUs = 0L, byteOffset = 2048L),
            SeekAnchor(timeUs = 120_000_000L, byteOffset = 1_800_000L),
            SeekAnchor(timeUs = 240_000_000L, byteOffset = 3_900_000L),
            SeekAnchor(timeUs = 360_000_000L, byteOffset = 6_000_000L)
        )
        val index = M4bTrackSeekIndex(
            bookId = "kestrel-civceo",
            trackIndex = 0,
            contentEtag = "etag-v1",
            fileSizeBytes = 6_000_000L,
            durationMs = 360_000L,
            kind = SeekIndexKind.EXACT_SEEK_MAP,
            anchors = anchors,
            mediaStartOffset = 2048L,
            schemaVersion = M4bTrackSeekIndex.CURRENT_SCHEMA_VERSION
        )
        store.save(index)

        assertNotNull(store.loadCached("kestrel-civceo", 0, "\"etag-v1\"", 6_000_000L))
        // Legacy unversioned (schemaVersion=1) cached index on disk must be invalidated automatically
        store.save(index.copy(schemaVersion = 1))
        assertNull(store.loadCached("kestrel-civceo", 0, "\"etag-v1\"", 6_000_000L))
        store.save(index)
        // Different ETag or file size must NEVER reuse the old index
        assertNull(store.loadCached("kestrel-civceo", 0, "\"etag-v2\"", 6_000_000L))
        assertNull(store.loadCached("kestrel-civceo", 0, "\"etag-v1\"", 6_500_000L))

        val seg0 = index.byteRangeForWindow(0L, 120_000L)!!
        assertEquals(0L, seg0.startByte)
        assertTrue(seg0.endExclusive >= 1_800_000L)

        val segLast = index.byteRangeForWindow(240_000L, 360_000L)!!
        assertEquals(3_900_000L, segLast.startByte)
        assertEquals(6_000_000L, segLast.endExclusive)

        // Saving a revised version cleans up stale version files on disk
        val v2 = index.copy(contentEtag = "etag-v2", fileSizeBytes = 6_500_000L)
        store.save(v2)
        assertNull(store.loadCached("kestrel-civceo", 0, "etag-v1", 6_000_000L))
        assertNotNull(store.loadCached("kestrel-civceo", 0, "etag-v2", 6_500_000L))

        // Degenerate constant-offset seek points are rejected
        assertNull(
            M4bSeekIndexStore.sanitizeMonotonicAnchors(
                listOf(
                    SeekAnchor(0L, 1024L),
                    SeekAnchor(30_000_000L, 1024L),
                    SeekAnchor(60_000_000L, 1024L)
                )
            )
        )
    }

    @Test
    fun `stage 4 rolling segment planner measures contiguous horizon strictly, honors 20m-40m bounds, and handles gaps`() {
        val totalMs = 3_600_000L // 60 minutes (30 x 2m segments)
        val totalBytes = 60_000_000L
        val index = M4bTrackSeekIndex.createBitrateFallback(
            bookId = "book-1",
            trackIndex = 0,
            contentEtag = "etag-a",
            fileSizeBytes = totalBytes,
            durationMs = totalMs,
            bitrateKbps = 133L
        )!!

        // Segments 0..4 cached, GAP at segment 5, segments 6..25 also cached
        val initialSegments = RollingSegmentPlanner.buildSegments(
            index,
            segmentDurationMs = 2L * 60L * 1000L
        ) { start, _ ->
            val segIdxApprox = (start / (totalBytes / 30)).toInt()
            segIdxApprox < 5 || segIdxApprox in 6..25
        }
        assertEquals(30, initialSegments.size)

        // Contiguous ahead from pos=0 MUST stop at the first gap (end of seg 4 = 10 min)
        val evalWithGap = RollingSegmentPlanner.evaluateHorizon(initialSegments, currentPosMs = 0L)
        assertEquals(10L * 60_000L, evalWithGap.contiguousAheadMs)
        assertTrue(evalWithGap.isUrgent) // < 20 min minimum threshold
        assertEquals(5, evalWithGap.nextSegmentToFetch?.index)

        // Once segments 0..19 (40 min = 20 x 2m) are READY, horizon hits target and stops queueing
        val fortyMinSegments = initialSegments.map { seg ->
            if (seg.index < 20) seg.copy(state = SegmentCacheState.READY)
            else seg.copy(state = SegmentCacheState.NOT_CACHED)
        }
        val evalTarget = RollingSegmentPlanner.evaluateHorizon(fortyMinSegments, currentPosMs = 0L)
        assertEquals(40L * 60_000L, evalTarget.contiguousAheadMs)
        assertFalse(evalTarget.isUrgent)
        assertNull(evalTarget.nextSegmentToFetch)

        // Verification from disk strips stale READY flags if SimpleCache evicted a span
        val verified = RollingSegmentPlanner.refreshVerificationFromDisk(fortyMinSegments) { start, _ ->
            start < 12_000_000L // only early segments remain on disk
        }
        assertTrue(verified.drop(10).all { it.state == SegmentCacheState.NOT_CACHED })

        // Backoff cooldown prevents tight retry loops on failing segments
        val failedSegs = verified.map { seg ->
            if (seg.index == 6) seg.copy(
                state = SegmentCacheState.FAILED_RETRYING,
                retryCount = 1,
                nextRetryAtMs = 5_000L
            ) else seg
        }
        val evalCooldown = RollingSegmentPlanner.evaluateHorizon(
            failedSegs.mapIndexed { idx, s -> if (idx < 6) s.copy(state = SegmentCacheState.READY) else s },
            currentPosMs = 0L,
            nowMs = 4_000L
        )
        assertNull(evalCooldown.nextSegmentToFetch)

        val evalRetryReady = RollingSegmentPlanner.evaluateHorizon(
            failedSegs.mapIndexed { idx, s -> if (idx < 6) s.copy(state = SegmentCacheState.READY) else s },
            currentPosMs = 0L,
            nowMs = 6_000L
        )
        assertEquals(6, evalRetryReady.nextSegmentToFetch?.index)
    }

    @Test
    fun `stage 3 sampleSeekMapToIndex validates seekability, samples 30s anchors, and maps non-uniform VBR ranges`() {
        val unseekable = object : androidx.media3.extractor.SeekMap {
            override fun isSeekable(): Boolean = false
            override fun getDurationUs(): Long = 600_000_000L
            override fun getSeekPoints(timeUs: Long) = androidx.media3.extractor.SeekMap.SeekPoints(
                androidx.media3.extractor.SeekPoint.START
            )
        }
        assertNull(
            M4bSeekIndexStore.sampleSeekMapToIndex(
                extractor = androidx.media3.extractor.mp4.Mp4Extractor(
                    androidx.media3.extractor.text.SubtitleParser.Factory.UNSUPPORTED,
                    0
                ),
                seekMap = unseekable,
                audioTrackId = C.INDEX_UNSET,
                bookId = "kestrel-vbr",
                trackIndex = 0,
                cleanEtag = "etag-vbr",
                fileSizeBytes = 12_000_000L,
                durationHintMs = 600_000L
            )
        )

        // Variable-bitrate seek map: dense speech in first 4 minutes, sparse later minutes
        val vbrSeekMap = object : androidx.media3.extractor.SeekMap {
            override fun isSeekable(): Boolean = true
            override fun getDurationUs(): Long = 360_000_000L // 6 minutes
            override fun getSeekPoints(timeUs: Long): androidx.media3.extractor.SeekMap.SeekPoints {
                val bytePos = when {
                    timeUs <= 0L -> 4_096L
                    timeUs <= 120_000_000L -> 4_096L + ((timeUs / 1_000_000L) * 40_000L) // ~320 kbps
                    timeUs <= 240_000_000L -> 4_804_096L + (((timeUs - 120_000_000L) / 1_000_000L) * 10_000L) // ~80 kbps
                    else -> 6_004_096L + (((timeUs - 240_000_000L) / 1_000_000L) * 20_000L)
                }
                val pt = androidx.media3.extractor.SeekPoint(timeUs, bytePos)
                return androidx.media3.extractor.SeekMap.SeekPoints(pt)
            }
        }

        val sampled = M4bSeekIndexStore.sampleSeekMapToIndex(
            extractor = androidx.media3.extractor.mp4.Mp4Extractor(
                androidx.media3.extractor.text.SubtitleParser.Factory.UNSUPPORTED,
                0
            ),
            seekMap = vbrSeekMap,
            audioTrackId = C.INDEX_UNSET,
            bookId = "kestrel-vbr",
            trackIndex = 0,
            cleanEtag = "etag-vbr",
            fileSizeBytes = 8_404_096L,
            durationHintMs = 360_000L
        )

        assertNotNull(sampled)
        assertEquals(SeekIndexKind.EXACT_SEEK_MAP, sampled!!.kind)
        // 0s..360s at 30s steps -> 13 exact anchors
        assertEquals(13, sampled.anchors.size)

        // Segment 0 (0..2m) must capture the higher-bitrate ~4.8 MB span cleanly (unlike constant bitrate math)
        val seg0 = sampled.byteRangeForWindow(0L, 120_000L)!!
        assertEquals(0L, seg0.startByte)
        assertTrue(seg0.endExclusive >= 4_804_096L)

        // Segment 1 (2m..4m) maps cleanly into the lower-bitrate ~1.2 MB span
        val seg1 = sampled.byteRangeForWindow(120_000L, 240_000L)!!
        assertEquals(4_804_096L, seg1.startByte)
        assertTrue(seg1.endExclusive >= 6_004_096L && seg1.endExclusive <= 6_200_000L)
    }

    @Test
    fun `server stream-index manifest builds multi-range segments, validates ETag, and persists locally`() {
        val indexDir = tempFolder.newFolder("server_idx")
        val store = M4bSeekIndexStore(indexDir)
        val manifest = KestrelPlugin.ServerStreamIndexManifest(
            version = 1,
            bookId = "book-server-1",
            trackIndex = 0,
            format = "m4b",
            durationUs = 240_000_000L,
            fileSize = 10_000_000L,
            etag = "book-server-1-0-10000000-1700000",
            segments = listOf(
                KestrelPlugin.ServerStreamIndexSegment(
                    index = 0,
                    startUs = 0L,
                    endUs = 120_000_000L,
                    ranges = listOf(
                        KestrelPlugin.ServerByteSpan(100_000L, 1_500_000L),
                        KestrelPlugin.ServerByteSpan(3_000_000L, 500_000L)
                    )
                ),
                KestrelPlugin.ServerStreamIndexSegment(
                    index = 1,
                    startUs = 120_000_000L,
                    endUs = 240_000_000L,
                    ranges = listOf(
                        KestrelPlugin.ServerByteSpan(3_500_000L, 2_000_000L)
                    )
                )
            )
        )

        // Mismatched ETag must reject the server manifest safely
        assertNull(
            M4bTrackSeekIndex.fromServerManifest(
                manifest = manifest,
                expectedBookId = "kestrel-book-server-1",
                expectedTrackIndex = 0,
                expectedEtag = "other-etag",
                expectedFileSize = 10_000_000L
            )
        )

        val parsed = M4bTrackSeekIndex.fromServerManifest(
            manifest = manifest,
            expectedBookId = "kestrel-book-server-1",
            expectedTrackIndex = 0,
            expectedEtag = "\"book-server-1-0-10000000-1700000\"",
            expectedFileSize = 10_000_000L
        )
        assertNotNull(parsed)
        assertEquals(SeekIndexKind.SERVER_MANIFEST, parsed!!.kind)
        store.save(parsed)
        assertNotNull(store.loadCached("kestrel-book-server-1", 0, "book-server-1-0-10000000-1700000", 10_000_000L))

        val built = RollingSegmentPlanner.buildSegments(parsed) { start, _ ->
            start == 100_000L // only first sub-range of seg 0 is cached, second sub-range (3_000_000) is missing
        }
        assertEquals(2, built.size)
        assertEquals(2, built[0].effectiveRanges.size)
        assertEquals(SegmentCacheState.NOT_CACHED, built[0].state)
    }

    @Test
    fun `audio engine lifecycle teardown is idempotent without attached session`() {
        AudioEngine.onPlayerReleased()
        AudioEngine.onPlayerReleased()
        AudioEngine.release()
        assertFalse(AudioEngine.loudnessEnabled.value)
        assertEquals(5, AudioEngine.eqBandCount)
    }

    @Test
    fun `if-range guard interceptor aborts HTTP 200 mismatch on ranged request before splicing`() {
        var evictedUrl: String? = null
        var evictedEtag: String? = null
        val client = OkHttpClient.Builder()
            .addInterceptor(ChapterCacheManager.buildIfRangeGuardInterceptor { url, stale ->
                evictedUrl = url
                evictedEtag = stale
            })
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("full-new-file".toResponseBody("audio/mp4".toMediaType()))
                    .build()
            }
            .build()

        var threw = false
        try {
            client.newCall(
                Request.Builder()
                    .url("http://100.96.216.112:8484/api/v1/books/b1/stream?track=0")
                    .header("Range", "bytes=65536-")
                    .header("If-Range", "\"old-etag\"")
                    .build()
            ).execute()
        } catch (_: IfRangeMismatchException) {
            threw = true
        }
        assertTrue(threw)
        assertEquals("http://100.96.216.112:8484/api/v1/books/b1/stream?track=0", evictedUrl)
        assertEquals("\"old-etag\"", evictedEtag)
    }

    @Test
    fun `recovery state machine pauses on noisy disconnect during RECONNECTING and resets on item change`() {
        val sm = PlaybackRecoveryStateMachine()
        sm.onPlayRequested(1_000L)
        assertTrue(sm.userIntentToPlay)
        assertEquals(SupervisorState.PLAYING, sm.state)

        sm.onRetryableError(2_000L)
        sm.onRetryableError(5_000L)
        assertEquals(SupervisorState.RECONNECTING, sm.state)
        assertEquals(2, sm.retryCount)
        assertTrue(sm.shouldAutoResumeOnRecovery())

        // Unplugging Bluetooth/headphones while reconnecting clears intent and blocks speaker blast.
        assertTrue(sm.onBecomingNoisyOrFocusLoss())
        assertFalse(sm.userIntentToPlay)
        assertFalse(sm.shouldAutoResumeOnRecovery())
        assertEquals(SupervisorState.USER_PAUSED, sm.state)

        // Fresh play -> ready resets backoff; media item change clears stale retry count.
        sm.onPlayRequested(6_000L)
        sm.onRetryableError(7_000L)
        assertEquals(1, sm.retryCount)
        sm.onPlayingReady()
        assertEquals(0, sm.retryCount)
        assertEquals(SupervisorState.PLAYING, sm.state)

        sm.onRetryableError(8_000L)
        sm.onMediaItemChanged(newIntentToPlay = true)
        assertEquals(0, sm.retryCount)
        assertEquals(SupervisorState.PLAYING, sm.state)
    }

    @Test
    fun `30m segments install current segment first and trigger next download at 50 percent (15m)`() {
        val thirtyMinUs = 1_800_000_000L
        val manifest = KestrelPlugin.ServerStreamIndexManifest(
            version = 2,
            bookId = "book-30m",
            trackIndex = 0,
            format = "m4b",
            durationUs = 3L * thirtyMinUs,
            fileSize = 90_000_000L,
            etag = "book-30m-etag",
            segments = listOf(
                KestrelPlugin.ServerStreamIndexSegment(0, 0L, thirtyMinUs, listOf(KestrelPlugin.ServerByteSpan(0L, 30_000_000L))),
                KestrelPlugin.ServerStreamIndexSegment(1, thirtyMinUs, 2L * thirtyMinUs, listOf(KestrelPlugin.ServerByteSpan(30_000_000L, 30_000_000L))),
                KestrelPlugin.ServerStreamIndexSegment(2, 2L * thirtyMinUs, 3L * thirtyMinUs, listOf(KestrelPlugin.ServerByteSpan(60_000_000L, 30_000_000L)))
            )
        )
        val idx = M4bTrackSeekIndex.fromServerManifest(manifest, "kestrel-book-30m", 0, "book-30m-etag", 90_000_000L)!!
        val initial = RollingSegmentPlanner.buildSegments(idx) { _, _ -> false }

        // At t = 0m: install current segment 0 immediately
        val atZero = RollingSegmentPlanner.evaluateHorizon(initial, currentPosMs = 0L)
        assertEquals(0, atZero.nextSegmentToFetch?.index)

        // Once segment 0 is installed and t = 14m (< 50%), do NOT launch segment 1 yet
        val seg0Ready = initial.map { if (it.index == 0) it.copy(state = SegmentCacheState.READY) else it }
        val beforeHalfway = RollingSegmentPlanner.evaluateHorizon(seg0Ready, currentPosMs = 14L * 60_000L)
        assertNull(beforeHalfway.nextSegmentToFetch)

        // Once playback hits 15m (50% of 30m segment 0), launch segment 1 immediately
        val atHalfway = RollingSegmentPlanner.evaluateHorizon(seg0Ready, currentPosMs = 15L * 60_000L)
        assertEquals(1, atHalfway.nextSegmentToFetch?.index)

        // Once segment 1 is installed and playback hits 45m (50% of segment 1), launch segment 2
        val seg0And1Ready = seg0Ready.map { if (it.index <= 1) it.copy(state = SegmentCacheState.READY) else it }
        val seg1BeforeHalf = RollingSegmentPlanner.evaluateHorizon(seg0And1Ready, currentPosMs = 44L * 60_000L)
        assertNull(seg1BeforeHalf.nextSegmentToFetch)
        val seg1AtHalf = RollingSegmentPlanner.evaluateHorizon(seg0And1Ready, currentPosMs = 45L * 60_000L)
        assertEquals(2, seg1AtHalf.nextSegmentToFetch?.index)
    }

    @Test
    fun `seg N+1 survives multi-minute outage past 4 failures and evictor protects unplayed active spans`() {
        val thirtyMinMs = 30L * 60_000L
        val failedSeg1After4 = RollingSegment(
            index = 1,
            startMs = thirtyMinMs,
            endMs = 2L * thirtyMinMs,
            byteStart = 28_800_000L,
            byteLength = 28_800_000L,
            state = SegmentCacheState.FAILED_RETRYING,
            retryCount = 4,
            nextRetryAtMs = 1_000_000L
        )
        val segs = listOf(
            RollingSegment(0, 0L, thirtyMinMs, 0L, 28_800_000L, SegmentCacheState.READY),
            failedSeg1After4
        )
        // Even after 4 failures (44s), retry #5 still becomes eligible once backoff expires (e.g. minute 18)
        val eligibleAtMinute18 = RollingSegmentPlanner.evaluateHorizon(
            segs,
            currentPosMs = 18L * 60_000L,
            nowMs = 1_000_001L
        )
        assertEquals(1, eligibleAtMinute18.nextSegmentToFetch?.index)
        assertEquals(60_000L, RollingSegmentPlanner.retryBackoffMs(8))

        // Already-played span [2MB..14MB) before protected [15MB..28.8MB) is NOT protected (evicted before Seg N unplayed half)
        assertFalse(
            PinningLruCacheEvictor.isSpanInProtectedWindow(
                spanKey = "book:b1:track:0:tag",
                spanPos = 2_000_000L,
                spanLength = 2_000_000L,
                activeKey = "book:b1:track:0:tag",
                winStart = 15_000_000L,
                winEnd = 28_800_000L
            )
        )
        // Unplayed remainder [20MB..22MB) of active Seg 0 IS protected against Seg 1 prefetch writes
        assertTrue(
            PinningLruCacheEvictor.isSpanInProtectedWindow(
                spanKey = "book:b1:track:0:tag",
                spanPos = 20_000_000L,
                spanLength = 2_000_000L,
                activeKey = "book:b1:track:0:tag",
                winStart = 15_000_000L,
                winEnd = 28_800_000L
            )
        )
    }

    @Test
    fun `orphaned DOWNLOADING or VERIFYING segments recover to QUEUED on cycle start`() {
        val thirtyMinMs = 30L * 60_000L
        val partialStuck = listOf(
            RollingSegment(0, 0L, thirtyMinMs, 0L, 28_800_000L, SegmentCacheState.VERIFYING),
            RollingSegment(1, thirtyMinMs, 2L * thirtyMinMs, 28_800_000L, 28_800_000L, SegmentCacheState.DOWNLOADING)
        )
        // Without reset, stuck states block re-fetching forever; with resetStaleActiveStates=true they recover.
        val recovered = RollingSegmentPlanner.refreshVerificationFromDisk(
            segments = partialStuck,
            resetStaleActiveStates = true
        ) { _, _ -> false }
        assertEquals(SegmentCacheState.QUEUED, recovered[0].state)
        assertEquals(SegmentCacheState.QUEUED, recovered[1].state)

        val eval = RollingSegmentPlanner.evaluateHorizon(recovered, currentPosMs = 600_000L) // 10m into Seg 0
        assertEquals(0, eval.nextSegmentToFetch?.index)
    }
}
