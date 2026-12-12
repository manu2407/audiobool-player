package com.shrovia.player.kestrel

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.ContentMetadataMutations
import com.shrovia.player.playback.AdaptiveLoadErrorPolicy
import com.shrovia.player.playback.ChapterCacheManager
import com.shrovia.player.playback.OffloadPolicyEvaluator
import com.shrovia.player.playback.PinningLruCacheEvictor
import com.shrovia.player.playback.SleepTimer
import com.shrovia.player.playback.SleepTimerMode
import java.net.SocketTimeoutException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.NavigableSet
import java.util.TreeSet

@OptIn(UnstableApi::class)
class KestrelMilestone2Test {

    private class FakeCache(private val evictor: PinningLruCacheEvictor) : Cache {
        val spans = linkedSetOf<CacheSpan>()

        fun addTestSpan(span: CacheSpan) {
            spans.add(span)
            evictor.onSpanAdded(this, span)
        }

        override fun getUid(): Long = 1L
        override fun release() {}
        override fun addListener(key: String, listener: Cache.Listener): NavigableSet<CacheSpan> = TreeSet()
        override fun removeListener(key: String, listener: Cache.Listener) {}
        override fun getCachedSpans(key: String): NavigableSet<CacheSpan> =
            TreeSet<CacheSpan>().apply { addAll(spans.filter { it.key == key }) }
        override fun getKeys(): MutableSet<String> = spans.map { it.key }.toMutableSet()
        override fun getCacheSpace(): Long = spans.sumOf { it.length }
        override fun startReadWrite(key: String, position: Long, length: Long): CacheSpan =
            throw UnsupportedOperationException()
        override fun startReadWriteNonBlocking(key: String, position: Long, length: Long): CacheSpan? = null
        override fun startFile(key: String, position: Long, length: Long): File =
            throw UnsupportedOperationException()
        override fun commitFile(file: File, length: Long) {}
        override fun releaseHoleSpan(holeSpan: CacheSpan) {}
        override fun removeResource(key: String) {
            spans.filter { it.key == key }.forEach { removeSpan(it) }
        }
        override fun removeSpan(span: CacheSpan) {
            if (spans.remove(span)) {
                evictor.onSpanRemoved(this, span)
            }
        }
        override fun isCached(key: String, position: Long, length: Long): Boolean = false
        override fun getCachedLength(key: String, position: Long, length: Long): Long = 0L
        override fun getCachedBytes(key: String, position: Long, length: Long): Long = 0L
        override fun applyContentMetadataMutations(key: String, mutations: ContentMetadataMutations) {}
        override fun getContentMetadata(key: String): ContentMetadata =
            androidx.media3.datasource.cache.DefaultContentMetadata.EMPTY
    }

    @Test
    fun `offload policy allows offload strictly for 1_0x un-effected playback without skip silence`() {
        val allowed = OffloadPolicyEvaluator.evaluate(
            userEnabled = true,
            speed = 1.0f,
            skipSilence = false,
            hasActiveEffects = false
        )
        assertTrue(allowed.allowOffload)
        assertNull(allowed.bypassReason)

        val speedBlocked = OffloadPolicyEvaluator.evaluate(
            userEnabled = true,
            speed = 1.5f,
            skipSilence = false,
            hasActiveEffects = false
        )
        assertFalse(speedBlocked.allowOffload)
        assertNotNull(speedBlocked.bypassReason)

        val eqBlocked = OffloadPolicyEvaluator.evaluate(
            userEnabled = true,
            speed = 1.0f,
            skipSilence = false,
            hasActiveEffects = true
        )
        assertFalse(eqBlocked.allowOffload)

        val skipBlocked = OffloadPolicyEvaluator.evaluate(
            userEnabled = true,
            speed = 1.0f,
            skipSilence = true,
            hasActiveEffects = false
        )
        assertFalse(skipBlocked.allowOffload)

        val userBlocked = OffloadPolicyEvaluator.evaluate(
            userEnabled = false,
            speed = 1.0f,
            skipSilence = false,
            hasActiveEffects = false
        )
        assertFalse(userBlocked.allowOffload)
    }

    @Test
    fun `cache keys include contentEtag and runway scales with playback speed`() {
        assertEquals(
            "book:dune-1:track:0:abc123",
            KestrelKeys.kestrelCacheKey("kestrel-dune-1", 0, "\"abc123\"")
        )
        assertEquals(
            "book:dune-1:track:2:v0",
            KestrelKeys.kestrelCacheKey("dune-1", 2, "")
        )

        val r1x = ChapterCacheManager.computeRunwayBytes(bitrateKbps = 128L, speed = 1.0f)
        val r2x = ChapterCacheManager.computeRunwayBytes(bitrateKbps = 128L, speed = 2.0f)
        assertTrue(r2x > r1x)
        assertTrue(r1x >= 512L * 1024L)
        assertTrue(ChapterCacheManager.computeRunwayBytes(bitrateKbps = 640L, speed = 3.0f) <= 10L * 1024L * 1024L)
    }

    @Test
    fun `pinning lru evictor protects active moov head and tail while honoring runtime cap shrink`() {
        val mb = 1024L * 1024L
        val evictor = PinningLruCacheEvictor(initialMaxBytes = 20L * mb)
        val cache = FakeCache(evictor)
        val activeKey = "book:active:track:0:etag1"
        val fileSize = 100L * mb
        evictor.setPinnedTarget(activeKey, fileSize)

        val headSpan = CacheSpan(activeKey, 0L, 2L * mb, 100L, File("/tmp/h"))
        val tailMoovSpan = CacheSpan(activeKey, 96L * mb, 2L * mb, 110L, File("/tmp/t"))
        val middleOldSpan = CacheSpan(activeKey, 20L * mb, 6L * mb, 120L, File("/tmp/m"))
        val staleOtherBook1 = CacheSpan("book:old1:track:0:x", 0L, 8L * mb, 200L, File("/tmp/o1"))
        val staleOtherBook2 = CacheSpan("book:old2:track:0:y", 0L, 8L * mb, 300L, File("/tmp/o2"))

        cache.addTestSpan(headSpan)
        cache.addTestSpan(tailMoovSpan)
        cache.addTestSpan(middleOldSpan)
        cache.addTestSpan(staleOtherBook1)
        cache.addTestSpan(staleOtherBook2)

        // Head + tail of active book (older timestamps 100 & 110!) must stay pinned while
        // middle unpinned span (ts 120) or older unpinned spans get evicted to stay <= 20 MB.
        assertTrue(headSpan in cache.spans)
        assertTrue(tailMoovSpan in cache.spans)
        assertTrue(cache.cacheSpace <= 20L * mb)

        // Dynamically tighten cap to 16 MB at runtime (no SimpleCache recreate)
        evictor.updateMaxBytes(cache, 16L * mb)
        assertTrue(cache.cacheSpace <= 16L * mb)
        assertTrue(headSpan in cache.spans)
        assertTrue(tailMoovSpan in cache.spans)
    }

    @Test
    fun `sleep timer only enables accelerometer inside final 60s window`() {
        assertFalse(SleepTimer.isWithinShakeWindow(SleepTimerMode.Off, true, 30_000L))
        assertFalse(SleepTimer.isWithinShakeWindow(SleepTimerMode.Countdown, true, 120_000L))
        assertTrue(SleepTimer.isWithinShakeWindow(SleepTimerMode.Countdown, true, 60_000L))
        assertTrue(SleepTimer.isWithinShakeWindow(SleepTimerMode.EndOfChapter, true, 15_000L))
        assertFalse(SleepTimer.isWithinShakeWindow(SleepTimerMode.Countdown, false, 15_000L))
    }

    @Test
    fun `next-track prewarm gate triggers at 50 percent completion and strict 3-tier evictor protects pinned spans`() {
        assertFalse(ChapterCacheManager.isHalfwayCompleted(0L, 600_000L))
        assertFalse(ChapterCacheManager.isHalfwayCompleted(299_999L, 600_000L))
        assertTrue(ChapterCacheManager.isHalfwayCompleted(300_000L, 600_000L))
        assertTrue(ChapterCacheManager.isHalfwayCompleted(450_000L, 600_000L))

        val mb = 1024L * 1024L
        val evictor = PinningLruCacheEvictor(initialMaxBytes = 14L * mb)
        val cache = FakeCache(evictor)
        val activeKey = "book:b1:track:0:etag1"
        evictor.setPinnedTarget(activeKey, 100L * mb)

        // Pinned spans total 10 MB (> 50% of 14 MB) and have the oldest timestamps;
        // staleOther must STILL be evicted before either pinned span.
        val head = CacheSpan(activeKey, 0L, 2L * mb, 10L, File("/tmp/h2"))
        val tail = CacheSpan(activeKey, 90L * mb, 8L * mb, 20L, File("/tmp/t2"))
        val staleOther = CacheSpan("book:old:track:0:x", 0L, 8L * mb, 50L, File("/tmp/o3"))

        cache.addTestSpan(head)
        cache.addTestSpan(tail)
        cache.addTestSpan(staleOther)

        assertTrue(head in cache.spans)
        assertTrue(tail in cache.spans)
        assertFalse(staleOther in cache.spans)
    }

    @Test
    fun `load error policy notifies upstream failover on IO error and fast-fails 401 or 416`() {
        var failedUri: String? = null
        val policy = AdaptiveLoadErrorPolicy(
            onUpstreamIoFailure = { uri, _ -> failedUri = uri },
            jitterFactorProvider = { 0.0 }
        )

        val retryDelay = policy.evaluateRetry(
            exception = SocketTimeoutException("timeout"),
            errorCount = 1,
            uriString = "http://MX.local:8484/api/v1/books/1/stream"
        )
        assertEquals(400L, retryDelay)
        assertEquals("http://MX.local:8484/api/v1/books/1/stream", failedUri)

        failedUri = null
        assertEquals(
            C.TIME_UNSET,
            policy.evaluateRetryStatus(401, 1, "http://MX.local:8484/api/v1/books/1/stream")
        )
        assertEquals(
            C.TIME_UNSET,
            policy.evaluateRetryStatus(416, 1, "http://MX.local:8484/api/v1/books/1/stream")
        )
        assertNull(failedUri)
    }
}
