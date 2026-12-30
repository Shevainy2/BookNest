package com.booknest.app.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TtsTextTest {
    @Test
    fun `period after an ordinary single word becomes a comma`() {
        assertEquals("Пол,", TtsText.prepare("Пол."))
    }

    @Test
    fun `period at the end of a multi-word paragraph is removed`() {
        assertEquals("Он вошёл в Пол", TtsText.prepare("Он вошёл в Пол."))
        assertEquals("Обычное предложение без сокращений", TtsText.prepare("Обычное предложение без сокращений."))
    }

    @Test
    fun `mid paragraph sentence period becomes a pause`() {
        assertEquals(
            "Он вошёл в Пол, И улыбнулся",
            TtsText.prepare("Он вошёл в Пол. И улыбнулся.")
        )
        assertEquals(
            "Он вошёл в Пол, И улыбнулся, Потом сел",
            TtsText.prepare("Он вошёл в Пол. И улыбнулся. Потом сел.")
        )
    }

    @Test
    fun `ellipsis and decimal dots are preserved`() {
        assertEquals("Он пришёл...", TtsText.prepare("Он пришёл..."))
        assertEquals("Он пришёл…", TtsText.prepare("Он пришёл…"))
        assertEquals("1.6.7", TtsText.prepare("1.6.7"))
        assertEquals("А. С. Пушкин", TtsText.prepare("А. С. Пушкин."))
    }

    @Test
    fun `known abbreviations and initials keep their dots`() {
        assertEquals("и т.д.", TtsText.prepare("и т.д."))
        assertEquals("т.е. это тест", TtsText.prepare("т.е. это тест"))
        assertEquals("в г. Москва", TtsText.prepare("в г. Москва."))
        assertEquals("ул. Ленина", TtsText.prepare("ул. Ленина."))
        assertEquals("Цена 100 руб.", TtsText.prepare("Цена 100 руб."))
        assertEquals("рис. 1", TtsText.prepare("рис. 1"))
        assertEquals("Я люблю рис", TtsText.prepare("Я люблю рис."))
    }

    @Test
    fun `single word paragraphs receive terminal punctuation`() {
        assertEquals("Нет,", TtsText.prepare("Нет"))
        assertEquals("Да,", TtsText.prepare("Да."))
        assertEquals("Готово,", TtsText.prepare("Готово."))
        assertEquals("Интерлюдия,", TtsText.prepare("Интерлюдия"))
        assertEquals("«Буду»,", TtsText.prepare("«Буду»"))
        assertEquals("Стоп!", TtsText.prepare("Стоп!"))
        assertEquals("Ладно…,", TtsText.prepare("Ладно…"))
        assertEquals("Запрещается:", TtsText.prepare("Запрещается:"))
    }

    @Test
    fun `single word trailing off fragments get a protective comma`() {
        assertEquals("— Алле…,", TtsText.prepare("— Алле…"))
        assertEquals("«Да…»,", TtsText.prepare("«Да…»"))
        assertEquals("Алле...,", TtsText.prepare("Алле..."))
        assertEquals("Он пришёл…", TtsText.prepare("Он пришёл…"))
        assertEquals("Стоп!", TtsText.prepare("Стоп!"))
        assertTrue(TtsText.isSingleWordWithEllipsis("— Алле…"))
        assertTrue(TtsText.isSingleWordWithEllipsis("Алле..."))
        assertFalse(TtsText.isSingleWordWithEllipsis("Он пришёл…"))
        assertFalse(TtsText.isSingleWordWithEllipsis("Стоп!"))
    }

    @Test
    fun `non breaking space from fb2 dialogue is normalised`() {
        assertEquals("— Алле…,", TtsText.prepare("—\u00A0Алле…"))
        assertTrue(TtsText.isSingleWordWithEllipsis("—\u00A0Алле…"))
    }

    @Test
    fun `paragraphs without letters or digits are not speakable`() {
        listOf("…", "...", ". . .", "***", "—", "«:(»", " \n\t ").forEach { raw ->
            assertEquals(raw, "", TtsText.prepare(raw))
            assertFalse(raw, TtsText.hasSpeakableContent(raw))
        }
        assertTrue(TtsText.hasSpeakableContent("Да."))
        assertTrue(TtsText.hasSpeakableContent("1."))
    }

    @Test
    fun `whitespace and invisible format characters are normalised`() {
        assertEquals(
            "Он вошёл в Пол, И улыбнулся",
            TtsText.prepare("  Он вошёл в Пол.\nИ улыбнулся.  ")
        )
        assertEquals("Пол,", TtsText.prepare("Пол\u200B."))
        assertEquals(
            "Он вошёл в Пол, И улыбнулся",
            TtsText.prepare("Он вошёл в Пол.\u200B И улыбнулся.")
        )
    }

    @Test
    fun `periods after closing quotes are handled`() {
        assertEquals(
            "Он сказал: «Пол», И улыбнулся",
            TtsText.prepare("Он сказал: «Пол». И улыбнулся.")
        )
        assertEquals("«Пол»,", TtsText.prepare("«Пол»."))
    }
}
