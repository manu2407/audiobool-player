package com.shrovia.player.playback

import androidx.media3.common.Player
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

enum class DiagnosticCategory {
    LIFECYCLE,
    LOAD,
    CACHE,
    PREFETCH,
    AUDIO,
    ERROR,
    INDEX
}

@Serializable
data class DiagnosticEvent(
    val timestampMs: Long,
    val category: String,
    val message: String,
    val detail: String = ""
)

enum class SegmentDisplayState {
    READY,
    DOWNLOADING,
    NEXT_QUEUED,
    FAILED,
    NOT_CACHED
}

data class SegmentSnapshot(
    val index: Int,
    val startMs: Long,
    val endMs: Long,
    val cachedBytes: Long,
    val totalBytes: Long,
    val state: SegmentDisplayState,
    val isCurrent: Boolean
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) (cachedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class StreamAudioStructure(
    val bookTitle: String = "",
    val containerFormat: String = "",
    val codecLabel: String = "",
    val sampleRateHz: Long = 0L,
    val channels: Int = 0,
    val bitrateKbps: Long = 0L,
    val durationMs: Long = 0L,
    val segmentDurationMs: Long = 30L * 60L * 1000L,
    val sourceKindLabel: String = ""
)

data class StreamStorageSummary(
    val cacheDirectoryPath: String = "",
    val indexDirectoryPath: String = "",
    val activeTrackCachedBytes: Long = 0L,
    val activeTrackTotalBytes: Long = 0L,
    val totalStreamCacheBytes: Long = 0L,
    val maxStreamCacheBytes: Long = 128L * 1024L * 1024L
)

data class StreamingDiagnosticsSnapshot(
    val playerStateLabel: String = "IDLE",
    val serviceForeground: Boolean = false,
    val wakeModeLabel: String = "LOCAL",
    val recoveryStateLabel: String = "IDLE",
    val playWhenReady: Boolean = false,
    val isPlaying: Boolean = false,
    val suppressionReasonLabel: String = "NONE",
    val positionMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val bufferedAheadMs: Long = 0L,
    val diskCachedAheadMs: Long = 0L,
    val contiguousCachedEndMs: Long = 0L,
    val activeSegmentLabel: String = "Idle",
    val activeSegmentIndex: Int = 0,
    val readySegmentCount: Int = 0,
    val totalSegmentCount: Int = 0,
    val segments: List<SegmentSnapshot> = emptyList(),
    val audioStructure: StreamAudioStructure = StreamAudioStructure(),
    val storageSummary: StreamStorageSummary = StreamStorageSummary(),
    val activeEndpoint: String = "",
    val seekIndexStatus: String = "Not indexed",
    val cacheHitBytes: Long = 0L,
    val cacheMissBytes: Long = 0L,
    val networkRetryCount: Int = 0,
    val preemptionCount: Int = 0,
    val audioUnderrunCount: Int = 0,
    val audioSinkErrorCount: Int = 0,
    val codecErrorCount: Int = 0,
    val fatalErrorCount: Int = 0,
    val lastErrorSummary: String? = null,
    val recentEvents: List<DiagnosticEvent> = emptyList()
)

/**
 * Pure JVM-testable bounded ring buffer + JSONL serializer for persistent streaming diagnostics.
 */
internal class DiagnosticEventStore(
    private val maxInMemoryEvents: Int = 80,
    private val maxPersistedLines: Int = 240,
    private val trimTargetLines: Int = 180
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val lock = Any()
    private val events = ArrayDeque<DiagnosticEvent>(maxInMemoryEvents + 4)
    private var logFile: File? = null
    private var persistedLineCount = 0

    fun attachFile(file: File): List<DiagnosticEvent> {
        synchronized(lock) {
            logFile = file
            file.parentFile?.mkdirs()
            events.clear()
            persistedLineCount = 0
            if (file.exists()) {
                val parsed = mutableListOf<DiagnosticEvent>()
                try {
                    file.forEachLine { raw ->
                        val trimmed = raw.trim()
                        if (trimmed.isNotEmpty()) {
                            runCatching { json.decodeFromString<DiagnosticEvent>(trimmed) }
                                .onSuccess { parsed.add(it) }
                        }
                    }
                } catch (_: Exception) {
                }
                val tail = if (parsed.size > maxInMemoryEvents) {
                    parsed.takeLast(maxInMemoryEvents)
                } else {
                    parsed
                }
                tail.forEach { events.addFirst(it) }
                persistedLineCount = parsed.size
                if (persistedLineCount > maxPersistedLines) {
                    rewriteTrimmedLocked(parsed.takeLast(trimTargetLines))
                }
            }
            return events.toList()
        }
    }

    fun append(event: DiagnosticEvent): List<DiagnosticEvent> {
        synchronized(lock) {
            events.addFirst(event)
            while (events.size > maxInMemoryEvents) {
                events.removeLast()
            }
            val file = logFile
            if (file != null) {
                try {
                    file.appendText(json.encodeToString(event) + "\n")
                    persistedLineCount++
                    if (persistedLineCount > maxPersistedLines) {
                        val allLines = runCatching {
                            file.readLines().mapNotNull { line ->
                                val t = line.trim()
                                if (t.isEmpty()) null else runCatching {
                                    json.decodeFromString<DiagnosticEvent>(t)
                                }.getOrNull()
                            }
                        }.getOrDefault(events.reversed())
                        rewriteTrimmedLocked(allLines.takeLast(trimTargetLines))
                    }
                } catch (_: Exception) {
                }
            }
            return events.toList()
        }
    }

    fun snapshotEvents(): List<DiagnosticEvent> = synchronized(lock) { events.toList() }

    fun clear(): List<DiagnosticEvent> {
        synchronized(lock) {
            events.clear()
            persistedLineCount = 0
            try {
                logFile?.writeText("")
            } catch (_: Exception) {
            }
            return emptyList()
        }
    }

    private fun rewriteTrimmedLocked(kept: List<DiagnosticEvent>) {
        val file = logFile ?: return
        try {
            val content = buildString {
                kept.forEach { ev ->
                    append(json.encodeToString(ev))
                    append('\n')
                }
            }
            file.writeText(content)
            persistedLineCount = kept.size
        } catch (_: Exception) {
        }
    }
}

/**
 * Thread-safe, process-wide telemetry & rolling persistence hub for Stage 1 diagnostics.
 */
object StreamingDiagnostics {
    private const val BYTE_PUBLISH_THROTTLE_MS = 400L

    private val store = DiagnosticEventStore()
    private val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "shrovia-diag-io").apply { isDaemon = true }
    }

    private val cacheHitBytesTotal = AtomicLong(0L)
    private val cacheMissBytesTotal = AtomicLong(0L)

    @Volatile
    private var lastBytePublishMs = 0L

    @Volatile
    private var lastLoggedLoadKey = ""

    @Volatile
    private var lastLoggedLoadAtMs = 0L

    private val snapshotLock = Any()
    private val _snapshot = MutableStateFlow(StreamingDiagnosticsSnapshot())
    val snapshot: StateFlow<StreamingDiagnosticsSnapshot> = _snapshot.asStateFlow()

    fun init(logFile: File) {
        ioExecutor.execute {
            val loaded = store.attachFile(logFile)
            updateSnapshot { copy(recentEvents = loaded) }
        }
    }

    fun updatePlayerState(
        playbackState: Int,
        playWhenReady: Boolean,
        isPlaying: Boolean,
        suppressionReason: Int,
        positionMs: Long,
        bufferedPositionMs: Long,
        endpoint: String? = null
    ) {
        val safePos = positionMs.coerceAtLeast(0L)
        val safeBuf = bufferedPositionMs.coerceAtLeast(safePos)
        val aheadMs = (safeBuf - safePos).coerceAtLeast(0L)
        updateSnapshot {
            copy(
                playerStateLabel = mapPlayerState(playbackState),
                playWhenReady = playWhenReady,
                isPlaying = isPlaying,
                suppressionReasonLabel = mapSuppressionReason(suppressionReason),
                positionMs = safePos,
                bufferedPositionMs = safeBuf,
                bufferedAheadMs = aheadMs,
                activeEndpoint = endpoint?.takeIf { it.isNotBlank() } ?: activeEndpoint,
                cacheHitBytes = cacheHitBytesTotal.get(),
                cacheMissBytes = cacheMissBytesTotal.get()
            )
        }
    }

    fun updateServiceForeground(isForeground: Boolean) {
        updateSnapshot { copy(serviceForeground = isForeground) }
    }

    fun updateWakeMode(label: String) {
        updateSnapshot { copy(wakeModeLabel = label) }
    }

    fun updateRecoveryState(label: String) {
        updateSnapshot { copy(recoveryStateLabel = label) }
    }

    fun updateActiveEndpoint(endpoint: String) {
        updateSnapshot { copy(activeEndpoint = endpoint) }
    }

    fun updateDiskCacheHorizon(
        diskCachedAheadMs: Long,
        contiguousEndMs: Long,
        activeSegmentLabel: String,
        activeSegmentIndex: Int = _snapshot.value.activeSegmentIndex,
        readySegmentCount: Int = _snapshot.value.readySegmentCount,
        totalSegmentCount: Int = _snapshot.value.totalSegmentCount,
        segments: List<SegmentSnapshot> = _snapshot.value.segments,
        audioStructure: StreamAudioStructure = _snapshot.value.audioStructure,
        storageSummary: StreamStorageSummary = _snapshot.value.storageSummary
    ) {
        updateSnapshot {
            copy(
                diskCachedAheadMs = diskCachedAheadMs.coerceAtLeast(0L),
                contiguousCachedEndMs = contiguousEndMs.coerceAtLeast(0L),
                activeSegmentLabel = activeSegmentLabel,
                activeSegmentIndex = activeSegmentIndex,
                readySegmentCount = readySegmentCount,
                totalSegmentCount = totalSegmentCount,
                segments = segments,
                audioStructure = audioStructure,
                storageSummary = storageSummary,
                cacheHitBytes = cacheHitBytesTotal.get(),
                cacheMissBytes = cacheMissBytesTotal.get()
            )
        }
    }

    fun updateStorageSummary(storageSummary: StreamStorageSummary) {
        updateSnapshot { copy(storageSummary = storageSummary) }
    }

    fun updateSeekIndexStatus(status: String) {
        updateSnapshot { copy(seekIndexStatus = status) }
    }

    fun recordCacheHitBytes(bytesRead: Long) {
        if (bytesRead <= 0L) return
        val total = cacheHitBytesTotal.addAndGet(bytesRead)
        maybePublishByteTotals(cacheHits = total, cacheMisses = cacheMissBytesTotal.get())
    }

    fun recordCacheMissBytes(bytesTransferred: Long) {
        if (bytesTransferred <= 0L) return
        val total = cacheMissBytesTotal.addAndGet(bytesTransferred)
        maybePublishByteTotals(cacheHits = cacheHitBytesTotal.get(), cacheMisses = total)
    }

    fun recordLoadStarted(uriSummary: String, dataTypeLabel: String) {
        val now = System.currentTimeMillis()
        val key = "$dataTypeLabel:$uriSummary"
        if (key == lastLoggedLoadKey && now - lastLoggedLoadAtMs < 4_000L) return
        lastLoggedLoadKey = key
        lastLoggedLoadAtMs = now
        recordEvent(DiagnosticCategory.LOAD, "Load started ($dataTypeLabel)", uriSummary)
    }

    fun recordLoadCompleted(uriSummary: String, bytesLoaded: Long, durationMs: Long) {
        if (bytesLoaded < 131_072L) return // Keep the persistent ring focused on substantive chunks.
        recordEvent(
            DiagnosticCategory.LOAD,
            "Loaded ${formatBytesCompact(bytesLoaded)} in ${durationMs}ms",
            uriSummary
        )
    }

    fun recordLoadError(summary: String, detail: String, wasCanceled: Boolean) {
        if (wasCanceled) {
            recordEvent(DiagnosticCategory.LOAD, "Load canceled", detail)
            return
        }
        updateSnapshot {
            copy(
                networkRetryCount = networkRetryCount + 1,
                lastErrorSummary = summary
            )
        }
        recordEvent(DiagnosticCategory.ERROR, summary, detail)
    }

    fun recordAudioUnderrun(bufferSize: Int, bufferSizeMs: Long, elapsedSinceLastFeedMs: Long) {
        val msg = "Audio underrun (${bufferSizeMs}ms buf, gap ${elapsedSinceLastFeedMs}ms)"
        updateSnapshot {
            copy(
                audioUnderrunCount = audioUnderrunCount + 1,
                lastErrorSummary = msg
            )
        }
        recordEvent(DiagnosticCategory.AUDIO, msg, "bufferSize=$bufferSize")
    }

    fun recordAudioSinkError(message: String) {
        val msg = "Audio sink error: $message"
        updateSnapshot {
            copy(
                audioSinkErrorCount = audioSinkErrorCount + 1,
                lastErrorSummary = msg
            )
        }
        recordEvent(DiagnosticCategory.ERROR, msg)
    }

    fun recordAudioCodecError(message: String) {
        val msg = "Audio codec error: $message"
        updateSnapshot {
            copy(
                codecErrorCount = codecErrorCount + 1,
                lastErrorSummary = msg
            )
        }
        recordEvent(DiagnosticCategory.ERROR, msg)
    }

    fun recordFatalPlayerError(message: String) {
        updateSnapshot {
            copy(
                fatalErrorCount = fatalErrorCount + 1,
                lastErrorSummary = message
            )
        }
        recordEvent(DiagnosticCategory.ERROR, "Fatal player error", message)
    }

    fun recordPreemption(reason: String) {
        updateSnapshot { copy(preemptionCount = preemptionCount + 1) }
        recordEvent(DiagnosticCategory.PREFETCH, "Prefetch yielded to playback", reason)
    }

    fun recordEvent(category: DiagnosticCategory, message: String, detail: String = "") {
        val event = DiagnosticEvent(
            timestampMs = System.currentTimeMillis(),
            category = category.name,
            message = message,
            detail = detail
        )
        ioExecutor.execute {
            val updated = store.append(event)
            updateSnapshot { copy(recentEvents = updated) }
        }
    }

    fun clear() {
        cacheHitBytesTotal.set(0L)
        cacheMissBytesTotal.set(0L)
        ioExecutor.execute {
            val cleared = store.clear()
            updateSnapshot {
                copy(
                    cacheHitBytes = 0L,
                    cacheMissBytes = 0L,
                    networkRetryCount = 0,
                    preemptionCount = 0,
                    audioUnderrunCount = 0,
                    audioSinkErrorCount = 0,
                    codecErrorCount = 0,
                    fatalErrorCount = 0,
                    lastErrorSummary = null,
                    recentEvents = cleared
                )
            }
        }
    }

    private fun maybePublishByteTotals(cacheHits: Long, cacheMisses: Long) {
        val now = System.currentTimeMillis()
        if (now - lastBytePublishMs < BYTE_PUBLISH_THROTTLE_MS) return
        lastBytePublishMs = now
        updateSnapshot {
            copy(
                cacheHitBytes = cacheHits,
                cacheMissBytes = cacheMisses
            )
        }
    }

    private inline fun updateSnapshot(transform: StreamingDiagnosticsSnapshot.() -> StreamingDiagnosticsSnapshot) {
        synchronized(snapshotLock) {
            _snapshot.value = _snapshot.value.transform()
        }
    }

    internal fun mapPlayerState(state: Int): String = when (state) {
        Player.STATE_IDLE -> "IDLE"
        Player.STATE_BUFFERING -> "BUFFERING"
        Player.STATE_READY -> "READY"
        Player.STATE_ENDED -> "ENDED"
        else -> "UNKNOWN($state)"
    }

    internal fun mapSuppressionReason(reason: Int): String = when (reason) {
        Player.PLAYBACK_SUPPRESSION_REASON_NONE -> "NONE"
        Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS -> "AUDIO_FOCUS_LOSS"
        Player.PLAYBACK_SUPPRESSION_REASON_UNSUITABLE_AUDIO_OUTPUT -> "UNSUITABLE_OUTPUT"
        else -> "SUPPRESSED($reason)"
    }

    internal fun formatBytesCompact(bytes: Long): String = when {
        bytes >= 1024L * 1024L -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
        bytes >= 1024L -> String.format("%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}
