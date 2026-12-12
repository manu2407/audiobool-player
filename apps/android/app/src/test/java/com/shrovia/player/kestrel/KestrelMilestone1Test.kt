package com.shrovia.player.kestrel

import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class KestrelMilestone1Test {

    @Test
    fun `logical kestrel URI helpers normalize legacy URLs and resolve routes dynamically`() {
        val normalizedStream = KestrelPlugin.normalizeStreamUri(
            "http://192.168.1.58:8000/api/v1/books/dune-1/stream?track=2&token=old",
            "dune-1"
        )
        assertEquals("kestrel://books/dune-1/stream?track=2", normalizedStream)
        assertTrue(KestrelPlugin.isStreamingUri(normalizedStream))
        assertTrue(KestrelPlugin.isKestrelLogicalUri(normalizedStream))
        assertFalse(KestrelPlugin.isStreamingUri("/storage/emulated/0/books/dune.m4b"))

        val lanHttp = KestrelPlugin.resolveToHttpUrl(normalizedStream, "http://MX.local:8484/", "tok42")
        assertEquals("http://MX.local:8484/api/v1/books/dune-1/stream?track=2&token=tok42", lanHttp)

        val normalizedCover = KestrelPlugin.normalizeCoverUri(
            "http://100.96.216.112:8484/api/v1/books/dune-1/cover?token=abc",
            "dune-1"
        )
        assertEquals("kestrel://books/dune-1/cover", normalizedCover)

        KestrelPlugin.lastResolvedEndpoint = "http://kestrel-server.tailedf685.ts.net:8484"
        assertEquals(
            "http://kestrel-server.tailedf685.ts.net:8484/api/v1/books/dune-1/cover",
            KestrelPlugin.resolveUiCoverModel(normalizedCover)
        )
        assertTrue(KestrelPlugin.resolveUiCoverModel("/tmp/cover_cached.jpg") is File)
    }

    @Test
    fun `fetchBooksConditional handles 304 Not Modified and 200 ETag catalog sync`() {
        var sentIfNoneMatch: String? = null
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                sentIfNoneMatch = req.header("If-None-Match")
                if (sentIfNoneMatch == "\"v82\"") {
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(304)
                        .message("Not Modified")
                        .header("ETag", "\"v82\"")
                        .body("".toResponseBody("application/json".toMediaType()))
                        .build()
                } else {
                    val body = """
                        {
                          "libraryVersion": 82,
                          "books": [
                            {
                              "id": "book-a",
                              "title": "Project Hail Mary",
                              "author": "Andy Weir",
                              "durationSec": 57600,
                              "format": "m4b",
                              "addedAt": "2026-11-29T00:00:00Z",
                              "contentEtag": "book-a-0-1234-99"
                            }
                          ]
                        }
                    """.trimIndent()
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .header("ETag", "\"v82\"")
                        .body(body.toResponseBody("application/json".toMediaType()))
                        .build()
                }
            }
            .build()

        val initial = KestrelPlugin.fetchBooksConditional(
            client = client,
            endpoint = "http://MX.local:8484",
            token = "secret",
            knownLibraryVersion = null,
            useLogicalUris = true
        )
        assertTrue(initial is KestrelPlugin.KestrelBooksResult.Success)
        val success = initial as KestrelPlugin.KestrelBooksResult.Success
        assertEquals(82L, success.libraryVersion)
        assertEquals(1, success.books.size)
        assertEquals("kestrel://books/book-a/stream?track=0", success.books.first().file_path)
        assertEquals("kestrel://books/book-a/cover", success.books.first().cover_art_path)

        val conditional = KestrelPlugin.fetchBooksConditional(
            client = client,
            endpoint = "http://MX.local:8484",
            token = "secret",
            knownLibraryVersion = 82L,
            useLogicalUris = true
        )
        assertEquals("\"v82\"", sentIfNoneMatch)
        assertTrue(conditional is KestrelPlugin.KestrelBooksResult.NotModified)
    }

    @Test
    fun `pingEndpoint enforces serverId verification against rogue hosts`() {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val url = req.url.toString()
                val body = when {
                    url.startsWith("http://imposter.local") ->
                        """{"status":"ok","serverId":"other-uuid","libraryVersion":1,"bookCount":1}"""
                    url.startsWith("http://legacy.local") ->
                        """{"status":"ok","libraryVersion":0,"bookCount":1}"""
                    else ->
                        """{"status":"ok","serverId":"kestrel-uuid-1","libraryVersion":82,"bookCount":81}"""
                }
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val okPing = KestrelPlugin.pingEndpoint(client, "http://MX.local:8484", "kestrel-uuid-1")
        assertNotNull(okPing)
        assertEquals("kestrel-uuid-1", okPing?.serverId)
        assertEquals(82L, okPing?.libraryVersion)

        val mismatch = KestrelPlugin.pingEndpoint(client, "http://imposter.local:8484", "kestrel-uuid-1")
        assertNull(mismatch)

        val missingWhenPinned = KestrelPlugin.pingEndpoint(client, "http://legacy.local:8484", "kestrel-uuid-1")
        assertNull(missingWhenPinned)
    }

    @Test
    fun `route resolver picks verified LAN route over slower Tailscale and persists bookmark`() = runBlocking {
        val settings = mutableMapOf<String, String>(
            KestrelKeys.KESTREL_SERVER_ID_KEY to "srv-uuid-88"
        )
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val url = req.url.toString()
                when {
                    url.contains("mx.local:8484", ignoreCase = true) -> {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body("""{"status":"ok","serverId":"srv-uuid-88","libraryVersion":82}""".toResponseBody("application/json".toMediaType()))
                            .build()
                    }
                    url.contains(".ts.net") -> {
                        Thread.sleep(30)
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body("""{"status":"ok","serverId":"srv-uuid-88","libraryVersion":82}""".toResponseBody("application/json".toMediaType()))
                            .build()
                    }
                    else -> Response.Builder()
                        .request(Request.Builder().url(url).build())
                        .protocol(Protocol.HTTP_1_1)
                        .code(503)
                        .message("Unavailable")
                        .body("".toResponseBody("text/plain".toMediaType()))
                        .build()
                }
            }
            .build()

        val resolver = KestrelRouteResolver(
            context = null,
            httpClient = client,
            readSetting = { key -> settings[key] },
            writeSetting = { key, value -> settings[key] = value }
        )
        val winner = resolver.resolveFastestEndpoint(forceReprobe = true)
        assertEquals("http://MX.local:8484", winner)
        assertEquals("http://MX.local:8484", settings[KestrelKeys.KESTREL_LAN_BOOKMARK_KEY])
        assertEquals(RouteKind.LAN, resolver.snapshot.value.routeKind)
        assertEquals(82L, resolver.snapshot.value.libraryVersion)
        resolver.dispose()
    }
}
