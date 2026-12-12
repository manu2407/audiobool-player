package com.shrovia.player.settings

import com.shrovia.player.ui.settings.AboutSecret
import com.shrovia.player.ui.settings.ShroviaRelease
import com.shrovia.player.ui.settings.SECRETS_STORE_KEY
import com.shrovia.player.ui.settings.SECRET_SEARCH_WORDS
import com.shrovia.player.ui.settings.SPLASH_LINES
import com.shrovia.player.ui.settings.ULTRA_RARE_SPLASH
import com.shrovia.player.ui.settings.COMPLETIONIST_SPLASH
import com.shrovia.player.ui.settings.CROWNED_STORE_KEY
import com.shrovia.player.ui.settings.isUltraRareRoll
import com.shrovia.player.ui.settings.splashBoard
import com.shrovia.player.ui.settings.parseSecretsFound
import com.shrovia.player.ui.settings.splashForTap
import com.shrovia.player.ui.settings.withSecretFound
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AboutSecretsTest {

    @Test
    fun `release identity is v0-6 alpha Sravana`() {
        assertEquals("0.6.0-alpha.3", ShroviaRelease.VERSION_NAME)
        assertEquals(27, ShroviaRelease.VERSION_CODE)
        assertEquals("Sravana", ShroviaRelease.VERSION_CODENAME)
        assertTrue(ShroviaRelease.VERSION_LABEL.contains("0.6"))
        assertTrue(ShroviaRelease.VERSION_LABEL.contains("Sravana"))
    }

    @Test
    fun `exactly five secrets with unique ids hints and reveals`() {
        val secrets = AboutSecret.entries
        assertEquals(5, secrets.size)
        assertEquals(5, secrets.map { it.id }.toSet().size)
        secrets.forEach {
            assertTrue(it.hint.isNotBlank())
            assertTrue(it.reveal.isNotBlank())
        }
    }

    @Test
    fun `secret search words are lowercase and non-empty`() {
        assertTrue(SECRET_SEARCH_WORDS.isNotEmpty())
        SECRET_SEARCH_WORDS.forEach { assertEquals(it, it.lowercase()) }
    }

    @Test
    fun `splash board is big small lines plus one ultra-rare`() {
        assertTrue(SPLASH_LINES.size >= 10)
        SPLASH_LINES.forEach {
            assertTrue(it.isNotBlank())
            assertTrue("splash too long: $it", it.length <= 48)
        }
        assertTrue(ULTRA_RARE_SPLASH.isNotBlank())
    }

    @Test
    fun `taps cycle the board, ultra-rare interrupts`() {
        assertEquals(SPLASH_LINES[0], splashForTap(0, false))
        assertEquals(SPLASH_LINES[1], splashForTap(1, false))
        assertEquals(SPLASH_LINES[0], splashForTap(SPLASH_LINES.size, false))
        assertEquals(ULTRA_RARE_SPLASH, splashForTap(3, true))
    }

    @Test
    fun `one percent gate is strict`() {
        assertTrue(isUltraRareRoll(0.0f))
        assertTrue(isUltraRareRoll(0.0099f))
        assertFalse(isUltraRareRoll(0.01f))
        assertFalse(isUltraRareRoll(0.5f))
    }

    @Test
    fun `completion appends the golden line`() {
        assertEquals(SPLASH_LINES.size, splashBoard(false).size)
        assertEquals(SPLASH_LINES.size + 1, splashBoard(true).size)
        assertEquals(COMPLETIONIST_SPLASH, splashBoard(true).last())
        assertFalse(splashBoard(false).contains(COMPLETIONIST_SPLASH))
        assertEquals(CROWNED_STORE_KEY, "easter_eggs_crowned")
    }

    @Test
    fun `secret csv round-trips sorted and deduped`() {
        assertTrue(parseSecretsFound(null).isEmpty())
        assertTrue(parseSecretsFound("").isEmpty())
        assertEquals(setOf("logo", "splash"), parseSecretsFound("splash,, logo "))
        assertEquals("logo,splash", withSecretFound(setOf("splash"), "logo"))
        assertEquals("splash", withSecretFound(setOf("splash"), "splash"))
        assertEquals(SECRETS_STORE_KEY, "easter_eggs_found")
    }
}
