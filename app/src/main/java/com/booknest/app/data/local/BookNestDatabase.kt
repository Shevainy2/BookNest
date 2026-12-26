package com.booknest.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        BookEntity::class, ChapterEntity::class, ShelfEntity::class, ShelfBookEntity::class,
        CollectionEntity::class, CollectionBookEntity::class, BookmarkEntity::class,
        AnnotationEntity::class, ReadingSessionEntity::class,
        DiaryNoteEntity::class, DiaryQuoteEntity::class, ReadingProgressEntity::class,
        ReadingGoalEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class BookNestDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun chapterDao(): ChapterDao
    abstract fun shelfDao(): ShelfDao
    abstract fun collectionDao(): CollectionDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun annotationDao(): AnnotationDao
    abstract fun sessionDao(): ReadingSessionDao
    abstract fun diaryNoteDao(): DiaryNoteDao
    abstract fun diaryQuoteDao(): DiaryQuoteDao
    abstract fun readingProgressDao(): ReadingProgressDao
    abstract fun readingGoalDao(): ReadingGoalDao
}
