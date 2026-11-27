package com.book.player.discovery

/**
 * Clean V0 settings keys for the API-Plugins / Discover gate.
 *
 * Discovery is DISABLED by default. The Discover tab only appears in the
 * bottom bar after the user enables at least one source in
 * Settings → API Plugins (or pairs the off-Play bridge app).
 *
 * All values are plain strings in the existing Rust KV store
 * (see PlaybackStore) — no DB migration needed:
 * - master flag: "true" / "false" (default false when absent)
 * - per-plugin: "true" / "false" (default false when absent)
 */
object DiscoveryKeys {
    const val DISCOVERY_ENABLED_MASTER = "discovery_enabled_master"

    const val PLUGIN_LIBRIVOX = "librivox"
    const val PLUGIN_GUTENDEX = "gutendex"
    const val PLUGIN_OPEN_LIBRARY = "open_library"
    const val PLUGIN_ARCHIVE_ORG = "archive_org"
    const val PLUGIN_LIBEX = "libex"
    const val PLUGIN_RAVEBSD = "ravebsd"
    const val PLUGIN_BRIDGE = "bridge"
    const val PLUGIN_KESTREL = "kestrel"

    /** Pairing settings for the self-hosted RaveBSD audiobook API. */
    const val RAVEBSD_ENDPOINT_KEY = "ravebsd_endpoint"
    const val RAVEBSD_API_KEY_KEY = "ravebsd_api_key"

    /** Pairing settings for the self-hosted Kestrel streaming audio server. */
    const val KESTREL_ENDPOINT_KEY = "kestrel_endpoint"
    const val KESTREL_API_KEY_KEY = "kestrel_api_key"
    const val KESTREL_TAILSCALE_SHORTCUT_KEY = "kestrel_tailscale_shortcut"

    /** Discovery suppression settings to permanently hide or mark audiobooks as already listened. */
    const val DISMISSED_BOOK_IDS_KEY = "discovery_dismissed_ids"
    const val LISTENED_BOOK_IDS_KEY = "discovery_listened_ids"

    /** All clean-V0 plugin ids. Full (internal-only) sources are NOT listed here. */
    val CLEAN_PLUGIN_IDS: List<String> = listOf(
        PLUGIN_LIBEX,
        PLUGIN_LIBRIVOX,
        PLUGIN_GUTENDEX,
        PLUGIN_OPEN_LIBRARY,
        PLUGIN_ARCHIVE_ORG,
        PLUGIN_RAVEBSD,
        PLUGIN_BRIDGE,
        PLUGIN_KESTREL
    )

    fun pluginKey(pluginId: String): String = "plugin_enabled_$pluginId"

    /** Backup allowlist entries for these keys (see BackupRestore). */
    val BACKED_UP_KEYS: List<String> =
        listOf(DISCOVERY_ENABLED_MASTER) + CLEAN_PLUGIN_IDS.map(::pluginKey)
}
