package com.shrovia.player.settings

import com.shrovia.player.model.BookSummary
import com.shrovia.player.ui.settings.analyzeLibraryCleanup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private fun book(
    id: String,
    path: String,
    fingerprint: String = "fp-$id",
    title: String = "Title $id",
    author: String? = "Author"
): BookSummary = BookSummary(
    book_id = id,
    file_path = path,
    fingerprint = fingerprint,
    title = title,
    author = author,
    duration_ms = 3_600_000L,
    format = "m4b",
    file_size = 100L,
    modified_at = 0L,
    added_at = 0L
)

class LibraryCleanupTest {

    @Test
    fun `clean library reports no issues`() {
        val books = listOf(
            book("a", "/books/a.m4b", fingerprint = "fp-a", title = "Alpha"),
            book("b", "/books/b.m4b", fingerprint = "fp-b", title = "Beta")
        )
        val report = analyzeLibraryCleanup(books) { true }
        assertTrue(report.isClean)
        assertTrue(report.invalid.isEmpty())
        assertTrue(report.duplicateGroups.isEmpty())
    }

    @Test
    fun `missing files are reported as invalid`() {
        val books = listOf(
            book("a", "/books/a.m4b"),
            book("gone", "/books/gone.m4b")
        )
        val report = analyzeLibraryCleanup(books) { path -> path != "/books/gone.m4b" }
        assertFalse(report.isClean)
        assertEquals(1, report.invalid.size)
        assertEquals("gone", report.invalid.first().book_id)
    }

    @Test
    fun `same fingerprint is a duplicate group`() {
        val books = listOf(
            book("a", "/books/a.m4b", fingerprint = "same"),
            book("b", "/books/copy/b.m4b", fingerprint = "same")
        )
        val report = analyzeLibraryCleanup(books) { true }
        assertEquals(1, report.duplicateGroups.size)
        assertEquals(1, report.duplicateCount)
    }

    @Test
    fun `same title-author with different files is a possible duplicate`() {
        val books = listOf(
            book("a", "/books/a.m4b", fingerprint = "fp-a", title = "Dune", author = "Frank Herbert"),
            book("b", "/books/b.m4b", fingerprint = "fp-b", title = "  dune ", author = "frank herbert")
        )
        val report = analyzeLibraryCleanup(books) { true }
        assertEquals(1, report.duplicateGroups.size)
        assertEquals(2, report.duplicateGroups.first().size)
    }

    @Test
    fun `same title but different author is not a duplicate`() {
        val books = listOf(
            book("a", "/books/a.m4b", fingerprint = "fp-a", title = "It", author = "Author A"),
            book("b", "/books/b.m4b", fingerprint = "fp-b", title = "It", author = "Author B")
        )
        val report = analyzeLibraryCleanup(books) { true }
        assertTrue(report.duplicateGroups.isEmpty())
    }
}
