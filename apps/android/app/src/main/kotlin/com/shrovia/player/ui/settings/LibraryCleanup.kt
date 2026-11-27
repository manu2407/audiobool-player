package com.shrovia.player.ui.settings

import com.shrovia.player.model.BookSummary
import java.io.File

/**
 * Real Clean Up analysis — no deletions here, pure report.
 *
 * - Invalid: library rows whose audio file no longer exists on disk. The
 *   native scanner prunes these on its next scan (`remove_file`), so the
 *   confirm step is a rescan trigger, never a file delete.
 * - Duplicates: same fingerprint (identical content indexed twice, e.g. from
 *   older imports) or same normalized title+author with different files
 *   (possible duplicate editions the user may want to delete manually).
 *   Audio files are never deleted by Clean Up — duplicates are reported so
 *   the user can remove them from the Library screen.
 */
data class CleanupReport(
    val invalid: List<BookSummary> = emptyList(),
    val duplicateGroups: List<List<BookSummary>> = emptyList()
) {
    val duplicateCount: Int get() = duplicateGroups.sumOf { it.size - 1 }
    val isClean: Boolean get() = invalid.isEmpty() && duplicateGroups.isEmpty()
}

fun analyzeLibraryCleanup(
    books: List<BookSummary>,
    fileExists: (String) -> Boolean = { path -> File(path).exists() }
): CleanupReport {
    val invalid = books.filter {
        try {
            !fileExists(it.file_path)
        } catch (_: Exception) {
            false
        }
    }

    val fingerprintGroups = books
        .filter { it.fingerprint.isNotBlank() }
        .groupBy { it.fingerprint }
        .values
        .filter { it.size > 1 }
        .map { it.sortedBy { book -> book.file_path } }

    // Title+author groups catch same-book-different-encode cases. Exclude
    // groups already covered by fingerprint so counts never double-report.
    val fingerprinted = fingerprintGroups.flatten().toSet()
    val titleAuthorGroups = books
        .filter { it !in fingerprinted }
        .groupBy { "${it.title.trim().lowercase()}|${(it.author ?: "").trim().lowercase()}" }
        .values
        .filter { group ->
            group.size > 1 &&
                group.map { it.file_path }.toSet().size > 1 &&
                group.first().title.isNotBlank()
        }
        .map { it.sortedBy { book -> book.file_path } }

    return CleanupReport(
        invalid = invalid.sortedBy { it.file_path },
        duplicateGroups = (fingerprintGroups + titleAuthorGroups)
            .sortedByDescending { it.size }
    )
}
