package com.booknest.app.domain

import com.booknest.app.data.local.BookEntity
import com.booknest.app.domain.model.SmartRules

object SmartCollectionEvaluator {
    fun matches(book: BookEntity, rules: SmartRules): Boolean {
        val requiredGenre = rules.genre.trim().lowercase()
        if (requiredGenre.isNotEmpty()) {
            val genres = book.genres.split(',', ';').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
            if (genres.none { it.contains(requiredGenre) || requiredGenre.contains(it) }) return false
        }
        if (rules.minRating > 0 && book.rating < rules.minRating) return false
        if (!rules.status.isNullOrBlank() && book.status != rules.status) return false
        if (rules.favoriteOnly && !book.favorite) return false
        val requiredAuthor = rules.author.trim().lowercase()
        if (requiredAuthor.isNotEmpty() && !book.author.lowercase().contains(requiredAuthor)) return false
        return true
    }
}
