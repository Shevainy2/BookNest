package com.booknest.app.ui.reader

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.booknest.app.data.JsonCodec
import com.booknest.app.data.local.ChapterEntity
import com.booknest.app.domain.model.AppSettings
import com.booknest.app.domain.model.ReaderAnchor
import com.booknest.app.domain.model.ReaderSettings
import com.booknest.formats.BlockType
import com.booknest.formats.ContentBlock
import kotlinx.coroutines.yield
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import kotlin.math.abs

val LocalReaderHyphenationLocale = compositionLocalOf<LocaleList?> { null }

fun readerHyphenationLocale(settings: AppSettings, languageTag: String? = null): LocaleList? {
    val raw = languageTag?.trim()?.takeIf { it.isNotEmpty() } ?: settings.language
    val primary = raw.lowercase().replace('_', '-').substringBefore('-')
    return runCatching { LocaleList(primary.ifEmpty { "ru" }) }.getOrNull()
}

sealed interface PageItem {
    val blockIndex: Int
    val gapAfter: Dp

    data class TextItem(
        override val blockIndex: Int,
        val start: Int,
        val end: Int,
        val text: String,
        val type: BlockType,
        val firstInBlock: Boolean,
        override val gapAfter: Dp,
        /** True when this chunk contains the final line(s) of the block. */
        val blockEnded: Boolean = true
    ) : PageItem

    data class ImageItem(
        override val blockIndex: Int,
        val mediaKey: String,
        val widthPx: Int,
        val heightPx: Int,
        override val gapAfter: Dp
    ) : PageItem

    data class SeparatorItem(override val blockIndex: Int, override val gapAfter: Dp) : PageItem
}

data class ReaderPage(
    val chapterIndex: Int,
    val chapterTitle: String,
    val items: List<PageItem>
)

data class ImageDimensions(val width: Int, val height: Int)

object ReaderTextStyles {
    fun styleFor(
        type: BlockType, settings: AppSettings, family: FontFamily, color: Color,
        firstInBlock: Boolean, localeList: LocaleList? = null
    ): TextStyle {
        val reader = settings.reader
        val factor = when (type) {
            BlockType.HEADING1 -> 1.55f
            BlockType.HEADING2 -> 1.3f
            BlockType.HEADING3 -> 1.12f
            BlockType.FOOTNOTE -> 0.84f
            else -> 1f
        }
        val weight = when (type) {
            BlockType.HEADING1, BlockType.HEADING2, BlockType.HEADING3 -> FontWeight.Bold
            else -> FontWeight(reader.fontWeight.coerceIn(100, 900))
        }
        val italic = type == BlockType.QUOTE || type == BlockType.EPIGRAPH
        val align = when (reader.textAlign) {
            "center" -> TextAlign.Center
            "justify" -> TextAlign.Justify
            else -> TextAlign.Start
        }
        val lineFactor = if (type.name.startsWith("HEADING")) maxOf(1.24f, reader.lineHeight) else reader.lineHeight
        val indent = if (firstInBlock && type == BlockType.PARAGRAPH) reader.paragraphIndent.sp else 0.sp
        return TextStyle(
            color = color,
            fontFamily = family,
            fontSize = (reader.fontSize * factor).sp,
            fontWeight = weight,
            fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
            lineHeight = (reader.fontSize * factor * lineFactor).sp,
            letterSpacing = reader.letterSpacing.sp,
            textAlign = align,
            textIndent = TextIndent(firstLine = indent),
            localeList = localeList,
            // Hyphenation is user-selectable in reading settings. Some Android 14 vendor
            // text engines drop Justify when auto-hyphenation is enabled in the same
            // paragraph style, so it is off by default and can be enabled explicitly.
            lineBreak = LineBreak.Paragraph,
            hyphens = if (reader.hyphenation) Hyphens.Auto else Hyphens.None
        )
    }

    fun gapAfter(type: BlockType, settings: AppSettings): TextUnit {
        val base = settings.reader.paragraphSpacing
        return when (type) {
            BlockType.HEADING1 -> (base + 16f).sp
            BlockType.HEADING2 -> (base + 12f).sp
            BlockType.HEADING3 -> (base + 8f).sp
            BlockType.SEPARATOR -> (base + 4f).sp
            else -> base.sp
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
val ReaderPaginationDispatcher: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1)

/** Lower-priority lane for the optional whole-book page-count scan. */
@OptIn(ExperimentalCoroutinesApi::class)
val ReaderCountScanDispatcher: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1)

/**
 * Small LRU of decoded chapter blocks. Large books repeat JSON decoding for the same
 * chapter in normal pagination, prefetching and the page-count scan; caching avoids
 * parsing half-megabyte JSON strings several times.
 */
object ReaderBlockCache {
    private const val MAX_ENTRIES = 6
    private val cache = object : LinkedHashMap<String, List<com.booknest.formats.ContentBlock>>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<com.booknest.formats.ContentBlock>>?): Boolean =
            size > MAX_ENTRIES
    }

    @Synchronized
    fun blocks(chapter: ChapterEntity): List<com.booknest.formats.ContentBlock> {
        val key = "${chapter.bookId}|${chapter.chapterIndex}|${chapter.blocksJson.length}|${chapter.blocksJson.hashCode()}"
        return cache[key] ?: JsonCodec.decodeBlocks(chapter.blocksJson).also { cache[key] = it }
    }
}

data class TocEntry(
    val chapterIndex: Int,
    val blockIndex: Int,
    val title: String,
    /** 0 — chapter, 1 — subchapter, 2 — deeper subchapter. */
    val level: Int,
    val isChapter: Boolean
)

internal data class ChapterSubheading(
    val blockIndex: Int,
    val title: String,
    val level: Int
)

private fun normalizeTocTitle(value: String): String =
    value.trim().lowercase().replace(Regex("\\s+"), " ")

private fun isMeaningfulTocTitle(value: String): Boolean = value.any { it.isLetterOrDigit() }

private val GENERATED_CHAPTER_TITLE = Regex("^(?:chapter|глава)\\s+\\d+$")

/**
 * Keeps legacy imports clean: untitled FB2 sections used to receive synthetic
 * "Chapter N" titles, and file-less parser chapters could receive "Глава N". Such a title
 * is hidden from the TOC only when the chapter has no matching heading in its content;
 * a real chapter actually called "Chapter 3"/"Глава 3" stays visible.
 */
private fun hasGeneratedChapterTitle(chapter: ChapterEntity): Boolean {
    val title = chapter.title.trim()
    if (!GENERATED_CHAPTER_TITLE.matches(title.lowercase())) return false
    val normalized = normalizeTocTitle(title)
    return ReaderBlockCache.blocks(chapter).none { block ->
        (block.type == BlockType.HEADING1 || block.type == BlockType.HEADING2 || block.type == BlockType.HEADING3) &&
            normalizeTocTitle(block.text) == normalized
    }
}

/**
 * Title that may be shown in reader chrome, search and progress. Untitled sections whose
 * title was synthesized by the parser/importer are intentionally blank, just as they are
 * hidden from the table of contents. The stored chapter title is not changed.
 */
internal fun readerChapterDisplayTitle(chapter: ChapterEntity): String =
    if (isMeaningfulTocTitle(chapter.title) && !hasGeneratedChapterTitle(chapter)) chapter.title else ""

/** Subheadings that belong to [chapter]'s nested table of contents, in reading order. */
internal fun chapterSubheadings(chapter: ChapterEntity): List<ChapterSubheading> {
    val blocks = ReaderBlockCache.blocks(chapter)
    val titleIndex = blocks.indexOfFirst { block ->
        (block.type == BlockType.HEADING1 || block.type == BlockType.HEADING2 || block.type == BlockType.HEADING3) &&
            normalizeTocTitle(block.text) == normalizeTocTitle(chapter.title)
    }
    // Skip the chapter's own heading (and any body/book title before it); only nested
    // subheadings become children in the table of contents.
    val start = if (titleIndex >= 0) titleIndex + 1 else 1
    val result = mutableListOf<ChapterSubheading>()
    for (index in start until blocks.size) {
        val block = blocks[index]
        if (block.type != BlockType.HEADING1 && block.type != BlockType.HEADING2 && block.type != BlockType.HEADING3) continue
        val text = block.text.trim()
        if (text.isEmpty() || !isMeaningfulTocTitle(text)) continue
        val level = if (block.type == BlockType.HEADING3) 2 else 1
        result += ChapterSubheading(index, text, level)
    }
    return result
}

/**
 * Builds the nested table of contents from chapter titles plus HEADING2/HEADING3 blocks.
 * Runs off the main thread from TocSheet; decoded blocks come from ReaderBlockCache.
 */
fun buildTocEntries(chapters: List<ChapterEntity>): List<TocEntry> {
    // Scene-break subtitles such as «* * *» or «—» are parsed as headings by FB2/EPUB and
    // must not turn into pseudo-chapters in the table of contents. A real title contains
    // at least one letter or digit.
    val result = mutableListOf<TocEntry>()
    for (chapter in chapters.sortedBy { it.chapterIndex }) {
        val chapterTitle = readerChapterDisplayTitle(chapter)
        if (chapterTitle.isNotEmpty()) {
            result += TocEntry(chapter.chapterIndex, 0, chapterTitle, 0, true)
        }
        for (subheading in chapterSubheadings(chapter)) {
            result += TocEntry(chapter.chapterIndex, subheading.blockIndex, subheading.title, subheading.level, false)
        }
    }
    return result
}

/** In-process cache of the nested TOC; avoids re-decoding all chapters on every open. */
object ReaderTocCache {
    private val cache = object : LinkedHashMap<String, List<TocEntry>>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<TocEntry>>?): Boolean = size > 6
    }
    private fun key(chapters: List<ChapterEntity>): String =
        chapters.joinToString("|") { "${it.bookId}:${it.chapterIndex}:${it.title.hashCode()}:${it.blocksJson.length}:${it.blocksJson.hashCode()}" }
    @Synchronized fun get(chapters: List<ChapterEntity>): List<TocEntry>? = cache[key(chapters)]
    @Synchronized fun put(chapters: List<ChapterEntity>, entries: List<TocEntry>) { cache[key(chapters)] = entries }
}

class ReaderPaginator(
    private val measurer: TextMeasurer,
    private val density: Density
) {
    /**
     * Paginates a chapter and reports pages through [onPage] as soon as they are complete.
     * The loop yields to the main dispatcher every few blocks, so even a chapter with
     * thousands of paragraphs keeps the UI responsive and can display its first page long
     * before the whole chapter has been paginated.
     */
    suspend fun paginate(
        chapters: List<ChapterEntity>,
        settings: AppSettings,
        family: FontFamily,
        textColor: Color,
        widthPx: Int,
        heightPx: Int,
        images: Map<String, ImageDimensions>,
        hyphenationLocale: LocaleList? = null,
        dispatcher: CoroutineDispatcher = ReaderPaginationDispatcher,
        onPage: (ReaderPage) -> Unit
    ): Unit = withContext(dispatcher) {
        if (widthPx < 40 || heightPx < 40) return@withContext
        val reader = settings.reader
        suspend fun emitPage(page: ReaderPage) {
            withContext(Dispatchers.Main.immediate) { onPage(page) }
        }
        for (chapter in chapters) {
            val blocks = ReaderBlockCache.blocks(chapter)
            val chapterTitle = readerChapterDisplayTitle(chapter)
            var chapterPageCount = 0
            var current = mutableListOf<PageItem>()
            var remaining = heightPx.toFloat()

            suspend fun flush(force: Boolean = false) {
                if (current.isNotEmpty() || force) {
                    emitPage(ReaderPage(chapter.chapterIndex, chapterTitle, current.toList()))
                    chapterPageCount++
                    current = mutableListOf()
                    remaining = heightPx.toFloat()
                }
            }

            if (blocks.isEmpty()) {
                emitPage(ReaderPage(chapter.chapterIndex, chapterTitle, emptyList()))
                continue
            }

            fun style(type: BlockType, first: Boolean) = ReaderTextStyles.styleFor(type, settings, family, textColor, first, hyphenationLocale)

            blocks.forEachIndexed { blockIndex, block ->
                when (block.type) {
                    BlockType.IMAGE -> {
                        val key = block.mediaKey ?: return@forEachIndexed
                        val dims = images[key] ?: return@forEachIndexed
                        if (dims.width <= 0 || dims.height <= 0) return@forEachIndexed
                        var w = widthPx.toFloat()
                        var h = w * dims.height / dims.width.toFloat()
                        val maxImageHeight = heightPx * 0.94f
                        if (h > maxImageHeight) {
                            h = maxImageHeight
                            w = h * dims.width / dims.height.toFloat()
                        }
                        val gap = with(density) { ReaderTextStyles.gapAfter(block.type, settings).toPx() }
                        if (remaining < h + 2f && current.isNotEmpty()) flush()
                        if (current.isEmpty() && h > remaining) {
                            val scale = remaining / h
                            h *= scale
                            w *= scale
                        }
                        if (h < 24f) return@forEachIndexed
                        current += PageItem.ImageItem(blockIndex, key, w.toInt(), h.toInt(), with(density) { gap.toDp() })
                        remaining -= h + gap
                    }
                    BlockType.SEPARATOR -> {
                        val gap = with(density) { ReaderTextStyles.gapAfter(block.type, settings).toPx() }
                        // Must match ReaderPageContent: 1.dp line + 12.dp top/bottom padding,
                        // plus the bottom paragraph gap. The old hard-coded 32 *pixels*
                        // underestimated a 25.dp separator by ~37 px at density 2.75; one or
                        // two separators on a page then forced the last lines to be clipped.
                        val separatorHeightPx = with(density) { 25.dp.toPx() }
                        if (remaining < separatorHeightPx + gap && current.isNotEmpty()) flush()
                        current += PageItem.SeparatorItem(blockIndex, with(density) { gap.toDp() })
                        remaining -= separatorHeightPx + gap
                        if (remaining < 0f && current.isNotEmpty()) flush()
                    }
                    else -> {
                        val text = block.text.trim()
                        if (text.isEmpty()) return@forEachIndexed
                        val gapPx = with(density) { ReaderTextStyles.gapAfter(block.type, settings).toPx() }
                        val minLinePx = with(density) { (reader.fontSize * reader.lineHeight).sp.toPx() }.coerceAtLeast(12f)
                        val lineHeightPx = with(density) { (reader.fontSize * reader.lineHeight).sp.toPx() }
                        val isHeading = block.type.name.startsWith("HEADING")
                        if (isHeading && current.isNotEmpty() && remaining < lineHeightPx * 2.5f + gapPx) flush()
                        // Lay the whole block out ONCE. The previous implementation did a
                        // binary search over substrings for every page chunk, causing dozens
                        // of text measurements per chunk. On a large book that kept the main
                        // thread busy for many seconds and triggered an ANR. Here we split at
                        // the line boundaries already present in a single TextLayoutResult.
                        val fullLayout = measurer.measure(
                            text = AnnotatedString(text), style = style(block.type, true),
                            softWrap = true, maxLines = Int.MAX_VALUE,
                            constraints = Constraints(maxWidth = widthPx)
                        )
                        val lineCount = fullLayout.lineCount
                        var line = 0
                        while (line < lineCount) {
                            if (current.isNotEmpty() && remaining < minLinePx) flush()
                            val startLine = line
                            var endLine = startLine
                            while (endLine < lineCount) {
                                val candidateHeight = fullLayout.getLineBottom(endLine) - fullLayout.getLineTop(startLine)
                                val doesNotFit = candidateHeight > remaining + 0.5f
                                // Always keep at least one line on an empty page. Otherwise a
                                // single very tall line (or a tiny remaining area) would loop
                                // forever without advancing.
                                if (doesNotFit && (endLine > startLine || current.isNotEmpty())) break
                                endLine++
                            }
                            if (endLine == startLine) {
                                // The current page is not empty; start a fresh page and retry
                                // the same line.
                                flush()
                                continue
                            }
                            val rawStart = fullLayout.getLineStart(startLine)
                            val rawEnd = fullLayout.getLineEnd(endLine - 1)
                            val chunk = text.substring(rawStart, rawEnd).trimEnd()
                            if (chunk.isNotEmpty()) {
                                val first = rawStart == 0
                                // The chunk is already present in fullLayout at these line
                                // boundaries. Re-measuring every chunk doubled the text
                                // measurement work for large chapters; derive the exact
                                // occupied height from the lines instead.
                                val chunkHeight = (fullLayout.getLineBottom(endLine - 1) - fullLayout.getLineTop(startLine))
                                    .toFloat().coerceAtLeast(0f)
                                val blockEnded = endLine >= lineCount
                                val gap = if (blockEnded) gapPx else 0f
                                if (current.isNotEmpty() && chunkHeight + gap > remaining + 1.5f) {
                                    flush()
                                }
                                current += PageItem.TextItem(
                                    blockIndex = blockIndex, start = rawStart, end = rawStart + chunk.length,
                                    text = chunk, type = block.type, firstInBlock = first,
                                    gapAfter = with(density) { gap.toDp() }, blockEnded = blockEnded
                                )
                                remaining -= chunkHeight + gap
                                if (remaining < 0f) flush()
                            }
                            line = endLine
                        }
                    }
                }
                if (remaining < 0f && current.isNotEmpty()) flush()
                // Share the main dispatcher between blocks; pages are already emitted by
                // flush(), so the first page can appear while the rest is still being built.
                if ((blockIndex and 3) == 3) yield()
            }
            // Never append an extra blank page when the last block already filled/flushed
            // the final page. A chapter gets at least one page only when it produced none.
            if (current.isNotEmpty()) flush()
            else if (chapterPageCount == 0) {
                emitPage(ReaderPage(chapter.chapterIndex, chapterTitle, emptyList()))
            }
        }
        if (chapters.isEmpty()) {
            emitPage(ReaderPage(0, "", emptyList()))
        }
    }
}

fun anchorForPage(page: ReaderPage): ReaderAnchor {
    val first = page.items.firstOrNull() ?: return ReaderAnchor(page.chapterIndex, 0, 0)
    return when (first) {
        is PageItem.TextItem -> ReaderAnchor(page.chapterIndex, first.blockIndex, first.start)
        is PageItem.ImageItem -> ReaderAnchor(page.chapterIndex, first.blockIndex, 0)
        is PageItem.SeparatorItem -> ReaderAnchor(page.chapterIndex, first.blockIndex, 0)
    }
}

fun findExactPageForAnchor(pages: List<ReaderPage>, anchor: ReaderAnchor): Int? {
    val index = pages.indexOfFirst { page ->
        page.chapterIndex == anchor.chapterIndex && page.items.any { item ->
            item.blockIndex == anchor.blockIndex && when (item) {
                // A chunk owns the half-open interval [start, end). Using an inclusive end
                // would resolve an anchor at a page boundary to the previous page.
                is PageItem.TextItem -> anchor.charOffset in item.start until item.end
                else -> true
            }
        }
    }
    return if (index >= 0) index else null
}

fun findPageForAnchor(pages: List<ReaderPage>, anchor: ReaderAnchor): Int {
    if (pages.isEmpty()) return 0
    val exact = findExactPageForAnchor(pages, anchor)
    if (exact != null) return exact
    val atOrAfter = pages.indexOfFirst { page ->
        page.chapterIndex > anchor.chapterIndex ||
            (page.chapterIndex == anchor.chapterIndex && page.items.any { it.blockIndex >= anchor.blockIndex })
    }
    return if (atOrAfter >= 0) atOrAfter else pages.lastIndex
}

data class ReaderLocation(
    val pageIndex: Int = 0,
    val totalPages: Int = 0,
    val anchor: ReaderAnchor = ReaderAnchor(),
    val progress: Float = 0f,
    val chapterTitle: String = "",
    val excerpt: String = ""
)

data class ReaderSeek(val page: Int? = null, val anchor: ReaderAnchor? = null)

fun locationForPage(pages: List<ReaderPage>, index: Int): ReaderLocation {
    val safe = index.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
    val page = pages.getOrNull(safe)
    if (page == null) return ReaderLocation(pageIndex = 0, totalPages = 0)
    val progress = if (pages.size <= 1) 1f else safe.toFloat() / (pages.size - 1)
    val excerpt = page.items.filterIsInstance<PageItem.TextItem>().joinToString(" ") { it.text }.take(180)
    return ReaderLocation(safe, pages.size, anchorForPage(page), progress, page.chapterTitle, excerpt)
}

/**
 * Location for a pager that can hold pages of several consecutive chapters (for seamless
 * chapter transitions). Page number/count are local to the chapter while progress is still
 * calculated by the reader for the whole book.
 */
fun locationForPagerPage(pages: List<ReaderPage>, index: Int): ReaderLocation {
    if (pages.isEmpty()) return ReaderLocation()
    val safe = index.coerceIn(0, pages.lastIndex)
    val raw = locationForPage(pages, safe)
    val chapter = pages[safe].chapterIndex
    var first = safe
    while (first > 0 && pages[first - 1].chapterIndex == chapter) first--
    var last = safe
    while (last < pages.lastIndex && pages[last + 1].chapterIndex == chapter) last++
    return raw.copy(pageIndex = safe - first, totalPages = last - first + 1)
}

fun chapterStartPages(pages: List<ReaderPage>): Map<Int, Int> {
    val result = linkedMapOf<Int, Int>()
    pages.forEachIndexed { index, page -> if (page.chapterIndex !in result) result[page.chapterIndex] = index }
    return result
}
