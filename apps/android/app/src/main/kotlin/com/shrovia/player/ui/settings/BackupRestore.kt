package com.shrovia.player.ui.settings

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.util.Log
import com.shrovia.player.ShroviaApp
import com.shrovia.player.kestrel.KestrelKeys
import com.shrovia.player.model.Bookmark
import com.shrovia.player.playback.PlaybackPrepCache
import com.shrovia.player.playback.PlaybackService
import com.shrovia.player.playback.PlayerController
import com.shrovia.player.playback.PlayerRef
import com.shrovia.player.repository.SettingsKeys
import com.shrovia.player.repository.ShroviaRepository
import com.shrovia.player.ui.theme.ThemePreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Single-file library backup & legacy restorer (features.md Data ownership P1).
 *
 * Supports restoring from:
 * - Current Shrovia backup JSON (`LibraryBackup` v1)
 * - Legacy BookPlayer / Audiobool / Shrovia v0.1 backup JSON (strips removed discovery/bridge keys)
 * - Legacy SQLite databases (`bookplayer.sqlite` / `*.db` / `*.sqlite`) directly on device
 * - Finished-book archive logs (`BookPlayer/DataStatics/archive.jsonl`)
 */
const val LIBRARY_BACKUP_VERSION = 1

private val backupJson = Json { ignoreUnknownKeys = true; prettyPrint = true }
private val SQLITE_MAGIC = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

/** Global settings keys included in the backup (see exclusions above). */
val BACKED_UP_SETTING_KEYS: List<String> = listOf(
    SettingsKeys.PLAYBACK_SPEED,
    SettingsKeys.SKIP_SILENCE,
    SettingsKeys.REWIND_MS,
    SettingsKeys.SHOW_CHAPTER_MARKS,
    SettingsKeys.AUDIO_EQ_PRESET,
    SettingsKeys.AUDIO_EQ_BANDS,
    SettingsKeys.AUDIO_LOUDNESS_ENABLED,
    SettingsKeys.AUDIO_LOUDNESS_GAIN,
    SettingsKeys.AUDIO_BASS_BOOST_ENABLED,
    SettingsKeys.AUDIO_BASS_BOOST_STRENGTH,
    SettingsKeys.THEME_PRESET,
    SettingsKeys.LIBRARY_VIEW_MODE,
    SettingsKeys.DEFAULT_LIBRARY_TAB,
    SettingsKeys.ONBOARDING_COMPLETED,
    SettingsKeys.MEDIA_BUTTON_ACTION_SINGLE,
    SettingsKeys.MEDIA_BUTTON_ACTION_DOUBLE,
    SettingsKeys.MEDIA_BUTTON_ACTION_TRIPLE,
    SettingsKeys.PLUGIN_ENABLED_KESTREL,
    KestrelKeys.STREAM_DELIVERY_MODE_KEY,
    KestrelKeys.STREAM_CACHE_CAP_MB_KEY,
    KestrelKeys.KESTREL_ADVANCED_UI_KEY,
    KestrelKeys.AUDIO_OFFLOAD_ENABLED_KEY,
    KestrelKeys.BEDTIME_GUARD_MINUTES_KEY,
    KestrelKeys.KESTREL_ENDPOINT_KEY,
    KestrelKeys.KESTREL_LAN_BOOKMARK_KEY,
    KestrelKeys.KESTREL_TAILSCALE_SHORTCUT_KEY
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

@Serializable
internal data class LegacyArchiveEntry(
    val book_id: String = "",
    val duration_ms: Long = 0L
)

data class RestoreSummary(
    val positions: Int,
    val bookmarksAdded: Int,
    val bookmarksSkipped: Int,
    val settings: Int
)

/** Allowlist for restore: known globals plus per-book EQ / skip-silence / speed keys. */
fun isRestorableSettingKey(key: String): Boolean =
    key in BACKED_UP_SETTING_KEYS ||
        key.startsWith(PlayerController.EQ_PRESET_PREFIX) ||
        key.startsWith(PlayerController.EQ_BANDS_PREFIX) ||
        key.startsWith(PlayerController.SKIP_SILENCE_BOOK_PREFIX) ||
        key.startsWith(PlayerController.BOOK_SPEED_PREFIX)

/** Filters and normalizes settings from both current and legacy backups. */
internal fun sanitizeRestorableSettings(raw: Map<String, String>): Map<String, String> {
    val validThemes = ThemePreset.entries.mapTo(mutableSetOf()) { it.name }
    val out = linkedMapOf<String, String>()
    for ((key, value) in raw) {
        if (!isRestorableSettingKey(key)) continue
        out[key] = when (key) {
            "theme_preset" -> if (value !in validThemes) ThemePreset.MoonlitKingdom.name else value
            KestrelKeys.STREAM_DELIVERY_MODE_KEY -> KestrelKeys.parseDeliveryMode(value).name
            KestrelKeys.STREAM_CACHE_CAP_MB_KEY ->
                (value.toIntOrNull()?.coerceIn(64, 256) ?: KestrelKeys.DEFAULT_STREAM_CACHE_CAP_MB).toString()
            KestrelKeys.AUDIO_OFFLOAD_ENABLED_KEY ->
                (value.toBooleanStrictOrNull() ?: true).toString()
            KestrelKeys.KESTREL_ADVANCED_UI_KEY ->
                (value.toBooleanStrictOrNull() ?: false).toString()
            KestrelKeys.BEDTIME_GUARD_MINUTES_KEY ->
                (value.toIntOrNull()?.coerceAtLeast(0) ?: 0).toString()
            else -> value
        }
    }
    return out
}

internal fun isSqliteHeader(bytes: ByteArray): Boolean {
    if (bytes.size < SQLITE_MAGIC.size) return false
    for (i in SQLITE_MAGIC.indices) {
        if (bytes[i] != SQLITE_MAGIC[i]) return false
    }
    return true
}

/** Parses either a JSON `LibraryBackup` or a newline-delimited `archive.jsonl` text payload. */
internal fun parseBackupText(text: String): LibraryBackup {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) {
        throw IllegalArgumentException("Empty backup file")
    }
    // Check single JSON object (`LibraryBackup`) first if it doesn't contain multiple archive lines
    if (trimmed.startsWith("{")) {
        val singleBackup = try {
            val parsed = backupJson.decodeFromString(LibraryBackup.serializer(), trimmed)
            // Distinguish `LibraryBackup` from a single-line `archive.jsonl` row (which has `book_id` at root).
            if (parsed.positions.isNotEmpty() || parsed.bookmarks.isNotEmpty() || parsed.settings.isNotEmpty() || trimmed.contains("\"version\"")) {
                parsed
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
        if (singleBackup != null) {
            if (singleBackup.version > LIBRARY_BACKUP_VERSION) {
                throw IllegalArgumentException("Unsupported backup version ${singleBackup.version}")
            }
            return singleBackup.copy(settings = sanitizeRestorableSettings(singleBackup.settings))
        }
    }

    // Fallback: BookPlayer/DataStatics/archive.jsonl (one JSON object per completed book line)
    val archivePositions = mutableListOf<PositionEntry>()
    for (line in trimmed.lineSequence()) {
        val clean = line.trim()
        if (clean.isEmpty()) continue
        val entry = try {
            backupJson.decodeFromString(LegacyArchiveEntry.serializer(), clean)
        } catch (e: Exception) {
            throw IllegalArgumentException("Not a valid Shrovia backup or archive file", e)
        }
        if (entry.book_id.isNotBlank() && entry.duration_ms > 0L) {
            archivePositions += PositionEntry(
                book_id = entry.book_id,
                position_ms = entry.duration_ms,
                duration_ms = entry.duration_ms
            )
        }
    }
    if (archivePositions.isEmpty()) {
        throw IllegalArgumentException("No restorable entries found in file")
    }
    return LibraryBackup(
        version = LIBRARY_BACKUP_VERSION,
        exported_at = System.currentTimeMillis(),
        positions = archivePositions
    )
}

/** Reads positions, bookmarks, settings, and per-book playback speeds from a legacy SQLite DB. */
private fun readBackupFromSqlite(dbFile: File): LibraryBackup {
    val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
    return db.use { conn ->
        val tables = mutableSetOf<String>()
        conn.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { c ->
            while (c.moveToNext()) tables += c.getString(0)
        }
        if ("playback_state" !in tables && "bookmarks" !in tables && "settings" !in tables) {
            throw IllegalArgumentException("SQLite file is not a BookPlayer/Shrovia database")
        }

        val positions = mutableListOf<PositionEntry>()
        val rawSettings = linkedMapOf<String, String>()

        if ("playback_state" in tables) {
            val cols = mutableSetOf<String>()
            conn.rawQuery("PRAGMA table_info(playback_state)", null).use { c ->
                while (c.moveToNext()) cols += c.getString(1)
            }
            val speedSelect = if ("playback_speed" in cols) "ps.playback_speed" else "1.0"
            val query = if ("books" in tables) {
                "SELECT ps.book_id, ps.position_ms, MAX(ps.duration_ms, COALESCE(b.duration_ms, 0)), $speedSelect " +
                    "FROM playback_state ps LEFT JOIN books b ON b.book_id = ps.book_id"
            } else {
                "SELECT ps.book_id, ps.position_ms, ps.duration_ms, $speedSelect FROM playback_state ps"
            }
            conn.rawQuery(query, null).use { c ->
                while (c.moveToNext()) {
                    val bookId = c.getString(0) ?: continue
                    val posMs = c.getLong(1)
                    val durMs = c.getLong(2).coerceAtLeast(0L)
                    val speed = c.getDouble(3)
                    if (posMs > 0L) {
                        positions += PositionEntry(book_id = bookId, position_ms = posMs, duration_ms = durMs)
                    }
                    if (speed > 0.0 && (speed < 0.999 || speed > 1.001)) {
                        rawSettings[PlayerController.BOOK_SPEED_PREFIX + bookId] = speed.toString()
                    }
                }
            }
        }

        val bookmarks = mutableListOf<Bookmark>()
        if ("bookmarks" in tables) {
            conn.rawQuery(
                "SELECT id, book_id, position_ms, note, created_at, updated_at FROM bookmarks ORDER BY created_at",
                null
            ).use { c ->
                while (c.moveToNext()) {
                    val bookId = c.getString(1) ?: continue
                    val posMs = c.getLong(2)
                    if (posMs >= 0L) {
                        bookmarks += Bookmark(
                            id = c.getLong(0),
                            book_id = bookId,
                            position_ms = posMs,
                            note = c.getString(3),
                            created_at = c.getLong(4),
                            updated_at = c.getLong(5)
                        )
                    }
                }
            }
        }

        if ("settings" in tables) {
            conn.rawQuery("SELECT key, value FROM settings", null).use { c ->
                while (c.moveToNext()) {
                    val key = c.getString(0) ?: continue
                    val value = c.getString(1) ?: ""
                    rawSettings[key] = value
                }
            }
        }

        LibraryBackup(
            version = LIBRARY_BACKUP_VERSION,
            exported_at = System.currentTimeMillis(),
            positions = positions,
            bookmarks = bookmarks,
            settings = sanitizeRestorableSettings(rawSettings)
        )
    }
}

/** Builds the backup from existing tables/calls only — no migrations. */
suspend fun buildBackup(repository: ShroviaRepository): LibraryBackup = withContext(Dispatchers.IO) {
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
        } catch (e: Exception) {
            // One unreadable book must not fail the whole backup.
            Log.w("BackupRestore", "Failed to fetch bookmarks for ${book.book_id} during backup", e)
        }
    }
    val settings = mutableMapOf<String, String>()
    for (key in BACKED_UP_SETTING_KEYS) {
        try {
            repository.getSetting(key)?.let { settings[key] = it }
        } catch (e: Exception) {
            Log.w("BackupRestore", "Failed to read setting '$key' during backup", e)
        }
    }
    for (book in books) {
        for (prefix in listOf(
            PlayerController.EQ_PRESET_PREFIX,
            PlayerController.EQ_BANDS_PREFIX,
            PlayerController.SKIP_SILENCE_BOOK_PREFIX
        )) {
            try {
                repository.getSetting(prefix + book.book_id)?.let { settings[prefix + book.book_id] = it }
            } catch (e: Exception) {
                Log.w("BackupRestore", "Failed to read setting '$prefix${book.book_id}' during backup", e)
            }
        }
        try {
            val speed = repository.getPlaybackSpeed(book.book_id)
            if (speed > 0.0 && (speed < 0.999 || speed > 1.001)) {
                settings[PlayerController.BOOK_SPEED_PREFIX + book.book_id] = speed.toString()
            }
        } catch (e: Exception) {
            Log.w("BackupRestore", "Failed to read playback speed for ${book.book_id} during backup", e)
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
    repository: ShroviaRepository,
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
 * Reads a Shrovia backup JSON, legacy BookPlayer JSON/JSONL archive, or legacy
 * SQLite database (`bookplayer.sqlite` / `.db`) from [uri] and applies it safely.
 */
suspend fun importBackup(
    repository: ShroviaRepository,
    context: Context,
    uri: Uri
): RestoreSummary = withContext(Dispatchers.IO) {
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        ?: throw IllegalStateException("Cannot open backup file")

    val backup = if (isSqliteHeader(bytes)) {
        val tempDb = File.createTempFile("shrovia_legacy_import_", ".sqlite", context.cacheDir)
        try {
            tempDb.writeBytes(bytes)
            readBackupFromSqlite(tempDb)
        } finally {
            tempDb.delete()
        }
    } else {
        parseBackupText(bytes.toString(Charsets.UTF_8))
    }

    var positions = 0
    var bookmarksAdded = 0
    var bookmarksSkipped = 0
    var settings = 0
    for (entry in backup.positions) {
        try {
            if (entry.position_ms <= 0L) continue
            repository.savePlaybackState(entry.book_id, entry.position_ms, entry.duration_ms)
            PlaybackPrepCache.invalidate(entry.book_id)
            positions++
        } catch (e: Exception) {
            Log.w("BackupRestore", "Failed to restore position for ${entry.book_id}", e)
        }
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
        } catch (e: Exception) {
            bookmarksSkipped++
            Log.w("BackupRestore", "Failed to restore bookmark for ${bookmark.book_id} at ${bookmark.position_ms}ms", e)
        }
    }
    for ((key, value) in backup.settings) {
        if (!isRestorableSettingKey(key)) continue
        try {
            if (key.startsWith(PlayerController.BOOK_SPEED_PREFIX)) {
                val bookId = key.removePrefix(PlayerController.BOOK_SPEED_PREFIX)
                val speed = value.toDoubleOrNull()
                if (bookId.isNotEmpty() && speed != null && speed > 0.0) {
                    repository.savePlaybackSpeed(bookId, speed)
                    PlaybackPrepCache.invalidate(bookId)
                    settings++
                }
                continue
            }
            repository.setSetting(key, value)
            settings++
            val app = context.applicationContext as? ShroviaApp
            when (key) {
                KestrelKeys.STREAM_DELIVERY_MODE_KEY -> {
                    app?.chapterCacheManager?.setDeliveryMode(KestrelKeys.parseDeliveryMode(value))
                }
                KestrelKeys.STREAM_CACHE_CAP_MB_KEY -> {
                    value.toIntOrNull()?.let { app?.chapterCacheManager?.updateMaxCapMb(it) }
                }
                KestrelKeys.AUDIO_OFFLOAD_ENABLED_KEY -> {
                    PlaybackService.userOffloadPreference = value.toBooleanStrictOrNull() ?: true
                    PlayerRef.onRefreshOffloadPolicy?.invoke()
                }
                KestrelKeys.BEDTIME_GUARD_MINUTES_KEY -> {
                    PlayerRef.onBedtimeGuardChanged?.invoke(value.toIntOrNull() ?: 0)
                }
            }
        } catch (e: Exception) {
            Log.w("BackupRestore", "Failed to restore setting '$key'", e)
        }
    }
    try {
        repository.fetchBooks()
    } catch (e: Exception) {
        Log.w("BackupRestore", "Failed to refresh books after backup restore", e)
    }
    RestoreSummary(
        positions = positions,
        bookmarksAdded = bookmarksAdded,
        bookmarksSkipped = bookmarksSkipped,
        settings = settings
    )
}
