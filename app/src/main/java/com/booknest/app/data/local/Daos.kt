package com.booknest.app.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {
    @Query("SELECT * FROM books ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE id = :id")
    fun observeById(id: String): Flow<BookEntity?>

    @Query("SELECT * FROM books WHERE id = :id")
    suspend fun getById(id: String): BookEntity?

    /** Partial update so touching a book cannot overwrite a concurrently promoted status. */
    @Query("UPDATE books SET lastOpenedAt = :now WHERE id = :id")
    suspend fun updateLastOpened(id: String, now: Long)

    @Query("SELECT * FROM books WHERE contentHash = :hash LIMIT 1")
    suspend fun findByHash(hash: String): BookEntity?

    /** Storage-only update; all other book fields stay untouched during a folder move. */
    @Query("UPDATE books SET filePath = :filePath, fileName = :fileName WHERE id = :id")
    suspend fun updateFilePathAndName(id: String, filePath: String, fileName: String?)

    @Query("SELECT * FROM books")
    suspend fun getAll(): List<BookEntity>

    @Upsert
    suspend fun upsert(book: BookEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(books: List<BookEntity>)

    @Delete
    suspend fun delete(book: BookEntity)

    @Query("DELETE FROM books WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM books")
    suspend fun clear()
}

@Dao
interface ChapterDao {
    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY chapterIndex ASC")
    suspend fun getChapters(bookId: String): List<ChapterEntity>

    @Query("SELECT * FROM chapters")
    suspend fun getAll(): List<ChapterEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(chapters: List<ChapterEntity>)

    @Query("DELETE FROM chapters WHERE bookId = :bookId")
    suspend fun deleteForBook(bookId: String)

    @Query("DELETE FROM chapters")
    suspend fun clear()
}

@Dao
interface ShelfDao {
    @Query("SELECT * FROM shelves ORDER BY builtIn DESC, createdAt ASC")
    fun observeShelves(): Flow<List<ShelfEntity>>

    @Query("SELECT * FROM shelves ORDER BY builtIn DESC, createdAt ASC")
    suspend fun getShelves(): List<ShelfEntity>

    @Query("SELECT * FROM shelf_books ORDER BY position ASC")
    fun observeShelfBooks(): Flow<List<ShelfBookEntity>>

    @Query("SELECT * FROM shelf_books ORDER BY position ASC")
    suspend fun getShelfBooks(): List<ShelfBookEntity>

    @Upsert
    suspend fun upsert(shelf: ShelfEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(shelves: List<ShelfEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertShelfBooks(items: List<ShelfBookEntity>)

    @Delete
    suspend fun deleteShelf(shelf: ShelfEntity)

    @Query("DELETE FROM shelf_books WHERE shelfId = :shelfId")
    suspend fun clearShelf(shelfId: String)

    @Query("DELETE FROM shelves")
    suspend fun clearShelves()

    @Query("DELETE FROM shelf_books")
    suspend fun clearShelfBooks()
}

@Dao
interface CollectionDao {
    @Query("SELECT * FROM collections ORDER BY builtIn DESC, createdAt DESC")
    fun observeCollections(): Flow<List<CollectionEntity>>

    @Query("SELECT * FROM collections ORDER BY builtIn DESC, createdAt DESC")
    suspend fun getCollections(): List<CollectionEntity>

    @Query("SELECT * FROM collection_books ORDER BY position ASC")
    fun observeCollectionBooks(): Flow<List<CollectionBookEntity>>

    @Query("SELECT * FROM collection_books ORDER BY position ASC")
    suspend fun getCollectionBooks(): List<CollectionBookEntity>

    @Upsert
    suspend fun upsert(collection: CollectionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(collections: List<CollectionEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCollectionBooks(items: List<CollectionBookEntity>)

    @Delete
    suspend fun delete(collection: CollectionEntity)

    @Query("DELETE FROM collection_books WHERE collectionId = :collectionId")
    suspend fun clearCollection(collectionId: String)

    @Query("DELETE FROM collections")
    suspend fun clearCollections()

    @Query("DELETE FROM collection_books")
    suspend fun clearCollectionBooks()
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks WHERE bookId = :bookId ORDER BY createdAt DESC")
    fun observeForBook(bookId: String): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks")
    suspend fun getAll(): List<BookmarkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(bookmark: BookmarkEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<BookmarkEntity>)

    @Delete
    suspend fun delete(bookmark: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE bookId = :bookId AND chapterIndex = :chapterIndex AND blockIndex = :blockIndex AND charOffset = :charOffset")
    suspend fun deleteAt(bookId: String, chapterIndex: Int, blockIndex: Int, charOffset: Int)

    @Query("DELETE FROM bookmarks")
    suspend fun clear()

    @Query("UPDATE bookmarks SET bookId = :newBookId WHERE bookId = :oldBookId")
    suspend fun reassignBook(oldBookId: String, newBookId: String)
}

@Dao
interface AnnotationDao {
    @Query("SELECT * FROM annotations WHERE bookId = :bookId ORDER BY chapterIndex, blockIndex, startOffset")
    fun observeForBook(bookId: String): Flow<List<AnnotationEntity>>

    @Query("SELECT * FROM annotations ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<AnnotationEntity>>

    @Query("SELECT * FROM annotations")
    suspend fun getAll(): List<AnnotationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(annotation: AnnotationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<AnnotationEntity>)

    @Delete
    suspend fun delete(annotation: AnnotationEntity)

    @Query("DELETE FROM annotations WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM annotations")
    suspend fun clear()

    @Query("UPDATE annotations SET bookId = :newBookId WHERE bookId = :oldBookId")
    suspend fun reassignBook(oldBookId: String, newBookId: String)
}

@Dao
interface ReadingSessionDao {
    @Query("SELECT * FROM reading_sessions ORDER BY startedAt DESC")
    fun observeAll(): Flow<List<ReadingSessionEntity>>

    @Query("SELECT * FROM reading_sessions")
    suspend fun getAll(): List<ReadingSessionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(session: ReadingSessionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<ReadingSessionEntity>)

    @Query("DELETE FROM reading_sessions")
    suspend fun clear()

    @Query("UPDATE reading_sessions SET bookId = :newBookId WHERE bookId = :oldBookId")
    suspend fun reassignBook(oldBookId: String, newBookId: String)
}

@Dao
interface DiaryNoteDao {
    @Query("SELECT * FROM diary_notes ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DiaryNoteEntity>>

    @Query("SELECT * FROM diary_notes ORDER BY createdAt DESC")
    suspend fun getAll(): List<DiaryNoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(note: DiaryNoteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<DiaryNoteEntity>)

    @Delete
    suspend fun delete(note: DiaryNoteEntity)

    @Query("DELETE FROM diary_notes")
    suspend fun clear()

    @Query("UPDATE diary_notes SET bookId = :newBookId WHERE bookId = :oldBookId")
    suspend fun reassignBook(oldBookId: String, newBookId: String)
}

@Dao
interface DiaryQuoteDao {
    @Query("SELECT * FROM diary_quotes ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DiaryQuoteEntity>>

    @Query("SELECT * FROM diary_quotes ORDER BY createdAt DESC")
    suspend fun getAll(): List<DiaryQuoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(quote: DiaryQuoteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<DiaryQuoteEntity>)

    @Delete
    suspend fun delete(quote: DiaryQuoteEntity)

    @Query("DELETE FROM diary_quotes")
    suspend fun clear()

    @Query("UPDATE diary_quotes SET bookId = :newBookId WHERE bookId = :oldBookId")
    suspend fun reassignBook(oldBookId: String, newBookId: String)
}

@Dao
interface ReadingProgressDao {
    @Query("SELECT * FROM reading_progress_history ORDER BY recordedAt DESC, id DESC")
    fun observeAll(): Flow<List<ReadingProgressEntity>>

    @Query("SELECT * FROM reading_progress_history ORDER BY recordedAt DESC, id DESC")
    suspend fun getAll(): List<ReadingProgressEntity>

    @Query("SELECT * FROM reading_progress_history WHERE bookId = :bookId ORDER BY recordedAt DESC, id DESC LIMIT 1")
    suspend fun latestForBook(bookId: String): ReadingProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(progress: ReadingProgressEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<ReadingProgressEntity>)

    @Query("DELETE FROM reading_progress_history")
    suspend fun clear()

    @Query("UPDATE reading_progress_history SET bookId = :newBookId WHERE bookId = :oldBookId")
    suspend fun reassignBook(oldBookId: String, newBookId: String)
}

@Dao
interface ReadingGoalDao {
    @Query("SELECT * FROM reading_goals ORDER BY year DESC")
    fun observeAll(): Flow<List<ReadingGoalEntity>>

    @Query("SELECT * FROM reading_goals ORDER BY year DESC")
    suspend fun getAll(): List<ReadingGoalEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(goal: ReadingGoalEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<ReadingGoalEntity>)

    @Query("DELETE FROM reading_goals")
    suspend fun clear()
}
