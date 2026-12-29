package com.booknest.app.ui.reader

import androidx.compose.ui.unit.dp
import com.booknest.app.data.JsonCodec
import com.booknest.app.data.local.ChapterEntity
import com.booknest.formats.BlockType
import com.booknest.formats.ContentBlock
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files

class ReaderPageCacheTest {
    @Before
    fun setUp() = ReaderPageCache.clear()

    @After
    fun tearDown() = ReaderPageCache.clear()

    private fun chapter(blocks: List<ContentBlock>) = ChapterEntity(
        "cache-book", 0, "Глава 1", JsonCodec.encodeBlocks(blocks)
    )

    private fun pages() = listOf(ReaderPage(0, "Глава 1", emptyList()))

    @Test
    fun `cache keeps recently used chapters and evicts the least recently used`() {
        val keys = (0 until ReaderPageCache.MAX_ENTRIES).map { "book|chapter$it" }
        keys.forEach { ReaderPageCache.put(it, pages()) }

        // Touch the oldest entry; the second one becomes the eviction candidate instead.
        assertNotNull(ReaderPageCache.get(keys.first()))
        ReaderPageCache.put("book|new", pages())

        assertNotNull(ReaderPageCache.get(keys.first()))
        assertNull(ReaderPageCache.get(keys[1]))
        assertNotNull(ReaderPageCache.get("book|new"))
    }

    @Test
    fun `cache does not store a chapter larger than its total page budget`() {
        val tooLarge = List(ReaderPageCache.MAX_TOTAL_PAGES + 1) { ReaderPage(0, "", emptyList()) }
        ReaderPageCache.put("huge", tooLarge)
        assertNull(ReaderPageCache.get("huge"))
    }

    @Test
    fun `cache key changes with layout, chapter content and images`() {
        val first = chapter(listOf(ContentBlock(BlockType.PARAGRAPH, "Первый текст.")))
        val second = chapter(listOf(ContentBlock(BlockType.PARAGRAPH, "Другой текст.")))
        val base = readerPageCacheKey("layout-a", first, emptyMap(), null)

        assertNotEquals(base, readerPageCacheKey("layout-b", first, emptyMap(), null))
        assertNotEquals(base, readerPageCacheKey("layout-a", second, emptyMap(), null))
        assertNotEquals(
            base,
            readerPageCacheKey("layout-a", first, mapOf("img" to ImageDimensions(10, 20)), null)
        )
        assertEquals(base, readerPageCacheKey("layout-a", first, emptyMap(), null))
    }

    @Test
    fun `pages survive memory clear and are restored from disk`() = runTest {
        val directory = Files.createTempDirectory("booknest-page-cache").toFile()
        try {
            ReaderPageCache.initDirectory(directory)
            val pages = listOf(
                ReaderPage(
                    chapterIndex = 7,
                    chapterTitle = "Глава 7",
                    items = listOf(
                        PageItem.TextItem(0, 0, 5, "Текст", BlockType.PARAGRAPH, true, 2.dp, true),
                        PageItem.ImageItem(3, "img-1", 640, 480, 4.dp),
                        PageItem.SeparatorItem(4, 1.dp)
                    )
                )
            )
            ReaderPageCache.put("book|7|layout", pages)
            ReaderPageCache.clearMemory()
            assertNull(ReaderPageCache.get("book|7|layout"))

            assertEquals(pages, ReaderPageCache.load("book|7|layout"))
            assertNotNull(ReaderPageCache.get("book|7|layout"))
        } finally {
            ReaderPageCache.clear()
            ReaderPageCache.initDirectory(null)
            directory.deleteRecursively()
        }
    }

    @Test
    fun `page cache codec rejects truncated data`() {
        val pages = listOf(
            ReaderPage(0, "Глава", listOf(
                PageItem.TextItem(0, 0, 3, "Да.", BlockType.PARAGRAPH, true, 0.dp, true)
            ))
        )
        val full = ByteArrayOutputStream().also { ReaderPageCacheCodec.write(it, pages) }.toByteArray()
        assertEquals(pages, ReaderPageCacheCodec.read(ByteArrayInputStream(full)))
        assertNull(ReaderPageCacheCodec.read(ByteArrayInputStream(full.copyOf(full.size / 2))))
        assertNull(ReaderPageCacheCodec.read(ByteArrayInputStream(byteArrayOf(1, 2, 3))))
    }
}
