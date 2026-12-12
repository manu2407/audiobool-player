package com.shrovia.player

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.shrovia.player.playback.PlayerController
import com.shrovia.player.ui.components.AppleGlassBar
import com.shrovia.player.ui.history.HistoryScreen
import com.shrovia.player.ui.history.HistoryViewModel
import com.shrovia.player.ui.home.HomeScreen
import com.shrovia.player.ui.library.LibraryCategory
import com.shrovia.player.ui.library.LibraryScreen
import com.shrovia.player.ui.library.LibraryViewModel
import com.shrovia.player.ui.player.PlayerScreen
import com.shrovia.player.ui.repair.RepairViewModel
import com.shrovia.player.ui.settings.SettingsScreen
import com.shrovia.player.ui.settings.SettingsUiState
import com.shrovia.player.ui.settings.SettingsViewModel
import com.shrovia.player.ui.theme.ShroviaTheme
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import kotlinx.coroutines.launch

enum class Screen(val label: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    Home("Home", Icons.Default.Home, Icons.Default.Home),
    Library("Library", Icons.Default.AutoStories, Icons.Default.AutoStories),
    Player("Player", Icons.Default.Headphones, Icons.Default.PlayCircle),
    History("History", Icons.Default.History, Icons.Default.History),
    Settings("Settings", Icons.Default.Tune, Icons.Default.Settings)
}

/**
 * Top-level navigation pager, frosted bottom dock, modal overlay router,
 * and lifecycle progress sync boundary.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ShroviaAppShell(
    appGraph: AppGraph,
    settingsViewModel: SettingsViewModel,
    settingsState: SettingsUiState,
    libraryViewModel: LibraryViewModel,
    historyViewModel: HistoryViewModel,
    playerController: PlayerController,
    repairViewModel: RepairViewModel,
    snackbarHostState: SnackbarHostState,
    pendingOpenPlayer: MutableState<Boolean>,
    lifecycleOwner: androidx.lifecycle.LifecycleOwner,
    onPickFolder: () -> Unit,
    onBackupClick: () -> Unit,
    onRestoreClick: () -> Unit
) {
    val visibleScreens = Screen.entries
    val pagerState = rememberPagerState(initialPage = 0) { visibleScreens.size }
    val currentScreen = visibleScreens.getOrElse(pagerState.currentPage) { Screen.Library }
    val scope = rememberCoroutineScope()
    val hazeState = remember { HazeState() }

    var activeOverlay by remember { mutableStateOf<ModalOverlay?>(null) }
    var replayOnboarding by remember { mutableStateOf(false) }
    val showOnboarding = (settingsState.onboardingLoaded && !settingsState.onboardingCompleted) || replayOnboarding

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

    LaunchedEffect(currentScreen) {
        if (currentScreen != Screen.Player) {
            appGraph.repository.syncProgressIntoBooksIfDirty()
        }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                appGraph.repository.syncProgressIntoBooksIfDirty()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (currentScreen == Screen.Player && !showOnboarding && activeOverlay == null) {
        androidx.activity.compose.BackHandler { navigateToScreen(Screen.Library) }
    }

    LaunchedEffect(pendingOpenPlayer.value) {
        if (pendingOpenPlayer.value) {
            val snapshot = appGraph.repository.books.value
            if (playerController.currentBook.value == null && snapshot.isNotEmpty()) {
                // If the service is already playing a book (activity/VM was
                // recreated), adopt it instead of reloading from the DB
                // snapshot, which would stop live audio and restart paused.
                if (!playerController.adoptPlayingBookIfPresent()) {
                    val candidate = snapshot.filter { (it.last_played_at ?: 0L) > 0L }
                        .maxByOrNull { it.last_played_at ?: 0L }
                        ?: snapshot.maxByOrNull { it.added_at }
                        ?: snapshot.firstOrNull()
                    candidate?.let { playerController.loadBook(it) }
                }
            }
            navigateToScreen(Screen.Player)
            pendingOpenPlayer.value = false
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (!showOnboarding && activeOverlay == null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ShroviaTheme.colors.bgBase)
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    val currentPagerPosition = if (visibleScreens.isNotEmpty()) {
                        (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(
                            0f,
                            (visibleScreens.size - 1).toFloat()
                        )
                    } else 0f

                    AppleGlassBar(
                        currentScreen = currentScreen,
                        visibleScreens = visibleScreens,
                        onDestinationSelected = { screen -> navigateToScreen(screen) },
                        playerController = playerController,
                        onOpenPlayer = { navigateToScreen(Screen.Player) },
                        modifier = Modifier.fillMaxWidth(),
                        hazeState = hazeState,
                        pagerPosition = currentPagerPosition
                    )
                }
            }
        }
    ) { innerPadding ->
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
            val modalHandled = SheetHost(
                showOnboarding = showOnboarding,
                isReplayOnboarding = replayOnboarding,
                onFinishOnboarding = {
                    settingsViewModel.completeOnboarding()
                    replayOnboarding = false
                },
                activeOverlay = activeOverlay,
                onDismissOverlay = { activeOverlay = null },
                settingsViewModel = settingsViewModel,
                repairViewModel = repairViewModel,
                repository = appGraph.repository,
                onPickFolder = onPickFolder
            )
            if (!modalHandled) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    beyondBoundsPageCount = 1
                ) { page ->
                    when (visibleScreens[page]) {
                        Screen.Home -> {
                            val homeBooks by appGraph.repository.books.collectAsStateWithLifecycle()
                            HomeScreen(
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
                                onFolderClick = onPickFolder,
                                showWhyProCard = false,
                                onWhyProClick = {},
                                isPro = true,
                                onProClick = {},
                                onSeeAll = { libraryViewModel.onCategoryChanged(LibraryCategory.InProgress) },
                                onProfileClick = { navigateToScreen(Screen.Settings) },
                                downloadManager = appGraph.downloadManager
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
                            val cleanupBooks by appGraph.repository.books.collectAsStateWithLifecycle()
                            SettingsScreen(
                                viewModel = settingsViewModel,
                                onFolderClick = onPickFolder,
                                onRepairClick = { activeOverlay = ModalOverlay.Repair },
                                onEqualizerClick = { activeOverlay = ModalOverlay.Equalizer },
                                onEnhancementsClick = { activeOverlay = ModalOverlay.Enhancements },
                                onMediaButtonsClick = { activeOverlay = ModalOverlay.MediaButtons },
                                onPaywallClick = {},
                                onDonateClick = {},
                                onWhyProClick = {},
                                onStatsClick = { activeOverlay = ModalOverlay.Stats },
                                onBackupClick = onBackupClick,
                                onRestoreClick = onRestoreClick,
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
    }
}
