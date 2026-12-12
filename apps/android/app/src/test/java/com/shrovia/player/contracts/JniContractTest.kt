package com.shrovia.player.contracts

import com.shrovia.player.bridge.JsonResponse
import com.shrovia.player.model.BookSummary
import com.shrovia.player.model.LibraryWatchEvent
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Offline JNI contract tests: decode the golden fixtures in repo-root
 * `contracts/jni/` (the same files the Rust `shrovia_jni` tests serialize
 * against) into the Kotlin models. See docs/JNI_BRIDGE.md.
 *
 * JSON config mirrors the production instance in ShroviaRepository.
 */
class JniContractTest {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = true
    }

    /** Walks up from `user.dir` until `contracts/jni/<name>` is found. */
    private fun fixture(name: String): String {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").canonicalFile
        while (dir != null) {
            val candidate = File(dir, "contracts/jni/$name")
            if (candidate.exists()) return candidate.readText()
            dir = dir.parentFile
        }
        throw AssertionError(
            "contracts/jni/$name not found walking up from user.dir=${System.getProperty("user.dir")}"
        )
    }

    @Test
    fun `book summary fixture decodes with key fields`() {
        val book = json.decodeFromString<BookSummary>(fixture("book_summary.json"))

        assertEquals("book-0001", book.book_id)
        assertEquals("The Left Hand of Darkness", book.title)
        assertEquals("Ursula K. Le Guin", book.author)
        assertEquals("Hainish Cycle", book.series)
        assertEquals(4.0, book.series_position!!, 0.0)
        assertEquals("m4b", book.format)
        assertEquals(46_800_000L, book.duration_ms)
        assertEquals(12_345_678L, book.resume_position_ms)
        assertEquals(1_760_000_000_000L, book.last_played_at)
        assertTrue(book.is_favorite)
    }

    @Test
    fun `library watch event fixture decodes with fields`() {
        val event = json.decodeFromString<LibraryWatchEvent>(fixture("library_watch_event.json"))

        assertEquals(
            listOf(
                "/library/The Left Hand of Darkness.m4b",
                "/library/new-book.m4b"
            ),
            event.changed_paths
        )
        assertEquals(1, event.added_count)
        assertEquals(0, event.removed_count)
        assertEquals(1, event.duplicate_count)
        assertEquals(0, event.failure_count)
        assertNull(event.error)
    }

    @Test
    fun `success envelope decodes ok true with matching data`() {
        val parsed = json.decodeFromString<JsonResponse<BookSummary>>(
            fixture("json_response_success.json")
        )

        assertTrue(parsed.ok)
        assertNull(parsed.error)
        val data = parsed.data
        assertEquals("book-0001", data?.book_id)
        assertEquals("The Left Hand of Darkness", data?.title)
        assertEquals(12_345_678L, data?.resume_position_ms)
    }

    @Test
    fun `error envelope decodes ok false null data and raw has no data key`() {
        val raw = fixture("json_response_error.json")
        val parsed = json.decodeFromString<JsonResponse<BookSummary>>(raw)

        assertFalse(parsed.ok)
        assertNull(parsed.data)
        assertEquals("library folder does not exist: /library", parsed.error)
        assertFalse("error fixture must not contain a \"data\" key", raw.contains("\"data\""))
    }
}
