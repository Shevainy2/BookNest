package com.booknest.app.ui.reader

import com.booknest.app.data.local.ChapterEntity
import kotlin.math.roundToInt

/** A mark on the reader progress bar. Major marks are chapter starts, minor marks are subchapters. */
data class ReaderProgressTick(
    val position: Float,
    val major: Boolean
)

/**
 * Subchapter positions measured in the same chapter-uniform progress scale as the reader:
 * chapter position plus the heading's page fraction inside that chapter.
 */
internal fun chapterSubheadingTickPositions(
    chapterPosition: Int,
    chapterCount: Int,
    chapterPageCount: Int,
    headingPageIndexes: Collection<Int>
): List<Float> {
    if (chapterCount <= 0 || chapterPageCount <= 0) return emptyList()
    val pageSpan = (chapterPageCount - 1).coerceAtLeast(1)
    return headingPageIndexes
        .asSequence()
        .filter { it >= 0 }
        .map { pageIndex ->
            val localPage = pageIndex.coerceAtMost(chapterPageCount - 1)
            val withinChapter = if (chapterPageCount <= 1) 0f else localPage.toFloat() / pageSpan
            (chapterPosition + withinChapter) / chapterCount
        }
        .filter { it.isFinite() && it > 0f && it < 1f }
        .distinct()
        .sorted()
        .toList()
}

/**
 * Builds all marks for a text book. Chapter marks keep the existing equal-chapter progress
 * scale; subchapter marks use the real page position inside their chapter and therefore line
 * up with the thumb as it moves through pages. Duplicate positions keep the chapter mark.
 */
internal fun buildReaderProgressTicks(
    chapterCount: Int,
    subchapterPositions: List<Float>,
    /**
     * Positions in the reading order that start a chapter visible to the reader. Chapters
     * whose title was synthesized for an untitled section are omitted here even though they
     * still occupy a slice of the progress scale.
     */
    majorChapterPositions: Collection<Int> = (1 until chapterCount).toList()
): List<ReaderProgressTick> {
    if (chapterCount <= 0) return emptyList()
    val merged = sortedMapOf<Int, ReaderProgressTick>()
    fun add(position: Float, major: Boolean) {
        if (!position.isFinite() || position <= 0f || position >= 1f) return
        val key = (position * 10_000f).roundToInt()
        val existing = merged[key]
        if (existing == null || (major && !existing.major)) {
            merged[key] = ReaderProgressTick(position, major)
        }
    }
    for (index in majorChapterPositions) {
        if (index <= 0 || index >= chapterCount) continue
        add(index.toFloat() / chapterCount, true)
    }
    subchapterPositions.forEach { add(it, false) }
    return merged.values.toList()
}

/**
 * Chapters that take part in the reader's progress scale. Chapters whose title was
 * synthesized for an untitled section are excluded; they are not a separate part of the book
 * for progress purposes. If every chapter has a generated title, all chapters are kept so
 * that progress still has a meaningful scale.
 */
internal fun readerProgressChapters(chapters: List<ChapterEntity>): List<ChapterEntity> {
    val visible = chapters.filter { readerChapterDisplayTitle(it).isNotEmpty() }
    return visible.ifEmpty { chapters }
}

/**
 * Progress for a page on the visible-chapter scale. Visible chapters share the scale
 * equally. A page inside a hidden chapter stays on the boundary after the preceding visible
 * chapter (at the end of the book for a trailing hidden section); its pages still count in
 * the page number, but the hidden section gets no progress segment of its own.
 */
internal fun readerProgressForPage(
    chapters: List<ChapterEntity>,
    chapterIndex: Int,
    pageIndex: Int,
    totalPages: Int
): Float {
    if (chapters.isEmpty()) return 0f
    val scale = readerProgressChapters(chapters)
    if (scale.isEmpty()) return 0f
    val visiblePosition = scale.indexOfFirst { it.chapterIndex == chapterIndex }
    if (visiblePosition >= 0) {
        val withinChapter = when {
            // The chapter is still being paginated; stay at its beginning instead of
            // treating the partially counted pages as the final chapter length.
            totalPages <= 0 -> 0f
            totalPages == 1 -> 1f
            else -> pageIndex.toFloat() / (totalPages - 1)
        }
        return ((visiblePosition + withinChapter) / scale.size).coerceIn(0f, 1f)
    }
    val visibleBefore = scale.count { it.chapterIndex < chapterIndex }
    return (visibleBefore.toFloat() / scale.size).coerceIn(0f, 1f)
}

/** Progress at the first page of [chapterIndex] on the visible-chapter scale. */
internal fun readerProgressAtChapterStart(
    chapters: List<ChapterEntity>,
    chapterIndex: Int
): Float {
    if (chapters.isEmpty()) return 0f
    val scale = readerProgressChapters(chapters)
    if (scale.isEmpty()) return 0f
    val visiblePosition = scale.indexOfFirst { it.chapterIndex == chapterIndex }
    val position = if (visiblePosition >= 0) visiblePosition
    else scale.count { it.chapterIndex < chapterIndex }
    return (position.toFloat() / scale.size).coerceIn(0f, 1f)
}

/**
 * Stored subchapter ticks were calculated on the all-chapters scale. Convert them to the
 * visible-chapter scale and drop ticks that belong to hidden chapters. The inverse uses the
 * page fraction inside the chapter, so ticks of visible chapters remain on their real pages.
 */
internal fun remapSubchapterTicksToProgressScale(
    orderedChapters: List<ChapterEntity>,
    storedByChapter: Map<Int, List<Float>>
): List<Float> {
    if (orderedChapters.isEmpty()) return emptyList()
    val scale = readerProgressChapters(orderedChapters)
    val scalePositions = scale.withIndex().associate { it.value.chapterIndex to it.index }
    val orderedPositions = orderedChapters.withIndex().associate { it.value.chapterIndex to it.index }
    val oldCount = orderedChapters.size
    return storedByChapter.flatMap { (chapterIndex, positions) ->
        val scalePosition = scalePositions[chapterIndex] ?: return@flatMap emptyList()
        val oldPosition = orderedPositions[chapterIndex] ?: return@flatMap emptyList()
        positions.mapNotNull { stored ->
            val withinChapter = (stored * oldCount - oldPosition).coerceIn(0f, 1f)
            val mapped = (scalePosition + withinChapter) / scale.size
            mapped.takeIf { it > 0f && it < 1f }
        }
    }.distinct().sorted()
}

/** PDF pages already have page-granular progress, so each page boundary is a major mark. */
internal fun buildPdfProgressTicks(pageCount: Int): List<ReaderProgressTick> {
    if (pageCount <= 2) return emptyList()
    return (1 until pageCount - 1).map { index ->
        ReaderProgressTick(index.toFloat() / (pageCount - 1), true)
    }
}
