package com.book.player.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.book.player.kestrel.KestrelKeys
import com.book.player.ui.components.TactileSwitch
import com.book.player.ui.theme.BookPlayerTheme

/**
 * Dedicated Kestrel Server configuration & sync screen.
 */
@Composable
fun KestrelServerScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val kestrelEnabled = KestrelKeys.PLUGIN_KESTREL in uiState.enabledPluginIds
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
                        color = BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.10f),
                        border = BorderStroke(1.dp, BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Save as Tailscale Shortcut",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = BookPlayerTheme.colors.accentPrimary,
                            textAlign = TextAlign.Center,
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
                    visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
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
