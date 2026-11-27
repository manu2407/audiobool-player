package com.book.player.discovery

import com.book.player.discovery.plugins.KestrelPlayheadMath
import com.book.player.discovery.plugins.KestrelPlugin
import com.book.player.ui.settings.TestStatus
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KestrelPluginTest {

    private fun mockClient(
        handler: (url: String, authHeader: String?) -> Response
    ): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            val req = chain.request()
            handler(req.url.toString(), req.header("Authorization"))
        }
        .build()

    private fun jsonResponse(
        reqUrl: String,
        code: Int,
        body: String
    ): Response = Response.Builder()
        .request(okhttp3.Request.Builder().url(reqUrl).build())
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message(if (code == 200) "OK" else "Error")
        .body(body.toResponseBody("application/json".toMediaType()))
        .build()

    @Test
    fun `cleanEndpoint removes trailing slashes and whitespace`() {
        assertEquals("http://192.168.122.100:8484", KestrelPlugin.cleanEndpoint(" http://192.168.122.100:8484/ "))
        assertEquals("http://10.0.2.2:8484", KestrelPlugin.cleanEndpoint("http://10.0.2.2:8484///"))
    }

    @Test
    fun `url builders include query token when token provided`() {
        val streamUrlNoToken = KestrelPlugin.buildStreamUrl("http://kestrel.local:8484", "book-1", track = 0)
        assertEquals("http://kestrel.local:8484/api/v1/books/book-1/stream?track=0", streamUrlNoToken)

        val streamUrlWithToken = KestrelPlugin.buildStreamUrl("http://kestrel.local:8484", "book-1", track = 2, token = "secret123")
        assertEquals("http://kestrel.local:8484/api/v1/books/book-1/stream?track=2&token=secret123", streamUrlWithToken)

        val coverUrl = KestrelPlugin.buildCoverUrl("http://kestrel.local:8484", "book-1", token = "secret123")
        assertEquals("http://kestrel.local:8484/api/v1/books/book-1/cover?token=secret123", coverUrl)
    }

    @Test
    fun `testConnection returns SUCCESS when health and books respond 200`() {
        val client = mockClient { url, auth ->
            if (url.endsWith("/health")) {
                jsonResponse(url, 200, """{"status":"ok","engine":"kestrel-rust-axum","bookCount":2}""")
            } else if (url.endsWith("/books")) {
                assertEquals("Bearer test-token", auth)
                jsonResponse(url, 200, """{"books":[{"id":"1","title":"Book One"}]}""")
            } else {
                jsonResponse(url, 404, "Not Found")
            }
        }

        val result = KestrelPlugin.testConnection(client, "http://192.168.122.100:8484", "test-token")
        assertEquals(TestStatus.SUCCESS, result.status)
        assertTrue(result.message.contains("kestrel-rust-axum"))
        assertTrue(result.message.contains("1 books indexed"))
    }

    @Test
    fun `testConnection returns WARNING when server requires token and returns 401`() {
        val client = mockClient { url, _ ->
            if (url.endsWith("/health")) {
                jsonResponse(url, 200, """{"status":"ok","engine":"kestrel-rust-axum","bookCount":5}""")
            } else {
                jsonResponse(url, 401, """{"error":"Unauthorized"}""")
            }
        }

        val result = KestrelPlugin.testConnection(client, "http://192.168.122.100:8484", "")
        assertEquals(TestStatus.WARNING, result.status)
        assertTrue(result.message.contains("401"))
    }

    @Test
    fun `fetchBooks maps books to BookSummary items`() {
        val client = mockClient { url, _ ->
            jsonResponse(
                url,
                200,
                """
                {
                    "books": [
                        {
                            "id": "skill-grinder-2",
                            "title": "The Stubborn Skill-Grinder",
                            "author": "Stubborn Writer",
                            "narrator": "Narrator Guy",
                            "format": "m4b",
                            "durationSec": 3600,
                            "fileSizeBytes": 104857600
                        }
                    ]
                }
                """.trimIndent()
            )
        }

        val books = KestrelPlugin.fetchBooks(client, "http://192.168.122.100:8484", "token-xyz")
        assertEquals(1, books.size)
        val book = books[0]
        assertEquals("kestrel-skill-grinder-2", book.book_id)
        assertEquals("The Stubborn Skill-Grinder", book.title)
        assertEquals("Stubborn Writer", book.author)
        assertEquals("Narrator Guy", book.narrator)
        assertEquals(3600_000L, book.duration_ms)
        assertEquals("m4b", book.format)
        assertTrue(book.file_path.startsWith("http://192.168.122.100:8484/api/v1/books/skill-grinder-2/stream?track=0&token=token-xyz"))
    }

    @Test
    fun `getTracks parses track list`() {
        val client = mockClient { url, _ ->
            jsonResponse(
                url,
                200,
                """
                {
                    "bookId": "multi-track-1",
                    "tracks": [
                        {"index": 0, "path": "part1.mp3", "durationSec": 100, "sizeBytes": 1000},
                        {"index": 1, "path": "part2.mp3", "durationSec": 200, "sizeBytes": 2000}
                    ]
                }
                """.trimIndent()
            )
        }

        val tracks = KestrelPlugin.getTracks(client, "http://192.168.122.100:8484", "tok", "kestrel-multi-track-1")
        assertEquals(2, tracks.size)
        assertEquals(0, tracks[0].index)
        assertEquals(100L, tracks[0].durationSec)
        assertEquals(1, tracks[1].index)
        assertEquals(200L, tracks[1].durationSec)
    }

    @Test
    fun `KestrelPlayheadMath correctly resolves intra-track position`() {
        val tracks = listOf(
            KestrelPlugin.KestrelTrack(index = 0, durationSec = 60),  // 0 - 60s (0 - 60,000ms)
            KestrelPlugin.KestrelTrack(index = 1, durationSec = 120), // 60s - 180s (60,000 - 180,000ms)
            KestrelPlugin.KestrelTrack(index = 2, durationSec = 60)   // 180s - 240s (180,000 - 240,000ms)
        )

        // Exact beginning
        val (track0, offset0) = KestrelPlayheadMath.resolveGlobalPosition(tracks, 0L)
        assertEquals(0, track0)
        assertEquals(0L, offset0)

        // Middle of track 0 (30 seconds in)
        val (track0Mid, offset0Mid) = KestrelPlayheadMath.resolveGlobalPosition(tracks, 30_000L)
        assertEquals(0, track0Mid)
        assertEquals(30_000L, offset0Mid)

        // Boundary: 60s (first millisecond of track 1)
        val (track1Start, offset1Start) = KestrelPlayheadMath.resolveGlobalPosition(tracks, 60_000L)
        assertEquals(1, track1Start)
        assertEquals(0L, offset1Start)

        // 100s in global time: 40s into track 1
        val (track1Mid, offset1Mid) = KestrelPlayheadMath.resolveGlobalPosition(tracks, 100_000L)
        assertEquals(1, track1Mid)
        assertEquals(40_000L, offset1Mid)

        // 200s in global time: 20s into track 2
        val (track2Mid, offset2Mid) = KestrelPlayheadMath.resolveGlobalPosition(tracks, 200_000L)
        assertEquals(2, track2Mid)
        assertEquals(20_000L, offset2Mid)

        // Beyond total duration: clamped to final track
        val (trackOverflow, offsetOverflow) = KestrelPlayheadMath.resolveGlobalPosition(tracks, 500_000L)
        assertEquals(2, trackOverflow)
        assertEquals(320_000L, offsetOverflow) // 500,000 - 180,000
    }

    @Test
    fun `KestrelPlayheadMath cumulative duration math`() {
        val tracks = listOf(
            KestrelPlugin.KestrelTrack(index = 0, durationSec = 50),
            KestrelPlugin.KestrelTrack(index = 1, durationSec = 100),
            KestrelPlugin.KestrelTrack(index = 2, durationSec = 150)
        )

        assertEquals(0L, KestrelPlayheadMath.getAccumulatedMs(tracks, 0))
        assertEquals(50_000L, KestrelPlayheadMath.getAccumulatedMs(tracks, 1))
        assertEquals(150_000L, KestrelPlayheadMath.getAccumulatedMs(tracks, 2))
        assertEquals(300_000L, KestrelPlayheadMath.getAccumulatedMs(tracks, 3))
        assertEquals(300_000L, KestrelPlayheadMath.getTotalDurationMs(tracks))
    }
}
