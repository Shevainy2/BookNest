package com.booknest.formats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FormatDetectionTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun compoundFb2ZipExtensionIsCheckedFirst() {
        // Even if the bytes look like an EPUB, the compound extension has priority.
        val epubLooking = TestFixtures.zipBytes(
            temp, "content.bin",
            listOf("mimetype" to TestFixtures.text("application/epub+zip"))
        )
        assertEquals(BookFormat.FB2_ZIP, BookFormats.detect("Book.FB2.ZIP", epubLooking))
        assertEquals(BookFormat.FB2_ZIP, BookFormats.detect("Book.fb2.zip"))
    }

    @Test
    fun ordinaryExtensionsAreCaseInsensitive() {
        assertEquals(BookFormat.FB2, BookFormats.detect("book.fb2"))
        assertEquals(BookFormat.FB2, BookFormats.detect("BOOK.FB2"))
        assertEquals(BookFormat.EPUB, BookFormats.detect("book.epub"))
        assertEquals(BookFormat.TXT, BookFormats.detect("book.TXT"))
        assertEquals(BookFormat.HTML, BookFormats.detect("book.html"))
        assertEquals(BookFormat.HTML, BookFormats.detect("book.htm"))
        assertEquals(BookFormat.HTML, BookFormats.detect("book.xhtml"))
        assertEquals(BookFormat.PDF, BookFormats.detect("book.pdf"))
        assertEquals(BookFormat.DOCX, BookFormats.detect("book.docx"))
        assertEquals(BookFormat.UNKNOWN, BookFormats.detect("book.mobi"))
        assertEquals(BookFormat.UNKNOWN, BookFormats.detect("book.azw3"))
        assertEquals(BookFormat.UNKNOWN, BookFormats.detect("book.zip"))
        assertEquals(BookFormat.UNKNOWN, BookFormats.detect("README"))
    }

    @Test
    fun contentSignatureRecognizesPdfEpubDocxAndFb2Zip() {
        val pdf = TestFixtures.writeBytes(temp, "mystery.bin", "%PDF-1.7\n".toByteArray())
        assertEquals(BookFormat.PDF, BookFormats.detect("mystery.bin", pdf))

        val epub = TestFixtures.zipBytes(
            temp, "mystery-epub.bin",
            listOf(
                "mimetype" to TestFixtures.text("application/epub+zip"),
                "META-INF/container.xml" to TestFixtures.text(TestFixtures.containerXml("OEBPS/content.opf"))
            ),
            storedNames = setOf("mimetype")
        )
        assertEquals(BookFormat.EPUB, BookFormats.detect("mystery-epub.bin", epub))

        val docx = TestFixtures.zipBytes(
            temp, "mystery-docx.bin",
            listOf("word/document.xml" to TestFixtures.text("<w:document/>"))
        )
        assertEquals(BookFormat.DOCX, BookFormats.detect("mystery-docx.bin", docx))

        val fb2Zip = TestFixtures.zipBytes(
            temp, "mystery-fb2.bin",
            listOf("book.fb2" to TestFixtures.text("<FictionBook/>"))
        )
        assertEquals(BookFormat.FB2_ZIP, BookFormats.detect("mystery-fb2.bin", fb2Zip))
    }

    @Test
    fun contentSignatureRecognizesRawFb2HtmlAndPdfBeyondExtension() {
        val fb2 = TestFixtures.writeText(temp, "mystery.xml", "<FictionBook><body/></FictionBook>")
        assertEquals(BookFormat.FB2, BookFormats.detect("mystery.xml", fb2))

        val html = TestFixtures.writeText(temp, "mystery.dat", "<!DOCTYPE html><html><body>Hi</body></html>")
        assertEquals(BookFormat.HTML, BookFormats.detect("mystery.dat", html))

        val pdf = TestFixtures.writeText(temp, "renamed.txt", "%PDF-1.4\n")
        assertEquals(BookFormat.PDF, BookFormats.detect("renamed.txt", pdf))
    }

    @Test
    fun extensionIsUsedWhenThereIsNoRecognisableSignature() {
        val random = TestFixtures.writeBytes(temp, "unreadable.epub", byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8))
        assertEquals(BookFormat.EPUB, BookFormats.detect("unreadable.epub", random))
        assertEquals(BookFormat.TXT, BookFormats.detect("notes.txt"))
        assertEquals(BookFormat.UNKNOWN, BookFormats.detect("unknown.bin", random))
    }

    @Test
    fun suppliedFileNameIsNotTreatedAsAPath() {
        assertEquals(BookFormat.FB2, BookFormats.detect("C:\\books\\fake.fb2\\..\\novel.fb2"))
        assertEquals(BookFormat.EPUB, BookFormats.detect("/some/path/book.epub"))
        assertEquals(BookFormat.UNKNOWN, BookFormats.detect("folder/without-extension"))
    }

    @Test
    fun pdfIsDetectedButParseDelegatesToAndroidPdfRenderer() {
        val pdf = TestFixtures.writeBytes(
            temp, "book.pdf",
            "%PDF-1.7\n1 0 obj\n<<>>\nendobj\n".toByteArray(Charsets.ISO_8859_1)
        )
        assertEquals(BookFormat.PDF, BookFormats.detect("book.pdf", pdf))
        val error = assertThrows(BookFormatException::class.java) { BookFormats.parse(pdf) }
        assertTrue(error.message.orEmpty().contains("PdfRenderer"))
        assertTrue(error.message.orEmpty().contains("PDF", ignoreCase = true))
    }

    @Test
    fun unsupportedAndUnknownFilesThrowBookFormatException() {
        val mobi = TestFixtures.writeBytes(temp, "book.mobi", "BOOKMOBI\u0000\u0000\u0000\u0008".toByteArray())
        assertEquals(BookFormat.UNKNOWN, BookFormats.detect("book.mobi", mobi))
        val mobiError = assertThrows(BookFormatException::class.java) { BookFormats.parse(mobi) }
        assertTrue(mobiError.message.orEmpty().contains("Unsupported", ignoreCase = true))

        val unknown = TestFixtures.writeBytes(temp, "book.azw3", "not a known book".toByteArray())
        assertThrows(BookFormatException::class.java) { BookFormats.parse(unknown) }
        assertThrows(BookFormatException::class.java) {
            BookFormats.parse(unknown, BookFormat.UNKNOWN)
        }
    }

    @Test
    fun missingFileFailsWithBookFormatExceptionWhenFormatIsExplicit() {
        val missing = File(temp.root, "does not exist.epub")
        assertThrows(BookFormatException::class.java) { BookFormats.parse(missing, BookFormat.EPUB) }
    }
}
