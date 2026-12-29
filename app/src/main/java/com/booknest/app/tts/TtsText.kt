package com.booknest.app.tts

import java.util.Locale

/**
 * Text preparation for the speech engine only. The reader, the TTS list and the library keep
 * the author's original text; this object just returns what should be sent to TextToSpeech.
 *
 * Google TTS treats a word followed by a period as an abbreviation: for example "Пол." is
 * spoken as "половина". Sentence-ending periods after ordinary words are therefore removed at
 * the end of a paragraph or replaced by a comma inside it. Periods that belong to initials and
 * known abbreviations are kept. A paragraph made of one word receives a terminal comma so an
 * engine never gets a bare fragment, and paragraphs with no letters or digits (ellipses,
 * asterisks, dashes, emoticons) are not sent to the engine at all.
 */
object TtsText {
    private val CLOSERS = setOf('»', '”', '›', '"', ')', ']', '}')
    private val TERMINAL_PUNCTUATION = setOf('.', '!', '?', '…', ';', ':', ',', '—', '–', '-')

    /**
     * Unambiguous abbreviations whose final period must stay so the engine can expand them.
     * Deliberately excludes words that are common ordinary words too ("пол", "им"):
     * treating those as abbreviations is exactly the defect this class fixes. A single-letter
     * token (an initial, "г.", "с." and the like) is protected separately; "рис" is handled
     * contextually because "рис" (rice) is also an ordinary word.
     */
    private val ABBREVIATIONS = setOf(
        // Russian
        "ул", "пр", "пер", "пл", "наб", "бул", "стр", "ст", "кв", "комн", "эт",
        "руб", "коп", "тыс", "млн", "млрд", "чел", "проф", "акад", "доц", "см", "ср",
        "др", "мин", "сек", "мес", "табл", "гл", "разд", "пп", "абз", "прим", "ред",
        "сост", "изд", "англ", "нем", "франц", "лат", "напр", "гос", "обл", "шт", "экз",
        "кг", "гр", "км", "мм", "мл", "ед", "изм", "вкл", "искл", "прибл", "тел", "факс",
        "моб", "инд", "корп", "каб", "уч", "зав", "зам", "ген", "дир", "пред", "чл",
        "деп", "обр", "спец", "мун", "адм", "р-н", "пос", "дер", "гг", "вв",
        "пн", "вт", "чт", "пт", "сб", "вс",
        "янв", "фев", "мар", "апр", "июн", "июл", "авг", "сен", "окт", "ноя", "дек",
        "г-н", "г-жа", "д-р",
        // English titles and shorthand
        "mr", "mrs", "ms", "dr", "prof", "st", "vs", "etc", "eg", "ie", "jr", "sr",
        "inc", "ltd", "corp", "vol"
    )

    /** "рис." is a figure reference only before a number/lowercase label, not at a sentence end. */
    private const val CONTEXT_ABBREVIATION = "рис"
    private val WORD_TOKEN = Regex("[\\p{L}\\p{N}]+(?:[-'’][\\p{L}\\p{N}]+)*")

    fun hasSpeakableContent(raw: String): Boolean = raw.any { it.isLetterOrDigit() }

    /**
     * A one-word trailing-off fragment such as "— Алле…". Some voices drop these queued
     * utterances, so the reader keeps them out of the lookahead queue and speaks them with a
     * fresh request. The check runs on the original text (prepare adds a protective comma).
     */
    fun isSingleWordWithEllipsis(raw: String): Boolean {
        val collapsed = collapseWhitespace(raw)
        if (collapsed.isEmpty() || WORD_TOKEN.findAll(collapsed).count() != 1) return false
        var last = collapsed.length - 1
        while (last >= 0 && collapsed[last] in CLOSERS) last -= 1
        if (last < 0) return false
        return collapsed[last] == '…' ||
            (collapsed[last] == '.' && last > 0 && collapsed[last - 1] == '.')
    }

    /**
     * @return text to pass to [android.speech.tts.TextToSpeech.speak], or an empty string when
     * the paragraph is decorative/empty and must be skipped.
     */
    fun prepare(raw: String): String {
        val collapsed = collapseWhitespace(raw)
        if (collapsed.isEmpty() || collapsed.none { it.isLetterOrDigit() }) return ""
        val normalized = normalizeSentencePeriods(collapsed).trim()
        if (normalized.isEmpty() || normalized.none { it.isLetterOrDigit() }) return ""
        return ensureTerminalPunctuation(normalized)
    }

    private fun collapseWhitespace(raw: String): String {
        val out = StringBuilder(raw.length)
        var pendingSpace = false
        for (ch in raw) {
            // Invisible format characters (ZWSP, ZWNJ, BOM) sometimes arrive from FB2/EPUB and
            // break tokenization; they carry no speech.
            if (ch == '\u200B' || ch == '\u200C' || ch == '\u200D' || ch == '\uFEFF') continue
            if (Character.isWhitespace(ch) || Character.isSpaceChar(ch)) {
                if (out.isNotEmpty()) pendingSpace = true
                continue
            }
            if (pendingSpace) {
                out.append(' ')
                pendingSpace = false
            }
            out.append(ch)
        }
        return out.toString()
    }

    private fun normalizeSentencePeriods(text: String): String {
        val out = StringBuilder(text.length)
        for (i in text.indices) {
            val ch = text[i]
            if (ch != '.') {
                out.append(ch)
                continue
            }
            val previous = text.getOrNull(i - 1)
            val next = text.getOrNull(i + 1)
            // Ellipses, two-dot forms and decimal/domain dots are not sentence periods.
            if (previous == '.' || next == '.') {
                out.append(ch)
                continue
            }
            if (!isPeriodBoundary(text, i)) {
                out.append(ch)
                continue
            }
            if (previous == null || Character.isWhitespace(previous) || Character.isSpaceChar(previous)) {
                out.append(ch)
                continue
            }
            val token = wordBefore(text, i)
            if (token == null || isProtectedAbbreviation(text, i, token)) {
                out.append(ch)
                continue
            }
            if (isUtteranceEnd(text, i)) {
                // Dropping the period keeps the final word intact; the engine adds its own
                // end-of-utterance fall and cannot expand the token as an abbreviation.
            } else {
                // A comma preserves the sentence pause without re-creating "слово.".
                out.append(',')
            }
        }
        return out.toString()
    }

    private fun isPeriodBoundary(text: String, index: Int): Boolean {
        val next = text.getOrNull(index + 1) ?: return true
        return Character.isWhitespace(next) || Character.isSpaceChar(next) || next in CLOSERS
    }

    private fun isUtteranceEnd(text: String, index: Int): Boolean {
        var i = index + 1
        while (i < text.length) {
            val ch = text[i]
            if (ch in CLOSERS || Character.isWhitespace(ch) || Character.isSpaceChar(ch)) {
                i += 1
            } else {
                return false
            }
        }
        return true
    }

    /** Text of the word immediately before [periodIndex], ignoring closing quotes/brackets. */
    private fun wordBefore(text: String, periodIndex: Int): String? {
        var end = periodIndex - 1
        while (end >= 0 && text[end] in CLOSERS) end -= 1
        if (end < 0) return null
        var start = end
        while (start >= 0 && isWordChar(text[start])) start -= 1
        if (start == end) return null
        return text.substring(start + 1, end + 1)
    }

    private fun isWordChar(ch: Char): Boolean =
        ch.isLetterOrDigit() || ch == '.' || ch == '\'' || ch == '’' || ch == '-'

    private fun isProtectedAbbreviation(text: String, periodIndex: Int, token: String): Boolean {
        if (token.length == 1) return true // initial, one-letter word, "г.", "с.", digit
        if ('.' in token) return true // "т.е", "т.д", "1.6", "site.com"
        val lower = token.lowercase(Locale.ROOT)
        if (lower in ABBREVIATIONS) return true
        if (lower == CONTEXT_ABBREVIATION) {
            var i = periodIndex + 1
            while (i < text.length && (Character.isWhitespace(text[i]) || Character.isSpaceChar(text[i]))) i += 1
            val next = text.getOrNull(i) ?: return false
            return next.isDigit() || next.isLowerCase()
        }
        return false
    }

    /**
     * A bare single word (or a single quoted word) is the most fragile input for TTS engines.
     * A comma is not an abbreviation marker, unlike a period, and gives the engine a complete
     * phrase to synthesize. A single-word trailing-off fragment gets a comma after its
     * ellipsis as an extra guard for engines that drop very short utterances.
     */
    private fun ensureTerminalPunctuation(text: String): String {
        if (WORD_TOKEN.findAll(text).count() != 1) return text
        var last = text.length - 1
        while (last >= 0 && text[last] in CLOSERS) last -= 1
        if (last < 0) return text
        val endsWithEllipsis = text[last] == '…' ||
            (text[last] == '.' && last > 0 && text[last - 1] == '.')
        if (endsWithEllipsis) return "$text,"
        if (text[last] in TERMINAL_PUNCTUATION) return text
        return "$text,"
    }
}
