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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shrovia.player.ShroviaApp
import com.shrovia.player.kestrel.KestrelKeys
import com.shrovia.player.kestrel.KestrelPlugin
import com.shrovia.player.playback.StreamUiSummary
import com.shrovia.player.ui.components.GlassCard
import com.shrovia.player.ui.components.TactileSwitch
import com.shrovia.player.ui.theme.ShroviaTheme

/**
 * Dedicated Kestrel Server configuration screen.
 * Standard view prioritizes connection, sliding cache visualization, and 30m downloaded
 * segment clarity; Advanced toggle progressively reveals route probes, paths, and raw logs.
 */
@Composable
fun KestrelServerScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val kestrelEnabled = KestrelKeys.PLUGIN_KESTREL in uiState.enabledPluginIds
    var showToken by remember { mutableStateOf(false) }
    var expandTokenField by rememberSaveable { mutableStateOf(false) }
    val appContext = LocalContext.current.applicationContext
    val cacheManager = remember(appContext) { (appContext as? ShroviaApp)?.chapterCacheManager }

    LaunchedEffect(cacheManager) {
        viewModel.refreshCacheUsage(cacheManager)
    }

    val storageModel = StreamUiSummary.buildStorageSummary(
        diag = uiState.diagnosticsSnapshot,
        fallbackCapMb = uiState.streamCacheCapMb,
        fallbackUsedMb = uiState.streamCacheUsedMb,
        deliveryMode = uiState.streamDeliveryMode
    )

    val statusColor = when (uiState.kestrelTestResult.status) {
        TestStatus.SUCCESS -> ShroviaTheme.colors.statusSuccess
        TestStatus.WARNING -> ShroviaTheme.colors.statusWarning
        TestStatus.ERROR -> ShroviaTheme.colors.statusError
        TestStatus.TESTING -> ShroviaTheme.colors.accentPrimary
        TestStatus.IDLE -> if (kestrelEnabled) ShroviaTheme.colors.accentPrimary else ShroviaTheme.colors.textMuted
    }
    val statusLabel = when (uiState.kestrelTestResult.status) {
        TestStatus.SUCCESS -> uiState.kestrelTestResult.message.ifBlank { "Online" }
        TestStatus.WARNING -> uiState.kestrelTestResult.message.ifBlank { "Warning" }
        TestStatus.ERROR -> "Offline"
        TestStatus.TESTING -> "Connecting…"
        TestStatus.IDLE -> if (kestrelEnabled) {
            "Active · ${uiState.activeRouteSnapshot.routeKind.label}"
        } else {
            "Off"
        }
    }

    Column(
        modifier = modifier.padding(bottom = 64.dp),
        verticalArrangement = Arrangement.spacedBy(ShroviaTheme.spacing.large)
    ) {
        // 1. Server Connection Card
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(ShroviaTheme.spacing.large),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .background(
                                    ShroviaTheme.colors.accentPrimary.copy(alpha = 0.14f),
                                    RoundedCornerShape(12.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.CloudQueue,
                                contentDescription = null,
                                tint = ShroviaTheme.colors.accentPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Kestrel Server",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = ShroviaTheme.colors.textPrimary
                            )
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = statusColor.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f)),
                                modifier = Modifier.padding(top = 4.dp)
                            ) {
                                Text(
                                    text = statusLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = statusColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    TactileSwitch(
                        checked = kestrelEnabled,
                        onCheckedChange = { viewModel.onPluginToggled(KestrelKeys.PLUGIN_KESTREL, it) }
                    )
                }

                OutlinedTextField(
                    value = uiState.kestrelEndpoint,
                    onValueChange = { viewModel.onKestrelEndpointChanged(it) },
                    label = { Text("Server URL") },
                    singleLine = true,
                    leadingIcon = {
                        Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ShroviaTheme.colors.accentPrimary,
                        unfocusedBorderColor = ShroviaTheme.colors.borderColor,
                        focusedTextColor = ShroviaTheme.colors.textPrimary,
                        unfocusedTextColor = ShroviaTheme.colors.textPrimary
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "Tailscale" to uiState.kestrelTailscaleShortcut,
                        "Home LAN" to KestrelPlugin.LAN_MDNS_ENDPOINT,
                        "Local" to KestrelPlugin.LOOPBACK_ENDPOINT
                    ).forEach { (label, url) ->
                        val selected = uiState.kestrelEndpoint.trim().trimEnd('/') == url.trimEnd('/')
                        Surface(
                            onClick = { viewModel.onKestrelEndpointChanged(url) },
                            shape = RoundedCornerShape(50),
                            color = if (selected) ShroviaTheme.colors.accentPrimary.copy(alpha = 0.18f) else ShroviaTheme.colors.bgSurface,
                            border = BorderStroke(
                                1.dp,
                                if (selected) ShroviaTheme.colors.accentPrimary else ShroviaTheme.colors.borderColor
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) ShroviaTheme.colors.accentPrimary else ShroviaTheme.colors.textSecondary,
                                maxLines = 1,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                            )
                        }
                    }
                }

                val normalizedCurrent = uiState.kestrelEndpoint.trim().trimEnd('/')
                val normalizedShortcut = uiState.kestrelTailscaleShortcut.trim().trimEnd('/')
                if (normalizedCurrent.isNotBlank() && normalizedCurrent != normalizedShortcut) {
                    Surface(
                        onClick = { viewModel.saveKestrelTailscaleShortcut(uiState.kestrelEndpoint) },
                        shape = RoundedCornerShape(10.dp),
                        color = ShroviaTheme.colors.accentPrimary.copy(alpha = 0.10f),
                        border = BorderStroke(1.dp, ShroviaTheme.colors.accentPrimary.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Save as Tailscale Shortcut",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = ShroviaTheme.colors.accentPrimary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }

                // Collapsible Auth Token keeps everyday UI calm while staying 1 tap away
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(ShroviaTheme.colors.bgSurface.copy(alpha = 0.45f))
                            .clickable { expandTokenField = !expandTokenField }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Key,
                                contentDescription = null,
                                tint = ShroviaTheme.colors.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (uiState.kestrelApiKey.isBlank()) "Auth Token · Not set (optional)" else "Auth Token · Configured",
                                style = MaterialTheme.typography.labelMedium,
                                color = ShroviaTheme.colors.textSecondary
                            )
                        }
                        Icon(
                            imageVector = if (expandTokenField) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = "Toggle token editor",
                            tint = ShroviaTheme.colors.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    AnimatedVisibility(
                        visible = expandTokenField,
                        enter = expandVertically(),
                        exit = shrinkVertically()
                    ) {
                        OutlinedTextField(
                            value = uiState.kestrelApiKey,
                            onValueChange = { viewModel.onKestrelApiKeyChanged(it) },
                            label = { Text("Bearer Token") },
                            singleLine = true,
                            trailingIcon = {
                                IconButton(onClick = { showToken = !showToken }) {
                                    Icon(
                                        imageVector = if (showToken) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            },
                            visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ShroviaTheme.colors.accentPrimary,
                                unfocusedBorderColor = ShroviaTheme.colors.borderColor,
                                focusedTextColor = ShroviaTheme.colors.textPrimary,
                                unfocusedTextColor = ShroviaTheme.colors.textPrimary
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Button(
                    onClick = { viewModel.testKestrelConnection() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ShroviaTheme.colors.accentPrimary,
                        contentColor = ShroviaTheme.colors.onAccentPrimary
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (uiState.kestrelTestResult.status == TestStatus.TESTING) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = ShroviaTheme.colors.onAccentPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = "Test & Sync",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 2. Improved Sliding Audio Cache & Streaming Mode Card
        SlidingCacheCard(
            uiState = uiState,
            storageModel = storageModel,
            viewModel = viewModel,
            cacheManager = cacheManager
        )

        // 3. Lower Section: Downloaded Segments, Audio Structure & Buffer Overview
        DownloadedSegmentsCard(
            uiState = uiState,
            storageModel = storageModel
        )

        // 4. Advanced Toggle + Technical Network / Telemetry Internals
        AdvancedInternalsSection(
            uiState = uiState,
            viewModel = viewModel
        )
    }
}
