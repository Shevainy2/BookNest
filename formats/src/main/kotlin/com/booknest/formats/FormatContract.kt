package com.booknest.formats

import java.io.File
import java.util.Locale

enum class BookFormat(val extensions: List<String>) {
    FB2(listOf("fb2")),
    EPUB(listOf("epub")),
    TXT(listOf("txt")),
    HTML(listOf("html", "htm", "xhtml")),
    PDF(listOf("pdf")),
    DOCX(listOf("docx")),
    FB2_ZIP(listOf("fb2.zip")),
    UNKNOWN(emptyList())
}

enum class BlockType {
    HEADING1, HEADING2, HEADING3, PARAGRAPH, QUOTE, EPIGRAPH, POEM,
    LIST_ITEM, IMAGE, SEPARATOR, FOOTNOTE
}

/**
 * A format-independent unit of book content. [mediaKey] refers to [ParsedBook.media].
 * Text offsets for reading positions are computed by the app on the raw [text] value.
 */
data class ContentBlock(
    val type: BlockType,
    val text: String = "",
    val mediaKey: String? = null,
    val anchor: String? = null
)

data class FormatChapter(
    val title: String,
    val blocks: List<ContentBlock>,
    val anchor: String? = null
)

data class FormatMetadata(
    val title: String,
    val author: String = "",
    val description: String = "",
    val genres: List<String> = emptyList(),
    val series: String? = null,
    val seriesIndex: Float? = null,
    val language: String? = null,
    val publisher: String? = null,
    val year: Int? = null,
    val isbn: String? = null
)

data class ParsedBook(
    val format: BookFormat,
    val metadata: FormatMetadata,
    val chapters: List<FormatChapter>,
    val cover: ByteArray? = null,
    val coverExtension: String? = null,
    val media: Map<String, ByteArray> = emptyMap(),
    val warnings: List<String> = emptyList()
)

class BookFormatException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Entry points implemented by the format parsers. */
interface BookFormatParser {
    fun supports(format: BookFormat): Boolean
    fun parse(file: File, format: BookFormat): ParsedBook
}

object BookFormats {
    /**
     * Detect a format by compound extension first (fb2.zip), then by content signature.
     * The supplied file name is never trusted as a filesystem path.
     */
    fun detect(fileName: String, file: File? = null): BookFormat {
        val baseName = fileName.substringAfterLast('/').substringAfterLast('\\').trim()
        val lowerName = baseName.lowercase(Locale.ROOT)
        if (lowerName.endsWith(".fb2.zip")) return BookFormat.FB2_ZIP

        // A readable content signature is more reliable than a display name supplied by
        // a content provider. Fall back to the ordinary extension when there is no match.
        if (file != null) {
            val byContent = FormatDetector.detectByContent(file)
            if (byContent != BookFormat.UNKNOWN) return byContent
        }
        if ('.' !in lowerName) return BookFormat.UNKNOWN
        return when (lowerName.substringAfterLast('.')) {
            "fb2" -> BookFormat.FB2
            "epub" -> BookFormat.EPUB
            "txt" -> BookFormat.TXT
            "html", "htm", "xhtml" -> BookFormat.HTML
            "pdf" -> BookFormat.PDF
            "docx" -> BookFormat.DOCX
            else -> BookFormat.UNKNOWN
        }
    }

    /**
     * Parse a file. PDF is deliberately handled by the Android layer using PdfRenderer;
     * calling this for PDF throws BookFormatException with a clear message.
     */
    fun parse(file: File, format: BookFormat? = null): ParsedBook {
        val requested = format ?: detect(file.name, file)
        if (requested == BookFormat.PDF) {
            throw BookFormatException(
                "PDF is not parsed by the pure-JVM formats module. " +
                    "Android PdfRenderer handles PDF rendering in the app layer."
            )
        }
        if (requested == BookFormat.UNKNOWN) {
            throw BookFormatException(
                "Unsupported or unknown book format for '${file.name}'. " +
                    "Supported formats are FB2, FB2.ZIP, EPUB, TXT, HTML, DOCX, and PDF (in the app)."
            )
        }
        if (!file.isFile) {
            throw BookFormatException("Book file does not exist or is not a regular file: '${file.name}'")
        }
        return try {
            when (requested) {
                BookFormat.FB2, BookFormat.FB2_ZIP -> Fb2Parser.parse(file, requested)
                BookFormat.EPUB -> EpubParser.parse(file)
                BookFormat.TXT -> TxtParser.parse(file)
                BookFormat.HTML -> HtmlParser.parse(file)
                BookFormat.DOCX -> DocxParser.parse(file)
                BookFormat.PDF, BookFormat.UNKNOWN -> error("handled above")
            }
        } catch (e: BookFormatException) {
            throw e
        } catch (e: StackOverflowError) {
            throw BookFormatException(
                "Failed to parse '${file.name}' as ${requested.name}: markup is nested too deeply",
                e
            )
        } catch (e: Exception) {
            throw BookFormatException(
                "Failed to parse '${file.name}' as ${requested.name}: " +
                    (e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName),
                e
            )
        }
    }
}
