package com.book.player.discovery

import com.book.player.bridge.JsonResponse
import com.book.player.discovery.catalog.CatalogBook
import com.book.player.discovery.catalog.ItunesCatalogPlugin
import com.book.player.discovery.catalog.LibexCatalogPlugin
import com.book.player.discovery.catalog.ResolvedRelease
import com.book.player.discovery.catalog.SeriesMetadata
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tier 1 catalog tests.
 *
 * These tests exercise the real parsers against JSON fixtures. They must never
 * assert against a built-in production catalog: discovery data is live and is
 * allowed to change at any time.
 */
class TierOneCatalogTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `toRavebsdQuery builds a clean title and author query`() {
        val book = CatalogBook(
            id = "libex-fixture",
            title = "The Way of Kings",
            author = "Brandon Sanderson",
            narrator = "Kate Reading, Michael Kramer",
            series = SeriesMetadata(name = "The Stormlight Archive", position = 1),
            genre = "Epic Fantasy",
            description = "Fixture"
        )

        assertEquals("The Way of Kings Brandon Sanderson", book.toRavebsdQuery())
    }

    @Test
    fun `toRavebsdQuery omits missing or unknown authors`() {
        val unknown = CatalogBook(
            id = "libex-unknown",
            title = "Anonymous Chronicle",
            author = "Unknown",
            description = ""
        )
        assertEquals("Anonymous Chronicle", unknown.toRavebsdQuery())

        val blank = unknown.copy(author = " ")
        assertEquals("Anonymous Chronicle", blank.toRavebsdQuery())
    }

    @Test
    fun `resolved release decodes the Rust bridge volume fields`() {
        val payload = """
        {
          "ok": true,
          "data": {
            "release_id": "fixture-9",
            "source_name": "AudiobookBay",
            "raw_title": "He Who Fights With Monsters, Books 1-12 - Shirtaloon",
            "magnet_url": null,
            "direct_url": null,
            "format": "TaggedMp3Collection",
            "seeders": 12,
            "size_bytes": 4096,
            "verified_release": true,
            "match_confidence": 0.95,
            "usability_score": 80.5,
            "release_volume": null,
            "expected_volume": 7,
            "volume_mismatch": false,
            "collection_release": true,
            "collection_covers": true,
            "collection_start": 1,
            "collection_end": 12
          }
        }
        """.trimIndent()

        val decoded = json
            .decodeFromString<JsonResponse<ResolvedRelease>>(payload)
            .data
        assertNotNull(decoded)
        assertTrue(decoded!!.isVerified)
        assertTrue(decoded.collectionRelease)
        assertTrue(decoded.collectionCovers)
        assertEquals(1, decoded.collectionStart)
        assertEquals(12, decoded.collectionEnd)
        assertEquals(7, decoded.expectedVolume)
    }

    @Test
    fun `itunes catalog parser extracts narrator and upscales artwork`() {
        val sampleJson = """
        {
          "resultCount": 1,
          "results": [
            {
              "collectionId": 1427201447,
              "collectionName": "Dune",
              "artistName": "Frank Herbert",
              "artworkUrl100": "https://is1-ssl.mzstatic.com/image/thumb/Music122/v4/6a/c7/3a/6ac73abf/100x100bb.jpg",
              "description": "Set on the desert planet Arrakis. Narrated by Scott Brick with full cast.",
              "trackTimeMillis": 75600000,
              "primaryGenreName": "Sci-Fi & Fantasy",
              "previewUrl": "https://audio-ssl.itunes.apple.com/sample.m4a"
            }
          ]
        }
        """.trimIndent()

        val books = ItunesCatalogPlugin.parse(sampleJson)
        assertEquals(1, books.size)
        val book = books[0]
        assertEquals("Dune", book.title)
        assertEquals("Frank Herbert", book.author)
        assertEquals("Scott Brick", book.narrator)
        assertEquals("Sci-Fi & Fantasy", book.genre)
        assertEquals(75600000L, book.durationMs)
        assertEquals(
            "https://is1-ssl.mzstatic.com/image/thumb/Music122/v4/6a/c7/3a/6ac73abf/600x600bb.jpg",
            book.coverUrl
        )
    }

    @Test
    fun `itunes catalog parser handles corrupt or empty input gracefully`() {
        assertTrue(ItunesCatalogPlugin.parse("").isEmpty())
        assertTrue(ItunesCatalogPlugin.parse("{invalid json").isEmpty())
        assertTrue(ItunesCatalogPlugin.parse("""{"resultCount":0,"results":[]}""").isEmpty())
    }

    @Test
    fun `libex catalog plugin parses rich audible metadata and series sequence`() {
        val sampleLibexJson = """
        [
          {
            "asin": "B002V1OF70",
            "title": "Dune",
            "subtitle": "Book One in the Dune Chronicles",
            "description": "Set on the desert planet Arrakis, Dune is the story of the boy Paul Atreides.",
            "summary": "Full summary text here...",
            "imageUrl": "https://m.media-amazon.com/images/I/71-1WBgjGoL.jpg",
            "lengthMinutes": 1262,
            "rating": 4.67,
            "releaseDate": "2007-05-29T00:00:00+00:00",
            "authors": [
              {
                "asin": "B000APO5OM",
                "name": "Frank Herbert",
                "image": "https://images-na.ssl-images-amazon.com/author.jpg"
              }
            ],
            "narrators": [
              { "name": "Scott Brick" },
              { "name": "Orlagh Cassidy" },
              { "name": "Simon Vance" }
            ],
            "series": [
              {
                "asin": "B005NALAG0",
                "name": "The Dune Saga",
                "position": "1"
              }
            ]
          }
        ]
        """.trimIndent()

        val books = LibexCatalogPlugin.parseList(sampleLibexJson)
        assertEquals(1, books.size)
        val book = books[0]
        assertEquals("libex-B002V1OF70", book.id)
        assertEquals("Dune", book.title)
        assertEquals("Frank Herbert", book.author)
        assertEquals("Scott Brick, Orlagh Cassidy, Simon Vance", book.narrator)
        assertNotNull(book.series)
        assertEquals("The Dune Saga", book.series?.name)
        assertEquals(1, book.series?.position)
        assertEquals("https://m.media-amazon.com/images/I/71-1WBgjGoL.jpg", book.coverUrl)
        assertEquals(1262 * 60_000L, book.durationMs)
        assertEquals(4.67, book.rating ?: 0.0, 0.01)
        assertTrue(book.description.contains("desert planet Arrakis"))
    }

    @Test
    fun `libex catalog parser handles corrupt or empty input gracefully`() {
        assertTrue(LibexCatalogPlugin.parseList("").isEmpty())
        assertTrue(LibexCatalogPlugin.parseList("not json").isEmpty())
        assertTrue(LibexCatalogPlugin.parseList("[]").isEmpty())
    }

    @Test
    fun `libex catalog parser tolerates missing optional fields`() {
        val minimal = """[{"asin":"B000000001","title":"Minimal Book"}]"""
        val book = LibexCatalogPlugin.parseList(minimal).single()
        assertEquals("Minimal Book", book.title)
        assertEquals("Unknown Author", book.author)
        assertNull(book.narrator)
        assertNull(book.series)
        assertNull(book.coverUrl)
    }
}
