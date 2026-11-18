package com.book.player.discovery

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoveryVisibilityTest {

    @Test
    fun `hidden by default when master absent`() {
        assertFalse(DiscoveryVisibility.isDiscoveryVisible(null, setOf(DiscoveryKeys.PLUGIN_LIBRIVOX)))
        assertFalse(DiscoveryVisibility.isDiscoveryVisible("", emptySet()))
    }

    @Test
    fun `hidden when master false even with plugins enabled`() {
        assertFalse(
            DiscoveryVisibility.isDiscoveryVisible(
                "false",
                setOf(DiscoveryKeys.PLUGIN_LIBRIVOX, DiscoveryKeys.PLUGIN_BRIDGE)
            )
        )
    }

    @Test
    fun `hidden when master true but no plugin enabled`() {
        assertFalse(DiscoveryVisibility.isDiscoveryVisible("true", emptySet()))
    }

    @Test
    fun `visible when master true and one clean plugin enabled`() {
        assertTrue(
            DiscoveryVisibility.isDiscoveryVisible("true", setOf(DiscoveryKeys.PLUGIN_GUTENDEX))
        )
        assertTrue(
            DiscoveryVisibility.isDiscoveryVisible("true", setOf(DiscoveryKeys.PLUGIN_BRIDGE))
        )
    }

    @Test
    fun `unknown plugin ids do not unlock discovery`() {
        assertFalse(DiscoveryVisibility.isDiscoveryVisible("true", setOf("audiobookbay")))
    }

    @Test
    fun `recomputed master is any-clean-plugin-enabled`() {
        assertTrue(DiscoveryVisibility.recomputedMaster(setOf(DiscoveryKeys.PLUGIN_LIBRIVOX)))
        assertFalse(DiscoveryVisibility.recomputedMaster(emptySet()))
        assertFalse(DiscoveryVisibility.recomputedMaster(setOf("audiobookbay")))
    }
}
