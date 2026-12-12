package com.shrovia.player.playback

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import com.shrovia.player.kestrel.StreamDeliveryMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Collections
import kotlin.math.roundToLong

enum class SpeedometerTier(val label: String) {
    LOCAL("Local"),
    SEGMENTED_30M("30m Segments"),
    LIVE_STREAM("Live Stream")
}

/**
 * Dynamically computed playback buffer & RAM limits derived from live RTT + throughput.
 */
data class AdaptiveBufferPlan(
    val tier: SpeedometerTier,
    val minBufferMs: Int,
    val maxBufferMs: Int,
    val bufferForPlaybackMs: Int,
    val bufferForPlaybackAfterRebufferMs: Int,
    val targetBufferBytes: Int,
    val backBufferDurationMs: Int
)

data class SpeedometerSnapshot(
    val latencyMs: Long = 0L,
    val throughputBps: Long = 0L,
    val bitrateKbps: Long = 128L,
    val playbackSpeed: Float = 1f,
    val isLocalSource: Boolean = true,
    val tier: SpeedometerTier = SpeedometerTier.LOCAL,
    val plan: AdaptiveBufferPlan = NetworkSpeedometer.LOCAL_PLAN
)

/**
 * Live Media3 [TransferListener] speedometer + EMA RTT estimator that drives
 * burst-to-sleep buffer allocations while bounding heap usage and modem wakeups.
 */
@OptIn(UnstableApi::class)
object NetworkSpeedometer : TransferListener {
    private const val STREAM_RAM_CAP_BYTES = 12 * 1024 * 1024 // 12 MiB strict audio buffer ceiling
    private const val LOCAL_RAM_CAP_BYTES = 2 * 1024 * 1024   // 2 MiB ceiling for on-device files
    private const val EMA_RTT_ALPHA = 0.35
    private const val EMA_BPS_ALPHA = 0.25
    private const val MIN_SAMPLE_BYTES = 4_096L
    private const val MIN_SAMPLE_MS = 5L

    val LOCAL_PLAN = AdaptiveBufferPlan(
        tier = SpeedometerTier.LOCAL,
        minBufferMs = 10_000,
        maxBufferMs = 20_000,
        bufferForPlaybackMs = 500,
        bufferForPlaybackAfterRebufferMs = 1_000,
        targetBufferBytes = LOCAL_RAM_CAP_BYTES,
        backBufferDurationMs = 5_000
    )

    private class ActiveTransfer(
        val initElapsedMs: Long,
        var startElapsedMs: Long = 0L,
        var bytes: Long = 0L
    )

    private val transfers = Collections.synchronizedMap(mutableMapOf<DataSpec, ActiveTransfer>())

    @Volatile
    private var smoothedRttMs: Double = 0.0

    @Volatile
    private var smoothedThroughputBps: Double = 0.0

    @Volatile
    private var lastRttSampleAtMs: Long = 0L

    @Volatile
    private var activeIsLocal: Boolean = true

    @Volatile
    private var activeBitrateKbps: Long = 128L

    @Volatile
    private var activePlaybackSpeed: Float = 1f

    @Volatile
    private var activeDeliveryMode: StreamDeliveryMode = StreamDeliveryMode.SEGMENTED_30M

    private val _snapshot = MutableStateFlow(SpeedometerSnapshot())
    val snapshot: StateFlow<SpeedometerSnapshot> = _snapshot.asStateFlow()

    /**
     * Two clean, deterministic buffer plans:
     * - [StreamDeliveryMode.SEGMENTED_30M]: reads from installed 30-min disk segments (compact RAM window).
     * - [StreamDeliveryMode.LIVE_STREAM]: direct HTTP streaming (generous RAM cushion up to 12 MiB cap).
     */
    fun computeBufferPlan(
        streamBitrateKbps: Long = 128L,
        playbackSpeed: Float = 1f,
        isLocalFile: Boolean = false,
        deliveryMode: StreamDeliveryMode = StreamDeliveryMode.SEGMENTED_30M
    ): AdaptiveBufferPlan {
        if (isLocalFile) return LOCAL_PLAN

        val safeBitrateKbps = streamBitrateKbps.coerceIn(24L, 1_536L)
        val effectiveSpeed = playbackSpeed.coerceIn(1f, 3.5f).toDouble()
        val effectiveAudioBps = ((safeBitrateKbps * 1000.0) / 8.0 * effectiveSpeed).coerceAtLeast(4_000.0)
        val ramMaxMs = ((STREAM_RAM_CAP_BYTES.toDouble() / effectiveAudioBps) * 1000.0)
            .roundToLong()
            .coerceIn(25_000L, 780_000L)
            .toInt()

        return when (deliveryMode) {
            StreamDeliveryMode.SEGMENTED_30M -> {
                val maxBuf = minOf(120_000, ramMaxMs)
                val minBuf = (maxBuf / 4).coerceIn(20_000, 30_000)
                AdaptiveBufferPlan(
                    tier = SpeedometerTier.SEGMENTED_30M,
                    minBufferMs = minBuf,
                    maxBufferMs = maxBuf,
                    bufferForPlaybackMs = 1_500,
                    bufferForPlaybackAfterRebufferMs = 4_000,
                    targetBufferBytes = STREAM_RAM_CAP_BYTES,
                    backBufferDurationMs = 15_000
                )
            }
            StreamDeliveryMode.LIVE_STREAM -> {
                val maxBuf = minOf(480_000, ramMaxMs)
                val minBuf = (maxBuf / 2).coerceIn(45_000, 180_000)
                AdaptiveBufferPlan(
                    tier = SpeedometerTier.LIVE_STREAM,
                    minBufferMs = minBuf,
                    maxBufferMs = maxBuf,
                    bufferForPlaybackMs = 2_000,
                    bufferForPlaybackAfterRebufferMs = 10_000,
                    targetBufferBytes = STREAM_RAM_CAP_BYTES,
                    backBufferDurationMs = 15_000
                )
            }
        }
    }

    fun setDeliveryMode(mode: StreamDeliveryMode) {
        if (activeDeliveryMode == mode) return
        activeDeliveryMode = mode
        recomputeSnapshot()
    }

    fun configureStream(isLocalFile: Boolean, bitrateKbps: Long?, speed: Float) {
        activeIsLocal = isLocalFile
        activeBitrateKbps = (bitrateKbps ?: 128L).takeIf { it > 0L } ?: 128L
        activePlaybackSpeed = speed.coerceIn(0.5f, 3.5f)
        recomputeSnapshot()
    }

    fun updateSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 3.5f)
        if (kotlin.math.abs(clamped - activePlaybackSpeed) < 0.01f) return
        activePlaybackSpeed = clamped
        recomputeSnapshot()
    }

    fun resetForEndpointChange() {
        smoothedRttMs = 0.0
        smoothedThroughputBps = 0.0
        lastRttSampleAtMs = 0L
        recomputeSnapshot()
    }

    private fun nowElapsedMs(): Long = try {
        SystemClock.elapsedRealtime()
    } catch (_: RuntimeException) {
        System.currentTimeMillis()
    }

    fun recordRtt(rttMs: Long) {
        if (rttMs <= 0L) return
        val clamped = rttMs.coerceIn(1L, 15_000L).toDouble()
        smoothedRttMs = if (smoothedRttMs <= 0.0) clamped else {
            (EMA_RTT_ALPHA * clamped) + ((1.0 - EMA_RTT_ALPHA) * smoothedRttMs)
        }
        lastRttSampleAtMs = nowElapsedMs()
        recomputeSnapshot()
    }

    internal fun recordTransferSample(bytes: Long, durationMs: Long, ttfbMs: Long? = null) {
        if (ttfbMs != null && ttfbMs in 1L..15_000L && nowElapsedMs() - lastRttSampleAtMs > 5_000L) {
            smoothedRttMs = if (smoothedRttMs <= 0.0) ttfbMs.toDouble() else {
                (EMA_RTT_ALPHA * ttfbMs) + ((1.0 - EMA_RTT_ALPHA) * smoothedRttMs)
            }
        }
        if (bytes >= MIN_SAMPLE_BYTES && durationMs >= MIN_SAMPLE_MS) {
            val instantBps = (bytes.toDouble() * 1000.0) / durationMs.toDouble()
            smoothedThroughputBps = if (smoothedThroughputBps <= 0.0) {
                instantBps
            } else {
                (EMA_BPS_ALPHA * instantBps) + ((1.0 - EMA_BPS_ALPHA) * smoothedThroughputBps)
            }
        }
        recomputeSnapshot()
    }

    fun currentPlan(): AdaptiveBufferPlan = _snapshot.value.plan

    private fun recomputeSnapshot() {
        val rtt = smoothedRttMs.roundToLong()
        val bps = smoothedThroughputBps.roundToLong()
        val plan = computeBufferPlan(
            streamBitrateKbps = activeBitrateKbps,
            playbackSpeed = activePlaybackSpeed,
            isLocalFile = activeIsLocal,
            deliveryMode = activeDeliveryMode
        )
        _snapshot.value = SpeedometerSnapshot(
            latencyMs = rtt,
            throughputBps = bps,
            bitrateKbps = activeBitrateKbps,
            playbackSpeed = activePlaybackSpeed,
            isLocalSource = activeIsLocal,
            tier = plan.tier,
            plan = plan
        )
    }

    override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
        if (!isNetwork) return
        transfers[dataSpec] = ActiveTransfer(initElapsedMs = nowElapsedMs())
    }

    override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
        if (!isNetwork) return
        val now = nowElapsedMs()
        val tr = transfers.getOrPut(dataSpec) { ActiveTransfer(initElapsedMs = now) }
        tr.startElapsedMs = now
    }

    override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) {
        if (!isNetwork || bytesTransferred <= 0) return
        StreamingDiagnostics.recordCacheMissBytes(bytesTransferred.toLong())
        val tr = transfers[dataSpec] ?: return
        tr.bytes += bytesTransferred.toLong()
        val now = nowElapsedMs()
        val dt = now - tr.startElapsedMs
        // Update live throughput every >= 128 KB or >= 1s so speedometer updates mid-stream
        if (tr.bytes >= 131_072L && dt >= 250L) {
            val ttfb = (tr.startElapsedMs - tr.initElapsedMs).takeIf { it > 0L }
            recordTransferSample(tr.bytes, dt, ttfb)
            tr.bytes = 0L
            tr.startElapsedMs = now
        }
    }

    override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
        if (!isNetwork) return
        val tr = transfers.remove(dataSpec) ?: return
        if (tr.startElapsedMs <= 0L) return
        val dt = (nowElapsedMs() - tr.startElapsedMs).coerceAtLeast(1L)
        val ttfb = (tr.startElapsedMs - tr.initElapsedMs).takeIf { it > 0L }
        if (tr.bytes > 0L) {
            recordTransferSample(tr.bytes, dt, ttfb)
        }
    }
}
