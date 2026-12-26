package com.booknest.formats

import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CorruptedFilesTest {
    @get:Rule
    val temp = TemporaryFolder()

    private fun failure(message: String, block: () -> Unit): BookFormatException {
        val error = assertThrows(BookFormatException::class.java) { block() }
        assertTrue("Exception message should be useful: '$message'", error.message.orEmpty().isNotBlank())
        return error
    }

    private fun minimalOpf(
        manifest: String = """<item id="ch" href="chapter.xhtml" media-type="application/xhtml+xml"/>""",
        spine: String = """<itemref idref="ch"/>"""
    ): String = """
        <?xml version="1.0" encoding="UTF-8"?>
        <package xmlns="http://www.idpf.org/2007/opf" xmlns:dc="http://purl.org/dc/elements/1.1/" version="2.0">
          <metadata><dc:title>Broken</dc:title></metadata>
          <manifest>$manifest</manifest>
          <spine>$spine</spine>
        </package>
    """.trimIndent()

    private val simpleXhtml = """
        <html xmlns="http://www.w3.org/1999/xhtml"><body><p>Текст.</p></body></html>
    """.trimIndent()

    @Test
    fun epubWithoutContainerThrows() {
        val file = TestFixtures.zipBytes(
            temp, "no-container.epub",
            listOf(
                "mimetype" to TestFixtures.text("application/epub+zip"),
                "OEBPS/content.opf" to TestFixtures.text(minimalOpf())
            ),
            storedNames = setOf("mimetype")
        )
        val error = failure("missing container") { BookFormats.parse(file) }
        assertTrue(error.message.orEmpty().contains("container", ignoreCase = true))
    }

    @Test
    fun epubWithTruncatedContainerOrOpfThrows() {
        val badContainer = TestFixtures.writeEpub(
            temp, "bad-container.epub", minimalOpf(),
            entries = listOf("OEBPS/chapter.xhtml" to TestFixtures.text(simpleXhtml)),
            includeContainer = false
        )
        // Replace the archive with a truncated container but keep a valid mimetype signature.
        TestFixtures.writeZip(
            badContainer,
            listOf(
                "mimetype" to TestFixtures.text("application/epub+zip"),
                "META-INF/container.xml" to TestFixtures.text("<container><rootfiles><rootfile full-path=\"OEBPS/content.opf\""),
                "OEBPS/content.opf" to TestFixtures.text(minimalOpf())
            ),
            storedNames = setOf("mimetype")
        )
        failure("truncated container has no rootfile") { BookFormats.parse(badContainer) }

        val noManifest = TestFixtures.writeEpub(
            temp, "no-manifest.epub",
            """<package xmlns="http://www.idpf.org/2007/opf"><metadata/><spine/></package>""",
            entries = emptyList()
        )
        val error = failure("missing manifest") { BookFormats.parse(noManifest) }
        assertTrue(error.message.orEmpty().contains("manifest", ignoreCase = true))
    }

    @Test
    fun epubSpineThatReferencesMissingManifestItemThrows() {
        val file = TestFixtures.writeEpub(
            temp, "bad-spine.epub",
            minimalOpf(spine = """<itemref idref="does-not-exist"/>"""),
            entries = listOf("OEBPS/chapter.xhtml" to TestFixtures.text(simpleXhtml))
        )
        val error = failure("dangling spine itemref") { BookFormats.parse(file) }
        assertTrue(error.message.orEmpty().contains("does-not-exist"))
    }

    @Test
    fun epubSpineDocumentMissingFromArchiveThrows() {
        val file = TestFixtures.writeEpub(
            temp, "missing-chapter.epub", minimalOpf(), entries = emptyList()
        )
        val error = failure("missing spine XHTML") { BookFormats.parse(file) }
        assertTrue(error.message.orEmpty().contains("chapter.xhtml"))
    }

    @Test
    fun epubThatIsNotAZipThrows() {
        val file = TestFixtures.writeText(temp, "not-a-zip.epub", "this is not a zip archive")
        val error = failure("not a ZIP") { BookFormats.parse(file) }
        assertTrue(error.message.orEmpty().contains("ZIP", ignoreCase = true))
    }

    @Test
    fun epubOversizedSpineDocumentIsRejectedBeforeParsing() {
        // 17 MiB of repeated text in one spine document, over the 16 MiB per-entry cap.
        val oversized = ByteArray(17 * 1024 * 1024) { 'A'.code.toByte() }
        val file = TestFixtures.writeEpub(
            temp, "oversized.epub", minimalOpf(),
            entries = listOf("OEBPS/chapter.xhtml" to oversized)
        )
        val error = failure("oversized XHTML entry") { BookFormats.parse(file) }
        assertTrue(error.message.orEmpty().contains("too large", ignoreCase = true))
    }

    @Test
    fun fb2ZipWithoutFb2EntryThrows() {
        val file = TestFixtures.zipBytes(
            temp, "no-fb2.fb2.zip",
            listOf("readme.txt" to TestFixtures.text("no book here"))
        )
        val error = failure("no .fb2 in FB2.ZIP") { BookFormats.parse(file) }
        assertTrue(error.message.orEmpty().contains(".fb2", ignoreCase = true))
    }

    @Test
    fun docxWithoutDocumentPartThrows() {
        val file = TestFixtures.zipBytes(
            temp, "no-document.docx",
            listOf("[Content_Types].xml" to TestFixtures.text("<Types/>"))
        )
        val error = failure("missing word/document.xml") { BookFormats.parse(file) }
        assertTrue(error.message.orEmpty().contains("word/document.xml"))
    }

    @Test
    fun docxWithMalformedDocumentXmlThrows() {
        val file = TestFixtures.zipBytes(
            temp, "malformed.docx",
            listOf(
                "word/document.xml" to TestFixtures.text(
                    "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">" +
                        "<w:body><w:p><w:r><w:t>обрыв"
                )
            )
        )
        val error = failure("malformed document.xml") { BookFormats.parse(file) }
        assertTrue(error.message.orEmpty().contains("Malformed", ignoreCase = true) ||
            error.message.orEmpty().contains("DOCX", ignoreCase = true))
    }

    @Test
    fun docxThatIsNotAZipThrows() {
        val file = TestFixtures.writeBytes(temp, "not-a-zip.docx", byteArrayOf(1, 2, 3, 4, 5))
        val error = failure("not a ZIP") { BookFormats.parse(file) }
        assertTrue(error.message.orEmpty().contains("ZIP", ignoreCase = true))
    }

    @Test
    fun explicitPdfAlwaysProducesThePdfRendererExplanation() {
        val file = TestFixtures.writeBytes(temp, "corrupt.pdf", byteArrayOf(1, 2, 3, 4))
        val error = failure("explicit PDF") { BookFormats.parse(file, BookFormat.PDF) }
        assertTrue(error.message.orEmpty().contains("PdfRenderer"))
        assertFalse(error.message.orEmpty().contains("NullPointerException"))
    }

    @Test
    fun explicitFormatForWrongContentIsWrappedAsBookFormatException() {
        val text = TestFixtures.writeText(temp, "plain.txt", "просто текст")
        val asEpub = failure("TXT parsed as EPUB") { BookFormats.parse(text, BookFormat.EPUB) }
        assertTrue(asEpub.message.orEmpty().contains("ZIP", ignoreCase = true))
        val asFb2 = failure("TXT parsed as FB2") { BookFormats.parse(text, BookFormat.FB2) }
        assertTrue(asFb2.message.orEmpty().contains("FB2", ignoreCase = true))
    }

    @Test
    fun directoryOrMissingFileIsRejectedCleanly() {
        val missing = File(temp.root, "missing.epub")
        failure("missing file") { BookFormats.parse(missing, BookFormat.EPUB) }
        failure("directory") { BookFormats.parse(temp.root, BookFormat.EPUB) }
    }
}
