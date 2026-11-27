package com.book.player.metadata

import com.book.player.discovery.catalog.LibexCatalogPlugin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MetadataEnricherTest {

    @Test
    fun `libex json payload extracts full audible audiobook metadata`() {
        val sampleJson = """
        [
            {
                "asin": "B0F45BX5RJ",
                "title": "The Stubborn Skill-Grinder in a Time Loop 2",
                "subtitle": "A LitRPG Adventure",
                "description": "<p>Betrayed by the Gods, bearing unwanted Blessings which stain his soul...</p>",
                "imageUrl": "https://m.media-amazon.com/images/I/81DQcpL9hSL.jpg",
                "lengthMinutes": 997,
                "releaseDate": "2025-08-13T00:00:00+00:00",
                "authors": [{"name": "X-RHODEN-X"}],
                "narrators": [{"name": "Daniel Wisniewski"}],
                "genres": [{"name": "Science Fiction & Fantasy"}, {"name": "Tags"}],
                "series": [{"name": "The Stubborn Skill-Grinder in a Time Loop", "position": "2"}]
            }
        ]
        """.trimIndent()

        val parsed = LibexCatalogPlugin.parseList(sampleJson)
        assertEquals(1, parsed.size)
        val book = parsed.first()

        assertEquals("The Stubborn Skill-Grinder in a Time Loop 2", book.title)
        assertEquals("X-RHODEN-X", book.author)
        assertEquals("Daniel Wisniewski", book.narrator)
        assertEquals("Science Fiction & Fantasy", book.genre)
        assertNotNull(book.series)
        assertEquals("The Stubborn Skill-Grinder in a Time Loop", book.series?.name)
        assertEquals(2, book.series?.position)
        assertEquals("https://m.media-amazon.com/images/I/81DQcpL9hSL.jpg", book.coverUrl)
        assertTrue(book.description.contains("Betrayed by the Gods"))
        // Check HTML stripping
        assertTrue(!book.description.contains("<p>"))
    }
}
