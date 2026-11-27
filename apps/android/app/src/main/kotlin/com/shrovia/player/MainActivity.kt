package com.shrovia.player

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shrovia.player.playback.PlayerController
import com.shrovia.player.ui.audio.AudioEnhancementsScreen
import com.shrovia.player.ui.audio.EqualizerScreen
import com.shrovia.player.ui.components.AppleGlassBar
import com.shrovia.player.ui.components.DockDestination
import com.shrovia.player.ui.components.FloatingDockNav
import com.shrovia.player.ui.components.NowPlayingBar
import com.shrovia.player.ui.history.HistoryScreen
import com.shrovia.player.ui.history.HistoryViewModel
import com.shrovia.player.ui.library.LibraryCategory
import com.shrovia.player.ui.library.LibraryScreen
import com.shrovia.player.ui.library.LibraryViewModel
import com.shrovia.player.ui.player.PlayerScreen
import com.shrovia.player.ui.repair.RepairScreen
import com.shrovia.player.ui.repair.RepairViewModel
import com.shrovia.player.ui.settings.MediaButtonRemapScreen
import com.shrovia.player.ui.settings.SettingsScreen
import com.shrovia.player.ui.settings.SettingsViewModel
import com.shrovia.player.ui.settings.exportBackup
import com.shrovia.player.ui.settings.importBackup
import com.shrovia.player.ui.stats.StatsScreen
import com.shrovia.player.ui.theme.ShroviaTheme
import com.shrovia.player.util.StoragePathResolver
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request

enum class Screen(val label: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    Home("Home", Icons.Default.Home, Icons.Default.Home),
    Library("Library", Icons.Default.AutoStories, Icons.Default.AutoStories),
    Player("Player", Icons.Default.Headphones, Icons.Default.PlayCircle),
    History("History", Icons.Default.History, Icons.Default.History),
    Settings("Settings", Icons.Default.Tune, Icons.Default.Settings)
}

class MainActivity : ComponentActivity() {

    companion object {
        /** Fired by the media notification/lockscreen session activity. */
        const val ACTION_OPEN_PLAYER = "com.shrovia.player.action.OPEN_PLAYER"
    }

    /** Set from the launch intent or onNewIntent; consumed once into currentScreen. */
    private val pendingOpenPlayer = mutableStateOf(false)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == ACTION_OPEN_PLAYER) pendingOpenPlayer.value = true
    }

    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.action == ACTION_OPEN_PLAYER) pendingOpenPlayer.value = true
        
        val app = application as ShroviaApp
        val repository = app.repository
        val playbackManager = app.playbackManager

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

            ShroviaTheme(preset = settingsState.themePreset) {
                val visibleScreens = Screen.entries
                val pagerState = rememberPagerState(initialPage = 0) { visibleScreens.size }
                val currentScreen = visibleScreens.getOrElse(pagerState.currentPage) { Screen.Library }
                val scope = rememberCoroutineScope()

                fun navigateToScreen(target: Screen) {
                    val targetIndex = visibleScreens.indexOf(target)
                    if (targetIndex >= 0) {
                        scope.launch {
                            pagerState.animateScrollToPage(
                                page = targetIndex,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioLowBouncy,
                                    stiffness = Spring.StiffnessMediumLow
                                )
                            )
                        }
                    }
                }

                var showRepair by remember { mutableStateOf(false) }
                var showEqualizer by remember { mutableStateOf(false) }
                var showEnhancements by remember { mutableStateOf(false) }
                var showMediaButtons by remember { mutableStateOf(false) }
                var showStats by remember { mutableStateOf(false) }
                var replayOnboarding by remember { mutableStateOf(false) }
                val showOnboarding = (settingsState.onboardingLoaded && !settingsState.onboardingCompleted) || replayOnboarding

                // Refresh displayed last-played/progress only at explicit boundaries
                // (leaving Player, visiting Home/History/Library, or Activity ON_RESUME),
                // never on 2-second playback save ticks.
                LaunchedEffect(currentScreen) {
                    if (currentScreen != Screen.Player) {
                        repository.syncProgressIntoBooksIfDirty()
                    }
                }
                DisposableEffect(this@MainActivity) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            repository.syncProgressIntoBooksIfDirty()
                        }
                    }
                    lifecycle.addObserver(observer)
                    onDispose { lifecycle.removeObserver(observer) }
                }

                LaunchedEffect(settingsState.onboardingLoaded, settingsState.onboardingCompleted) {
                    if (settingsState.onboardingLoaded && settingsState.onboardingCompleted) {
                        settingsViewModel.checkForAppUpdate(com.shrovia.player.ui.settings.ShroviaRelease.VERSION_CODE, manual = false)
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
                // Shared frosted-glass state: screen content registers here via
                // hazeChild, the dock + mini-player blur it via haze.
                val hazeState = remember { HazeState() }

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
                                snackbarHostState.showSnackbar("Couldn't read that backup file. Pick a Shrovia backup JSON.")
                            }
                        }
                    }
                }

                if (currentScreen == Screen.Player) {
                    BackHandler { navigateToScreen(Screen.Library) }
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
                if (showMediaButtons) {
                    BackHandler { showMediaButtons = false }
                }
                if (showStats) {
                    BackHandler { showStats = false }
                }
                // Notification/lockscreen/widget tap: jump straight to the Player screen.
                LaunchedEffect(pendingOpenPlayer.value) {
                    if (pendingOpenPlayer.value) {
                        val snapshot = repository.books.value
                        if (playerController.currentBook.value == null && snapshot.isNotEmpty()) {
                            val candidate = snapshot.filter { (it.last_played_at ?: 0L) > 0L }
                                .maxByOrNull { it.last_played_at ?: 0L }
                                ?: snapshot.maxByOrNull { it.added_at }
                                ?: snapshot.firstOrNull()
                            candidate?.let { playerController.loadBook(it) }
                        }
                        navigateToScreen(Screen.Player)
                        pendingOpenPlayer.value = false
                    }
                }

                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        if (!showOnboarding && !showRepair && !showEqualizer && !showEnhancements && !showMediaButtons && !showStats) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(ShroviaTheme.colors.bgBase)
                                    .navigationBarsPadding()
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                            ) {
                                val currentPagerPosition = if (visibleScreens.isNotEmpty()) {
                                    (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, (visibleScreens.size - 1).toFloat())
                                } else 0f

                                AppleGlassBar(
                                    currentScreen = currentScreen,
                                    visibleScreens = visibleScreens,
                                    onDestinationSelected = { screen ->
                                        navigateToScreen(screen)
                                    },
                                    playerController = playerController,
                                    onOpenPlayer = {
                                        navigateToScreen(Screen.Player)
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    hazeState = hazeState,
                                    pagerPosition = currentPagerPosition
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    // Full-bleed: content draws UNDER the floating glass dock so the
                    // frosted glass has real pixels to blur as covers dissolve on scroll.
                    // Screens reserve bottom clearance (ShroviaTheme.glass) so the
                    // last row scrolls clear. Top inset kept for the status bar.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = innerPadding.calculateTopPadding())
                            .haze(
                                state = hazeState,
                                backgroundColor = MaterialTheme.colorScheme.background,
                                blurRadius = 24.dp
                            )
                    ) {
                        if (showOnboarding) {
                            com.shrovia.player.ui.onboarding.OnboardingScreen(
                                settingsViewModel = settingsViewModel,
                                isReplay = replayOnboarding,
                                onPickFolder = { pickFolder() },
                                onFinish = {
                                    settingsViewModel.completeOnboarding()
                                    replayOnboarding = false
                                }
                            )
                        } else if (showEqualizer) {
                            EqualizerScreen(
                                onBackClick = { showEqualizer = false },
                                isPro = true,
                                onProClick = {}
                            )
                        } else if (showEnhancements) {
                            AudioEnhancementsScreen(
                                onBackClick = { showEnhancements = false },
                                isPro = true,
                                onProClick = {}
                            )
                        } else if (showRepair) {
                            RepairScreen(
                                viewModel = repairViewModel,
                                onBackClick = { showRepair = false },
                                isPro = true,
                                onProClick = {}
                            )
                        } else if (showMediaButtons) {
                            MediaButtonRemapScreen(onBackClick = { showMediaButtons = false })
                        } else if (showStats) {
                            val statsBooks by repository.books.collectAsState()
                            StatsScreen(
                                books = statsBooks,
                                onBackClick = { showStats = false }
                            )
                        } else {
                            HorizontalPager(
                                state = pagerState,
                                modifier = Modifier.fillMaxSize(),
                                beyondBoundsPageCount = 1
                            ) { page ->
                                when (visibleScreens[page]) {
                                    Screen.Home -> {
                                        val homeBooks by repository.books.collectAsState()
                                        com.shrovia.player.ui.home.HomeScreen(
                                            books = homeBooks,
                                            averageSpeed = settingsState.defaultSpeed,
                                            onPlayBook = { book ->
                                                playerController.loadBook(book)
                                                navigateToScreen(Screen.Player)
                                            }
                                        )
                                    }
                                    Screen.Library -> {
                                        LibraryScreen(
                                            viewModel = libraryViewModel,
                                            playerController = playerController,
                                            onBookClick = { book ->
                                                playerController.loadBook(book)
                                                navigateToScreen(Screen.Player)
                                            },
                                            onPlayClick = { book ->
                                                playerController.loadBook(book)
                                                navigateToScreen(Screen.Player)
                                            },
                                            onFolderClick = { pickFolder() },
                                            showWhyProCard = false,
                                            onWhyProClick = {},
                                            isPro = true,
                                            onProClick = {},
                                            onSeeAll = { libraryViewModel.onCategoryChanged(LibraryCategory.InProgress) },
                                            onProfileClick = { navigateToScreen(Screen.Settings) },
                                            downloadManager = (application as? ShroviaApp)?.downloadManager
                                        )
                                    }
                                    Screen.Player -> {
                                        PlayerScreen(
                                            controller = playerController,
                                            onBackClick = { navigateToScreen(Screen.Library) },
                                            isPro = true,
                                            onProClick = {}
                                        )
                                    }
                                    Screen.History -> {
                                        HistoryScreen(
                                            viewModel = historyViewModel,
                                            onBookClick = { book ->
                                                playerController.loadBook(book)
                                                navigateToScreen(Screen.Player)
                                            }
                                        )
                                    }
                                    Screen.Settings -> {
                                        val cleanupBooks by repository.books.collectAsState()
                                        SettingsScreen(
                                            viewModel = settingsViewModel,
                                            onFolderClick = { pickFolder() },
                                            onRepairClick = { showRepair = true },
                                            onEqualizerClick = { showEqualizer = true },
                                            onEnhancementsClick = { showEnhancements = true },
                                            onMediaButtonsClick = { showMediaButtons = true },
                                            onPaywallClick = {},
                                            onDonateClick = {},
                                            onWhyProClick = {},
                                            onStatsClick = { showStats = true },
                                            onBackupClick = { backupLauncher.launch("shrovia-backup.json") },
                                            onRestoreClick = { restoreLauncher.launch(arrayOf("application/json")) },
                                            isProForAudio = true,
                                            onShowChapterMarksChanged = { playerController.setShowChapterMarks(it) },
                                            onSkipSilenceDefaultChanged = { playerController.setDefaultSkipSilence(it) },
                                            booksForCleanup = cleanupBooks,
                                            onCleanupRescan = {
                                                libraryViewModel.refreshBooks()
                                                scope.launch {
                                                    snackbarHostState.showSnackbar("Rescan started — invalid entries clear automatically.")
                                                }
                                            },
                                            onOpenSleepTimer = {
                                                playerController.requestSheet(PlayerController.PlayerSheetRequest.Sleep)
                                                navigateToScreen(Screen.Player)
                                            },
                                            onOpenBookmarks = {
                                                playerController.requestSheet(PlayerController.PlayerSheetRequest.Bookmarks)
                                                navigateToScreen(Screen.Player)
                                            },
                                            onReplayOnboarding = { replayOnboarding = true }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    settingsState.updateDialogInfo?.let { update ->
                        var isDownloadingApk by remember(update.versionCode) { mutableStateOf(false) }
                        var apkProgress by remember(update.versionCode) { mutableStateOf(0f) }
                        var apkError by remember(update.versionCode) { mutableStateOf<String?>(null) }

                        AlertDialog(
                            onDismissRequest = {
                                if (!isDownloadingApk) settingsViewModel.dismissUpdateDialog()
                            },
                            containerColor = ShroviaTheme.colors.bgElevated,
                            titleContentColor = ShroviaTheme.colors.textPrimary,
                            textContentColor = ShroviaTheme.colors.textSecondary,
                            title = {
                                Text(
                                    text = "Update Available · v${update.versionName}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (update.publishedAt.isNotBlank()) {
                                        Text(
                                            text = "Released ${update.publishedAt}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ShroviaTheme.colors.accentPrimary
                                        )
                                    }
                                    update.changelog.forEach { entry ->
                                        Text(
                                            text = "• $entry",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = ShroviaTheme.colors.textSecondary
                                        )
                                    }
                                    if (isDownloadingApk) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        LinearProgressIndicator(
                                            progress = apkProgress.coerceIn(0f, 1f),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Text(
                                            text = "Downloading APK… ${(apkProgress * 100).toInt()}%",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ShroviaTheme.colors.accentPrimary
                                        )
                                    }
                                    apkError?.let { err ->
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = err,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            },
                            confirmButton = {
                                Button(
                                    enabled = !isDownloadingApk,
                                    onClick = {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                                            !packageManager.canRequestPackageInstalls()
                                        ) {
                                            apkError = "Allow unknown app installs, then tap Download & Install again."
                                            try {
                                                startActivity(
                                                    Intent(
                                                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                                        Uri.parse("package:$packageName")
                                                    )
                                                )
                                            } catch (_: Exception) {}
                                            return@Button
                                        }
                                        val base = repository.getEffectiveKestrelEndpoint(settingsState.kestrelEndpoint)
                                            .trim()
                                            .trimEnd('/')
                                        val url = if (update.apkUrl.startsWith("http")) update.apkUrl else "$base${update.apkUrl}"
                                        isDownloadingApk = true
                                        apkProgress = 0f
                                        apkError = null
                                        scope.launch {
                                            try {
                                                val apkFile = withContext(Dispatchers.IO) {
                                                    val updatesDir = File(cacheDir, "updates").apply { mkdirs() }
                                                    val destFile = File(updatesDir, "BookPlayer.apk")
                                                    if (destFile.exists()) destFile.delete()
                                                    val req = Request.Builder().url(url).get().build()
                                                    app.sharedHttpClient.newCall(req).execute().use { resp ->
                                                        if (!resp.isSuccessful) {
                                                            throw java.io.IOException("HTTP ${resp.code}")
                                                        }
                                                        val body = resp.body ?: throw java.io.IOException("Empty APK response")
                                                        val total = body.contentLength()
                                                        var readTotal = 0L
                                                        body.byteStream().use { input ->
                                                            FileOutputStream(destFile).use { out ->
                                                                val buf = ByteArray(32 * 1024)
                                                                var n: Int
                                                                while (input.read(buf).also { n = it } != -1) {
                                                                    out.write(buf, 0, n)
                                                                    readTotal += n
                                                                    if (total > 0L) {
                                                                        val pct = (readTotal.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                                                        withContext(Dispatchers.Main) { apkProgress = pct }
                                                                    }
                                                                }
                                                                out.flush()
                                                            }
                                                        }
                                                    }
                                                    destFile
                                                }
                                                val apkUri = FileProvider.getUriForFile(
                                                    this@MainActivity,
                                                    "$packageName.fileprovider",
                                                    apkFile
                                                )
                                                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                                                    setDataAndType(apkUri, "application/vnd.android.package-archive")
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                                                }
                                                startActivity(installIntent)
                                                isDownloadingApk = false
                                                settingsViewModel.dismissUpdateDialog()
                                            } catch (e: Exception) {
                                                isDownloadingApk = false
                                                apkError = "Update download failed: ${e.localizedMessage ?: "network error"}"
                                            }
                                        }
                                    }
                                ) {
                                    Text(if (isDownloadingApk) "Downloading…" else "Download & Install")
                                }
                            },
                            dismissButton = {
                                TextButton(
                                    enabled = !isDownloadingApk,
                                    onClick = { settingsViewModel.dismissUpdateDialog() }
                                ) {
                                    Text("Later")
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}