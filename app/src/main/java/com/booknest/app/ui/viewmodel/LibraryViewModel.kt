package com.booknest.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.booknest.app.data.local.BookEntity
import com.booknest.app.data.local.AnnotationEntity
import com.booknest.app.data.local.BookmarkEntity
import com.booknest.app.data.local.CollectionEntity
import com.booknest.app.data.local.DiaryNoteEntity
import com.booknest.app.data.local.DiaryQuoteEntity
import com.booknest.app.data.local.ShelfEntity
import com.booknest.app.data.repository.LibraryRepository
import com.booknest.app.domain.model.SmartRules
import com.booknest.app.domain.model.ReaderAnchor
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val repository: LibraryRepository
) : ViewModel() {
    // Keep the Room flow hot so progress saved by the reader is reflected immediately
    // when the Library screen comes back to the foreground.
    val books = repository.books.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val shelves = repository.shelves.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val shelfBooks = repository.shelfBooks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val collections = repository.collections.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val collectionBooks = repository.collectionBooks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val allBookmarks = repository.allBookmarks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val allAnnotations = repository.allAnnotations.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val sessions = repository.sessions.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val diaryNotes = repository.diaryNotes.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val diaryQuotes = repository.diaryQuotes.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val progressHistory = repository.progressHistory.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val readingGoals = repository.readingGoals.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setFavorite(bookId: String, favorite: Boolean) = viewModelScope.launch {
        repository.setFavorite(bookId, favorite)
    }

    fun setStatus(bookId: String, status: String) = viewModelScope.launch {
        repository.setStatus(bookId, status)
    }

    fun setRatingReview(bookId: String, rating: Int, review: String) = viewModelScope.launch {
        repository.setRatingReview(bookId, rating, review)
    }

    fun updateBook(book: BookEntity) = viewModelScope.launch { repository.updateBook(book) }

    fun deleteBook(book: BookEntity, deleteFiles: Boolean) = viewModelScope.launch {
        repository.deleteBook(book, deleteFiles)
    }

    fun jumpToAnchor(bookId: String, anchor: ReaderAnchor, onDone: () -> Unit = {}) = viewModelScope.launch {
        repository.setCurrentAnchor(bookId, anchor)
        onDone()
    }

    fun saveAnnotation(annotation: AnnotationEntity) = viewModelScope.launch { repository.saveAnnotation(annotation) }
    fun deleteAnnotation(annotation: AnnotationEntity) = viewModelScope.launch { repository.deleteAnnotation(annotation) }
    fun deleteBookmark(bookmark: BookmarkEntity) = viewModelScope.launch { repository.deleteBookmark(bookmark) }

    fun saveDiaryNote(note: DiaryNoteEntity) = viewModelScope.launch { repository.saveDiaryNote(note) }
    fun deleteDiaryNote(note: DiaryNoteEntity) = viewModelScope.launch { repository.deleteDiaryNote(note) }
    fun saveDiaryQuote(quote: DiaryQuoteEntity) = viewModelScope.launch { repository.saveDiaryQuote(quote) }
    fun deleteDiaryQuote(quote: DiaryQuoteEntity) = viewModelScope.launch { repository.deleteDiaryQuote(quote) }
    fun deleteDiaryOnlyBooks(onDone: (Int) -> Unit = {}) = viewModelScope.launch {
        onDone(repository.deleteDiaryOnlyBooks())
    }
    fun saveReadingGoal(year: Int, books: Int?, pages: Int?, personal: String?) = viewModelScope.launch {
        repository.saveReadingGoal(year, books, pages, personal)
    }

    fun createShelf(name: String, icon: String = "auto_stories") = viewModelScope.launch {
        repository.createShelf(name, icon)
    }

    fun renameShelf(shelf: ShelfEntity, name: String) = viewModelScope.launch {
        repository.renameShelf(shelf, name)
    }

    fun deleteShelf(shelf: ShelfEntity) = viewModelScope.launch { repository.deleteShelf(shelf) }
    fun addBookToShelf(shelfId: String, bookId: String) = viewModelScope.launch { repository.addBookToShelf(shelfId, bookId) }
    fun removeBookFromShelf(shelfId: String, bookId: String) = viewModelScope.launch { repository.removeBookFromShelf(shelfId, bookId) }
    fun moveShelfBook(shelfId: String, bookId: String, delta: Int) = viewModelScope.launch { repository.moveShelfBook(shelfId, bookId, delta) }

    fun createCollection(
        name: String, kind: String, rules: SmartRules?, bookIds: List<String>, coverBookId: String?
    ) = viewModelScope.launch {
        repository.createCollection(name, kind, rules, bookIds, coverBookId)
    }

    fun updateCollection(
        collection: CollectionEntity, name: String, rules: SmartRules?, bookIds: List<String>?, coverBookId: String?
    ) = viewModelScope.launch {
        repository.updateCollection(collection, name, rules, bookIds, coverBookId)
    }

    fun deleteCollection(collection: CollectionEntity) = viewModelScope.launch { repository.deleteCollection(collection) }
    fun setCollectionBooks(collectionId: String, bookIds: List<String>) = viewModelScope.launch {
        repository.setCollectionBooks(collectionId, bookIds)
    }

    fun moveCollectionBook(collectionId: String, bookId: String, delta: Int) = viewModelScope.launch {
        repository.moveCollectionBook(collectionId, bookId, delta)
    }
}
