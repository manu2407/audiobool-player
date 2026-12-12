package com.shrovia.player

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shrovia.player.playback.PlayerController
import com.shrovia.player.ui.history.HistoryViewModel
import com.shrovia.player.ui.library.LibraryViewModel
import com.shrovia.player.ui.repair.RepairViewModel
import com.shrovia.player.ui.settings.SettingsViewModel
import com.shrovia.player.ui.settings.ShroviaRelease
import com.shrovia.player.ui.settings.exportBackup
import com.shrovia.player.ui.settings.importBackup
import com.shrovia.player.ui.theme.ShroviaTheme
import kotlinx.coroutines.launch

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

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (intent?.action == ACTION_OPEN_PLAYER) pendingOpenPlayer.value = true

        val graph = application.appGraph

        setContent {
            val settingsViewModel: SettingsViewModel = viewModel(factory = vmFactory { SettingsViewModel(graph.repository) })
            val libraryViewModel: LibraryViewModel = viewModel(factory = vmFactory { LibraryViewModel(graph.repository) })
            val historyViewModel: HistoryViewModel = viewModel(factory = vmFactory { HistoryViewModel(graph.repository) })
            val playerController: PlayerController = viewModel(factory = vmFactory {
                PlayerController(graph.repository, graph.playbackManager, application)
            })
            val repairViewModel: RepairViewModel = viewModel(factory = vmFactory {
                RepairViewModel(graph.repository, application)
            })

            val settingsState by settingsViewModel.uiState.collectAsStateWithLifecycle()

            ShroviaTheme(preset = settingsState.themePreset) {
                val scope = rememberCoroutineScope()
                val snackbarHostState = remember { SnackbarHostState() }
                var notificationPrompted by remember { mutableStateOf(false) }
                val notificationPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { _ -> }

                LaunchedEffect(settingsState.onboardingLoaded, settingsState.onboardingCompleted) {
                    if (settingsState.onboardingLoaded && settingsState.onboardingCompleted) {
                        if (
                            !notificationPrompted &&
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                            PackageManager.PERMISSION_GRANTED
                        ) {
                            notificationPrompted = true
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        settingsViewModel.checkForAppUpdate(ShroviaRelease.VERSION_CODE, manual = false)
                    }
                }

                val pickFolder = rememberFolderPickerAction(
                    activity = this@MainActivity,
                    repository = graph.repository,
                    libraryViewModel = libraryViewModel,
                    snackbarHostState = snackbarHostState,
                    scope = scope
                )

                val backupLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("application/json")
                ) { uri: Uri? ->
                    uri?.let {
                        scope.launch {
                            try {
                                val backup = exportBackup(graph.repository, this@MainActivity, it)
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
                                val summary = importBackup(graph.repository, this@MainActivity, it)
                                settingsViewModel.refreshSettings()
                                snackbarHostState.showSnackbar(
                                    "Restored ${summary.positions} positions, " +
                                        "${summary.bookmarksAdded} bookmarks, ${summary.settings} settings."
                                )
                            } catch (_: Exception) {
                                snackbarHostState.showSnackbar("Couldn't read file. Pick a backup (.json), archive.jsonl, or bookplayer.sqlite.")
                            }
                        }
                    }
                }

                ShroviaAppShell(
                    appGraph = graph,
                    settingsViewModel = settingsViewModel,
                    settingsState = settingsState,
                    libraryViewModel = libraryViewModel,
                    historyViewModel = historyViewModel,
                    playerController = playerController,
                    repairViewModel = repairViewModel,
                    snackbarHostState = snackbarHostState,
                    pendingOpenPlayer = pendingOpenPlayer,
                    lifecycleOwner = this@MainActivity,
                    onPickFolder = pickFolder,
                    onBackupClick = { backupLauncher.launch("shrovia-backup.json") },
                    onRestoreClick = { restoreLauncher.launch(arrayOf("*/*")) }
                )

                settingsState.updateDialogInfo?.let { update ->
                    UpdatePromptDialog(
                        activity = this@MainActivity,
                        update = update,
                        kestrelEndpoint = settingsState.kestrelEndpoint,
                        repository = graph.repository,
                        httpClient = graph.sharedHttpClient,
                        settingsViewModel = settingsViewModel,
                        scope = scope
                    )
                }
            }
        }
    }
}

private inline fun <T : ViewModel> vmFactory(crossinline createFn: () -> T): ViewModelProvider.Factory =
    object : ViewModelProvider.Factory {
        override fun <VM : ViewModel> create(modelClass: Class<VM>): VM {
            @Suppress("UNCHECKED_CAST")
            return createFn() as VM
        }
    }
