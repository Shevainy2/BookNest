package com.booknest.formats

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.charset.Charset

class TextFormatsTest {
    @get:Rule
    val temp = TemporaryFolder()

    // -----------------------------------------------------------------------------------
    // TXT
    // -----------------------------------------------------------------------------------

    @Test
    fun txtWithUtf8BomSplitsParagraphsAndHeadings() {
        val content = "Глава 1\r\n\r\nПервый абзац.\r\nОн продолжается.\r\n\r\nВторой абзац.\r\n\r\n" +
            "Chapter 2\r\n\r\nТекст второй главы."
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + content.toByteArray(Charsets.UTF_8)
        val book = BookFormats.parse(TestFixtures.writeBytes(temp, "book.txt", bytes))

        assertEquals(BookFormat.TXT, book.format)
        assertEquals("book", book.metadata.title)
        assertEquals("", book.metadata.author)
        assertTrue(book.media.isEmpty())
        assertEquals(2, book.chapters.size)

        val first = book.chapters[0]
        assertEquals("Глава 1", first.title)
        assertEquals(
            listOf(
                ContentBlock(BlockType.HEADING1, "Глава 1"),
                ContentBlock(BlockType.PARAGRAPH, "Первый абзац. Он продолжается."),
                ContentBlock(BlockType.PARAGRAPH, "Второй абзац.")
            ),
            first.blocks
        )
        val second = book.chapters[1]
        assertEquals("Chapter 2", second.title)
        assertEquals(
            listOf(
                ContentBlock(BlockType.HEADING1, "Chapter 2"),
                ContentBlock(BlockType.PARAGRAPH, "Текст второй главы.")
            ),
            second.blocks
        )
    }

    @Test
    fun txtAllCapsAndKeywordHeadingsBecomeChapterBoundaries() {
        val content = "ПРОЛОГ\n\nВступительный текст.\n\nChapter 1\n\nОсновной текст.\n\nЭПИЛОГ\n\nКонец."
        val book = BookFormats.parse(TestFixtures.writeText(temp, "roman.txt", content))
        assertEquals(listOf("ПРОЛОГ", "Chapter 1", "ЭПИЛОГ"), book.chapters.map { it.title })
        assertEquals("Вступительный текст.", book.chapters[0].blocks.last().text)
        assertEquals("Основной текст.", book.chapters[1].blocks.last().text)
        assertEquals("Конец.", book.chapters[2].blocks.last().text)
    }

    @Test
    fun txtWithoutHeadingsIsOneChapterWithParagraphBlocks() {
        val book = BookFormats.parse(
            TestFixtures.writeText(temp, "notes.txt", "Первый абзац.\n\nВторой абзац.\nЕщё строка.")
        )
        assertEquals("notes", book.metadata.title)
        assertEquals(1, book.chapters.size)
        assertEquals("notes", book.chapters.single().title)
        assertEquals(
            listOf("Первый абзац.", "Второй абзац. Ещё строка."),
            book.chapters.single().blocks.map { it.text }
        )
        assertTrue(book.chapters.single().blocks.all { it.type == BlockType.PARAGRAPH })
    }

    private val legacyText = "Глава 1\n\n" +
        "Это первый абзац на русском языке. Он содержит достаточно слов, чтобы определить кодировку текста.\n\n" +
        "Второй абзац с длинным русским текстом для проверки частотного анализа букв и общих слов. " +
        "Человек читал книгу и думал о том, что произошло дальше. Время шло, а история становилась всё интереснее."

    @Test
    fun txtFallsBackToWindows1251ForLegacyRussianText() {
        val file = TestFixtures.writeBytes(
            temp, "legacy-cp1251.txt", legacyText.toByteArray(Charset.forName("windows-1251"))
        )
        val book = BookFormats.parse(file)
        assertEquals("Глава 1", book.chapters.single().title)
        assertEquals("legacy-cp1251", book.metadata.title)
        val paragraphs = book.chapters.single().blocks.filter { it.type == BlockType.PARAGRAPH }
        assertEquals(2, paragraphs.size)
        assertTrue(paragraphs[0].text.startsWith("Это первый абзац на русском языке."))
        assertTrue(paragraphs[1].text.startsWith("Второй абзац с длинным русским текстом"))
        assertTrue(book.warnings.any { it.contains("windows-1251") })
    }

    @Test
    fun txtFallsBackToKoi8rForLegacyRussianText() {
        val file = TestFixtures.writeBytes(
            temp, "legacy-koi8r.txt", legacyText.toByteArray(Charset.forName("KOI8-R"))
        )
        val book = BookFormats.parse(file)
        assertEquals("Глава 1", book.chapters.single().title)
        val paragraphs = book.chapters.single().blocks.filter { it.type == BlockType.PARAGRAPH }
        assertTrue(paragraphs[0].text.startsWith("Это первый абзац на русском языке."))
        assertTrue(paragraphs[1].text.contains("Человек читал книгу"))
        assertTrue(book.warnings.any { it.contains("KOI8-R") })
    }

    @Test
    fun txtShortLegacySentencesStillChooseTheCorrectCyrillicEncoding() {
        val sentence = "Привет, мир! Как дела? Это короткий текст."
        for ((charset, label) in listOf(
            Charset.forName("windows-1251") to "windows-1251",
            Charset.forName("KOI8-R") to "KOI8-R"
        )) {
            val file = TestFixtures.writeBytes(
                temp, "short-${charset.name()}.txt", sentence.toByteArray(charset)
            )
            val book = BookFormats.parse(file)
            assertEquals(
                "Heuristic should choose $label for '${charset.name()}'",
                ContentBlock(BlockType.PARAGRAPH, sentence),
                book.chapters.single().blocks.single()
            )
            assertTrue(book.warnings.any { it.contains(label) })
        }
    }

    @Test
    fun txtWithUtf16BomIsDecoded() {
        val bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) +
            "Глава 1\r\n\r\nТекст в UTF-16.".toByteArray(Charsets.UTF_16LE)
        val book = BookFormats.parse(TestFixtures.writeBytes(temp, "utf16.txt", bytes))
        assertEquals("Глава 1", book.chapters.single().title)
        assertTrue(book.chapters.single().blocks.any { it.text == "Текст в UTF-16." })
    }

    @Test
    fun txtWithUtf8BomButInvalidBytesIsRejected() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte(), 0xD0.toByte(), 0x20)
        val error = assertThrows(BookFormatException::class.java) {
            BookFormats.parse(TestFixtures.writeBytes(temp, "bad-utf8.txt", bytes))
        }
        assertTrue(error.message.orEmpty().contains("Invalid", ignoreCase = true))
        assertTrue(error.message.orEmpty().contains("UTF-8", ignoreCase = true))
    }

    @Test
    fun binaryAndEmptyTxtFilesThrowBookFormatException() {
        val binary = TestFixtures.writeBytes(temp, "binary.txt", ByteArray(256) { it.toByte() })
        assertThrows(BookFormatException::class.java) { BookFormats.parse(binary) }
        val empty = TestFixtures.writeBytes(temp, "empty.txt", ByteArray(0))
        assertThrows(BookFormatException::class.java) { BookFormats.parse(empty) }
        val whitespace = TestFixtures.writeText(temp, "blank.txt", " \n\t\r\n ")
        assertThrows(BookFormatException::class.java) { BookFormats.parse(whitespace) }
    }

    // -----------------------------------------------------------------------------------
    // HTML
    // -----------------------------------------------------------------------------------

    @Test
    fun htmlParsesBlocksAndOnlyReadsLocalImagesInsideParentDirectory() {
        val site = File(temp.root, "site").apply { mkdirs() }
        val image = File(site, "book/images/pic.png")
        image.parentFile.mkdirs()
        image.writeBytes(TestFixtures.PNG)
        File(site, "secret.png").writeBytes(byteArrayOf(7, 7, 7, 7))
        val htmlFile = File(site, "book/chapter.html")
        htmlFile.writeText(
            """
            <!DOCTYPE html>
            <html>
              <head><meta charset="utf-8"><title>HTML книга</title></head>
              <body>
                <h1>Заголовок</h1>
                <p>Первый <b>абзац</b>.</p>
                <blockquote><p>Цитата.</p></blockquote>
                <ol><li>Один</li><li>Два</li></ol>
                <hr>
                <p><img src="images/pic.png" alt="Локальная"></p>
                <p><img src="https://example.invalid/remote.png" alt="Remote"></p>
                <p><img src="../secret.png" alt="Секрет"></p>
                <p><img src="images/missing.png" alt="Нет"></p>
                <div>Текст без тега.</div>
              </body>
            </html>
            """.trimIndent(),
            Charsets.UTF_8
        )

        val book = BookFormats.parse(htmlFile)
        assertEquals(BookFormat.HTML, book.format)
        assertEquals("HTML книга", book.metadata.title)
        assertEquals(1, book.chapters.size)
        assertEquals("HTML книга", book.chapters.single().title)
        assertEquals(setOf("html_0_0"), book.media.keys)
        assertArrayEquals(TestFixtures.PNG, book.media["html_0_0"])
        assertFalse(book.media.values.any { it.contentEquals(byteArrayOf(7, 7, 7, 7)) })

        val blocks = book.chapters.single().blocks
        assertTrue(blocks.any { it.type == BlockType.HEADING1 && it.text == "Заголовок" })
        assertTrue(blocks.any { it.type == BlockType.PARAGRAPH && it.text == "Первый абзац." })
        assertEquals("Цитата.", blocks.first { it.type == BlockType.QUOTE }.text)
        assertEquals(listOf("Один", "Два"), blocks.filter { it.type == BlockType.LIST_ITEM }.map { it.text })
        assertTrue(blocks.any { it.type == BlockType.SEPARATOR })
        assertTrue(blocks.any { it.type == BlockType.PARAGRAPH && it.text == "Текст без тега." })
        val imageBlock = blocks.single { it.type == BlockType.IMAGE }
        assertEquals("html_0_0", imageBlock.mediaKey)
        assertEquals("Локальная", imageBlock.text)
        assertTrue(book.warnings.any { it.contains("remote.png") })
        assertTrue(book.warnings.any { it.contains("secret.png") })
        assertTrue(book.warnings.any { it.contains("missing.png") })
    }

    @Test
    fun htmlTitleFallsBackToFileNameWhenThereIsNoTitleOrHeading() {
        val file = TestFixtures.writeText(
            temp, "Моя страница.html",
            "<html><body><p>Просто текст.</p></body></html>"
        )
        val book = BookFormats.parse(file)
        assertEquals("Моя страница", book.metadata.title)
        assertEquals("Моя страница", book.chapters.single().title)
        assertTrue(book.chapters.single().blocks.any { it.type == BlockType.PARAGRAPH && it.text == "Просто текст." })
        assertTrue(book.warnings.any { it.contains("title", ignoreCase = true) })
    }

    @Test
    fun htmlWithoutTitleUsesFileNameForMetadataAndChapterLabel() {
        val file = TestFixtures.writeText(
            temp, "Без заголовка.html",
            "<html><body><h1>Видимый заголовок</h1><p>Текст.</p></body></html>"
        )
        val book = BookFormats.parse(file)
        assertEquals("Без заголовка", book.metadata.title)
        assertEquals("Без заголовка", book.chapters.single().title)
        assertTrue(book.chapters.single().blocks.any { it.type == BlockType.HEADING1 && it.text == "Видимый заголовок" })
        assertTrue(book.warnings.any { it.contains("title", ignoreCase = true) })
    }

    @Test
    fun htmlHonoursWindows1251MetaCharset() {
        val html = """
            <html><head><meta charset="windows-1251"><title>Кодировка HTML</title></head>
            <body><h1>Заголовок</h1><p>Текст в windows-1251.</p></body></html>
        """.trimIndent()
        val file = TestFixtures.writeBytes(
            temp, "legacy.html", html.toByteArray(Charset.forName("windows-1251"))
        )
        val book = BookFormats.parse(file)
        assertEquals("Кодировка HTML", book.metadata.title)
        assertTrue(book.chapters.single().blocks.any { it.text == "Текст в windows-1251." })
    }

    // -----------------------------------------------------------------------------------
    // DOCX
    // -----------------------------------------------------------------------------------

    private val docxDocument = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
          <w:body>
            <w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>Глава 1</w:t></w:r></w:p>
            <w:p><w:r><w:t xml:space="preserve">Первый </w:t></w:r><w:r><w:t>абзац.</w:t></w:r></w:p>
            <w:p><w:pPr><w:pStyle w:val="Heading2"/></w:pPr><w:r><w:t>Раздел</w:t></w:r></w:p>
            <w:p><w:r><w:t>Текст с </w:t></w:r><w:r><w:rPr><w:i/></w:rPr><w:t>курсивом</w:t></w:r><w:r><w:tab/><w:t>и табом</w:t></w:r></w:p>
            <w:p><w:pPr><w:pStyle w:val="Заголовок3"/></w:pPr><w:r><w:t>Подраздел</w:t></w:r></w:p>
            <w:tbl>
              <w:tr>
                <w:tc><w:p><w:r><w:t>Ячейка 1</w:t></w:r></w:p></w:tc>
                <w:tc><w:p><w:r><w:t>Ячейка 2</w:t></w:r></w:p></w:tc>
              </w:tr>
            </w:tbl>
            <w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>Глава 2</w:t></w:r></w:p>
            <w:p><w:r><w:t>Второй текст.</w:t></w:r></w:p>
          </w:body>
        </w:document>
    """.trimIndent()

    private val docxCore = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <cp:coreProperties
            xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties"
            xmlns:dc="http://purl.org/dc/elements/1.1/"
            xmlns:dcterms="http://purl.org/dc/terms/">
          <dc:title>Книга DOCX</dc:title>
          <dc:creator>Автор Документа</dc:creator>
          <dc:description>Описание DOCX</dc:description>
          <dc:language>ru</dc:language>
          <dcterms:created>2018-01-01T00:00:00Z</dcterms:created>
        </cp:coreProperties>
    """.trimIndent()

    @Test
    fun docxParsesHeadingStylesRunsTabsTablesAndCoreProperties() {
        val file = TestFixtures.zipBytes(
            temp, "document.docx",
            listOf(
                "[Content_Types].xml" to TestFixtures.text("<Types/>"),
                "word/document.xml" to TestFixtures.text(docxDocument),
                "docProps/core.xml" to TestFixtures.text(docxCore),
                "word/ignored-part.xml" to TestFixtures.text("<ignored><w:t>НЕ ДОЛЖНО ПОПАСТЬ</w:t></ignored>")
            )
        )
        val book = BookFormats.parse(file)
        assertEquals(BookFormat.DOCX, book.format)
        assertEquals("Книга DOCX", book.metadata.title)
        assertEquals("Автор Документа", book.metadata.author)
        assertEquals("Описание DOCX", book.metadata.description)
        assertEquals("ru", book.metadata.language)
        assertEquals(2018, book.metadata.year)
        assertTrue(book.media.isEmpty())
        assertTrue(book.cover == null)

        assertEquals(2, book.chapters.size)
        val first = book.chapters[0]
        assertEquals("Глава 1", first.title)
        assertEquals(
            listOf(
                BlockType.HEADING1, BlockType.PARAGRAPH, BlockType.HEADING2, BlockType.PARAGRAPH,
                BlockType.HEADING3, BlockType.PARAGRAPH, BlockType.PARAGRAPH
            ),
            first.blocks.map { it.type }
        )
        assertEquals(
            listOf(
                "Глава 1", "Первый абзац.", "Раздел", "Текст с курсивом и табом",
                "Подраздел", "Ячейка 1", "Ячейка 2"
            ),
            first.blocks.map { it.text }
        )
        assertFalse(first.blocks.any { it.text.contains("НЕ ДОЛЖНО") || it.text.contains("ignored") })
        val second = book.chapters[1]
        assertEquals("Глава 2", second.title)
        assertEquals(listOf(BlockType.HEADING1, BlockType.PARAGRAPH), second.blocks.map { it.type })
        assertEquals(listOf("Глава 2", "Второй текст."), second.blocks.map { it.text })
    }

    @Test
    fun docxWithoutHeadingsOrCorePropertiesUsesOneFallbackChapter() {
        val document = """
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:body><w:p><w:r><w:t>Просто текст.</w:t></w:r></w:p></w:body>
            </w:document>
        """.trimIndent()
        val file = TestFixtures.zipBytes(
            temp, "Простой документ.docx",
            listOf("word/document.xml" to TestFixtures.text(document))
        )
        val book = BookFormats.parse(file)
        assertEquals("Простой документ", book.metadata.title)
        assertEquals(1, book.chapters.size)
        assertEquals("Простой документ", book.chapters.single().title)
        assertEquals(
            listOf(ContentBlock(BlockType.PARAGRAPH, "Просто текст.")),
            book.chapters.single().blocks
        )
        assertTrue(book.warnings.any { it.contains("title", ignoreCase = true) })
    }
}
