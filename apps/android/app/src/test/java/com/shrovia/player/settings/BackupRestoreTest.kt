package com.shrovia.player.settings

import com.shrovia.player.ui.settings.isSqliteHeader
import com.shrovia.player.ui.settings.parseBackupText
import com.shrovia.player.ui.settings.sanitizeRestorableSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupRestoreTest {

    @Test
    fun `detects sqlite magic header accurately`() {
        val header = "SQLite format 3\u0000more-bytes".toByteArray(Charsets.US_ASCII)
        assertTrue(isSqliteHeader(header))
        assertFalse(isSqliteHeader("{\"version\":1}".toByteArray()))
    }

    @Test
    fun `sanitizeRestorableSettings strips legacy discovery and invalid themes`() {
        val cleaned = sanitizeRestorableSettings(
            mapOf(
                "playback_speed" to "1.5",
                "book_speed_abc" to "1.25",
                "plugin_enabled_kestrel" to "true",
                "theme_preset" to "LegacyRemovedTheme",
                "discovery_enabled_master" to "true",
                "plugin_enabled_librivox" to "true",
                "bridge_endpoint" to "http://127.0.0.1:9000",
                "entitlement_active" to "true",
                "kestrel_stream_delivery_mode" to "BOGUS_MODE",
                "kestrel_stream_cache_cap_mb" to "16",
                "kestrel_advanced_ui" to "true",
                "audio_offload_enabled" to "false",
                "kestrel_endpoint" to "http://192.168.0.169:8484"
            )
        )
        assertEquals("1.5", cleaned["playback_speed"])
        assertEquals("1.25", cleaned["book_speed_abc"])
        assertEquals("true", cleaned["plugin_enabled_kestrel"])
        assertEquals("MoonlitKingdom", cleaned["theme_preset"])
        assertEquals("SEGMENTED_30M", cleaned["kestrel_stream_delivery_mode"])
        assertEquals("64", cleaned["kestrel_stream_cache_cap_mb"])
        assertEquals("true", cleaned["kestrel_advanced_ui"])
        assertEquals("false", cleaned["audio_offload_enabled"])
        assertEquals("http://192.168.0.169:8484", cleaned["kestrel_endpoint"])
        assertFalse(cleaned.containsKey("discovery_enabled_master"))
        assertFalse(cleaned.containsKey("plugin_enabled_librivox"))
        assertFalse(cleaned.containsKey("bridge_endpoint"))
        assertFalse(cleaned.containsKey("entitlement_active"))
    }

    @Test
    fun `parseBackupText parses legacy BookPlayer JSON backup and archive jsonl`() {
        val legacyJson = """
            {
              "version": 1,
              "exported_at": 1700000000000,
              "positions": [{"book_id": "b1", "position_ms": 50000, "duration_ms": 200000}],
              "bookmarks": [],
              "settings": {
                "theme_preset": "Obsidian",
                "plugin_enabled_librivox": "true"
              }
            }
        """.trimIndent()
        val parsedJson = parseBackupText(legacyJson)
        assertEquals(1, parsedJson.positions.size)
        assertEquals("Obsidian", parsedJson.settings["theme_preset"])
        assertFalse(parsedJson.settings.containsKey("plugin_enabled_librivox"))

        val archiveJsonl = """
            {"book_id":"b2","fingerprint":"fp2","title":"Done Book","duration_ms":950000,"completed_at":1700000000}
            {"book_id":"b3","fingerprint":"fp3","title":"Second Book","duration_ms":410000,"completed_at":1700000100}
        """.trimIndent()
        val parsedArchive = parseBackupText(archiveJsonl)
        assertEquals(2, parsedArchive.positions.size)
        assertEquals(950000L, parsedArchive.positions[0].position_ms)
        assertEquals(410000L, parsedArchive.positions[1].duration_ms)
    }
}
