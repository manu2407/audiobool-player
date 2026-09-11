package com.book.player.ui.settings

import android.content.Context
import android.net.Uri
import com.book.player.model.Bookmark
import com.book.player.playback.PlaybackPrepCache
import com.book.player.playback.PlayerController
import com.book.player.repository.AudioboolRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Single-file library backup/restore (features.md Data ownership P1).
 *
 * What is backed up: saved positions (from the existing books listing),
 * bookmarks (per book via existing repository calls), global settings, and EQ
 * state — global EQ keys plus per-book `eq_preset_<bookId>` / `eq_bands_<bookId>`
 * overrides. Empty-string values are preserved as-is so a restore reproduces
 * cleared per-book overrides (revert-to-global) exactly.
 *
 * Deliberately EXCLUDED:
 * - `library_tree_uri`: a device-specific SAF grant that is meaningless (and
 *   potentially misleading) on another device or after reinstall.
 * - `entitlement_*` keys: trial clock and purchase state must never be
 *   resettable or transferable via a backup file.
 * - Cover art / audio files: this backs up *data*, not media.
 *
 * Approximations:
 * - Bookmark row ids are NOT preserved (native `addBookmark` mints new ids);
 *   identity for dedupe is (book_id, position_ms). Restoring twice therefore
 *   adds nothing the second time instead of duplicating.
 * - Positions restore only for books currently in the library; entries for
 *   unknown book ids are still written (native ignores unknown books) so a
 *   restore-before-rescan ordering does not lose data.
 * - Restore accepts only keys in [isRestorableSettingKey], so a crafted file
 *   cannot overwrite entitlement or other privileged settings.
 */
const val LIBRARY_BACKUP_VERSION = 1

private val backupJson = Json { ignoreUnknownKeys = true; prettyPrint = true }

/** Global settings keys included in the backup (see KDoc above for exclusions). */
val BACKED_UP_SETTING_KEYS: List<String> = listOf(
    "playback_speed",
    "skip_silence",
    "rewind_ms",
    "show_chapter_marks",
    "audio_eq_preset",
    "audio_eq_bands",
    "audio_loudness_enabled",
    "audio_loudness_gain",
    "audio_bass_boost_enabled",
    "audio_bass_boost_strength",
    "theme_preset",
    "library_view_mode",
    "media_button_action_single",
    "media_button_action_double",
    "media_button_action_triple"
)

@Serializable
data class PositionEntry(
    val book_id: String,
    val position_ms: Long,
    val duration_ms: Long
)

@Serializable
data class LibraryBackup(
    val version: Int = LIBRARY_BACKUP_VERSION,
    val exported_at: Long = 0L,
    val positions: List<PositionEntry> = emptyList(),
    val bookmarks: List<Bookmark> = emptyList(),
    val settings: Map<String, String> = emptyMap()
)

data class RestoreSummary(
    val positions: Int,
    val bookmarksAdded: Int,
    val bookmarksSkipped: Int,
    val settings: Int
)

/** Allowlist for restore: known globals plus per-book EQ keys. */
fun isRestorableSettingKey(key: String): Boolean =
    key in BACKED_UP_SETTING_KEYS ||
        key.startsWith(PlayerController.EQ_PRESET_PREFIX) ||
        key.startsWith(PlayerController.EQ_BANDS_PREFIX)

/** Builds the backup from existing tables/calls only — no migrations. */
suspend fun buildBackup(repository: AudioboolRepository): LibraryBackup = withContext(Dispatchers.IO) {
    repository.fetchBooks()
    val books = repository.books.value
    val positions = books.mapNotNull { book ->
        val position = book.resume_position_ms
        if (position != null && position > 0L) {
            PositionEntry(book_id = book.book_id, position_ms = position, duration_ms = book.duration_ms)
        } else null
    }
    val bookmarks = mutableListOf<Bookmark>()
    for (book in books) {
        try {
            bookmarks += repository.fetchBookmarks(book.book_id)
        } catch (_: Exception) {
            // One unreadable book must not fail the whole backup.
        }
    }
    val settings = mutableMapOf<String, String>()
    for (key in BACKED_UP_SETTING_KEYS) {
        try {
            // Non-null (even "") is meaningful; null means never set.
            repository.getSetting(key)?.let { settings[key] = it }
        } catch (_: Exception) { }
    }
    for (book in books) {
        for (prefix in listOf(PlayerController.EQ_PRESET_PREFIX, PlayerController.EQ_BANDS_PREFIX)) {
            try {
                repository.getSetting(prefix + book.book_id)?.let { settings[prefix + book.book_id] = it }
            } catch (_: Exception) { }
        }
    }
    LibraryBackup(
        version = LIBRARY_BACKUP_VERSION,
        exported_at = System.currentTimeMillis(),
        positions = positions,
        bookmarks = bookmarks,
        settings = settings
    )
}

/**
 * Writes [buildBackup] output to a SAF CreateDocument [uri].
 *
 * @return the backup (for user-facing counts); throws on IO failure.
 */
suspend fun exportBackup(
    repository: AudioboolRepository,
    context: Context,
    uri: Uri
): LibraryBackup = withContext(Dispatchers.IO) {
    val backup = buildBackup(repository)
    val bytes = backupJson.encodeToString(LibraryBackup.serializer(), backup).toByteArray(Charsets.UTF_8)
    val out = context.contentResolver.openOutputStream(uri)
        ?: throw IllegalStateException("Cannot open backup destination")
    out.use { it.write(bytes) }
    backup
}

/**
 * Reads a backup file from a SAF OpenDocument [uri] and applies it via existing
 * repository methods. Forward-incompatible (`version` newer than
 * [LIBRARY_BACKUP_VERSION]) files are rejected rather than partially applied.
 *
 * @return counts for user-facing feedback; throws on unreadable/foreign files.
 */
suspend fun importBackup(
    repository: AudioboolRepository,
    context: Context,
    uri: Uri
): RestoreSummary = withContext(Dispatchers.IO) {
    val text = context.contentResolver.openInputStream(uri)?.use { stream ->
        stream.readBytes().toString(Charsets.UTF_8)
    } ?: throw IllegalStateException("Cannot open backup file")
    val backup = try {
        backupJson.decodeFromString(LibraryBackup.serializer(), text)
    } catch (e: Exception) {
        throw IllegalArgumentException("Not an Audiobool backup file", e)
    }
    if (backup.version > LIBRARY_BACKUP_VERSION) {
        throw IllegalArgumentException("Unsupported backup version ${backup.version}")
    }
    var positions = 0
    var bookmarksAdded = 0
    var bookmarksSkipped = 0
    var settings = 0
    for (entry in backup.positions) {
        try {
            if (entry.position_ms <= 0L) continue
            repository.savePlaybackState(entry.book_id, entry.position_ms, entry.duration_ms)
            // Restored resume must take effect immediately, not after cache expiry.
            PlaybackPrepCache.invalidate(entry.book_id)
            positions++
        } catch (_: Exception) { }
    }
    // Dedupe guard: (book_id, position_ms) identity, since row ids are not preserved.
    val seenByBook = mutableMapOf<String, MutableSet<Long>>()
    for (bookmark in backup.bookmarks) {
        try {
            if (bookmark.position_ms < 0L) continue
            val seen = seenByBook.getOrPut(bookmark.book_id) {
                repository.fetchBookmarks(bookmark.book_id).map { it.position_ms }.toMutableSet()
            }
            if (seen.add(bookmark.position_ms)) {
                repository.addBookmark(bookmark.book_id, bookmark.position_ms, bookmark.note)
                bookmarksAdded++
            } else {
                bookmarksSkipped++
            }
        } catch (_: Exception) { }
    }
    for ((key, value) in backup.settings) {
        if (!isRestorableSettingKey(key)) continue
        try {
            repository.setSetting(key, value)
            settings++
        } catch (_: Exception) { }
    }
    try {
        repository.fetchBooks()
    } catch (_: Exception) { }
    RestoreSummary(
        positions = positions,
        bookmarksAdded = bookmarksAdded,
        bookmarksSkipped = bookmarksSkipped,
        settings = settings
    )
}
