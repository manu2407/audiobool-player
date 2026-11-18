package com.book.player.discovery

/**
 * Pure gating logic for the Discover tab — no Android dependencies,
 * fully unit-testable.
 *
 * Rule (clean V0):
 * - Discovery is visible iff the master flag is true AND at least one
 *   clean plugin (or the paired bridge) is enabled.
 * - Absent/blank values count as disabled (fresh install default).
 */
object DiscoveryVisibility {

    fun isEnabled(raw: String?): Boolean = raw?.toBooleanStrictOrNull() ?: false

    fun isDiscoveryVisible(
        masterRaw: String?,
        enabledPluginIds: Collection<String>
    ): Boolean {
        if (!isEnabled(masterRaw)) return false
        return enabledPluginIds.any { it in DiscoveryKeys.CLEAN_PLUGIN_IDS }
    }

    /**
     * Recomputes what the master flag SHOULD be after a toggle, so callers
     * can keep master and per-plugin keys consistent:
     * master = any plugin enabled.
     */
    fun recomputedMaster(enabledPluginIds: Collection<String>): Boolean =
        enabledPluginIds.any { it in DiscoveryKeys.CLEAN_PLUGIN_IDS }
}
