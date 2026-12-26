package com.booknest.app.ui.reader

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import com.booknest.app.domain.model.ReaderAnchor
import com.booknest.app.domain.model.AppSettings
import androidx.compose.ui.text.font.FontFamily
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

data class ReaderPendingSeek(val bookId: String, val anchor: ReaderAnchor)

/**
 * A one-shot request for the reader to position itself at [anchor] when it becomes visible.
 * Used when narration reaches the end of a book: TTS sits on top of the reader in the back
 * stack, so it cannot directly change the reader's pager state.
 */
object ReaderNavigationRequests {
    private val _pending = MutableStateFlow<ReaderPendingSeek?>(null)
    val pending: StateFlow<ReaderPendingSeek?> = _pending

    fun request(bookId: String, anchor: ReaderAnchor) {
        _pending.value = ReaderPendingSeek(bookId, anchor)
    }

    fun consume(request: ReaderPendingSeek) {
        if (_pending.value == request) _pending.value = null
    }
}

/**
 * Last reader text-viewport dimensions (pixels, already excluding insets/margins/bars).
 * The TTS screen uses the same geometry to report the page that corresponds to the
 * paragraph being spoken.
 */
object ReaderViewport {
    @Volatile var contentWidthPx: Int = 0
    @Volatile var contentHeightPx: Int = 0
}

fun readerLayoutSignature(
    bookId: String, settings: AppSettings, family: FontFamily, widthPx: Int, heightPx: Int
): String = "$bookId|${settings.reader}|${settings.customFonts}|$widthPx|$heightPx|${family.hashCode()}"

/**
 * Whole-book page counts per chapter for each layout signature. The reader fills this
 * progressively in the background (current chapter first, then adjacent ones, then the rest),
 * allowing true whole-book numbering ("Страница 123 из 456") without blocking opening.
 */
object ReaderPageCountStore {
    private val _counts = MutableStateFlow<Map<String, Map<Int, Int>>>(emptyMap())
    val counts: StateFlow<Map<String, Map<Int, Int>>> = _counts
    private var prefs: SharedPreferences? = null
    private const val PREFS_NAME = "reader_page_counts"

    /** Loads counts saved by previous runs, so huge books are not re-paginated from zero. */
    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = p
        if (p.all.size > 20000) {
            p.edit().clear().apply()
            return
        }
        val loaded = mutableMapOf<String, MutableMap<Int, Int>>()
        for ((storedKey, value) in p.all) {
            if (value !is Int) continue
            val separator = storedKey.lastIndexOf('#')
            if (separator <= 0) continue
            val chapter = storedKey.substring(separator + 1).toIntOrNull() ?: continue
            val signature = runCatching {
                String(Base64.decode(storedKey.substring(0, separator), Base64.NO_WRAP), Charsets.UTF_8)
            }.getOrNull() ?: continue
            loaded.getOrPut(signature) { mutableMapOf() }[chapter] = value
        }
        if (loaded.isNotEmpty()) {
            _counts.update { current ->
                val merged = loaded.mapValues { it.value.toMutableMap() }.toMutableMap()
                current.forEach { (signature, values) -> merged.getOrPut(signature) { mutableMapOf() }.putAll(values) }
                merged
            }
        }
    }

    fun put(key: String, chapterIndex: Int, count: Int) {
        _counts.update { all ->
            val current = all[key].orEmpty()
            if (current[chapterIndex] == count) all
            else all + (key to (current + (chapterIndex to count)))
        }
        prefs?.edit()?.putInt(storedKey(key, chapterIndex), count)?.apply()
    }

    fun reset(key: String) {
        _counts.update { if (it.containsKey(key)) it - key else it }
        prefs?.let { p ->
            val prefix = encodedPrefix(key) + "#"
            val editor = p.edit()
            p.all.keys.filter { it.startsWith(prefix) }.forEach { editor.remove(it) }
            editor.apply()
        }
    }

    private fun encodedPrefix(key: String): String =
        Base64.encodeToString(key.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

    private fun storedKey(key: String, chapterIndex: Int): String = encodedPrefix(key) + "#" + chapterIndex
}
