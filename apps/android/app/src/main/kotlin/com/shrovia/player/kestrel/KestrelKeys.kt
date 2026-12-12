package com.shrovia.player.kestrel

enum class StreamDeliveryMode(val label: String) {
    SEGMENTED_30M("30m Segments"),
    LIVE_STREAM("Live Stream")
}

/**
 * Storage keys and gating helper for the self-hosted Kestrel audio streaming server.
 */
object KestrelKeys {
    const val PLUGIN_KESTREL = "kestrel"

    const val KESTREL_ENDPOINT_KEY = "kestrel_endpoint"
    const val KESTREL_API_KEY_KEY = "kestrel_api_key"
    const val KESTREL_TAILSCALE_SHORTCUT_KEY = "kestrel_tailscale_shortcut"
    const val KESTREL_LAN_BOOKMARK_KEY = "kestrel_lan_endpoint"
    const val KESTREL_SERVER_ID_KEY = "kestrel_server_id"
    const val KESTREL_LIBRARY_VERSION_KEY = "kestrel_library_version"
    const val STREAM_CACHE_CAP_MB_KEY = "kestrel_stream_cache_cap_mb"
    const val STREAM_DELIVERY_MODE_KEY = "kestrel_stream_delivery_mode"
    const val KESTREL_ADVANCED_UI_KEY = "kestrel_advanced_ui"
    const val AUDIO_OFFLOAD_ENABLED_KEY = "audio_offload_enabled"
    const val BEDTIME_GUARD_MINUTES_KEY = "bedtime_guard_minutes"
    const val AUTO_CACHE_LAN_ENABLED_KEY = "auto_cache_lan_enabled"

    const val DEFAULT_STREAM_CACHE_CAP_MB = 128

    fun parseDeliveryMode(raw: String?): StreamDeliveryMode = when (raw?.trim()) {
        StreamDeliveryMode.LIVE_STREAM.name -> StreamDeliveryMode.LIVE_STREAM
        else -> StreamDeliveryMode.SEGMENTED_30M
    }

    fun pluginKey(pluginId: String): String = "plugin_enabled_$pluginId"
    fun kestrelTracksKey(bookId: String): String = "kestrel_tracks_$bookId"
    fun kestrelCacheKey(bookId: String, trackIndex: Int, contentEtag: String?): String {
        val cleanBook = bookId.removePrefix("kestrel-")
        val cleanTag = contentEtag?.trim()?.trim('"')?.takeIf { it.isNotBlank() } ?: "v0"
        return "book:$cleanBook:track:$trackIndex:$cleanTag"
    }

    fun isEnabled(raw: String?): Boolean = raw?.toBooleanStrictOrNull() ?: false
}
