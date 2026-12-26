package com.booknest.formats

import java.io.File
import java.io.FileInputStream
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.zip.ZipFile

/** Content-signature detection. Every failure is deliberately treated as "not recognized". */
internal object FormatDetector {
    private val HEAD_BYTES = 4096
    private val FICTION_BOOK = Regex("<\\s*(?:[A-Za-z_][\\w.-]*:)?FictionBook[\\s>]", RegexOption.IGNORE_CASE)
    private val HTML_ROOT = Regex("<\\s*(?:!doctype\\s+html|html[\\s>])", RegexOption.IGNORE_CASE)

    fun detectByContent(file: File): BookFormat {
        return try {
            if (!file.isFile) return BookFormat.UNKNOWN
            val head = FileInputStream(file).use { input ->
                val buffer = ByteArray(HEAD_BYTES)
                var total = 0
                while (total < buffer.size) {
                    val read = input.read(buffer, total, buffer.size - total)
                    if (read < 0) break
                    total += read
                }
                buffer.copyOf(total)
            }
            if (head.isEmpty()) return BookFormat.UNKNOWN
            if (isPdf(head)) return BookFormat.PDF
            if (isZip(head)) return inspectZip(file)
            val prefix = String(head, StandardCharsets.ISO_8859_1).removePrefix("\u00EF\u00BB\u00BF")
            if (FICTION_BOOK.containsMatchIn(prefix)) return BookFormat.FB2
            if (HTML_ROOT.containsMatchIn(prefix)) return BookFormat.HTML
            BookFormat.UNKNOWN
        } catch (_: Exception) {
            BookFormat.UNKNOWN
        } catch (_: StackOverflowError) {
            BookFormat.UNKNOWN
        }
    }

    private fun isPdf(head: ByteArray): Boolean {
        val limit = minOf(head.size, 1024)
        val text = String(head, 0, limit, StandardCharsets.ISO_8859_1)
        return text.contains("%PDF-")
    }

    private fun isZip(head: ByteArray): Boolean {
        if (head.size < 4) return false
        val b0 = head[0].toInt() and 0xFF
        val b1 = head[1].toInt() and 0xFF
        val b2 = head[2].toInt() and 0xFF
        val b3 = head[3].toInt() and 0xFF
        if (b0 != 0x50 || b1 != 0x4B) return false
        // Local file header, empty archive, or spanned archive marker.
        return (b2 == 0x03 && b3 == 0x04) || (b2 == 0x05 && b3 == 0x06) || (b2 == 0x07 && b3 == 0x08)
    }

    private fun inspectZip(file: File): BookFormat {
        try {
            ZipFile(file).use { zip ->
                var hasDocxPart = false
                var hasFb2 = false
                var hasContainer = false
                var hasOpf = false
                var mimetype: String? = null
                val enumeration = zip.entries()
                var count = 0
                while (enumeration.hasMoreElements()) {
                    val entry = enumeration.nextElement()
                    count++
                    if (count > Limits.MAX_ZIP_ENTRIES) break
                    if (entry.isDirectory) continue
                    val normalized = normalizeZipPath(entry.name) ?: continue
                    val lower = normalized.lowercase(Locale.ROOT)
                    when {
                        lower == "mimetype" && mimetype == null -> {
                            mimetype = try {
                                zip.getInputStream(entry).use { input ->
                                    val raw = readBounded(input, 128) ?: ByteArray(0)
                                    String(raw, StandardCharsets.ISO_8859_1).trim().trim('\u0000')
                                }
                            } catch (_: Exception) {
                                null
                            }
                        }
                        lower == "word/document.xml" -> hasDocxPart = true
                        lower == "meta-inf/container.xml" -> hasContainer = true
                        lower.endsWith(".fb2") -> hasFb2 = true
                        lower.endsWith(".opf") -> hasOpf = true
                    }
                }
                if (mimetype == "application/epub+zip") return BookFormat.EPUB
                if (hasDocxPart) return BookFormat.DOCX
                if (hasFb2) return BookFormat.FB2_ZIP
                if (hasContainer && hasOpf) return BookFormat.EPUB
            }
        } catch (_: Exception) {
            // Truncated or otherwise unreadable ZIP: let the extension fallback decide.
        }
        return BookFormat.UNKNOWN
    }
}
