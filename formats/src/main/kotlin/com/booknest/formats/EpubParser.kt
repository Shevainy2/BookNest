package com.booknest.formats

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.io.File
import java.util.Locale

internal object EpubParser {
    private data class ManifestItem(
        val id: String,
        val path: String?,
        val href: String,
        val mediaType: String,
        val properties: Set<String>
    )

    private val HEADING_TYPES = setOf(BlockType.HEADING1, BlockType.HEADING2, BlockType.HEADING3)
    private val XHTML_MEDIA_TYPES = setOf(
        "application/xhtml+xml", "text/html", "application/xml", "text/xml", ""
    )

    fun parse(file: File): ParsedBook {
        val warnings = ArrayList<String>()
        ZipArchive.open(file, "EPUB file '${file.name}'").use { zip ->
            val containerEntry = zip.findIgnoreCase("META-INF/container.xml")
                ?: throw BookFormatException(
                    "Not a valid EPUB file '${file.name}': missing META-INF/container.xml"
                )
            val containerBytes = zip.read(containerEntry, Limits.MAX_NAV_BYTES, "EPUB container.xml")
            val containerXml = decodeMarkupBytes(containerBytes, "EPUB META-INF/container.xml")
            val container = parseXmlDocument(containerXml, "EPUB container.xml", validate = true)
            val rootfiles = elementsByLocal(container, "rootfile")
            val rootfile = rootfiles.firstOrNull {
                attrByLocal(it, "media-type").equals("application/oebps-package+xml", ignoreCase = true)
            } ?: rootfiles.firstOrNull()
                ?: throw BookFormatException("Not a valid EPUB file '${file.name}': no rootfile in container.xml")
            val opfReference = attrByLocal(rootfile, "full-path").trim()
            val opfPath = resolveZipReference("", opfReference)
                ?: throw BookFormatException("Not a valid EPUB file '${file.name}': invalid OPF path '$opfReference'")
            val opfEntry = zip.find(opfPath)
                ?: throw BookFormatException("Not a valid EPUB file '${file.name}': OPF package '$opfPath' is missing")
            val opfBytes = zip.read(opfEntry, Limits.MAX_MARKUP_BYTES, "EPUB package document '$opfPath'")
            val opfXml = decodeMarkupBytes(opfBytes, "EPUB package document '$opfPath'", strict = false)
            val opf = parseXmlDocument(opfXml, "EPUB package document '$opfPath'", validate = true)
            val packageElement = opf.allElements.firstOrNull { localName(it) == "package" }
                ?: throw BookFormatException("Not a valid EPUB package document '$opfPath': missing <package>")
            val metadataElement = packageElement.childrenByLocal("metadata").firstOrNull()
            val manifestElement = packageElement.childrenByLocal("manifest").firstOrNull()
                ?: throw BookFormatException("Invalid EPUB package '$opfPath': missing <manifest>")
            val spineElement = packageElement.childrenByLocal("spine").firstOrNull()
                ?: throw BookFormatException("Invalid EPUB package '$opfPath': missing <spine>")

            val manifest = LinkedHashMap<String, ManifestItem>()
            for (item in manifestElement.childrenByLocal("item")) {
                val id = item.attr("id").trim()
                val href = item.attr("href").trim()
                if (id.isEmpty() || href.isEmpty()) {
                    warnings.add("Skipped EPUB manifest item with an empty id or href")
                    continue
                }
                val resolved = resolveZipReference(opfPath, href)
                if (resolved == null) {
                    warnings.add("Skipped EPUB manifest item '$href': external reference or path outside the archive")
                    continue
                }
                val mediaType = item.attr("media-type").trim().lowercase(Locale.ROOT)
                val properties = item.attr("properties").trim().lowercase(Locale.ROOT)
                    .split(Regex("\\s+")).filter { it.isNotEmpty() }.toSet()
                manifest[id] = ManifestItem(id, resolved, href, mediaType, properties)
            }
            if (manifest.isEmpty()) throw BookFormatException("Invalid EPUB package '$opfPath': the manifest is empty")

            val metadata = parseMetadata(metadataElement, file.name, warnings)

            var coverBytes: ByteArray? = null
            var coverExtension: String? = null
            var coverItem = manifest.values.firstOrNull { "cover-image" in it.properties }
            if (coverItem == null && metadataElement != null) {
                val coverId = metadataElement.childrenByLocal("meta").firstOrNull {
                    attrByLocal(it, "name").equals("cover", ignoreCase = true)
                }?.let { attrByLocal(it, "content").trim() }?.takeIf { it.isNotEmpty() }
                if (coverId != null) {
                    coverItem = manifest[coverId]
                        ?: manifest.values.firstOrNull {
                            it.path == resolveZipReference(opfPath, coverId)
                        }
                }
            }
            if (coverItem != null) {
                val path = coverItem.path
                val entry = path?.let { zip.find(it) }
                if (entry == null) {
                    warnings.add("EPUB cover image '${coverItem.href}' is missing from the archive")
                } else {
                    val data = zip.readOptional(entry, Limits.MAX_IMAGE_BYTES, "EPUB cover image '$path'", warnings)
                    if (data != null) {
                        coverBytes = data
                        coverExtension = imageExtension(coverItem.mediaType, path)
                    }
                }
            }

            val titles = LinkedHashMap<String, String>()
            readNavigationTitles(zip, manifest, titles, warnings)

            val itemRefs = spineElement.childrenByLocal("itemref")
            if (itemRefs.isEmpty()) {
                throw BookFormatException("Invalid EPUB package '$opfPath': the spine is empty")
            }

            val media = MediaStore(warnings)
            val chapters = ArrayList<FormatChapter>()
            var totalContentBytes = 0L
            for (itemRef in itemRefs) {
                val idref = itemRef.attr("idref").trim()
                val item = manifest[idref]
                    ?: throw BookFormatException("Invalid EPUB spine: manifest item '$idref' is missing")
                val path = item.path
                    ?: throw BookFormatException("Invalid EPUB spine item '${item.href}': path outside the archive")
                if (!isXhtmlItem(item)) {
                    warnings.add("Skipped non-XHTML spine item '${item.href}' (${item.mediaType.ifEmpty { "unknown type" }})")
                    continue
                }
                val entry = zip.find(path)
                    ?: throw BookFormatException("Invalid EPUB spine: document '$path' is missing from the archive")
                val bytes = zip.read(entry, Limits.MAX_MARKUP_BYTES, "EPUB spine document '$path'")
                totalContentBytes += bytes.size
                if (totalContentBytes > Limits.MAX_TOTAL_TEXT_BYTES) {
                    throw BookFormatException(
                        "EPUB '${file.name}' contains too much text content " +
                            "(limit ${Limits.MAX_TOTAL_TEXT_BYTES} bytes)"
                    )
                }
                val xhtml = decodeMarkupBytes(
                    bytes,
                    "EPUB spine document '$path'",
                    allowHtmlMeta = true,
                    strict = false
                )
                // XHTML is XML; the XML parser preserves case and self-closing tags. It is
                // also tolerant enough to keep reading slightly malformed real-world books.
                val document = Jsoup.parse(xhtml, "", Parser.xmlParser())
                val htmlElement = document.allElements.firstOrNull { localName(it) == "html" }
                    ?: throw BookFormatException("Invalid EPUB spine document '$path': missing <html> root")
                val bodyElement = document.allElements.firstOrNull { localName(it) == "body" } ?: htmlElement

                val chapterIndex = chapters.size
                var imageCount = 0
                val sink: (Element) -> ContentBlock? = { image ->
                    val source = attrByLocal(image, "src").ifBlank { attrByLocal(image, "href") }
                    val resolved = if (source.isBlank()) null else resolveZipReference(path, source)
                    if (resolved == null) {
                        if (source.isNotBlank()) {
                            warnings.add("Skipped unresolved, remote, or escaping EPUB image '$source' in '$path'")
                        }
                        null
                    } else {
                        val imageEntry = zip.find(resolved)
                        if (imageEntry == null) {
                            warnings.add("EPUB image '$resolved' referenced from '$path' is missing")
                            null
                        } else {
                            val data = zip.readOptional(
                                imageEntry,
                                Limits.MAX_IMAGE_BYTES,
                                "EPUB image '$resolved'",
                                warnings
                            )
                            if (data == null) {
                                null
                            } else {
                                val key = "epub_${chapterIndex}_$imageCount"
                                if (media.add(key, data, resolved)) {
                                    imageCount++
                                    val alt = normalizeWhitespace(
                                        attrByLocal(image, "alt").ifBlank { attrByLocal(image, "title") }
                                    )
                                    ContentBlock(BlockType.IMAGE, alt, key, idOf(image))
                                } else {
                                    null
                                }
                            }
                        }
                    }
                }
                val blocks = MarkupBlockConverter(sink).convert(bodyElement)
                val firstHeading = blocks.firstOrNull { it.type in HEADING_TYPES }?.text
                val headTitle = elementsByLocal(htmlElement, "head").firstOrNull()
                    ?.let { head -> elementsByLocal(head, "title").firstOrNull() }
                    ?.let { normalizeWhitespace(it.text()) }?.takeIf { it.isNotEmpty() }
                val chapterTitle = titles[path]?.takeIf { it.isNotBlank() }
                    ?: firstHeading
                    ?: headTitle
                    ?: "Chapter ${chapters.size + 1}"
                chapters.add(FormatChapter(chapterTitle, blocks, anchor = idOf(bodyElement)))
            }
            if (chapters.isEmpty() || chapters.all { it.blocks.isEmpty() }) {
                throw BookFormatException("EPUB file '${file.name}' contains no readable spine documents")
            }

            return ParsedBook(
                format = BookFormat.EPUB,
                metadata = metadata,
                chapters = chapters,
                cover = coverBytes,
                coverExtension = coverExtension,
                media = media.media,
                warnings = warnings
            )
        }
    }

    private fun isXhtmlItem(item: ManifestItem): Boolean {
        val type = item.mediaType.substringBefore(';').trim()
        if (type.isNotEmpty() && type !in XHTML_MEDIA_TYPES) return false
        val path = item.path ?: return false
        val lower = path.lowercase(Locale.ROOT)
        if (type.isEmpty()) {
            return lower.endsWith(".xhtml") || lower.endsWith(".html") || lower.endsWith(".htm")
        }
        return true
    }

    private fun readNavigationTitles(
        zip: ZipArchive,
        manifest: Map<String, ManifestItem>,
        titles: MutableMap<String, String>,
        warnings: MutableList<String>
    ) {
        // EPUB3 navigation document(s).
        for (item in manifest.values) {
            if ("nav" !in item.properties) continue
            val path = item.path ?: continue
            try {
                val entry = zip.find(path) ?: continue
                val bytes = zip.read(entry, Limits.MAX_NAV_BYTES, "EPUB navigation document '$path'")
                val xhtml = decodeMarkupBytes(
                    bytes,
                    "EPUB navigation document '$path'",
                    allowHtmlMeta = true,
                    strict = false
                )
                val document = Jsoup.parse(xhtml, "", Parser.xmlParser())
                val navElements = elementsByLocal(document, "nav")
                val tocNav = navElements.firstOrNull {
                    val type = attrByLocal(it, "type").lowercase(Locale.ROOT)
                        .split(Regex("\\s+")).filter { token -> token.isNotEmpty() }
                    "toc" in type || attrByLocal(it, "role").equals("doc-toc", ignoreCase = true)
                } ?: navElements.firstOrNull()
                if (tocNav != null) {
                    for (anchor in elementsByLocal(tocNav, "a")) {
                        val href = anchor.attr("href").trim()
                        if (href.isEmpty()) continue
                        val resolved = resolveZipReference(path, href) ?: continue
                        val label = normalizeWhitespace(anchor.text())
                        if (label.isNotEmpty()) titles.putIfAbsent(resolved, label)
                    }
                }
            } catch (e: Exception) {
                warnings.add("Could not read EPUB navigation '${item.href}': ${e.message ?: e.javaClass.simpleName}")
            }
        }

        // EPUB2 NCX. Merge labels for documents that had no EPUB3 nav title.
        for (item in manifest.values) {
            val href = item.href.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
            if (item.mediaType != "application/x-dtbncx+xml" && !href.endsWith(".ncx")) continue
            val path = item.path ?: continue
            try {
                val entry = zip.find(path) ?: continue
                val bytes = zip.read(entry, Limits.MAX_NAV_BYTES, "EPUB NCX navigation '$path'")
                val xml = decodeMarkupBytes(bytes, "EPUB NCX navigation '$path'", strict = false)
                val document = parseXmlDocument(xml, "EPUB NCX navigation '$path'")
                for (navPoint in elementsByLocal(document, "navpoint")) {
                    val label = navPoint.childrenByLocal("navlabel").firstOrNull()
                        ?.let { normalizeWhitespace(it.text()) }?.takeIf { it.isNotEmpty() } ?: continue
                    val source = navPoint.childrenByLocal("content").firstOrNull()
                        ?.let { attrByLocal(it, "src").trim() }?.takeIf { it.isNotEmpty() } ?: continue
                    val resolved = resolveZipReference(path, source) ?: continue
                    titles.putIfAbsent(resolved, label)
                }
            } catch (e: Exception) {
                warnings.add("Could not read EPUB NCX navigation '${item.href}': ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    private fun parseMetadata(metadataElement: Element?, fileName: String, warnings: MutableList<String>): FormatMetadata {
        val children = metadataElement?.children().orEmpty()
        fun elements(name: String): List<Element> = children.filter { localName(it) == name }
        fun firstText(name: String): String? = elements(name).firstOrNull()
            ?.let { normalizeWhitespace(it.text()) }?.takeIf { it.isNotEmpty() }

        val title = titleOrFallback(firstText("title"), fileName, warnings, "EPUB")
        val creators = elements("creator").map { normalizeWhitespace(it.text()) }.filter { it.isNotEmpty() }
        val descriptionElement = elements("description").firstOrNull()
        val description = descriptionElement?.let { descriptionToPlain(it) }.orEmpty()
        val genres = elements("subject").map { normalizeWhitespace(it.text()) }
            .filter { it.isNotEmpty() }.distinct()
        val language = firstText("language")?.substringBefore(';')?.trim()?.takeIf { it.isNotEmpty() }
        val publisher = firstText("publisher")
        val dateElements = elements("date")
        val date = dateElements.firstOrNull {
            attrByLocal(it, "event").equals("publication", ignoreCase = true)
        }?.text() ?: dateElements.firstOrNull()?.text()
        val year = parseYear(date)
        val isbn = extractIsbn(elements("identifier"))

        val metas = elements("meta")
        fun metaByName(name: String): Element? = metas.firstOrNull {
            attrByLocal(it, "name").equals(name, ignoreCase = true)
        }
        fun metaPropertyName(meta: Element): String =
            attrByLocal(meta, "property").substringAfterLast(':').lowercase(Locale.ROOT)

        val belongs = metas.firstOrNull { metaPropertyName(it) == "belongs-to-collection" }
        val calibreSeries = metaByName("calibre:series")?.let { attrByLocal(it, "content").trim() }
            ?.takeIf { it.isNotEmpty() }
        val series = calibreSeries ?: belongs?.let { normalizeWhitespace(it.text()) }?.takeIf { it.isNotEmpty() }
        val calibreIndex = metaByName("calibre:series_index")?.let { attrByLocal(it, "content") }
        val groupPosition = belongs?.let { collection ->
            val collectionId = collection.id().trim()
            if (collectionId.isEmpty()) null else metas.firstOrNull {
                attrByLocal(it, "refines") == "#$collectionId" && metaPropertyName(it) == "group-position"
            }?.text()
        } ?: metas.firstOrNull { metaPropertyName(it) == "group-position" }?.text()
        val seriesIndex = parseFloatValue(calibreIndex ?: groupPosition)

        return FormatMetadata(
            title = title,
            author = creators.joinToString(", "),
            description = description,
            genres = genres,
            series = series,
            seriesIndex = seriesIndex,
            language = language,
            publisher = publisher,
            year = year,
            isbn = isbn
        )
    }

    private fun descriptionToPlain(element: Element): String {
        val raw = if (element.children().isEmpty()) element.wholeText() else element.html()
        if (raw.isBlank()) return ""
        // dc:description often contains escaped HTML markup; show readable text, not tags.
        return normalizeWhitespace(Jsoup.parseBodyFragment(raw).text())
    }

    private fun extractIsbn(identifiers: List<Element>): String? {
        fun clean(raw: String): String {
            var value = normalizeWhitespace(raw)
            value = value.replace(Regex("^urn:isbn:", RegexOption.IGNORE_CASE), "")
            value = value.replace(Regex("^ISBN(?:-1[03])?:?\\s*", RegexOption.IGNORE_CASE), "")
            return value.trim()
        }
        fun looksLikeIsbn(value: String): Boolean {
            val compact = value.uppercase(Locale.ROOT).replace(Regex("[\\s-]"), "")
            return Regex("^(?:97[89])?\\d{9}[\\dX]$").matches(compact)
        }

        identifiers.firstOrNull { attrByLocal(it, "scheme").equals("isbn", ignoreCase = true) }
            ?.let { clean(it.text()) }?.takeIf { it.isNotEmpty() }?.let { return it }
        for (identifier in identifiers) {
            val raw = identifier.text()
            if (identifier.id().contains("isbn", ignoreCase = true) || raw.contains("isbn", ignoreCase = true)) {
                val cleaned = clean(raw)
                if (cleaned.isNotEmpty() && looksLikeIsbn(cleaned)) return cleaned
            }
        }
        for (identifier in identifiers) {
            val cleaned = clean(identifier.text())
            if (looksLikeIsbn(cleaned)) return cleaned
        }
        return null
    }
}
