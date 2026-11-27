package com.book.player.discovery

import com.book.player.discovery.catalog.LibexCatalogPlugin
import com.book.player.discovery.plugins.ArchiveOrgPlugin
import com.book.player.discovery.plugins.GutendexPlugin
import com.book.player.discovery.plugins.LibrivoxPlugin
import com.book.player.discovery.plugins.OpenLibraryPlugin
import com.book.player.discovery.plugins.RavebsdPlugin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * One search entry point for all clean-V0 sources.
 *
 * - One source at a time (UI source chips): a slow source can never block
 *   the others, and failures stay scoped to the selected tab.
 * - LibriVox + Archive.org share the IaSearch backend (different scope
 *   filters); Open Library + Gutendex have their own native APIs.
 * - No caching in V0 — search is explicit and user-initiated only.
 */
class DiscoveryRepository(
    private val client: OkHttpClient = defaultClient(),
    /** Live pairing values from Settings → API Plugins; read at search time. */
    private val ravebsdConfig: suspend () -> Pair<String, String> = {
        RavebsdPlugin.DEFAULT_ENDPOINT to RavebsdPlugin.DEFAULT_API_KEY
    }
) {
    suspend fun search(sourceId: String, query: String): List<DiscoveryBook> =
        withContext(Dispatchers.IO) {
            try {
                when (sourceId) {
                    DiscoveryKeys.PLUGIN_LIBEX -> {
                        val catalog = LibexCatalogPlugin.quickSearch(client, query)
                        catalog.map { b ->
                            DiscoveryBook(
                                sourceId = DiscoveryKeys.PLUGIN_LIBEX,
                                remoteId = b.id.removePrefix("libex-"),
                                title = b.title,
                                author = b.author,
                                description = b.description,
                                coverUrl = b.coverUrl
                            )
                        }
                    }
                    LibrivoxPlugin.SOURCE_ID -> LibrivoxPlugin.search(client, query)
                    GutendexPlugin.SOURCE_ID -> GutendexPlugin.search(client, query)
                    OpenLibraryPlugin.SOURCE_ID -> OpenLibraryPlugin.search(client, query)
                    ArchiveOrgPlugin.SOURCE_ID -> ArchiveOrgPlugin.search(client, query)
                    RavebsdPlugin.SOURCE_ID -> {
                        val (endpoint, apiKey) = ravebsdConfig()
                        RavebsdPlugin.search(client, query, endpoint, apiKey)
                    }
                    else -> emptyList()
                }
            } catch (e: RavebsdPlugin.RavebsdException) {
                throw e
            } catch (_: Exception) {
                // Offline / DNS / TLS failures surface as empty + UI error flag.
                throw DiscoveryException(sourceId)
            }
        }

    suspend fun searchNarrator(sourceId: String, narratorName: String): List<DiscoveryBook> =
        withContext(Dispatchers.IO) {
            try {
                if (sourceId == DiscoveryKeys.PLUGIN_LIBEX) {
                    val catalog = LibexCatalogPlugin.getBooksByNarrator(client, narratorName)
                    catalog.map { b ->
                        DiscoveryBook(
                            sourceId = DiscoveryKeys.PLUGIN_LIBEX,
                            remoteId = b.id.removePrefix("libex-"),
                            title = b.title,
                            author = b.author,
                            description = b.description,
                            coverUrl = b.coverUrl
                        )
                    }
                } else {
                    search(sourceId, narratorName)
                }
            } catch (e: Exception) {
                search(sourceId, narratorName)
            }
        }

    suspend fun searchAuthor(sourceId: String, authorName: String): List<DiscoveryBook> =
        withContext(Dispatchers.IO) {
            try {
                if (sourceId == DiscoveryKeys.PLUGIN_LIBEX) {
                    val catalog = LibexCatalogPlugin.getBooksByAuthor(client, authorName)
                    catalog.map { b ->
                        DiscoveryBook(
                            sourceId = DiscoveryKeys.PLUGIN_LIBEX,
                            remoteId = b.id.removePrefix("libex-"),
                            title = b.title,
                            author = b.author,
                            description = b.description,
                            coverUrl = b.coverUrl
                        )
                    }
                } else {
                    search(sourceId, authorName)
                }
            } catch (e: Exception) {
                search(sourceId, authorName)
            }
        }

    /** RaveBSD only: get the magnet / direct link behind a search hit. */
    suspend fun resolveRavebsd(remoteId: String): RavebsdPlugin.ResolvedLink =
        withContext(Dispatchers.IO) {
            val (endpoint, apiKey) = ravebsdConfig()
            RavebsdPlugin.resolve(client, remoteId, endpoint, apiKey)
        }

    companion object {
        /** Client for the slower archive / public-domain sources. */
        fun defaultClient(): OkHttpClient = com.book.player.BookPlayerApp.getOrCreateHttpClient().newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()

        /**
         * Client for live catalog calls (LibexDB + iTunes). Short enough that
         * Discover never hangs, long enough for LibexDB's catalog payloads.
         */
        fun catalogClient(): OkHttpClient = com.book.player.BookPlayerApp.getOrCreateHttpClient().newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}

class DiscoveryException(val sourceId: String) : Exception("Discovery search failed: $sourceId")
