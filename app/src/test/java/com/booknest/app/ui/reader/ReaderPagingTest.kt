package com.booknest.app.ui.reader

import androidx.compose.ui.unit.dp
import com.booknest.app.data.JsonCodec
import com.booknest.app.data.local.ChapterEntity
import com.booknest.app.domain.model.ReaderAnchor
import com.booknest.formats.BlockType
import com.booknest.formats.ContentBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
