package com.shrovia.player.util

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import java.io.File

/**
 * Resolves a Storage Access Framework (SAF) tree URI (content://...) back to a
 * real filesystem path the native scanner can read.
 *
 * Handles:
 *  - Primary storage:   tree/primary:Audiobooks/Arc%201  -> /storage/emulated/0/Audiobooks/Arc 1
 *  - SD card volume:    tree/XXXX-XXXX:Books             -> that volume's real mount point,
 *      looked up through [StorageManager] (API 30+) with a /storage scan fallback,
 *      so OEM-specific mounts stop failing.
 *
 * Returns null for virtual providers (cloud, Downloads root, etc.) where no
 * direct path exists — callers should tell the user to pick a local folder.
 */
object StoragePathResolver {

    fun resolveTreeUri(context: Context, treeUri: Uri): String? {
        if (treeUri.scheme != "content") {
            return treeUri.path
        }

        val documentId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (_: Exception) {
            return null
        }

        // Virtual providers have no filesystem backing — fail fast with a clear caller signal.
        val knownVirtual = setOf("downloads", "home", "images", "videos", "audio", "documents")
        val volume = documentId.substringBefore(':')
        val relative = documentId.substringAfter(':', "")
        if (volume.lowercase() in knownVirtual && !File("/storage/emulated/0", relative.takeIf { it.isNotBlank() } ?: "").exists()) {
            return null
        }

        val base = when {
            volume.equals("primary", ignoreCase = true) ->
                Environment.getExternalStorageDirectory().absolutePath
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> volumeRootViaStorageManager(context, volume)
                ?: legacyVolumeRoot(volume)
                ?: return null
            else -> legacyVolumeRoot(volume) ?: return null
        }

        val resolved = if (relative.isEmpty()) base else File(base, relative).absolutePath
        return resolved.takeIf { File(it).exists() }
    }

    /** Maps a SAF volume UUID (e.g. "6236-3241") to its mounted directory. */
    private fun volumeRootViaStorageManager(context: Context, uuid: String): String? {
        val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager ?: return null
        return try {
            sm.storageVolumes
                .firstOrNull { v -> v.uuid?.equals(uuid, ignoreCase = true) == true }
                ?.directory
                ?.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Pre-R fallback: scan mounted /storage entries, skipping the emulated and
     * synthetic ones. Covers most secondary-SD layouts on older devices.
     */
    private fun legacyVolumeRoot(volume: String): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R &&
            volume.equals("primary", ignoreCase = true)
        ) {
            return Environment.getExternalStorageDirectory().absolutePath
        }
        val direct = File("/storage/$volume")
        if (direct.isDirectory) return direct.absolutePath
        val emulatedUser = File("/storage/emulated")
        return emulatedUser.listFiles()
            ?.filter { it.isDirectory && it.name != "self" && it.name != "0" && it.name != volume }
            ?.firstOrNull()
            ?.absolutePath
            ?: direct.takeIf { it.exists() }?.absolutePath
    }
}
