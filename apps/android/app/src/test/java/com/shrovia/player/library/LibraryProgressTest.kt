package com.shrovia.player.library

import com.shrovia.player.model.BookSummary
import com.shrovia.player.repository.PlaybackProgress
import com.shrovia.player.repository.mergeProgressIntoBooks
import com.shrovia.player.ui.library.LibraryCategory
import com.shrovia.player.ui.library.SortOption
import com.shrovia.player.ui.library.bookProgress
import com.shrovia.player.ui.library.isFinished
import com.shrovia.player.ui.library.matchesCategory
import com.shrovia.player.ui.library.toSql
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the pure Library helpers: progress math, completion
 * detection, category matching and the UI-sort to SQL-sort mapping.
 */
class LibraryProgressTest {

    private fun book(
        position: Long? = null,
        duration: Long = 3_600_000L,
        lastPlayed: Long? = null,
        favorite: Boolean = false
    ) = BookSummary(
        book_id = "b1",
        file_path = "/lib/b.m4b",
        fingerprint = "fp",
        title = "T",
        duration_ms = duration,
        format = "m4b",
        file_size = 100L,
        modified_at = 0L,
        added_at = 0L,
        last_played_at = lastPlayed,
        resume_position_ms = position,
        is_favorite = favorite
    )

    @Test
    fun `progress is null without a saved position`() {
        assertNull(bookProgress(book(position = null)))
    }

    @Test
    fun `progress is a clamped fraction`() {
        assertEquals(0.5f, bookProgress(book(position = 1_800_000L))!!)
        assertEquals(0f, bookProgress(book(position = -10L))!!)
        assertEquals(1f, bookProgress(book(position = 9_999_999L))!!)
    }

    @Test
    fun `progress needs a positive duration`() {
        assertNull(bookProgress(book(position = 100L, duration = 0L)))
    }

    @Test
    fun `finished means within the last two seconds`() {
        assertTrue(isFinished(book(position = 3_599_000L)))
        assertTrue(isFinished(book(position = 3_600_000L)))
        assertFalse(isFinished(book(position = 3_000_000L)))
        assertFalse(isFinished(book(position = null)))
        assertFalse(isFinished(book(position = 100L, duration = 0L)))
    }

    @Test
    fun `in progress excludes finished books`() {
        val done = book(position = 3_599_500L, lastPlayed = 5L)
        assertTrue(matchesCategory(done, LibraryCategory.Finished))
        assertFalse(matchesCategory(done, LibraryCategory.InProgress))

        val started = book(position = 1_000L, lastPlayed = 5L)
        assertTrue(matchesCategory(started, LibraryCategory.InProgress))
        assertFalse(matchesCategory(started, LibraryCategory.Finished))

        val fresh = book()
        assertFalse(matchesCategory(fresh, LibraryCategory.InProgress))
        assertTrue(matchesCategory(fresh, LibraryCategory.All))
        assertTrue(matchesCategory(fresh, LibraryCategory.Local))
        assertFalse(matchesCategory(fresh, LibraryCategory.Streaming))

        val streamed = BookSummary(
            book_id = "s1",
            file_path = "http://100.96.216.112:8484/api/v1/books/abc/stream",
            fingerprint = "fp2",
            title = "Stream Book",
            duration_ms = 3600000L,
            format = "m4b",
            file_size = 0L,
            modified_at = 0L,
            added_at = 0L
        )
        assertTrue(matchesCategory(streamed, LibraryCategory.Streaming))
        assertFalse(matchesCategory(streamed, LibraryCategory.Local))
    }

    @Test
    fun `favorites filter follows the flag`() {
        assertTrue(matchesCategory(book(favorite = true), LibraryCategory.Favorites))
        assertFalse(matchesCategory(book(favorite = false), LibraryCategory.Favorites))
    }

    @Test
    fun `sort options map to SQL columns`() {
        assertEquals("added_at" to true, SortOption.RecentlyAdded.toSql())
        assertEquals("title" to false, SortOption.Title.toSql())
        assertEquals("author" to false, SortOption.Author.toSql())
        assertEquals("duration_ms" to true, SortOption.Duration.toSql())
        assertEquals("file_size" to true, SortOption.Size.toSql())
    }

    @Test
    fun `mergeProgressIntoBooks overlays only books with buffered progress`() {
        val original = listOf(
            book(position = 100L, lastPlayed = 10L).copy(book_id = "b1"),
            book(position = 500L, lastPlayed = 20L).copy(book_id = "b2")
        )
        val merged = mergeProgressIntoBooks(
            original,
            mapOf("b1" to PlaybackProgress("b1", positionMs = 45_000L, durationMs = 3_600_000L, updatedAt = 999L))
        )
        assertEquals(2, merged.size)
        assertEquals(45_000L, merged[0].resume_position_ms)
        assertEquals(999L, merged[0].last_played_at)
        assertEquals(500L, merged[1].resume_position_ms)
        assertEquals(20L, merged[1].last_played_at)
    }
}
