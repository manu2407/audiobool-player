package com.shrovia.player.playback

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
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
    fun `http 416 triggers range error recovery instead of endpoint reprobe`() {
        val rangeErr = StreamingErrorPolicy.classifyHttpStatus(416)
        assertTrue(rangeErr.isRangeError)
        assertTrue(rangeErr.shouldAutoRetry)
        assertFalse(rangeErr.shouldReprobeEndpoints)
        assertEquals(416, rangeErr.httpStatusCode)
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
