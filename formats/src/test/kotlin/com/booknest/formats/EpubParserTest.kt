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

class EpubParserTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val navXhtml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
          <head><title>Оглавление</title></head>
          <body>
            <nav epub:type="toc">
              <ol>
                <li><a href="text/chapter1.xhtml">Название из навигации 1</a></li>
                <li><a href="text/chapter2.xhtml">Название из навигации 2</a></li>
              </ol>
            </nav>
          </body>
        </html>
    """.trimIndent()

    private val chapter1 = """
        <?xml version="1.0" encoding="UTF-8"?>
        <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
          <head><title>Заголовок из head</title></head>
          <body>
            <h1 id="h1">Заголовок главы 1</h1>
            <p>Первый абзац. <a href="#fn1" epub:type="noteref">1</a></p>
            <p>Второй абзац с <em>курсивом</em>.</p>
            <blockquote><p>Цитата один.</p><p>Цитата два.</p></blockquote>
            <ul>
              <li>Пункт 1</li>
              <li>Пункт 2<ul><li>Вложенный</li></ul></li>
            </ul>
            <div>Текст без обёртки</div>
            <hr/>
            <p><img src="../images/pic.png" alt="Картинка"/></p>
            <p><img src="https://example.invalid/remote.png" alt="Remote"/></p>
            <p><img src="../../../secret.png" alt="Escape"/></p>
            <aside epub:type="footnote" id="fn1"><p>Текст сноски.</p></aside>
          </body>
        </html>
    """.trimIndent()

    private val chapter2 = """
        <?xml version="1.0" encoding="UTF-8"?>
        <html xmlns="http://www.w3.org/1999/xhtml">
          <head><title>Head two</title></head>
          <body>
            <h2>Вторая глава</h2>
            <p>Текст второй главы.</p>
            <p><img src="../images/cover.png" alt="Обложка"/></p>
          </body>
        </html>
    """.trimIndent()

    private fun epub3Opf(): String = """
        <?xml version="1.0" encoding="UTF-8"?>
        <package xmlns="http://www.idpf.org/2007/opf" xmlns:dc="http://purl.org/dc/elements/1.1/"
                 xmlns:opf="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="isbn">
          <metadata>
            <dc:title>Электронная книга</dc:title>
            <dc:creator id="c1">Автор Один</dc:creator>
            <meta refines="#c1" property="role" scheme="marc:relators">aut</meta>
            <dc:creator>Автор Два</dc:creator>
            <dc:language>ru</dc:language>
            <dc:publisher>Издатель</dc:publisher>
            <dc:date>2019-05-01</dc:date>
            <dc:description>&lt;p&gt;Описание &lt;b&gt;книги&lt;/b&gt;.&lt;/p&gt;</dc:description>
            <dc:subject>фантастика</dc:subject>
            <dc:subject>приключения</dc:subject>
            <dc:identifier id="isbn" opf:scheme="ISBN">978-5-12345-678-9</dc:identifier>
            <meta property="belongs-to-collection" id="series1">Серия книг</meta>
            <meta refines="#series1" property="group-position">2</meta>
          </metadata>
          <manifest>
            <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
            <item id="ch2" href="text/chapter2.xhtml" media-type="application/xhtml+xml"/>
            <item id="ch1" href="text/chapter1.xhtml" media-type="application/xhtml+xml"/>
            <item id="cover-img" href="images/cover.png" media-type="image/png" properties="cover-image"/>
            <item id="pic" href="images/pic.png" media-type="image/png"/>
            <item id="outside" href="../../secret.png" media-type="image/png"/>
          </manifest>
          <spine>
            <itemref idref="ch1"/>
            <itemref idref="ch2"/>
          </spine>
        </package>
    """.trimIndent()

    private fun writeMainEpub3() = TestFixtures.writeEpub(
        temp, "book.epub", epub3Opf(),
        entries = listOf(
            "OEBPS/nav.xhtml" to TestFixtures.text(navXhtml),
            "OEBPS/text/chapter1.xhtml" to TestFixtures.text(chapter1),
            "OEBPS/text/chapter2.xhtml" to TestFixtures.text(chapter2),
            "OEBPS/images/pic.png" to TestFixtures.PNG,
            "OEBPS/images/cover.png" to TestFixtures.PNG,
            // A real file at the archive root must not become reachable through ../ escapes.
            "secret.png" to byteArrayOf(9, 9, 9, 9)
        )
    )

    @Test
    fun parsesEpub3MetadataSpineNavigationImagesAndFootnotes() {
        val file = writeMainEpub3()
        val book = BookFormats.parse(file)

        assertEquals(BookFormat.EPUB, book.format)
        with(book.metadata) {
            assertEquals("Электронная книга", title)
            assertEquals("Автор Один, Автор Два", author)
            assertEquals("Описание книги.", description)
            assertEquals(listOf("фантастика", "приключения"), genres)
            assertEquals("Серия книг", series)
            assertEquals(2f, seriesIndex)
            assertEquals("ru", language)
            assertEquals("Издатель", publisher)
            assertEquals(2019, year)
            assertEquals("978-5-12345-678-9", isbn)
        }

        assertArrayEquals(TestFixtures.PNG, book.cover)
        assertEquals("png", book.coverExtension)

        // Chapters follow the spine (ch1 then ch2), not manifest order. Titles come from
        // the EPUB3 navigation document.
        assertEquals(2, book.chapters.size)
        val first = book.chapters[0]
        assertEquals("Название из навигации 1", first.title)
        assertEquals("epub_0_0", book.media.keys.single { it.startsWith("epub_0_") })
        val firstImages = first.blocks.filter { it.type == BlockType.IMAGE }
        assertEquals(1, firstImages.size)
        assertEquals("epub_0_0", firstImages.single().mediaKey)
        assertEquals("Картинка", firstImages.single().text)
        assertArrayEquals(TestFixtures.PNG, book.media["epub_0_0"])

        assertTrue(first.blocks.any { it.type == BlockType.HEADING1 && it.text == "Заголовок главы 1" && it.anchor == "h1" })
        assertTrue(first.blocks.any { it.type == BlockType.PARAGRAPH && it.text == "Первый абзац. 1" })
        assertTrue(first.blocks.any { it.type == BlockType.PARAGRAPH && it.text == "Второй абзац с курсивом." })
        val quote = first.blocks.first { it.type == BlockType.QUOTE }
        assertEquals("Цитата один.\n\nЦитата два.", quote.text)
        val listItems = first.blocks.filter { it.type == BlockType.LIST_ITEM }.map { it.text }
        assertEquals(listOf("Пункт 1", "Пункт 2", "Вложенный"), listItems)
        assertTrue(first.blocks.any { it.type == BlockType.PARAGRAPH && it.text == "Текст без обёртки" })
        assertTrue(first.blocks.any { it.type == BlockType.SEPARATOR })
        assertTrue(first.blocks.any { it.type == BlockType.PARAGRAPH && it.text == "Текст сноски." })

        val second = book.chapters[1]
        assertEquals("Название из навигации 2", second.title)
        assertTrue(second.blocks.any { it.type == BlockType.HEADING2 && it.text == "Вторая глава" })
        assertTrue(second.blocks.any { it.type == BlockType.PARAGRAPH && it.text == "Текст второй главы." })
        val secondImage = second.blocks.single { it.type == BlockType.IMAGE }
        assertEquals("epub_1_0", secondImage.mediaKey)
        assertEquals("Обложка", secondImage.text)
        assertEquals(setOf("epub_0_0", "epub_1_0"), book.media.keys)

        // Remote and root-escaping images are never stored; the escaping manifest item
        // is ignored as well.
        assertFalse(book.media.values.any { it.contentEquals(byteArrayOf(9, 9, 9, 9)) })
        assertTrue(book.warnings.any { it.contains("remote.png") })
        assertTrue(book.warnings.any { it.contains("secret.png") })
    }

    private val ncx = """
        <?xml version="1.0" encoding="UTF-8"?>
        <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
          <head><meta name="dtb:uid" content="book-id"/></head>
          <docTitle><text>Книга EPUB2</text></docTitle>
          <navMap>
            <navPoint id="np1" playOrder="1">
              <navLabel><text>Глава из NCX</text></navLabel>
              <content src="chapter.xhtml"/>
              <navPoint id="np2" playOrder="2">
                <navLabel><text>Вложенная точка</text></navLabel>
                <content src="chapter.xhtml#part2"/>
              </navPoint>
            </navPoint>
          </navMap>
        </ncx>
    """.trimIndent()

    private val epub2Chapter = """
        <?xml version="1.0" encoding="UTF-8"?>
        <html xmlns="http://www.w3.org/1999/xhtml">
          <head><title>Head EPUB2</title></head>
          <body>
            <h1>Заголовок EPUB2</h1>
            <p>Текст&nbsp;главы.</p>
          </body>
        </html>
    """.trimIndent()

    @Test
    fun parsesEpub2NcxTitlesAndMetaCover() {
        val opf = """
            <?xml version="1.0" encoding="UTF-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" xmlns:dc="http://purl.org/dc/elements/1.1/"
                     xmlns:opf="http://www.idpf.org/2007/opf" version="2.0" unique-identifier="bookid">
              <metadata>
                <dc:title>Книга EPUB2</dc:title>
                <dc:creator opf:role="aut">Автор EPUB2</dc:creator>
                <dc:language>ru</dc:language>
                <dc:publisher>Издатель 2</dc:publisher>
                <dc:date>2010</dc:date>
                <dc:identifier id="bookid" opf:scheme="ISBN">9781234567890</dc:identifier>
                <meta name="cover" content="coverimg"/>
              </metadata>
              <manifest>
                <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
                <item id="coverimg" href="images/cover.jpg" media-type="image/jpeg"/>
                <item id="ch1" href="chapter.xhtml" media-type="application/xhtml+xml"/>
              </manifest>
              <spine toc="ncx"><itemref idref="ch1"/></spine>
            </package>
        """.trimIndent()
        val file = TestFixtures.writeEpub(
            temp, "old.epub", opf,
            entries = listOf(
                "toc.ncx" to TestFixtures.text(ncx),
                "chapter.xhtml" to TestFixtures.text(epub2Chapter),
                "images/cover.jpg" to TestFixtures.COVER_JPEG
            ),
            opfPath = "content.opf"
        )

        val book = BookFormats.parse(file)
        assertEquals("Книга EPUB2", book.metadata.title)
        assertEquals("Автор EPUB2", book.metadata.author)
        assertEquals("ru", book.metadata.language)
        assertEquals("Издатель 2", book.metadata.publisher)
        assertEquals(2010, book.metadata.year)
        assertEquals("9781234567890", book.metadata.isbn)
        assertArrayEquals(TestFixtures.COVER_JPEG, book.cover)
        assertEquals("jpg", book.coverExtension)
        assertEquals(1, book.chapters.size)
        val chapter = book.chapters.single()
        assertEquals("Глава из NCX", chapter.title)
        assertTrue(chapter.blocks.any { it.type == BlockType.HEADING1 && it.text == "Заголовок EPUB2" })
        assertTrue(chapter.blocks.any { it.type == BlockType.PARAGRAPH && it.text == "Текст главы." })
        assertTrue(book.media.isEmpty())
    }

    @Test
    fun fallsBackToContentHeadingWhenNavigationIsAbsent() {
        val opf = """
            <?xml version="1.0" encoding="UTF-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" xmlns:dc="http://purl.org/dc/elements/1.1/" version="2.0">
              <metadata><dc:language>en</dc:language></metadata>
              <manifest>
                <item id="a" href="a.xhtml" media-type="application/xhtml+xml"/>
              </manifest>
              <spine><itemref idref="a"/></spine>
            </package>
        """.trimIndent()
        val html = """
            <html xmlns="http://www.w3.org/1999/xhtml">
              <head><title>Heading fallback</title></head>
              <body><h1>Первый заголовок</h1><p>Немного текста.</p></body>
            </html>
        """.trimIndent()
        val file = TestFixtures.writeEpub(
            temp, "Fallback.epub", opf,
            entries = listOf("a.xhtml" to TestFixtures.text(html)),
            opfPath = "content.opf"
        )
        val book = BookFormats.parse(file)
        assertEquals("Fallback", book.metadata.title)
        assertTrue(book.warnings.any { it.contains("title", ignoreCase = true) })
        assertEquals("Первый заголовок", book.chapters.single().title)
        assertTrue(book.chapters.single().blocks.any { it.text == "Немного текста." })
        assertNull(book.cover)
        assertNull(book.metadata.author.takeIf { it.isNotBlank() })
    }
}
