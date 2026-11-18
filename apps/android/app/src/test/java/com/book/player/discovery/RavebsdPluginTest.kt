package com.book.player.discovery

import com.book.player.discovery.plugins.RavebsdPlugin
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class RavebsdPluginTest {

    private fun mockClient(
        handler: (url: String, key: String?) -> Response
    ): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            val req = chain.request()
            handler(req.url.toString(), req.header("X-API-Key"))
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
    fun `search throws RavebsdException on 401 unauthorized`() {
        val client = mockClient { url, _ ->
            jsonResponse(url, 401, """{"error":"Unauthorized"}""")
        }
        try {
            RavebsdPlugin.search(client, "dune", "http://ravebsd.local:8686", "bad_key")
            fail("Expected RavebsdException on 401")
        } catch (e: RavebsdPlugin.RavebsdException) {
            assertTrue(e.message?.contains("rejected") == true)
            assertTrue(e.retryable)
        }
    }

    @Test
    fun `search parses hits correctly`() {
        val client = mockClient { url, key ->
            assertEquals("test_key", key)
            jsonResponse(
                url,
                200,
                """{"source":"all","results":[{"id":"123","title":"Dune","author":"Frank Herbert","linkType":"magnet"}]}"""
            )
        }
        val books = RavebsdPlugin.search(client, "dune", "http://ravebsd.local:8686", "test_key")
        assertEquals(1, books.size)
        assertEquals("123", books[0].remoteId)
        assertEquals("Dune", books[0].title)
        assertEquals("Frank Herbert", books[0].author)
        assertEquals("magnet", books[0].linkType)
    }

    @Test
    fun `search falls back to fallback endpoint when first endpoint throws`() {
        var callCount = 0
        val client = mockClient { url, _ ->
            callCount++
            if (url.startsWith("http://ravebsd.local:8686")) {
                throw java.io.IOException("mDNS resolution failed")
            }
            jsonResponse(
                url,
                200,
                """{"source":"all","results":[{"id":"123","title":"Dune","linkType":"magnet"}]}"""
            )
        }
        val books = RavebsdPlugin.search(client, "dune", "http://ravebsd.local:8686", "test_key")
        assertEquals(1, books.size)
        assertEquals(2, callCount)
    }

    @Test
    fun `resolve throws special RavebsdException when password-protected server requires sign-in`() {
        val client = mockClient { url, _ ->
            jsonResponse(url, 401, "Please sign in to resolve links")
        }
        try {
            RavebsdPlugin.resolve(client, "abc", "http://ravebsd.test:8686", "key")
            fail("Expected RavebsdException")
        } catch (e: RavebsdPlugin.RavebsdException) {
            assertTrue(e.message?.contains("needs a sign-in") == true)
        }
    }

    @Test
    fun `resolve throws non-retryable RavebsdException on 404 expired result`() {
        val client = mockClient { url, _ ->
            jsonResponse(url, 404, "Not Found")
        }
        try {
            RavebsdPlugin.resolve(client, "expired_id", "http://ravebsd.test:8686", "key")
            fail("Expected RavebsdException")
        } catch (e: RavebsdPlugin.RavebsdException) {
            assertTrue(e.message?.contains("expired") == true)
            assertFalse("404 must not be retryable", e.retryable)
        }
    }

    @Test
    fun `resolve returns magnet link successfully`() {
        val client = mockClient { url, _ ->
            jsonResponse(
                url,
                200,
                """{"id":"m1","magnet":"magnet:?xt=urn:btih:xyz","linkType":"magnet","tracks":10}"""
            )
        }
        val link = RavebsdPlugin.resolve(client, "m1", "http://ravebsd.test:8686", "key")
        assertEquals("magnet:?xt=urn:btih:xyz", link.magnet)
        assertEquals("magnet", link.linkType)
        assertEquals(10, link.tracks)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `resolve throws on blank id`() {
        val client = mockClient { url, _ -> jsonResponse(url, 200, "{}") }
        RavebsdPlugin.resolve(client, "   ", "http://ravebsd.test:8686", "key")
    }
}
