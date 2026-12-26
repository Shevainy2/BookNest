package com.booknest.formats

import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.io.File
import java.util.Locale

internal object Fb2Parser {
    private val AUXILIARY_BODY_PREFIXES = listOf(
        "notes", "note", "footnotes", "footnote", "comments", "comment", "commentaries",
        "примечани", "комментари", "сноск"
    )

    fun parse(file: File, format: BookFormat): ParsedBook {
        val warnings = ArrayList<String>()
        if (format == BookFormat.FB2) {
            val bytes = readFileBytes(file, Limits.MAX_FB2_BYTES, "FB2 document")
            return parseBytes(bytes, BookFormat.FB2, file.name, warnings)
        }
        return ZipArchive.open(file, "FB2.ZIP archive '${file.name}'").use { zip ->
            val entry = zip.allEntries().firstOrNull {
                it.first.lowercase(Locale.ROOT).endsWith(".fb2")
            }?.second ?: throw BookFormatException(
                "FB2.ZIP archive '${file.name}' does not contain an .fb2 document"
            )
            val bytes = zip.read(entry, Limits.MAX_FB2_BYTES, "FB2 document")
            parseBytes(bytes, BookFormat.FB2_ZIP, file.name, warnings)
        }
    }

    private fun parseBytes(
        bytes: ByteArray,
        format: BookFormat,
        fileName: String,
        warnings: MutableList<String>
    ): ParsedBook {
        if (bytes.isEmpty()) throw BookFormatException("FB2 document '$fileName' is empty")
        val xml = decodeMarkupBytes(bytes, "FB2 document '$fileName'", strict = true)
        validateWellFormedXml(xml.trimStart(), "FB2 document '$fileName'")
        val document = parseXmlDocument(xml, "FB2 document '$fileName'")
        val fictionBook = document.allElements.firstOrNull { localName(it) == "fictionbook" }
            ?: throw BookFormatException("Not a valid FB2 document '$fileName': missing <FictionBook> root")

        val description = fictionBook.childrenByLocal("description").firstOrNull()
        val titleInfo = description?.childrenByLocal("title-info")?.firstOrNull()
        val publishInfo = description?.childrenByLocal("publish-info")?.firstOrNull()

        val title = titleOrFallback(
            titleInfo?.childrenByLocal("book-title")?.firstOrNull()?.let { normalizeWhitespace(it.text()) },
            fileName,
            warnings,
            "FB2"
        )
        val authors = titleInfo?.childrenByLocal("author").orEmpty().mapNotNull { authorName(it) }
        val genres = titleInfo?.childrenByLocal("genre").orEmpty()
            .map { normalizeWhitespace(it.text()) }
            .filter { it.isNotEmpty() }
        val annotation = titleInfo?.childrenByLocal("annotation")?.firstOrNull()
        val annotationText = annotation?.let { annotationToText(it, warnings) }.orEmpty()
        val sequence = titleInfo?.children()?.firstOrNull {
            localName(it) == "sequence" && attrByLocal(it, "name").isNotBlank()
        }
        val series = sequence?.let { normalizeWhitespace(attrByLocal(it, "name")) }
            ?.takeIf { it.isNotEmpty() }
        val seriesIndex = sequence?.let { parseFloatValue(attrByLocal(it, "number")) }
        val language = titleInfo?.childrenByLocal("lang")?.firstOrNull()
            ?.let { normalizeWhitespace(it.text()) }?.takeIf { it.isNotEmpty() }
        val publisher = publishInfo?.childrenByLocal("publisher")?.firstOrNull()
            ?.let { normalizeWhitespace(it.text()) }?.takeIf { it.isNotEmpty() }
        val year = publishInfo?.childrenByLocal("year")?.firstOrNull()
            ?.let { parseYear(it.text()) }
        val isbn = publishInfo?.childrenByLocal("isbn")?.firstOrNull()
            ?.let { normalizeWhitespace(it.text()) }?.takeIf { it.isNotEmpty() }
            ?: description?.let { desc ->
                elementsByLocal(desc, "isbn").firstOrNull()
                    ?.let { normalizeWhitespace(it.text()) }?.takeIf { it.isNotEmpty() }
            }

        // Decode every <binary> once, before blocks refer to their ids as media keys.
        val media = MediaStore(warnings)
        val binaryContentTypes = HashMap<String, String>()
        for (binary in fictionBook.childrenByLocal("binary")) {
            val id = binary.attr("id").trim()
            if (id.isEmpty()) continue
            val contentType = attrByLocal(binary, "content-type").trim()
            if (contentType.isNotEmpty()) binaryContentTypes.putIfAbsent(id, contentType)
            if (id in media.media) continue
            val decoded = decodeBase64Image(binary.wholeText())
            if (decoded == null) {
                warnings.add("Skipped FB2 binary '$id': invalid base64 data or image exceeds size limit")
            } else {
                media.add(id, decoded, "FB2 binary '$id'")
            }
        }

        val mediaKeys = media.media.keys
        val renderer = Fb2BlockRenderer(mediaKeys, warnings)
        val chapters = buildChapters(fictionBook, title, renderer)
        if (chapters.isEmpty()) {
            throw BookFormatException("FB2 document '$fileName' contains no readable body content")
        }

        var cover: ByteArray? = null
        var coverExtension: String? = null
        val coverPage = titleInfo?.childrenByLocal("coverpage")?.firstOrNull()
        if (coverPage != null) {
            for (image in elementsByLocal(coverPage, "image")) {
                val id = binaryIdFromHref(attrByLocal(image, "href")) ?: continue
                val data = media.media[id] ?: continue
                cover = data
                coverExtension = imageExtension(binaryContentTypes[id], id)
                break
            }
            if (cover == null) warnings.add("FB2 coverpage image could not be resolved")
        }

        val metadata = FormatMetadata(
            title = title,
            author = authors.joinToString(", "),
            description = annotationText,
            genres = genres,
            series = series,
            seriesIndex = seriesIndex,
            language = language,
            publisher = publisher,
            year = year,
            isbn = isbn
        )
        return ParsedBook(
            format = format,
            metadata = metadata,
            chapters = chapters,
            cover = cover,
            coverExtension = coverExtension,
            media = media.media,
            warnings = warnings
        )
    }

    private fun authorName(author: Element): String? {
        val realParts = listOf("first-name", "middle-name", "last-name").mapNotNull { name ->
            author.childrenByLocal(name).firstOrNull()?.let { normalizeWhitespace(it.text()) }
                ?.takeIf { it.isNotEmpty() }
        }
        if (realParts.isNotEmpty()) return realParts.joinToString(" ")
        val nickname = author.childrenByLocal("nickname").firstOrNull()
            ?.let { normalizeWhitespace(it.text()) }?.takeIf { it.isNotEmpty() }
        return nickname ?: normalizeWhitespace(author.text()).takeIf { it.isNotEmpty() }
    }

    private fun annotationToText(annotation: Element, warnings: MutableList<String>): String {
        val renderer = Fb2BlockRenderer(emptySet(), warnings)
        val blocks = ArrayList<ContentBlock>()
        renderer.appendGenericChildren(annotation, blocks)
        val text = blocks.map { it.text }.filter { it.isNotBlank() }.joinToString("\n\n")
        return if (text.isNotBlank()) text else cleanBlockText(annotation.text())
    }

    private fun binaryIdFromHref(href: String): String? {
        val trimmed = href.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.contains("://") || trimmed.startsWith("data:")) return null
        return trimmed.substringAfterLast('#').trim().takeIf { it.isNotEmpty() }
    }

    private fun isAuxiliaryBody(name: String): Boolean {
        val normalized = name.trim().lowercase(Locale.ROOT)
        if (normalized.isEmpty() || normalized == "main") return false
        return AUXILIARY_BODY_PREFIXES.any { normalized.startsWith(it) }
    }

    private fun buildChapters(
        fictionBook: Element,
        metadataTitle: String,
        renderer: Fb2BlockRenderer
    ): List<FormatChapter> {
        val chapters = ArrayList<FormatChapter>()
        for (body in fictionBook.childrenByLocal("body")) {
            val bodyName = body.attr("name").trim()
            val bodyTitleLines = renderer.bodyTitleLines(body)
            val bodyId = idOf(body)
            val sections = body.childrenByLocal("section")
            if (isAuxiliaryBody(bodyName)) {
                val blocks = ArrayList<ContentBlock>()
                bodyTitleLines.forEachIndexed { index, line ->
                    blocks.add(ContentBlock(BlockType.HEADING1, line, anchor = if (index == 0) bodyId else null))
                }
                renderer.appendGenericChildren(body, blocks)
                for (section in sections) renderer.appendSection(section, 1, blocks)
                if (blocks.isEmpty()) continue
                val fallbackTitle = bodyName.replaceFirstChar { it.titlecase(Locale.ROOT) }
                val chapterTitle = bodyTitleLines.firstOrNull() ?: fallbackTitle
                if (bodyTitleLines.isEmpty()) {
                    blocks.add(0, ContentBlock(BlockType.HEADING1, chapterTitle, anchor = bodyId))
                }
                chapters.add(FormatChapter(chapterTitle, blocks, anchor = bodyId))
                continue
            }

            if (sections.isEmpty()) {
                val blocks = ArrayList<ContentBlock>()
                bodyTitleLines.forEachIndexed { index, line ->
                    blocks.add(ContentBlock(BlockType.HEADING1, line, anchor = if (index == 0) bodyId else null))
                }
                renderer.appendGenericChildren(body, blocks)
                if (blocks.isNotEmpty()) {
                    chapters.add(FormatChapter(bodyTitleLines.firstOrNull() ?: metadataTitle, blocks, anchor = bodyId))
                }
                continue
            }

            // A body-level title/epigraph precedes the first section in FB2. Keep it with
            // the first section so the body does not turn into an extra, empty chapter.
            val prelude = ArrayList<ContentBlock>()
            bodyTitleLines.forEachIndexed { index, line ->
                prelude.add(ContentBlock(BlockType.HEADING1, line, anchor = if (index == 0) bodyId else null))
            }
            renderer.appendGenericChildren(body, prelude)
            sections.forEachIndexed { index, section ->
                val blocks = ArrayList<ContentBlock>()
                if (index == 0) blocks.addAll(prelude)
                val sectionTitle = renderer.appendSection(section, 0, blocks)
                val chapterTitle = sectionTitle ?: "Chapter ${chapters.size + 1}"
                chapters.add(FormatChapter(chapterTitle, blocks, anchor = idOf(section)))
            }
        }
        return chapters
    }
}

/** FB2-specific DOM-to-block conversion. */
private class Fb2BlockRenderer(
    private val mediaKeys: Set<String>,
    private val warnings: MutableList<String>
) {
    fun bodyTitleLines(body: Element): List<String> =
        body.children().toList().filter { localName(it) == "title" }.flatMap { titleTexts(it) }

    fun titleTexts(title: Element): List<String> {
        val paragraphs = title.children().toList().filter { localName(it) == "p" }
        val source = if (paragraphs.isNotEmpty()) paragraphs else listOf(title)
        return source.flatMap { inlineText(it).split('\n') }
            .map { normalizeWhitespace(it) }
            .filter { it.isNotEmpty() }
    }

    /**
     * Emits one section into [blocks]. Top-level sections use HEADING1; nested sections
     * become HEADING2/HEADING3 blocks in the same chapter. Returns the first title line.
     */
    fun appendSection(section: Element, level: Int, blocks: MutableList<ContentBlock>): String? {
        if (level > Limits.MAX_NESTING_DEPTH) {
            throw BookFormatException("FB2 sections are nested too deeply to parse")
        }
        val titles = section.children().toList().filter { localName(it) == "title" }.flatMap { titleTexts(it) }
        val sectionId = idOf(section)
        val headingType = when {
            level <= 0 -> BlockType.HEADING1
            level == 1 -> BlockType.HEADING2
            else -> BlockType.HEADING3
        }
        titles.forEachIndexed { index, line ->
            blocks.add(ContentBlock(headingType, line, anchor = if (index == 0) sectionId else null))
        }
        appendGenericChildren(section, blocks)
        for (subSection in section.childrenByLocal("section")) {
            appendSection(subSection, level + 1, blocks)
        }
        return titles.firstOrNull()
    }

    fun appendGenericChildren(container: Element, blocks: MutableList<ContentBlock>) {
        for (child in container.children()) {
            when (val name = localName(child)) {
                "title", "section", "coverpage", "body", "description" -> {}
                "p" -> appendParagraph(child, blocks)
                "subtitle" -> {
                    val text = normalizeWhitespace(inlineText(child))
                    if (text.isNotEmpty()) blocks.add(ContentBlock(BlockType.HEADING3, text, anchor = idOf(child)))
                }
                "empty-line" -> blocks.add(ContentBlock(BlockType.SEPARATOR, anchor = idOf(child)))
                "image" -> appendImage(child, blocks)
                "cite" -> appendCite(child, blocks)
                "epigraph" -> appendEpigraph(child, blocks)
                "poem" -> appendPoem(child, blocks)
                "stanza" -> appendStanza(child, blocks)
                "v" -> {
                    val text = inlineText(child)
                    if (text.isNotEmpty()) blocks.add(ContentBlock(BlockType.POEM, text, anchor = idOf(child)))
                }
                "text-author" -> {
                    val text = attributedText(child)
                    if (text.isNotEmpty()) blocks.add(ContentBlock(BlockType.PARAGRAPH, text, anchor = idOf(child)))
                }
                "date" -> {
                    val text = inlineText(child)
                    if (text.isNotEmpty()) blocks.add(ContentBlock(BlockType.PARAGRAPH, text, anchor = idOf(child)))
                }
                "list" -> appendList(child, blocks)
                "list-item" -> appendListItem(child, blocks)
                "table" -> appendTable(child, blocks)
                "annotation" -> appendGenericChildren(child, blocks)
                else -> appendUnknown(child, blocks)
            }
        }
    }

    private fun appendParagraph(paragraph: Element, blocks: MutableList<ContentBlock>) {
        val text = inlineText(paragraph)
        if (text.isNotEmpty()) {
            blocks.add(ContentBlock(BlockType.PARAGRAPH, text, anchor = idOf(paragraph)))
        }
        for (image in elementsByLocal(paragraph, "image")) appendImage(image, blocks)
    }

    private fun appendCite(cite: Element, blocks: MutableList<ContentBlock>) {
        val pending = ArrayList<ContentBlock>()
        appendGenericChildren(cite, pending)
        val quoteText = pending.filter { it.type != BlockType.IMAGE }
            .map { it.text }.filter { it.isNotBlank() }.joinToString("\n\n")
        val text = quoteText.ifBlank { inlineText(cite) }
        if (text.isNotBlank()) blocks.add(ContentBlock(BlockType.QUOTE, text, anchor = idOf(cite)))
        for (block in pending) if (block.type == BlockType.IMAGE) blocks.add(block)
    }

    private fun appendEpigraph(epigraph: Element, blocks: MutableList<ContentBlock>) {
        val pending = ArrayList<ContentBlock>()
        appendGenericChildren(epigraph, pending)
        var emitted = false
        for (block in pending) {
            when (block.type) {
                BlockType.IMAGE -> blocks.add(block)
                BlockType.SEPARATOR -> {}
                else -> if (block.text.isNotBlank()) {
                    blocks.add(ContentBlock(BlockType.EPIGRAPH, block.text, anchor = idOf(epigraph)))
                    emitted = true
                }
            }
        }
        if (!emitted) {
            val text = inlineText(epigraph)
            if (text.isNotBlank()) blocks.add(ContentBlock(BlockType.EPIGRAPH, text, anchor = idOf(epigraph)))
        }
    }

    private fun appendPoem(poem: Element, blocks: MutableList<ContentBlock>) {
        for (child in poem.children()) {
            when (localName(child)) {
                "title" -> titleTexts(child).forEachIndexed { index, line ->
                    blocks.add(ContentBlock(BlockType.HEADING3, line, anchor = if (index == 0) idOf(poem) else null))
                }
                "epigraph" -> appendEpigraph(child, blocks)
                "subtitle" -> {
                    val text = normalizeWhitespace(inlineText(child))
                    if (text.isNotEmpty()) blocks.add(ContentBlock(BlockType.HEADING3, text, anchor = idOf(child)))
                }
                "stanza" -> appendStanza(child, blocks)
                "v" -> {
                    val text = inlineText(child)
                    if (text.isNotEmpty()) blocks.add(ContentBlock(BlockType.POEM, text, anchor = idOf(child)))
                }
                "text-author" -> {
                    val text = attributedText(child)
                    if (text.isNotEmpty()) blocks.add(ContentBlock(BlockType.POEM, text, anchor = idOf(child)))
                }
                "date" -> {
                    val text = inlineText(child)
                    if (text.isNotEmpty()) blocks.add(ContentBlock(BlockType.POEM, text, anchor = idOf(child)))
                }
                "empty-line" -> blocks.add(ContentBlock(BlockType.SEPARATOR, anchor = idOf(child)))
                "image" -> appendImage(child, blocks)
                else -> {
                    val before = blocks.size
                    appendUnknown(child, blocks)
                    if (blocks.size == before) {
                        val text = inlineText(child)
                        if (text.isNotEmpty()) blocks.add(ContentBlock(BlockType.POEM, text, anchor = idOf(child)))
                    }
                }
            }
        }
    }

    private fun appendStanza(stanza: Element, blocks: MutableList<ContentBlock>) {
        val lines = ArrayList<String>()
        for (child in stanza.children()) {
            when (localName(child)) {
                "v", "subtitle", "date" -> inlineText(child).takeIf { it.isNotEmpty() }?.let { lines.add(it) }
                "text-author" -> attributedText(child).takeIf { it.isNotEmpty() }?.let { lines.add(it) }
                "empty-line" -> lines.add("")
                else -> {}
            }
        }
        val text = cleanBlockText(lines.joinToString("\n"))
        if (text.isNotEmpty()) blocks.add(ContentBlock(BlockType.POEM, text, anchor = idOf(stanza)))
        for (image in elementsByLocal(stanza, "image")) appendImage(image, blocks)
    }

    private fun appendList(list: Element, blocks: MutableList<ContentBlock>) {
        for (child in list.children()) {
            when (localName(child)) {
                "list-item" -> appendListItem(child, blocks)
                "list" -> appendList(child, blocks)
                "title" -> titleTexts(child).forEach {
                    blocks.add(ContentBlock(BlockType.HEADING3, it, anchor = idOf(child)))
                }
                else -> appendUnknown(child, blocks)
            }
        }
    }

    private fun appendListItem(item: Element, blocks: MutableList<ContentBlock>) {
        val paragraphs = item.children().toList().filter { localName(it) == "p" }
            .map { inlineText(it) }.filter { it.isNotEmpty() }
        val text = if (paragraphs.isNotEmpty()) {
            cleanBlockText(paragraphs.joinToString("\n\n"))
        } else {
            blockText(item, excludedTags = setOf("list"))
        }
        if (text.isNotEmpty()) blocks.add(ContentBlock(BlockType.LIST_ITEM, text, anchor = idOf(item)))
        val images = ArrayList<Element>()
        collectImagesExcluding(item, setOf("list"), images, 0)
        for (image in images) appendImage(image, blocks)
        for (nested in item.children().toList().filter { localName(it) == "list" }) appendList(nested, blocks)
    }

    private fun appendTable(table: Element, blocks: MutableList<ContentBlock>) {
        for (row in elementsByLocal(table, "tr")) {
            val cells = row.children().toList().filter { localName(it) == "td" || localName(it) == "th" }
            if (cells.isEmpty()) continue
            val text = cells.joinToString(" | ") { normalizeWhitespace(blockText(it)) }.trim(' ', '|')
            if (text.isNotEmpty()) blocks.add(ContentBlock(BlockType.PARAGRAPH, text, anchor = idOf(row)))
        }
        for (image in elementsByLocal(table, "image")) appendImage(image, blocks)
    }

    private fun appendUnknown(element: Element, blocks: MutableList<ContentBlock>) {
        val before = blocks.size
        appendGenericChildren(element, blocks)
        if (blocks.size == before) {
            val text = inlineText(element)
            if (text.isNotEmpty()) blocks.add(ContentBlock(BlockType.PARAGRAPH, text, anchor = idOf(element)))
        }
    }

    private fun appendImage(image: Element, blocks: MutableList<ContentBlock>) {
        val href = attrByLocal(image, "href").trim()
        if (href.isEmpty()) return
        if (href.contains("://") || href.startsWith("data:", ignoreCase = true)) {
            warnings.add("Skipped unsupported FB2 image reference '$href'")
            return
        }
        val key = binaryIdFromHref(href)
        if (key == null || key !in mediaKeys) {
            warnings.add("FB2 image reference not found: '$href'")
            return
        }
        val alt = normalizeWhitespace(attrByLocal(image, "alt").ifBlank { attrByLocal(image, "title") })
        blocks.add(ContentBlock(BlockType.IMAGE, alt, key, idOf(image)))
    }

    private fun binaryIdFromHref(href: String): String? {
        val trimmed = href.trim()
        if (trimmed.isEmpty()) return null
        return trimmed.substringAfterLast('#').trim().takeIf { it.isNotEmpty() }
    }

    private fun attributedText(element: Element): String {
        val text = inlineText(element)
        return if (text.isEmpty()) "" else "— $text"
    }

    private fun inlineText(element: Element): String {
        val text = StringBuilder()

        fun walk(nodes: List<Node>, depth: Int) {
            if (depth > Limits.MAX_NESTING_DEPTH) {
                throw BookFormatException("FB2 markup is nested too deeply to parse")
            }
            for (node in nodes) {
                when (node) {
                    is TextNode -> text.append(node.wholeText)
                    is Element -> when (localName(node)) {
                        "image" -> {}
                        "br" -> text.append('\n')
                        else -> walk(node.childNodes(), depth + 1)
                    }
                }
            }
        }

        walk(element.childNodes(), 0)
        return cleanInlineText(text.toString())
    }

    /** Generic block-aware text used for list-item fallback and table cells. */
    private fun blockText(element: Element, excludedTags: Set<String> = emptySet()): String {
        val text = StringBuilder()
        val blockish = setOf(
            "p", "v", "stanza", "subtitle", "text-author", "date", "cite", "poem", "epigraph", "empty-line"
        )

        fun walk(node: Node, depth: Int) {
            if (depth > Limits.MAX_NESTING_DEPTH) {
                throw BookFormatException("FB2 markup is nested too deeply to parse")
            }
            when (node) {
                is TextNode -> text.append(node.wholeText)
                is Element -> {
                    val name = localName(node)
                    when {
                        name in excludedTags || name == "image" -> {}
                        name == "br" -> text.append('\n')
                        name in blockish -> {
                            text.append("\n\n")
                            for (child in node.childNodes()) walk(child, depth + 1)
                            text.append("\n\n")
                        }
                        else -> for (child in node.childNodes()) walk(child, depth + 1)
                    }
                }
            }
        }

        for (child in element.childNodes()) walk(child, 0)
        return cleanBlockText(text.toString())
    }

    private fun collectImagesExcluding(
        element: Element,
        excludedTags: Set<String>,
        images: MutableList<Element>,
        depth: Int
    ) {
        if (depth > Limits.MAX_NESTING_DEPTH) {
            throw BookFormatException("FB2 markup is nested too deeply to parse")
        }
        for (child in element.children()) {
            val name = localName(child)
            when {
                name in excludedTags -> {}
                name == "image" -> images.add(child)
                else -> collectImagesExcluding(child, excludedTags, images, depth + 1)
            }
        }
    }
}
