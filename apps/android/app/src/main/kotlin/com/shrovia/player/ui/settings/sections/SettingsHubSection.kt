package com.shrovia.player.ui.settings.sections

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Headset
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shrovia.player.ui.components.GlassCard
import com.shrovia.player.ui.components.ShroviaLogo
import com.shrovia.player.ui.settings.AboutSecret
import com.shrovia.player.ui.settings.SECRET_SEARCH_WORDS
import com.shrovia.player.ui.settings.ShroviaRelease
import com.shrovia.player.ui.theme.ShroviaTheme

private data class SearchEntry(
    val destination: SettingsDestination,
    val sectionLabel: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector
)

@Composable
internal fun SettingsHub(
    themeName: String,
    playbackSummary: String,
    audioSummary: String,
    pluginsSubtitle: String = "Connect your self-hosted server",
    onNavigate: (SettingsDestination) -> Unit,
    onSecretFound: (String) -> Unit = {}
) {
    var searchQuery by remember { mutableStateOf("") }
    var hubTrustTaps by remember { mutableIntStateOf(0) }
    val scrollState = rememberScrollState()
    val secretWordHit = searchQuery.trim().lowercase() in SECRET_SEARCH_WORDS
    LaunchedEffect(secretWordHit, searchQuery) {
        if (secretWordHit) onSecretFound(AboutSecret.SECRET_WORD.id)
    }

    fun matches(title: String, subtitle: String): Boolean {
        if (searchQuery.isBlank()) return true
        val q = searchQuery.trim().lowercase()
        return title.lowercase().contains(q) || subtitle.lowercase().contains(q)
    }

    val index = remember {
    listOf(
        SearchEntry(SettingsDestination.Appearance, "Appearance", "Theme", "Choose theme", Icons.Default.Palette),
        SearchEntry(SettingsDestination.Playback, "Playback", "Playback Speed", "Default speed", Icons.Default.Speed),
        SearchEntry(SettingsDestination.Playback, "Playback", "Smart Rewind", "Rewind on resume", Icons.Default.Replay),
        SearchEntry(SettingsDestination.Playback, "Playback", "Chapter Marks", "Show chapter dividers", Icons.Default.Bookmarks),
        SearchEntry(SettingsDestination.Library, "Library & Storage", "Local Folders", "Scan device folders", Icons.Default.FolderOpen),
        SearchEntry(SettingsDestination.Library, "Library & Storage", "Fix Book Files", "Repair M4B chapters & tags", Icons.Default.Build),
        SearchEntry(SettingsDestination.Library, "Library & Storage", "Clean Up Library", "Remove missing entries", Icons.Default.Delete),
        SearchEntry(SettingsDestination.Library, "Library & Storage", "Statistics", "Hours & finished books", Icons.Default.BarChart),
        SearchEntry(SettingsDestination.Library, "Library & Storage", "Backup", "Export backup (.json)", Icons.Default.Save),
        SearchEntry(SettingsDestination.Library, "Library & Storage", "Restore & Legacy Import", "Backup .json, bookplayer.sqlite, archive.jsonl", Icons.Default.Restore),
        SearchEntry(SettingsDestination.Library, "Library & Storage", "Offline Storage", "Manage downloaded books & sizes", Icons.Default.CloudDone),
        SearchEntry(SettingsDestination.Audio, "Audio", "Equalizer", "Audio presets", Icons.Default.Equalizer),
        SearchEntry(SettingsDestination.Audio, "Audio", "Audio Enhancements", "Loudness & clarity", Icons.Default.Tune),
        SearchEntry(SettingsDestination.Audio, "Audio", "Skip Silence", "Trim quiet pauses", Icons.Default.FastForward),
        SearchEntry(SettingsDestination.Audio, "Audio", "Headphone Controls", "Button click actions", Icons.Default.Headset),
        SearchEntry(SettingsDestination.Plugins, "Kestrel Server", "Kestrel Server", "Streaming URL & sync", Icons.Default.CloudQueue),
        SearchEntry(SettingsDestination.Preferences, "About & Help", "Preferences", "Language & notifications", Icons.Default.Settings),
        SearchEntry(SettingsDestination.AboutHelp, "About & Help", "Privacy", "Data handling", Icons.Default.PrivacyTip),
        SearchEntry(SettingsDestination.About, "About & Help", "About Shrovia", "Version ${ShroviaRelease.VERSION_LABEL}", Icons.Default.Info)
    ) }
    // Single source list: hub index and hub chrome both derive from it.
    val chromeByDest = index.associateBy { it.destination }
    val results = index.filter { matches(it.title, it.subtitle) }
    val isSearching = searchQuery.isNotBlank()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = ShroviaTheme.spacing.medium)
            .verticalScroll(scrollState)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ShroviaTheme.spacing.small)
                .padding(top = ShroviaTheme.spacing.xlarge, bottom = ShroviaTheme.spacing.medium)
        ) {
            Text(text = "Settings", style = ShroviaTheme.typography.serifHeader, color = ShroviaTheme.colors.textPrimary)
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = "Tune your listening space", style = MaterialTheme.typography.bodyMedium, color = ShroviaTheme.colors.textMuted)
        }

        val isLight = ShroviaTheme.colors.isLightTheme
        val searchContainerBg = if (isLight) Color(0xFFFBF8F3) else ShroviaTheme.colors.bgSurface
        val searchBorder = BorderStroke(
            width = 1.25.dp,
            brush = Brush.verticalGradient(
                listOf(
                    if (isLight) Color.White.copy(alpha = 0.90f) else Color.White.copy(alpha = 0.22f),
                    if (isLight) Color.Black.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.40f)
                )
            )
        )
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ShroviaTheme.spacing.small)
                .shadow(
                    elevation = 3.dp,
                    shape = RoundedCornerShape(18.dp),
                    ambientColor = if (isLight) Color.Black.copy(alpha = 0.04f) else Color.Black.copy(alpha = 0.35f),
                    spotColor = if (isLight) Color.Black.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.55f)
                ),
            shape = RoundedCornerShape(18.dp),
            color = searchContainerBg,
            border = searchBorder
        ) {
            TextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = {
                    Text(
                        "Search settings…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ShroviaTheme.colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(Icons.Default.Search, contentDescription = null, tint = ShroviaTheme.colors.textMuted, modifier = Modifier.size(20.dp))
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search", tint = ShroviaTheme.colors.textMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                },
                singleLine = true,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedTextColor = ShroviaTheme.colors.textPrimary,
                    unfocusedTextColor = ShroviaTheme.colors.textPrimary,
                    cursorColor = ShroviaTheme.colors.accentPrimary
                )
            )
        }

        Spacer(modifier = Modifier.height(ShroviaTheme.spacing.large))

        if (isSearching) {
            if (secretWordHit) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "\uD83D\uDC41 You whispered “$searchQuery”",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = ShroviaTheme.colors.accentSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "The search box pretends it heard nothing. The ledger knows better — check About.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ShroviaTheme.colors.textMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else if (results.isEmpty()) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Default.Search, contentDescription = null, tint = ShroviaTheme.colors.textMuted, modifier = Modifier.size(28.dp))
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("No settings match “$searchQuery”", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = ShroviaTheme.colors.textPrimary)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("Try “audio”, “library”, “backup” or clear the search.", style = MaterialTheme.typography.bodySmall, color = ShroviaTheme.colors.textMuted)
                    }
                }
            } else {
                var lastSection = ""
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = ShroviaTheme.spacing.large)) {
                        var firstRow = true
                        results.forEach { entry ->
                            if (entry.sectionLabel != lastSection) {
                                if (!firstRow) SettingsDivider()
                                firstRow = false
                                lastSection = entry.sectionLabel
                                Text(
                                    text = entry.sectionLabel.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp,
                                    color = ShroviaTheme.colors.textMuted,
                                    modifier = Modifier.padding(top = 12.dp, bottom = 2.dp)
                                )
                            } else {
                                SettingsDivider()
                            }
                            SettingsItem(
                                title = entry.title,
                                subtitle = entry.subtitle,
                                icon = entry.icon,
                                onClick = { onNavigate(entry.destination) }
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(150.dp))
        } else {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = ShroviaTheme.spacing.large)) {
                    SettingsItem("Kestrel Server", pluginsSubtitle, chromeByDest[SettingsDestination.Plugins]!!.icon, onClick = { onNavigate(SettingsDestination.Plugins) })
                    SettingsDivider()
                    SettingsItem("Playback", "Speed, rewind · $playbackSummary", chromeByDest[SettingsDestination.Playback]!!.icon, onClick = { onNavigate(SettingsDestination.Playback) })
                    SettingsDivider()
                    SettingsItem("Audio", audioSummary, chromeByDest[SettingsDestination.Audio]!!.icon, onClick = { onNavigate(SettingsDestination.Audio) })
                    SettingsDivider()
                    SettingsItem("Appearance", "Theme · $themeName", chromeByDest[SettingsDestination.Appearance]!!.icon, onClick = { onNavigate(SettingsDestination.Appearance) })
                    SettingsDivider()
                    SettingsItem("Library & Storage", "Folders, stats, backup", chromeByDest[SettingsDestination.Library]!!.icon, onClick = { onNavigate(SettingsDestination.Library) })
                    SettingsDivider()
                    SettingsItem("About & Help", "Version ${ShroviaRelease.VERSION_LABEL}", chromeByDest[SettingsDestination.AboutHelp]!!.icon, onClick = { onNavigate(SettingsDestination.AboutHelp) })
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth().padding(top = ShroviaTheme.spacing.large, bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                ShroviaLogo(size = 36.dp)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.clickable {
                        hubTrustTaps++
                        if (hubTrustTaps >= 5) onSecretFound(AboutSecret.TRUST_FALL.id)
                    }
                ) {
                    Icon(Icons.Default.Shield, contentDescription = null, tint = ShroviaTheme.colors.textMuted, modifier = Modifier.size(14.dp))
                    Text("No accounts · No telemetry · Local & Kestrel", style = MaterialTheme.typography.bodySmall, color = ShroviaTheme.colors.textMuted)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text("Shrovia · Version ${ShroviaRelease.VERSION_LABEL}", style = MaterialTheme.typography.labelSmall, color = ShroviaTheme.colors.textMuted)
            }

            Spacer(modifier = Modifier.height(150.dp))
        }
    }
}
