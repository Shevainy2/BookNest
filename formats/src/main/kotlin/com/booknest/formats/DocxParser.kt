package com.booknest.formats

import org.jsoup.nodes.Element
import java.io.File
import java.util.Locale
import java.util.zip.ZipEntry

internal object DocxParser {
    private val HEADING_STYLE = Regex("^(?:heading|заголовок)([1-9])$", RegexOption.IGNORE_CASE)

    fun parse(file: File): ParsedBook {
        val warnings = ArrayList<String>()
        ZipArchive.open(file, "DOCX file '${file.name}'").use { zip ->
            val documentEntry = zip.findIgnoreCase("word/document.xml")
                ?: throw BookFormatException(
                    "Not a valid DOCX file '${file.name}': missing word/document.xml"
                )
            val xmlBytes = zip.read(documentEntry, Limits.MAX_DOCX_XML_BYTES, "DOCX word/document.xml")
            val xml = decodeMarkupBytes(xmlBytes, "DOCX document.xml", strict = true)
            val document = parseXmlDocument(xml, "DOCX document", validate = true)
            val documentElement = document.allElements.firstOrNull { localName(it) == "document" }
                ?: throw BookFormatException("Not a valid DOCX document: missing <w:document> root element")
            val body = documentElement.childrenByLocal("body").firstOrNull()
                ?: throw BookFormatException("Not a valid DOCX document: missing <w:body>")

            val core = readCoreProperties(zip, warnings)
            val metadataTitle = titleOrFallback(core.title, file.name, warnings, "DOCX")
            val metadata = FormatMetadata(
                title = metadataTitle,
                author = core.author.orEmpty(),
                description = core.description.orEmpty(),
                language = core.language,
                publisher = core.publisher,
                year = core.year
            )

            val chapters = ArrayList<FormatChapter>()
            val currentBlocks = ArrayList<ContentBlock>()
            var currentTitle: String? = null

            fun flush() {
                if (currentBlocks.isNotEmpty()) {
                    chapters.add(FormatChapter(currentTitle ?: metadataTitle, currentBlocks.toList()))
                    currentBlocks.clear()
                }
                currentTitle = null
            }

            for (paragraph in elementsByLocal(body, "p")) {
                val text = paragraphText(paragraph)
                if (text.isEmpty()) continue
                val properties = paragraph.childrenByLocal("pPr").firstOrNull()
                val styleId = properties?.let { childrenByLocal(it, "pStyle").firstOrNull() }
                    ?.let { attrByLocal(it, "val") }
                val headingLevel = headingLevel(styleId)
                val isList = properties?.let { childrenByLocal(it, "numPr").isNotEmpty() } == true
                when {
                    headingLevel == 1 -> {
                        flush()
                        currentTitle = normalizeWhitespace(text)
                        currentBlocks.add(ContentBlock(BlockType.HEADING1, text))
                    }
                    headingLevel == 2 -> currentBlocks.add(ContentBlock(BlockType.HEADING2, text))
                    headingLevel == 3 -> currentBlocks.add(ContentBlock(BlockType.HEADING3, text))
                    isList -> currentBlocks.add(ContentBlock(BlockType.LIST_ITEM, text))
                    else -> currentBlocks.add(ContentBlock(BlockType.PARAGRAPH, text))
                }
            }
            flush()
            if (chapters.isEmpty()) {
                throw BookFormatException("DOCX file '${file.name}' contains no readable paragraphs")
            }

            return ParsedBook(
                format = BookFormat.DOCX,
                metadata = metadata,
                chapters = chapters,
                warnings = warnings
            )
        }
    }

    private fun headingLevel(styleId: String?): Int? {
        if (styleId.isNullOrBlank()) return null
        val compact = styleId.trim().lowercase(Locale.ROOT).replace(" ", "").replace("-", "")
        val withoutCharSuffix = compact.removeSuffix("char")
        val match = HEADING_STYLE.matchEntire(withoutCharSuffix) ?: return null
        return match.groupValues[1].toInt().coerceAtMost(3)
    }

    /** Extracts only visible text from a paragraph; nested text-box paragraphs are skipped. */
    private fun paragraphText(paragraph: Element): String {
        val text = StringBuilder()
        var nodesVisited = 0

        fun walk(element: Element, depth: Int) {
            if (depth > Limits.MAX_NESTING_DEPTH) {
                throw BookFormatException("DOCX paragraph is nested too deeply to parse")
            }
            for (child in element.children()) {
                nodesVisited++
                if (nodesVisited > 200_000) {
                    throw BookFormatException("DOCX paragraph contains too many elements")
                }
                when (localName(child)) {
                    "p" -> {} // a nested paragraph (text box) is emitted on its own
                    "t" -> text.append(child.wholeText())
                    "tab" -> text.append('\t')
                    "br", "cr" -> text.append('\n')
                    "noBreakHyphen" -> text.append('-')
                    "delText", "instrText", "delInstrText" -> {} // deleted text / field code
                    else -> walk(child, depth + 1)
                }
            }
        }

        walk(paragraph, 0)
        return cleanInlineText(text.toString())
    }

    private data class CoreProperties(
        val title: String? = null,
        val author: String? = null,
        val description: String? = null,
        val language: String? = null,
        val publisher: String? = null,
        val year: Int? = null
    )

    private fun readCoreProperties(zip: ZipArchive, warnings: MutableList<String>): CoreProperties {
        val entry: ZipEntry? = zip.findIgnoreCase("docProps/core.xml") ?: return CoreProperties()
        return try {
            val bytes = zip.readOptional(entry, 1024 * 1024, "DOCX core properties", warnings)
                ?: return CoreProperties()
            val xml = decodeMarkupBytes(bytes, "DOCX core properties", strict = false)
            val document = parseXmlDocument(xml, "DOCX core properties")
            fun first(name: String): String? = elementsByLocal(document, name).firstOrNull()
                ?.text()?.let { normalizeWhitespace(it) }?.takeIf { it.isNotEmpty() }
            val authors = elementsByLocal(document, "creator").map { normalizeWhitespace(it.text()) }
                .filter { it.isNotEmpty() }
            CoreProperties(
                title = first("title"),
                author = authors.joinToString(", ").takeIf { it.isNotEmpty() },
                description = first("description"),
                language = first("language"),
                publisher = first("publisher"),
                year = parseYear(first("created") ?: first("modified"))
            )
        } catch (e: Exception) {
            warnings.add("Ignored DOCX core properties: ${e.message ?: e.javaClass.simpleName}")
            CoreProperties()
        }
    }
}
