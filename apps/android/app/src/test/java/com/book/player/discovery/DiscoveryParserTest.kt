package com.book.player.discovery

import com.book.player.discovery.plugins.ArchiveOrgPlugin
import com.book.player.discovery.plugins.GutendexPlugin
import com.book.player.discovery.plugins.LibrivoxPlugin
import com.book.player.discovery.plugins.OpenLibraryPlugin
import com.book.player.discovery.plugins.RavebsdPlugin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoveryParserTest {

    @Test
    fun `librivox parses archive docs with string-or-list fields`() {
        val body = """
        {"response":{"docs":[
          {"identifier":"adventures_sherlock_holmes","title":"Adventures of Sherlock Holmes",
           "creator":["Doyle, Arthur Conan"],"description":"A collection."},
          {"identifier":"moby_dick","title":["Moby Dick"],"creator":"Melville, Herman"},
          {"identifier":"","title":"No id here"}
        ]}}
        """.trimIndent()
        val out = LibrivoxPlugin.parse(body)
        assertEquals(2, out.size)
        assertEquals("Adventures of Sherlock Holmes", out[0].title)
        assertEquals("Doyle, Arthur Conan", out[0].author)
        assertEquals("https://archive.org/services/img/adventures_sherlock_holmes", out[0].coverUrl)
        assertEquals("https://archive.org/details/adventures_sherlock_holmes", out[0].detailUrl)
        assertEquals("Melville, Herman", out[1].author)
    }

    @Test
    fun `librivox sanitizes query for archive syntax`() {
        assertEquals("sherlock holmes test", LibrivoxPlugin.sanitize("sherlock (holmes): test!"))
        assertEquals("", LibrivoxPlugin.sanitize("((("))
    }

    @Test
    fun `librivox returns empty on garbage`() {
        assertTrue(LibrivoxPlugin.parse("not json").isEmpty())
        assertTrue(LibrivoxPlugin.parse("").isEmpty())
    }

    @Test
    fun `gutendex parses results with cover and ebook link`() {
        val body = """
        {"count":1,"results":[
          {"id":2600,"title":"War and Peace",
           "authors":[{"name":"Tolstoy, Leo"}],
           "subjects":["War","Peace"],
           "formats":{"image/jpeg":"https://ex.com/w.jpg","text/plain":"https://ex.com/w.txt"}}
        ]}
        """.trimIndent()
        val out = GutendexPlugin.parse(body)
        assertEquals(1, out.size)
        assertEquals("2600", out[0].remoteId)
        assertEquals("Tolstoy, Leo", out[0].author)
        assertEquals("https://ex.com/w.jpg", out[0].coverUrl)
        assertEquals("https://www.gutenberg.org/ebooks/2600", out[0].detailUrl)
    }

    @Test
    fun `gutendex returns empty on garbage`() {
        assertTrue(GutendexPlugin.parse("not json").isEmpty())
        assertTrue(GutendexPlugin.parse("").isEmpty())
    }

    @Test
    fun `openlibrary parses docs with cover and work link`() {
        val body = """
        {"docs":[
          {"key":"/works/OL262421W","title":"The Adventures of Sherlock Holmes [12 stories]",
           "author_name":["Arthur Conan Doyle"],"cover_i":6717853,"first_publish_year":1892},
          {"key":"","title":"No key here"}
        ]}
        """.trimIndent()
        val out = OpenLibraryPlugin.parse(body)
        assertEquals(1, out.size)
        assertEquals("/works/OL262421W", out[0].remoteId)
        assertEquals("Arthur Conan Doyle · 1892", out[0].author)
        assertEquals("https://covers.openlibrary.org/b/id/6717853-M.jpg", out[0].coverUrl)
        assertEquals("https://openlibrary.org/works/OL262421W", out[0].detailUrl)
    }

    @Test
    fun `openlibrary handles missing cover and author`() {
        val body = """{"docs":[{"key":"/works/OL1W","title":"Untitled"}]}"""
        val out = OpenLibraryPlugin.parse(body)
        assertEquals(1, out.size)
        assertEquals("Unknown author", out[0].author)
        assertEquals(null, out[0].coverUrl)
    }

    @Test
    fun `openlibrary returns empty on garbage`() {
        assertTrue(OpenLibraryPlugin.parse("not json").isEmpty())
        assertTrue(OpenLibraryPlugin.parse("").isEmpty())
    }

    @Test
    fun `archiveorg parses general audio docs`() {
        val body = """
        {"response":{"docs":[
          {"identifier":"otr_mystery","title":"Mystery Theater","creator":"OTR Group","description":"Old radio."}
        ]}}
        """.trimIndent()
        val out = ArchiveOrgPlugin.parse(body)
        assertEquals(1, out.size)
        assertEquals("otr_mystery", out[0].remoteId)
        assertEquals("OTR Group", out[0].author)
        assertEquals("https://archive.org/details/otr_mystery", out[0].detailUrl)
    }

    @Test
    fun `archiveorg returns empty on garbage`() {
        assertTrue(ArchiveOrgPlugin.parse("not json").isEmpty())
        assertTrue(ArchiveOrgPlugin.parse("").isEmpty())
    }

    @Test
    fun `ravebsd parses audiobook hits with link type`() {
        val body = """
        {"source":"all","results":[
          {"id":"mwm5oj8cq","title":"Dune","author":"Frank Herbert","narrator":"Scott Brick",
           "language":"English","source":"AudiobookBay","length":"21h 2m","linkType":"magnet",
           "coverUrl":"https://ex.com/d.jpg","detailUrl":"https://abb.example/post"},
          {"id":"","title":"No id"}
        ],"meta":{},"libraries":{"answered":1,"total":2}}
        """.trimIndent()
        val out = RavebsdPlugin.parse(body)
        assertEquals(1, out.size)
        assertEquals("mwm5oj8cq", out[0].remoteId)
        assertEquals("Frank Herbert, Scott Brick", out[0].author)
        assertEquals("AudiobookBay · English · 21h 2m", out[0].description)
        assertEquals("https://ex.com/d.jpg", out[0].coverUrl)
        assertEquals("https://abb.example/post", out[0].detailUrl)
        assertEquals("magnet", out[0].linkType)
    }

    @Test
    fun `ravebsd parses a resolved magnet`() {
        val body = """
        {"id":"mwm5oj8cq","magnet":"magnet:?xt=urn:btih:abc123","infoHash":"abc123",
         "directUrl":"","downloadUrl":"https://abb.example/post","linkType":"magnet",
         "format":"","filesize":0,"length":"21 h 2 min","tracks":18,"abridged":null}
        """.trimIndent()
        val link = RavebsdPlugin.parseResolved(body)
        assertEquals("magnet:?xt=urn:btih:abc123", link?.magnet)
        assertEquals("magnet", link?.linkType)
        assertEquals(18, link?.tracks)
        assertEquals("https://abb.example/post", link?.downloadUrl)
    }

    @Test
    fun `ravebsd parses a resolved direct file`() {
        val body = """
        {"id":"x","directUrl":"https://archive.org/compress/x.zip","format":"zip",
         "filesize":605841109,"length":"21 h 2 min","tracks":18}
        """.trimIndent()
        val link = RavebsdPlugin.parseResolved(body)
        assertEquals("https://archive.org/compress/x.zip", link?.directUrl)
        assertEquals("zip", link?.format)
        assertEquals(605841109L, link?.filesize)
    }

    @Test
    fun `ravebsd returns empty or null on garbage`() {
        assertTrue(RavebsdPlugin.parse("not json").isEmpty())
        assertTrue(RavebsdPlugin.parse("").isEmpty())
        assertEquals(null, RavebsdPlugin.parseResolved("not json"))
        assertEquals(null, RavebsdPlugin.parseResolved(""))
    }
}
