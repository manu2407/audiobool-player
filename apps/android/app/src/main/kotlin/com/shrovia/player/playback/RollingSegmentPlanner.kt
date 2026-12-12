package com.shrovia.player.playback

enum class SegmentCacheState {
    NOT_CACHED,
    QUEUED,
    DOWNLOADING,
    VERIFYING,
    READY,
    FAILED_RETRYING
}

data class RollingSegment(
    val index: Int,
    val startMs: Long,
    val endMs: Long,
    val byteStart: Long,
    val byteLength: Long,
    val state: SegmentCacheState = SegmentCacheState.NOT_CACHED,
    val retryCount: Int = 0,
    val nextRetryAtMs: Long = 0L,
    val lastError: String? = null,
    val multiRanges: List<ByteRangeSpec> = emptyList()
) {
    val effectiveRanges: List<ByteRangeSpec>
        get() = multiRanges.ifEmpty { listOf(ByteRangeSpec(byteStart, byteLength)) }
}

data class HorizonEvaluation(
    val currentSegmentIndex: Int,
    val contiguousEndMs: Long,
    val contiguousAheadMs: Long,
    val isUrgent: Boolean,
    val nextSegmentToFetch: RollingSegment?,
    val readySegmentCount: Int,
    val totalSegmentCount: Int
)

/**
 * Pure JVM-testable rolling cache horizon planner & 6-state segment verifier.
 * Measures strictly contiguous playable audio from the playhead (stops at the first gap).
 */
object RollingSegmentPlanner {
    const val SEGMENT_DURATION_MS = 30L * 60L * 1000L      // 30 minutes per logical segment
    const val MIN_FUTURE_CACHE_MS = 20L * 60L * 1000L      // 20 minutes urgency floor
    const val TARGET_FUTURE_CACHE_MS = 40L * 60L * 1000L   // 40 minutes target horizon
    const val HIGH_WATER_CACHE_MS = 60L * 60L * 1000L      // 60 minutes cap
    const val MAX_SEGMENT_RETRIES = 18

    fun buildSegments(
        seekIndex: M4bTrackSeekIndex,
        segmentDurationMs: Long = SEGMENT_DURATION_MS,
        isRangeCached: (byteStart: Long, byteLength: Long) -> Boolean
    ): List<RollingSegment> {
        if (seekIndex.kind == SeekIndexKind.SERVER_MANIFEST && seekIndex.serverSegments.isNotEmpty()) {
            return seekIndex.serverSegments.mapIndexed { idx, seg ->
                val ready = seg.ranges.all { r -> isRangeCached(r.startByte, r.lengthBytes) }
                val first = seg.ranges.first()
                RollingSegment(
                    index = idx,
                    startMs = seg.startMs,
                    endMs = seg.endMs,
                    byteStart = first.startByte,
                    byteLength = seg.ranges.sumOf { it.lengthBytes },
                    state = if (ready) SegmentCacheState.READY else SegmentCacheState.NOT_CACHED,
                    multiRanges = seg.ranges
                )
            }
        }

        val dur = seekIndex.durationMs
        if (dur <= 0L) return emptyList()
        val segStep = segmentDurationMs.coerceAtLeast(15_000L)
        val segments = mutableListOf<RollingSegment>()
        var idx = 0
        var startMs = 0L
        while (startMs < dur) {
            val endMs = minOf(startMs + segStep, dur)
            val range = seekIndex.byteRangeForWindow(startMs, endMs) ?: break
            val ready = isRangeCached(range.startByte, range.lengthBytes)
            segments.add(
                RollingSegment(
                    index = idx,
                    startMs = startMs,
                    endMs = endMs,
                    byteStart = range.startByte,
                    byteLength = range.lengthBytes,
                    state = if (ready) SegmentCacheState.READY else SegmentCacheState.NOT_CACHED
                )
            )
            idx++
            startMs = endMs
        }
        return segments
    }

    fun refreshVerificationFromDisk(
        segments: List<RollingSegment>,
        resetStaleActiveStates: Boolean = false,
        isRangeCached: (byteStart: Long, byteLength: Long) -> Boolean
    ): List<RollingSegment> = segments.map { seg ->
        val onDisk = seg.effectiveRanges.all { r -> isRangeCached(r.startByte, r.lengthBytes) }
        when {
            onDisk -> seg.copy(
                state = SegmentCacheState.READY,
                retryCount = 0,
                nextRetryAtMs = 0L,
                lastError = null
            )
            seg.state == SegmentCacheState.READY -> seg.copy(state = SegmentCacheState.NOT_CACHED)
            resetStaleActiveStates &&
                (seg.state == SegmentCacheState.DOWNLOADING || seg.state == SegmentCacheState.VERIFYING) ->
                seg.copy(state = SegmentCacheState.QUEUED)
            else -> seg
        }
    }

    fun evaluateHorizon(
        segments: List<RollingSegment>,
        currentPosMs: Long,
        nowMs: Long = System.currentTimeMillis(),
        minFutureMs: Long = MIN_FUTURE_CACHE_MS,
        targetFutureMs: Long = TARGET_FUTURE_CACHE_MS
    ): HorizonEvaluation {
        if (segments.isEmpty()) {
            return HorizonEvaluation(
                currentSegmentIndex = 0,
                contiguousEndMs = currentPosMs.coerceAtLeast(0L),
                contiguousAheadMs = 0L,
                isUrgent = true,
                nextSegmentToFetch = null,
                readySegmentCount = 0,
                totalSegmentCount = 0
            )
        }
        val safePos = currentPosMs.coerceIn(0L, segments.last().endMs)
        val curIdx = segments.indexOfFirst { safePos < it.endMs }
            .takeIf { it >= 0 }
            ?: segments.lastIndex

        var contiguousEndMs = safePos
        var firstGapIdx: Int? = null

        for (i in curIdx..segments.lastIndex) {
            val seg = segments[i]
            if (seg.state == SegmentCacheState.READY) {
                contiguousEndMs = maxOf(contiguousEndMs, seg.endMs)
            } else {
                firstGapIdx = i
                break
            }
        }

        val contiguousAheadMs = (contiguousEndMs - safePos).coerceAtLeast(0L)
        val readyCount = segments.count { it.state == SegmentCacheState.READY }

        val currentSeg = segments[curIdx]
        val currentSegDurationMs = (currentSeg.endMs - currentSeg.startMs).coerceAtLeast(1L)
        val isLargeServerSegment = currentSegDurationMs >= 10L * 60_000L

        val candidate = if (isLargeServerSegment) {
            // Simple 30-min segment rule:
            // 1. Install full current segment N immediately if not yet cached.
            // 2. Once playback reaches 50% of segment N (e.g., 15 min of a 30-min segment), launch segment N+1.
            when {
                currentSeg.state != SegmentCacheState.READY && isEligibleToFetch(currentSeg, nowMs) -> currentSeg
                safePos >= currentSeg.startMs + (currentSegDurationMs / 2L) && curIdx + 1 <= segments.lastIndex -> {
                    val nextSeg = segments[curIdx + 1]
                    if (nextSeg.state != SegmentCacheState.READY && isEligibleToFetch(nextSeg, nowMs)) nextSeg else null
                }
                else -> null
            }
        } else {
            val targetEndMs = minOf(segments.last().endMs, safePos + targetFutureMs)
            if (firstGapIdx != null) {
                val firstGap = segments[firstGapIdx]
                if (firstGap.startMs < targetEndMs && isEligibleToFetch(firstGap, nowMs)) firstGap else null
            } else {
                null
            }
        }

        return HorizonEvaluation(
            currentSegmentIndex = curIdx,
            contiguousEndMs = contiguousEndMs,
            contiguousAheadMs = contiguousAheadMs,
            isUrgent = contiguousAheadMs < minFutureMs,
            nextSegmentToFetch = candidate,
            readySegmentCount = readyCount,
            totalSegmentCount = segments.size
        )
    }

    private fun isEligibleToFetch(seg: RollingSegment, nowMs: Long): Boolean = when (seg.state) {
        SegmentCacheState.NOT_CACHED,
        SegmentCacheState.QUEUED -> true
        SegmentCacheState.FAILED_RETRYING -> seg.retryCount < MAX_SEGMENT_RETRIES && nowMs >= seg.nextRetryAtMs
        SegmentCacheState.DOWNLOADING,
        SegmentCacheState.VERIFYING,
        SegmentCacheState.READY -> false
    }

    fun retryBackoffMs(retryCount: Int): Long = when (retryCount) {
        1 -> 2_000L
        2 -> 5_000L
        3 -> 12_000L
        4 -> 25_000L
        5 -> 45_000L
        else -> 60_000L
    }
}
