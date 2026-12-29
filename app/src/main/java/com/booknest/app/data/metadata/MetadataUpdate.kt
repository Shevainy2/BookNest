package com.booknest.app.data.metadata

import com.booknest.app.data.local.BookEntity
import java.io.File
import java.util.Locale

/** Book fields that can be supplemented or updated from a public catalogue. */
enum class MetadataField {
    TITLE, AUTHOR, DESCRIPTION, GENRES, SERIES, SERIES_INDEX, YEAR, PUBLISHER, ISBN, LANGUAGE, COVER
}

data class MetadataDiff(
    val field: MetadataField,
    val currentValue: String?,
    val remoteValue: String?,
    val defaultSelected: Boolean
)

/**
 * Builds a non-destructive list of differences between a local book and a remote card.
 * Blank local fields are preselected (supplement); conflicting values require an explicit
 * user choice (update). Personal reading data is never part of this preview.
 */
object MetadataUpdateBuilder {
    fun build(book: BookEntity, remote: RemoteBook): List<MetadataDiff> {
        val result = mutableListOf<MetadataDiff>()

        fun add(
            field: MetadataField,
            current: String?,
            candidate: String?,
            canonical: (String) -> String = { it.trim().replace(Regex("\\s+"), " ") }
        ) {
            val currentClean = current?.trim()?.takeIf { it.isNotBlank() }
            val remoteClean = candidate?.trim()?.takeIf { it.isNotBlank() } ?: return
            if (currentClean != null && canonical(currentClean) == canonical(remoteClean)) return
            result += MetadataDiff(field, currentClean, remoteClean, defaultSelected = currentClean == null)
        }

        add(MetadataField.TITLE, book.title, remote.title)
        add(MetadataField.AUTHOR, book.author, remote.authors.map { it.trim() }.filter { it.isNotBlank() }.distinct().joinToString(", "))
        add(
            MetadataField.DESCRIPTION, book.description, remote.annotation,
            canonical = { it.replace('\u00A0', ' ').replace(Regex("\\s+"), " ").trim() }
        )
        add(
            MetadataField.GENRES, book.genres,
            remote.genres.map { it.trim() }.filter { it.isNotBlank() }.distinct().joinToString(", "),
            canonical = ::canonicalList
        )
        add(MetadataField.SERIES, book.series, remote.series)
        add(MetadataField.SERIES_INDEX, book.seriesIndex?.formatNumber(), remote.seriesNumber?.formatNumber())
        add(MetadataField.YEAR, book.year?.toString(), remote.publicationYear?.toString())
        add(MetadataField.PUBLISHER, book.publisher, remote.publisher)
        add(
            MetadataField.ISBN, book.isbn, remote.isbn,
            canonical = { it.filter { c -> c.isDigit() || c == 'X' || c == 'x' }.uppercase(Locale.ROOT) }
        )
        add(MetadataField.LANGUAGE, book.language, remote.language)

        val remoteCover = remote.coverUrl?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
        if (remoteCover != null) {
            val localCover = book.coverPath?.trim()?.takeIf { it.isNotBlank() }
            val hasLocalCover = localCover != null && File(localCover).isFile
            result += MetadataDiff(
                field = MetadataField.COVER,
                currentValue = localCover,
                remoteValue = remoteCover,
                defaultSelected = !hasLocalCover
            )
        }
        return result
    }

    fun apply(
        book: BookEntity,
        remote: RemoteBook,
        selected: Set<MetadataField>,
        downloadedCoverPath: String? = null
    ): BookEntity {
        var updated = book
        if (MetadataField.TITLE in selected) updated = updated.copy(title = remote.title.trim())
        if (MetadataField.AUTHOR in selected) {
            updated = updated.copy(author = remote.authors.map { it.trim() }.filter { it.isNotBlank() }.distinct().joinToString(", "))
        }
        if (MetadataField.DESCRIPTION in selected) updated = updated.copy(description = remote.annotation?.trim().orEmpty())
        if (MetadataField.GENRES in selected) {
            updated = updated.copy(genres = remote.genres.map { it.trim() }.filter { it.isNotBlank() }.distinct().joinToString(", "))
        }
        if (MetadataField.SERIES in selected) updated = updated.copy(series = remote.series?.trim()?.takeIf { it.isNotBlank() })
        if (MetadataField.SERIES_INDEX in selected) updated = updated.copy(seriesIndex = remote.seriesNumber)
        if (MetadataField.YEAR in selected) updated = updated.copy(year = remote.publicationYear)
        if (MetadataField.PUBLISHER in selected) updated = updated.copy(publisher = remote.publisher?.trim()?.takeIf { it.isNotBlank() })
        if (MetadataField.ISBN in selected) updated = updated.copy(isbn = remote.isbn?.trim()?.takeIf { it.isNotBlank() })
        if (MetadataField.LANGUAGE in selected) updated = updated.copy(language = remote.language?.trim()?.takeIf { it.isNotBlank() })
        if (MetadataField.COVER in selected && !downloadedCoverPath.isNullOrBlank()) {
            updated = updated.copy(coverPath = downloadedCoverPath)
        }
        return updated
    }

    private fun canonicalList(value: String): String =
        value.split(Regex("\\s*[,;]\\s*")).map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotBlank() }.distinct().sorted().joinToString("|")

    private fun Float.formatNumber(): String =
        if (this == toLong().toFloat()) toLong().toString() else toString().trimEnd('0').trimEnd('.')
}
