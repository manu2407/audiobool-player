package com.shrovia.player

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * One-shot seeder for benchmark library — inserts [count] synthetic books directly into
 * shrovia.sqlite so ScrollBenchmark has something to scroll. Keeps the watcher happy
 * by using real file paths under /storage/emulated/0/BookSeed/ (created if missing).
 *
 * Run:
 *   ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.shrovia.player.SeedLibraryTest
 * or:
 *   adb shell am instrument -w -e class com.shrovia.player.SeedLibraryTest com.shrovia.player.test/androidx.test.runner.AndroidJUnitRunner
 */
@RunWith(AndroidJUnit4::class)
class SeedLibraryTest {

    @Test
    fun seed500() = seed(500)

    @Test
    fun seed100() = seed(100)

    @Test
    fun clearAndSeed500() {
        clear()
        seed(500)
    }

    private fun seed(count: Int) {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val dbFile = File(ctx.filesDir, "shrovia.sqlite")
        // Ensure DB is created by opening the store once via NativeBridge (in case first run)
        try { com.shrovia.player.bridge.NativeBridge.openLibraryStore(dbFile.absolutePath) } catch (_: Throwable) {}
        val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
        // Ensure seed folder exists on shared storage — scanner would otherwise mark books as missing
        // but for pure DB scroll we just need file_path to exist; create empty files so cover healing doesn't crash
        val seedDir = File("/storage/emulated/0/BookSeed")
        seedDir.mkdirs()
        // Also ensure covers dir exists
        File(ctx.filesDir, "covers").mkdirs()

        val now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            for (i in 1..count) {
                val bookId = "seed-%05d".format(i)
                val title = "Benchmark Book %04d — The Long Title That Wraps and Tests Ellipsis and Grid Layout Performance Under Load".format(i)
                val author = "Author %03d".format(i % 50)
                val filePath = File(seedDir, "book_%05d.mp3".format(i)).absolutePath
                val fingerprint = "seed-fp-%05d-%08x".format(i, title.hashCode())
                val durationMs = 3_600_000L + (i % 7) * 600_000L // 1h .. 2h
                val fileSize = 120_000_000L + (i % 13) * 5_000_000L
                val addedAt = now - (count - i) * 1000L
                // Create empty file so MediaMetadataRetriever doesn't crash on missing
                try { File(filePath).createNewFile() } catch (_: Exception) {}

                db.execSQL(
                    "INSERT OR REPLACE INTO books (book_id, title, author, narrator, series, duration_ms, cover_art_path, added_at, last_played_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    arrayOf(bookId, title, author, "Narrator ${i % 20}", if (i % 3 == 0) "Series ${i % 10}" else null, durationMs, null as String?, addedAt, if (i % 4 == 0) now - i * 10000L else null)
                )
                db.execSQL(
                    "INSERT OR REPLACE INTO book_files (file_path, book_id, fingerprint, format, file_size, modified_at) VALUES (?, ?, ?, ?, ?, ?)",
                    arrayOf(filePath, bookId, fingerprint, "mp3", fileSize, now)
                )
                // 30% have playback_state so Continue Listening has content
                if (i % 3 == 0) {
                    db.execSQL(
                        "INSERT OR REPLACE INTO playback_state (book_id, position_ms, duration_ms, updated_at, playback_speed) VALUES (?, ?, ?, ?, ?)",
                        arrayOf(bookId, durationMs / 3, durationMs, now, 1.0)
                    )
                }
                // Every 5th has 10 bookmarks (Pro limit smoke)
                if (i % 5 == 0) {
                    for (b in 1..3) {
                        db.execSQL(
                            "INSERT INTO bookmarks (book_id, position_ms, note, created_at, updated_at) VALUES (?, ?, ?, ?, ?)",
                            arrayOf(bookId, b * durationMs / 4, "Note $b for $title", now, now)
                        )
                    }
                }
            }
            // Seed a library_scan_state so UI doesn't show "no folder"
            db.execSQL("INSERT OR REPLACE INTO library_scan_state (id, root_path, last_scan_at) VALUES (1, ?, ?)", arrayOf(seedDir.absolutePath, now))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
            db.close()
        }
        // Verify
        val verifyDb = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        val c = verifyDb.rawQuery("SELECT count(*) FROM books", null)
        c.moveToFirst()
        val total = c.getInt(0)
        c.close(); verifyDb.close()
        println("Seeded $count books, total now $total in ${dbFile.absolutePath}")
        // Also log to instrumentation status
        val instr = InstrumentationRegistry.getInstrumentation()
        val bundle = android.os.Bundle().apply { putString("seeded", "$total") }
        instr.sendStatus(0, bundle)
    }

    private fun clear() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val dbFile = File(ctx.filesDir, "shrovia.sqlite")
        try { com.shrovia.player.bridge.NativeBridge.openLibraryStore(dbFile.absolutePath) } catch (_: Throwable) {}
        val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
        db.execSQL("DELETE FROM bookmarks")
        db.execSQL("DELETE FROM playback_state")
        db.execSQL("DELETE FROM waveforms")
        db.execSQL("DELETE FROM chapters")
        db.execSQL("DELETE FROM book_files")
        db.execSQL("DELETE FROM books")
        db.close()
        println("Cleared library")
    }
}
