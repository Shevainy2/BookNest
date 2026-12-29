package com.booknest.app.data.storage

import org.junit.Assert.assertEquals
import org.junit.Test

class BookFileAccessTest {
    @Test
    fun `book file mime types are mapped by extension`() {
        assertEquals("application/zip", bookFileMimeType("book.fb2.zip"))
        assertEquals("application/fb2+xml", bookFileMimeType("book.FB2"))
        assertEquals("application/epub+zip", bookFileMimeType("book.epub"))
        assertEquals("application/pdf", bookFileMimeType("book.pdf"))
        assertEquals("text/plain", bookFileMimeType("book.txt"))
        assertEquals("text/html", bookFileMimeType("book.html"))
        assertEquals("text/html", bookFileMimeType("book.xhtml"))
        assertEquals(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            bookFileMimeType("book.docx")
        )
    }

    @Test
    fun `unknown and missing extensions use the generic binary type`() {
        assertEquals("application/octet-stream", bookFileMimeType("book.unknown"))
        assertEquals("application/octet-stream", bookFileMimeType("book"))
        assertEquals("application/octet-stream", bookFileMimeType(""))
    }

    @Test
    fun `share display name hides the storage uuid prefix`() {
        assertEquals(
            "Бытовой Маг (1-2).fb2",
            sharedFileDisplayName("d18b530e-2433-4d5e-af10-6ab4fb0b4ce0_Бытовой Маг (1-2).fb2")
        )
        assertEquals("book.epub", sharedFileDisplayName("D18B530E-2433-4D5E-AF10-6AB4FB0B4CE0_book.epub"))
        assertEquals("book.pdf", sharedFileDisplayName("book.pdf"))
        assertEquals("не-uuid_книга.txt", sharedFileDisplayName("не-uuid_книга.txt"))
    }

    @Test
    fun `share display name drops directories and has a fallback`() {
        assertEquals("book.fb2", sharedFileDisplayName("C:\\books\\book.fb2"))
        assertEquals("book", sharedFileDisplayName("   "))
    }

    @Test
    fun `safe file name removes path and illegal characters`() {
        assertEquals("Книга (1-2).fb2", safeBookFileName("папка/Книга (1-2).fb2"))
        assertEquals("a_b_c_.txt", safeBookFileName("a:b*c?.txt"))
        assertEquals("book.txt", safeBookFileName(" . "))
    }
}
