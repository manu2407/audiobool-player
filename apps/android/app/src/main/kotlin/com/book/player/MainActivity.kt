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
import com.book.player.playback.PlaybackManager
import com.book.player.playback.PlayerController
import com.book.player.ui.audio.AudioEnhancementsScreen
import com.book.player.ui.audio.AudioOutputScreen
import com.book.player.ui.audio.EqualizerScreen
import com.book.player.ui.components.DockDestination
import com.book.player.ui.components.FloatingDockNav
import com.book.player.ui.components.NowPlayingBar
import com.book.player.ui.history.HistoryScreen
import com.book.player.ui.history.HistoryViewModel
import com.book.player.ui.library.LibraryScreen
import com.book.player.ui.library.LibraryViewModel
import com.book.player.ui.player.PlayerScreen
import com.book.player.ui.repair.RepairScreen
import com.book.player.ui.repair.RepairViewModel
import com.book.player.ui.settings.SettingsScreen
import com.book.player.ui.settings.SettingsViewModel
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
    private lateinit var playbackManager: PlaybackManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        val app = application as BookPlayerApp
        val repository = app.repository
        playbackManager = PlaybackManager(this)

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
                var showAudioOutput by remember { mutableStateOf(false) }
                var showEqualizer by remember { mutableStateOf(false) }
                var showEnhancements by remember { mutableStateOf(false) }

                val libraryViewModel: LibraryViewModel = viewModel(
                    factory = object : androidx.lifecycle.ViewModelProvider.Factory {
                        override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                            @Suppress("UNCHECKED_CAST")
                            return LibraryViewModel(repository, repository) as T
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
                            return PlayerController(repository, playbackManager) as T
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
                        val resolvedPath = StoragePathResolver.resolveTreeUri(it)
                        if (resolvedPath != null && File(resolvedPath).isDirectory) {
                            libraryViewModel.onFolderSelected(resolvedPath)
                        } else {
                            scope.launch { snackbarHostState.showSnackbar("Could not read this folder. Try one from internal storage or SD card.") }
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

                if (currentScreen == Screen.Player) {
                    BackHandler { currentScreen = Screen.Library }
                }
                if (showRepair) {
                    BackHandler { showRepair = false }
                }
                if (showAudioOutput) {
                    BackHandler { showAudioOutput = false }
                }
                if (showEqualizer) {
                    BackHandler { showEqualizer = false }
                }
                if (showEnhancements) {
                    BackHandler { showEnhancements = false }
                }

                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        if (!showRepair && !showAudioOutput && !showEqualizer && !showEnhancements) {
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
                        if (showAudioOutput) {
                            AudioOutputScreen(onBackClick = { showAudioOutput = false })
                        } else if (showEqualizer) {
                            EqualizerScreen(onBackClick = { showEqualizer = false })
                        } else if (showEnhancements) {
                            AudioEnhancementsScreen(onBackClick = { showEnhancements = false })
                        } else if (showRepair) {
                            RepairScreen(
                                viewModel = repairViewModel,
                                onBackClick = { showRepair = false }
                            )
                        } else {
                        when (currentScreen) {
                            Screen.Library -> {
                                LibraryScreen(
                                    viewModel = libraryViewModel,
                                    onBookClick = { book ->
                                        playerController.loadBook(book)
                                        currentScreen = Screen.Player
                                    },
                                    onPlayClick = { book ->
                                        playerController.loadBook(book)
                                        currentScreen = Screen.Player
                                    },
                                    onFolderClick = { pickFolder() }
                                )
                            }
                            Screen.Player -> {
                                PlayerScreen(
                                    controller = playerController,
                                    onBackClick = { currentScreen = Screen.Library }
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
                                    onRepairClick = { showRepair = true },
                                    onAudioOutputClick = { showAudioOutput = true },
                                    onEqualizerClick = { showEqualizer = true },
                                    onEnhancementsClick = { showEnhancements = true }
                                )
                            }
                        }
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        playbackManager.release()
        super.onDestroy()
    }
}