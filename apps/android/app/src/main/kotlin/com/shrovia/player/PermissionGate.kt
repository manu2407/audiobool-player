package com.shrovia.player

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import com.shrovia.player.repository.SettingsKeys
import com.shrovia.player.repository.ShroviaRepository
import com.shrovia.player.ui.library.LibraryViewModel
import com.shrovia.player.util.StoragePathResolver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.File

/**
 * Returns a lambda that checks runtime audio-storage permissions before
 * opening Android's document-tree folder picker.
 */
@Composable
fun rememberFolderPickerAction(
    activity: ComponentActivity,
    repository: ShroviaRepository,
    libraryViewModel: LibraryViewModel,
    snackbarHostState: SnackbarHostState,
    scope: CoroutineScope
): () -> Unit {
    val treeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        uri?.let {
            // Resolve first: only persist the grant/setting once the pick is a
            // readable directory, so a bad re-pick can't clobber a previously
            // working library tree URI.
            val resolvedPath = StoragePathResolver.resolveTreeUri(activity, it)
            when {
                resolvedPath == null -> scope.launch {
                    snackbarHostState.showSnackbar(
                        "That folder type isn't supported yet. Pick a folder on phone storage or your SD card."
                    )
                }
                File(resolvedPath).isDirectory -> {
                    val granted = runCatching {
                        activity.contentResolver.takePersistableUriPermission(
                            it,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        )
                    }.isSuccess
                    if (granted) {
                        scope.launch { repository.setSetting(SettingsKeys.LIBRARY_TREE_URI, it.toString()) }
                        libraryViewModel.onFolderSelected(resolvedPath)
                    } else {
                        scope.launch {
                            snackbarHostState.showSnackbar("Android refused persistent access to that folder. Try picking it again.")
                        }
                    }
                }
                else -> scope.launch {
                    snackbarHostState.showSnackbar("Found the folder but Android won't let us read it. Try picking it again.")
                }
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.all { it }) {
            treeLauncher.launch(null)
        } else {
            scope.launch { snackbarHostState.showSnackbar("Storage permission is needed to scan audiobooks.") }
        }
    }

    return {
        val needed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            listOf(Manifest.permission.READ_MEDIA_AUDIO)
                .filter { activity.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        } else {
            listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
                .filter { activity.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        }
        if (needed.isEmpty()) {
            treeLauncher.launch(null)
        } else {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }
}
