package com.book.player.ui.settings

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.book.player.playback.AudioEngine
import com.book.player.ui.components.BookPlayerBackground
import com.book.player.ui.components.GlassCard
import com.book.player.ui.components.SegmentItem
import com.book.player.ui.components.TactileBadge
import com.book.player.ui.components.TactileSegmentedPillRow
import com.book.player.ui.components.TactileSwitch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.book.player.ui.theme.BookPlayerTheme
import com.book.player.ui.theme.ThemePreset
import com.book.player.ui.theme.badge
import com.book.player.ui.theme.description
import com.book.player.ui.theme.displayName
import com.book.player.ui.theme.getThemeColors
import com.book.player.ui.theme.harmonyType
import com.book.player.ui.theme.isLight
import com.book.player.ui.theme.isFunky

private data class InfoMessage(val title: String, val message: String)

private fun formatDownloadBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) String.format("%.2f GB", mb / 1024.0) else String.format("%.1f MB", mb)
}

@Composable
private fun OfflineStorageCard(
    downloads: List<OfflineDownloadItem>,
    onRemoveBook: (String) -> Unit,
    onClearAll: () -> Unit
) {
    val totalBytes = downloads.sumOf { it.totalBytes }
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(BookPlayerTheme.spacing.large)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Offline Storage",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                    Text(
                        text = if (downloads.isEmpty()) {
                            "No downloaded books stored offline"
                        } else {
                            "${downloads.size} downloaded · ${formatDownloadBytes(totalBytes)} total"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPlayerTheme.colors.textMuted
                    )
                }
                if (downloads.isNotEmpty()) {
                    TextButton(onClick = onClearAll) {
                        Text(
                            text = "Clear All",
                            color = BookPlayerTheme.colors.accentSecondary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (downloads.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                downloads.forEachIndexed { idx, item ->
                    if (idx > 0) SettingsDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = BookPlayerTheme.colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = formatDownloadBytes(item.totalBytes),
                                style = MaterialTheme.typography.labelSmall,
                                color = BookPlayerTheme.colors.textMuted
                            )
                        }
                        IconButton(onClick = { onRemoveBook(item.bookId) }) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Delete offline download",
                                tint = BookPlayerTheme.colors.textMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Drill-down destinations inside Settings — hub first, like a real settings app. */
private sealed interface SettingsDestination {
    object Hub : SettingsDestination
    object Appearance : SettingsDestination
    object Playback : SettingsDestination
    object Library : SettingsDestination
    object Audio : SettingsDestination
    object Premium : SettingsDestination
    object AboutHelp : SettingsDestination
    object Preferences : SettingsDestination
    object About : SettingsDestination
    /** Clean-V0 API Plugins gate: enabling any source reveals Discover. */
    object Plugins : SettingsDestination
}

private data class SearchEntry(
    val destination: SettingsDestination,
    val sectionLabel: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector
)

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onFolderClick: () -> Unit = {},
    onRepairClick: () -> Unit = {},
    onEqualizerClick: () -> Unit = {},
    onEnhancementsClick: () -> Unit = {},
    onMediaButtonsClick: () -> Unit = {},
    onPaywallClick: () -> Unit = {},
    onDonateClick: () -> Unit = {},
    onWhyProClick: () -> Unit = {},
    onStatsClick: () -> Unit = {},
    onBackupClick: () -> Unit = {},
    onRestoreClick: () -> Unit = {},
    isProForAudio: Boolean = true,
    onShowChapterMarksChanged: ((Boolean) -> Unit)? = null,
    onSkipSilenceDefaultChanged: ((Boolean) -> Unit)? = null,
    booksForCleanup: List<com.book.player.model.BookSummary> = emptyList(),
    onCleanupRescan: () -> Unit = {},
    onOpenSleepTimer: () -> Unit = {},
    onOpenBookmarks: () -> Unit = {},
    onReplayOnboarding: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsState()
    val audioState by AudioEngine.state.collectAsState()
    var destination by remember { mutableStateOf<SettingsDestination>(SettingsDestination.Hub) }
    var showSmartRewindDialog by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showCleanupDialog by remember { mutableStateOf(false) }
    var cleanupReport by remember { mutableStateOf<CleanupReport?>(null) }
    var isAnalyzingCleanup by remember { mutableStateOf(false) }
    var infoDialog by remember { mutableStateOf<InfoMessage?>(null) }
    var aboutTrustTaps by remember { mutableIntStateOf(0) }
    val cleanupScope = rememberCoroutineScope()

    LaunchedEffect(uiState.updateStatusMessage) {
        uiState.updateStatusMessage?.let { msg ->
            infoDialog = InfoMessage(title = "App Updates", message = msg)
            viewModel.clearUpdateStatusMessage()
        }
    }

    LaunchedEffect(destination) {
        if (destination == SettingsDestination.Library) {
            viewModel.refreshOfflineDownloads()
        }
    }

    BackHandler(enabled = destination != SettingsDestination.Hub) {
        destination = SettingsDestination.Hub
    }

    val goHub = { destination = SettingsDestination.Hub }

    val rewindLabel = if (uiState.smartRewindMs == 0L) "Off" else "${uiState.smartRewindMs / 1000}s"
    val speedLabel = "${uiState.defaultSpeed}x"
    val eqValue = audioState.eqPreset.displayName
    val enhValue = if (audioState.loudnessEnabled || audioState.bassBoostEnabled) "On" else "Off"

    val privacyMessage = InfoMessage(
        title = "Privacy",
        message = "No accounts, no telemetry. Your library, playback positions, and bookmarks stay on your device and your Kestrel server."
    )

    BookPlayerBackground {
        when (destination) {
            SettingsDestination.Hub -> SettingsHub(
                themeName = uiState.themePreset.displayName,
                playbackSummary = "$speedLabel · $rewindLabel",
                audioSummary = "$eqValue · $enhValue",
                pluginsSubtitle = if (com.book.player.discovery.DiscoveryKeys.PLUGIN_KESTREL in uiState.enabledPluginIds) {
                    "Connected · ${uiState.kestrelEndpoint.removePrefix("http://").removePrefix("https://")}"
                } else {
                    "Connect your self-hosted server"
                },
                onNavigate = { destination = it },
                onSecretFound = { viewModel.markSecretFound(it) }
            )

            SettingsDestination.Plugins -> SubScreen(
                title = "Kestrel Server",
                subtitle = "Self-hosted audiobook streaming",
                onBack = goHub
            ) {
                KestrelServerScreen(viewModel = viewModel)
            }

            SettingsDestination.Appearance -> SubScreen(
                title = "Appearance",
                subtitle = "Themes for every mood",
                onBack = goHub
            ) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(BookPlayerTheme.spacing.large)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Theme",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = BookPlayerTheme.colors.textPrimary
                                )
                                Text(
                                    text = "Choose your preferred aesthetic",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = BookPlayerTheme.colors.textMuted,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            TactileBadge(
                                text = uiState.themePreset.displayName,
                                isAccent = true
                            )
                        }
                        var selectedCategory by remember { mutableStateOf("All") }
                        val categories = remember {
                            listOf(
                                SegmentItem("All", "All"),
                                SegmentItem("Dark", "Dark"),
                                SegmentItem("Light", "Light"),
                                SegmentItem("OLED", "OLED"),
                                SegmentItem("Funky", "Funky")
                            )
                        }
                        val filteredPresets = remember(selectedCategory) {
                            when (selectedCategory) {
                                "Dark" -> ThemePreset.entries.filter { !it.isLight && it != ThemePreset.OledBlack }
                                "Light" -> ThemePreset.entries.filter { it.isLight }
                                "OLED" -> ThemePreset.entries.filter { it == ThemePreset.OledBlack }
                                "Funky" -> ThemePreset.entries.filter { it.isFunky }
                                else -> ThemePreset.entries.toList()
                            }
                        }

                        Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.medium))

                        TactileSegmentedPillRow(
                            items = categories,
                            selectedItem = selectedCategory,
                            onItemSelected = { selectedCategory = it },
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.medium))
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            filteredPresets.chunked(2).forEach { row ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    row.forEach { preset ->
                                        ThemeCard(
                                            preset = preset,
                                            isSelected = preset == uiState.themePreset,
                                            onClick = { viewModel.onThemeChanged(preset) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (row.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.medium))
                        Text(
                            text = uiState.themePreset.harmonyType + " · " + uiState.themePreset.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = BookPlayerTheme.colors.textMuted,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            SettingsDestination.Playback -> SubScreen(
                title = "Playback",
                subtitle = "Speed, rewind & timers",
                onBack = goHub
            ) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)) {
                        SettingsItem(
                            title = "Playback Speed",
                            subtitle = "Default speed",
                            value = speedLabel,
                            icon = Icons.Default.Speed,
                            onClick = { showSpeedDialog = true }
                        )
                        val speedPillItems = remember {
                            listOf(1.0f, 1.25f, 1.5f, 1.75f, 2.0f).map {
                                SegmentItem(it, "${it}x")
                            }
                        }
                        TactileSegmentedPillRow(
                            items = speedPillItems,
                            selectedItem = uiState.defaultSpeed,
                            onItemSelected = { viewModel.onDefaultSpeedChanged(it) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 58.dp, bottom = 12.dp)
                        )
                        SettingsDivider()
                        SettingsItem(
                            title = "Smart Rewind",
                            subtitle = "Rewind on resume",
                            value = rewindLabel,
                            icon = Icons.Default.Replay,
                            onClick = { showSmartRewindDialog = true }
                        )
                        val rewindPillItems = remember {
                            listOf(
                                SegmentItem(0L, "Off"),
                                SegmentItem(5_000L, "5s"),
                                SegmentItem(10_000L, "10s"),
                                SegmentItem(15_000L, "15s"),
                                SegmentItem(30_000L, "30s")
                            )
                        }
                        TactileSegmentedPillRow(
                            items = rewindPillItems,
                            selectedItem = uiState.smartRewindMs,
                            onItemSelected = { viewModel.onSmartRewindChanged(it) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 58.dp, bottom = 12.dp)
                        )
                        SettingsDivider()
                        SettingsItem(
                            title = "Chapter Marks",
                            subtitle = "Show chapter dividers",
                            icon = Icons.Default.Bookmarks,
                            onClick = {
                                val next = !uiState.showChapterMarks
                                viewModel.onShowChapterMarksChanged(next)
                                onShowChapterMarksChanged?.invoke(next)
                            },
                            trailing = {
                                TactileSwitch(
                                    checked = uiState.showChapterMarks,
                                    onCheckedChange = {
                                        viewModel.onShowChapterMarksChanged(it)
                                        onShowChapterMarksChanged?.invoke(it)
                                    }
                                )
                            }
                        )
                    }
                }
            }

            SettingsDestination.Library -> SubScreen(
                title = "Library & Storage",
                subtitle = "Books, repairs & backups",
                onBack = goHub
            ) {
                var showDefaultTabDialog by remember { mutableStateOf(false) }
                val defaultTabLabel = when (uiState.defaultLibraryTab) {
                    "Local" -> "Local"
                    "Streaming", "Stream" -> "Stream"
                    "Favorites" -> "Favorites"
                    "InProgress" -> "In Progress"
                    "Finished" -> "Completed"
                    else -> "All"
                }
                if (showDefaultTabDialog) {
                    val tabOptions = listOf(
                        "All" to "All",
                        "Local" to "Local",
                        "Streaming" to "Stream",
                        "Favorites" to "Favorites",
                        "InProgress" to "In Progress",
                        "Finished" to "Completed"
                    )
                    AlertDialog(
                        onDismissRequest = { showDefaultTabDialog = false },
                        containerColor = BookPlayerTheme.colors.bgElevated,
                        title = {
                            Text(
                                text = "Default Library Tab",
                                style = MaterialTheme.typography.titleMedium,
                                color = BookPlayerTheme.colors.textPrimary
                            )
                        },
                        text = {
                            Column {
                                tabOptions.forEach { (key, label) ->
                                    val selected = uiState.defaultLibraryTab == key ||
                                        (key == "Streaming" && uiState.defaultLibraryTab == "Stream")
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                viewModel.onDefaultLibraryTabChanged(key)
                                                showDefaultTabDialog = false
                                            }
                                            .padding(vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = selected,
                                            onClick = {
                                                viewModel.onDefaultLibraryTabChanged(key)
                                                showDefaultTabDialog = false
                                            }
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = BookPlayerTheme.colors.textPrimary
                                        )
                                    }
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = { showDefaultTabDialog = false }) {
                                Text("Close", color = BookPlayerTheme.colors.accentPrimary)
                            }
                        }
                    )
                }

                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)) {
                        SettingsItem(
                            title = "Default Library Tab",
                            subtitle = "Opens on \"$defaultTabLabel\"",
                            icon = Icons.Default.GridView,
                            onClick = { showDefaultTabDialog = true }
                        )
                        SettingsDivider()
                        SettingsItem(
                            title = "Local Folders",
                            subtitle = "Scan device folders",
                            icon = Icons.Default.FolderOpen,
                            onClick = onFolderClick
                        )
                        SettingsDivider()
                        SettingsItem(
                            title = "Fix Book Files",
                            subtitle = "Repair M4B chapters & tags",
                            icon = Icons.Default.Build,
                            onClick = onRepairClick
                        )
                        SettingsDivider()
                        SettingsItem(
                            title = "Statistics",
                            subtitle = "Hours & finished books",
                            icon = Icons.Default.BarChart,
                            onClick = onStatsClick
                        )
                    }
                }
                Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.large))
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)) {
                        SettingsItem(
                            title = "Backup",
                            subtitle = "Export backup (.json)",
                            icon = Icons.Default.Save,
                            onClick = onBackupClick
                        )
                        SettingsDivider()
                        SettingsItem(
                            title = "Restore",
                            subtitle = "Import backup (.json)",
                            icon = Icons.Default.Restore,
                            onClick = onRestoreClick
                        )
                        SettingsDivider()
                        SettingsItem(
                            title = "Clean Up Library",
                            subtitle = "Remove missing entries",
                            icon = Icons.Default.Delete,
                            onClick = {
                                showCleanupDialog = true
                                cleanupReport = null
                                isAnalyzingCleanup = true
                                cleanupScope.launch {
                                    val report = withContext(Dispatchers.IO) {
                                        analyzeLibraryCleanup(booksForCleanup)
                                    }
                                    cleanupReport = report
                                    isAnalyzingCleanup = false
                                }
                            }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.large))
                OfflineStorageCard(
                    downloads = uiState.offlineDownloads,
                    onRemoveBook = { viewModel.removeOfflineDownload(it) },
                    onClearAll = { viewModel.clearAllOfflineDownloads() }
                )
            }

            SettingsDestination.Audio -> SubScreen(
                title = "Audio",
                subtitle = "Tuned for narration",
                onBack = goHub
            ) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)) {
                        SettingsItem(
                            title = "Equalizer",
                            subtitle = if (isProForAudio) "Audiobook-tailored presets for your taste" else "Pro feature — tap to see",
                            value = if (isProForAudio) eqValue else null,
                            icon = Icons.Default.Equalizer,
                            onClick = onEqualizerClick,
                            trailing = if (!isProForAudio) {
                                { ProLockBadge() }
                            } else null
                        )
                        SettingsDivider()
                        SettingsItem(
                            title = "Audio Enhancements",
                            subtitle = if (isProForAudio) "Loudness, clarity and normalization" else "Pro feature — tap to see",
                            value = if (isProForAudio) enhValue else null,
                            icon = Icons.Default.Tune,
                            onClick = onEnhancementsClick,
                            trailing = if (!isProForAudio) {
                                { ProLockBadge() }
                            } else null
                        )
                        SettingsDivider()
                        SettingsItem(
                            title = "Skip Silence",
                            subtitle = "Trim quiet pauses · default for new books",
                            icon = Icons.Default.FastForward,
                            onClick = {
                                val next = !uiState.skipSilenceDefault
                                viewModel.onSkipSilenceDefaultChanged(next)
                                onSkipSilenceDefaultChanged?.invoke(next)
                            },
                            trailing = {
                                TactileSwitch(
                                    checked = uiState.skipSilenceDefault,
                                    onCheckedChange = {
                                        viewModel.onSkipSilenceDefaultChanged(it)
                                        onSkipSilenceDefaultChanged?.invoke(it)
                                    }
                                )
                            }
                        )
                        SettingsDivider()
                        SettingsItem(
                            title = "Headphone Controls",
                            subtitle = "Single, double and triple click actions",
                            icon = Icons.Default.Headset,
                            onClick = onMediaButtonsClick
                        )
                    }
                }
            }

            SettingsDestination.Premium -> SubScreen(
                title = "Premium & Support",
                subtitle = "Keep Shrovia independent",
                onBack = goHub
            ) {
                ProHeroCard(
                    isPro = isProForAudio,
                    onClick = onPaywallClick
                )
                Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.large))
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)) {
                        SettingsItem(
                            title = "Why Pro?",
                            subtitle = "What Pro unlocks and why it keeps Shrovia independent",
                            icon = Icons.Default.Star,
                            onClick = onWhyProClick
                        )
                        SettingsDivider()
                        SettingsItem(
                            title = "Donate",
                            subtitle = "Support indie development — optional, never required",
                            icon = Icons.Default.VolunteerActivism,
                            onClick = onDonateClick
                        )
                    }
                }
            }

            SettingsDestination.AboutHelp -> SubScreen(
                title = "About & Help",
                subtitle = "About, privacy & policies",
                onBack = goHub
            ) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)) {
                        SettingsItem(
                            title = "App Walkthrough",
                            subtitle = "Replay the 4-step guide",
                            icon = Icons.Default.AutoAwesome,
                            onClick = onReplayOnboarding
                        )
                        SettingsDivider()
                        SettingsItem(
                            title = "Check for Updates",
                            subtitle = "Check Kestrel server for new APK",
                            icon = Icons.Default.SystemUpdate,
                            onClick = {
                                viewModel.checkForAppUpdate(
                                    BookPlayerRelease.VERSION_CODE,
                                    manual = true
                                )
                            }
                        )
                        SettingsDivider()
                        SettingsItem(
                            title = "Preferences",
                            subtitle = "Language, notifications, updates",
                            icon = Icons.Default.Settings,
                            onClick = { destination = SettingsDestination.Preferences }
                        )
                        SettingsDivider()
                        SettingsItem(
                            title = "Privacy",
                            subtitle = "Local-first policy and data handling",
                            icon = Icons.Default.PrivacyTip,
                            onClick = { infoDialog = privacyMessage }
                        )
                        SettingsDivider()
                        SettingsItem(
                            title = "About Shrovia",
                            subtitle = "Version ${BookPlayerRelease.VERSION_LABEL} — explorers welcome",
                            icon = Icons.Default.Info,
                            onClick = { destination = SettingsDestination.About }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.large))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.clickable {
                            aboutTrustTaps++
                            if (aboutTrustTaps >= 5) viewModel.markSecretFound(AboutSecret.TRUST_FALL.id)
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            tint = BookPlayerTheme.colors.textMuted,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "No accounts · No telemetry · Local & Kestrel",
                            style = MaterialTheme.typography.bodySmall,
                            color = BookPlayerTheme.colors.textMuted
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Shrovia · Version ${BookPlayerRelease.VERSION_LABEL}",
                        style = MaterialTheme.typography.labelSmall,
                        color = BookPlayerTheme.colors.textMuted
                    )
                }
            }

            SettingsDestination.About -> SubScreen(
                title = "About Shrovia",
                subtitle = "Version ${BookPlayerRelease.VERSION_LABEL}",
                onBack = { destination = SettingsDestination.AboutHelp }
            ) {
                AboutContent(
                    secretsFound = uiState.secretsFound,
                    onSecretFound = { viewModel.markSecretFound(it) },
                    crownedForCompletion = uiState.crownedForCompletion,
                    onCrowned = { viewModel.markCrownedForCompletion() }
                )
            }

            SettingsDestination.Preferences -> {
                val context = LocalContext.current
                fun openSystemSettings(intent: Intent, fallbackMessage: String) {
                    try {
                        context.startActivity(intent)
                    } catch (_: Exception) {
                        infoDialog = InfoMessage(
                            title = "Preferences",
                            message = fallbackMessage
                        )
                    }
                }
                SubScreen(
                    title = "Preferences",
                    subtitle = "Language, notifications, updates",
                    onBack = { destination = SettingsDestination.AboutHelp }
                ) {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)) {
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
                                            data = android.net.Uri.parse("package:${context.packageName}")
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
                                subtitle = "Version ${BookPlayerRelease.VERSION_NAME} · check for updates",
                                icon = Icons.Default.SystemUpdate,
                                onClick = {
                                    viewModel.checkForAppUpdate(
                                        BookPlayerRelease.VERSION_CODE,
                                        manual = true
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }

        if (showSmartRewindDialog) {
            AlertDialog(
                onDismissRequest = { showSmartRewindDialog = false },
                containerColor = BookPlayerTheme.colors.bgElevated,
                shape = RoundedCornerShape(BookPlayerTheme.shapes.dialog),
                title = {
                    Text(
                        text = "Smart Rewind",
                        style = MaterialTheme.typography.titleMedium,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                },
                text = {
                    Column {
                        Text(
                            text = "Rewinds slightly when resuming after being paused, so you never miss a sentence.",
                            style = MaterialTheme.typography.bodySmall,
                            color = BookPlayerTheme.colors.textMuted
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        listOf(
                            0L to "Off (0s)",
                            5_000L to "5 seconds",
                            10_000L to "10 seconds",
                            15_000L to "15 seconds (Default)",
                            30_000L to "30 seconds"
                        ).forEach { (ms, label) ->
                            val selected = uiState.smartRewindMs == ms
                            Surface(
                                onClick = {
                                    viewModel.onSmartRewindChanged(ms)
                                    showSmartRewindDialog = false
                                },
                                shape = RoundedCornerShape(BookPlayerTheme.shapes.small),
                                color = if (selected) BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.15f) else Color.Transparent,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp, horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (selected) BookPlayerTheme.colors.accentPrimary else BookPlayerTheme.colors.textPrimary,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                    )
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            tint = BookPlayerTheme.colors.accentPrimary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showSmartRewindDialog = false }) {
                        Text("Cancel", color = BookPlayerTheme.colors.textSecondary)
                    }
                }
            )
        }

        if (showSpeedDialog) {
            AlertDialog(
                onDismissRequest = { showSpeedDialog = false },
                containerColor = BookPlayerTheme.colors.bgElevated,
                shape = RoundedCornerShape(BookPlayerTheme.shapes.dialog),
                title = {
                    Text(
                        text = "Default Playback Speed",
                        style = MaterialTheme.typography.titleMedium,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                },
                text = {
                    Column {
                        Text(
                            text = "Applied to new books. You can still change speed per book in the Player.",
                            style = MaterialTheme.typography.bodySmall,
                            color = BookPlayerTheme.colors.textMuted
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f).forEach { speed ->
                            val selected = uiState.defaultSpeed == speed
                            Surface(
                                onClick = {
                                    viewModel.onDefaultSpeedChanged(speed)
                                    showSpeedDialog = false
                                },
                                shape = RoundedCornerShape(BookPlayerTheme.shapes.small),
                                color = if (selected) BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.15f) else Color.Transparent,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp, horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${speed}x" + if (speed == 1.0f) " (Default)" else "",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (selected) BookPlayerTheme.colors.accentPrimary else BookPlayerTheme.colors.textPrimary,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                    )
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            tint = BookPlayerTheme.colors.accentPrimary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showSpeedDialog = false }) {
                        Text("Cancel", color = BookPlayerTheme.colors.textSecondary)
                    }
                }
            )
        }

        if (showCleanupDialog) {
            AlertDialog(
                onDismissRequest = { showCleanupDialog = false },
                containerColor = BookPlayerTheme.colors.bgElevated,
                shape = RoundedCornerShape(BookPlayerTheme.shapes.dialog),
                title = {
                    Text(
                        text = "Clean up library",
                        style = MaterialTheme.typography.titleMedium,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                },
                text = {
                    Column {
                        if (isAnalyzingCleanup || cleanupReport == null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = BookPlayerTheme.colors.accentPrimary,
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = "Analyzing ${booksForCleanup.size} books…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = BookPlayerTheme.colors.textMuted
                                )
                            }
                        } else {
                            val report = cleanupReport!!
                            if (report.isClean) {
                                Text(
                                    text = "Library looks clean — no missing files or duplicates found in ${booksForCleanup.size} books.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = BookPlayerTheme.colors.textMuted
                                )
                            } else {
                                if (report.invalid.isNotEmpty()) {
                                    Text(
                                        text = "${report.invalid.size} entr${if (report.invalid.size == 1) "y points" else "ies point"} to missing files — cleared automatically on rescan. Your audio files are never deleted.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = BookPlayerTheme.colors.textSecondary
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    report.invalid.take(3).forEach { book ->
                                        Text(
                                            text = "• ${book.title}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = BookPlayerTheme.colors.textMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (report.invalid.size > 3) {
                                        Text(
                                            text = "+ ${report.invalid.size - 3} more",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = BookPlayerTheme.colors.textMuted
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                }
                                if (report.duplicateGroups.isNotEmpty()) {
                                    Text(
                                        text = "${report.duplicateCount} possible duplicate${if (report.duplicateCount == 1) "" else "s"} in ${report.duplicateGroups.size} group${if (report.duplicateGroups.size == 1) "" else "s"} — review and delete extras from the Library. Clean Up never deletes audio itself.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = BookPlayerTheme.colors.textSecondary
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    report.duplicateGroups.take(2).forEach { group ->
                                        Text(
                                            text = "• ${group.first().title} (${group.size} copies)",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = BookPlayerTheme.colors.textMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    val report = cleanupReport
                    TextButton(
                        onClick = {
                            showCleanupDialog = false
                            onCleanupRescan()
                        },
                        enabled = !isAnalyzingCleanup && report != null && !report.isClean
                    ) {
                        Text(
                            "Rescan now",
                            color = if (!isAnalyzingCleanup && report != null && !report.isClean)
                                BookPlayerTheme.colors.accentPrimary
                            else BookPlayerTheme.colors.textMuted,
                            fontWeight = FontWeight.Bold
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showCleanupDialog = false }) {
                        Text("Close", color = BookPlayerTheme.colors.textSecondary)
                    }
                }
            )
        }

        infoDialog?.let { dialog ->
            AlertDialog(
                onDismissRequest = { infoDialog = null },
                containerColor = BookPlayerTheme.colors.bgElevated,
                shape = RoundedCornerShape(BookPlayerTheme.shapes.dialog),
                title = {
                    Text(
                        text = dialog.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                },
                text = {
                    Text(
                        text = dialog.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPlayerTheme.colors.textSecondary,
                        lineHeight = 20.sp
                    )
                },
                confirmButton = {
                    TextButton(onClick = { infoDialog = null }) {
                        Text("Got it", color = BookPlayerTheme.colors.accentPrimary, fontWeight = FontWeight.Bold)
                    }
                }
            )
        }
    }
}

@Composable
private fun SettingsHub(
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

    val index = listOf(
        SearchEntry(SettingsDestination.Appearance, "Appearance", "Theme", "Choose theme", Icons.Default.Palette),
        SearchEntry(SettingsDestination.Playback, "Playback", "Playback Speed", "Default speed", Icons.Default.Speed),
        SearchEntry(SettingsDestination.Playback, "Playback", "Smart Rewind", "Rewind on resume", Icons.Default.Replay),
        SearchEntry(SettingsDestination.Playback, "Playback", "Chapter Marks", "Show chapter dividers", Icons.Default.Bookmarks),
        SearchEntry(SettingsDestination.Library, "Library & Storage", "Local Folders", "Scan device folders", Icons.Default.FolderOpen),
        SearchEntry(SettingsDestination.Library, "Library & Storage", "Fix Book Files", "Repair M4B chapters & tags", Icons.Default.Build),
        SearchEntry(SettingsDestination.Library, "Library & Storage", "Clean Up Library", "Remove missing entries", Icons.Default.Delete),
        SearchEntry(SettingsDestination.Library, "Library & Storage", "Statistics", "Hours & finished books", Icons.Default.BarChart),
        SearchEntry(SettingsDestination.Library, "Library & Storage", "Backup", "Export backup (.json)", Icons.Default.Save),
        SearchEntry(SettingsDestination.Library, "Library & Storage", "Restore", "Import backup (.json)", Icons.Default.Restore),
        SearchEntry(SettingsDestination.Library, "Library & Storage", "Offline Storage", "Manage downloaded books & sizes", Icons.Default.CloudDone),
        SearchEntry(SettingsDestination.Audio, "Audio", "Equalizer", "Audio presets", Icons.Default.Equalizer),
        SearchEntry(SettingsDestination.Audio, "Audio", "Audio Enhancements", "Loudness & clarity", Icons.Default.Tune),
        SearchEntry(SettingsDestination.Audio, "Audio", "Skip Silence", "Trim quiet pauses", Icons.Default.FastForward),
        SearchEntry(SettingsDestination.Audio, "Audio", "Headphone Controls", "Button click actions", Icons.Default.Headset),
        SearchEntry(SettingsDestination.Plugins, "Kestrel Server", "Kestrel Server", "Streaming URL & sync", Icons.Default.CloudQueue),
        SearchEntry(SettingsDestination.Preferences, "About & Help", "Preferences", "Language & notifications", Icons.Default.Settings),
        SearchEntry(SettingsDestination.AboutHelp, "About & Help", "Privacy", "Data handling", Icons.Default.PrivacyTip),
        SearchEntry(SettingsDestination.About, "About & Help", "About Shrovia", "Version ${BookPlayerRelease.VERSION_LABEL}", Icons.Default.Info)
    )
    val results = index.filter { matches(it.title, it.subtitle) }
    val isSearching = searchQuery.isNotBlank()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = BookPlayerTheme.spacing.medium)
            .verticalScroll(scrollState)
    ) {
        // ---- Hub header ----
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BookPlayerTheme.spacing.small)
                .padding(top = BookPlayerTheme.spacing.xlarge, bottom = BookPlayerTheme.spacing.medium)
        ) {
            Text(
                text = "Settings",
                style = BookPlayerTheme.typography.serifHeader,
                color = BookPlayerTheme.colors.textPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Tune your listening space",
                style = MaterialTheme.typography.bodyMedium,
                color = BookPlayerTheme.colors.textMuted
            )
        }

        val isLight = BookPlayerTheme.colors.isLightTheme
        val searchContainerBg = if (isLight) Color(0xFFFBF8F3) else BookPlayerTheme.colors.bgSurface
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
                .padding(horizontal = BookPlayerTheme.spacing.small)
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
                        "Search settings — try “sleep”, “backup”, “theme”…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = BookPlayerTheme.colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = BookPlayerTheme.colors.textMuted,
                        modifier = Modifier.size(20.dp)
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear search",
                                tint = BookPlayerTheme.colors.textMuted,
                                modifier = Modifier.size(18.dp)
                            )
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
                    focusedTextColor = BookPlayerTheme.colors.textPrimary,
                    unfocusedTextColor = BookPlayerTheme.colors.textPrimary,
                    cursorColor = BookPlayerTheme.colors.accentPrimary
                )
            )
        }

        Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.large))

        if (isSearching) {
            if (secretWordHit) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp, horizontal = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "\uD83D\uDC41 You whispered “$searchQuery”",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = BookPlayerTheme.colors.accentSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "The search box pretends it heard nothing. The ledger knows better — check About.",
                            style = MaterialTheme.typography.bodySmall,
                            color = BookPlayerTheme.colors.textMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else if (results.isEmpty()) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp, horizontal = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = BookPlayerTheme.colors.textMuted,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "No settings match “$searchQuery”",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = BookPlayerTheme.colors.textPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Try “audio”, “library”, “backup” or clear the search.",
                            style = MaterialTheme.typography.bodySmall,
                            color = BookPlayerTheme.colors.textMuted
                        )
                    }
                }
            } else {
                var lastSection = ""
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)) {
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
                                    color = BookPlayerTheme.colors.textMuted,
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
            // ---- Section hub card: every section is a destination ----
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)) {
                    SettingsItem(
                        title = "Kestrel Server",
                        subtitle = pluginsSubtitle,
                        icon = Icons.Default.CloudQueue,
                        onClick = { onNavigate(SettingsDestination.Plugins) }
                    )
                    SettingsDivider()
                    SettingsItem(
                        title = "Playback",
                        subtitle = "Speed, rewind · $playbackSummary",
                        icon = Icons.Default.Speed,
                        onClick = { onNavigate(SettingsDestination.Playback) }
                    )
                    SettingsDivider()
                    SettingsItem(
                        title = "Audio",
                        subtitle = audioSummary,
                        icon = Icons.Default.Equalizer,
                        onClick = { onNavigate(SettingsDestination.Audio) }
                    )
                    SettingsDivider()
                    SettingsItem(
                        title = "Appearance",
                        subtitle = "Theme · $themeName",
                        icon = Icons.Default.Palette,
                        onClick = { onNavigate(SettingsDestination.Appearance) }
                    )
                    SettingsDivider()
                    SettingsItem(
                        title = "Library & Storage",
                        subtitle = "Folders, stats, backup",
                        icon = Icons.Default.FolderOpen,
                        onClick = { onNavigate(SettingsDestination.Library) }
                    )
                    SettingsDivider()
                    SettingsItem(
                        title = "About & Help",
                        subtitle = "Version ${BookPlayerRelease.VERSION_LABEL}",
                        icon = Icons.Default.Settings,
                        onClick = { onNavigate(SettingsDestination.AboutHelp) }
                    )
                }
            }

            // ---- Footer trust line (poke it and see) ----
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = BookPlayerTheme.spacing.large, bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.clickable {
                        hubTrustTaps++
                        if (hubTrustTaps >= 5) onSecretFound(AboutSecret.TRUST_FALL.id)
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = null,
                        tint = BookPlayerTheme.colors.textMuted,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "No accounts · No telemetry · Local & Kestrel",
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPlayerTheme.colors.textMuted
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Shrovia · Version ${BookPlayerRelease.VERSION_LABEL}",
                    style = MaterialTheme.typography.labelSmall,
                    color = BookPlayerTheme.colors.textMuted
                )
            }

            Spacer(modifier = Modifier.height(150.dp))
        }
    }
}

/** Full-screen sub-page scaffold: back arrow + serif title, like Equalizer/Stats screens. */
@Composable
private fun SubScreen(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val scrollState = rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = BookPlayerTheme.spacing.medium)
            .verticalScroll(scrollState)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BookPlayerTheme.spacing.small)
                .padding(top = BookPlayerTheme.spacing.xlarge, bottom = BookPlayerTheme.spacing.medium),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val isLight = BookPlayerTheme.colors.isLightTheme
            val backBg = if (isLight) Color(0xFFFBF8F3) else BookPlayerTheme.colors.bgSurface
            val specularBorder = BorderStroke(
                width = 1.25.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        if (isLight) Color.White.copy(alpha = 0.90f) else Color.White.copy(alpha = 0.22f),
                        if (isLight) Color.Black.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.40f)
                    )
                )
            )
            Surface(
                shape = CircleShape,
                color = backBg,
                border = specularBorder,
                modifier = Modifier.shadow(
                    elevation = 3.dp,
                    shape = CircleShape,
                    ambientColor = if (isLight) Color.Black.copy(alpha = 0.04f) else Color.Black.copy(alpha = 0.35f),
                    spotColor = if (isLight) Color.Black.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.55f)
                )
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = Icons.Default.ArrowBack,
                        contentDescription = "Back",
                        tint = BookPlayerTheme.colors.textPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = BookPlayerTheme.typography.serifHeader.copy(fontSize = 28.sp, lineHeight = 34.sp),
                    color = BookPlayerTheme.colors.textPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = BookPlayerTheme.colors.textMuted
                )
            }
        }
        content()
        Spacer(modifier = Modifier.height(150.dp))
    }
}

@Composable
private fun SettingsDivider() {
    Divider(
        color = BookPlayerTheme.colors.borderColor,
        thickness = 1.dp,
        modifier = Modifier.padding(start = 58.dp)
    )
}

@Composable
private fun ThemeCard(
    preset: ThemePreset,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val presetColors = getThemeColors(preset)
    val haptic = LocalHapticFeedback.current
    val isLight = BookPlayerTheme.colors.isLightTheme

    val cardBorderBrush = if (isSelected) {
        if (preset == ThemePreset.TokyoCassette) {
            Brush.horizontalGradient(
                listOf(
                    BookPlayerTheme.colors.accentSecondary,
                    BookPlayerTheme.colors.accentPrimary
                )
            )
        } else {
            Brush.verticalGradient(
                listOf(
                    BookPlayerTheme.colors.accentSecondary,
                    BookPlayerTheme.colors.accentPrimary
                )
            )
        }
    } else {
        if (preset == ThemePreset.TokyoCassette) {
            Brush.verticalGradient(
                listOf(
                    presetColors.accentSecondary.copy(alpha = 0.40f),
                    presetColors.accentPrimary.copy(alpha = 0.20f)
                )
            )
        } else {
            Brush.verticalGradient(
                listOf(
                    if (isLight) Color.White.copy(alpha = 0.90f) else Color.White.copy(alpha = 0.20f),
                    if (isLight) Color.Black.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.35f)
                )
            )
        }
    }
    val cardBgColor = if (isSelected) {
        BookPlayerTheme.colors.accentSecondary.copy(alpha = if (isLight) 0.12f else 0.18f)
    } else {
        if (isLight) Color(0xFFFBF8F3) else BookPlayerTheme.colors.bgSurface
    }

    Surface(
        modifier = modifier
            .shadow(
                elevation = if (isSelected) 5.dp else 2.5.dp,
                shape = RoundedCornerShape(16.dp),
                ambientColor = if (isSelected) BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.25f) else Color.Black.copy(alpha = 0.12f),
                spotColor = if (isSelected) BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.20f)
            )
            .clip(RoundedCornerShape(16.dp))
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
        color = cardBgColor,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(if (isSelected) 2.dp else 1.25.dp, cardBorderBrush)
    ) {
        Column(
            modifier = Modifier.padding(10.dp)
        ) {
            // Miniature Theme Canvas Preview Box
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(86.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(presetColors.bgBase)
                    .border(1.dp, presetColors.borderColor, RoundedCornerShape(12.dp))
                    .padding(8.dp)
            ) {
                // Top Tag & Check indicator
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val isFunky = preset == ThemePreset.TokyoCassette
                    val badgeMod = if (isFunky) {
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        presetColors.accentPrimary.copy(alpha = 0.30f),
                                        presetColors.accentSecondary.copy(alpha = 0.30f)
                                    )
                                )
                            )
                            .border(
                                0.75.dp,
                                presetColors.accentSecondary.copy(alpha = 0.70f),
                                RoundedCornerShape(50)
                            )
                    } else {
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(presetColors.accentPrimary.copy(alpha = 0.20f))
                    }
                    Box(
                        modifier = badgeMod
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = preset.badge,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp, fontWeight = FontWeight.Bold),
                            color = if (isFunky) presetColors.accentSecondary else presetColors.accentPrimary,
                            maxLines = 1
                        )
                    }

                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(BookPlayerTheme.colors.accentSecondary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = BookPlayerTheme.colors.onAccentSecondary,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }

                // Mini Mock UI Surface inside Preview
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(presetColors.bgCard)
                        .border(0.5.dp, presetColors.borderColor, RoundedCornerShape(8.dp))
                        .padding(horizontal = 7.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        if (preset == ThemePreset.TokyoCassette) {
                            // Funky Cassette Tape Spool Preview
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(presetColors.accentPrimary.copy(alpha = 0.35f))
                                        .border(0.75.dp, presetColors.accentPrimary, CircleShape)
                                )
                                Box(
                                    modifier = Modifier
                                        .width(26.dp)
                                        .height(3.dp)
                                        .clip(RoundedCornerShape(1.5.dp))
                                        .background(
                                            Brush.horizontalGradient(
                                                listOf(presetColors.accentPrimary, presetColors.accentSecondary)
                                            )
                                        )
                                )
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(presetColors.accentSecondary.copy(alpha = 0.35f))
                                        .border(0.75.dp, presetColors.accentSecondary, CircleShape)
                                )
                            }
                        } else {
                            // Mini Title & Progress representation
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Box(
                                    modifier = Modifier
                                        .width(42.dp)
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(presetColors.textPrimary.copy(alpha = 0.85f))
                                )
                                Box(
                                    modifier = Modifier
                                        .width(26.dp)
                                        .height(3.dp)
                                        .clip(RoundedCornerShape(1.5.dp))
                                        .background(presetColors.accentHero)
                                )
                            }
                        }

                        // Mini Play / Accent Button
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(presetColors.accentSecondary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = presetColors.onAccentSecondary,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(9.dp))

            // Theme Name
            Text(
                text = preset.displayName,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                color = if (isSelected) BookPlayerTheme.colors.textPrimary else BookPlayerTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ProHeroCard(
    isPro: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(20.dp)
    val contentColor = BookPlayerTheme.colors.onAccentSecondary
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        BookPlayerTheme.colors.accentSecondary,
                        BookPlayerTheme.colors.accentHero
                    )
                ),
                shape
            )
            .border(1.dp, contentColor.copy(alpha = 0.25f), shape)
            .clickable(onClick = onClick)
            .padding(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .background(contentColor.copy(alpha = 0.18f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.WorkspacePremium,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Shrovia Pro",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = contentColor
                    )
                    if (isPro) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = contentColor.copy(alpha = 0.2f)
                        ) {
                            Text(
                                text = "ACTIVE",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = contentColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (isPro) "Pro is active — every premium feature is unlocked"
                    else "Buy once, own forever — unlock everything",
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor.copy(alpha = 0.88f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun ProLockBadge() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(BookPlayerTheme.shapes.pill),
            color = BookPlayerTheme.colors.accentSecondary,
            border = BorderStroke(1.dp, BookPlayerTheme.colors.accentSecondary)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = BookPlayerTheme.colors.onAccentSecondary,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = "PRO",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = BookPlayerTheme.colors.onAccentSecondary
                )
            }
        }
        Icon(
            imageVector = Icons.Default.ChevronRight,
            contentDescription = null,
            tint = BookPlayerTheme.colors.textMuted,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun SettingsItem(
    title: String,
    subtitle: String,
    icon: ImageVector,
    value: String? = null,
    destructive: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val iconBg = if (destructive) {
        BookPlayerTheme.colors.statusError.copy(alpha = if (BookPlayerTheme.colors.isLightTheme) 0.12f else 0.22f)
    } else {
        BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.12f)
    }
    val iconTint = if (destructive) {
        BookPlayerTheme.colors.statusError
    } else {
        BookPlayerTheme.colors.accentPrimary
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .background(iconBg, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (destructive) BookPlayerTheme.colors.statusError else BookPlayerTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = BookPlayerTheme.colors.textMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 17.sp
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        if (trailing != null) {
            trailing()
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (value != null) {
                    TactileBadge(
                        text = value,
                        isAccent = true
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                }
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = BookPlayerTheme.colors.textMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
