package com.booknest.app.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.booknest.app.domain.model.STATUS_WANT

@Entity(
    tableName = "books",
    indices = [Index("contentHash"), Index("lastOpenedAt")]
)
data class BookEntity(
    @PrimaryKey val id: String,
    val title: String,
    val author: String = "",
    val description: String = "",
    val genres: String = "",
    val series: String? = null,
    val seriesIndex: Float? = null,
    val language: String? = null,
    val publisher: String? = null,
    val year: Int? = null,
    val isbn: String? = null,
    val format: String,
    val filePath: String,
    /** Actual file name, needed because SAF URIs do not expose a filesystem path. */
    val fileName: String? = null,
    val coverPath: String? = null,
    val fileSize: Long = 0L,
    val contentHash: String = "",
    val addedAt: Long = System.currentTimeMillis(),
    val lastOpenedAt: Long? = null,
    val status: String = STATUS_WANT,
    val progress: Float = 0f,
    val currentChapter: Int = 0,
    val currentBlock: Int = 0,
    val currentChar: Int = 0,
    val rating: Int = 0,
    val review: String = "",
    val favorite: Boolean = false,
    val startedAt: Long? = null,
    val finishedAt: Long? = null,
    val updatedAt: Long = addedAt,
    val chapterCount: Int = 0
)

@Entity(
    tableName = "chapters",
    primaryKeys = ["bookId", "chapterIndex"],
    foreignKeys = [ForeignKey(
        entity = BookEntity::class,
        parentColumns = ["id"],
        childColumns = ["bookId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("bookId")]
)
data class ChapterEntity(
    val bookId: String,
    val chapterIndex: Int,
    val title: String,
    val blocksJson: String,
    val anchor: String? = null
)

@Entity(tableName = "shelves")
data class ShelfEntity(
    @PrimaryKey val id: String,
    val name: String,
    val nameKey: String? = null,
    val icon: String = "auto_stories",
    val builtIn: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "shelf_books",
    primaryKeys = ["shelfId", "bookId"],
    foreignKeys = [
        ForeignKey(entity = ShelfEntity::class, parentColumns = ["id"], childColumns = ["shelfId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = BookEntity::class, parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE)
    ],
    indices = [Index("shelfId"), Index("bookId")]
)
data class ShelfBookEntity(
    val shelfId: String,
    val bookId: String,
    val position: Int = 0
)

@Entity(tableName = "collections")
data class CollectionEntity(
    @PrimaryKey val id: String,
    val name: String,
    val nameKey: String? = null,
    val kind: String = "MANUAL",
    val rulesJson: String? = null,
    val coverBookId: String? = null,
    val coverPath: String? = null,
    val builtIn: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "collection_books",
    primaryKeys = ["collectionId", "bookId"],
    foreignKeys = [
        ForeignKey(entity = CollectionEntity::class, parentColumns = ["id"], childColumns = ["collectionId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = BookEntity::class, parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE)
    ],
    indices = [Index("collectionId"), Index("bookId")]
)
data class CollectionBookEntity(
    val collectionId: String,
    val bookId: String,
    val position: Int = 0
)

@Entity(
    tableName = "bookmarks",
    foreignKeys = [ForeignKey(entity = BookEntity::class, parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("bookId")]
)
data class BookmarkEntity(
    @PrimaryKey val id: String,
    val bookId: String,
    val chapterIndex: Int,
    val blockIndex: Int = 0,
    val charOffset: Int = 0,
    val title: String = "",
    val excerpt: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "annotations",
    foreignKeys = [ForeignKey(entity = BookEntity::class, parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("bookId")]
)
data class AnnotationEntity(
    @PrimaryKey val id: String,
    val bookId: String,
    val chapterIndex: Int,
    val blockIndex: Int,
    val startOffset: Int,
    val endOffset: Int,
    val selectedText: String,
    val color: String = "amber",
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "reading_sessions",
    foreignKeys = [ForeignKey(entity = BookEntity::class, parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("bookId"), Index("startedAt")]
)
data class ReadingSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val bookId: String,
    val startedAt: Long,
    val endedAt: Long,
    val durationSeconds: Long,
    val charsRead: Long = 0L
)

/** Free-form diary note (including notes transferred from the standalone ReaderDiary app). */
@Entity(
    tableName = "diary_notes",
    foreignKeys = [ForeignKey(entity = BookEntity::class, parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("bookId"), Index("createdAt")]
)
data class DiaryNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val bookId: String,
    val text: String,
    val page: Int? = null,
    val chapter: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "diary_quotes",
    foreignKeys = [ForeignKey(entity = BookEntity::class, parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("bookId"), Index("createdAt")]
)
data class DiaryQuoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val bookId: String,
    val text: String,
    val page: Int? = null,
    val chapter: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/** Snapshot of the reader progress, used for the diary timeline and yearly pages goal. */
@Entity(
    tableName = "reading_progress_history",
    foreignKeys = [ForeignKey(entity = BookEntity::class, parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("bookId"), Index("recordedAt")]
)
data class ReadingProgressEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val bookId: String,
    val page: Int,
    val totalPages: Int? = null,
    val recordedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "reading_goals")
data class ReadingGoalEntity(
    @PrimaryKey val year: Int,
    val targetBooks: Int? = null,
    val targetPages: Int? = null,
    val personalGoal: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

/** True only when the book has an actual readable file. Imported diary-only records have none. */
fun BookEntity.hasReadableFile(): Boolean =
    filePath.isNotBlank() && (
        filePath.startsWith("content://") ||
            runCatching { java.io.File(filePath).isFile }.getOrDefault(false)
        )

/** Diary-only records created by the ReaderDiary importer (never real BookNest books). */
fun BookEntity.isReaderDiaryOnlyImport(): Boolean = id.startsWith("rd_") && filePath.isBlank()
