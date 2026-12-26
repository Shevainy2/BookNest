package com.booknest.formats

import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.Locale

internal object TxtParser {
    private val WINDOWS_1251: Charset = Charset.forName("windows-1251")
    private val KOI8_R: Charset = Charset.forName("KOI8-R")

    private val NUMBERED_HEADING = Regex(
        "^(?:глава|часть|том|книга|раздел|chapter|part|book|volume|section)\\s+" +
            "(?:\\d+|[ivxlcdm]+|[а-яё]+|[a-z]+)(?:\\s*[.:)—–-]\\s*(?:\\S.*)?)?$",
        RegexOption.IGNORE_CASE
    )
    private val KEYWORD_HEADING = Regex(
        "^(?:пролог|эпилог|введение|заключение|предисловие|послесловие|" +
            "prologue|epilogue|introduction|conclusion|preface|foreword|afterword)$",
        RegexOption.IGNORE_CASE
    )

    fun parse(file: File): ParsedBook {
        val warnings = ArrayList<String>()
        val bytes = readFileBytes(file, Limits.MAX_TEXT_BYTES, "Text file")
        if (bytes.isEmpty()) throw BookFormatException("Text file '${file.name}' is empty")
        val decoded = decodeText(bytes, file.name, warnings)
        if (hasBinaryControls(decoded)) {
            throw BookFormatException("Text file '${file.name}' contains binary data and is not readable text")
        }
        val text = decoded.replace("\r\n", "\n").replace('\r', '\n').replace("\u000C", "\n\n")
        val paragraphs = splitParagraphs(text)
        if (paragraphs.isEmpty()) throw BookFormatException("Text file '${file.name}' contains no readable text")

        val title = titleFromFileName(file.name)
        val chapters = ArrayList<FormatChapter>()
        var currentTitle: String? = null
        val currentBlocks = ArrayList<ContentBlock>()

        fun flush() {
            if (currentBlocks.isNotEmpty()) {
                chapters.add(FormatChapter(currentTitle ?: title, currentBlocks.toList()))
                currentBlocks.clear()
            }
            currentTitle = null
        }

        for (paragraph in paragraphs) {
            if (isChapterHeading(paragraph)) {
                flush()
                currentTitle = paragraph
                currentBlocks.add(ContentBlock(BlockType.HEADING1, paragraph))
            } else {
                if (currentTitle == null) currentTitle = title
                currentBlocks.add(ContentBlock(BlockType.PARAGRAPH, paragraph))
            }
        }
        flush()
        if (chapters.isEmpty()) throw BookFormatException("Text file '${file.name}' contains no readable text")

        return ParsedBook(
            format = BookFormat.TXT,
            metadata = FormatMetadata(title = title),
            chapters = chapters,
            warnings = warnings
        )
    }

    private fun decodeText(bytes: ByteArray, fileName: String, warnings: MutableList<String>): String {
        val context = "text file '$fileName'"
        if (isBom(bytes)) return decodeMarkupBytes(bytes, context, strict = true)

        val utf8 = strictUtf8OrNull(bytes)
        if (utf8 != null) return utf8.removePrefix("\uFEFF")

        // Not UTF-8. Legacy Russian text is overwhelmingly windows-1251 or KOI8-R;
        // choose by how Russian the decoded result looks (letter frequencies and case).
        val cp1251 = String(bytes, WINDOWS_1251)
        val koi8r = String(bytes, KOI8_R)
        val cpScore = cyrillicScore(cp1251)
        val koiScore = cyrillicScore(koi8r)
        if (cpScore <= 0.0 && koiScore <= 0.0) {
            throw BookFormatException(
                "Unable to determine the text encoding of '$fileName' " +
                    "(not valid UTF-8 and not recognisable windows-1251/KOI8-R Cyrillic text)"
            )
        }
        return if (koiScore > cpScore) {
            warnings.add("Decoded legacy text using KOI8-R (Cyrillic heuristic)")
            koi8r
        } else {
            warnings.add("Decoded legacy text using windows-1251 (Cyrillic heuristic)")
            cp1251
        }
    }

    private fun strictUtf8OrNull(bytes: ByteArray): String? {
        val decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            null
        }
    }

    private fun hasBinaryControls(text: String): Boolean {
        var controls = 0
        for (c in text) {
            if (c == '\u0000') return true
            if (c == '\n' || c == '\r' || c == '\t' || c == '\u000C') continue
            if (Character.isISOControl(c) || c == '\uFFFD') controls++
        }
        return controls > maxOf(3, text.length / 100)
    }

    private fun splitParagraphs(text: String): List<String> {
        val paragraphs = ArrayList<String>()
        val current = StringBuilder()

        fun flush() {
            if (current.isNotEmpty()) {
                val paragraph = normalizeWhitespace(current.toString())
                if (paragraph.isNotEmpty()) paragraphs.add(paragraph)
                current.setLength(0)
            }
        }

        for (line in text.replace('\u00A0', ' ').split('\n')) {
            val trimmed = normalizeWhitespace(line)
            if (trimmed.isEmpty()) {
                flush()
            } else {
                if (current.isNotEmpty()) current.append(' ')
                current.append(trimmed)
            }
        }
        flush()
        return paragraphs
    }

    private fun isChapterHeading(paragraph: String): Boolean {
        val text = paragraph.trim()
        if (text.isEmpty() || text.length > 100 || '\n' in text) return false
        if (NUMBERED_HEADING.matches(text) || KEYWORD_HEADING.matches(text)) return true
        return isShortAllCaps(text)
    }

    private fun isShortAllCaps(text: String): Boolean {
        if (text.length > 80) return false
        val letters = text.filter { it.isLetter() }
        if (letters.length < 2) return false
        if (!letters.all { it.isUpperCase() }) return false
        if (text.split(Regex("\\s+")).count { it.isNotEmpty() } > 8) return false
        return true
    }

    private fun cyrillicScore(text: String): Double {
        val sample = if (text.length > 200_000) {
            text.substring(0, 120_000) + text.substring(text.length - 80_000)
        } else {
            text
        }
        var score = 0.0
        var letters = 0
        for (c in sample) {
            val lower = c.lowercaseChar()
            if (lower in 'а'..'я' || lower == 'ё') {
                letters++
                val frequency = RUSSIAN_LETTER_FREQUENCY[lower] ?: 0.001
                // A wrong single-byte decode typically swaps the case ranges, so
                // lowercase letters are strong evidence for the correct encoding.
                score += if (c.isLowerCase()) frequency * 1.0 else frequency * 0.15
            } else if (c == '\uFFFD') {
                score -= 0.05
            }
        }
        if (letters == 0) return 0.0
        score += commonWordCount(sample) * 0.08
        return score
    }

    private fun commonWordCount(sample: String): Int {
        val lower = sample.lowercase(Locale.ROOT)
        var count = 0
        var i = 0
        while (i < lower.length) {
            while (i < lower.length && !isCyrillic(lower[i])) i++
            val start = i
            while (i < lower.length && isCyrillic(lower[i])) i++
            if (i > start && lower.substring(start, i) in COMMON_RUSSIAN_WORDS) count++
        }
        return count
    }

    private fun isCyrillic(c: Char): Boolean = c in 'а'..'я' || c == 'ё'

    private val COMMON_RUSSIAN_WORDS = setOf(
        "и", "в", "не", "на", "что", "с", "по", "как", "это", "для", "из", "к", "у", "о", "а",
        "он", "она", "они", "был", "была", "были", "его", "её", "ее", "их", "но", "да", "же",
        "ли", "бы", "чтобы", "при", "от", "до", "за", "над", "под", "без", "ты", "вы", "мы", "я",
        "все", "всё", "так", "если", "или", "только", "уже", "меня", "тебя", "себя", "него", "нее",
        "когда", "где", "там", "тут", "очень", "быть", "может", "сказал", "сказала", "этот", "эта",
        "эти", "тот", "та", "те", "который", "которая", "которые", "ещё", "еще", "нет", "ни",
        "есть", "будет", "было", "стал", "стала", "также", "потом", "теперь", "здесь", "потому"
    )

    private val RUSSIAN_LETTER_FREQUENCY: Map<Char, Double> = mapOf(
        'о' to 0.1097, 'е' to 0.0845, 'ё' to 0.0004, 'а' to 0.0801, 'и' to 0.0735,
        'н' to 0.0670, 'т' to 0.0626, 'с' to 0.0547, 'р' to 0.0473, 'в' to 0.0454,
        'л' to 0.0440, 'к' to 0.0349, 'м' to 0.0321, 'д' to 0.0298, 'п' to 0.0281,
        'у' to 0.0262, 'я' to 0.0201, 'ы' to 0.0190, 'ь' to 0.0174, 'г' to 0.0170,
        'з' to 0.0165, 'б' to 0.0159, 'ч' to 0.0144, 'й' to 0.0121, 'х' to 0.0097,
        'ж' to 0.0094, 'ш' to 0.0073, 'ю' to 0.0064, 'ц' to 0.0048, 'щ' to 0.0036,
        'э' to 0.0032, 'ф' to 0.0026, 'ъ' to 0.0004
    )
}
