package com.book.player.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.book.player.discovery.DiscoveryKeys
import com.book.player.discovery.DiscoveryPluginMeta
import com.book.player.discovery.DiscoveryPlugins
import com.book.player.discovery.plugins.KestrelPlugin
import com.book.player.discovery.plugins.RavebsdPlugin
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextOverflow
import com.book.player.ui.components.GlassCard
import com.book.player.ui.components.TactileSwitch
import com.book.player.ui.theme.BookPlayerTheme

/**
 * Modernized API Plugins Screen.
 *
 * - Organized into 3 clear categories: Curated Catalogs, Free Public Domain, and Self-Hosted/Bridges.
 * - Modern tactile cards with distinct iconography, category tags, and glowing status.
 * - Interactive pairing interfaces for RaveBSD and Local Bridge app with quick-fill preset chips,
 *   clipboard paste helpers, password visibility toggles, and real-time live ping connection testers.
 * - Bottom clearance so controls are never obscured by bottom navigation bars.
 */
/**
 * Dedicated Kestrel Server configuration & sync screen.
 */
@Composable
fun KestrelServerScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val kestrelEnabled = DiscoveryKeys.PLUGIN_KESTREL in uiState.enabledPluginIds
    var showToken by remember { mutableStateOf(false) }

    val cardShape = RoundedCornerShape(22.dp)
    val specularBorder = BorderStroke(
        width = 1.dp,
        brush = Brush.verticalGradient(
            0.00f to Color.White.copy(alpha = 0.85f),
            0.20f to Color.White.copy(alpha = 0.22f),
            1.00f to Color.White.copy(alpha = 0.14f)
        )
    )

    val statusColor = when (uiState.kestrelTestResult.status) {
        TestStatus.SUCCESS -> BookPlayerTheme.colors.statusSuccess
        TestStatus.WARNING -> BookPlayerTheme.colors.statusWarning
        TestStatus.ERROR -> BookPlayerTheme.colors.statusError
        TestStatus.TESTING -> BookPlayerTheme.colors.accentPrimary
        TestStatus.IDLE -> if (kestrelEnabled) BookPlayerTheme.colors.accentPrimary else BookPlayerTheme.colors.textMuted
    }
    val statusLabel = when (uiState.kestrelTestResult.status) {
        TestStatus.SUCCESS -> uiState.kestrelTestResult.message.ifBlank { "Online" }
        TestStatus.WARNING -> uiState.kestrelTestResult.message.ifBlank { "Warning" }
        TestStatus.ERROR -> "Offline"
        TestStatus.TESTING -> "Connecting…"
        TestStatus.IDLE -> if (kestrelEnabled) "Enabled" else "Off"
    }

    Column(
        modifier = modifier.padding(bottom = 64.dp),
        verticalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.large)
    ) {
        Surface(
            shape = cardShape,
            color = BookPlayerTheme.colors.bgCard,
            border = specularBorder,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(BookPlayerTheme.spacing.large),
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
                                    BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.14f),
                                    RoundedCornerShape(12.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.CloudQueue,
                                contentDescription = null,
                                tint = BookPlayerTheme.colors.accentPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Kestrel Server",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = BookPlayerTheme.colors.textPrimary
                            )
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = statusColor.copy(alpha = 0.15f),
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
                        onCheckedChange = { viewModel.onPluginToggled(DiscoveryKeys.PLUGIN_KESTREL, it) }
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
                        focusedBorderColor = BookPlayerTheme.colors.accentPrimary,
                        unfocusedBorderColor = BookPlayerTheme.colors.borderColor,
                        focusedTextColor = BookPlayerTheme.colors.textPrimary,
                        unfocusedTextColor = BookPlayerTheme.colors.textPrimary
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
                        "Home LAN" to "http://192.168.1.58:8000",
                        "Localhost" to "http://127.0.0.1:8000"
                    ).forEach { (label, url) ->
                        val selected = uiState.kestrelEndpoint.trim().trimEnd('/') == url.trimEnd('/')
                        Surface(
                            onClick = { viewModel.onKestrelEndpointChanged(url) },
                            shape = RoundedCornerShape(50),
                            color = if (selected) BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.18f) else BookPlayerTheme.colors.bgSurface,
                            border = BorderStroke(
                                1.dp,
                                if (selected) BookPlayerTheme.colors.accentPrimary else BookPlayerTheme.colors.borderColor
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) BookPlayerTheme.colors.accentPrimary else BookPlayerTheme.colors.textSecondary,
                                maxLines = 1,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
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
                        color = BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.10f),
                        border = BorderStroke(1.dp, BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Save as Tailscale Shortcut",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = BookPlayerTheme.colors.accentPrimary,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = uiState.kestrelApiKey,
                    onValueChange = { viewModel.onKestrelApiKeyChanged(it) },
                    label = { Text("Auth Token (optional)") },
                    singleLine = true,
                    leadingIcon = {
                        Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                    },
                    trailingIcon = {
                        IconButton(onClick = { showToken = !showToken }) {
                            Icon(
                                imageVector = if (showToken) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    },
                    visualTransformation = if (showToken) androidx.compose.ui.text.input.VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = BookPlayerTheme.colors.accentPrimary,
                        unfocusedBorderColor = BookPlayerTheme.colors.borderColor,
                        focusedTextColor = BookPlayerTheme.colors.textPrimary,
                        unfocusedTextColor = BookPlayerTheme.colors.textPrimary
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { viewModel.testKestrelConnection() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BookPlayerTheme.colors.accentPrimary,
                            contentColor = BookPlayerTheme.colors.onAccentPrimary
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        if (uiState.kestrelTestResult.status == TestStatus.TESTING) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = BookPlayerTheme.colors.onAccentPrimary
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
        }
    }
}

@Composable
fun PluginsScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val totalPlugins = DiscoveryPlugins.CLEAN.size
    val activePluginsCount = uiState.enabledPluginIds.size

    Column(
        modifier = modifier.padding(bottom = 64.dp),
        verticalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.large)
    ) {
        // --- 1. Privacy Banner ---
        PrivacyBanner(
            activeCount = activePluginsCount,
            totalCount = totalPlugins
        )

        // --- 2. Categorized Plugin Sections ---
        PluginCategorySection(
            title = "Curated Catalogs & Metadata",
            subtitle = "Rich book metadata, high-res covers, narrators, and series data",
            categoryIcon = Icons.Default.AutoStories,
            pluginIds = listOf(
                DiscoveryKeys.PLUGIN_LIBEX,
                DiscoveryKeys.PLUGIN_OPEN_LIBRARY,
                DiscoveryKeys.PLUGIN_GUTENDEX
            ),
            uiState = uiState,
            viewModel = viewModel
        )

        PluginCategorySection(
            title = "Free Public Domain Audiobooks",
            subtitle = "Open access spoken recordings for direct streaming and downloads",
            categoryIcon = Icons.Default.RecordVoiceOver,
            pluginIds = listOf(
                DiscoveryKeys.PLUGIN_LIBRIVOX,
                DiscoveryKeys.PLUGIN_ARCHIVE_ORG
            ),
            uiState = uiState,
            viewModel = viewModel
        )

        PluginCategorySection(
            title = "Self-Hosted & Companion Bridges",
            subtitle = "Connect your private server or local bridge companion daemon",
            categoryIcon = Icons.Default.Dns,
            pluginIds = listOf(
                DiscoveryKeys.PLUGIN_RAVEBSD,
                DiscoveryKeys.PLUGIN_KESTREL,
                DiscoveryKeys.PLUGIN_BRIDGE
            ),
            uiState = uiState,
            viewModel = viewModel
        )

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun PrivacyBanner(
    activeCount: Int,
    totalCount: Int
) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(BookPlayerTheme.spacing.large),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.12f))
                    .border(1.dp, BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.25f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Shield,
                    contentDescription = null,
                    tint = BookPlayerTheme.colors.accentPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Offline By Default",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                    // Active badge
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(9999.dp))
                            .background(
                                if (activeCount > 0) BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.15f)
                                else BookPlayerTheme.colors.bgCard.copy(alpha = 0.4f)
                            )
                            .border(
                                0.75.dp,
                                if (activeCount > 0) BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.4f)
                                else BookPlayerTheme.colors.borderColor,
                                RoundedCornerShape(9999.dp)
                            )
                            .padding(horizontal = 9.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = if (activeCount > 0) "$activeCount of $totalCount active" else "All offline",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            fontWeight = FontWeight.SemiBold,
                            color = if (activeCount > 0) BookPlayerTheme.colors.accentPrimary else BookPlayerTheme.colors.textMuted
                        )
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "Network calls run strictly for the sources you enable below. No background analytics or telemetry.",
                    style = MaterialTheme.typography.bodySmall,
                    color = BookPlayerTheme.colors.textMuted,
                    lineHeight = 16.sp
                )
            }
        }
    }
}

@Composable
private fun PluginCategorySection(
    title: String,
    subtitle: String,
    categoryIcon: ImageVector,
    pluginIds: List<String>,
    uiState: SettingsUiState,
    viewModel: SettingsViewModel
) {
    val plugins = pluginIds.mapNotNull { id -> DiscoveryPlugins.CLEAN.find { it.id == id } }
    val activeCountInSection = plugins.count { it.id in uiState.enabledPluginIds }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Section Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = categoryIcon,
                    contentDescription = null,
                    tint = BookPlayerTheme.colors.accentPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = BookPlayerTheme.colors.textMuted
                    )
                }
            }
            if (activeCountInSection > 0) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.15f))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "$activeCountInSection active",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = BookPlayerTheme.colors.accentPrimary
                    )
                }
            }
        }

        // Section Content Card
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large, vertical = 6.dp)) {
                plugins.forEachIndexed { index, plugin ->
                    val isEnabled = plugin.id in uiState.enabledPluginIds
                    PluginItemRow(
                        plugin = plugin,
                        enabled = isEnabled,
                        onToggle = { viewModel.onPluginToggled(plugin.id, it) }
                    )

                    // If this is RaveBSD and enabled, show its pairing card
                    if (plugin.id == DiscoveryKeys.PLUGIN_RAVEBSD) {
                        AnimatedVisibility(
                            visible = isEnabled,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically()
                        ) {
                            RaveBsdPairingCard(
                                viewModel = viewModel,
                                uiState = uiState,
                                modifier = Modifier.padding(bottom = 12.dp)
                            )
                        }
                    }

                    // If this is Kestrel and enabled, show its pairing card
                    if (plugin.id == DiscoveryKeys.PLUGIN_KESTREL) {
                        AnimatedVisibility(
                            visible = isEnabled,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically()
                        ) {
                            KestrelPairingCard(
                                viewModel = viewModel,
                                uiState = uiState,
                                modifier = Modifier.padding(bottom = 12.dp)
                            )
                        }
                    }

                    // If this is Bridge and enabled, show its pairing card
                    if (plugin.id == DiscoveryKeys.PLUGIN_BRIDGE) {
                        AnimatedVisibility(
                            visible = isEnabled,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically()
                        ) {
                            BridgePairingCard(
                                viewModel = viewModel,
                                uiState = uiState,
                                modifier = Modifier.padding(bottom = 12.dp)
                            )
                        }
                    }

                    if (index < plugins.size - 1) {
                        Divider(
                            modifier = Modifier.padding(vertical = 4.dp),
                            thickness = 0.5.dp,
                            color = BookPlayerTheme.colors.borderColor.copy(alpha = 0.5f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PluginItemRow(
    plugin: DiscoveryPluginMeta,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val visual = getPluginVisual(plugin.id)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Source Icon container
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (enabled) BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.16f)
                    else BookPlayerTheme.colors.bgCard.copy(alpha = 0.5f)
                )
                .border(
                    1.dp,
                    if (enabled) BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.35f)
                    else BookPlayerTheme.colors.borderColor.copy(alpha = 0.7f),
                    RoundedCornerShape(10.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = visual.icon,
                contentDescription = null,
                tint = if (enabled) BookPlayerTheme.colors.accentPrimary else BookPlayerTheme.colors.textMuted,
                modifier = Modifier.size(20.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        // Plugin Info
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = plugin.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = BookPlayerTheme.colors.textPrimary
                )
                // Tag badge
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(
                            if (enabled) BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.12f)
                            else BookPlayerTheme.colors.bgCard.copy(alpha = 0.6f)
                        )
                        .border(
                            0.5.dp,
                            if (enabled) BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.3f)
                            else BookPlayerTheme.colors.borderColor.copy(alpha = 0.5f),
                            RoundedCornerShape(4.dp)
                        )
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = visual.tag,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        fontWeight = FontWeight.Medium,
                        color = if (enabled) BookPlayerTheme.colors.accentPrimary else BookPlayerTheme.colors.textMuted
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = plugin.description,
                style = MaterialTheme.typography.bodySmall,
                color = BookPlayerTheme.colors.textMuted,
                lineHeight = 15.sp
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        TactileSwitch(
            checked = enabled,
            onCheckedChange = onToggle
        )
    }
}

/**
 * Modernized Pairing Card for RaveBSD Self-Hosted Server.
 */
@Composable
private fun RaveBsdPairingCard(
    viewModel: SettingsViewModel,
    uiState: SettingsUiState,
    modifier: Modifier = Modifier
) {
    val clipboardManager = LocalClipboardManager.current
    var endpoint by remember(uiState.ravebsdEndpoint) { mutableStateOf(uiState.ravebsdEndpoint) }
    var apiKey by remember(uiState.ravebsdApiKey) { mutableStateOf(uiState.ravebsdApiKey) }
    var showApiKey by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.05f),
        border = BorderStroke(1.dp, BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.22f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Header Row: Title & Connection Status Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Dns,
                        contentDescription = null,
                        tint = BookPlayerTheme.colors.accentPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "RaveBSD Server Pairing",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                }
                StatusPill(status = uiState.ravebsdTestResult.status)
            }

            Text(
                text = "Point to your RaveBSD instance. Requests send your secret key in the X-API-Key header to /api/v1/search.",
                style = MaterialTheme.typography.bodySmall,
                color = BookPlayerTheme.colors.textMuted
            )

            // Endpoint Text Field
            OutlinedTextField(
                value = endpoint,
                onValueChange = {
                    endpoint = it
                    viewModel.onRavebsdEndpointChanged(it)
                },
                label = { Text("Server Address", style = MaterialTheme.typography.labelMedium) },
                leadingIcon = {
                    Icon(Icons.Default.Link, contentDescription = null, tint = BookPlayerTheme.colors.accentPrimary, modifier = Modifier.size(18.dp))
                },
                trailingIcon = {
                    IconButton(onClick = {
                        clipboardManager.getText()?.text?.let { text ->
                            if (text.isNotBlank()) {
                                endpoint = text.trim()
                                viewModel.onRavebsdEndpointChanged(endpoint)
                            }
                        }
                    }) {
                        Icon(
                            imageVector = Icons.Default.ContentPaste,
                            contentDescription = "Paste Address",
                            tint = BookPlayerTheme.colors.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = BookPlayerTheme.colors.accentPrimary,
                    unfocusedBorderColor = BookPlayerTheme.colors.borderColor
                ),
                modifier = Modifier.fillMaxWidth()
            )

            // Quick-Fill Presets Row
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Quick Presets:",
                    style = MaterialTheme.typography.labelSmall,
                    color = BookPlayerTheme.colors.textMuted
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PresetChip("📱 Emulator (10.0.2.2:8686)") {
                        endpoint = "http://10.0.2.2:8686"
                        viewModel.onRavebsdEndpointChanged(endpoint)
                    }
                    PresetChip("🏠 ravebsd.local:8686") {
                        endpoint = "http://ravebsd.local:8686"
                        viewModel.onRavebsdEndpointChanged(endpoint)
                    }
                    PresetChip("🧪 ravebsd.test:8686") {
                        endpoint = "http://ravebsd.test:8686"
                        viewModel.onRavebsdEndpointChanged(endpoint)
                    }
                    PresetChip("💻 127.0.0.1:8686") {
                        endpoint = "http://127.0.0.1:8686"
                        viewModel.onRavebsdEndpointChanged(endpoint)
                    }
                }
            }

            // API Key Text Field
            OutlinedTextField(
                value = apiKey,
                onValueChange = {
                    apiKey = it
                    viewModel.onRavebsdApiKeyChanged(it)
                },
                label = { Text("API Key (X-API-Key)", style = MaterialTheme.typography.labelMedium) },
                leadingIcon = {
                    Icon(Icons.Default.Key, contentDescription = null, tint = BookPlayerTheme.colors.accentPrimary, modifier = Modifier.size(18.dp))
                },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { showApiKey = !showApiKey }) {
                            Icon(
                                imageVector = if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showApiKey) "Hide API key" else "Show API key",
                                tint = BookPlayerTheme.colors.textMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(onClick = {
                            clipboardManager.getText()?.text?.let { text ->
                                if (text.isNotBlank()) {
                                    apiKey = text.trim()
                                    viewModel.onRavebsdApiKeyChanged(apiKey)
                                }
                            }
                        }) {
                            Icon(
                                imageVector = Icons.Default.ContentPaste,
                                contentDescription = "Paste Key",
                                tint = BookPlayerTheme.colors.textMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                },
                visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = BookPlayerTheme.colors.accentPrimary,
                    unfocusedBorderColor = BookPlayerTheme.colors.borderColor
                ),
                modifier = Modifier.fillMaxWidth()
            )

            // API Key Helper text
            if (apiKey.isBlank()) {
                Text(
                    text = "No key configured yet — generate one in RaveBSD → Access tab.",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFF59E0B)
                )
            }

            // Connection Test & Action Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { viewModel.testRavebsdConnection(endpoint, apiKey) },
                    enabled = uiState.ravebsdTestResult.status != TestStatus.TESTING,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.16f),
                        contentColor = BookPlayerTheme.colors.accentPrimary
                    ),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    if (uiState.ravebsdTestResult.status == TestStatus.TESTING) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = BookPlayerTheme.colors.accentPrimary
                        )
                    } else {
                        Icon(Icons.Default.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Test Connection",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (uiState.ravebsdTestResult.message.isNotBlank()) {
                    Text(
                        text = uiState.ravebsdTestResult.message,
                        style = MaterialTheme.typography.labelSmall,
                        color = when (uiState.ravebsdTestResult.status) {
                            TestStatus.SUCCESS -> BookPlayerTheme.colors.statusSuccess
                            TestStatus.WARNING -> Color(0xFFF59E0B)
                            TestStatus.ERROR -> BookPlayerTheme.colors.statusError
                            else -> BookPlayerTheme.colors.textMuted
                        },
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }

            // Subtle Footer Tips
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Fallback: ${RavebsdPlugin.FALLBACK_ENDPOINT} · Admin: ${RavebsdPlugin.ADMIN_URL}",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = BookPlayerTheme.colors.textMuted
                )
                Text(
                    text = "Plain HTTP is permitted for *.local, *.test and loopback (10.0.2.2 / 127.0.0.1).",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = BookPlayerTheme.colors.textMuted.copy(alpha = 0.8f)
                )
            }
        }
    }
}

/**
 * Modernized Pairing Card for Kestrel Audio Streaming Server.
 */
@Composable
private fun KestrelPairingCard(
    viewModel: SettingsViewModel,
    uiState: SettingsUiState,
    modifier: Modifier = Modifier
) {
    val clipboardManager = LocalClipboardManager.current
    var endpoint by remember(uiState.kestrelEndpoint) { mutableStateOf(uiState.kestrelEndpoint) }
    var apiKey by remember(uiState.kestrelApiKey) { mutableStateOf(uiState.kestrelApiKey) }
    var showApiKey by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.05f),
        border = BorderStroke(1.dp, BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.22f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Header Row: Title & Connection Status Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.CloudQueue,
                        contentDescription = null,
                        tint = BookPlayerTheme.colors.accentPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Kestrel Server Pairing",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                }
                StatusPill(status = uiState.kestrelTestResult.status)
            }

            Text(
                text = "Point to your personal Kestrel audio server for remote streaming, track synchronization, and multi-track audiobooks.",
                style = MaterialTheme.typography.bodySmall,
                color = BookPlayerTheme.colors.textMuted
            )

            // Endpoint Text Field
            OutlinedTextField(
                value = endpoint,
                onValueChange = {
                    endpoint = it
                    viewModel.onKestrelEndpointChanged(it)
                },
                label = { Text("Server Address", style = MaterialTheme.typography.labelMedium) },
                leadingIcon = {
                    Icon(Icons.Default.Link, contentDescription = null, tint = BookPlayerTheme.colors.accentPrimary, modifier = Modifier.size(18.dp))
                },
                trailingIcon = {
                    IconButton(onClick = {
                        clipboardManager.getText()?.text?.let { text ->
                            if (text.isNotBlank()) {
                                endpoint = text.trim()
                                viewModel.onKestrelEndpointChanged(endpoint)
                            }
                        }
                    }) {
                        Icon(
                            imageVector = Icons.Default.ContentPaste,
                            contentDescription = "Paste Address",
                            tint = BookPlayerTheme.colors.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = BookPlayerTheme.colors.accentPrimary,
                    unfocusedBorderColor = BookPlayerTheme.colors.borderColor
                ),
                modifier = Modifier.fillMaxWidth()
            )

            // Quick-Fill Presets Row
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Quick Presets:",
                    style = MaterialTheme.typography.labelSmall,
                    color = BookPlayerTheme.colors.textMuted
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PresetChip("🌐 LAN (192.168.1.170:8000)") {
                        endpoint = "http://192.168.1.170:8000"
                        viewModel.onKestrelEndpointChanged(endpoint)
                    }
                    PresetChip("📱 Emulator (10.0.2.2:8000)") {
                        endpoint = "http://10.0.2.2:8000"
                        viewModel.onKestrelEndpointChanged(endpoint)
                    }
                    PresetChip("⚡ Local VM (192.168.122.100:8484)") {
                        endpoint = "http://192.168.122.100:8484"
                        viewModel.onKestrelEndpointChanged(endpoint)
                    }
                    PresetChip("📱 Emulator (10.0.2.2:8484)") {
                        endpoint = "http://10.0.2.2:8484"
                        viewModel.onKestrelEndpointChanged(endpoint)
                    }
                    PresetChip("💻 127.0.0.1:8484") {
                        endpoint = "http://127.0.0.1:8484"
                        viewModel.onKestrelEndpointChanged(endpoint)
                    }
                }
            }

            // API Key / Auth Token Text Field
            OutlinedTextField(
                value = apiKey,
                onValueChange = {
                    apiKey = it
                    viewModel.onKestrelApiKeyChanged(it)
                },
                label = { Text("Auth Token (Bearer Token)", style = MaterialTheme.typography.labelMedium) },
                leadingIcon = {
                    Icon(Icons.Default.Key, contentDescription = null, tint = BookPlayerTheme.colors.accentPrimary, modifier = Modifier.size(18.dp))
                },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { showApiKey = !showApiKey }) {
                            Icon(
                                imageVector = if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showApiKey) "Hide token" else "Show token",
                                tint = BookPlayerTheme.colors.textMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(onClick = {
                            clipboardManager.getText()?.text?.let { text ->
                                if (text.isNotBlank()) {
                                    apiKey = text.trim()
                                    viewModel.onKestrelApiKeyChanged(apiKey)
                                }
                            }
                        }) {
                            Icon(
                                imageVector = Icons.Default.ContentPaste,
                                contentDescription = "Paste Token",
                                tint = BookPlayerTheme.colors.textMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                },
                visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = BookPlayerTheme.colors.accentPrimary,
                    unfocusedBorderColor = BookPlayerTheme.colors.borderColor
                ),
                modifier = Modifier.fillMaxWidth()
            )

            // API Key Helper text
            if (apiKey.isBlank()) {
                Text(
                    text = "No auth token configured — leave blank if your Kestrel instance allows public streaming.",
                    style = MaterialTheme.typography.labelSmall,
                    color = BookPlayerTheme.colors.textMuted
                )
            }

            // Connection Test & Action Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { viewModel.testKestrelConnection(endpoint, apiKey) },
                    enabled = uiState.kestrelTestResult.status != TestStatus.TESTING,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.16f),
                        contentColor = BookPlayerTheme.colors.accentPrimary
                    ),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    if (uiState.kestrelTestResult.status == TestStatus.TESTING) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = BookPlayerTheme.colors.accentPrimary
                        )
                    } else {
                        Icon(Icons.Default.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Test Connection",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (uiState.kestrelTestResult.message.isNotBlank()) {
                    Text(
                        text = uiState.kestrelTestResult.message,
                        style = MaterialTheme.typography.labelSmall,
                        color = when (uiState.kestrelTestResult.status) {
                            TestStatus.SUCCESS -> BookPlayerTheme.colors.statusSuccess
                            TestStatus.WARNING -> Color(0xFFF59E0B)
                            TestStatus.ERROR -> BookPlayerTheme.colors.statusError
                            else -> BookPlayerTheme.colors.textMuted
                        },
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }

            // Subtle Footer Tips
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Stateless streaming · HTTP 206 Partial Content · Progress saved in local SQLite",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = BookPlayerTheme.colors.textMuted
                )
                Text(
                    text = "Plain HTTP permitted for LAN (192.168.*.*) and loopback (10.0.2.2 / 127.0.0.1).",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = BookPlayerTheme.colors.textMuted.copy(alpha = 0.8f)
                )
            }
        }
    }
}

/**
 * Modernized Pairing Card for Local Companion Bridge.
 */
@Composable
private fun BridgePairingCard(
    viewModel: SettingsViewModel,
    uiState: SettingsUiState,
    modifier: Modifier = Modifier
) {
    val clipboardManager = LocalClipboardManager.current
    var endpoint by remember(uiState.bridgeEndpoint) { mutableStateOf(uiState.bridgeEndpoint) }
    var apiKey by remember(uiState.bridgeApiKey) { mutableStateOf(uiState.bridgeApiKey) }
    var showApiKey by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.05f),
        border = BorderStroke(1.dp, BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.22f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Header Row: Title & Status Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Hub,
                        contentDescription = null,
                        tint = BookPlayerTheme.colors.accentPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Local Bridge Pairing",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                }
                StatusPill(status = uiState.bridgeTestResult.status)
            }

            Text(
                text = "Pairs the companion bridge daemon for off-Play tools (Ghost Downloader, Telegram/Audible library import).",
                style = MaterialTheme.typography.bodySmall,
                color = BookPlayerTheme.colors.textMuted
            )

            // Bridge Address Text Field
            OutlinedTextField(
                value = endpoint,
                onValueChange = {
                    endpoint = it
                    viewModel.onBridgeEndpointChanged(it)
                },
                label = { Text("Bridge Address", style = MaterialTheme.typography.labelMedium) },
                leadingIcon = {
                    Icon(Icons.Default.Link, contentDescription = null, tint = BookPlayerTheme.colors.accentPrimary, modifier = Modifier.size(18.dp))
                },
                trailingIcon = {
                    IconButton(onClick = {
                        clipboardManager.getText()?.text?.let { text ->
                            if (text.isNotBlank()) {
                                endpoint = text.trim()
                                viewModel.onBridgeEndpointChanged(endpoint)
                            }
                        }
                    }) {
                        Icon(
                            imageVector = Icons.Default.ContentPaste,
                            contentDescription = "Paste Address",
                            tint = BookPlayerTheme.colors.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = BookPlayerTheme.colors.accentPrimary,
                    unfocusedBorderColor = BookPlayerTheme.colors.borderColor
                ),
                modifier = Modifier.fillMaxWidth()
            )

            // Quick-Fill Presets Row
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Quick Presets:",
                    style = MaterialTheme.typography.labelSmall,
                    color = BookPlayerTheme.colors.textMuted
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PresetChip("⚡ 10.0.2.2:8099 (GHD Bridge)") {
                        endpoint = "http://10.0.2.2:8099"
                        viewModel.onBridgeEndpointChanged(endpoint)
                    }
                    PresetChip("🔌 127.0.0.1:8080 (Localhost)") {
                        endpoint = "http://127.0.0.1:8080"
                        viewModel.onBridgeEndpointChanged(endpoint)
                    }
                    PresetChip("📱 10.0.2.2:8080 (Emulator)") {
                        endpoint = "http://10.0.2.2:8080"
                        viewModel.onBridgeEndpointChanged(endpoint)
                    }
                }
            }

            // Bridge Token / API Key Text Field
            OutlinedTextField(
                value = apiKey,
                onValueChange = {
                    apiKey = it
                    viewModel.onBridgeApiKeyChanged(it)
                },
                label = { Text("Bearer Token / API Key", style = MaterialTheme.typography.labelMedium) },
                leadingIcon = {
                    Icon(Icons.Default.Key, contentDescription = null, tint = BookPlayerTheme.colors.accentPrimary, modifier = Modifier.size(18.dp))
                },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { showApiKey = !showApiKey }) {
                            Icon(
                                imageVector = if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showApiKey) "Hide Token" else "Show Token",
                                tint = BookPlayerTheme.colors.textMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(onClick = {
                            clipboardManager.getText()?.text?.let { text ->
                                if (text.isNotBlank()) {
                                    apiKey = text.trim()
                                    viewModel.onBridgeApiKeyChanged(apiKey)
                                }
                            }
                        }) {
                            Icon(
                                imageVector = Icons.Default.ContentPaste,
                                contentDescription = "Paste Token",
                                tint = BookPlayerTheme.colors.textMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                },
                visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = BookPlayerTheme.colors.accentPrimary,
                    unfocusedBorderColor = BookPlayerTheme.colors.borderColor
                ),
                modifier = Modifier.fillMaxWidth()
            )

            // Connection Test & Action Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { viewModel.testBridgeConnection(endpoint, apiKey) },
                    enabled = uiState.bridgeTestResult.status != TestStatus.TESTING,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.16f),
                        contentColor = BookPlayerTheme.colors.accentPrimary
                    ),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    if (uiState.bridgeTestResult.status == TestStatus.TESTING) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = BookPlayerTheme.colors.accentPrimary
                        )
                    } else {
                        Icon(Icons.Default.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Test Connection",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (uiState.bridgeTestResult.message.isNotBlank()) {
                    Text(
                        text = uiState.bridgeTestResult.message,
                        style = MaterialTheme.typography.labelSmall,
                        color = when (uiState.bridgeTestResult.status) {
                            TestStatus.SUCCESS -> BookPlayerTheme.colors.statusSuccess
                            TestStatus.WARNING -> Color(0xFFF59E0B)
                            TestStatus.ERROR -> BookPlayerTheme.colors.statusError
                            else -> BookPlayerTheme.colors.textMuted
                        },
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }

            Text(
                text = "Secure local connection: token is used only for authorization on loopback.",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = BookPlayerTheme.colors.textMuted.copy(alpha = 0.8f)
            )
        }
    }
}

/**
 * Status Pill with live color state.
 */
@Composable
private fun StatusPill(
    status: TestStatus,
    modifier: Modifier = Modifier
) {
    val (bgColor, textColor, icon) = when (status) {
        TestStatus.IDLE -> Triple(
            BookPlayerTheme.colors.bgCard.copy(alpha = 0.5f),
            BookPlayerTheme.colors.textMuted,
            Icons.Default.CloudQueue
        )
        TestStatus.TESTING -> Triple(
            BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.14f),
            BookPlayerTheme.colors.accentPrimary,
            null
        )
        TestStatus.SUCCESS -> Triple(
            BookPlayerTheme.colors.statusSuccess.copy(alpha = 0.15f),
            BookPlayerTheme.colors.statusSuccess,
            Icons.Default.CheckCircle
        )
        TestStatus.WARNING -> Triple(
            Color(0xFFF59E0B).copy(alpha = 0.15f),
            Color(0xFFF59E0B),
            Icons.Default.Warning
        )
        TestStatus.ERROR -> Triple(
            BookPlayerTheme.colors.statusError.copy(alpha = 0.15f),
            BookPlayerTheme.colors.statusError,
            Icons.Default.Error
        )
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(9999.dp))
            .background(bgColor)
            .border(0.75.dp, textColor.copy(alpha = 0.35f), RoundedCornerShape(9999.dp))
            .padding(horizontal = 9.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (status == TestStatus.TESTING) {
            CircularProgressIndicator(
                modifier = Modifier.size(10.dp),
                strokeWidth = 1.5.dp,
                color = textColor
            )
        } else if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = textColor,
                modifier = Modifier.size(12.dp)
            )
        }
        Text(
            text = when (status) {
                TestStatus.IDLE -> "Not Tested"
                TestStatus.TESTING -> "Connecting..."
                TestStatus.SUCCESS -> "Connected"
                TestStatus.WARNING -> "Check Auth"
                TestStatus.ERROR -> "Offline"
            },
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            fontWeight = FontWeight.SemiBold,
            color = textColor
        )
    }
}

/**
 * Quick Preset Chip.
 */
@Composable
private fun PresetChip(
    label: String,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Surface(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            onClick()
        },
        shape = RoundedCornerShape(8.dp),
        color = BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.08f),
        border = BorderStroke(0.75.dp, BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.25f))
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            fontWeight = FontWeight.Medium,
            color = BookPlayerTheme.colors.accentPrimary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

private data class PluginVisual(
    val icon: ImageVector,
    val tag: String
)

private fun getPluginVisual(pluginId: String): PluginVisual = when (pluginId) {
    DiscoveryKeys.PLUGIN_LIBEX -> PluginVisual(Icons.Default.AutoStories, "Audible API")
    DiscoveryKeys.PLUGIN_OPEN_LIBRARY -> PluginVisual(Icons.Default.AccountBalance, "Open Metadata")
    DiscoveryKeys.PLUGIN_GUTENDEX -> PluginVisual(Icons.Default.MenuBook, "Gutenberg")
    DiscoveryKeys.PLUGIN_LIBRIVOX -> PluginVisual(Icons.Default.RecordVoiceOver, "Free Audio")
    DiscoveryKeys.PLUGIN_ARCHIVE_ORG -> PluginVisual(Icons.Default.Public, "Archive Vault")
    DiscoveryKeys.PLUGIN_RAVEBSD -> PluginVisual(Icons.Default.Dns, "Self-Hosted")
    DiscoveryKeys.PLUGIN_KESTREL -> PluginVisual(Icons.Default.CloudQueue, "Streamer")
    DiscoveryKeys.PLUGIN_BRIDGE -> PluginVisual(Icons.Default.Hub, "Companion")
    else -> PluginVisual(Icons.Default.Extension, "Plugin")
}
