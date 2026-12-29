package com.booknest.app.data.metadata

import java.util.Locale

/** Public catalogues supported by the online metadata search. */
enum class SourceType(val displayName: String) {
    AUTHOR_TODAY("Author.Today"),
    SEARCHFLOOR("Searchfloor"),
    LITMIR("Litmir"),
    LITNET("Litnet"),
    ROYALLIB("RoyalLib"),
    FLIBUSTA("Flibusta"),
    FANTASY_WORLDS("Fantasy Worlds")
}

/**
 * A book card returned by a public catalogue. Search results may contain only a subset
 * of the fields; [detailLoaded] tells whether the full public work page was read.
 */
data class RemoteBook(
    val source: SourceType,
    val externalId: String,
    val url: String,
    val title: String,
    val authors: List<String> = emptyList(),
    val coverUrl: String? = null,
    val annotation: String? = null,
    val genres: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val series: String? = null,
    val seriesNumber: Float? = null,
    val publicationStatus: String? = null,
    val publicationYear: Int? = null,
    val publisher: String? = null,
    val isbn: String? = null,
    val language: String? = null,
    val totalPages: Int? = null,
    val textCharacters: Long? = null,
    val score: Float = 0f,
    val detailLoaded: Boolean = false
) {
    val authorText: String get() = authors.joinToString(", ").ifBlank { "—" }
    val sourceKey: String get() = "${source.name}:$externalId"
}

internal fun String.normalized(): String =
    trim().lowercase(Locale.ROOT).replace('ё', 'е').replace(Regex("\\s+"), " ")

internal fun String.normalizedTitle(): String =
    normalized()
        .replace(Regex("[«»\"'„“”‘’]"), "")
        .replace(Regex("[.,:;!?—–-]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

internal fun String.normalizedIsbn(): String =
    filter { it.isDigit() || it == 'X' || it == 'x' }.uppercase(Locale.ROOT)
