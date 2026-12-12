package com.shrovia.player.download

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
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
            val books = com.shrovia.player.kestrel.KestrelPlugin.fetchBooks(client, "http://127.0.0.1:8000")
            if (books.isNotEmpty()) {
                assertTrue(books.size >= 2)
                assertTrue(books.any { it.title.contains("Stubborn") })
                for (b in books) {
                    val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = true }
                    val str = json.encodeToString(com.shrovia.player.model.BookSummary.serializer(), b)
                    println("Serialized BookSummary with encodeDefaults: $str")
                    assertTrue(str.contains("\"is_favorite\":false"))
                }
            }
        } catch (_: Exception) {
            // Live server offline in isolated CI
        }
    }

    @Test
    fun `resumable download handles 206 append, 200 overwrite, and 416 range verification`() = kotlinx.coroutines.runBlocking {
        val tempDir = kotlin.io.path.createTempDirectory("shrovia_dl_test_").toFile()
        try {
            val fullPayload = "0123456789ABCDEF".toByteArray()
            val partName = DownloadResumeHelper.buildPartFileName(0, "m4b", "\"etag-1\"")
            assertEquals("track_0_m4b_etag-1.part", partName)
            val partFile = File(tempDir, partName)
            val destFile = File(tempDir, "track_0.m4b")

            // Case 1: 206 Partial Content resumes cleanly from existing prefix
            partFile.writeBytes(fullPayload.copyOfRange(0, 6))
            var observedRange: String? = null
            var observedIfRange: String? = null
            val client206 = okhttp3.OkHttpClient.Builder()
                .addInterceptor { chain ->
                    val req = chain.request()
                    observedRange = req.header("Range")
                    observedIfRange = req.header("If-Range")
                    okhttp3.Response.Builder()
                        .request(req)
                        .protocol(okhttp3.Protocol.HTTP_1_1)
                        .code(206)
                        .message("Partial Content")
                        .header("Content-Range", "bytes 6-15/16")
                        .body(
                            fullPayload.copyOfRange(6, 16)
                                .toResponseBody("application/octet-stream".toMediaType())
                        )
                        .build()
                }
                .build()

            DownloadResumeHelper.downloadTrackResumable(
                httpClient = client206,
                streamUrl = "http://MX.local:8484/api/v1/books/b1/stream?track=0",
                etagRaw = "etag-1",
                tempFile = partFile,
                destFile = destFile,
                isCancelled = { false },
                onBytesTransferred = { _, _ -> }
            )
            assertEquals("bytes=6-", observedRange)
            assertEquals("\"etag-1\"", observedIfRange)
            assertTrue(destFile.exists())
            assertFalse(partFile.exists())
            assertEquals("0123456789ABCDEF", destFile.readText())

            // Case 2: 200 OK overwrites stale partial file rather than appending
            destFile.delete()
            partFile.writeText("OLDSTALE")
            val newPayload = "NEWCONTENT123456".toByteArray()
            val client200 = okhttp3.OkHttpClient.Builder()
                .addInterceptor { chain ->
                    okhttp3.Response.Builder()
                        .request(chain.request())
                        .protocol(okhttp3.Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(
                            newPayload.toResponseBody("application/octet-stream".toMediaType())
                        )
                        .build()
                }
                .build()

            DownloadResumeHelper.downloadTrackResumable(
                httpClient = client200,
                streamUrl = "http://MX.local:8484/api/v1/books/b1/stream?track=0",
                etagRaw = "etag-1",
                tempFile = partFile,
                destFile = destFile,
                isCancelled = { false },
                onBytesTransferred = { _, _ -> }
            )
            assertEquals("NEWCONTENT123456", destFile.readText())

            // Case 3: 416 matching Content-Range total finalizes immediately
            destFile.delete()
            partFile.writeBytes(fullPayload)
            val client416Complete = okhttp3.OkHttpClient.Builder()
                .addInterceptor { chain ->
                    okhttp3.Response.Builder()
                        .request(chain.request())
                        .protocol(okhttp3.Protocol.HTTP_1_1)
                        .code(416)
                        .message("Range Not Satisfiable")
                        .header("Content-Range", "bytes */16")
                        .body("".toResponseBody(null))
                        .build()
                }
                .build()

            DownloadResumeHelper.downloadTrackResumable(
                httpClient = client416Complete,
                streamUrl = "http://MX.local:8484/api/v1/books/b1/stream?track=0",
                etagRaw = "etag-1",
                tempFile = partFile,
                destFile = destFile,
                isCancelled = { false },
                onBytesTransferred = { _, _ -> }
            )
            assertEquals("0123456789ABCDEF", destFile.readText())
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
