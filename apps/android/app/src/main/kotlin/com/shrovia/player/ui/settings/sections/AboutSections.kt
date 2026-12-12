package com.shrovia.player.ui.settings.sections

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.shrovia.player.ui.components.GlassCard
import com.shrovia.player.ui.components.ShroviaLogo
import com.shrovia.player.ui.settings.AboutSecret
import com.shrovia.player.ui.settings.SettingsViewModel
import com.shrovia.player.ui.settings.ShroviaRelease
import com.shrovia.player.ui.theme.ShroviaTheme

@Composable
internal fun AboutHelpSection(
    viewModel: SettingsViewModel,
    onReplayOnboarding: () -> Unit,
    onNavigate: (SettingsDestination) -> Unit,
    onShowPrivacy: () -> Unit,
    onBack: () -> Unit
) {
    var aboutTrustTaps by remember { mutableIntStateOf(0) }
    SubScreen(
        title = "About & Help",
        subtitle = "About, privacy & policies",
        onBack = onBack
    ) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = ShroviaTheme.spacing.large)) {
                SettingsItem("App Walkthrough", "Replay the 4-step guide", Icons.Default.AutoAwesome, onClick = onReplayOnboarding)
                SettingsDivider()
                SettingsItem(
                    title = "Check for Updates",
                    subtitle = "Check Kestrel server for new APK",
                    icon = Icons.Default.SystemUpdate,
                    onClick = { viewModel.checkForAppUpdate(ShroviaRelease.VERSION_CODE, manual = true) }
                )
                SettingsDivider()
                SettingsItem("Preferences", "Language, notifications, updates", Icons.Default.Settings, onClick = { onNavigate(SettingsDestination.Preferences) })
                SettingsDivider()
                SettingsItem("Privacy", "Local-first policy and data handling", Icons.Default.PrivacyTip, onClick = onShowPrivacy)
                SettingsDivider()
                SettingsItem("About Shrovia", "Version ${ShroviaRelease.VERSION_LABEL} — explorers welcome", Icons.Default.Info, onClick = { onNavigate(SettingsDestination.About) })
            }
        }
        Spacer(modifier = Modifier.height(ShroviaTheme.spacing.large))
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ShroviaLogo(size = 36.dp)
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.clickable {
                    aboutTrustTaps++
                    if (aboutTrustTaps >= 5) viewModel.markSecretFound(AboutSecret.TRUST_FALL.id)
                }
            ) {
                Icon(Icons.Default.Shield, contentDescription = null, tint = ShroviaTheme.colors.textMuted, modifier = Modifier.size(14.dp))
                Text("No accounts · No telemetry · Local & Kestrel", style = MaterialTheme.typography.bodySmall, color = ShroviaTheme.colors.textMuted)
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text("Shrovia · Version ${ShroviaRelease.VERSION_LABEL}", style = MaterialTheme.typography.labelSmall, color = ShroviaTheme.colors.textMuted)
        }
    }
}

@Composable
internal fun PreferencesSection(
    viewModel: SettingsViewModel,
    onInfoDialog: (InfoMessage) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    fun openSystemSettings(intent: Intent, fallbackMessage: String) {
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            onInfoDialog(InfoMessage(title = "Preferences", message = fallbackMessage))
        }
    }
    SubScreen(
        title = "Preferences",
        subtitle = "Language, notifications, updates",
        onBack = onBack
    ) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = ShroviaTheme.spacing.large)) {
                SettingsItem(
                    title = "Language",
                    subtitle = "Follows your system language",
                    icon = Icons.Default.Language,
                    onClick = {
                        openSystemSettings(
                            Intent(Settings.ACTION_LOCALE_SETTINGS),
                            "Language follows your system language. Change it in Android Settings → System → Languages."
                        )
                    }
                )
                SettingsDivider()
                SettingsItem(
                    title = "Notifications",
                    subtitle = "Playback controls and recommendations",
                    icon = Icons.Default.Notifications,
                    onClick = {
                        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            }
                        } else {
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.parse("package:${context.packageName}")
                            }
                        }
                        openSystemSettings(
                            intent,
                            "Open Android Settings → Apps → Shrovia → Notifications to control playback controls."
                        )
                    }
                )
                SettingsDivider()
                SettingsItem(
                    title = "App updates",
                    subtitle = "Version ${ShroviaRelease.VERSION_NAME} · check for updates",
                    icon = Icons.Default.SystemUpdate,
                    onClick = { viewModel.checkForAppUpdate(ShroviaRelease.VERSION_CODE, manual = true) }
                )
            }
        }
    }
}
