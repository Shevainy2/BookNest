package com.booknest.app.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.booknest.app.data.local.AnnotationDao
import com.booknest.app.data.local.BookDao
import com.booknest.app.data.local.BookNestDatabase
import com.booknest.app.data.local.BookmarkDao
import com.booknest.app.data.local.ChapterDao
import com.booknest.app.data.local.CollectionDao
import com.booknest.app.data.local.DiaryNoteDao
import com.booknest.app.data.local.DiaryQuoteDao
import com.booknest.app.data.local.ReadingGoalDao
import com.booknest.app.data.local.ReadingProgressDao
import com.booknest.app.data.local.ReadingSessionDao
import com.booknest.app.data.local.ShelfDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

val BOOKNEST_MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `diary_notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`bookId` TEXT NOT NULL, `text` TEXT NOT NULL, `page` INTEGER, `chapter` TEXT, " +
                "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                "FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_diary_notes_bookId` ON `diary_notes` (`bookId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_diary_notes_createdAt` ON `diary_notes` (`createdAt`)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `diary_quotes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`bookId` TEXT NOT NULL, `text` TEXT NOT NULL, `page` INTEGER, `chapter` TEXT, " +
                "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                "FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_diary_quotes_bookId` ON `diary_quotes` (`bookId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_diary_quotes_createdAt` ON `diary_quotes` (`createdAt`)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `reading_progress_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`bookId` TEXT NOT NULL, `page` INTEGER NOT NULL, `totalPages` INTEGER, `recordedAt` INTEGER NOT NULL, " +
                "FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_progress_history_bookId` ON `reading_progress_history` (`bookId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_progress_history_recordedAt` ON `reading_progress_history` (`recordedAt`)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `reading_goals` (`year` INTEGER NOT NULL, `targetBooks` INTEGER, " +
                "`targetPages` INTEGER, `personalGoal` TEXT, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`year`))"
        )
    }
}

val BOOKNEST_MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `books` ADD COLUMN `fileName` TEXT")
    }
}

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): BookNestDatabase =
        Room.databaseBuilder(context, BookNestDatabase::class.java, "booknest.db")
            .setJournalMode(androidx.room.RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .addMigrations(BOOKNEST_MIGRATION_1_2, BOOKNEST_MIGRATION_2_3)
            .build()

    @Provides fun provideBookDao(db: BookNestDatabase): BookDao = db.bookDao()
    @Provides fun provideChapterDao(db: BookNestDatabase): ChapterDao = db.chapterDao()
    @Provides fun provideShelfDao(db: BookNestDatabase): ShelfDao = db.shelfDao()
    @Provides fun provideCollectionDao(db: BookNestDatabase): CollectionDao = db.collectionDao()
    @Provides fun provideBookmarkDao(db: BookNestDatabase): BookmarkDao = db.bookmarkDao()
    @Provides fun provideAnnotationDao(db: BookNestDatabase): AnnotationDao = db.annotationDao()
    @Provides fun provideSessionDao(db: BookNestDatabase): ReadingSessionDao = db.sessionDao()
    @Provides fun provideDiaryNoteDao(db: BookNestDatabase): DiaryNoteDao = db.diaryNoteDao()
    @Provides fun provideDiaryQuoteDao(db: BookNestDatabase): DiaryQuoteDao = db.diaryQuoteDao()
    @Provides fun provideReadingProgressDao(db: BookNestDatabase): ReadingProgressDao = db.readingProgressDao()
    @Provides fun provideReadingGoalDao(db: BookNestDatabase): ReadingGoalDao = db.readingGoalDao()
}
