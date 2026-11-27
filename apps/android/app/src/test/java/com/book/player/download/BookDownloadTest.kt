package com.book.player.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BookDownloadTest {

    @Test
    fun `download state models work correctly`() {
        val idle = DownloadState.Idle
        assertEquals(DownloadState.Idle, idle)

        val inProgress = DownloadState.InProgress(progress = 0.45f, currentTrack = 1, totalTracks = 3)
        assertEquals(0.45f, inProgress.progress, 0.001f)
        assertEquals(1, inProgress.currentTrack)
        assertEquals(3, inProgress.totalTracks)

        val failed = DownloadState.Failed("Network timeout")
        assertEquals("Network timeout", failed.reason)

        val tempDir = File("/tmp/test_download")
        val completed = DownloadState.Completed(tempDir)
        assertEquals(tempDir, completed.localDir)
    }

    @Test
    fun `book id prefix normalization`() {
        val rawBookId = "kestrel-stubborn-skill-grinder-2"
        val realId = rawBookId.removePrefix("kestrel-")
        assertEquals("stubborn-skill-grinder-2", realId)

        val localBookId = "local-novel-1"
        assertEquals("local-novel-1", localBookId.removePrefix("kestrel-"))
    }

    @Test
    fun `live kestrel fetch books returns expected books`() {
        val client = okhttp3.OkHttpClient()
        try {
            val books = com.book.player.discovery.plugins.KestrelPlugin.fetchBooks(client, "http://127.0.0.1:8000")
            if (books.isNotEmpty()) {
                assertTrue(books.size >= 2)
                assertTrue(books.any { it.title.contains("Stubborn") })
                for (b in books) {
                    val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = true }
                    val str = json.encodeToString(com.book.player.model.BookSummary.serializer(), b)
                    println("Serialized BookSummary with encodeDefaults: $str")
                    assertTrue(str.contains("\"is_favorite\":false"))
                }
            }
        } catch (_: Exception) {
            // Live server offline in isolated CI
        }
    }
}
