package com.shrovia.player.kestrel

/**
 * Storage keys and gating helper for the self-hosted Kestrel audio streaming server.
 */
object KestrelKeys {
    const val PLUGIN_KESTREL = "kestrel"

    const val KESTREL_ENDPOINT_KEY = "kestrel_endpoint"
    const val KESTREL_API_KEY_KEY = "kestrel_api_key"
    const val KESTREL_TAILSCALE_SHORTCUT_KEY = "kestrel_tailscale_shortcut"

    fun pluginKey(pluginId: String): String = "plugin_enabled_$pluginId"

    fun isEnabled(raw: String?): Boolean = raw?.toBooleanStrictOrNull() ?: false
}
