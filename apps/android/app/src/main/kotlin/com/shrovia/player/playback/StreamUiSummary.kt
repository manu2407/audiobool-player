package com.shrovia.player.playback

import java.util.Locale

enum class StreamHealthLevel {
    GOOD,
    ACTIVE,
    WARNING,
    IDLE
}

data class PlayerStreamBarModel(
    val isSegmentedMode: Boolean,
    val healthLevel: StreamHealthLevel,
    val headline: String,
    val networkTag: String,
    val playheadInSegmentFraction: Float,
    val cachedInSegmentFraction: Float,
    val showHalfwayMarker: Boolean,
    val currentTitle: String,
    val currentDetail: String,
    val bufferTitle: String,
    val bufferDetail: String,
    val nextTitle: String,
    val nextDetail: String
)

data class CacheStorageUiModel(
    val activeBookBytes: Long,
    val otherBooksBytes: Long,
    val totalUsedBytes: Long,
    val maxCapBytes: Long,
    val activeFraction: Float,
    val totalUsedFraction: Float,
    val usedPercent: Int,
    val readableLocation: String,
    val audioSpecSummary: String,
    val segmentRuleSummary: String,
    val isTightCapWarning: Boolean
)

object StreamUiSummary {
    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
            safe >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", safe / (1024.0 * 1024.0))
            safe >= 1024L -> String.format(Locale.US, "%.0f KB", safe / 1024.0)
            else -> "$safe B"
        }
    }

    fun formatDurationCompact(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return when {
            hours > 0L -> if (mins > 0L) "${hours}h ${mins}m" else "${hours}h"
            mins > 0L -> if (secs > 0L && mins < 5L) "${mins}m ${secs}s" else "${mins}m"
            else -> "${secs}s"
        }
    }

    fun formatWindowClock(startMs: Long, endMs: Long): String {
        fun fmt(ms: Long): String {
            val totalMin = (ms / 60_000L).coerceAtLeast(0L)
            val h = totalMin / 60L
            val m = totalMin % 60L
            return String.format(Locale.US, "%d:%02d", h, m)
        }
        return "${fmt(startMs)}–${fmt(endMs)}"
    }

    fun buildPlayerBar(
        speed: SpeedometerSnapshot,
        diag: StreamingDiagnosticsSnapshot
    ): PlayerStreamBarModel {
        val speedPart = when {
            speed.throughputBps >= 1_048_576L -> String.format(Locale.US, "%.1f MB/s", speed.throughputBps / 1_048_576.0)
            speed.throughputBps >= 1_024L -> "${speed.throughputBps / 1_024L} KB/s"
            else -> null
        }
        val rttPart = if (speed.latencyMs > 0L) "${speed.latencyMs} ms" else null
        val networkTag = listOfNotNull(rttPart, speedPart).joinToString(" · ")
            .ifBlank { if (diag.playerStateLabel == "READY") "Connected" else "Waiting" }

        val isSegmented = speed.tier != SpeedometerTier.LIVE_STREAM
        val ramSec = (diag.bufferedAheadMs / 1000L).coerceAtLeast(0L)

        if (!isSegmented) {
            val targetMs = speed.plan.maxBufferMs.coerceAtLeast(1).toLong()
            val fill = (diag.bufferedAheadMs.toFloat() / targetMs.toFloat()).coerceIn(0f, 1f)
            val health = when {
                !diag.lastErrorSummary.isNullOrBlank() && diag.playerStateLabel == "BUFFERING" -> StreamHealthLevel.WARNING
                diag.bufferedAheadMs >= 15_000L -> StreamHealthLevel.GOOD
                diag.playerStateLabel == "BUFFERING" -> StreamHealthLevel.ACTIVE
                else -> StreamHealthLevel.IDLE
            }
            val targetMins = (targetMs / 60_000L).coerceAtLeast(1L)
            return PlayerStreamBarModel(
                isSegmentedMode = false,
                healthLevel = health,
                headline = if (ramSec > 0L) "Live Stream · ${ramSec}s buffered" else "Live Stream",
                networkTag = networkTag,
                playheadInSegmentFraction = fill,
                cachedInSegmentFraction = fill,
                showHalfwayMarker = false,
                currentTitle = "Stream Mode",
                currentDetail = "Live HTTP (${speed.bitrateKbps} kbps)",
                bufferTitle = "RAM Buffer",
                bufferDetail = "${ramSec}s / ${targetMins}m target",
                nextTitle = "Ping / Speed",
                nextDetail = networkTag
            )
        }

        val segments = diag.segments
        val totalSegs = segments.size.coerceAtLeast(diag.totalSegmentCount)
        val curSeg = segments.firstOrNull { it.isCurrent } ?: segments.getOrNull(diag.activeSegmentIndex)
        val nextSeg = curSeg?.let { cur -> segments.getOrNull(cur.index + 1) }
        val activeDownloading = segments.firstOrNull { it.state == SegmentDisplayState.DOWNLOADING }

        val playFrac = if (curSeg != null && curSeg.endMs > curSeg.startMs) {
            val posInSeg = (diag.positionMs - curSeg.startMs).coerceIn(0L, curSeg.endMs - curSeg.startMs)
            posInSeg.toFloat() / (curSeg.endMs - curSeg.startMs).toFloat()
        } else 0f

        val cachedFrac = when {
            curSeg == null -> 0f
            curSeg.state == SegmentDisplayState.READY -> 1f
            else -> curSeg.progressFraction
        }

        val aheadStr = formatDurationCompact(diag.diskCachedAheadMs)
        val headline = when {
            totalSegs == 0 -> "30m Segments · Preparing buffer"
            activeDownloading != null -> {
                val pct = (activeDownloading.progressFraction * 100f).toInt().coerceIn(0, 99)
                val segNum = activeDownloading.index + 1
                if (pct > 0) "Seg $segNum/$totalSegs downloading · $pct%" else "Loading Seg $segNum/$totalSegs"
            }
            curSeg?.state == SegmentDisplayState.READY -> {
                val segNum = curSeg.index + 1
                if (diag.diskCachedAheadMs >= 60_000L) "Seg $segNum/$totalSegs saved · +$aheadStr ahead"
                else "Seg $segNum/$totalSegs ready"
            }
            curSeg?.state == SegmentDisplayState.FAILED -> "Seg ${curSeg.index + 1}/$totalSegs · Retrying"
            else -> "Seg ${(curSeg?.index ?: 0) + 1}/$totalSegs · Buffering"
        }

        val health = when {
            curSeg?.state == SegmentDisplayState.FAILED -> StreamHealthLevel.WARNING
            activeDownloading != null -> StreamHealthLevel.ACTIVE
            curSeg?.state == SegmentDisplayState.READY -> StreamHealthLevel.GOOD
            else -> StreamHealthLevel.IDLE
        }

        val currentTitle = curSeg?.let { "Segment #${it.index + 1}" } ?: "Current Segment"
        val currentDetail = if (curSeg != null) {
            "${formatWindowClock(curSeg.startMs, curSeg.endMs)} · ${formatBytes(curSeg.cachedBytes)}/${formatBytes(curSeg.totalBytes)}"
        } else {
            "Waiting for index"
        }

        val bufferTitle = "Audio Buffer"
        val bufferDetail = "RAM ${ramSec}s · Disk +$aheadStr (${diag.readySegmentCount}/$totalSegs saved)"

        val nextTitle = nextSeg?.let { "Next (Seg #${it.index + 1})" } ?: "Track End"
        val nextDetail = when {
            nextSeg == null -> "Final segment of track"
            nextSeg.state == SegmentDisplayState.READY -> "Ready (${formatBytes(nextSeg.totalBytes)})"
            nextSeg.state == SegmentDisplayState.DOWNLOADING -> {
                val pct = (nextSeg.progressFraction * 100f).toInt()
                "Downloading $pct% (${formatBytes(nextSeg.cachedBytes)}/${formatBytes(nextSeg.totalBytes)})"
            }
            nextSeg.state == SegmentDisplayState.NEXT_QUEUED -> "Queued (${formatBytes(nextSeg.totalBytes)})"
            else -> "Starts at 50% (${formatBytes(nextSeg.totalBytes)})"
        }

        val segDurMs = (curSeg?.let { it.endMs - it.startMs } ?: diag.audioStructure.segmentDurationMs)
        return PlayerStreamBarModel(
            isSegmentedMode = true,
            healthLevel = health,
            headline = headline,
            networkTag = networkTag,
            playheadInSegmentFraction = playFrac,
            cachedInSegmentFraction = cachedFrac,
            showHalfwayMarker = segDurMs >= 10L * 60_000L,
            currentTitle = currentTitle,
            currentDetail = currentDetail,
            bufferTitle = bufferTitle,
            bufferDetail = bufferDetail,
            nextTitle = nextTitle,
            nextDetail = nextDetail
        )
    }

    fun buildStorageSummary(
        diag: StreamingDiagnosticsSnapshot,
        fallbackCapMb: Int,
        fallbackUsedMb: Long,
        deliveryMode: com.shrovia.player.kestrel.StreamDeliveryMode
    ): CacheStorageUiModel {
        val storage = diag.storageSummary
        val capBytes = storage.maxStreamCacheBytes.takeIf { it > 0L }
            ?: (fallbackCapMb.coerceAtLeast(64) * 1024L * 1024L)
        val totalUsed = storage.totalStreamCacheBytes.takeIf { it > 0L || storage.cacheDirectoryPath.isNotBlank() }
            ?: (fallbackUsedMb.coerceAtLeast(0L) * 1024L * 1024L)
        val activeBytes = storage.activeTrackCachedBytes.coerceIn(0L, totalUsed.coerceAtLeast(0L))
        val otherBytes = (totalUsed - activeBytes).coerceAtLeast(0L)

        val activeFrac = (activeBytes.toFloat() / capBytes.toFloat()).coerceIn(0f, 1f)
        val totalFrac = (totalUsed.toFloat() / capBytes.toFloat()).coerceIn(0f, 1f)
        val pct = ((totalUsed.toDouble() / capBytes.toDouble()) * 100.0).toInt().coerceIn(0, 100)

        val readableLoc = if (storage.cacheDirectoryPath.isBlank()) {
            "App Cache / kestrel_stream_cache"
        } else {
            val folder = storage.cacheDirectoryPath.substringAfterLast('/').ifBlank { "kestrel_stream_cache" }
            "App Cache / $folder"
        }

        val audio = diag.audioStructure
        val audioSpec = if (audio.containerFormat.isNotBlank()) {
            buildList {
                add(audio.containerFormat)
                if (audio.codecLabel.isNotBlank()) add(audio.codecLabel)
                if (audio.bitrateKbps > 0L) add("${audio.bitrateKbps} kbps")
                if (audio.sampleRateHz > 0L) add(String.format(Locale.US, "%.1f kHz", audio.sampleRateHz / 1000.0))
            }.joinToString(" · ")
        } else {
            "No active stream"
        }

        val totalSegs = diag.totalSegmentCount.coerceAtLeast(diag.segments.size)
        val segMins = (audio.segmentDurationMs / 60_000L).coerceAtLeast(1L)
        val segRule = when {
            deliveryMode == com.shrovia.player.kestrel.StreamDeliveryMode.LIVE_STREAM -> "Live HTTP range streaming"
            totalSegs > 0 -> "$totalSegs × ${segMins}m segments (${audio.sourceKindLabel.ifBlank { "Indexed" }})"
            else -> "Full 30m chunks · Next starts at 50%"
        }

        val tightWarning = deliveryMode == com.shrovia.player.kestrel.StreamDeliveryMode.SEGMENTED_30M &&
            (capBytes / (1024L * 1024L)) <= 64L

        return CacheStorageUiModel(
            activeBookBytes = activeBytes,
            otherBooksBytes = otherBytes,
            totalUsedBytes = totalUsed,
            maxCapBytes = capBytes,
            activeFraction = activeFrac,
            totalUsedFraction = totalFrac,
            usedPercent = pct,
            readableLocation = readableLoc,
            audioSpecSummary = audioSpec,
            segmentRuleSummary = segRule,
            isTightCapWarning = tightWarning
        )
    }
}
