package com.shrovia.player.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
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

data class ClassifiedPlaybackError(
    val userMessage: String,
    val shouldAutoRetry: Boolean,
    val shouldReprobeEndpoints: Boolean,
    val isRangeError: Boolean = false,
    val httpStatusCode: Int? = null
)

/**
 * Classifies Media3 [PlaybackException] causes into clear user guidance and
 * smart recovery directives instead of raw error-code names.
 */
@OptIn(UnstableApi::class)
object StreamingErrorPolicy {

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
        val httpEx = causeChain.filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
        if (httpEx != null) {
            return classifyHttpStatus(httpEx.responseCode)
        }

        val root = causeChain.lastOrNull()
        val isHttpUri = uri?.startsWith("http://") == true || uri?.startsWith("https://") == true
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
            shouldAutoRetry = true,
            shouldReprobeEndpoints = false,
            isRangeError = true,
            httpStatusCode = statusCode
        )
        in 500..599 -> ClassifiedPlaybackError(
            userMessage = "Kestrel server error (HTTP $statusCode). Retrying…",
            shouldAutoRetry = true,
            shouldReprobeEndpoints = true,
            httpStatusCode = statusCode
        )
        else -> ClassifiedPlaybackError(
            userMessage = "HTTP error $statusCode from audio stream.",
            shouldAutoRetry = statusCode >= 500 || statusCode == 408 || statusCode == 429,
            shouldReprobeEndpoints = statusCode >= 500,
            httpStatusCode = statusCode
        )
    }
}

/**
 * Media3 [DefaultLoadErrorHandlingPolicy] that fast-fails non-retryable HTTP errors
 * (401/403/404/410/416) immediately instead of burning 10+ seconds in retries.
 */
@OptIn(UnstableApi::class)
class AdaptiveLoadErrorPolicy : DefaultLoadErrorHandlingPolicy(4) {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val ex = loadErrorInfo.exception
        if (ex is HttpDataSource.InvalidResponseCodeException) {
            when (ex.responseCode) {
                401, 403, 404, 410, 416 -> return C.TIME_UNSET
            }
        }
        return when (loadErrorInfo.errorCount) {
            1 -> 500L
            2 -> 1_200L
            3 -> 2_500L
            else -> 4_500L
        }
    }
}
