package com.booknest.app.tts

import com.booknest.app.domain.model.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class TtsPauseSettingsTest {
    @Test
    fun `app settings start with no extra paragraph pause`() {
        assertEquals(0, AppSettings().ttsParagraphPauseMs)
    }

    @Test
    fun `starting a book carries the paragraph pause into tts state`() {
        TtsController.resetBook(
            bookId = "pause-book",
            title = "Title",
            author = "Author",
            coverPath = null,
            paragraphs = 5,
            index = 0,
            speed = 1f,
            pitch = 1f,
            paragraphPauseMs = 350
        )
        assertEquals(350, TtsController.state.value.paragraphPauseMs)
    }
}
