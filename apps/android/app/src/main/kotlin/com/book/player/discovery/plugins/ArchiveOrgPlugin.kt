package com.book.player.discovery.plugins

import com.book.player.discovery.DiscoveryBook
import com.book.player.discovery.DiscoveryKeys
import okhttp3.OkHttpClient

/**
 * General Internet Archive audio (`mediatype:audio`).
 *
 * Broader than the LibriVox entry (which is pre-scoped to the
 * `librivoxaudio` collection): old-time radio, talks, community uploads.
 * Quality varies — the detail page lets users judge before downloading.
 * No key, plain HTTPS GET. Parsing is pure for unit tests.
 */
object ArchiveOrgPlugin {

    const val SOURCE_ID = DiscoveryKeys.PLUGIN_ARCHIVE_ORG

    fun parse(body: String): List<DiscoveryBook> =
        IaSearch.parse(SOURCE_ID, "Unknown uploader", body)

    /** Network call — keep off the main thread (repository wraps with Dispatchers.IO). */
    fun search(client: OkHttpClient, query: String, limit: Int = 25): List<DiscoveryBook> =
        IaSearch.search(client, SOURCE_ID, "Unknown uploader", "mediatype:audio", query, limit)
}
