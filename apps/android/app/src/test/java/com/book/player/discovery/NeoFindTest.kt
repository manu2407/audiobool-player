package com.book.player.discovery

import com.book.player.discovery.catalog.CatalogBook
import com.book.player.discovery.catalog.LibexCatalogPlugin
import com.book.player.discovery.catalog.SeriesMetadata
import com.book.player.model.BookSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NeoFindTest {

    private val sampleLibrary = listOf(
        BookSummary(
            book_id = "lib-1",
            file_path = "/audiobooks/got.m4b",
            fingerprint = "fp1",
            title = "A Game of Thrones",
            author = "George R.R. Martin",
            narrator = "Roy Dotrice",
            series = "A Song of Ice and Fire",
            duration_ms = 36000000,
            format = "m4b",
            file_size = 500000000,
            modified_at = 1000,
            added_at = 1000
        ),
        BookSummary(
            book_id = "lib-2",
            file_path = "/audiobooks/dragon_tattoo.m4b",
            fingerprint = "fp2",
            title = "The Girl with the Dragon Tattoo",
            author = "Stieg Larsson",
            narrator = "Simon Vance",
            series = "Millennium Series",
            duration_ms = 32000000,
            format = "m4b",
            file_size = 400000000,
            modified_at = 1000,
            added_at = 1000
        )
    )

    private val sampleRawBooks = listOf(
        CatalogBook(
            id = "libex-random-1",
            title = "Random Space Adventure",
            author = "John Doe",
            narrator = "Jane Smith",
            series = null,
            genre = "Sci-Fi",
            description = "A generic space tale.",
            coverUrl = "https://example.com/cover1.jpg",
            rating = 4.2
        ),
        CatalogBook(
            id = "libex-grrm-3",
            title = "A Storm of Swords",
            author = "George R.R. Martin",
            narrator = "Roy Dotrice",
            series = SeriesMetadata(name = "A Song of Ice and Fire", position = 3),
            genre = "Epic Fantasy",
            description = "The bloody climax of the five kings.",
            coverUrl = "https://example.com/cover2.jpg",
            rating = 4.9
        ),
        CatalogBook(
            id = "libex-simon-vance",
            title = "Lightbringer",
            author = "Brent Weeks",
            narrator = "Simon Vance",
            series = null,
            genre = "Epic Fantasy",
            description = "Voiced by Simon Vance.",
            coverUrl = "https://example.com/cover3.jpg",
            rating = 4.5
        )
    )

    @Test
    fun `test raw global mode orders by rating without library bias`() {
        val rawResults = NeoFindEngine.processBooks(
            rawBooks = sampleRawBooks,
            libraryBooks = sampleLibrary,
            isPersonalized = false
        )

        assertEquals(3, rawResults.size)
        // Highest rating first (4.9 -> 4.5 -> 4.2)
        assertEquals("A Storm of Swords", rawResults[0].title)
        assertEquals("Lightbringer", rawResults[1].title)
        assertEquals("Random Space Adventure", rawResults[2].title)

        // Verifying raw badges
        assertTrue(rawResults[0].recommendationReason?.contains("Global Trend") == true)
        assertTrue(rawResults[1].recommendationReason?.contains("Global Trend") == true)
    }

    @Test
    fun `test personalized lens boosts series continuations and library authors`() {
        val personalizedResults = NeoFindEngine.processBooks(
            rawBooks = sampleRawBooks,
            libraryBooks = sampleLibrary,
            isPersonalized = true
        )

        assertEquals(3, personalizedResults.size)

        // A Storm of Swords matches series ("A Song of Ice and Fire") + author ("George R.R. Martin")
        val topBook = personalizedResults[0]
        assertEquals("A Storm of Swords", topBook.title)
        assertTrue(topBook.recommendationReason?.contains("A Song of Ice and Fire") == true ||
                   topBook.recommendationReason?.contains("George R.R. Martin") == true)

        // Lightbringer matches library narrator ("Simon Vance")
        val secondBook = personalizedResults[1]
        assertEquals("Lightbringer", secondBook.title)
        assertTrue(secondBook.recommendationReason?.contains("Simon Vance") == true)

        // Random book is last
        val thirdBook = personalizedResults[2]
        assertEquals("Random Space Adventure", thirdBook.title)
    }

    @Test
    fun `test dismissed books are excluded from neo-find`() {
        val dismissed = setOf("libex-random-1")
        val results = NeoFindEngine.processBooks(
            rawBooks = sampleRawBooks,
            libraryBooks = sampleLibrary,
            isPersonalized = true,
            dismissedIds = dismissed
        )

        assertEquals(2, results.size)
        assertTrue(results.none { it.id == "libex-random-1" })
    }

    @Test
    fun `test libex json parser extracts genres and ratings`() {
        val jsonPayload = """
            [
              {
                "asin": "B002V1OF70",
                "title": "Dune",
                "rating": 4.8,
                "genres": [
                  {"name": "Science Fiction & Fantasy"},
                  {"name": "Epic"}
                ],
                "authors": [{"name": "Frank Herbert"}],
                "narrators": [{"name": "Scott Brick"}]
              }
            ]
        """.trimIndent()

        val parsed = LibexCatalogPlugin.parseList(jsonPayload)
        assertEquals(1, parsed.size)
        val dune = parsed.first()
        assertEquals("Dune", dune.title)
        assertEquals("Frank Herbert", dune.author)
        assertEquals("Scott Brick", dune.narrator)
        assertEquals(4.8, dune.rating ?: 0.0, 0.01)
        assertEquals("Science Fiction & Fantasy", dune.genre)
    }
}
