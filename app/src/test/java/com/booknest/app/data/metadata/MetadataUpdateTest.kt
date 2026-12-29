package com.booknest.app.data.metadata

import com.booknest.app.data.local.BookEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MetadataUpdateTest {
    private val book = BookEntity(
        id = "book-1",
        title = "Старое название",
        author = "",
        description = "Личное описание",
        genres = "",
        series = "Серия",
        seriesIndex = 1f,
        language = null,
        publisher = null,
        year = 2020,
        isbn = null,
        format = "FB2",
        filePath = "/data/files/book.fb2",
        coverPath = null,
        status = "READING",
        progress = 0.5f,
        review = "Мой отзыв",
        rating = 4,
        currentChapter = 3,
        currentBlock = 17
    )

    private val remote = RemoteBook(
        source = SourceType.AUTHOR_TODAY,
        externalId = "1",
        url = "https://author.today/work/1",
        title = "Новое название",
        authors = listOf("Автор", "Соавтор"),
        coverUrl = "https://example.org/cover.jpg",
        annotation = "Аннотация из каталога",
        genres = listOf("Фэнтези", "Приключения"),
        series = "Серия",
        seriesNumber = 2f,
        publicationYear = 2021,
        publisher = "Издательство",
        isbn = "978-5-00000-000-0",
        language = "русский",
        detailLoaded = true
    )

    @Test fun previewOffersOnlyNewOrChangedFieldsAndPreselectsBlanks() {
        val diffs = MetadataUpdateBuilder.build(book, remote).associateBy { it.field }
        assertFalse(MetadataField.SERIES in diffs)
        assertFalse(diffs.getValue(MetadataField.TITLE).defaultSelected)
        assertFalse(diffs.getValue(MetadataField.DESCRIPTION).defaultSelected)
        assertFalse(diffs.getValue(MetadataField.SERIES_INDEX).defaultSelected)
        assertTrue(diffs.getValue(MetadataField.AUTHOR).defaultSelected)
        assertTrue(diffs.getValue(MetadataField.GENRES).defaultSelected)
        assertTrue(diffs.getValue(MetadataField.ISBN).defaultSelected)
        assertTrue(diffs.getValue(MetadataField.COVER).defaultSelected)
        assertEquals("Старое название", diffs.getValue(MetadataField.TITLE).currentValue)
        assertEquals("Новое название", diffs.getValue(MetadataField.TITLE).remoteValue)
    }

    @Test fun existingCoverIsNotSelectedByDefault() {
        val existing = java.nio.file.Files.createTempFile("booknest-cover", ".jpg").toFile()
        try {
            val withCover = book.copy(coverPath = existing.absolutePath)
            val cover = MetadataUpdateBuilder.build(withCover, remote).single { it.field == MetadataField.COVER }
            assertFalse(cover.defaultSelected)
            assertEquals(existing.absolutePath, cover.currentValue)
        } finally {
            existing.delete()
        }
    }

    @Test fun applyUpdatesOnlySelectedFieldsAndKeepsPersonalData() {
        val selected = setOf(
            MetadataField.TITLE, MetadataField.AUTHOR, MetadataField.DESCRIPTION, MetadataField.GENRES,
            MetadataField.SERIES_INDEX, MetadataField.YEAR, MetadataField.PUBLISHER,
            MetadataField.ISBN, MetadataField.LANGUAGE, MetadataField.COVER
        )
        val updated = MetadataUpdateBuilder.apply(book, remote, selected, "/data/covers/new.jpg")
        assertEquals("Новое название", updated.title)
        assertEquals("Автор, Соавтор", updated.author)
        assertEquals("Аннотация из каталога", updated.description)
        assertEquals("Фэнтези, Приключения", updated.genres)
        assertEquals("Серия", updated.series)
        assertEquals(2f, updated.seriesIndex)
        assertEquals(2021, updated.year)
        assertEquals("Издательство", updated.publisher)
        assertEquals("978-5-00000-000-0", updated.isbn)
        assertEquals("русский", updated.language)
        assertEquals("/data/covers/new.jpg", updated.coverPath)

        assertEquals(book.id, updated.id)
        assertEquals(book.filePath, updated.filePath)
        assertEquals("READING", updated.status)
        assertEquals(0.5f, updated.progress)
        assertEquals("Мой отзыв", updated.review)
        assertEquals(4, updated.rating)
        assertEquals(3, updated.currentChapter)
        assertEquals(17, updated.currentBlock)
    }

    @Test fun applyWithoutCoverSelectionKeepsLocalCover() {
        val withCover = book.copy(coverPath = "/data/covers/old.jpg")
        val updated = MetadataUpdateBuilder.apply(withCover, remote, setOf(MetadataField.TITLE), "/data/covers/new.jpg")
        assertEquals("Новое название", updated.title)
        assertEquals("/data/covers/old.jpg", updated.coverPath)
        assertEquals(book.description, updated.description)
        assertEquals(book.series, updated.series)
    }
}
