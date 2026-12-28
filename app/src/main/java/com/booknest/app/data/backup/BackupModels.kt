package com.booknest.app.data.backup

import com.booknest.app.data.local.AnnotationEntity
import com.booknest.app.data.local.BookEntity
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
import com.booknest.app.domain.model.AppSettings

data class BackupPayload(
    val schemaVersion: Int = 1,
    val createdAt: Long = System.currentTimeMillis(),
    val appVersion: String = "",
    val books: List<BookEntity> = emptyList(),
    val chapters: List<ChapterEntity> = emptyList(),
    val shelves: List<ShelfEntity> = emptyList(),
    val shelfBooks: List<ShelfBookEntity> = emptyList(),
    val collections: List<CollectionEntity> = emptyList(),
    val collectionBooks: List<CollectionBookEntity> = emptyList(),
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val annotations: List<AnnotationEntity> = emptyList(),
    val sessions: List<ReadingSessionEntity> = emptyList(),
    val diaryNotes: List<DiaryNoteEntity> = emptyList(),
    val diaryQuotes: List<DiaryQuoteEntity> = emptyList(),
    val progressHistory: List<ReadingProgressEntity> = emptyList(),
    val readingGoals: List<ReadingGoalEntity> = emptyList(),
    val settings: AppSettings? = null,
    val files: Map<String, String>? = null
)

data class BackupEnvelope(
    val format: String = "booknest-backup",
    val version: Int = 1,
    val sha256: String = "",
    val payload: BackupPayload = BackupPayload(),
    val embeddedFiles: List<BackupFileInfo>? = null
)

data class BackupFileInfo(val path: String, val size: Long)

data class BackupSummary(
    val valid: Boolean,
    val createdAt: Long = 0L,
    val appVersion: String = "",
    val bookCount: Int = 0,
    val bookmarkCount: Int = 0,
    val annotationCount: Int = 0,
    val collectionCount: Int = 0,
    val sessionCount: Int = 0,
    val hasFiles: Boolean = false,
    val includedFileCount: Int = 0,
    val includedBytes: Long = 0L,
    val error: String? = null
)

sealed interface BackupResult {
    data class Success(val summary: BackupSummary, val file: String? = null) : BackupResult
    data class Error(val message: String, val detail: String = "") : BackupResult
}

data class BackupValidation(val summary: BackupSummary, val envelope: BackupEnvelope?)

/** Progress of a user-visible backup operation. A null fraction means indeterminate work. */
data class BackupProgress(val message: String, val fraction: Float? = null)
