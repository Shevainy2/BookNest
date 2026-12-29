package com.booknest.app.tts

import com.booknest.formats.BlockType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class TtsParagraph(
    val chapterIndex: Int,
    val blockIndex: Int,
    val text: String,
    val type: BlockType = BlockType.PARAGRAPH
)

data class TtsVoiceInfo(
    val name: String,
    val locale: String
)

data class TtsUiState(
    val bookId: String? = null,
    val bookTitle: String = "",
    val author: String = "",
    val coverPath: String? = null,
    val paragraphIndex: Int = 0,
    val paragraphCount: Int = 0,
    /** Whole-book page containing the current narration paragraph (shown in notification). */
    val readerPage: Int? = null,
    val readerPageTotal: Int? = null,
    val chapterIndex: Int = 0,
    val blockIndex: Int = 0,
    val isPlaying: Boolean = false,
    val isPaused: Boolean = false,
    val isPreparing: Boolean = false,
    val speed: Float = 1f,
    val pitch: Float = 1f,
    val paragraphPauseMs: Int = 0,
    val selectedVoice: String? = null,
    val voices: List<TtsVoiceInfo> = emptyList(),
    val sleepAt: Long? = null,
    /** Originally selected sleep duration; unchanged when movement resets the countdown. */
    val sleepTotalMinutes: Int = 0,
    val error: String? = null,
    /** Monotonic counter incremented only when the last paragraph finishes naturally. */
    val completionToken: Long = 0L
)

object TtsController {
    private val _state = MutableStateFlow(TtsUiState())
    val state: StateFlow<TtsUiState> = _state

    internal fun set(transform: (TtsUiState) -> TtsUiState) {
        _state.value = transform(_state.value)
    }

    internal fun resetBook(
        bookId: String, title: String, author: String, coverPath: String?,
        paragraphs: Int, index: Int, speed: Float, pitch: Float,
        paragraphPauseMs: Int = 0
    ) {
        val previous = _state.value
        _state.value = previous.copy(
            bookId = bookId, bookTitle = title, author = author, coverPath = coverPath,
            paragraphIndex = index, paragraphCount = paragraphs, isPlaying = true,
            isPaused = false, isPreparing = true, speed = speed, pitch = pitch,
            paragraphPauseMs = paragraphPauseMs, error = null,
            chapterIndex = 0, blockIndex = 0, readerPage = null, readerPageTotal = null
        )
    }

    internal fun setReaderPageInfo(bookId: String, page: Int?, total: Int?) {
        val current = _state.value
        if (current.bookId != bookId) return
        if (current.readerPage == page && current.readerPageTotal == total) return
        _state.value = current.copy(readerPage = page, readerPageTotal = total)
    }
}
