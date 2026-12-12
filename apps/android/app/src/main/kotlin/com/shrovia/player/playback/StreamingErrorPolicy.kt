package com.shrovia.player.playback

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.ParserException
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import java.io.FileNotFoundException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlin.math.roundToLong
import kotlin.random.Random

/**
 * Thrown when Kestrel answers HTTP 200 OK to a conditional `If-Range` ranged request,
 * indicating the underlying audio file changed and cached spans must be discarded before reading.
 */
class IfRangeMismatchException(val url: String) :
    IOException("If-Range mismatch (HTTP 200 on ranged request) for $url")

data class ClassifiedPlaybackError(
    val userMessage: String,
    val shouldAutoRetry: Boolean,
    val shouldReprobeEndpoints: Boolean,
    val isRangeError: Boolean = false,
    val httpStatusCode: Int? = null
)

/**
 * Classifies Media3 [PlaybackException] causes into clear user guidance and
 * unified recovery directives instead of raw error-code names.
 */
@OptIn(UnstableApi::class)
object StreamingErrorPolicy {

    internal val NON_RETRYABLE_HTTP_CODES = setOf(401, 403, 404, 410, 416)

    fun classify(error: PlaybackException, uri: String? = null): ClassifiedPlaybackError {
        val causeChain = generateSequence<Throwable>(error.cause) { it.cause }.toList()
        return classifyErrorDetails(
            errorCode = error.errorCode,
            errorCodeName = error.errorCodeName,
            causeChain = causeChain,
            uri = uri
        )
    }

    internal fun classifyErrorDetails(
        errorCode: Int,
        errorCodeName: String,
        causeChain: List<Throwable>,
        uri: String? = null
    ): ClassifiedPlaybackError {
        if (causeChain.any { it is IfRangeMismatchException }) {
            return ClassifiedPlaybackError(
                userMessage = "Audiobook file updated on server. Re-aligning playhead…",
                shouldAutoRetry = false,
                shouldReprobeEndpoints = false,
                isRangeError = true
            )
        }

        val httpEx = causeChain.filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
        if (httpEx != null) {
            return classifyHttpStatus(httpEx.responseCode)
        }

        val root = causeChain.lastOrNull()
        val isHttpUri = com.shrovia.player.kestrel.KestrelPlugin.isStreamingUri(uri)
        return when {
            root is FileNotFoundException || errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
                ClassifiedPlaybackError(
                    userMessage = "Audio file missing on storage. Rescan your folder in Settings.",
                    shouldAutoRetry = false,
                    shouldReprobeEndpoints = false
                )
            root is UnknownHostException ->
                ClassifiedPlaybackError(
                    userMessage = "Cannot resolve Kestrel server host. Switching endpoints…",
                    shouldAutoRetry = true,
                    shouldReprobeEndpoints = true
                )
            root is SocketTimeoutException || errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                ClassifiedPlaybackError(
                    userMessage = "Server response timed out. Trying alternate LAN/Tailscale route…",
                    shouldAutoRetry = true,
                    shouldReprobeEndpoints = true
                )
            root is ConnectException || errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ->
                ClassifiedPlaybackError(
                    userMessage = if (isHttpUri) {
                        "Cannot reach Kestrel server. Checking LAN/Tailscale…"
                    } else {
                        "Unable to open audio stream."
                    },
                    shouldAutoRetry = isHttpUri,
                    shouldReprobeEndpoints = isHttpUri
                )
            root is SSLException ->
                ClassifiedPlaybackError(
                    userMessage = "TLS/HTTPS handshake failed. Check http:// vs https:// in Kestrel Server settings.",
                    shouldAutoRetry = false,
                    shouldReprobeEndpoints = false
                )
            root is ParserException ||
                errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
                errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ->
                ClassifiedPlaybackError(
                    userMessage = "Corrupt or unsupported audio container in this book.",
                    shouldAutoRetry = false,
                    shouldReprobeEndpoints = false
                )
            else ->
                ClassifiedPlaybackError(
                    userMessage = errorCodeName.removePrefix("ERROR_CODE_").replace('_', ' ').lowercase()
                        .replaceFirstChar { it.uppercase() },
                    shouldAutoRetry = isHttpUri,
                    shouldReprobeEndpoints = isHttpUri
                )
        }
    }

    fun classifyHttpStatus(statusCode: Int): ClassifiedPlaybackError = when (statusCode) {
        401, 403 -> ClassifiedPlaybackError(
            userMessage = "Kestrel rejected access (HTTP $statusCode). Update your API Token in Settings.",
            shouldAutoRetry = false,
            shouldReprobeEndpoints = false,
            httpStatusCode = statusCode
        )
        404, 410 -> ClassifiedPlaybackError(
            userMessage = "Audio track missing on server (HTTP $statusCode). Sync Library to refresh.",
            shouldAutoRetry = false,
            shouldReprobeEndpoints = false,
            httpStatusCode = statusCode
        )
        416 -> ClassifiedPlaybackError(
            userMessage = "Stream seek offset out of bounds (HTTP 416). Re-aligning playhead…",
            shouldAutoRetry = false,
            shouldReprobeEndpoints = false,
            isRangeError = true,
            httpStatusCode = statusCode
        )
        in 500..599 -> ClassifiedPlaybackError(
            // Server was reached cleanly; retry in place without invalidating active route.
            userMessage = "Kestrel server error (HTTP $statusCode). Retrying…",
            shouldAutoRetry = true,
            shouldReprobeEndpoints = false,
            httpStatusCode = statusCode
        )
        else -> ClassifiedPlaybackError(
            userMessage = "HTTP error $statusCode from audio stream.",
            shouldAutoRetry = statusCode >= 500 || statusCode == 408 || statusCode == 429,
            shouldReprobeEndpoints = false,
            httpStatusCode = statusCode
        )
    }

    fun isRetryableException(exception: Throwable): Boolean {
        val chain = generateSequence<Throwable>(exception) { it.cause }.toList()
        if (chain.any {
                it is IfRangeMismatchException ||
                    it is FileNotFoundException ||
                    it is SSLException ||
                    it is ParserException ||
                    it is OutOfMemoryError
            }
        ) {
            return false
        }
        val httpEx = chain.filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
        if (httpEx != null) {
            return classifyHttpStatus(httpEx.responseCode).shouldAutoRetry
        }
        return true
    }
}

/**
 * Media3 [DefaultLoadErrorHandlingPolicy] engineered to keep ExoPlayer in `STATE_BUFFERING`
 * (preserving FGS & wake locks across transient screen-off tunnel drops for up to ~12 min)
 * with jittered exponential backoff capped at 60 s, while fast-failing auth/range/container errors
 * and never invalidating healthy routes on HTTP 5xx.
 */
@OptIn(UnstableApi::class)
class AdaptiveLoadErrorPolicy(
    private val onUpstreamIoFailure: ((failedUri: String?, isRouteFailure: Boolean) -> Unit)? = null,
    private val minRetryCount: Int = DEFAULT_STREAM_RETRY_COUNT,
    private val maxRetryWindowMs: Long = DEFAULT_MAX_RETRY_WINDOW_MS,
    private val clockMs: () -> Long = { defaultMonotonicClockMs() },
    private val jitterFactorProvider: () -> Double = { Random.nextDouble(-0.15, 0.15) }
) : DefaultLoadErrorHandlingPolicy(minRetryCount) {

    @Volatile
    private var firstFailureElapsedMs: Long = 0L

    fun resetRetryWindow() {
        firstFailureElapsedMs = 0L
    }

    override fun getMinimumLoadableRetryCount(dataType: Int): Int = minRetryCount

    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long =
        evaluateRetry(
            exception = loadErrorInfo.exception,
            errorCount = loadErrorInfo.errorCount,
            uriString = loadErrorInfo.loadEventInfo.uri?.toString()
        )

    internal fun evaluateRetry(
        exception: Throwable,
        errorCount: Int,
        uriString: String?
    ): Long {
        if (!StreamingErrorPolicy.isRetryableException(exception)) {
            return C.TIME_UNSET
        }
        val statusCode = generateSequence<Throwable>(exception) { it.cause }
            .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
            .firstOrNull()
            ?.responseCode
        return evaluateRetryStatus(statusCode, errorCount, uriString)
    }

    internal fun evaluateRetryStatus(
        httpStatusCode: Int?,
        errorCount: Int,
        uriString: String?
    ): Long {
        if (httpStatusCode in StreamingErrorPolicy.NON_RETRYABLE_HTTP_CODES) {
            return C.TIME_UNSET
        }
        if (httpStatusCode != null && !StreamingErrorPolicy.classifyHttpStatus(httpStatusCode).shouldAutoRetry) {
            return C.TIME_UNSET
        }

        val now = clockMs()
        if (errorCount <= 1 || firstFailureElapsedMs == 0L) {
            firstFailureElapsedMs = now
        } else if (now - firstFailureElapsedMs >= maxRetryWindowMs) {
            return C.TIME_UNSET
        }

        // Only transport/DNS/timeout errors warrant marking a route suspect; 5xx means server responded.
        val isRouteFailure = httpStatusCode == null
        onUpstreamIoFailure?.invoke(uriString, isRouteFailure)

        val baseDelayMs = when (errorCount) {
            1 -> 400L
            2 -> 1_000L
            3 -> 2_000L
            4 -> 4_000L
            5 -> 8_000L
            6 -> 15_000L
            7 -> 30_000L
            8 -> 45_000L
            else -> MAX_RETRY_DELAY_MS
        }
        val jitter = jitterFactorProvider().coerceIn(-0.25, 0.25)
        return (baseDelayMs * (1.0 + jitter)).roundToLong().coerceIn(200L, MAX_RETRY_DELAY_MS)
    }

    companion object {
        const val DEFAULT_STREAM_RETRY_COUNT = 24
        const val DEFAULT_MAX_RETRY_WINDOW_MS = 12L * 60_000L
        const val MAX_RETRY_DELAY_MS = 60_000L

        private fun defaultMonotonicClockMs(): Long = try {
            SystemClock.elapsedRealtime()
        } catch (_: Throwable) {
            System.nanoTime() / 1_000_000L
        }
    }
}
