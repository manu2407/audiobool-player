package com.shrovia.player.playback

import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.PriorityTaskManager
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.mp4.Mp4Extractor
import androidx.media3.extractor.text.SubtitleParser
import com.shrovia.player.kestrel.KestrelPlugin
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.EOFException
import java.io.File
import java.security.MessageDigest
import kotlin.math.roundToLong

@Serializable
enum class SeekIndexKind {
    SERVER_MANIFEST,
    EXACT_SEEK_MAP,
    BITRATE_ESTIMATE
}

@Serializable
data class SeekAnchor(
    val timeUs: Long,
    val byteOffset: Long
)

@Serializable
data class ByteRangeSpec(
    val startByte: Long,
    val lengthBytes: Long
) {
    val endExclusive: Long get() = startByte + lengthBytes
}

@Serializable
data class IndexedSegmentRanges(
    val index: Int,
    val startMs: Long,
    val endMs: Long,
    val ranges: List<ByteRangeSpec>
)

@Serializable
data class M4bTrackSeekIndex(
    val bookId: String,
    val trackIndex: Int,
    val contentEtag: String,
    val fileSizeBytes: Long,
    val durationMs: Long,
    val kind: SeekIndexKind,
    val anchors: List<SeekAnchor>,
    val mediaStartOffset: Long = 0L,
    val serverSegments: List<IndexedSegmentRanges> = emptyList(),
    val codec: String = "",
    val sampleRateHz: Long = 0L,
    val channels: Int = 0,
    // Legacy cached JSON files omit this field and deserialize as 1, forcing refresh to v2 (30m segments).
    val schemaVersion: Int = 1
) {
    fun matchesVersion(etag: String?, fileSize: Long): Boolean {
        if (schemaVersion < CURRENT_SCHEMA_VERSION) return false
        val clean = normalizeEtag(etag)
        if (clean != contentEtag) return false
        if (fileSize > 0L && fileSizeBytes > 0L && fileSize != fileSizeBytes) return false
        return anchors.isNotEmpty() || serverSegments.isNotEmpty()
    }

    /**
     * Maps logical time window `[startMs, endMs)` into a concrete byte range inside the track.
     */
    fun byteRangeForWindow(startMs: Long, endMs: Long): ByteRangeSpec? {
        if (anchors.isEmpty()) return null
        val safeStartMs = startMs.coerceAtLeast(0L)
        val safeEndMs = endMs.coerceAtLeast(safeStartMs + 1_000L)
        val totalDurMs = durationMs.coerceAtLeast(1L)

        val rawStartByte = if (safeStartMs == 0L) {
            0L
        } else {
            byteOffsetAtTimeUs(safeStartMs * 1_000L)
        }
        val startByte = if (fileSizeBytes > 0L) {
            rawStartByte.coerceIn(0L, (fileSizeBytes - 1L).coerceAtLeast(0L))
        } else {
            rawStartByte.coerceAtLeast(0L)
        }

        val rawEndExclusive = if (fileSizeBytes > 0L && safeEndMs >= totalDurMs) {
            fileSizeBytes
        } else {
            val mappedEnd = byteOffsetAtTimeUs(safeEndMs * 1_000L) + BOUNDARY_PADDING_BYTES
            if (fileSizeBytes > 0L) mappedEnd.coerceAtMost(fileSizeBytes) else mappedEnd
        }

        val length = (rawEndExclusive - startByte).coerceAtLeast(1L)
        return ByteRangeSpec(startByte = startByte, lengthBytes = length)
    }

    internal fun byteOffsetAtTimeUs(targetTimeUs: Long): Long {
        if (anchors.isEmpty()) return 0L
        if (targetTimeUs <= anchors.first().timeUs) return anchors.first().byteOffset
        if (targetTimeUs >= anchors.last().timeUs) return anchors.last().byteOffset

        // Binary search for largest index with timeUs <= targetTimeUs
        var lo = 0
        var hi = anchors.lastIndex
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val midTime = anchors[mid].timeUs
            when {
                midTime < targetTimeUs -> lo = mid + 1
                midTime > targetTimeUs -> hi = mid - 1
                else -> return anchors[mid].byteOffset
            }
        }
        val leftIdx = hi.coerceIn(0, anchors.lastIndex)
        val rightIdx = (leftIdx + 1).coerceIn(0, anchors.lastIndex)
        val left = anchors[leftIdx]
        val right = anchors[rightIdx]
        if (left == right || right.timeUs <= left.timeUs) return left.byteOffset

        val fraction = (targetTimeUs - left.timeUs).toDouble() / (right.timeUs - left.timeUs).toDouble()
        val interpolated = left.byteOffset + ((right.byteOffset - left.byteOffset).toDouble() * fraction).roundToLong()
        return interpolated.coerceIn(
            minOf(left.byteOffset, right.byteOffset),
            maxOf(left.byteOffset, right.byteOffset)
        )
    }

    companion object {
        const val CURRENT_SCHEMA_VERSION = 2
        private const val BOUNDARY_PADDING_BYTES = 64L * 1024L

        fun normalizeEtag(raw: String?): String =
            raw?.trim()?.trim('"')?.takeIf { it.isNotBlank() } ?: "v0"

        fun fromServerManifest(
            manifest: KestrelPlugin.ServerStreamIndexManifest,
            expectedBookId: String,
            expectedTrackIndex: Int,
            expectedEtag: String?,
            expectedFileSize: Long
        ): M4bTrackSeekIndex? {
            if (manifest.durationUs <= 0L || manifest.fileSize <= 0L || manifest.segments.isEmpty()) {
                return null
            }
            val manifestTag = normalizeEtag(manifest.etag)
            val cleanExpectedTag = expectedEtag?.let { normalizeEtag(it) }
            if (cleanExpectedTag != null && cleanExpectedTag != "v0" && manifestTag != cleanExpectedTag) {
                return null
            }
            if (expectedFileSize > 0L && manifest.fileSize != expectedFileSize) {
                return null
            }

            val segments = manifest.segments.mapNotNull { seg ->
                val validRanges = seg.ranges.mapNotNull { r ->
                    if (r.length <= 0L || r.start < 0L || r.start + r.length > manifest.fileSize) {
                        null
                    } else {
                        ByteRangeSpec(startByte = r.start, lengthBytes = r.length)
                    }
                }
                val startMs = (seg.startUs / 1_000L).coerceAtLeast(0L)
                val endMs = (seg.endUs / 1_000L).coerceAtLeast(startMs + 1L)
                if (validRanges.isEmpty()) null else IndexedSegmentRanges(
                    index = seg.index,
                    startMs = startMs,
                    endMs = endMs,
                    ranges = validRanges
                )
            }
            if (segments.isEmpty()) return null

            val anchors = buildList {
                segments.forEach { seg ->
                    add(SeekAnchor(timeUs = seg.startMs * 1_000L, byteOffset = seg.ranges.first().startByte))
                }
                add(SeekAnchor(timeUs = manifest.durationUs, byteOffset = manifest.fileSize))
            }

            return M4bTrackSeekIndex(
                bookId = expectedBookId.removePrefix("kestrel-"),
                trackIndex = expectedTrackIndex,
                contentEtag = manifestTag,
                fileSizeBytes = manifest.fileSize,
                durationMs = (manifest.durationUs / 1_000L).coerceAtLeast(1L),
                kind = SeekIndexKind.SERVER_MANIFEST,
                anchors = anchors,
                mediaStartOffset = segments.first().ranges.first().startByte,
                serverSegments = segments,
                codec = manifest.codec,
                sampleRateHz = manifest.sampleRate,
                channels = manifest.channels,
                schemaVersion = CURRENT_SCHEMA_VERSION
            )
        }

        fun createBitrateFallback(
            bookId: String,
            trackIndex: Int,
            contentEtag: String?,
            fileSizeBytes: Long,
            durationMs: Long,
            bitrateKbps: Long
        ): M4bTrackSeekIndex? {
            if (durationMs <= 0L) return null
            val effectiveSize = if (fileSizeBytes > 0L) {
                fileSizeBytes
            } else {
                val bytesPerSec = (bitrateKbps.coerceAtLeast(32L) * 1000.0) / 8.0
                ((durationMs / 1000.0) * bytesPerSec).roundToLong().coerceAtLeast(1024L)
            }
            val durationUs = durationMs * 1_000L
            return M4bTrackSeekIndex(
                bookId = bookId.removePrefix("kestrel-"),
                trackIndex = trackIndex,
                contentEtag = normalizeEtag(contentEtag),
                fileSizeBytes = effectiveSize,
                durationMs = durationMs,
                kind = SeekIndexKind.BITRATE_ESTIMATE,
                anchors = listOf(
                    SeekAnchor(timeUs = 0L, byteOffset = 0L),
                    SeekAnchor(timeUs = durationUs, byteOffset = effectiveSize)
                ),
                mediaStartOffset = 0L,
                schemaVersion = CURRENT_SCHEMA_VERSION
            )
        }
    }
}

/**
 * Extracts, validates, and caches MP4/M4B `SeekMap` timestamp-to-byte mappings using Media3's
 * [Mp4Extractor] directly over the shared caching [DataSource], keying every index strictly by
 * `(bookId, trackIndex, contentEtag, fileSizeBytes)`.
 */
@OptIn(UnstableApi::class)
class M4bSeekIndexStore(
    private val indexDir: File
) {
    val directoryPath: String
        get() = indexDir.absolutePath

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    init {
        indexDir.mkdirs()
    }

    fun loadCached(
        bookId: String,
        trackIndex: Int,
        contentEtag: String?,
        fileSizeBytes: Long
    ): M4bTrackSeekIndex? {
        val file = indexFileFor(bookId, trackIndex, contentEtag)
        if (!file.exists()) return null
        return runCatching {
            val decoded = json.decodeFromString<M4bTrackSeekIndex>(file.readText())
            if (decoded.matchesVersion(contentEtag, fileSizeBytes)) decoded else null
        }.getOrNull()
    }

    fun save(index: M4bTrackSeekIndex) {
        if (index.kind == SeekIndexKind.BITRATE_ESTIMATE) return
        cleanupStaleTrackVersions(index.bookId, index.trackIndex)
        val file = indexFileFor(index.bookId, index.trackIndex, index.contentEtag)
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(json.encodeToString(index))
        }
    }

    fun clearAll(exceptBookId: String? = null, exceptTrackIndex: Int? = null) {
        val keepPrefix = if (!exceptBookId.isNullOrBlank() && exceptTrackIndex != null) {
            "${sanitizeKey(exceptBookId.removePrefix("kestrel-"))}_t${exceptTrackIndex}_"
        } else null
        indexDir.listFiles { f -> f.isFile && f.name.endsWith(".json") }?.forEach { f ->
            if (keepPrefix == null || !f.name.startsWith(keepPrefix)) {
                runCatching { f.delete() }
            }
        }
    }

    private fun cleanupStaleTrackVersions(bookId: String, trackIndex: Int) {
        val prefix = "${sanitizeKey(bookId.removePrefix("kestrel-"))}_t${trackIndex}_"
        indexDir.listFiles { f -> f.isFile && f.name.startsWith(prefix) }?.forEach { stale ->
            runCatching { stale.delete() }
        }
    }

    private fun indexFileFor(bookId: String, trackIndex: Int, contentEtag: String?): File {
        val cleanBook = sanitizeKey(bookId.removePrefix("kestrel-"))
        val cleanTag = M4bTrackSeekIndex.normalizeEtag(contentEtag)
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(cleanTag.toByteArray())
            .take(8)
            .joinToString("") { "%02x".format(it) }
        return File(indexDir, "${cleanBook}_t${trackIndex}_${digest}.json")
    }

    private fun sanitizeKey(raw: String): String =
        raw.replace(Regex("[^A-Za-z0-9._-]"), "_").take(48)

    companion object {
        private const val TAG = "M4bSeekIndex"
        private const val ANCHOR_STEP_US = 30_000_000L // 30s sample points (every 2m boundary hits exact anchor)
        private const val MAX_EXTRACTOR_SEEKS = 24
        private const val MAX_TOTAL_READ_BYTES = 28L * 1024L * 1024L

        internal data class OpenedReader(
            val reader: DataReader,
            val remainingLength: Long,
            val onClose: () -> Unit
        )

        fun buildFromDataSource(
            dataSourceFactory: DataSource.Factory,
            uri: Uri,
            cacheKey: String,
            bookId: String,
            trackIndex: Int,
            contentEtag: String?,
            fileSizeBytes: Long,
            durationHintMs: Long,
            priorityTaskManager: PriorityTaskManager? = null,
            taskPriority: Int = -3000
        ): M4bTrackSeekIndex? = buildFromOpenedReader(
            bookId = bookId,
            trackIndex = trackIndex,
            contentEtag = contentEtag,
            fileSizeBytes = fileSizeBytes,
            durationHintMs = durationHintMs,
            priorityTaskManager = priorityTaskManager,
            taskPriority = taskPriority,
            openAt = { pos ->
                val ds = dataSourceFactory.createDataSource()
                val spec = DataSpec.Builder()
                    .setUri(uri)
                    .setKey(cacheKey)
                    .setPosition(pos)
                    .setLength(C.LENGTH_UNSET.toLong())
                    .build()
                val len = ds.open(spec)
                OpenedReader(
                    reader = ds,
                    remainingLength = len,
                    onClose = { runCatching { ds.close() } }
                )
            }
        )

        internal fun buildFromOpenedReader(
            bookId: String,
            trackIndex: Int,
            contentEtag: String?,
            fileSizeBytes: Long,
            durationHintMs: Long,
            priorityTaskManager: PriorityTaskManager? = null,
            taskPriority: Int = -3000,
            openAt: (position: Long) -> OpenedReader
        ): M4bTrackSeekIndex? {
            val cleanBook = bookId.removePrefix("kestrel-")
            val cleanEtag = M4bTrackSeekIndex.normalizeEtag(contentEtag)

            var audioTrackId = C.INDEX_UNSET
            var tracksEnded = false
            var capturedSeekMap: SeekMap? = null

            val extractorOutput = object : ExtractorOutput {
                override fun track(id: Int, type: Int): TrackOutput {
                    if (type == C.TRACK_TYPE_AUDIO && audioTrackId == C.INDEX_UNSET) {
                        audioTrackId = id
                    }
                    return NoOpTrackOutput
                }

                override fun endTracks() {
                    tracksEnded = true
                }

                override fun seekMap(seekMap: SeekMap) {
                    capturedSeekMap = seekMap
                }
            }

            val extractor = Mp4Extractor(SubtitleParser.Factory.UNSUPPORTED, 0)
            extractor.init(extractorOutput)

            val positionHolder = PositionHolder()
            var nextPos = 0L
            var knownTotalLen = if (fileSizeBytes > 0L) fileSizeBytes else C.LENGTH_UNSET.toLong()
            var seekCount = 0
            var totalBytesOpened = 0L

            try {
                priorityTaskManager?.add(taskPriority)
                while (seekCount <= MAX_EXTRACTOR_SEEKS && totalBytesOpened <= MAX_TOTAL_READ_BYTES) {
                    if (priorityTaskManager?.proceedNonBlocking(taskPriority) == false) {
                        throw PriorityTaskManager.PriorityTooLowException(taskPriority, 0)
                    }
                    var opened: OpenedReader? = null
                    try {
                        opened = openAt(nextPos)
                        if (knownTotalLen == C.LENGTH_UNSET.toLong() && opened.remainingLength != C.LENGTH_UNSET.toLong()) {
                            knownTotalLen = nextPos + opened.remainingLength
                        }
                        val input = DefaultExtractorInput(opened.reader, nextPos, knownTotalLen)
                        while (true) {
                            if (priorityTaskManager?.proceedNonBlocking(taskPriority) == false) {
                                throw PriorityTaskManager.PriorityTooLowException(taskPriority, 0)
                            }
                            val beforePos = input.position
                            val res = try {
                                extractor.read(input, positionHolder)
                            } catch (_: EOFException) {
                                Extractor.RESULT_END_OF_INPUT
                            }
                            val delta = (input.position - beforePos).coerceAtLeast(0L)
                            totalBytesOpened += delta

                            val sm = capturedSeekMap
                            if (sm != null && tracksEnded) {
                                val resolvedFileSize = if (knownTotalLen != C.LENGTH_UNSET.toLong()) {
                                    knownTotalLen
                                } else {
                                    fileSizeBytes
                                }
                                return sampleSeekMapToIndex(
                                    extractor = extractor,
                                    seekMap = sm,
                                    audioTrackId = audioTrackId,
                                    bookId = cleanBook,
                                    trackIndex = trackIndex,
                                    cleanEtag = cleanEtag,
                                    fileSizeBytes = resolvedFileSize,
                                    durationHintMs = durationHintMs
                                )
                            }

                            when (res) {
                                Extractor.RESULT_CONTINUE -> {
                                    if (totalBytesOpened > MAX_TOTAL_READ_BYTES) break
                                }
                                Extractor.RESULT_SEEK -> {
                                    nextPos = positionHolder.position
                                    seekCount++
                                    break
                                }
                                Extractor.RESULT_END_OF_INPUT -> return null
                            }
                        }
                    } finally {
                        opened?.onClose?.invoke()
                    }
                }
            } catch (e: Exception) {
                try { Log.w(TAG, "SeekMap extraction aborted for $cleanBook track=$trackIndex: ${e.message}") } catch (_: RuntimeException) {}
            } finally {
                runCatching { extractor.release() }
                priorityTaskManager?.remove(taskPriority)
            }
            return null
        }

        internal fun sampleSeekMapToIndex(
            extractor: Mp4Extractor,
            seekMap: SeekMap,
            audioTrackId: Int,
            bookId: String,
            trackIndex: Int,
            cleanEtag: String,
            fileSizeBytes: Long,
            durationHintMs: Long
        ): M4bTrackSeekIndex? {
            if (!seekMap.isSeekable) return null
            val rawDurationUs = seekMap.durationUs
            val durationUs = when {
                rawDurationUs != C.TIME_UNSET && rawDurationUs > 0L -> rawDurationUs
                durationHintMs > 0L -> durationHintMs * 1_000L
                else -> return null
            }
            val effectiveDurationMs = (durationUs / 1_000L).coerceAtLeast(1L)

            val rawAnchors = mutableListOf<SeekAnchor>()
            var tUs = 0L
            while (tUs < durationUs) {
                val points = if (audioTrackId != C.INDEX_UNSET) {
                    extractor.getSeekPoints(tUs, audioTrackId)
                } else {
                    seekMap.getSeekPoints(tUs)
                }
                val pos = points.first.position.coerceAtLeast(0L)
                if (fileSizeBytes > 0L && pos > fileSizeBytes) {
                    return null
                }
                rawAnchors.add(SeekAnchor(timeUs = tUs, byteOffset = pos))
                tUs += ANCHOR_STEP_US
            }

            val endPoints = if (audioTrackId != C.INDEX_UNSET) {
                extractor.getSeekPoints(durationUs, audioTrackId)
            } else {
                seekMap.getSeekPoints(durationUs)
            }
            val endPos = if (fileSizeBytes > 0L) {
                fileSizeBytes
            } else {
                maxOf(endPoints.first.position, endPoints.second.position)
            }
            rawAnchors.add(SeekAnchor(timeUs = durationUs, byteOffset = endPos))

            val sanitized = sanitizeMonotonicAnchors(rawAnchors) ?: return null
            return M4bTrackSeekIndex(
                bookId = bookId.removePrefix("kestrel-"),
                trackIndex = trackIndex,
                contentEtag = cleanEtag,
                fileSizeBytes = fileSizeBytes,
                durationMs = effectiveDurationMs,
                kind = SeekIndexKind.EXACT_SEEK_MAP,
                anchors = sanitized,
                mediaStartOffset = sanitized.firstOrNull()?.byteOffset ?: 0L,
                codec = "aac",
                schemaVersion = M4bTrackSeekIndex.CURRENT_SCHEMA_VERSION
            )
        }

        internal fun sanitizeMonotonicAnchors(raw: List<SeekAnchor>): List<SeekAnchor>? {
            if (raw.size < 2) return null
            val sorted = raw.sortedBy { it.timeUs }
            val result = mutableListOf<SeekAnchor>()
            var maxByteSeen = 0L
            var distinctOffsets = 0
            var lastDistinctOffset = -1L
            for (anchor in sorted) {
                val monotonicPos = maxOf(anchor.byteOffset.coerceAtLeast(0L), maxByteSeen)
                maxByteSeen = monotonicPos
                if (monotonicPos != lastDistinctOffset) {
                    distinctOffsets++
                    lastDistinctOffset = monotonicPos
                }
                if (result.lastOrNull()?.timeUs == anchor.timeUs) {
                    result[result.lastIndex] = SeekAnchor(anchor.timeUs, monotonicPos)
                } else {
                    result.add(SeekAnchor(anchor.timeUs, monotonicPos))
                }
            }
            // Reject degenerate constant-offset seek maps on multi-second audio
            if (distinctOffsets < 2 && (sorted.last().timeUs - sorted.first().timeUs) > 5_000_000L) {
                return null
            }
            return result
        }
    }

    private object NoOpTrackOutput : TrackOutput {
        override fun format(format: Format) {}
        override fun sampleData(
            input: androidx.media3.common.DataReader,
            length: Int,
            allowEndOfInput: Boolean,
            sampleDataPart: Int
        ): Int = input.read(ByteArray(minOf(length, 4096)), 0, minOf(length, 4096))

        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
            data.skipBytes(length)
        }

        override fun sampleMetadata(
            timeUs: Long,
            flags: Int,
            size: Int,
            offset: Int,
            cryptoData: TrackOutput.CryptoData?
        ) {
        }
    }
}
