package com.shrovia.player.library

import com.shrovia.player.ui.library.computeIsLibraryLoading
import com.shrovia.player.ui.library.formatDuration
import com.shrovia.player.ui.library.formatFileSize
import com.shrovia.player.ui.library.components.formatAddedDate
import com.shrovia.player.ui.library.components.formatAudioSpecs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the Library P2 polish helpers: loading-shimmer gating,
 * details-sheet formatting, and the shared duration/size labels.
 */
class LibraryPolishTest {

    @Test
    fun `loading is true only for empty library under scan`() {
        // First-listing window is covered by the ViewModel's initial
        // `isLoading = true`; after the first emission this gate applies.
        assertTrue(computeIsLibraryLoading(booksEmpty = true, isScanning = true))
        assertFalse(computeIsLibraryLoading(booksEmpty = true, isScanning = false))
        // Refreshes must never shimmer over existing content.
        assertFalse(computeIsLibraryLoading(booksEmpty = false, isScanning = true))
        assertFalse(computeIsLibraryLoading(booksEmpty = false, isScanning = false))
    }

    @Test
    fun `audio specs join known parts and skip unknowns`() {
        assertEquals("M4B • 128 kbps • 44.1 kHz", formatAudioSpecs("m4b", 128L, 44100L))
        assertEquals("MP3", formatAudioSpecs("mp3", null, null))
        assertEquals("MP3 • 64 kbps", formatAudioSpecs("mp3", 64L, null))
        assertEquals("FLAC • 48 kHz", formatAudioSpecs("flac", null, 48000L))
        // Non-positive values are treated as unknown, never rendered.
        assertEquals("M4B", formatAudioSpecs("m4b", 0L, -1L))
    }

    @Test
    fun `added date renders a short human date`() {
        // 2026-09-02T00:00:00Z in ms.
        val rendered = formatAddedDate(1788307200000L)
        assertTrue(rendered.contains("2026"))
        assertTrue(rendered.contains("Sep"))
    }

    @Test
    fun `duration renders hours and minutes`() {
        assertEquals("3h 5m", formatDuration(3 * 3600_000L + 5 * 60_000L))
        assertEquals("42m", formatDuration(42 * 60_000L))
        assertEquals("0m", formatDuration(0L))
    }

    @Test
    fun `file size renders MB below a gigabyte`() {
        assertEquals("0 MB", formatFileSize(0L))
        assertEquals("940 MB", formatFileSize(940L * 1024L * 1024L))
        assertEquals("1.5 GB", formatFileSize((1.5 * 1024 * 1024 * 1024).toLong()))
    }
}
