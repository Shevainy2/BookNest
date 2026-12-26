package com.booknest.formats

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.charset.Charset
import java.util.Base64

class Fb2ParserTest {
    @get:Rule
    val temp = TemporaryFolder()

    private fun b64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    private fun fullFb2(
        includeLargeBinary: Boolean = false,
        coverId: String = "cover.jpg",
        imageHref: String = "#pic.png"
    ): String {
        val extraBinary = if (includeLargeBinary) {
            "<binary id=\"huge.png\" content-type=\"image/png\">${b64(ByteArray(8 * 1024 * 1024 + 1))}</binary>"
        } else {
            ""
        }
        return """
            <?xml version="1.0" encoding="UTF-8"?>
            <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0" xmlns:l="http://www.w3.org/1999/xlink">
              <description>
                <title-info>
                  <genre>sf</genre>
                  <genre>adventure</genre>
                  <author>
                    <first-name>Иван</first-name>
                    <middle-name>Петрович</middle-name>
                    <last-name>Иванов</last-name>
                  </author>
                  <author><nickname>Соавтор</nickname></author>
                  <book-title>Тестовая книга</book-title>
                  <annotation><p>Аннотация первая.</p><p>Аннотация вторая.</p></annotation>
                  <coverpage><image l:href="#$coverId"/></coverpage>
                  <lang>ru</lang>
                  <sequence name="Тестовая серия" number="2,5"/>
                </title-info>
                <publish-info>
                  <publisher>Издательство</publisher>
                  <year>2020</year>
                  <isbn>978-5-00000-000-0</isbn>
                </publish-info>
              </description>
              <body>
                <title><p>Тестовая книга</p></title>
                <epigraph><p>Эпиграф книги.</p><text-author>Автор</text-author></epigraph>
                <section id="s1">
                  <title><p>Глава 1</p><p>Начало</p></title>
                  <epigraph><p>Эпиграф главы.</p></epigraph>
                  <p id="p1">Первый абзац с <emphasis>курсивом</emphasis> и <a l:href="#n1" type="note">сноской</a>.<image l:href="$imageHref"/></p>
                  <p>Второй абзац.</p>
                  <empty-line/>
                  <subtitle>Подзаголовок</subtitle>
                  <cite><p>Цитата первая.</p><p>Цитата вторая.</p><text-author>Цитируемый</text-author></cite>
                  <poem>
                    <title><p>Стихотворение</p></title>
                    <epigraph><p>Эпиграф стиха.</p></epigraph>
                    <stanza>
                      <v>Строка первая</v>
                      <v>Строка вторая</v>
                      <text-author>Поэт</text-author>
                    </stanza>
                  </poem>
                  <list>
                    <list-item><p>Пункт один</p></list-item>
                    <list-item><p>Пункт два</p><list><list-item><p>Вложенный</p></list-item></list></list-item>
                  </list>
                  <section id="s1_1">
                    <title><p>Подраздел</p></title>
                    <p>Текст подраздела.</p>
                  </section>
                </section>
                <section id="s2">
                  <title><p>Глава 2</p></title>
                  <p>Текст второй главы.</p>
                  <image l:href="#pic.png" alt="Иллюстрация"/>
                </section>
              </body>
              <body name="notes">
                <title><p>Примечания</p></title>
                <section id="n1"><title><p>1</p></title><p>Текст примечания.</p></section>
              </body>
              <binary id="cover.jpg" content-type="image/jpeg">${b64(TestFixtures.COVER_JPEG)}</binary>
              <binary id="pic.png" content-type="image/png">${b64(TestFixtures.PNG)}</binary>
              $extraBinary
            </FictionBook>
        """.trimIndent()
    }

    @Test
    fun parsesMetadataCoverImagesAndStructuredBlocks() {
        val file = TestFixtures.writeText(temp, "book.fb2", fullFb2())
        val book = BookFormats.parse(file)

        assertEquals(BookFormat.FB2, book.format)
        with(book.metadata) {
            assertEquals("Тестовая книга", title)
            assertEquals("Иван Петрович Иванов, Соавтор", author)
            assertEquals("Аннотация первая.\n\nАннотация вторая.", description)
            assertEquals(listOf("sf", "adventure"), genres)
            assertEquals("Тестовая серия", series)
            assertEquals(2.5f, seriesIndex)
            assertEquals("ru", language)
            assertEquals("Издательство", publisher)
            assertEquals(2020, year)
            assertEquals("978-5-00000-000-0", isbn)
        }

        assertArrayEquals(TestFixtures.COVER_JPEG, book.cover)
        assertEquals("jpg", book.coverExtension)
        assertEquals(setOf("cover.jpg", "pic.png"), book.media.keys)
        assertArrayEquals(TestFixtures.PNG, book.media["pic.png"])
        assertArrayEquals(TestFixtures.COVER_JPEG, book.media["cover.jpg"])

        // Two main sections plus one grouped notes chapter; the body title/epigraph
        // belong to the first chapter and do not create an extra empty chapter.
        assertEquals(3, book.chapters.size)
        val first = book.chapters[0]
        assertEquals("Глава 1", first.title)
        assertEquals("s1", first.anchor)
        val blocks = first.blocks
        assertEquals(BlockType.HEADING1, blocks.first().type)
        assertEquals("Тестовая книга", blocks.first().text)
        assertTrue(blocks.any { it.type == BlockType.EPIGRAPH && it.text == "Эпиграф книги." })
        assertTrue(blocks.any { it.type == BlockType.HEADING1 && it.text == "Глава 1" })
        assertTrue(blocks.any { it.type == BlockType.HEADING1 && it.text == "Начало" })
        assertTrue(blocks.any { it.type == BlockType.EPIGRAPH && it.text == "Эпиграф главы." })
        assertTrue(blocks.any { it.type == BlockType.HEADING3 && it.text == "Подзаголовок" })
        assertTrue(blocks.any { it.type == BlockType.SEPARATOR })

        val firstParagraph = blocks.firstOrNull { it.text.startsWith("Первый абзац") }
        assertNotNull(firstParagraph)
        assertEquals(BlockType.PARAGRAPH, firstParagraph!!.type)
        assertEquals("Первый абзац с курсивом и сноской.", firstParagraph.text)
        assertEquals("p1", firstParagraph.anchor)
        assertTrue(blocks.any { it.type == BlockType.PARAGRAPH && it.text == "Второй абзац." })

        val quote = blocks.firstOrNull { it.type == BlockType.QUOTE }
        assertNotNull(quote)
        assertTrue(quote!!.text.contains("Цитата первая."))
        assertTrue(quote.text.contains("Цитата вторая."))
        assertTrue(quote.text.contains("Цитируемый"))

        assertTrue(blocks.any { it.type == BlockType.HEADING3 && it.text == "Стихотворение" })
        val poem = blocks.firstOrNull { it.type == BlockType.POEM }
        assertNotNull(poem)
        assertEquals("Строка первая\nСтрока вторая\n— Поэт", poem!!.text)
        assertTrue(blocks.any { it.type == BlockType.EPIGRAPH && it.text == "Эпиграф стиха." })

        val listItems = blocks.filter { it.type == BlockType.LIST_ITEM }.map { it.text }
        assertEquals(listOf("Пункт один", "Пункт два", "Вложенный"), listItems)
        assertTrue(blocks.any { it.type == BlockType.HEADING2 && it.text == "Подраздел" && it.anchor == "s1_1" })
        assertTrue(blocks.any { it.type == BlockType.PARAGRAPH && it.text == "Текст подраздела." })

        val images = blocks.filter { it.type == BlockType.IMAGE }
        assertEquals(listOf("pic.png"), images.map { it.mediaKey })

        val second = book.chapters[1]
        assertEquals("Глава 2", second.title)
        assertEquals("s2", second.anchor)
        assertTrue(second.blocks.any { it.type == BlockType.PARAGRAPH && it.text == "Текст второй главы." })
        val sectionImage = second.blocks.first { it.type == BlockType.IMAGE }
        assertEquals("pic.png", sectionImage.mediaKey)
        assertEquals("Иллюстрация", sectionImage.text)

        // Notes are retained as readable chapter content (not dropped as an auxiliary body).
        val notes = book.chapters[2]
        assertEquals("Примечания", notes.title)
        assertTrue(notes.blocks.any { it.type == BlockType.HEADING1 && it.text == "Примечания" })
        assertTrue(notes.blocks.any { it.type == BlockType.HEADING2 && it.text == "1" && it.anchor == "n1" })
        assertTrue(notes.blocks.any { it.type == BlockType.PARAGRAPH && it.text == "Текст примечания." })
    }

    @Test
    fun decodesDeclaredWindows1251Fb2() {
        val xml = """
            <?xml version="1.0" encoding="windows-1251"?>
            <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">
              <description><title-info><book-title>Кодировка</book-title><lang>ru</lang></title-info></description>
              <body><section><title><p>Глава 1</p></title><p>Текст в кодировке windows-1251.</p></section></body>
            </FictionBook>
        """.trimIndent()
        val file = TestFixtures.writeBytes(temp, "encoding.fb2", xml.toByteArray(Charset.forName("windows-1251")))
        val book = BookFormats.parse(file)
        assertEquals("Кодировка", book.metadata.title)
        assertEquals("Глава 1", book.chapters.single().title)
        assertTrue(book.chapters.single().blocks.any { it.text == "Текст в кодировке windows-1251." })
    }

    @Test
    fun parsesFb2InsideZipAndReportsCompoundFormat() {
        val source = fullFb2()
        val archive = TestFixtures.zipBytes(
            temp, "book.fb2.zip",
            listOf(
                "readme.txt" to TestFixtures.text("ignored"),
                "OEBPS/../book.fb2" to TestFixtures.text(source)
            )
        )
        assertEquals(BookFormat.FB2_ZIP, BookFormats.detect("book.fb2.zip", archive))
        val book = BookFormats.parse(archive)
        assertEquals(BookFormat.FB2_ZIP, book.format)
        assertEquals("Тестовая книга", book.metadata.title)
        assertEquals(3, book.chapters.size)
        assertArrayEquals(TestFixtures.COVER_JPEG, book.cover)
        assertTrue(book.media.containsKey("pic.png"))
    }

    @Test
    fun damagedBinaryAndMissingImageReferenceAreSkippedWithWarnings() {
        val xml = """
            <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0" xmlns:l="http://www.w3.org/1999/xlink">
              <description><title-info><book-title>Bad binaries</book-title></title-info></description>
              <body><section><title><p>Глава</p></title>
                <p>Текст.<image l:href="#bad.png"/><image l:href="#missing.png"/></p>
                <p>Ещё текст.<image l:href="https://example.invalid/remote.png"/></p>
                <p>Картинка.<image l:href="#good.png"/></p>
              </section></body>
              <binary id="bad.png" content-type="image/png">@@@not-base64@@@</binary>
              <binary id="good.png" content-type="image/png">${b64(TestFixtures.PNG)}</binary>
            </FictionBook>
        """.trimIndent()
        val book = BookFormats.parse(TestFixtures.writeText(temp, "partial.fb2", xml))
        assertEquals(setOf("good.png"), book.media.keys)
        assertEquals(listOf("good.png"), book.chapters.flatMap { it.blocks }.filter { it.type == BlockType.IMAGE }.map { it.mediaKey })
        assertTrue(book.warnings.any { it.contains("bad.png") })
        assertTrue(book.warnings.any { it.contains("missing.png") })
        assertTrue(book.warnings.any { it.contains("remote.png") })
    }

    @Test
    fun oversizedBinaryImageIsSkippedWithoutFailingTheBook() {
        val file = TestFixtures.writeText(temp, "large.fb2", fullFb2(includeLargeBinary = true))
        val book = BookFormats.parse(file)
        assertEquals("Тестовая книга", book.metadata.title)
        assertFalse(book.media.containsKey("huge.png"))
        assertTrue(book.warnings.any { it.contains("huge.png") })
        assertArrayEquals(TestFixtures.PNG, book.media["pic.png"])
    }

    @Test
    fun missingCoverReferenceLeavesCoverNull() {
        val file = TestFixtures.writeText(temp, "nocover.fb2", fullFb2(coverId = "does-not-exist.jpg"))
        val book = BookFormats.parse(file)
        assertNull(book.cover)
        assertNull(book.coverExtension)
        assertTrue(book.chapters.isNotEmpty())
        assertTrue(book.warnings.any { it.contains("cover", ignoreCase = true) })
    }

    @Test
    fun malformedXmlThrowsBookFormatException() {
        val truncated = TestFixtures.writeText(
            temp, "broken.fb2",
            "<FictionBook><body><section><p>обрыв текста"
        )
        val error = assertThrows(BookFormatException::class.java) { BookFormats.parse(truncated) }
        assertTrue(error.message.orEmpty().contains("Malformed", ignoreCase = true) ||
            error.message.orEmpty().contains("FB2", ignoreCase = true))

        val random = TestFixtures.writeBytes(temp, "random.fb2", ByteArray(256) { it.toByte() })
        assertThrows(BookFormatException::class.java) { BookFormats.parse(random) }
    }

    @Test
    fun plainFb2ZipThatIsNotAZipFailsUsefully() {
        val file = TestFixtures.writeText(temp, "fake.fb2.zip", fullFb2())
        val error = assertThrows(BookFormatException::class.java) { BookFormats.parse(file) }
        assertTrue(error.message.orEmpty().contains("ZIP", ignoreCase = true))
    }
}
