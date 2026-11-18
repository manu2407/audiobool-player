package com.book.player.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.book.player.discovery.DiscoveryKeys
import com.book.player.discovery.DiscoveryPlugins
import com.book.player.discovery.plugins.RavebsdPlugin
import com.book.player.ui.components.GlassCard
import com.book.player.ui.components.TactileSwitch
import com.book.player.ui.theme.BookPlayerTheme

/**
 * Clean-V0 API Plugins screen.
 *
 * - All sources OFF by default (fresh install → Discover hidden).
 * - Enabling any source flips the master flag and reveals Discover.
 * - Bridge row pairs via endpoint + API key (loopback only in V0;
 *   no network call is made yet — pairing validation lands with BridgeClient).
 * - No grey-area sources are listed, documented, or referenced here.
 */
@Composable
fun PluginsScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    var bridgeEndpoint by remember(uiState.bridgeEndpoint) { mutableStateOf(uiState.bridgeEndpoint) }
    var bridgeApiKey by remember { mutableStateOf("") }
    var ravebsdEndpoint by remember(uiState.ravebsdEndpoint) { mutableStateOf(uiState.ravebsdEndpoint) }
    var ravebsdApiKey by remember(uiState.ravebsdApiKey) { mutableStateOf(uiState.ravebsdApiKey) }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.large)) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.padding(BookPlayerTheme.spacing.large),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Shield,
                    contentDescription = null,
                    tint = BookPlayerTheme.colors.accentPrimary
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "Offline by default. Network is used only for sources you enable here — nothing phones home on its own.",
                    style = MaterialTheme.typography.bodySmall,
                    color = BookPlayerTheme.colors.textMuted
                )
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large, vertical = 4.dp)) {
                DiscoveryPlugins.CLEAN.forEach { plugin ->
                    val enabled = plugin.id in uiState.enabledPluginIds
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (plugin.needsPairing) Icons.Default.Extension else Icons.Default.CloudOff,
                            contentDescription = null,
                            tint = BookPlayerTheme.colors.accentPrimary
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = plugin.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = BookPlayerTheme.colors.textPrimary
                            )
                            Text(
                                text = plugin.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = BookPlayerTheme.colors.textMuted
                            )
                        }
                        TactileSwitch(
                            checked = enabled,
                            onCheckedChange = { viewModel.onPluginToggled(plugin.id, it) }
                        )
                    }
                }
            }
        }

        // RaveBSD pairing: address + X-API-Key for the self-hosted audiobook API.
        // Both values are stored on-device so Discover searches keep working after a restart.
        if (DiscoveryKeys.PLUGIN_RAVEBSD in uiState.enabledPluginIds) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(BookPlayerTheme.spacing.large)) {
                    Text(
                        text = "RaveBSD pairing",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Point this at your own RaveBSD server. The key is sent as X-API-Key to /api/v1/search.",
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPlayerTheme.colors.textMuted
                    )
                    if (ravebsdApiKey.isBlank()) {
                        Text(
                            text = "No key set yet — create one in RaveBSD → Access, then paste it below.",
                            style = MaterialTheme.typography.labelSmall,
                            color = BookPlayerTheme.colors.statusError,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = ravebsdEndpoint,
                        onValueChange = {
                            ravebsdEndpoint = it
                            viewModel.onRavebsdEndpointChanged(it)
                        },
                        label = { Text("Server address (e.g. ${RavebsdPlugin.DEFAULT_ENDPOINT})") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = ravebsdApiKey,
                        onValueChange = {
                            ravebsdApiKey = it
                            viewModel.onRavebsdApiKeyChanged(it)
                        },
                        label = { Text("API key (from RaveBSD → Access)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Fallback: ${RavebsdPlugin.FALLBACK_ENDPOINT} · Admin: ${RavebsdPlugin.ADMIN_URL}",
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPlayerTheme.colors.textMuted
                    )
                    Text(
                        text = "Plain HTTP works for *.local, *.test and loopback addresses. For a LAN IP, use HTTPS (or add the host to network_security_config.xml and rebuild).",
                        style = MaterialTheme.typography.labelSmall,
                        color = BookPlayerTheme.colors.textMuted,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }

        // Bridge pairing (V0: persist endpoint locally; key kept in memory only,
        // validation + secure storage land with BridgeClient in the next PR).
        if (DiscoveryKeys.PLUGIN_BRIDGE in uiState.enabledPluginIds) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(BookPlayerTheme.spacing.large)) {
                    Text(
                        text = "Bridge pairing",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Install the open-source Bridge from GitHub (never from Play), then paste its address and API key. Loopback only.",
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPlayerTheme.colors.textMuted
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = bridgeEndpoint,
                        onValueChange = {
                            bridgeEndpoint = it
                            viewModel.onBridgeEndpointChanged(it)
                        },
                        label = { Text("Bridge address (e.g. http://127.0.0.1:8080)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = bridgeApiKey,
                        onValueChange = { bridgeApiKey = it },
                        label = { Text("API key (shown once in the Bridge app)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = BookPlayerTheme.colors.statusSuccess
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Pairing check runs against loopback only in the next update.",
                            style = MaterialTheme.typography.bodySmall,
                            color = BookPlayerTheme.colors.textMuted
                        )
                    }
                }
            }
        }
    }
}
