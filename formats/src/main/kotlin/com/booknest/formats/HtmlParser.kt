package com.booknest.formats

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

internal object HtmlParser {
    private val REMOTE_SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.\\-]*:")

    fun parse(file: File): ParsedBook {
        val warnings = ArrayList<String>()
        val bytes = readFileBytes(file, Limits.MAX_MARKUP_BYTES, "HTML file")
        if (bytes.isEmpty()) throw BookFormatException("HTML file '${file.name}' is empty")
        val text = decodeMarkupBytes(
            bytes,
            "HTML file '${file.name}'",
            allowHtmlMeta = true,
            strict = false
        )
        val document = Jsoup.parse(text, "")
        val media = MediaStore(warnings)
        var imageCount = 0
        val sink: (Element) -> ContentBlock? = { image ->
            val source = attrByLocal(image, "src").ifBlank { attrByLocal(image, "href") }
            val loaded = loadLocalImage(file, source, warnings)
            if (loaded == null) {
                null
            } else {
                val key = "html_0_$imageCount"
                if (media.add(key, loaded)) {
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

        val body = document.body() ?: document
        val blocks = MarkupBlockConverter(sink).convert(body).toMutableList()
        if (blocks.isEmpty()) {
            throw BookFormatException("HTML file '${file.name}' contains no readable content")
        }
        val documentTitle = normalizeWhitespace(document.head()?.selectFirst("title")?.text().orEmpty())
        // Document metadata comes from <title>; the file name is the specified fallback.
        val metadataTitle = titleOrFallback(documentTitle, file.name, warnings, "HTML")

        return ParsedBook(
            format = BookFormat.HTML,
            metadata = FormatMetadata(title = metadataTitle),
            chapters = listOf(FormatChapter(metadataTitle, blocks)),
            media = media.media,
            warnings = warnings
        )
    }

    /**
     * Reads an image only when it is a local relative file inside the HTML file's own
     * directory. HTTP(S), protocol-relative and data/file URLs are never opened.
     */
    private fun loadLocalImage(file: File, source: String, warnings: MutableList<String>): ByteArray? {
        val reference = source.trim()
        if (reference.isEmpty()) return null
        if (reference.startsWith("//")) {
            warnings.add("Skipped remote image '$reference' (network access is disabled)")
            return null
        }
        if (REMOTE_SCHEME.containsMatchIn(reference)) {
            val scheme = reference.substringBefore(':').lowercase()
            if (scheme == "http" || scheme == "https" || scheme == "ftp") {
                warnings.add("Skipped remote image '$reference' (network access is disabled)")
            }
            return null
        }
        val pathPart = reference.substringBefore('#').substringBefore('?')
        if (pathPart.isEmpty()) return null
        return try {
            val decoded = percentDecode(pathPart).replace('\\', '/')
            if (decoded.isBlank() || decoded.startsWith("/")) return null
            if (Regex("^[A-Za-z]:").containsMatchIn(decoded)) return null

            val baseDirectory: Path = file.absoluteFile.parentFile?.toPath()
                ?: throw BookFormatException("HTML file has no parent directory")
            val baseAbs = baseDirectory.toAbsolutePath().normalize()
            val candidate = baseDirectory.resolve(decoded).normalize().toAbsolutePath()
            if (!candidate.startsWith(baseAbs)) {
                warnings.add("Skipped image '$reference' outside the HTML file's directory")
                return null
            }
            if (!Files.isRegularFile(candidate)) {
                warnings.add("Skipped missing local image '$reference'")
                return null
            }
            // Also check the real path so a symlink cannot point outside the parent directory.
            val baseReal = baseDirectory.toRealPath()
            val real = candidate.toRealPath()
            if (!real.startsWith(baseReal)) {
                warnings.add("Skipped image '$reference' outside the HTML file's directory")
                return null
            }
            if (Files.size(real) > Limits.MAX_IMAGE_BYTES) {
                warnings.add("Skipped image '$reference': exceeds ${Limits.MAX_IMAGE_BYTES} bytes")
                return null
            }
            val data = Files.newInputStream(real).use { input -> readBounded(input, Limits.MAX_IMAGE_BYTES) }
            if (data == null) {
                warnings.add("Skipped image '$reference': exceeds ${Limits.MAX_IMAGE_BYTES} bytes")
                null
            } else {
                data
            }
        } catch (e: BookFormatException) {
            warnings.add(e.message ?: "Skipped unreadable image '$reference'")
            null
        } catch (e: Exception) {
            warnings.add("Skipped unreadable image '$reference': ${e.message ?: e.javaClass.simpleName}")
            null
        }
    }
}
