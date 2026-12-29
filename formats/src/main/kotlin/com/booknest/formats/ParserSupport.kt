package com.booknest.formats

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.io.StringReader
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.EntityResolver
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler

/** Hard limits used by every parser so malformed or hostile input cannot exhaust memory. */
internal object Limits {
    const val MAX_ZIP_ENTRIES = 10_000
    const val MAX_FB2_BYTES = 32 * 1024 * 1024
    const val MAX_MARKUP_BYTES = 16 * 1024 * 1024
    const val MAX_TEXT_BYTES = 32 * 1024 * 1024
    const val MAX_DOCX_XML_BYTES = 32 * 1024 * 1024
    const val MAX_NAV_BYTES = 4 * 1024 * 1024
    const val MAX_IMAGE_BYTES = 8 * 1024 * 1024
    const val MAX_TOTAL_MEDIA_BYTES = 48 * 1024 * 1024
    const val MAX_TOTAL_TEXT_BYTES = 64 * 1024 * 1024
    const val MAX_MEDIA_COUNT = 512
    const val MAX_NESTING_DEPTH = 256
}

internal fun baseName(fileName: String): String =
    fileName.substringAfterLast('/').substringAfterLast('\\').trim()

/** A display title derived only from a file name (never used as a path). */
internal fun titleFromFileName(fileName: String): String {
    val name = baseName(fileName)
    if (name.isEmpty()) return "Untitled"
    val lower = name.lowercase(Locale.ROOT)
    val stem = when {
        lower.endsWith(".fb2.zip") -> name.dropLast(".fb2.zip".length)
        lower.endsWith(".epub") -> name.dropLast(".epub".length)
        lower.endsWith(".fb2") -> name.dropLast(".fb2".length)
        lower.endsWith(".txt") -> name.dropLast(".txt".length)
        lower.endsWith(".html") -> name.dropLast(".html".length)
        lower.endsWith(".xhtml") -> name.dropLast(".xhtml".length)
        lower.endsWith(".htm") -> name.dropLast(".htm".length)
        lower.endsWith(".docx") -> name.dropLast(".docx".length)
        lower.endsWith(".pdf") -> name.dropLast(".pdf".length)
        '.' in name -> name.substringBeforeLast('.')
        else -> name
    }
    return stem.trim().ifBlank { "Untitled" }
}

internal fun localName(element: Element): String =
    element.tagName().substringAfterLast(':').lowercase(Locale.ROOT)

internal fun attrByLocal(element: Element, name: String): String {
    for (attribute in element.attributes()) {
        if (attribute.key.substringAfterLast(':').equals(name, ignoreCase = true)) return attribute.value
    }
    return ""
}

internal fun childrenByLocal(element: Element, name: String): List<Element> =
    element.children().toList().filter { localName(it) == name.lowercase(Locale.ROOT) }

/** All matching descendants in document order. Only use on bounded (already size-limited) trees. */
internal fun elementsByLocal(root: Element, name: String): List<Element> =
    root.allElements.toList().filter { localName(it) == name.lowercase(Locale.ROOT) }

internal fun idOf(element: Element): String? = element.id().trim().takeIf { it.isNotEmpty() }

internal val HORIZONTAL_SPACE = Regex("[\\s\\p{Zs}]+")

internal fun normalizeWhitespace(raw: String): String =
    raw.replace(HORIZONTAL_SPACE, " ").trim()

/** Cleans inline text; line breaks produced by <br> are kept, blank lines are dropped. */
internal fun cleanInlineText(raw: String): String {
    if (raw.isEmpty()) return ""
    val normalized = raw.replace("\r\n", "\n").replace('\r', '\n').replace('\u2028', '\n')
    return normalized.split('\n')
        .map { normalizeWhitespace(it) }
        .filter { it.isNotEmpty() }
        .joinToString("\n")
}

/** Cleans block text while preserving blank lines between paragraphs (collapsed to one). */
internal fun cleanBlockText(raw: String): String {
    if (raw.isEmpty()) return ""
    val normalized = raw.replace("\r\n", "\n").replace('\r', '\n').replace('\u2028', '\n')
    val lines = normalized.split('\n').map { normalizeWhitespace(it) }
    val out = ArrayList<String>()
    var blankPending = false
    for (line in lines) {
        if (line.isNotEmpty()) {
            if (blankPending && out.isNotEmpty()) out.add("")
            out.add(line)
            blankPending = false
        } else if (out.isNotEmpty()) {
            blankPending = true
        }
    }
    return out.joinToString("\n")
}

internal fun parseFloatValue(raw: String?): Float? {
    val text = raw?.trim()?.replace(',', '.') ?: return null
    if (text.isEmpty()) return null
    return text.toFloatOrNull()?.takeIf { it.isFinite() }
}

internal fun parseYear(raw: String?): Int? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return null
    return Regex("(?<!\\d)(\\d{4})(?!\\d)").find(text)?.groupValues?.get(1)?.toIntOrNull()
}

internal fun parseDateYear(raw: String?): Int? = parseYear(raw)

private data class ByteOrderMark(val charset: Charset, val length: Int)

private fun byteOrderMark(bytes: ByteArray): ByteOrderMark? {
    fun starts(vararg values: Int): Boolean {
        if (bytes.size < values.size) return false
        for (i in values.indices) {
            if ((bytes[i].toInt() and 0xFF) != values[i]) return false
        }
        return true
    }
    // UTF-32LE must be checked before UTF-16LE: its BOM starts with FF FE.
    return when {
        starts(0xFF, 0xFE, 0x00, 0x00) -> ByteOrderMark(charsetOrThrow("UTF-32LE", "UTF-32LE"), 4)
        starts(0x00, 0x00, 0xFE, 0xFF) -> ByteOrderMark(charsetOrThrow("UTF-32BE", "UTF-32BE"), 4)
        starts(0xEF, 0xBB, 0xBF) -> ByteOrderMark(StandardCharsets.UTF_8, 3)
        starts(0xFF, 0xFE) -> ByteOrderMark(StandardCharsets.UTF_16LE, 2)
        starts(0xFE, 0xFF) -> ByteOrderMark(StandardCharsets.UTF_16BE, 2)
        else -> null
    }
}

internal fun isBom(bytes: ByteArray): Boolean = byteOrderMark(bytes) != null

internal fun bomLength(bytes: ByteArray): Int = byteOrderMark(bytes)?.length ?: 0

internal fun charsetOrThrow(name: String, context: String): Charset {
    val cleaned = name.trim().trim('"', '\'')
    return try {
        Charset.forName(cleaned)
    } catch (e: IllegalArgumentException) {
        throw BookFormatException("Unsupported character encoding '$cleaned' in $context", e)
    }
}

private val XML_ENCODING =
    Regex("<\\?xml[^>]*?encoding\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
private val META_CHARSET =
    Regex("<meta\\b[^>]*?charset\\s*=\\s*[\"']?\\s*([A-Za-z0-9._:-]+)", RegexOption.IGNORE_CASE)

/**
 * Decodes markup bytes using a BOM, XML declaration, or HTML meta charset.
 * XML files should pass strict = true so invalid byte sequences become BookFormatException.
 */
internal fun decodeMarkupBytes(
    bytes: ByteArray,
    context: String,
    defaultCharset: Charset = StandardCharsets.UTF_8,
    allowHtmlMeta: Boolean = false,
    strict: Boolean = false
): String {
    val bom = byteOrderMark(bytes)
    val charset: Charset
    val offset: Int
    if (bom != null) {
        charset = bom.charset
        offset = bom.length
    } else {
        var declared: String? = null
        val prefixLength = minOf(bytes.size, 4096)
        if (prefixLength > 0) {
            val prefix = String(bytes, 0, prefixLength, StandardCharsets.ISO_8859_1)
            declared = XML_ENCODING.find(prefix)?.groupValues?.get(1)
            if (declared == null && allowHtmlMeta) declared = META_CHARSET.find(prefix)?.groupValues?.get(1)
        }
        charset = if (declared != null) charsetOrThrow(declared, context) else defaultCharset
        offset = 0
    }
    val decoder = charset.newDecoder()
        .onMalformedInput(if (strict) CodingErrorAction.REPORT else CodingErrorAction.REPLACE)
        .onUnmappableCharacter(if (strict) CodingErrorAction.REPORT else CodingErrorAction.REPLACE)
    val decoded = try {
        decoder.decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset)).toString()
    } catch (e: CharacterCodingException) {
        throw BookFormatException("Invalid ${charset.name()} byte sequence in $context", e)
    }
    return decoded.removePrefix("\uFEFF")
}

/**
 * Strict well-formedness check using the SAX parser available on both Android and the JVM.
 * DTD processing and external entities are disabled;
 * Jsoup (which is lenient) is only invoked for actual content extraction afterwards.
 */
internal fun validateWellFormedXml(xml: String, context: String) {
    try {
        val factory = SAXParserFactory.newInstance()
        factory.isNamespaceAware = false
        factory.isValidating = false
        // Expat on Android and Xerces on the JVM both reject DOCTYPE when this feature is
        // supported. Providers that do not know the feature are still protected by the
        // no-op EntityResolver below.
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        val reader = factory.newSAXParser().xmlReader
        reader.entityResolver = EntityResolver { _, _ -> InputSource(StringReader("")) }
        reader.contentHandler = DefaultHandler()
        reader.parse(InputSource(StringReader(xml)))
    } catch (e: SAXException) {
        throw BookFormatException(
            "Malformed $context XML: ${e.message ?: "not well-formed"}",
            e
        )
    } catch (e: Exception) {
        throw BookFormatException(
            "Malformed $context XML: ${e.message ?: "not well-formed"}",
            e
        )
    }
}

internal fun parseXmlDocument(xml: String, context: String, validate: Boolean = false): Document {
    if (validate) validateWellFormedXml(xml, context)
    return Jsoup.parse(xml, "", Parser.xmlParser())
}

/** Reads a bounded stream; returns null when the limit is exceeded. */
internal fun readBounded(input: InputStream, maxBytes: Int): ByteArray? {
    val out = ByteArrayOutputStream(minOf(maxBytes, 64 * 1024))
    val buffer = ByteArray(16 * 1024)
    var total = 0
    while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        total += read
        if (total > maxBytes) return null
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}

internal fun readFileBytes(file: File, maxBytes: Int, what: String): ByteArray {
    if (!file.isFile) throw BookFormatException("$what does not exist or is not a file: '${file.name}'")
    try {
        if (file.length() > maxBytes) {
            throw BookFormatException("$what '${file.name}' is too large (limit $maxBytes bytes)")
        }
        FileInputStream(file).use { input ->
            return readBounded(input, maxBytes)
                ?: throw BookFormatException("$what '${file.name}' is too large (limit $maxBytes bytes)")
        }
    } catch (e: BookFormatException) {
        throw e
    } catch (e: IOException) {
        throw BookFormatException("Cannot read $what '${file.name}': ${e.message ?: e.javaClass.simpleName}", e)
    } catch (e: SecurityException) {
        throw BookFormatException("Cannot read $what '${file.name}': access denied", e)
    }
}

/** Normalizes a ZIP-style relative path ('/' separated); null if it escapes the root. */
internal fun normalizeZipPath(path: String): String? {
    if (path.isBlank()) return null
    val parts = ArrayList<String>()
    for (part in path.replace('\\', '/').split('/')) {
        when (part) {
            "", "." -> {}
            ".." -> {
                if (parts.isEmpty()) return null
                parts.removeAt(parts.lastIndex)
            }
            else -> parts.add(part)
        }
    }
    return if (parts.isEmpty()) null else parts.joinToString("/")
}

/**
 * Opens a ZIP archive even when legacy tools saved non-UTF-8 entry names without the
 * UTF-8 flag. JDK 17 and Android reject such headers with "invalid CEN header", so retry
 * with legacy single-byte encodings used by Russian/DOS Windows archivers. UTF-8 archives
 * keep using the default constructor.
 */
internal fun openZipFile(file: File): ZipFile {
    var firstError: Exception? = null

    fun attempt(charset: Charset?): ZipFile? {
        val zip = try {
            if (charset == null) ZipFile(file) else ZipFile(file, charset)
        } catch (e: Exception) {
            if (firstError == null) firstError = e
            return null
        }
        try {
            // Android defers malformed-name failures until entries() is iterated.
            val enumeration = zip.entries()
            while (enumeration.hasMoreElements()) enumeration.nextElement()
            return zip
        } catch (e: Exception) {
            if (firstError == null) firstError = e
            runCatching { zip.close() }
            return null
        }
    }

    attempt(null)?.let { return it }
    for (charsetName in listOf("IBM866", "IBM437", "ISO-8859-1")) {
        val charset = runCatching { Charset.forName(charsetName) }.getOrNull() ?: continue
        attempt(charset)?.let { return it }
    }
    throw firstError ?: IOException("Cannot open ZIP archive '${file.name}'")
}

private fun hexValue(c: Char): Int = when (c) {
    in '0'..'9' -> c - '0'
    in 'a'..'f' -> c - 'a' + 10
    in 'A'..'F' -> c - 'A' + 10
    else -> -1
}

/** Percent-decodes a path IRI without treating '+' as a space. */
internal fun percentDecode(raw: String): String {
    if ('%' !in raw) return raw
    val out = ByteArrayOutputStream(raw.length)
    var i = 0
    while (i < raw.length) {
        val c = raw[i]
        if (c == '%' && i + 2 < raw.length) {
            val hi = hexValue(raw[i + 1])
            val lo = hexValue(raw[i + 2])
            if (hi >= 0 && lo >= 0) {
                out.write(hi * 16 + lo)
                i += 3
                continue
            }
        }
        out.write(c.toString().toByteArray(StandardCharsets.UTF_8))
        i++
    }
    return out.toString(StandardCharsets.UTF_8.name())
}

/**
 * Resolves an href inside a ZIP without ever fetching a URL. Returns a normalized ZIP path
 * relative to the archive root, or null for external references, fragments, or escaping paths.
 */
internal fun resolveZipReference(baseZipPath: String, reference: String): String? {
    val ref = reference.trim()
    if (ref.isEmpty() || ref.startsWith("#") || ref.startsWith("//")) return null
    if (Regex("^[A-Za-z][A-Za-z0-9+.\\-]*:").containsMatchIn(ref)) return null
    val pathPart = ref.substringBefore('#').substringBefore('?')
    if (pathPart.isEmpty()) return null
    val decoded = percentDecode(pathPart).replace('\\', '/')
    val baseDir = baseZipPath.substringBeforeLast('/', "")
    val combined = when {
        decoded.startsWith("/") -> decoded.trimStart('/')
        baseDir.isEmpty() -> decoded
        else -> "$baseDir/$decoded"
    }
    return normalizeZipPath(combined)
}

/**
 * Read-only view over a ZIP opened directly from disk (no extraction, no zip-slip risk).
 * All reads are bounded. Callers decide whether an oversized optional asset is skipped.
 */
internal class ZipArchive private constructor(
    private val zip: ZipFile,
    val description: String,
    private val entries: Map<String, ZipEntry>
) : Closeable {
    val entryCount: Int get() = entries.size

    fun find(path: String): ZipEntry? = entries[path]

    fun findIgnoreCase(path: String): ZipEntry? =
        entries[path] ?: entries.entries.firstOrNull { it.key.equals(path, ignoreCase = true) }?.value

    /** Normalized path/entry pairs in archive order. */
    fun allEntries(): List<Pair<String, ZipEntry>> = entries.map { it.key to it.value }

    fun read(entry: ZipEntry, maxBytes: Int, what: String): ByteArray {
        if (entry.size > maxBytes) {
            throw BookFormatException("$what in $description is too large (limit $maxBytes bytes)")
        }
        try {
            zip.getInputStream(entry).use { input ->
                val bytes = readBounded(input, maxBytes)
                    ?: throw BookFormatException("$what in $description is too large (limit $maxBytes bytes)")
                return bytes
            }
        } catch (e: BookFormatException) {
            throw e
        } catch (e: IOException) {
            throw BookFormatException(
                "Failed to read $what from $description: ${e.message ?: e.javaClass.simpleName}",
                e
            )
        } catch (e: SecurityException) {
            throw BookFormatException("Failed to read $what from $description: access denied", e)
        }
    }

    fun read(path: String, maxBytes: Int, what: String): ByteArray? {
        val entry = entries[path] ?: return null
        return read(entry, maxBytes, what)
    }

    fun readOptional(entry: ZipEntry?, maxBytes: Int, what: String, warnings: MutableList<String>): ByteArray? {
        if (entry == null) return null
        return try {
            read(entry, maxBytes, what)
        } catch (e: BookFormatException) {
            warnings += (e.message ?: "Skipped $what")
            null
        }
    }

    override fun close() {
        zip.close()
    }

    companion object {
        fun open(file: File, description: String): ZipArchive {
            val zip = try {
                 openZipFile(file)
            } catch (e: IOException) {
                throw BookFormatException("$description is not a valid ZIP archive: ${e.message ?: "cannot open"}", e)
            } catch (e: SecurityException) {
                throw BookFormatException("Cannot open $description: access denied", e)
            }
            try {
                val entries = LinkedHashMap<String, ZipEntry>()
                val enumeration = zip.entries()
                var count = 0
                while (enumeration.hasMoreElements()) {
                    count++
                    if (count > Limits.MAX_ZIP_ENTRIES) {
                        throw BookFormatException(
                            "$description contains too many ZIP entries (limit ${Limits.MAX_ZIP_ENTRIES})"
                        )
                    }
                    val entry = enumeration.nextElement()
                    if (entry.isDirectory) continue
                    val normalized = normalizeZipPath(entry.name) ?: continue
                    entries.putIfAbsent(normalized, entry)
                }
                return ZipArchive(zip, description, entries)
            } catch (e: Throwable) {
                try {
                    zip.close()
                } catch (_: Exception) {
                }
                if (e is BookFormatException) throw e
                if (e is IOException) {
                    throw BookFormatException("Failed to inspect $description: ${e.message ?: e.javaClass.simpleName}", e)
                }
                throw e
            }
        }
    }
}

/** Adds images with per-image, total-size and count caps; skipped images become warnings. */
internal class MediaStore(private val warnings: MutableList<String>) {
    private val data = LinkedHashMap<String, ByteArray>()
    private var totalBytes = 0

    val media: Map<String, ByteArray> get() = data

    fun add(key: String, bytes: ByteArray, description: String = key): Boolean {
        if (data.containsKey(key)) return true
        if (bytes.isEmpty()) {
            warnings += "Skipped empty image: $description"
            return false
        }
        if (bytes.size > Limits.MAX_IMAGE_BYTES) {
            warnings += "Skipped image '$description': exceeds ${Limits.MAX_IMAGE_BYTES} bytes"
            return false
        }
        if (data.size >= Limits.MAX_MEDIA_COUNT) {
            warnings += "Skipped image '$description': image count limit reached"
            return false
        }
        if (totalBytes + bytes.size > Limits.MAX_TOTAL_MEDIA_BYTES) {
            warnings += "Skipped image '$description': total image size limit reached"
            return false
        }
        data[key] = bytes
        totalBytes += bytes.size
        return true
    }
}

internal fun decodeBase64Image(text: String, expectedMaxBytes: Int = Limits.MAX_IMAGE_BYTES): ByteArray? {
    val compact = StringBuilder(text.length)
    for (c in text) if (!c.isWhitespace()) compact.append(c)
    // Reject before decoding when the payload obviously exceeds the per-image cap.
    val maxEncoded = ((expectedMaxBytes + 2) / 3) * 4 + 4
    if (compact.length > maxEncoded) return null
    return try {
        val decoded = Base64.getDecoder().decode(compact.toString())
        if (decoded.isEmpty() || decoded.size > expectedMaxBytes) null else decoded
    } catch (_: IllegalArgumentException) {
        null
    }
}

internal fun imageExtension(mediaType: String?, nameOrPath: String?): String? {
    val type = mediaType?.trim()?.substringBefore(';')?.lowercase(Locale.ROOT)
    val byType = when (type) {
        "image/jpeg", "image/jpg", "image/pjpeg" -> "jpg"
        "image/png" -> "png"
        "image/gif" -> "gif"
        "image/webp" -> "webp"
        "image/bmp", "image/x-ms-bmp" -> "bmp"
        "image/svg+xml" -> "svg"
        "image/tiff" -> "tiff"
        "image/avif" -> "avif"
        else -> null
    }
    if (byType != null) return byType
    val name = nameOrPath?.trim()?.substringAfterLast('/')?.substringAfterLast('\\').orEmpty()
    val extension = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
    return extension.takeIf { it.matches(Regex("[a-z0-9]{1,5}")) }
}

/** Builds an exception-safe title fallback. */
internal fun titleOrFallback(rawTitle: String?, fileName: String, warnings: MutableList<String>, context: String): String {
    val title = normalizeWhitespace(rawTitle.orEmpty())
    if (title.isNotBlank()) return title
    warnings += "$context title metadata is missing; using the file name"
    return titleFromFileName(fileName)
}
