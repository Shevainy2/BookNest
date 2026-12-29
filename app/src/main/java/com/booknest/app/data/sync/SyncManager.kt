package com.booknest.app.data.sync

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.booknest.app.data.JsonCodec
import com.booknest.app.data.backup.BackupManager
import com.booknest.app.data.backup.BackupPayload
import com.booknest.app.data.backup.BackupProgress
import com.booknest.app.data.backup.BackupResult
import com.booknest.app.data.backup.BackupSummary
import com.booknest.app.data.backup.BackupValidation
import com.booknest.app.data.local.AnnotationEntity
import com.booknest.app.data.local.BookEntity
import com.booknest.app.data.local.BookNestDatabase
import com.booknest.app.data.local.BookmarkEntity
import com.booknest.app.data.local.CollectionBookEntity
import com.booknest.app.data.local.CollectionEntity
import com.booknest.app.data.local.ReadingSessionEntity
import com.booknest.app.data.local.ShelfBookEntity
import com.booknest.app.data.local.ShelfEntity
import com.booknest.app.data.prefs.SettingsRepository
import com.booknest.app.data.storage.bookFileExists
import com.booknest.app.domain.model.SyncConflict
import com.booknest.app.domain.model.SyncResolution
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

data class SyncInspection(
    val validation: BackupValidation,
    val conflicts: List<SyncConflict> = emptyList(),
    val remoteBookCount: Int = 0,
    val newBookCount: Int = 0,
    val localBookCount: Int = 0
)

/**
 * Offline-first folder sync. The cloud-neutral snapshot format is shared with backup.
 * Remote changes are merged per book; a differing reading position is never chosen silently.
 */
@Singleton
class SyncManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: BookNestDatabase,
    private val backupManager: BackupManager,
    private val settingsRepository: SettingsRepository
) {
    suspend fun export(
        treeUri: Uri,
        includeFiles: Boolean,
        onProgress: (BackupProgress) -> Unit = {}
    ): BackupResult = withContext(Dispatchers.IO) {
        try {
            val existing = findNamedChild(treeUri, SYNC_FILE_NAME)
            val target = existing ?: run {
                val target = DocumentsContract.createDocument(
                    context.contentResolver, rootDocumentUri(treeUri), "application/zip", SYNC_FILE_NAME
                ) ?: throw IllegalStateException("Не удалось создать файл в выбранной папке")
                target
            }
            val summary = context.contentResolver.openOutputStream(target, "wt")?.buffered()?.use { out ->
                backupManager.exportSyncArchiveToStream(includeFiles, out, onProgress)
            } ?: throw IllegalStateException("Не удалось открыть файл для записи")
            BackupResult.Success(summary)
        } catch (e: OutOfMemoryError) {
            BackupResult.Error("Недостаточно памяти для синхронизации")
        } catch (e: Exception) {
            BackupResult.Error("Не удалось сохранить данные в выбранную папку", e.message ?: "")
        }
    }

    suspend fun inspect(
        treeUri: Uri,
        onProgress: (BackupProgress) -> Unit = {}
    ): SyncInspection = withContext(Dispatchers.IO) {
        val syncUri = findSyncUri(treeUri)
            ?: return@withContext SyncInspection(BackupValidation(BackupSummary(false, error = "В папке нет файла синхронизации"), null))
        val validation = backupManager.validateUri(syncUri, onProgress)
        val payload = validation.envelope?.payload
        if (!validation.summary.valid || payload == null) return@withContext SyncInspection(validation)
        val local = database.bookDao().getAll()
        SyncInspection(
            validation = validation,
            conflicts = conflicts(local.associateBy { it.id }, payload.books),
            remoteBookCount = payload.books.size,
            newBookCount = payload.books.count { remote -> local.none { it.id == remote.id } },
            localBookCount = local.size
        )
    }

    suspend fun apply(
        treeUri: Uri,
        resolutions: Map<String, SyncResolution>,
        onProgress: (BackupProgress) -> Unit = {}
    ): BackupResult = withContext(Dispatchers.IO) {
        val syncUri = findSyncUri(treeUri)
            ?: return@withContext BackupResult.Error("В папке нет файла синхронизации")
        val validation = backupManager.validateUri(syncUri, onProgress)
        val envelope = validation.envelope
        if (!validation.summary.valid || envelope == null) {
            return@withContext BackupResult.Error(validation.summary.error ?: "Повреждённый файл синхронизации")
        }
        try {
            val remote = envelope.payload
            val localBooks = database.bookDao().getAll().associateBy { it.id }
            val foundConflicts = conflicts(localBooks, remote.books)
            if (foundConflicts.any { it.bookId !in resolutions }) {
                return@withContext BackupResult.Error("Выберите позицию для каждой конфликтной книги")
            }

            val mergedBooks = LinkedHashMap<String, BookEntity>()
            localBooks.forEach { (id, book) -> mergedBooks[id] = book }
            val takenIds = mutableSetOf<String>()
            for (remoteBook in remote.books) {
                val localBook = localBooks[remoteBook.id]
                val takeRemote = when {
                    localBook == null -> true
                    remoteBook.id in resolutions -> resolutions[remoteBook.id] == SyncResolution.TAKE_REMOTE
                    else -> remoteBook.updatedAt > localBook.updatedAt
                }
                if (takeRemote) {
                    val localFile = if (!bookFileExists(context, remoteBook.filePath)) localBook else null
                    val adapted = remoteBook.copy(
                        filePath = localFile?.filePath ?: remoteBook.filePath,
                        fileName = localFile?.fileName ?: remoteBook.fileName,
                        coverPath = if ((remoteBook.coverPath == null || !File(remoteBook.coverPath).exists()) && localBook?.coverPath != null) localBook.coverPath else remoteBook.coverPath
                    )
                    mergedBooks[remoteBook.id] = adapted
                    takenIds += remoteBook.id
                }
            }
            val localChapters = database.chapterDao().getAll()
            val mergedChapters = localChapters.filter { it.bookId !in takenIds } + remote.chapters.filter { it.bookId in takenIds }

            val mergedShelves = LinkedHashMap<String, ShelfEntity>()
            database.shelfDao().getShelves().forEach { mergedShelves[it.id] = it }
            remote.shelves.forEach { if (it.id !in mergedShelves) mergedShelves[it.id] = it }
            val mergedCollections = LinkedHashMap<String, CollectionEntity>()
            database.collectionDao().getCollections().forEach { mergedCollections[it.id] = it }
            remote.collections.forEach { if (it.id !in mergedCollections) mergedCollections[it.id] = it }
            val mergedShelfBooks = LinkedHashMap<Pair<String, String>, ShelfBookEntity>()
            (database.shelfDao().getShelfBooks() + remote.shelfBooks).forEach { item ->
                if (item.shelfId in mergedShelves && item.bookId in mergedBooks) mergedShelfBooks[item.shelfId to item.bookId] = item
            }
            val shelfBooks = mergedShelfBooks.values.groupBy { it.shelfId }.flatMap { (_, items) ->
                items.sortedBy { it.position }.mapIndexed { index, item -> item.copy(position = index) }
            }
            val mergedCollectionBooks = LinkedHashMap<Pair<String, String>, CollectionBookEntity>()
            (database.collectionDao().getCollectionBooks() + remote.collectionBooks).forEach { item ->
                if (item.collectionId in mergedCollections && item.bookId in mergedBooks) mergedCollectionBooks[item.collectionId to item.bookId] = item
            }
            val collectionBooks = mergedCollectionBooks.values.groupBy { it.collectionId }.flatMap { (_, items) ->
                items.sortedBy { it.position }.mapIndexed { index, item -> item.copy(position = index) }
            }
            val bookmarks = LinkedHashMap<String, BookmarkEntity>()
            database.bookmarkDao().getAll().forEach { bookmarks[it.id] = it }
            remote.bookmarks.forEach { if (it.id !in bookmarks && it.bookId in mergedBooks) bookmarks[it.id] = it }
            val annotations = LinkedHashMap<String, AnnotationEntity>()
            database.annotationDao().getAll().forEach { annotations[it.id] = it }
            remote.annotations.forEach { item ->
                if (item.bookId in mergedBooks) {
                    val existing = annotations[item.id]
                    if (existing == null || item.updatedAt > existing.updatedAt) annotations[item.id] = item
                }
            }
            val sessions = database.sessionDao().getAll().toMutableList()
            val sessionKeys = sessions.map { Triple(it.bookId, it.startedAt, it.endedAt) }.toMutableSet()
            remote.sessions.forEach { session ->
                if (session.bookId in mergedBooks) {
                    val key = Triple(session.bookId, session.startedAt, session.endedAt)
                    if (sessionKeys.add(key)) sessions += session.copy(id = 0L)
                }
            }
            val diaryNotes = LinkedHashMap<String, com.booknest.app.data.local.DiaryNoteEntity>()
            database.diaryNoteDao().getAll().forEach { diaryNotes["${it.bookId}|${it.createdAt}|${it.text.hashCode()}"] = it }
            remote.diaryNotes.forEach { item ->
                if (item.bookId in mergedBooks) {
                    val key = "${item.bookId}|${item.createdAt}|${item.text.hashCode()}"
                    val existing = diaryNotes[key]
                    if (existing == null || item.updatedAt > existing.updatedAt) diaryNotes[key] = item.copy(id = 0L)
                }
            }
            val diaryQuotes = LinkedHashMap<String, com.booknest.app.data.local.DiaryQuoteEntity>()
            database.diaryQuoteDao().getAll().forEach { diaryQuotes["${it.bookId}|${it.createdAt}|${it.text.hashCode()}"] = it }
            remote.diaryQuotes.forEach { item ->
                if (item.bookId in mergedBooks) {
                    val key = "${item.bookId}|${item.createdAt}|${item.text.hashCode()}"
                    val existing = diaryQuotes[key]
                    if (existing == null || item.updatedAt > existing.updatedAt) diaryQuotes[key] = item.copy(id = 0L)
                }
            }
            val progressHistory = LinkedHashMap<String, com.booknest.app.data.local.ReadingProgressEntity>()
            database.readingProgressDao().getAll().forEach {
                progressHistory["${it.bookId}|${it.page}|${it.totalPages}|${it.recordedAt}"] = it
            }
            remote.progressHistory.forEach { item ->
                if (item.bookId in mergedBooks) {
                    val key = "${item.bookId}|${item.page}|${item.totalPages}|${item.recordedAt}"
                    if (key !in progressHistory) progressHistory[key] = item.copy(id = 0L)
                }
            }
            val readingGoals = LinkedHashMap<Int, com.booknest.app.data.local.ReadingGoalEntity>()
            database.readingGoalDao().getAll().forEach { readingGoals[it.year] = it }
            remote.readingGoals.forEach { item ->
                val existing = readingGoals[item.year]
                if (existing == null || item.updatedAt > existing.updatedAt) readingGoals[item.year] = item
            }
            val merged = BackupPayload(
                createdAt = System.currentTimeMillis(), appVersion = remote.appVersion,
                books = mergedBooks.values.toList(), chapters = mergedChapters,
                shelves = mergedShelves.values.toList(), shelfBooks = shelfBooks,
                collections = mergedCollections.values.toList(), collectionBooks = collectionBooks,
                bookmarks = bookmarks.values.toList(), annotations = annotations.values.toList(),
                sessions = sessions, diaryNotes = diaryNotes.values.toList(),
                diaryQuotes = diaryQuotes.values.toList(), progressHistory = progressHistory.values.toList(),
                readingGoals = readingGoals.values.toList(), settings = null, files = remote.files
            )
            val result = if (envelope.embeddedFiles != null) {
                val input = context.contentResolver.openInputStream(syncUri)
                    ?: return@withContext BackupResult.Error("Не удалось открыть архив синхронизации")
                input.use {
                    backupManager.applyArchivePayload(
                        it, envelope.embeddedFiles.orEmpty(), merged, validation.summary,
                        restoreSettings = false, onProgress = onProgress
                    )
                }
            } else {
                backupManager.applyPayload(merged, validation.summary, restoreSettings = false, onProgress = onProgress)
            }
            if (result is BackupResult.Success) {
                settingsRepository.update { it.copy(lastBackupAt = System.currentTimeMillis()) }
            }
            result
        } catch (e: OutOfMemoryError) {
            BackupResult.Error("Недостаточно памяти для синхронизации")
        } catch (e: Exception) {
            BackupResult.Error("Не удалось применить синхронизацию", e.message ?: "")
        }
    }

    private fun conflicts(local: Map<String, BookEntity>, remote: List<BookEntity>): List<SyncConflict> {
        return remote.mapNotNull { rb ->
            val lb = local[rb.id] ?: return@mapNotNull null
            if (abs(lb.progress - rb.progress) >= 0.001f) {
                SyncConflict(rb.id, rb.title, lb.progress, rb.progress, lb.updatedAt, rb.updatedAt)
            } else null
        }
    }

    private fun rootDocumentUri(treeUri: Uri): Uri =
        DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))

    private fun findSyncUri(treeUri: Uri): Uri? =
        findNamedChild(treeUri, SYNC_FILE_NAME) ?: findNamedChild(treeUri, SYNC_FILE_NAME_LEGACY)

    private fun findNamedChild(treeUri: Uri, displayName: String): Uri? {
        val rootId = DocumentsContract.getTreeDocumentId(treeUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, rootId)
        context.contentResolver.query(
            childrenUri,
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                if (cursor.getString(1) == displayName) {
                    return DocumentsContract.buildDocumentUriUsingTree(treeUri, cursor.getString(0))
                }
            }
        }
        return null
    }

    companion object {
        const val SYNC_FILE_NAME = "booknest-sync.zip"
        const val SYNC_FILE_NAME_LEGACY = "booknest-sync.json"
    }
}
