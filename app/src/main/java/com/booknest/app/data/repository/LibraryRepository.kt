package com.booknest.app.data.repository

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import com.booknest.app.data.JsonCodec
import com.booknest.app.data.local.AnnotationEntity
import com.booknest.app.data.local.BookEntity
import com.booknest.app.data.local.BookNestDatabase
import com.booknest.app.data.local.BookmarkEntity
import com.booknest.app.data.local.ChapterEntity
import com.booknest.app.data.local.CollectionBookEntity
import com.booknest.app.data.local.CollectionEntity
import com.booknest.app.data.local.DiaryNoteEntity
import com.booknest.app.data.local.DiaryQuoteEntity
import com.booknest.app.data.local.ReadingGoalEntity
import com.booknest.app.data.local.ReadingProgressEntity
import com.booknest.app.data.local.ReadingSessionEntity
import com.booknest.app.data.local.ShelfBookEntity
import com.booknest.app.data.local.ShelfEntity
import com.booknest.app.data.storage.LibraryStorage
import com.booknest.app.domain.model.STATUS_FINISHED
import com.booknest.app.domain.model.STATUS_READING
import com.booknest.app.domain.model.STATUS_WANT
import com.booknest.app.domain.model.SmartRules
import com.booknest.app.domain.model.ReaderAnchor
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LibraryRepository @Inject constructor(
    private val database: BookNestDatabase,
    @ApplicationContext private val context: Context,
    private val libraryStorage: LibraryStorage
) {
    private val bookDao = database.bookDao()
    private val chapterDao = database.chapterDao()
    private val shelfDao = database.shelfDao()
    private val collectionDao = database.collectionDao()
    private val bookmarkDao = database.bookmarkDao()
    private val annotationDao = database.annotationDao()
    private val sessionDao = database.sessionDao()
    private val diaryNoteDao = database.diaryNoteDao()
    private val diaryQuoteDao = database.diaryQuoteDao()
    private val progressDao = database.readingProgressDao()
    private val goalDao = database.readingGoalDao()

    // Reopening a book should not wait for the same large chaptersJson rows to be read and
    // decoded again. Keep the last few chapter lists in memory; every mutation below evicts
    // the affected book so imports/restores/deletions are never served stale content.
    private val chapterCacheLock = Any()
    private val chapterCache = object : LinkedHashMap<String, List<ChapterEntity>>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<ChapterEntity>>?): Boolean =
            size > 4
    }

    private fun cachedChapters(bookId: String): List<ChapterEntity>? =
        synchronized(chapterCacheLock) { chapterCache[bookId] }

    private fun cacheChapters(bookId: String, chapters: List<ChapterEntity>) {
        synchronized(chapterCacheLock) { chapterCache[bookId] = chapters }
    }

    private fun invalidateCachedChapters(bookId: String) {
        synchronized(chapterCacheLock) { chapterCache.remove(bookId) }
    }

    private fun clearCachedChapters() {
        synchronized(chapterCacheLock) { chapterCache.clear() }
    }

    val books: Flow<List<BookEntity>> = bookDao.observeAll()
    val shelves: Flow<List<ShelfEntity>> = shelfDao.observeShelves()
    val shelfBooks: Flow<List<ShelfBookEntity>> = shelfDao.observeShelfBooks()
    val collections: Flow<List<CollectionEntity>> = collectionDao.observeCollections()
    val collectionBooks: Flow<List<CollectionBookEntity>> = collectionDao.observeCollectionBooks()
    val allBookmarks: Flow<List<BookmarkEntity>> = bookmarkDao.observeAll()
    val allAnnotations: Flow<List<AnnotationEntity>> = annotationDao.observeAll()
    val sessions: Flow<List<ReadingSessionEntity>> = sessionDao.observeAll()
    val diaryNotes: Flow<List<DiaryNoteEntity>> = diaryNoteDao.observeAll()
    val diaryQuotes: Flow<List<DiaryQuoteEntity>> = diaryQuoteDao.observeAll()
    val progressHistory: Flow<List<ReadingProgressEntity>> = progressDao.observeAll()
    val readingGoals: Flow<List<ReadingGoalEntity>> = goalDao.observeAll()

    fun observeBook(id: String): Flow<BookEntity?> = bookDao.observeById(id)
    fun observeBookmarks(bookId: String): Flow<List<BookmarkEntity>> = bookmarkDao.observeForBook(bookId)
    fun observeAnnotations(bookId: String): Flow<List<AnnotationEntity>> = annotationDao.observeForBook(bookId)

    suspend fun ensureDefaults() {
        if (shelfDao.getShelves().isEmpty()) {
            val now = System.currentTimeMillis()
            shelfDao.insertAll(
                listOf(
                    ShelfEntity("shelf_scifi", "Фантастика", "shelf_scifi", "rocket_launch", true, now),
                    ShelfEntity("shelf_fantasy", "Фэнтези", "shelf_fantasy", "auto_awesome", true, now + 1),
                    ShelfEntity("shelf_classics", "Классика", "shelf_classics", "account_balance", true, now + 2),
                    ShelfEntity("shelf_favorites", "Избранное", "shelf_favorites", "favorite", true, now + 3)
                )
            )
        }
        if (collectionDao.getCollections().isEmpty()) {
            collectionDao.upsert(
                CollectionEntity(
                    id = "collection_favorite_scifi",
                    name = "Любимая фантастика",
                    nameKey = "collection_favorite_scifi",
                    kind = "SMART",
                    rulesJson = JsonCodec.encodeRules(SmartRules(genre = "фантастика", minRating = 4, status = STATUS_FINISHED)),
                    builtIn = true,
                    createdAt = System.currentTimeMillis()
                )
            )
        }
        // A book that was opened and read is "Читаю", even if the old start prompt was
        // dismissed with "Позже". Heal such records left in the planned list.
        val now = System.currentTimeMillis()
        for (book in bookDao.getAll()) {
            if (book.status == STATUS_WANT &&
                (book.progress > 0f || book.currentChapter > 0 || book.currentBlock > 0 || book.currentChar > 0)
            ) {
                bookDao.upsert(
                    book.copy(
                        status = STATUS_READING, startedAt = book.startedAt ?: now,
                        finishedAt = null, updatedAt = now
                    )
                )
            }
        }
    }

    suspend fun getBook(id: String): BookEntity? = bookDao.getById(id)
    suspend fun latestReadingProgress(bookId: String): ReadingProgressEntity? = progressDao.latestForBook(bookId)
    suspend fun getChapters(bookId: String): List<ChapterEntity> {
        cachedChapters(bookId)?.let {
            Log.d("BookNestPerf", "chapters $bookId: cache hit (${it.size})")
            return it
        }
        val loaded = chapterDao.getChapters(bookId)
        cacheChapters(bookId, loaded)
        Log.d("BookNestPerf", "chapters $bookId: loaded from database (${loaded.size})")
        return loaded
    }
    suspend fun findDuplicate(hash: String): BookEntity? = bookDao.findByHash(hash)
    suspend fun getAllBooks(): List<BookEntity> = bookDao.getAll()
    suspend fun upsertBook(book: BookEntity) = bookDao.upsert(book.copy(updatedAt = System.currentTimeMillis()))

    suspend fun insertImportedBook(book: BookEntity, chapters: List<ChapterEntity>) {
        database.withTransaction {
            bookDao.upsert(book)
            chapterDao.insertAll(chapters)
        }
        invalidateCachedChapters(book.id)
        autoAssignBuiltInShelves(book)
    }

    private suspend fun autoAssignBuiltInShelves(book: BookEntity) {
        val genres = book.genres.lowercase()
        val title = book.title.lowercase()
        val mappings = listOf(
            "shelf_scifi" to listOf("фантаст", "sci-fi", "science fiction", "космос", "space opera"),
            "shelf_fantasy" to listOf("фэнтези", "fantasy", "маги", "сказк"),
            "shelf_classics" to listOf("классик", "classic", "роман-эпопея")
        )
        for ((shelfId, keys) in mappings) {
            if (shelfDao.getShelves().none { it.id == shelfId }) continue
            if (keys.any { it in genres || (it in title && it.length > 5) }) {
                addBookToShelf(shelfId, book.id)
            }
        }
        if (book.favorite) addBookToShelf("shelf_favorites", book.id)
    }

    suspend fun setFavorite(bookId: String, favorite: Boolean) {
        val book = bookDao.getById(bookId) ?: return
        bookDao.upsert(book.copy(favorite = favorite, updatedAt = System.currentTimeMillis()))
        if (shelfDao.getShelves().any { it.id == "shelf_favorites" }) {
            if (favorite) addBookToShelf("shelf_favorites", bookId)
            else removeBookFromShelf("shelf_favorites", bookId)
        }
    }

    suspend fun setStatus(bookId: String, status: String) {
        val book = bookDao.getById(bookId) ?: return
        val now = System.currentTimeMillis()
        val updated = when (status) {
            STATUS_READING -> book.copy(
                status = status, startedAt = book.startedAt ?: now,
                finishedAt = null, updatedAt = now
            )
            STATUS_FINISHED -> book.copy(
                status = status, progress = 1f, startedAt = book.startedAt ?: now,
                finishedAt = book.finishedAt ?: now, updatedAt = now
            )
            else -> book.copy(status = status, finishedAt = null, updatedAt = now)
        }
        bookDao.upsert(updated)
    }

    suspend fun setRatingReview(bookId: String, rating: Int, review: String) {
        val book = bookDao.getById(bookId) ?: return
        bookDao.upsert(book.copy(rating = rating.coerceIn(0, 5), review = review, updatedAt = System.currentTimeMillis()))
    }

    suspend fun markOpened(bookId: String) {
        bookDao.updateLastOpened(bookId, System.currentTimeMillis())
    }

    suspend fun saveProgress(
        bookId: String,
        anchor: ReaderAnchor,
        progress: Float,
        pagesRead: Int = 0,
        finishedSuggestion: Boolean = false,
        pageNumber: Int? = null,
        totalPages: Int? = null
    ) {
        val book = bookDao.getById(bookId) ?: return
        val now = System.currentTimeMillis()
        val p = progress.coerceIn(0f, 1f)
        val wasPlanned = book.status == STATUS_WANT
        bookDao.upsert(
            book.copy(
                lastOpenedAt = now,
                currentChapter = anchor.chapterIndex,
                currentBlock = anchor.blockIndex,
                currentChar = anchor.charOffset,
                // Progress mirrors the reader's current position (including moving back).
                // Keeping the old MAX here made the library/diary show a stale 77% while
                // the reader HUD was already at 68%.
                progress = p,
                // Saving a reading position means the book is being read now. This moves it
                // from "Планирую" to "Читаю" automatically, even if the start prompt was skipped.
                status = if (wasPlanned) STATUS_READING else book.status,
                startedAt = if (wasPlanned) book.startedAt ?: now else book.startedAt,
                finishedAt = if (wasPlanned) null else book.finishedAt,
                updatedAt = now
            )
        )
        if (pageNumber != null && pageNumber > 0) {
            val latest = progressDao.latestForBook(bookId)
            if (latest == null || latest.page != pageNumber || latest.totalPages != totalPages) {
                progressDao.insert(
                    ReadingProgressEntity(
                        bookId = bookId, page = pageNumber,
                        totalPages = totalPages?.takeIf { it > 0 }, recordedAt = now
                    )
                )
            }
        }
    }

    suspend fun updateBook(book: BookEntity) {
        bookDao.upsert(book.copy(updatedAt = System.currentTimeMillis()))
        if (book.favorite) {
            if (shelfDao.getShelves().any { it.id == "shelf_favorites" }) addBookToShelf("shelf_favorites", book.id)
        } else removeBookFromShelf("shelf_favorites", book.id)
    }

    suspend fun setCurrentAnchor(bookId: String, anchor: ReaderAnchor) {
        val book = bookDao.getById(bookId) ?: return
        bookDao.upsert(
            book.copy(
                currentChapter = anchor.chapterIndex,
                currentBlock = anchor.blockIndex,
                currentChar = anchor.charOffset,
                lastOpenedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteBook(book: BookEntity, deleteManagedFiles: Boolean) {
        bookDao.delete(book)
        invalidateCachedChapters(book.id)
        if (deleteManagedFiles) {
            libraryStorage.deleteManagedFile(book.filePath)
            book.coverPath?.let { runCatching { File(it).delete() } }
            runCatching { mediaDir(book.id).deleteRecursively() }
        }
    }

    fun mediaDir(bookId: String): File = File(context.filesDir, "media/$bookId")
    fun coversDir(): File = File(context.filesDir, "covers").apply { mkdirs() }
    fun booksDir(): File = File(context.filesDir, "books").apply { mkdirs() }

    // Shelves
    suspend fun createShelf(name: String, icon: String = "auto_stories"): String {
        val id = "shelf_${UUID.randomUUID()}"
        val position = shelfDao.getShelves().size
        shelfDao.upsert(ShelfEntity(id = id, name = name.trim(), icon = icon, createdAt = System.currentTimeMillis() + position))
        return id
    }

    suspend fun renameShelf(shelf: ShelfEntity, name: String) {
        shelfDao.upsert(shelf.copy(name = name.trim(), nameKey = null))
    }

    suspend fun deleteShelf(shelf: ShelfEntity) {
        if (!shelf.builtIn) shelfDao.deleteShelf(shelf)
        else shelfDao.clearShelf(shelf.id)
    }

    suspend fun addBookToShelf(shelfId: String, bookId: String) {
        val existing = shelfDao.getShelfBooks().filter { it.shelfId == shelfId }
        if (existing.any { it.bookId == bookId }) return
        val next = (existing.maxOfOrNull { it.position } ?: -1) + 1
        shelfDao.insertShelfBooks(listOf(ShelfBookEntity(shelfId, bookId, next)))
    }

    suspend fun removeBookFromShelf(shelfId: String, bookId: String) {
        val remaining = shelfDao.getShelfBooks().filter { it.shelfId == shelfId && it.bookId != bookId }
        shelfDao.clearShelf(shelfId)
        shelfDao.insertShelfBooks(remaining.mapIndexed { index, item -> item.copy(position = index) })
    }

    suspend fun moveShelfBook(shelfId: String, bookId: String, delta: Int) {
        val items = shelfDao.getShelfBooks().filter { it.shelfId == shelfId }.sortedBy { it.position }.toMutableList()
        val index = items.indexOfFirst { it.bookId == bookId }
        val target = index + delta
        if (index < 0 || target !in items.indices) return
        val moved = items.removeAt(index)
        items.add(target, moved)
        shelfDao.clearShelf(shelfId)
        shelfDao.insertShelfBooks(items.mapIndexed { i, it -> it.copy(position = i) })
    }

    // Collections
    suspend fun createCollection(
        name: String,
        kind: String,
        rules: SmartRules? = null,
        bookIds: List<String> = emptyList(),
        coverBookId: String? = null
    ): String {
        val id = "collection_${UUID.randomUUID()}"
        collectionDao.upsert(
            CollectionEntity(
                id = id, name = name.trim(), kind = kind,
                rulesJson = rules?.let { JsonCodec.encodeRules(it) },
                coverBookId = coverBookId, createdAt = System.currentTimeMillis()
            )
        )
        if (kind == "MANUAL") setCollectionBooks(id, bookIds)
        return id
    }

    suspend fun updateCollection(
        collection: CollectionEntity,
        name: String,
        rules: SmartRules?,
        bookIds: List<String>?,
        coverBookId: String?
    ) {
        collectionDao.upsert(
            collection.copy(
                name = name.trim(), nameKey = null,
                rulesJson = rules?.let { JsonCodec.encodeRules(it) } ?: collection.rulesJson,
                coverBookId = coverBookId
            )
        )
        if (bookIds != null && collection.kind == "MANUAL") setCollectionBooks(collection.id, bookIds)
    }

    suspend fun setCollectionBooks(collectionId: String, bookIds: List<String>) {
        collectionDao.clearCollection(collectionId)
        collectionDao.insertCollectionBooks(bookIds.distinct().mapIndexed { index, bookId -> CollectionBookEntity(collectionId, bookId, index) })
    }

    suspend fun deleteCollection(collection: CollectionEntity) {
        collectionDao.delete(collection)
    }

    suspend fun moveCollectionBook(collectionId: String, bookId: String, delta: Int) {
        val items = collectionDao.getCollectionBooks().filter { it.collectionId == collectionId }.sortedBy { it.position }.toMutableList()
        val index = items.indexOfFirst { it.bookId == bookId }
        val target = index + delta
        if (index < 0 || target !in items.indices) return
        val moved = items.removeAt(index)
        items.add(target, moved)
        collectionDao.clearCollection(collectionId)
        collectionDao.insertCollectionBooks(items.mapIndexed { i, it -> it.copy(position = i) })
    }

    // Bookmarks and annotations
    suspend fun addBookmark(bookmark: BookmarkEntity) = bookmarkDao.insert(bookmark)
    suspend fun deleteBookmark(bookmark: BookmarkEntity) = bookmarkDao.delete(bookmark)
    suspend fun deleteBookmarkAt(bookId: String, anchor: ReaderAnchor) =
        bookmarkDao.deleteAt(bookId, anchor.chapterIndex, anchor.blockIndex, anchor.charOffset)

    suspend fun saveAnnotation(annotation: AnnotationEntity) = annotationDao.insert(annotation)
    suspend fun deleteAnnotation(annotation: AnnotationEntity) = annotationDao.delete(annotation)
    suspend fun getAnnotations(bookId: String): List<AnnotationEntity> = annotationDao.getAll().filter { it.bookId == bookId }

    // Sessions
    suspend fun addSession(bookId: String, startedAt: Long, endedAt: Long, durationSeconds: Long) {
        if (durationSeconds < 5) return
        sessionDao.insert(ReadingSessionEntity(bookId = bookId, startedAt = startedAt, endedAt = endedAt, durationSeconds = durationSeconds))
    }

    suspend fun saveDiaryNote(note: DiaryNoteEntity) {
        diaryNoteDao.insert(note.copy(text = note.text.trim(), updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteDiaryNote(note: DiaryNoteEntity) = diaryNoteDao.delete(note)

    suspend fun saveDiaryQuote(quote: DiaryQuoteEntity) {
        diaryQuoteDao.insert(quote.copy(text = quote.text.trim(), updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteDiaryQuote(quote: DiaryQuoteEntity) = diaryQuoteDao.delete(quote)

    /** Removes diary-only books created by the ReaderDiary import; real BookNest files stay. */
    suspend fun deleteDiaryOnlyBooks(): Int {
        val books = bookDao.getAll().filter { it.id.startsWith("rd_") && it.filePath.isBlank() }
        for (book in books) {
            bookDao.deleteById(book.id)
            invalidateCachedChapters(book.id)
        }
        return books.size
    }

    /**
     * Attaches parsed chapters/file to an existing (diary-only) book without touching its
     * reading status, review, dates, notes, quotes, sessions or progress history.
     */
    suspend fun replaceBookContent(updatedBook: BookEntity, chapters: List<ChapterEntity>) {
        database.withTransaction {
            bookDao.upsert(updatedBook)
            chapterDao.deleteForBook(updatedBook.id)
            chapterDao.insertAll(chapters)
        }
        invalidateCachedChapters(updatedBook.id)
    }

    /**
     * A matching file already belongs to another BookNest book. Move all diary data of the
     * file-less imported record to that book and delete the duplicate record.
     */
    suspend fun mergeDiaryOnlyBookInto(sourceId: String, destinationId: String): Boolean {
        if (sourceId == destinationId) return true
        val source = bookDao.getById(sourceId) ?: return false
        val destination = bookDao.getById(destinationId) ?: return false
        if (source.filePath.isNotBlank() || destination.filePath.isBlank()) return false
        database.withTransaction {
            annotationDao.reassignBook(sourceId, destinationId)
            bookmarkDao.reassignBook(sourceId, destinationId)
            sessionDao.reassignBook(sourceId, destinationId)
            diaryNoteDao.reassignBook(sourceId, destinationId)
            diaryQuoteDao.reassignBook(sourceId, destinationId)
            progressDao.reassignBook(sourceId, destinationId)
            bookDao.deleteById(sourceId)
        }
        invalidateCachedChapters(sourceId)
        return true
    }

    suspend fun saveReadingGoal(year: Int, targetBooks: Int?, targetPages: Int?, personalGoal: String?) {
        goalDao.upsert(
            ReadingGoalEntity(
                year = year, targetBooks = targetBooks?.takeIf { it > 0 },
                targetPages = targetPages?.takeIf { it > 0 },
                personalGoal = personalGoal?.trim()?.takeIf { it.isNotEmpty() },
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun clearAllUserData() {
        libraryStorage.deleteAllManagedFiles()
        database.clearAllTables()
        for (dir in listOf("books", "covers", "media", "fonts", "backups", "sync")) {
            runCatching { File(context.filesDir, dir).deleteRecursively() }
        }
    }

    suspend fun replaceAll(
        books: List<BookEntity>,
        chapters: List<ChapterEntity>,
        shelves: List<ShelfEntity>,
        shelfBooks: List<ShelfBookEntity>,
        collections: List<CollectionEntity>,
        collectionBooks: List<CollectionBookEntity>,
        bookmarks: List<BookmarkEntity>,
        annotations: List<AnnotationEntity>,
        sessions: List<ReadingSessionEntity>,
        diaryNotes: List<DiaryNoteEntity> = emptyList(),
        diaryQuotes: List<DiaryQuoteEntity> = emptyList(),
        progressHistory: List<ReadingProgressEntity> = emptyList(),
        readingGoals: List<ReadingGoalEntity> = emptyList()
    ) {
        database.withTransaction {
            collectionDao.clearCollectionBooks()
            collectionDao.clearCollections()
            shelfDao.clearShelfBooks()
            shelfDao.clearShelves()
            bookmarkDao.clear()
            annotationDao.clear()
            sessionDao.clear()
            diaryNoteDao.clear()
            diaryQuoteDao.clear()
            progressDao.clear()
            goalDao.clear()
            chapterDao.clear()
            bookDao.clear()
            bookDao.insertAll(books)
            chapterDao.insertAll(chapters)
            shelfDao.insertAll(shelves)
            shelfDao.insertShelfBooks(shelfBooks)
            collectionDao.insertAll(collections)
            collectionDao.insertCollectionBooks(collectionBooks)
            bookmarkDao.insertAll(bookmarks)
            annotationDao.insertAll(annotations)
            sessionDao.insertAll(sessions)
            diaryNoteDao.insertAll(diaryNotes)
            diaryQuoteDao.insertAll(diaryQuotes)
            progressDao.insertAll(progressHistory)
            goalDao.insertAll(readingGoals)
        }
        clearCachedChapters()
        ensureDefaults()
    }
}
