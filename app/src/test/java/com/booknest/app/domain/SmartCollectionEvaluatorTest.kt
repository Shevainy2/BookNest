package com.booknest.app.domain

import com.booknest.app.data.local.BookEntity
import com.booknest.app.domain.model.STATUS_FINISHED
import com.booknest.app.domain.model.STATUS_READING
import com.booknest.app.domain.model.STATUS_WANT
import com.booknest.app.domain.model.SmartRules
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartCollectionEvaluatorTest {
    private fun book(
        genres: String = "Фантастика, Приключения", rating: Int = 5,
        status: String = STATUS_FINISHED, favorite: Boolean = true, author: String = "Илья Северов"
    ) = BookEntity(
        id = "1", title = "Книга", author = author, genres = genres, format = "FB2",
        filePath = "/tmp/book.fb2", rating = rating, status = status, favorite = favorite
    )

    @Test fun `matches all supplied criteria`() {
        val rules = SmartRules(genre = "фантаст", minRating = 4, status = STATUS_FINISHED, favoriteOnly = true)
        assertTrue(SmartCollectionEvaluator.matches(book(), rules))
    }

    @Test fun `empty rules match every book`() {
        assertTrue(SmartCollectionEvaluator.matches(book(genres = "", rating = 0, status = STATUS_WANT, favorite = false), SmartRules()))
    }

    @Test fun `genre must occur and comparison is case insensitive`() {
        val rules = SmartRules(genre = "ФЭНТЕЗИ")
        assertFalse(SmartCollectionEvaluator.matches(book(), rules))
        assertTrue(SmartCollectionEvaluator.matches(book(genres = "фэнтези"), rules))
    }

    @Test fun `min rating and status are inclusive exact constraints`() {
        assertTrue(SmartCollectionEvaluator.matches(book(rating = 4), SmartRules(minRating = 4)))
        assertFalse(SmartCollectionEvaluator.matches(book(rating = 3), SmartRules(minRating = 4)))
        assertTrue(SmartCollectionEvaluator.matches(book(status = STATUS_READING), SmartRules(status = STATUS_READING)))
        assertFalse(SmartCollectionEvaluator.matches(book(status = STATUS_WANT), SmartRules(status = STATUS_READING)))
    }

    @Test fun `favorite only and author filter`() {
        assertFalse(SmartCollectionEvaluator.matches(book(favorite = false), SmartRules(favoriteOnly = true)))
        assertTrue(SmartCollectionEvaluator.matches(book(author = "Илья Северов"), SmartRules(author = "северов")))
        assertFalse(SmartCollectionEvaluator.matches(book(author = "Анна Ветрова"), SmartRules(author = "северов")))
    }
}
