package com.book.player.discovery

import com.book.player.discovery.download.ArchiveFiles
import com.book.player.discovery.download.SafDownload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArchiveFilesTest {

    private val meta = """
    {"files":[
      {"name":"sherlockholmes_01_doyle_128kb.mp3","size":"45239155","source":"original","format":"128Kbps MP3"},
      {"name":"sherlockholmes_02_doyle_128kb.mp3","size":"45349914","source":"original","format":"128Kbps MP3"},
      {"name":"sherlockholmes_01_doyle_128kb.mp3.png","size":"1234","source":"derivative","format":"PNG"},
      {"name":"meta.sqlite","size":"99","source":"metadata","format":"Metadata"},
      {"name":"cover.jpg","size":"55","source":"original","format":"JPEG"}
    ]}
    """.trimIndent()

    @Test
    fun `parseAudio keeps original audio only`() {
        val out = ArchiveFiles.parseAudio(meta)
        assertEquals(2, out.size)
        assertTrue(out.all { it.name.endsWith(".mp3") })
    }

    @Test
    fun `pick prefers single m4b over chapter mp3s`() {
        val files = listOf(
            ArchiveFiles.IaFile("a_01.mp3", 10, "original", "128Kbps MP3"),
            ArchiveFiles.IaFile("a.m4b", 99, "original", "Audiobook"),
            ArchiveFiles.IaFile("a_02.mp3", 10, "original", "128Kbps MP3")
        )
        val pick = ArchiveFiles.pick(files)
        assertTrue(pick is ArchiveFiles.Pick.Single)
        assertEquals("a.m4b", (pick as ArchiveFiles.Pick.Single).file.name)
    }

    @Test
    fun `pick single file and none and multi`() {
        val one = listOf(ArchiveFiles.IaFile("only.mp3", 5, "original", "VBR MP3"))
        assertTrue(ArchiveFiles.pick(one) is ArchiveFiles.Pick.Single)
        assertTrue(ArchiveFiles.pick(emptyList()) is ArchiveFiles.Pick.None)
        val multi = ArchiveFiles.pick(ArchiveFiles.parseAudio(meta))
        assertTrue(multi is ArchiveFiles.Pick.Multi)
        assertEquals(2, (multi as ArchiveFiles.Pick.Multi).files.size)
    }

    @Test
    fun `downloadUrl encodes spaces`() {
        assertEquals(
            "https://archive.org/download/some_id/My%20File%20%281%29.mp3",
            ArchiveFiles.downloadUrl("some_id", "My File (1).mp3")
        )
    }

    @Test
    fun `safeSegment strips separators and caps length`() {
        assertEquals("a_b_c", ArchiveFiles.safeSegment("a/b:c"))
        assertEquals(80, ArchiveFiles.safeSegment("x".repeat(200)).length)
        assertEquals("download", ArchiveFiles.safeSegment("///"))
    }

    @Test
    fun `parseAudio returns empty on garbage`() {
        assertTrue(ArchiveFiles.parseAudio("nope").isEmpty())
        assertTrue(ArchiveFiles.parseAudio("").isEmpty())
    }

    @Test
    fun `saf mime mapping covers audiobook containers`() {
        assertEquals("audio/mp4", SafDownload.mimeFor("book.m4b"))
        assertEquals("audio/mpeg", SafDownload.mimeFor("chap01.mp3"))
        assertEquals("audio/ogg", SafDownload.mimeFor("a.ogg"))
    }

    @Test
    fun `isRestricted detects gated items`() {
        assertTrue(ArchiveFiles.isRestricted("""{"metadata":{"access-restricted":"true"},"files":[]}"""))
        assertTrue(ArchiveFiles.isRestricted("""{"metadata":{"is_dark":"true"},"files":[]}"""))
        assertTrue(!ArchiveFiles.isRestricted("""{"metadata":{"title":"Open"},"files":[]}"""))
        assertTrue(!ArchiveFiles.isRestricted("garbage"))
    }
}
