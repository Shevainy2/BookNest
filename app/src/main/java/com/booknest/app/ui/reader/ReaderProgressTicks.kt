package com.booknest.app.ui.reader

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

/** PDF pages already have page-granular progress, so each page boundary is a major mark. */
internal fun buildPdfProgressTicks(pageCount: Int): List<ReaderProgressTick> {
    if (pageCount <= 2) return emptyList()
    return (1 until pageCount - 1).map { index ->
        ReaderProgressTick(index.toFloat() / (pageCount - 1), true)
    }
}
