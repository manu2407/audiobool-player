package com.book.player.discovery.plugins

import com.book.player.discovery.DiscoveryBook
import com.book.player.discovery.DiscoveryKeys
import okhttp3.OkHttpClient

/**
 * LibriVox public-domain audiobooks, searched through the Internet Archive
 * index of the `librivoxaudio` collection (LibriVox hosts every file there).
 *
 * Why not the native LibriVox API? Its title endpoint 404s server-side
 * (verified 2026-09-11: `author/<name>` works, `title/<anything>` 404s),
 * and title search is what users type. Revisit if LibriVox fixes it.
 *
 * No key, plain HTTPS GET. Parsing is pure for unit tests.
 */
object LibrivoxPlugin {

    const val SOURCE_ID = DiscoveryKeys.PLUGIN_LIBRIVOX

    fun sanitize(raw: String): String = IaSearch.sanitize(raw)

    fun parse(body: String): List<DiscoveryBook> =
        IaSearch.parse(SOURCE_ID, "LibriVox volunteers", body)

    /** Network call — keep off the main thread (repository wraps with Dispatchers.IO). */
    fun search(client: OkHttpClient, query: String, limit: Int = 25): List<DiscoveryBook> =
        IaSearch.search(client, SOURCE_ID, "LibriVox volunteers", "collection:librivoxaudio", query, limit)
}
