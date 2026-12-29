package com.booknest.app.ui.reader

import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontFamily
import com.booknest.app.data.JsonCodec
import com.booknest.app.data.local.ChapterEntity
import com.booknest.app.domain.model.AppSettings
import com.booknest.app.domain.model.ReaderAnchor
import com.booknest.formats.BlockType
import com.booknest.formats.ContentBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderPagingTest {
    private fun textPage(chapter: Int, title: String, block: Int, start: Int, body: String) = ReaderPage(
        chapter, title,
        listOf(PageItem.TextItem(block, start, start + body.length, body, BlockType.PARAGRAPH, start == 0, 0.dp))
    )

    private val pages = listOf(
        textPage(0, "Глава 1", 0, 0, "Первая страница"),
        textPage(0, "Глава 1", 2, 20, "Продолжение главы"),
        textPage(1, "Глава 2", 0, 0, "Вторая глава"),
        textPage(1, "Глава 2", 1, 0, "Финал")
    )

    @Test fun `page start anchor uses first text item offset`() {
        val anchor = anchorForPage(pages[1])
        assertEquals(ReaderAnchor(0, 2, 20), anchor)
    }

    @Test fun `finds page containing the stored anchor`() {
        assertEquals(1, findPageForAnchor(pages, ReaderAnchor(0, 2, 28)))
        assertEquals(2, findPageForAnchor(pages, ReaderAnchor(1, 0, 0)))
        assertEquals(3, findPageForAnchor(pages, ReaderAnchor(1, 1, 0)))
    }

    @Test fun `falls forward when exact anchor no longer exists after reflow`() {
        assertEquals(1, findPageForAnchor(pages, ReaderAnchor(0, 1, 99)))
        assertEquals(2, findPageForAnchor(pages, ReaderAnchor(0, 9, 0)))
        assertEquals(3, findPageForAnchor(pages, ReaderAnchor(5, 0, 0)))
    }

    @Test fun `progress spans the whole book and reaching the last page equals one`() {
        assertEquals(0f, locationForPage(pages, 0).progress)
        assertEquals(1f / 3f, locationForPage(pages, 1).progress, 0.0001f)
        assertEquals(1f, locationForPage(pages, 3).progress)
        assertEquals(4, locationForPage(pages, 3).totalPages)
    }

    @Test fun `chapter start map only keeps the first page of each chapter`() {
        assertEquals(mapOf(0 to 0, 1 to 2), chapterStartPages(pages))
    }

    @Test fun `out of range page is clamped safely`() {
        assertEquals(3, locationForPage(pages, 99).pageIndex)
        assertEquals(0, locationForPage(pages, -5).pageIndex)
    }

    @Test fun `single page book reports completed progress`() {
        val single = listOf(textPage(0, "Единственная", 0, 0, "Короткий текст"))
        assertEquals(1f, locationForPage(single, 0).progress)
    }

    @Test fun `anchor at a page boundary belongs to the following page`() {
        val split = listOf(
            textPage(0, "Глава", 3, 20, "первая часть"),
            textPage(0, "Глава", 3, 20 + "первая часть".length, "вторая часть")
        )
        val boundary = anchorForPage(split[1])
        assertEquals(1, findPageForAnchor(split, boundary))
        assertEquals(1, findPageForAnchor(split, ReaderAnchor(0, 3, boundary.charOffset)))
        assertEquals(0, findPageForAnchor(split, ReaderAnchor(0, 3, 21)))
    }

    @Test fun `exact page lookup reports absence while a chapter is still streaming`() {
        assertEquals(1, findExactPageForAnchor(pages, ReaderAnchor(0, 2, 28)))
        assertNull(findExactPageForAnchor(pages, ReaderAnchor(5, 0, 0)))
        // Only the first page has been emitted so far: a target on a later page is not
        // available yet, while the first-page anchor can already be resolved.
        val partial = pages.take(1)
        assertEquals(0, findExactPageForAnchor(partial, ReaderAnchor(0, 0, 0)))
        assertNull(findExactPageForAnchor(partial, ReaderAnchor(0, 2, 20)))
    }

    @Test fun `pager location reports page number within its chapter in a multi-chapter window`() {
        val first = locationForPagerPage(pages, 1)
        assertEquals(1, first.pageIndex)
        assertEquals(2, first.totalPages)
        assertEquals(0, first.anchor.chapterIndex)

        val last = locationForPagerPage(pages, 3)
        assertEquals(1, last.pageIndex)
        assertEquals(2, last.totalPages)
        assertEquals(1, last.anchor.chapterIndex)
        assertEquals(1, last.anchor.blockIndex)
    }

    @Test fun `table of contents skips decorative scene-break headings`() {
        val blocks = listOf(
            ContentBlock(BlockType.HEADING1, "Глава 1"),
            ContentBlock(BlockType.PARAGRAPH, "Текст первой сцены."),
            ContentBlock(BlockType.HEADING3, "* * *"),
            ContentBlock(BlockType.PARAGRAPH, "Текст второй сцены."),
            ContentBlock(BlockType.HEADING3, "***"),
            ContentBlock(BlockType.HEADING3, "—"),
            ContentBlock(BlockType.HEADING2, "Часть 2")
        )
        val chapters = listOf(
            ChapterEntity("toc-book", 0, "Глава 1", JsonCodec.encodeBlocks(blocks)),
            ChapterEntity("toc-book", 1, "***", JsonCodec.encodeBlocks(listOf(ContentBlock(BlockType.PARAGRAPH, "Финал."))))
        )
        val titles = buildTocEntries(chapters).map { it.title }
        assertEquals(listOf("Глава 1", "Часть 2"), titles)
    }

    @Test fun `table of contents hides generated chapter names without source headings`() {
        val generatedEnglish = ChapterEntity(
            "toc-generated", 2, "Chapter 3",
            JsonCodec.encodeBlocks(listOf(ContentBlock(BlockType.PARAGRAPH, "Текст без заголовка.")))
        )
        val generatedRussian = ChapterEntity(
            "toc-generated", 3, "Глава 4",
            JsonCodec.encodeBlocks(listOf(ContentBlock(BlockType.PARAGRAPH, "Текст без заголовка.")))
        )
        assertTrue(buildTocEntries(listOf(generatedEnglish)).isEmpty())
        assertTrue(buildTocEntries(listOf(generatedRussian)).isEmpty())

        val realEnglish = ChapterEntity(
            "toc-real", 2, "Chapter 3",
            JsonCodec.encodeBlocks(
                listOf(
                    ContentBlock(BlockType.HEADING1, "Chapter 3"),
                    ContentBlock(BlockType.PARAGRAPH, "Текст главы.")
                )
            )
        )
        val realRussian = ChapterEntity(
            "toc-real", 3, "Глава 4",
            JsonCodec.encodeBlocks(
                listOf(
                    ContentBlock(BlockType.HEADING1, "Глава 4"),
                    ContentBlock(BlockType.PARAGRAPH, "Текст главы.")
                )
            )
        )
        assertEquals(
            listOf("Chapter 3", "Глава 4"),
            buildTocEntries(listOf(realEnglish, realRussian)).filter { it.isChapter }.map { it.title }
        )
        assertEquals("", readerChapterDisplayTitle(generatedEnglish))
        assertEquals("", readerChapterDisplayTitle(generatedRussian))
        assertEquals("Chapter 3", readerChapterDisplayTitle(realEnglish))
        assertEquals("Глава 4", readerChapterDisplayTitle(realRussian))
    }

    private fun assertTickPositions(expected: List<Float>, ticks: List<ReaderProgressTick>) {
        assertEquals(expected.size, ticks.size)
        expected.zip(ticks).forEach { (position, tick) ->
            assertEquals(position, tick.position, 0.0001f)
        }
    }

    @Test fun `progress ticks mark chapters and subchapters`() {
        val ticks = buildReaderProgressTicks(
            chapterCount = 4,
            subchapterPositions = listOf(0.25f, 0.3125f, 0.75f, 0.95f)
        )
        assertEquals(listOf(true, false, true, true, false), ticks.map { it.major })
        assertTickPositions(listOf(0.25f, 0.3125f, 0.5f, 0.75f, 0.95f), ticks)
    }

    @Test fun `chapter mark wins when a subchapter starts on the same position`() {
        val ticks = buildReaderProgressTicks(
            chapterCount = 2,
            subchapterPositions = listOf(0.5f, 0.50001f, 0f, 1f)
        )
        assertEquals(1, ticks.size)
        assertEquals(true, ticks.single().major)
        assertEquals(0.5f, ticks.single().position, 0.0001f)
    }

    @Test fun `a single chapter can still show subchapter ticks`() {
        val ticks = buildReaderProgressTicks(
            chapterCount = 1,
            subchapterPositions = listOf(0.2f, 0.8f, 0.8f)
        )
        assertEquals(listOf(false, false), ticks.map { it.major })
        assertTickPositions(listOf(0.2f, 0.8f), ticks)
    }

    @Test fun `progress ticks omit generated chapter boundaries`() {
        val ticks = buildReaderProgressTicks(
            chapterCount = 3,
            subchapterPositions = emptyList(),
            majorChapterPositions = listOf(1)
        )
        assertEquals(listOf(true), ticks.map { it.major })
        assertTickPositions(listOf(1f / 3f), ticks)
    }

    @Test fun `progress scale gives hidden chapter no segment of its own`() {
        val first = ChapterEntity(
            "progress-book", 0, "Первая глава",
            JsonCodec.encodeBlocks(listOf(ContentBlock(BlockType.PARAGRAPH, "Первая глава.")))
        )
        val second = ChapterEntity(
            "progress-book", 1, "Вторая глава",
            JsonCodec.encodeBlocks(listOf(ContentBlock(BlockType.PARAGRAPH, "Вторая глава.")))
        )
        val hidden = ChapterEntity(
            "progress-book", 2, "Chapter 3",
            JsonCodec.encodeBlocks(listOf(ContentBlock(BlockType.PARAGRAPH, "Короткий хвост.")))
        )
        val chapters = listOf(first, second, hidden)

        assertEquals(listOf(0, 1), readerProgressChapters(chapters).map { it.chapterIndex })
        assertEquals(0f, readerProgressForPage(chapters, 0, 0, 101), 0.0001f)
        assertEquals(0.25f, readerProgressForPage(chapters, 0, 50, 101), 0.0001f)
        assertEquals(0.5f, readerProgressForPage(chapters, 0, 100, 101), 0.0001f)
        assertEquals(0.5f, readerProgressForPage(chapters, 1, 0, 101), 0.0001f)
        assertEquals(1f, readerProgressForPage(chapters, 1, 100, 101), 0.0001f)
        // While the chapter is still being paginated its full page count is unknown (0):
        // progress must stay at the start of the chapter instead of jumping to its end.
        assertEquals(0.5f, readerProgressForPage(chapters, 1, 0, 0), 0.0001f)
        assertEquals(0.5f, readerProgressForPage(chapters, 1, 40, 0), 0.0001f)
        assertEquals(1f, readerProgressForPage(chapters, 2, 0, 2), 0.0001f)
        assertEquals(1f, readerProgressForPage(chapters, 2, 1, 2), 0.0001f)
        assertEquals(0.5f, readerProgressAtChapterStart(chapters, 1), 0.0001f)
        assertEquals(1f, readerProgressAtChapterStart(chapters, 2), 0.0001f)
    }

    @Test fun `progress scale keeps a middle hidden chapter on the previous boundary`() {
        val first = ChapterEntity(
            "progress-middle", 0, "Первая глава",
            JsonCodec.encodeBlocks(listOf(ContentBlock(BlockType.PARAGRAPH, "Первая.")))
        )
        val hidden = ChapterEntity(
            "progress-middle", 1, "Глава 2",
            JsonCodec.encodeBlocks(listOf(ContentBlock(BlockType.PARAGRAPH, "Без заголовка.")))
        )
        val last = ChapterEntity(
            "progress-middle", 2, "Финал",
            JsonCodec.encodeBlocks(listOf(ContentBlock(BlockType.PARAGRAPH, "Последняя.")))
        )
        val chapters = listOf(first, hidden, last)

        assertEquals(0.5f, readerProgressForPage(chapters, 1, 0, 3), 0.0001f)
        assertEquals(0.5f, readerProgressForPage(chapters, 1, 2, 3), 0.0001f)
        assertEquals(0.5f, readerProgressForPage(chapters, 2, 0, 3), 0.0001f)
        assertEquals(1f, readerProgressForPage(chapters, 2, 2, 3), 0.0001f)
    }

    @Test fun `subchapter ticks are remapped to the visible chapter scale`() {
        val visibleFirst = ChapterEntity(
            "remap", 0, "Первая глава",
            JsonCodec.encodeBlocks(listOf(ContentBlock(BlockType.PARAGRAPH, "Текст.")))
        )
        val visibleSecond = visibleFirst.copy(chapterIndex = 1, title = "Вторая глава")
        val hidden = visibleFirst.copy(chapterIndex = 2, title = "Chapter 3")
        val stored = mapOf(
            0 to listOf(0.1f),
            1 to listOf(0.5f),
            2 to listOf(0.8f)
        )
        val mapped = remapSubchapterTicksToProgressScale(listOf(visibleFirst, visibleSecond, hidden), stored)
        assertTickPositions(listOf(0.15f, 0.75f), mapped.map { ReaderProgressTick(it, false) })
        val allVisible = remapSubchapterTicksToProgressScale(
            listOf(visibleFirst, visibleSecond, hidden.copy(title = "Финал")),
            mapOf(0 to listOf(0.1f), 1 to listOf(0.5f))
        )
        assertTickPositions(listOf(0.1f, 0.5f), allVisible.map { ReaderProgressTick(it, false) })
    }

    @Test fun `subchapter tick positions use the heading page inside its chapter`() {
        val positions = chapterSubheadingTickPositions(
            chapterPosition = 1,
            chapterCount = 4,
            chapterPageCount = 5,
            headingPageIndexes = listOf(0, 2, 4, 4)
        )
        assertTickPositions(listOf(0.25f, 0.375f, 0.5f), positions.map { ReaderProgressTick(it, false) })
        assertEquals(
            emptyList<Float>(),
            chapterSubheadingTickPositions(0, 1, 1, listOf(0))
        )
    }

    @Test fun `pdf progress ticks follow page fractions`() {
        assertEquals(emptyList<ReaderProgressTick>(), buildPdfProgressTicks(2))
        val ticks = buildPdfProgressTicks(5)
        assertEquals(listOf(true, true, true), ticks.map { it.major })
        assertTickPositions(listOf(0.25f, 0.5f, 0.75f), ticks)
    }

    @Test fun `reader layout signature uses a stable built-in font key`() {
        val settings = AppSettings()
        val first = readerLayoutSignature("signature-book", settings, FontFamily.Serif, 600, 900)
        val second = readerLayoutSignature("signature-book", settings, FontFamily.Serif, 600, 900)
        assertEquals(first, second)
        assertTrue(first.contains("builtin:${FontFamily.Serif}"))
    }
}
