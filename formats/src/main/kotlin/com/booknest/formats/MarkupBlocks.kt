package com.booknest.formats

import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/**
 * Converts Jsoup HTML/XHTML DOM into format-independent blocks. Used by both the standalone
 * HTML parser and the EPUB spine converter. The supplied [imageSink] is called in reading
 * order for every image; it returns the IMAGE block to append, or null when the image was
 * skipped (remote reference, missing file, too large, escaping path, ...).
 */
internal class MarkupBlockConverter(private val imageSink: (Element) -> ContentBlock?) {
    private val out = ArrayList<ContentBlock>()

    fun convert(root: Element): List<ContentBlock> {
        renderContainer(root, 0)
        return out
    }

    private fun addImage(image: Element) {
        imageSink(image)?.let { out.add(it) }
    }

    private fun checkDepth(depth: Int) {
        if (depth > Limits.MAX_NESTING_DEPTH) {
            throw BookFormatException("Document markup is nested too deeply to parse")
        }
    }

    /**
     * A container may contain a mix of text and block elements. Consecutive inline nodes
     * become a paragraph, block elements are handled structurally, and stray text in
     * generic div/section/body elements is never silently dropped.
     */
    private fun renderContainer(element: Element, depth: Int) {
        checkDepth(depth)
        val inlineText = StringBuilder()
        val inlineImages = ArrayList<Element>()

        fun flush() {
            val text = cleanInlineText(inlineText.toString())
            inlineText.setLength(0)
            if (text.isNotEmpty()) out.add(ContentBlock(BlockType.PARAGRAPH, text))
            for (image in inlineImages) addImage(image)
            inlineImages.clear()
        }

        for (node in element.childNodes()) {
            when (node) {
                is TextNode -> inlineText.append(node.wholeText)
                is Element -> {
                    val name = localName(node)
                    when {
                        name in IGNORED_TAGS -> {}
                        name == "img" || name == "image" -> {
                            flush()
                            addImage(node)
                        }
                        name in BLOCK_TAGS -> {
                            flush()
                            renderBlock(node, depth + 1)
                        }
                        else -> collectInline(node, inlineText, inlineImages, depth + 1)
                    }
                }
            }
        }
        flush()
    }

    private fun renderBlock(element: Element, depth: Int) {
        checkDepth(depth)
        val name = localName(element)
        when (name) {
            "h1", "h2", "h3", "h4", "h5", "h6" -> {
                val text = StringBuilder()
                val images = ArrayList<Element>()
                collectInline(element, text, images, depth + 1)
                val heading = normalizeWhitespace(text.toString())
                if (heading.isNotEmpty()) {
                    val type = when (name) {
                        "h1" -> BlockType.HEADING1
                        "h2" -> BlockType.HEADING2
                        else -> BlockType.HEADING3
                    }
                    out.add(ContentBlock(type, heading, anchor = idOf(element)))
                }
                images.forEach { addImage(it) }
            }
            "p", "dt", "dd" -> {
                val text = StringBuilder()
                val images = ArrayList<Element>()
                collectInline(element, text, images, depth + 1)
                val paragraph = cleanInlineText(text.toString())
                if (paragraph.isNotEmpty()) {
                    out.add(ContentBlock(BlockType.PARAGRAPH, paragraph, anchor = idOf(element)))
                }
                images.forEach { addImage(it) }
            }
            "blockquote" -> {
                val quote = blockText(element, depth + 1)
                if (quote.isNotEmpty()) {
                    out.add(ContentBlock(BlockType.QUOTE, quote, anchor = idOf(element)))
                }
                descendantImages(element, depth + 1).forEach { addImage(it) }
            }
            "ul", "ol", "menu", "dir" -> renderList(element, depth)
            "li" -> renderListItem(element, depth)
            "hr" -> out.add(ContentBlock(BlockType.SEPARATOR, anchor = idOf(element)))
            "pre" -> {
                val text = cleanBlockText(element.wholeText())
                if (text.isNotEmpty()) {
                    out.add(ContentBlock(BlockType.PARAGRAPH, text, anchor = idOf(element)))
                }
                descendantImages(element, depth + 1).forEach { addImage(it) }
            }
            "table" -> renderTable(element, depth)
            "svg" -> {
                // Inline SVG is common for cover pages in fixed-layout EPUBs. Reading its
                // <image> references is useful; SVG labels/titles are not book text.
                elementsByLocal(element, "image").forEach { addImage(it) }
            }
            else -> renderContainer(element, depth)
        }
    }

    private fun renderList(element: Element, depth: Int) {
        checkDepth(depth)
        for (child in element.children()) {
            when (val name = localName(child)) {
                "li" -> renderListItem(child, depth + 1)
                "ul", "ol", "menu", "dir" -> renderList(child, depth + 1)
                in IGNORED_TAGS -> {}
                else -> if (name in BLOCK_TAGS) renderBlock(child, depth + 1) else renderContainer(child, depth + 1)
            }
        }
    }

    private fun renderListItem(item: Element, depth: Int) {
        checkDepth(depth)
        // Nested lists become their own LIST_ITEM blocks, so exclude their text/images here.
        val text = blockText(item, depth + 1, excludedTags = LIST_TAGS)
        val images = ArrayList<Element>()
        collectImagesExcluding(item, LIST_TAGS, images, depth + 1)
        if (text.isNotEmpty()) {
            out.add(ContentBlock(BlockType.LIST_ITEM, text, anchor = idOf(item)))
        }
        images.forEach { addImage(it) }
        nestedLists(item, depth + 1).forEach { renderList(it, depth + 1) }
    }

    /** Lists nested inside an item, including ones wrapped in a div, but not deeper lists. */
    private fun nestedLists(item: Element, depth: Int): List<Element> {
        checkDepth(depth)
        val result = ArrayList<Element>()
        for (child in item.children()) {
            val name = localName(child)
            when {
                name in LIST_TAGS -> result.add(child)
                name in IGNORED_TAGS -> {}
                else -> result.addAll(nestedLists(child, depth + 1))
            }
        }
        return result
    }

    private fun renderTable(table: Element, depth: Int) {
        checkDepth(depth)
        val rows = elementsByLocal(table, "tr").filter { row ->
            row.parents().firstOrNull { localName(it) == "table" } === table
        }
        for (row in rows) {
            val cells = row.children().toList().filter { localName(it) == "td" || localName(it) == "th" }
            val text = cells.joinToString(" | ") { normalizeWhitespace(blockText(it, depth + 1)) }
                .trim(' ', '|')
            if (text.isNotEmpty()) {
                out.add(ContentBlock(BlockType.PARAGRAPH, text, anchor = idOf(row)))
            }
        }
        descendantImages(table, depth + 1).forEach { addImage(it) }
    }

    /** Collects inline text and images from an element's subtree (for p/heading contents). */
    private fun collectInline(
        element: Element,
        text: StringBuilder,
        images: MutableList<Element>,
        depth: Int
    ) {
        checkDepth(depth)
        for (node in element.childNodes()) {
            when (node) {
                is TextNode -> text.append(node.wholeText)
                is Element -> {
                    val name = localName(node)
                    when {
                        name in IGNORED_TAGS -> {}
                        name == "img" || name == "image" -> images.add(node)
                        name == "br" -> text.append('\n')
                        name == "svg" -> images.addAll(elementsByLocal(node, "image"))
                        else -> collectInline(node, text, images, depth + 1)
                    }
                }
            }
        }
    }

    /**
     * Plain text of a block container with paragraph breaks preserved. [excludedTags] lets
     * list items omit nested lists so those can be emitted separately.
     */
    private fun blockText(
        element: Element,
        depth: Int,
        excludedTags: Set<String> = emptySet()
    ): String {
        checkDepth(depth)
        val text = StringBuilder()

        fun walk(node: Node, d: Int) {
            checkDepth(d)
            when (node) {
                is TextNode -> text.append(node.wholeText)
                is Element -> {
                    val name = localName(node)
                    when {
                        name in IGNORED_TAGS || name in excludedTags -> {}
                        name == "img" || name == "image" -> {}
                        name == "br" -> text.append('\n')
                        name == "hr" -> text.append("\n\n")
                        name in BLOCK_TAGS -> {
                            text.append("\n\n")
                            for (child in node.childNodes()) walk(child, d + 1)
                            text.append("\n\n")
                        }
                        else -> for (child in node.childNodes()) walk(child, d + 1)
                    }
                }
            }
        }

        for (child in element.childNodes()) walk(child, depth + 1)
        return cleanBlockText(text.toString())
    }

    private fun descendantImages(element: Element, depth: Int): List<Element> {
        val images = ArrayList<Element>()
        collectImagesExcluding(element, emptySet(), images, depth)
        return images
    }

    private fun collectImagesExcluding(
        element: Element,
        excludedTags: Set<String>,
        images: MutableList<Element>,
        depth: Int
    ) {
        checkDepth(depth)
        for (child in element.children()) {
            val name = localName(child)
            when {
                name in IGNORED_TAGS || name in excludedTags -> {}
                name == "img" || name == "image" -> images.add(child)
                name == "svg" -> images.addAll(elementsByLocal(child, "image"))
                else -> collectImagesExcluding(child, excludedTags, images, depth + 1)
            }
        }
    }

    private companion object {
        val LIST_TAGS = setOf("ul", "ol", "menu", "dir")
        val IGNORED_TAGS = setOf(
            "script", "style", "noscript", "template", "head", "title", "meta", "link",
            "base", "source", "track", "param", "iframe", "object", "embed", "canvas"
        )
        val BLOCK_TAGS = setOf(
            "h1", "h2", "h3", "h4", "h5", "h6", "p", "div", "section", "article", "main",
            "header", "footer", "aside", "nav", "blockquote", "ul", "ol", "menu", "dir", "li",
            "hr", "pre", "table", "figure", "figcaption", "dl", "dt", "dd", "center", "address",
            "details", "summary", "svg", "body", "html", "form", "fieldset", "legend"
        )
    }
}
