package com.booknest.app.ui.reader

import androidx.compose.ui.text.intl.LocaleList
import com.booknest.app.data.local.ChapterEntity

/** Everything that can change the pagination of one chapter is part of this key. */
internal fun readerPageCacheKey(
    layoutSignature: String,
    chapter: ChapterEntity,
    imageDims: Map<String, ImageDimensions>,
    hyphenationLocale: LocaleList?
): String = "$layoutSignature|${chapter.chapterIndex}|" +
    "${chapter.blocksJson.length}:${chapter.blocksJson.hashCode()}|" +
    "${imageDims.hashCode()}|$hyphenationLocale"

/**
 * In-process cache of paginated chapters. The page layout depends on typography, viewport,
 * chapter content and image sizes, so callers include all of those in the key. Cached lists
 * are immutable snapshots: the reader copies them into its own mutable pager list.
 *
 * The cache is deliberately bounded. It keeps the chapter the reader is on plus the adjacent
 * chapters that were prefetched, which is what makes reopening the same book immediate.
 */
object ReaderPageCache {
    internal const val MAX_ENTRIES = 6
    internal const val MAX_TOTAL_PAGES = 2_500

    private val entries = object : LinkedHashMap<String, List<ReaderPage>>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<ReaderPage>>?): Boolean = false
    }
    private var totalPages = 0

    @Synchronized
    fun get(key: String): List<ReaderPage>? = entries[key]

    @Synchronized
    fun put(key: String, pages: List<ReaderPage>) {
        if (pages.isEmpty() || pages.size > MAX_TOTAL_PAGES) return
        entries.remove(key)?.let { totalPages -= it.size }
        entries[key] = pages.toList()
        totalPages += pages.size
        val iterator = entries.entries.iterator()
        while (iterator.hasNext() && (entries.size > MAX_ENTRIES || totalPages > MAX_TOTAL_PAGES)) {
            val eldest = iterator.next()
            totalPages -= eldest.value.size
            iterator.remove()
        }
    }

    @Synchronized
    fun clear() {
        entries.clear()
        totalPages = 0
    }
}
