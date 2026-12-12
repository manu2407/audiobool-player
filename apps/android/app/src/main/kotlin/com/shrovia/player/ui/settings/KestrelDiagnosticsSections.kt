package com.shrovia.player.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shrovia.player.kestrel.StreamDeliveryMode
import com.shrovia.player.playback.CacheStorageUiModel
import com.shrovia.player.playback.ChapterCacheManager
import com.shrovia.player.playback.SegmentDisplayState
import com.shrovia.player.playback.SegmentSnapshot
import com.shrovia.player.playback.StreamUiSummary
import com.shrovia.player.ui.components.GlassCard
import com.shrovia.player.ui.components.SegmentItem
import com.shrovia.player.ui.components.TactileSegmentedPillRow
import com.shrovia.player.ui.components.TactileSwitch
import com.shrovia.player.ui.theme.ShroviaTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun SlidingCacheCard(
    uiState: SettingsUiState,
    storageModel: CacheStorageUiModel,
    viewModel: SettingsViewModel,
    cacheManager: ChapterCacheManager?
) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(ShroviaTheme.spacing.large),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Storage,
                        contentDescription = null,
                        tint = ShroviaTheme.colors.accentPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Sliding Audio Cache",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = ShroviaTheme.colors.textPrimary
                        )
                        Text(
                            text = "${StreamUiSummary.formatBytes(storageModel.totalUsedBytes)} of ${uiState.streamCacheCapMb} MB (${storageModel.usedPercent}%)",
                            style = MaterialTheme.typography.labelSmall,
                            color = ShroviaTheme.colors.textSecondary
                        )
                    }
                }
            }

            // Dual-layer sliding storage meter (active book vs other cached books)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(50))
                        .background(ShroviaTheme.colors.borderColor.copy(alpha = 0.28f))
                ) {
                    if (storageModel.totalUsedFraction > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(storageModel.totalUsedFraction.coerceIn(0.02f, 1f))
                                .clip(RoundedCornerShape(50))
                                .background(ShroviaTheme.colors.accentSecondary.copy(alpha = 0.45f))
                        )
                    }
                    if (storageModel.activeFraction > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(storageModel.activeFraction.coerceIn(0.02f, 1f))
                                .clip(RoundedCornerShape(50))
                                .background(ShroviaTheme.colors.accentPrimary)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StorageLegendDot(
                            color = ShroviaTheme.colors.accentPrimary,
                            label = "This book ${StreamUiSummary.formatBytes(storageModel.activeBookBytes)}"
                        )
                        if (storageModel.otherBooksBytes > 0L) {
                            StorageLegendDot(
                                color = ShroviaTheme.colors.accentSecondary.copy(alpha = 0.65f),
                                label = "Other ${StreamUiSummary.formatBytes(storageModel.otherBooksBytes)}"
                            )
                        }
                    }
                    val freeBytes = (storageModel.maxCapBytes - storageModel.totalUsedBytes).coerceAtLeast(0L)
                    Text(
                        text = "${StreamUiSummary.formatBytes(freeBytes)} free",
                        style = MaterialTheme.typography.labelSmall,
                        color = ShroviaTheme.colors.textMuted
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Cache Limit",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = ShroviaTheme.colors.textPrimary
                )
                val capOptions = remember {
                    listOf(64, 128, 192, 256).map { SegmentItem(it, "${it}M") }
                }
                TactileSegmentedPillRow(
                    items = capOptions,
                    selectedItem = uiState.streamCacheCapMb,
                    onItemSelected = { viewModel.onStreamCacheCapChanged(it, cacheManager) },
                    modifier = Modifier.fillMaxWidth()
                )
                if (storageModel.isTightCapWarning) {
                    Text(
                        text = "64 MB is tight for simultaneous Seg N + Seg N+1 (15m preload); 128 MB+ recommended.",
                        style = MaterialTheme.typography.labelSmall,
                        color = ShroviaTheme.colors.statusWarning
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Streaming Mode",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = ShroviaTheme.colors.textPrimary
                )
                val modeOptions = remember {
                    listOf(
                        StreamDeliveryMode.SEGMENTED_30M,
                        StreamDeliveryMode.LIVE_STREAM
                    ).map { SegmentItem(it, it.label) }
                }
                TactileSegmentedPillRow(
                    items = modeOptions,
                    selectedItem = uiState.streamDeliveryMode,
                    onItemSelected = { viewModel.onStreamDeliveryModeChanged(it, cacheManager) },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = if (uiState.streamDeliveryMode == StreamDeliveryMode.SEGMENTED_30M) {
                        "Installs the full 30-minute segment on device first, then begins the next segment at 50% (15 min)."
                    } else {
                        "Streams directly over HTTP with a rolling RAM buffer and background reconnect recovery."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = ShroviaTheme.colors.textSecondary
                )
            }

            OutlinedButton(
                onClick = { viewModel.onClearStreamCache(cacheManager) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Clear Stream Cache",
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}

@Composable
internal fun DownloadedSegmentsCard(
    uiState: SettingsUiState,
    storageModel: CacheStorageUiModel
) {
    val diag = uiState.diagnosticsSnapshot
    val audio = diag.audioStructure
    val segments = diag.segments
    var showAllSegments by rememberSaveable { mutableStateOf(false) }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(ShroviaTheme.spacing.large),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.AudioFile,
                        contentDescription = null,
                        tint = ShroviaTheme.colors.accentPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Downloaded Segments & Buffer",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = ShroviaTheme.colors.textPrimary
                        )
                        Text(
                            text = if (audio.bookTitle.isNotBlank()) audio.bookTitle else "No active stream",
                            style = MaterialTheme.typography.labelSmall,
                            color = ShroviaTheme.colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (segments.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = ShroviaTheme.colors.accentPrimary.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = "${diag.readySegmentCount}/${segments.size} saved",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = ShroviaTheme.colors.accentPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            if (audio.bookTitle.isBlank() && segments.isEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ShroviaTheme.colors.bgSurface.copy(alpha = 0.55f))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.FolderOpen,
                        contentDescription = null,
                        tint = ShroviaTheme.colors.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Start playing a Kestrel audiobook to see downloaded 30-minute chunks, audio structure, buffer depth, and storage location.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ShroviaTheme.colors.textSecondary
                    )
                }
                return@Column
            }

            // Structured plain-language overview band (single tonal box, no nested cards)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(ShroviaTheme.colors.bgSurface.copy(alpha = 0.58f))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                StandardInfoRow("Audio Format", storageModel.audioSpecSummary)
                StandardInfoRow("Download Rule", storageModel.segmentRuleSummary)
                val ramSec = (diag.bufferedAheadMs / 1000L).coerceAtLeast(0L)
                val diskAhead = if (diag.diskCachedAheadMs > 0L) {
                    "+${StreamUiSummary.formatDurationCompact(diag.diskCachedAheadMs)} ahead"
                } else {
                    "Pending"
                }
                StandardInfoRow("Playback Buffer", "RAM ${ramSec}s · Disk $diskAhead")
                StandardInfoRow("Saved on Device", StreamUiSummary.formatBytes(storageModel.activeBookBytes))
                StandardInfoRow("Save Location", storageModel.readableLocation)
            }

            if (segments.isNotEmpty()) {
                SegmentTimelineStrip(segments = segments)

                val highlighted = remember(segments, showAllSegments) {
                    if (showAllSegments || segments.size <= 6) {
                        segments
                    } else {
                        segments.filter { seg ->
                            seg.isCurrent ||
                                seg.state == SegmentDisplayState.READY ||
                                seg.state == SegmentDisplayState.DOWNLOADING ||
                                seg.state == SegmentDisplayState.NEXT_QUEUED ||
                                seg.state == SegmentDisplayState.FAILED ||
                                seg.index == diag.activeSegmentIndex + 1
                        }.ifEmpty { segments.take(4) }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    highlighted.forEach { seg ->
                        SegmentRowItem(seg = seg)
                    }
                }

                if (segments.size > highlighted.size || showAllSegments) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showAllSegments = !showAllSegments }
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (showAllSegments) "Show only active & saved" else "Show all ${segments.size} segments",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = ShroviaTheme.colors.accentPrimary
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = if (showAllSegments) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            tint = ShroviaTheme.colors.accentPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun AdvancedInternalsSection(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel
) {
    val clipboard = LocalClipboardManager.current
    var copiedLabel by remember { mutableStateOf<String?>(null) }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(ShroviaTheme.spacing.large),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = null,
                        tint = ShroviaTheme.colors.accentPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Advanced Network & Internals",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = ShroviaTheme.colors.textPrimary
                        )
                        Text(
                            text = "Route probes, offload state, exact paths & event logs",
                            style = MaterialTheme.typography.labelSmall,
                            color = ShroviaTheme.colors.textSecondary
                        )
                    }
                }
                TactileSwitch(
                    checked = uiState.kestrelAdvancedUi,
                    onCheckedChange = { viewModel.onKestrelAdvancedUiChanged(it) }
                )
            }

            AnimatedVisibility(
                visible = uiState.kestrelAdvancedUi,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                val route = uiState.activeRouteSnapshot
                val speed = uiState.speedometerSnapshot
                val diag = uiState.diagnosticsSnapshot
                val throughputLabel = if (speed.throughputBps > 0L) {
                    String.format(Locale.US, "%.1f MB/s", speed.throughputBps.toDouble() / (1024.0 * 1024.0))
                } else "Idle"
                val serverTag = route.serverId?.take(8) ?: "Unpinned"
                val libVerTag = route.libraryVersion?.let { "v$it" } ?: "—"
                val offload = uiState.offloadSnapshot
                val offloadText = when {
                    offload.isOffloadedPlayback -> "Active (DSP)"
                    offload.policyAllowsOffload -> "Standby"
                    else -> "Bypassed (${offload.bypassReason ?: "Active DSP effect"})"
                }

                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Divider(color = ShroviaTheme.colors.borderColor.copy(alpha = 0.45f))

                    // Route & throughput subsection
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionSubHeader(Icons.Default.NetworkCheck, "Route & Transport")
                        StandardInfoRow(
                            "Active Route",
                            "${route.routeKind.label} · ${route.endpoint.removePrefix("http://").removePrefix("https://")}"
                        )
                        StandardInfoRow(
                            "Latency / Speed",
                            "${if (route.rttMs > 0L) "${route.rttMs} ms" else "—"} · $throughputLabel"
                        )
                        StandardInfoRow("Server ID / Lib", "$serverTag ($libVerTag)")
                        StandardInfoRow("Hardware Offload", offloadText)

                        if (uiState.routeProbes.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(ShroviaTheme.colors.bgSurface.copy(alpha = 0.55f))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                uiState.routeProbes.forEach { probe ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "${probe.routeKind.label} · ${probe.endpoint.removePrefix("http://")}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (probe.isActive) ShroviaTheme.colors.accentPrimary else ShroviaTheme.colors.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = if (probe.reachable) "${probe.rttMs ?: 1} ms" else "Offline",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (probe.reachable) ShroviaTheme.colors.statusSuccess else ShroviaTheme.colors.textMuted
                                        )
                                    }
                                }
                            }
                        }

                        uiState.speedProbeSummary?.let { summary ->
                            Text(
                                text = summary,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = ShroviaTheme.colors.accentPrimary
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.probeAllKestrelRoutes() },
                                enabled = !uiState.isProbingRoutes,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = if (uiState.isProbingRoutes) "Probing…" else "Ping Routes",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1
                                )
                            }
                            OutlinedButton(
                                onClick = { viewModel.runWarmSpeedProbe() },
                                enabled = !uiState.isRunningSpeedProbe,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Speed,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (uiState.isRunningSpeedProbe) "Testing…" else "1 MB Test",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    Divider(color = ShroviaTheme.colors.borderColor.copy(alpha = 0.45f))

                    // Storage filesystem & engine telemetry subsection
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionSubHeader(Icons.Default.Timeline, "Engine Telemetry & Paths")
                        StandardInfoRow(
                            "Player Engine",
                            "${diag.playerStateLabel} · ${if (diag.serviceForeground) "Foreground" else "Background"} · Wake ${diag.wakeModeLabel}"
                        )
                        StandardInfoRow("Seek Index", diag.seekIndexStatus)
                        StandardInfoRow("Prefetch Worker", diag.activeSegmentLabel)
                        StandardInfoRow(
                            "Cache Hits / Net Reads",
                            "${StreamUiSummary.formatBytes(diag.cacheHitBytes)} / ${StreamUiSummary.formatBytes(diag.cacheMissBytes)}"
                        )
                        StandardInfoRow(
                            "Retries / Yields / Underruns",
                            "${diag.networkRetryCount} / ${diag.preemptionCount} / ${diag.audioUnderrunCount}"
                        )
                        if (diag.storageSummary.cacheDirectoryPath.isNotBlank()) {
                            CopyablePathRow(
                                label = "Audio Cache Path",
                                path = diag.storageSummary.cacheDirectoryPath,
                                copied = copiedLabel == "Audio Cache Path",
                                onCopy = {
                                    clipboard.setText(AnnotatedString(diag.storageSummary.cacheDirectoryPath))
                                    copiedLabel = "Audio Cache Path"
                                }
                            )
                        }
                        if (diag.storageSummary.indexDirectoryPath.isNotBlank()) {
                            CopyablePathRow(
                                label = "Index Store Path",
                                path = diag.storageSummary.indexDirectoryPath,
                                copied = copiedLabel == "Index Store Path",
                                onCopy = {
                                    clipboard.setText(AnnotatedString(diag.storageSummary.indexDirectoryPath))
                                    copiedLabel = "Index Store Path"
                                }
                            )
                        }
                        if (!diag.lastErrorSummary.isNullOrBlank()) {
                            Text(
                                text = "Last warning: ${diag.lastErrorSummary}",
                                style = MaterialTheme.typography.labelSmall,
                                color = ShroviaTheme.colors.statusWarning
                            )
                        }
                    }

                    Divider(color = ShroviaTheme.colors.borderColor.copy(alpha = 0.45f))

                    // Event Log
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Recent Stream Events",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = ShroviaTheme.colors.textPrimary
                            )
                            OutlinedButton(
                                onClick = { viewModel.clearStreamingDiagnostics() },
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(text = "Clear Log", style = MaterialTheme.typography.labelSmall)
                            }
                        }

                        if (diag.recentEvents.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(ShroviaTheme.colors.bgSurface.copy(alpha = 0.65f))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                diag.recentEvents.take(8).forEach { ev ->
                                    val line = buildString {
                                        append(formatEventClock(ev.timestampMs))
                                        append(" [")
                                        append(ev.category)
                                        append("] ")
                                        append(ev.message)
                                        if (ev.detail.isNotBlank()) {
                                            append(" — ")
                                            append(ev.detail)
                                        }
                                    }
                                    Text(
                                        text = line,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ShroviaTheme.colors.textSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = "No playback telemetry recorded yet.",
                                style = MaterialTheme.typography.labelSmall,
                                color = ShroviaTheme.colors.textMuted
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SegmentTimelineStrip(segments: List<SegmentSnapshot>) {
    // Keep visual strip scannable: show up to 24 evenly sampled/windowed blocks
    val window = if (segments.size <= 24) {
        segments
    } else {
        val activeIdx = segments.indexOfFirst { it.isCurrent }.takeIf { it >= 0 } ?: 0
        val start = (activeIdx - 4).coerceIn(0, (segments.size - 24).coerceAtLeast(0))
        segments.subList(start, (start + 24).coerceAtMost(segments.size))
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            window.forEach { seg ->
                val blockColor = when (seg.state) {
                    SegmentDisplayState.READY -> ShroviaTheme.colors.statusSuccess
                    SegmentDisplayState.DOWNLOADING -> ShroviaTheme.colors.accentPrimary
                    SegmentDisplayState.NEXT_QUEUED -> ShroviaTheme.colors.statusWarning
                    SegmentDisplayState.FAILED -> ShroviaTheme.colors.statusError
                    SegmentDisplayState.NOT_CACHED -> ShroviaTheme.colors.borderColor.copy(alpha = 0.35f)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(if (seg.isCurrent) 10.dp else 7.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(blockColor)
                )
            }
        }
        if (segments.size > window.size) {
            Text(
                text = "Showing segments #${window.first().index + 1}–#${window.last().index + 1} of ${segments.size}",
                style = MaterialTheme.typography.labelSmall,
                color = ShroviaTheme.colors.textMuted
            )
        }
    }
}

@Composable
private fun SegmentRowItem(seg: SegmentSnapshot) {
    val badgeColor = when (seg.state) {
        SegmentDisplayState.READY -> ShroviaTheme.colors.statusSuccess
        SegmentDisplayState.DOWNLOADING -> ShroviaTheme.colors.accentPrimary
        SegmentDisplayState.NEXT_QUEUED -> ShroviaTheme.colors.statusWarning
        SegmentDisplayState.FAILED -> ShroviaTheme.colors.statusError
        SegmentDisplayState.NOT_CACHED -> ShroviaTheme.colors.textMuted
    }
    val statusText = when (seg.state) {
        SegmentDisplayState.READY -> "Downloaded"
        SegmentDisplayState.DOWNLOADING -> "${(seg.progressFraction * 100f).toInt()}% Loading"
        SegmentDisplayState.NEXT_QUEUED -> "Queued"
        SegmentDisplayState.FAILED -> "Retrying"
        SegmentDisplayState.NOT_CACHED -> "Pending"
    }
    val windowText = StreamUiSummary.formatWindowClock(seg.startMs, seg.endMs)
    val sizeText = if (seg.state == SegmentDisplayState.DOWNLOADING && seg.cachedBytes > 0L) {
        "${StreamUiSummary.formatBytes(seg.cachedBytes)} / ${StreamUiSummary.formatBytes(seg.totalBytes)}"
    } else if (seg.state == SegmentDisplayState.READY) {
        StreamUiSummary.formatBytes(seg.cachedBytes.takeIf { it > 0L } ?: seg.totalBytes)
    } else {
        StreamUiSummary.formatBytes(seg.totalBytes)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (seg.isCurrent) ShroviaTheme.colors.accentPrimary.copy(alpha = 0.08f)
                else ShroviaTheme.colors.bgSurface.copy(alpha = 0.35f)
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(badgeColor)
            )
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Seg ${seg.index + 1}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = ShroviaTheme.colors.textPrimary
                    )
                    if (seg.isCurrent) {
                        Text(
                            text = "Playing",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = ShroviaTheme.colors.accentPrimary
                        )
                    }
                }
                Text(
                    text = windowText,
                    style = MaterialTheme.typography.labelSmall,
                    color = ShroviaTheme.colors.textMuted
                )
            }
        }

        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = sizeText,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = ShroviaTheme.colors.textPrimary
            )
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelSmall,
                color = badgeColor
            )
        }
    }
}

@Composable
private fun StorageLegendDot(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = ShroviaTheme.colors.textSecondary
        )
    }
}

@Composable
private fun StandardInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = ShroviaTheme.colors.textMuted
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = ShroviaTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SectionSubHeader(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ShroviaTheme.colors.accentPrimary,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = ShroviaTheme.colors.textPrimary
        )
    }
}

@Composable
private fun CopyablePathRow(
    label: String,
    path: String,
    copied: Boolean,
    onCopy: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onCopy)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = ShroviaTheme.colors.textMuted
            )
            Text(
                text = path,
                style = MaterialTheme.typography.labelSmall,
                color = ShroviaTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Default.ContentCopy,
                contentDescription = "Copy path",
                tint = ShroviaTheme.colors.accentPrimary,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = if (copied) "Copied" else "Copy",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = ShroviaTheme.colors.accentPrimary
            )
        }
    }
}

private fun formatEventClock(timestampMs: Long): String {
    val formatter = SimpleDateFormat("HH:mm:ss", Locale.US)
    return formatter.format(Date(timestampMs))
}
