package com.book.player.discovery

/**
 * Clean-V0 plugin catalogue — metadata only, NO network calls in PR1.
 *
 * Safe, keyless, ToS-clean sources ship directly in the main APK.
 * Credentialed / grey-area sources live ONLY in the off-Play bridge app
 * and are represented here by the single [PLUGIN_BRIDGE] entry
 * (one pairing → many connectors behind it).
 */
data class DiscoveryPluginMeta(
    val id: String,
    val displayName: String,
    val description: String,
    /** True for the bridge row (needs endpoint + API key, not a toggle alone). */
    val needsPairing: Boolean = false
)

object DiscoveryPlugins {
    val CLEAN: List<DiscoveryPluginMeta> = listOf(
        DiscoveryPluginMeta(
            id = DiscoveryKeys.PLUGIN_LIBEX,
            displayName = "Audible Catalog (Libex)",
            description = "Open, unrestricted Audible metadata API — titles, authors, narrators, and series"
        ),
        DiscoveryPluginMeta(
            id = DiscoveryKeys.PLUGIN_LIBRIVOX,
            displayName = "LibriVox",
            description = "Free public-domain audiobooks, no account needed"
        ),
        DiscoveryPluginMeta(
            id = DiscoveryKeys.PLUGIN_GUTENDEX,
            displayName = "Project Gutenberg",
            description = "Free ebooks metadata via Gutendex, no key needed"
        ),
        DiscoveryPluginMeta(
            id = DiscoveryKeys.PLUGIN_OPEN_LIBRARY,
            displayName = "Open Library",
            description = "Book metadata search, no key needed"
        ),
        DiscoveryPluginMeta(
            id = DiscoveryKeys.PLUGIN_ARCHIVE_ORG,
            displayName = "Internet Archive",
            description = "Public audio collections, no key needed"
        ),
        DiscoveryPluginMeta(
            id = DiscoveryKeys.PLUGIN_RAVEBSD,
            displayName = "RaveBSD (self-hosted)",
            description = "Your audiobook API — pair its address and X-API-Key",
            needsPairing = true
        ),
        DiscoveryPluginMeta(
            id = DiscoveryKeys.PLUGIN_BRIDGE,
            displayName = "Bridge app (local)",
            description = "Pair the open-source companion for your own Audible / Telegram library",
            needsPairing = true
        ),
        DiscoveryPluginMeta(
            id = DiscoveryKeys.PLUGIN_KESTREL,
            displayName = "Kestrel Audio Server (self-hosted)",
            description = "High-performance Rust audio streamer — O(1) byte-range HTTP 206 streaming for your personal library",
            needsPairing = true
        )
    )
}
