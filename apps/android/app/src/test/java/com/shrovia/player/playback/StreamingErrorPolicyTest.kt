package com.shrovia.player.playback

import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException

class StreamingErrorPolicyTest {

    @Test
    fun `http 401 and 404 fail fast without pointless retries`() {
        val authErr = StreamingErrorPolicy.classifyHttpStatus(401)
        assertFalse(authErr.shouldAutoRetry)
        assertFalse(authErr.shouldReprobeEndpoints)
        assertTrue(authErr.userMessage.contains("401"))

        val notFoundErr = StreamingErrorPolicy.classifyHttpStatus(404)
        assertFalse(notFoundErr.shouldAutoRetry)
        assertTrue(notFoundErr.userMessage.contains("404"))
    }

    @Test
    fun `http 416 triggers single metadata refresh recovery without endpoint reprobe or loader loop`() {
        val rangeErr = StreamingErrorPolicy.classifyHttpStatus(416)
        assertTrue(rangeErr.isRangeError)
        assertFalse(rangeErr.shouldAutoRetry)
        assertFalse(rangeErr.shouldReprobeEndpoints)
        assertEquals(416, rangeErr.httpStatusCode)

        val policy = AdaptiveLoadErrorPolicy()
        assertEquals(C.TIME_UNSET, policy.evaluateRetryStatus(416, 1, "kestrel://books/1/stream"))
    }

    @Test
    fun `http 500 retries with backoff without invalidating active route`() {
        val serverErr = StreamingErrorPolicy.classifyHttpStatus(503)
        assertTrue(serverErr.shouldAutoRetry)
        assertFalse(serverErr.shouldReprobeEndpoints)

        var invalidatedRoute: Boolean? = null
        val policy = AdaptiveLoadErrorPolicy(
            onUpstreamIoFailure = { _, isRoute -> invalidatedRoute = isRoute },
            jitterFactorProvider = { 0.0 }
        )
        val delay = policy.evaluateRetryStatus(503, 1, "kestrel://books/1/stream")
        assertEquals(400L, delay)
        assertEquals(false, invalidatedRoute)
    }

    @Test
    fun `adaptive load policy backs off up to 60s across extended window then yields cleanly`() {
        var nowMs = 1_000L
        var lastRouteInvalidation: Boolean? = null
        val policy = AdaptiveLoadErrorPolicy(
            onUpstreamIoFailure = { _, isRoute -> lastRouteInvalidation = isRoute },
            minRetryCount = 24,
            maxRetryWindowMs = 12L * 60_000L,
            clockMs = { nowMs },
            jitterFactorProvider = { 0.0 }
        )
        assertEquals(24, policy.getMinimumLoadableRetryCount(C.DATA_TYPE_MEDIA))
        assertEquals(400L, policy.evaluateRetry(SocketTimeoutException("timeout"), 1, "kestrel://books/1/stream"))
        assertEquals(true, lastRouteInvalidation)

        assertEquals(60_000L, policy.evaluateRetry(IOException("stalled"), 10, "kestrel://books/1/stream"))

        nowMs += 13L * 60_000L
        assertEquals(C.TIME_UNSET, policy.evaluateRetry(SocketTimeoutException("timeout"), 11, "kestrel://books/1/stream"))

        policy.resetRetryWindow()
        assertEquals(400L, policy.evaluateRetry(SocketTimeoutException("timeout"), 1, "kestrel://books/1/stream"))
    }

    @Test
    fun `if-range mismatch exception fast-fails loader retries as a range realignment event`() {
        val ex = IOException(
            "wrapped http open failure",
            IfRangeMismatchException("http://100.96.216.112:8484/api/v1/books/1/stream")
        )
        val classified = StreamingErrorPolicy.classifyErrorDetails(
            errorCode = PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            errorCodeName = "ERROR_CODE_IO_UNSPECIFIED",
            causeChain = generateSequence<Throwable>(ex) { it.cause }.toList(),
            uri = "kestrel://books/1/stream"
        )
        assertTrue(classified.isRangeError)
        assertFalse(classified.shouldAutoRetry)
        assertEquals(C.TIME_UNSET, AdaptiveLoadErrorPolicy().evaluateRetry(ex, 1, "kestrel://books/1/stream"))
    }

    @Test
    fun `socket timeout classifies as transient with alternate route reprobe`() {
        val res = StreamingErrorPolicy.classifyErrorDetails(
            errorCode = PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            errorCodeName = "ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT",
            causeChain = listOf(SocketTimeoutException("connect timed out")),
            uri = "http://192.168.1.58:8484/api/v1/books/1/stream"
        )
        assertTrue(res.shouldAutoRetry)
        assertTrue(res.shouldReprobeEndpoints)
        assertTrue(res.userMessage.contains("timed out", ignoreCase = true))
    }

    @Test
    fun `connect exception reprobes on http stream but not on local file`() {
        val httpRes = StreamingErrorPolicy.classifyErrorDetails(
            errorCode = PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            errorCodeName = "ERROR_CODE_IO_NETWORK_CONNECTION_FAILED",
            causeChain = listOf(ConnectException("refused")),
            uri = "http://192.168.1.58:8484/api/v1/books/1/stream"
        )
        assertTrue(httpRes.shouldAutoRetry)
        assertTrue(httpRes.shouldReprobeEndpoints)

        val localRes = StreamingErrorPolicy.classifyErrorDetails(
            errorCode = PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            errorCodeName = "ERROR_CODE_IO_UNSPECIFIED",
            causeChain = listOf(ConnectException("unexpected")),
            uri = "file:///storage/emulated/0/book.m4b"
        )
        assertFalse(localRes.shouldReprobeEndpoints)
    }
}
