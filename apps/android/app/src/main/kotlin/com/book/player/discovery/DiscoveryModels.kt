package com.book.player.discovery

/**
 * One normalized search hit from any clean-V0 source.
 * Sources return wildly different shapes; the UI only ever sees this.
 */
data class DiscoveryBook(
    val sourceId: String,
    val remoteId: String,
    val title: String,
    val author: String,
    val description: String = "",
    val coverUrl: String? = null,
    val detailUrl: String? = null,
    /** RaveBSD's hint: "magnet", "direct", "page" or "pending". Null for other sources. */
    val linkType: String? = null
)
