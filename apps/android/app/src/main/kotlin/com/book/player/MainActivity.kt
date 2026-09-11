package com.book.player

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.book.player.playback.PlayerController
import com.book.player.ui.audio.AudioEnhancementsScreen
import com.book.player.ui.audio.EqualizerScreen
import com.book.player.ui.components.DockDestination
import com.book.player.ui.components.FloatingDockNav
import com.book.player.ui.components.NowPlayingBar
import com.book.player.ui.history.HistoryScreen
import com.book.player.ui.history.HistoryViewModel
import com.book.player.ui.library.LibraryCategory
import com.book.player.ui.library.LibraryScreen
import com.book.player.ui.library.LibraryViewModel
import com.book.player.ui.paywall.PaywallScreen
import com.book.player.ui.paywall.TrialConsentDialog
import com.book.player.ui.paywall.WhyProNudgeDialog
import com.book.player.ui.paywall.WhyProScreen
import com.book.player.ui.player.PlayerScreen
import com.book.player.ui.repair.RepairScreen
import com.book.player.ui.repair.RepairViewModel
import com.book.player.ui.settings.MediaButtonRemapScreen
import com.book.player.ui.settings.SettingsScreen
import com.book.player.ui.settings.SettingsViewModel
import com.book.player.ui.settings.exportBackup
import com.book.player.ui.settings.importBackup
import com.book.player.ui.stats.StatsScreen
import com.book.player.ui.theme.BookPlayerTheme
import com.book.player.util.StoragePathResolver
import java.io.File
import kotlinx.coroutines.launch

enum class Screen(val label: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    Library("Library", Icons.Default.AutoStories, Icons.Default.AutoStories),
    Player("Player", Icons.Default.Headphones, Icons.Default.PlayCircle),
    History("History", Icons.Default.History, Icons.Default.History),
    Settings("Settings", Icons.Default.Tune, Icons.Default.Settings)
}

class MainActivity : ComponentActivity() {

    companion object {
        /** Fired by the media notification/lockscreen session activity. */
        const val ACTION_OPEN_PLAYER = "com.book.player.action.OPEN_PLAYER"
    }

    /** Set from the launch intent or onNewIntent; consumed once into currentScreen. */
    private val pendingOpenPlayer = mutableStateOf(false)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == ACTION_OPEN_PLAYER) pendingOpenPlayer.value = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.action == ACTION_OPEN_PLAYER) pendingOpenPlayer.value = true
        
        val app = application as BookPlayerApp
        val repository = app.repository
        val playbackManager = app.playbackManager
        val entitlementRepository = app.entitlementRepository

        setContent {
            val settingsViewModel: SettingsViewModel = viewModel(
                factory = object : androidx.lifecycle.ViewModelProvider.Factory {
                    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                        @Suppress("UNCHECKED_CAST")
                        return SettingsViewModel(repository) as T
                    }
                }
            )
            val settingsState by settingsViewModel.uiState.collectAsState()

            BookPlayerTheme(preset = settingsState.themePreset) {
                var currentScreen by remember { mutableStateOf(Screen.Library) }
                var showRepair by remember { mutableStateOf(false) }
                var showEqualizer by remember { mutableStateOf(false) }
                var showEnhancements by remember { mutableStateOf(false) }
                var showPaywall by remember { mutableStateOf(false) }
                var showMediaButtons by remember { mutableStateOf(false) }
                var showWhyPro by remember { mutableStateOf(false) }
                var showWhyProNudge by remember { mutableStateOf(false) }
                var showStats by remember { mutableStateOf(false) }

                val entitlementState by entitlementRepository.state.collectAsState()
                val showTrialConsent = entitlementState.needsConsent
                val libraryBooks by repository.books.collectAsState()

                fun launchDonate() {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://buymeacoffee.com/manu_chaturvedi")))
                    } catch (_: Exception) {
                        // no browser available — no-op
                    }
                }

                val libraryViewModel: LibraryViewModel = viewModel(
                    factory = object : androidx.lifecycle.ViewModelProvider.Factory {
                        override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                            @Suppress("UNCHECKED_CAST")
                            return LibraryViewModel(repository) as T
                        }
                    }
                )

                val historyViewModel: HistoryViewModel = viewModel(
                    factory = object : androidx.lifecycle.ViewModelProvider.Factory {
                        override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                            @Suppress("UNCHECKED_CAST")
                            return HistoryViewModel(repository) as T
                        }
                    }
                )

                val playerController: PlayerController = viewModel(
                    factory = object : androidx.lifecycle.ViewModelProvider.Factory {
                        override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                            @Suppress("UNCHECKED_CAST")
                            return PlayerController(repository, playbackManager, application) as T
                        }
                    }
                )

                val repairViewModel: RepairViewModel = viewModel(
                    factory = object : androidx.lifecycle.ViewModelProvider.Factory {
                        override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                            @Suppress("UNCHECKED_CAST")
                            return RepairViewModel(repository, application) as T
                        }
                    }
                )

                val snackbarHostState = remember { SnackbarHostState() }
                val scope = rememberCoroutineScope()

                val launcher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocumentTree()
                ) { uri: Uri? ->
                    uri?.let {
                        contentResolver.takePersistableUriPermission(
                            it,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        )
                        scope.launch { repository.setSetting("library_tree_uri", it.toString()) }
                        val resolvedPath = StoragePathResolver.resolveTreeUri(this@MainActivity, it)
                        when {
                            resolvedPath == null -> scope.launch {
                                snackbarHostState.showSnackbar(
                                    "That folder type isn't supported yet. Pick a folder on phone storage or your SD card."
                                )
                            }
                            File(resolvedPath).isDirectory -> libraryViewModel.onFolderSelected(resolvedPath)
                            else -> scope.launch {
                                snackbarHostState.showSnackbar("Found the folder but Android won't let us read it. Try picking it again.")
                            }
                        }
                    }
                }

                val storagePermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) { grants ->
                    if (grants.values.all { it }) {
                        launcher.launch(null)
                    } else {
                        scope.launch { snackbarHostState.showSnackbar("Storage permission is needed to scan audiobooks.") }
                    }
                }

                fun pickFolder() {
                    val needed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        listOf(Manifest.permission.READ_MEDIA_AUDIO)
                            .filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
                    } else {
                        listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
                            .filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
                    }
                    if (needed.isEmpty()) {
                        launcher.launch(null)
                    } else {
                        storagePermissionLauncher.launch(needed.toTypedArray())
                    }
                }

                // Single-file backup (SAF CreateDocument) / restore (SAF OpenDocument).
                // Orchestration lives in ui.settings.BackupRestore; launchers here
                // follow the same rememberLauncherForActivityResult pattern as pickFolder.
                val backupLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("application/json")
                ) { uri: Uri? ->
                    uri?.let {
                        scope.launch {
                            try {
                                val backup = exportBackup(repository, this@MainActivity, it)
                                snackbarHostState.showSnackbar(
                                    "Backup saved: ${backup.positions.size} positions, ${backup.bookmarks.size} bookmarks."
                                )
                            } catch (_: Exception) {
                                snackbarHostState.showSnackbar("Backup failed. Storage may be unavailable.")
                            }
                        }
                    }
                }
                val restoreLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri: Uri? ->
                    uri?.let {
                        scope.launch {
                            try {
                                val summary = importBackup(repository, this@MainActivity, it)
                                settingsViewModel.refreshSettings()
                                snackbarHostState.showSnackbar(
                                    "Restored ${summary.positions} positions, " +
                                        "${summary.bookmarksAdded} bookmarks, ${summary.settings} settings."
                                )
                            } catch (_: Exception) {
                                snackbarHostState.showSnackbar("Couldn't read that backup file. Pick a BookPlayer backup JSON.")
                            }
                        }
                    }
                }

                if (currentScreen == Screen.Player) {
                    BackHandler { currentScreen = Screen.Library }
                }
                if (showRepair) {
                    BackHandler { showRepair = false }
                }
                if (showEqualizer) {
                    BackHandler { showEqualizer = false }
                }
                if (showEnhancements) {
                    BackHandler { showEnhancements = false }
                }
                if (showPaywall) {
                    BackHandler { showPaywall = false }
                }
                if (showMediaButtons) {
                    BackHandler { showMediaButtons = false }
                }
                if (showWhyPro) {
                    BackHandler { showWhyPro = false }
                }
                if (showWhyProNudge) {
                    BackHandler { showWhyProNudge = false }
                }
                if (showStats) {
                    BackHandler { showStats = false }
                }
                // Notification/lockscreen tap: jump straight to the Player screen.
                LaunchedEffect(pendingOpenPlayer.value) {
                    if (pendingOpenPlayer.value) {
                        currentScreen = Screen.Player
                        pendingOpenPlayer.value = false
                    }
                }
                // Daily Why-Pro nudge: once per calendar day when Library is the home,
                // only after consent and when trial is expired/declined and not Pro.
                LaunchedEffect(currentScreen, entitlementState) {
                    if (!showTrialConsent && currentScreen == Screen.Library && !entitlementState.isPro && !entitlementState.trialActive) {
                        if (entitlementRepository.shouldShowDailyWhyPro()) {
                            showWhyProNudge = true
                        }
                    }
                }
                // Auto-dismiss upgrade after purchase: close paywall/Why-Pro, jump to Library,
                // and the Library Why-Pro card (showWhyProCard = !isPro) disappears automatically.
                LaunchedEffect(entitlementState.isPro) {
                    if (entitlementState.isPro) {
                        if (showPaywall) showPaywall = false
                        if (showWhyPro) showWhyPro = false
                        if (showWhyProNudge) showWhyProNudge = false
                        currentScreen = Screen.Library
                    }
                }

                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        if (!showTrialConsent && !showRepair && !showEqualizer && !showEnhancements && !showPaywall && !showMediaButtons && !showWhyPro && !showWhyProNudge && !showStats) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(horizontal = 16.dp)
                            ) {
                                if (currentScreen != Screen.Player) {
                                    NowPlayingBar(
                                        controller = playerController,
                                        onBarClick = { currentScreen = Screen.Player },
                                        modifier = Modifier.padding(bottom = 8.dp)
                                    )
                                }
                                FloatingDockNav(
                                    selectedIndex = currentScreen.ordinal,
                                    onDestinationSelected = { currentScreen = Screen.entries[it] },
                                    destinations = Screen.entries.map {
                                        DockDestination(it.label, it.icon, it.selectedIcon)
                                    },
                                    modifier = Modifier.align(Alignment.CenterHorizontally)
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                        if (showTrialConsent) {
                            TrialConsentDialog(
                                onAccept = { scope.launch { entitlementRepository.recordTrialConsent(true) } },
                                onDecline = { scope.launch { entitlementRepository.recordTrialConsent(false) } }
                            )
                        } else if (showWhyPro) {
                            WhyProScreen(
                                onBackClick = { showWhyPro = false },
                                onSeeProClick = { showWhyPro = false; showPaywall = true },
                                onDonateClick = { launchDonate() }
                            )
                        } else if (showEqualizer) {
                            EqualizerScreen(
                                onBackClick = { showEqualizer = false },
                                isPro = entitlementState.isPro || entitlementState.trialActive,
                                onProClick = { showEqualizer = false; showPaywall = true }
                            )
                        } else if (showEnhancements) {
                            AudioEnhancementsScreen(
                                onBackClick = { showEnhancements = false },
                                isPro = entitlementState.isPro || entitlementState.trialActive,
                                onProClick = { showEnhancements = false; showPaywall = true }
                            )
                        } else if (showRepair) {
                            RepairScreen(
                                viewModel = repairViewModel,
                                onBackClick = { showRepair = false },
                                isPro = entitlementState.isPro || entitlementState.trialActive,
                                onProClick = { showRepair = false; showPaywall = true }
                            )
                        } else if (showPaywall) {
                            PaywallScreen(
                                entitlementRepository = entitlementRepository,
                                onBackClick = { showPaywall = false }
                            )
                        } else if (showMediaButtons) {
                            MediaButtonRemapScreen(onBackClick = { showMediaButtons = false })
                        } else if (showStats) {
                            StatsScreen(
                                books = libraryBooks,
                                onBackClick = { showStats = false }
                            )
                        } else {
                        when (currentScreen) {
                            Screen.Library -> {
                                LibraryScreen(
                                    viewModel = libraryViewModel,
                                    playerController = playerController,
                                    onBookClick = { book ->
                                        playerController.loadBook(book)
                                        currentScreen = Screen.Player
                                    },
                                    onPlayClick = { book ->
                                        playerController.loadBook(book)
                                        currentScreen = Screen.Player
                                    },
                                    onFolderClick = { pickFolder() },
                                    showWhyProCard = !entitlementState.isPro && entitlementState.trialConsent != null,
                                    onWhyProClick = { showWhyPro = true },
                                    isPro = entitlementState.isPro || entitlementState.trialActive,
                                    onProClick = { showPaywall = true },
                                    onSeeAll = { libraryViewModel.onCategoryChanged(LibraryCategory.InProgress) },
                                    onProfileClick = { currentScreen = Screen.Settings }
                                )
                            }
                            Screen.Player -> {
                                PlayerScreen(
                                    controller = playerController,
                                    onBackClick = { currentScreen = Screen.Library },
                                    isPro = entitlementState.isPro || entitlementState.trialActive,
                                    onProClick = { showPaywall = true }
                                )
                            }
                            Screen.History -> {
                                HistoryScreen(
                                    viewModel = historyViewModel,
                                    onBookClick = { book ->
                                        playerController.loadBook(book)
                                        currentScreen = Screen.Player
                                    }
                                )
                            }
                            Screen.Settings -> {
                                SettingsScreen(
                                    viewModel = settingsViewModel,
                                    onFolderClick = { pickFolder() },
                                    onRepairClick = { if (entitlementState.isPro || entitlementState.trialActive) showRepair = true else showPaywall = true },
                                    onEqualizerClick = { if (entitlementState.isPro || entitlementState.trialActive) showEqualizer = true else showPaywall = true },
                                    onEnhancementsClick = { if (entitlementState.isPro || entitlementState.trialActive) showEnhancements = true else showPaywall = true },
                                    onMediaButtonsClick = { showMediaButtons = true },
                                    onPaywallClick = { showPaywall = true },
                                    onDonateClick = { launchDonate() },
                                    onWhyProClick = { showWhyPro = true },
                                    onStatsClick = { showStats = true },
                                    onBackupClick = { backupLauncher.launch("bookplayer-backup.json") },
                                    onRestoreClick = { restoreLauncher.launch(arrayOf("application/json")) },
                                    isProForAudio = entitlementState.isPro || entitlementState.trialActive,
                                    onShowChapterMarksChanged = { playerController.setShowChapterMarks(it) },
                                    onSkipSilenceDefaultChanged = { playerController.setDefaultSkipSilence(it) },
                                    booksForCleanup = libraryBooks,
                                    onCleanupRescan = {
                                        libraryViewModel.refreshBooks()
                                        scope.launch {
                                            snackbarHostState.showSnackbar("Rescan started — invalid entries clear automatically.")
                                        }
                                    },
                                    onOpenSleepTimer = {
                                        playerController.requestSheet(PlayerController.PlayerSheetRequest.Sleep)
                                        currentScreen = Screen.Player
                                    },
                                    onOpenBookmarks = {
                                        playerController.requestSheet(PlayerController.PlayerSheetRequest.Bookmarks)
                                        currentScreen = Screen.Player
                                    }
                                )
                            }
                        }
                        }
                    }
                    if (showWhyProNudge && !showTrialConsent) {
                        WhyProNudgeDialog(
                            onSeeWhyPro = {
                                scope.launch { entitlementRepository.markWhyProShownToday() }
                                showWhyProNudge = false
                                showWhyPro = true
                            },
                            onDismiss = {
                                scope.launch { entitlementRepository.markWhyProShownToday() }
                                showWhyProNudge = false
                            },
                            onDonate = {
                                scope.launch { entitlementRepository.markWhyProShownToday() }
                                showWhyProNudge = false
                                launchDonate()
                            }
                        )
                    }
                }
            }
        }
    }
}