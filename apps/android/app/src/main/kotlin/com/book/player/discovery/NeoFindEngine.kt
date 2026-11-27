package com.book.player.discovery

import com.book.player.discovery.catalog.CatalogBook
import com.book.player.model.BookSummary

/**
 * Neo-Find — the primary Discover ranking engine.
 *
 * Powers live LibexDB exploration with dual-mode comparison:
 * 1. Global Raw Trends: Pure unweighted charts from LibexDB worldwide.
 * 2. Personalized Lens: Scores & ranks books against the user's local audiobook
 *    library, matching authors, voice actors, and saga continuations.
 */
object NeoFindEngine {

    data class TagCategory(
        val categoryName: String,
        val tags: List<Pair<String, String>>
    )

    val GENRES = listOf(
        "Trending" to "Trending",
        "Sci-Fi & Space" to "Sci-Fi & Space Opera",
        "Epic Fantasy" to "Epic Fantasy",
        "Thriller & Mystery" to "Mystery & Thriller",
        "Cyberpunk & LitRPG" to "Cyberpunk & LitRPG",
        "Historical Fiction" to "Historical Fiction",
        "Horror & Dark" to "Horror & Gothic",
        "Bestsellers" to "Bestsellers",
        "Romance" to "Romance & Drama",
        "Classics" to "Classics & Literature",
        "Non-Fiction" to "Non-Fiction & Science",
        "Post-Apocalyptic" to "Post-Apocalyptic",
        "Adventure" to "Adventure & Action",
        "True Crime" to "True Crime",
        "Business" to "Business & Careers",
        "Self-Improvement" to "Self-Improvement & Habits"
    )

    val TAG_CATEGORIES = listOf(
        TagCategory(
            categoryName = "Featured & Popular",
            tags = listOf(
                "Trending" to "Trending",
                "Bestsellers" to "Bestsellers",
                "Classics" to "Classics & Literature"
            )
        ),
        TagCategory(
            categoryName = "Speculative Fiction",
            tags = listOf(
                "Sci-Fi & Space" to "Sci-Fi & Space Opera",
                "Epic Fantasy" to "Epic Fantasy",
                "Cyberpunk & LitRPG" to "Cyberpunk & LitRPG",
                "Post-Apocalyptic" to "Post-Apocalyptic"
            )
        ),
        TagCategory(
            categoryName = "Suspense & Drama",
            tags = listOf(
                "Thriller & Mystery" to "Mystery & Thriller",
                "Horror & Dark" to "Horror & Gothic",
                "Historical Fiction" to "Historical Fiction",
                "Romance" to "Romance & Drama",
                "Adventure" to "Adventure & Action",
                "True Crime" to "True Crime"
            )
        ),
        TagCategory(
            categoryName = "Knowledge & Ideas",
            tags = listOf(
                "Non-Fiction" to "Non-Fiction & Science",
                "Philosophy" to "Philosophy & Mind",
                "Biography" to "Biography & Memoirs",
                "Business" to "Business & Careers",
                "Self-Improvement" to "Self-Improvement & Habits"
            )
        )
    )

    fun processBooks(
        rawBooks: List<CatalogBook>,
        libraryBooks: List<BookSummary>,
        isPersonalized: Boolean,
        dismissedIds: Set<String> = emptySet(),
        listenedIds: Set<String> = emptySet()
    ): List<CatalogBook> {
        // Suppress dismissed books
        val visible = rawBooks.filter { it.id !in dismissedIds }

        if (!isPersonalized) {
            // Mode 1: Pure Raw Global Trends from LibexDB
            return visible.map { book ->
                val ratingStr = book.rating?.takeIf { it > 0.0 }?.let { String.format("%.1f★", it) }
                val rawReason = when {
                    ratingStr != null -> "$ratingStr • Global Trend"
                    !book.genre.isNullOrBlank() -> "Top pick in ${book.genre}"
                    else -> "🌐 LibexDB Global Trend"
                }
                book.copy(recommendationReason = rawReason)
            }.sortedByDescending { it.rating ?: 0.0 }
        }

        // Mode 2: Personalized Lens
        val libraryAuthors = libraryBooks.mapNotNull { it.author?.trim()?.lowercase() }.filter { it.isNotEmpty() }.toSet()
        val libraryNarrators = libraryBooks.mapNotNull { it.narrator?.trim()?.lowercase() }.filter { it.isNotEmpty() }.toSet()
        val librarySeries = libraryBooks.mapNotNull { it.series?.trim()?.lowercase() }.filter { it.isNotEmpty() }.toSet()
        val libraryTitles = libraryBooks.map { it.title.trim().lowercase() }.toSet()

        data class ScoredBook(val book: CatalogBook, val score: Double, val reason: String)

        val scored = visible.map { b ->
            var score = (b.rating ?: 4.0) * 8.0
            var reason: String? = null

            val bTitle = b.title.trim().lowercase()
            val bAuthor = b.author.trim().lowercase()
            val bNarrator = b.narrator?.trim()?.lowercase()
            val bSeries = b.series?.name?.trim()?.lowercase()

            val isOwned = libraryTitles.any { it.contains(bTitle) || bTitle.contains(it) }
            val isListened = b.id in listenedIds

            val authorMatch = libraryAuthors.firstOrNull { bAuthor.contains(it) || it.contains(bAuthor) }
            val narratorMatch = bNarrator?.let { n -> libraryNarrators.firstOrNull { n.contains(it) || it.contains(n) } }
            val seriesMatch = bSeries?.let { s -> librarySeries.firstOrNull { s.contains(it) || it.contains(s) } }

            when {
                isListened -> {
                    score += 10.0
                    reason = "✓ Already Listened"
                }
                seriesMatch != null -> {
                    score += 260.0
                    reason = "✨ Next in your series (${b.series?.name})"
                }
                authorMatch != null -> {
                    score += 180.0
                    reason = "✨ Author in your library (${b.author})"
                }
                narratorMatch != null -> {
                    score += 120.0
                    reason = "🎙 Voiced by ${b.narrator} (in your library)"
                }
                isOwned -> {
                    score += 40.0
                    reason = "✓ In your Library"
                }
                else -> {
                    score += 20.0
                    reason = b.genre?.let { "✨ Matched to your taste in $it" } ?: "✨ Recommended for you"
                }
            }

            ScoredBook(b.copy(recommendationReason = reason), score, reason)
        }

        return scored.sortedByDescending { it.score }.map { it.book }
    }
}
