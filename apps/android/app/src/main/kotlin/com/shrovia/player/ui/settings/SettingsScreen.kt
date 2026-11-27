package com.shrovia.player.ui.settings

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.shrovia.player.kestrel.KestrelKeys
import com.shrovia.player.model.BookSummary
import com.shrovia.player.playback.AudioEngine
import com.shrovia.player.ui.components.ShroviaBackground
import com.shrovia.player.ui.settings.sections.AboutHelpSection
import com.shrovia.player.ui.settings.sections.AppearanceSection
import com.shrovia.player.ui.settings.sections.AudioSection
import com.shrovia.player.ui.settings.sections.InfoMessage
import com.shrovia.player.ui.settings.sections.LibraryCleanupDialog
import com.shrovia.player.ui.settings.sections.LibraryStorageSection
import com.shrovia.player.ui.settings.sections.PlaybackSection
import com.shrovia.player.ui.settings.sections.PreferencesSection
import com.shrovia.player.ui.settings.sections.SettingsDestination
import com.shrovia.player.ui.settings.sections.SettingsHub
import com.shrovia.player.ui.settings.sections.SettingsInfoDialog
import com.shrovia.player.ui.settings.sections.SmartRewindDialog
import com.shrovia.player.ui.settings.sections.SpeedDialog
import com.shrovia.player.ui.settings.sections.SubScreen
import com.shrovia.player.ui.theme.displayName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    booksForCleanup: List<BookSummary> = emptyList(),
    onCleanupRescan: () -> Unit = {},
    onOpenSleepTimer: () -> Unit = {},
    onOpenBookmarks: () -> Unit = {},
    onReplayOnboarding: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val audioState by AudioEngine.state.collectAsStateWithLifecycle()
    var destination by remember { mutableStateOf<SettingsDestination>(SettingsDestination.Hub) }
    var showSmartRewindDialog by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showCleanupDialog by remember { mutableStateOf(false) }
    var cleanupReport by remember { mutableStateOf<CleanupReport?>(null) }
    var isAnalyzingCleanup by remember { mutableStateOf(false) }
    var infoDialog by remember { mutableStateOf<InfoMessage?>(null) }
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

    ShroviaBackground {
        when (destination) {
            SettingsDestination.Hub -> SettingsHub(
                themeName = uiState.themePreset.displayName,
                playbackSummary = "$speedLabel · $rewindLabel",
                audioSummary = "$eqValue · $enhValue",
                pluginsSubtitle = if (KestrelKeys.PLUGIN_KESTREL in uiState.enabledPluginIds) {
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

            SettingsDestination.Appearance -> AppearanceSection(uiState, viewModel, onBack = goHub)

            SettingsDestination.Playback -> PlaybackSection(
                uiState = uiState,
                speedLabel = speedLabel,
                rewindLabel = rewindLabel,
                viewModel = viewModel,
                onShowSpeedDialog = { showSpeedDialog = true },
                onShowSmartRewindDialog = { showSmartRewindDialog = true },
                onShowChapterMarksChanged = onShowChapterMarksChanged,
                onBack = goHub
            )

            SettingsDestination.Library -> LibraryStorageSection(
                uiState = uiState,
                viewModel = viewModel,
                onFolderClick = onFolderClick,
                onRepairClick = onRepairClick,
                onStatsClick = onStatsClick,
                onBackupClick = onBackupClick,
                onRestoreClick = onRestoreClick,
                onOpenCleanup = {
                    showCleanupDialog = true
                    cleanupReport = null
                    isAnalyzingCleanup = true
                    cleanupScope.launch {
                        val report = withContext(Dispatchers.IO) { analyzeLibraryCleanup(booksForCleanup) }
                        cleanupReport = report
                        isAnalyzingCleanup = false
                    }
                },
                onBack = goHub
            )

            SettingsDestination.Audio -> AudioSection(
                uiState = uiState,
                eqValue = eqValue,
                enhValue = enhValue,
                viewModel = viewModel,
                onEqualizerClick = onEqualizerClick,
                onEnhancementsClick = onEnhancementsClick,
                onMediaButtonsClick = onMediaButtonsClick,
                onSkipSilenceDefaultChanged = onSkipSilenceDefaultChanged,
                onBack = goHub
            )

            SettingsDestination.AboutHelp -> AboutHelpSection(
                viewModel = viewModel,
                onReplayOnboarding = onReplayOnboarding,
                onNavigate = { destination = it },
                onShowPrivacy = { infoDialog = privacyMessage },
                onBack = goHub
            )

            SettingsDestination.About -> SubScreen(
                title = "About Shrovia",
                subtitle = "Version ${ShroviaRelease.VERSION_LABEL}",
                onBack = { destination = SettingsDestination.AboutHelp }
            ) {
                AboutContent(
                    secretsFound = uiState.secretsFound,
                    onSecretFound = { viewModel.markSecretFound(it) },
                    crownedForCompletion = uiState.crownedForCompletion,
                    onCrowned = { viewModel.markCrownedForCompletion() }
                )
            }

            SettingsDestination.Preferences -> PreferencesSection(
                viewModel = viewModel,
                onInfoDialog = { infoDialog = it },
                onBack = { destination = SettingsDestination.AboutHelp }
            )
        }

        if (showSmartRewindDialog) {
            SmartRewindDialog(
                selectedMs = uiState.smartRewindMs,
                onSelect = {
                    viewModel.onSmartRewindChanged(it)
                    showSmartRewindDialog = false
                },
                onDismiss = { showSmartRewindDialog = false }
            )
        }

        if (showSpeedDialog) {
            SpeedDialog(
                selectedSpeed = uiState.defaultSpeed,
                onSelect = {
                    viewModel.onDefaultSpeedChanged(it)
                    showSpeedDialog = false
                },
                onDismiss = { showSpeedDialog = false }
            )
        }

        if (showCleanupDialog) {
            LibraryCleanupDialog(
                bookCount = booksForCleanup.size,
                isAnalyzing = isAnalyzingCleanup,
                report = cleanupReport,
                onRescan = {
                    showCleanupDialog = false
                    onCleanupRescan()
                },
                onDismiss = { showCleanupDialog = false }
            )
        }

        infoDialog?.let { dialog ->
            SettingsInfoDialog(dialog = dialog, onDismiss = { infoDialog = null })
        }
    }
}
