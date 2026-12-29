package com.booknest.app.data.storage

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import androidx.room.withTransaction
import com.booknest.app.data.local.BookEntity
import com.booknest.app.data.local.BookNestDatabase
import com.booknest.app.data.prefs.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class StoredBookFile(val locator: String, val fileName: String)

data class LibraryFolderInfo(
    val uri: Uri,
    val name: String?,
    val pathHint: String?,
    val available: Boolean
)

data class LibraryMoveResult(
    val success: Boolean,
    val movedBooks: Int = 0,
    val missingBooks: Int = 0,
    val cleanupFailures: Int = 0,
    val error: String? = null
)

/**
 * Owns the location of managed book files. The database, covers and reading data always
 * stay inside the app sandbox; only the book documents can live in a user-chosen SAF tree.
 *
 * Every mutating operation is serialized. A move first copies and verifies all files, updates
 * the storage locators in one Room transaction, switches the selected folder, and only then
 * deletes old copies. A failure or cancellation rolls the new copies back and leaves the old
 * library untouched.
 */
@Singleton
class LibraryStorage @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val database: BookNestDatabase
) {
    private val operationMutex = Mutex()
    private val resolver get() = context.contentResolver

    fun internalBooksDir(): File = File(context.filesDir, "books").apply { mkdirs() }

    suspend fun currentTreeUri(): Uri? = treeUriFrom(settingsRepository.current().libraryFolderUri)

    fun treeUriFrom(value: String?): Uri? =
        value?.takeIf { it.isNotBlank() }?.let { runCatching { Uri.parse(it) }.getOrNull() }

    fun describeFolder(uri: Uri): LibraryFolderInfo {
        val tree = runCatching { DocumentFile.fromTreeUri(context, uri) }.getOrNull()
        val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull().orEmpty()
        val path = docId.substringAfter(':', "").takeIf { it.isNotBlank() }
        val name = tree?.name?.takeIf { it.isNotBlank() } ?: path?.substringAfterLast('/')
        val available = tree != null && runCatching { tree.exists() && tree.canWrite() }.getOrDefault(false)
        return LibraryFolderInfo(uri, name, path, available)
    }

    fun isReadableTree(uri: Uri): Boolean {
        val tree = runCatching { DocumentFile.fromTreeUri(context, uri) }.getOrNull() ?: return false
        return runCatching { tree.exists() && tree.canRead() }.getOrDefault(false)
    }

    /** Consumes [source] on success; callers must delete it themselves after a null result. */
    suspend fun persistImportedFile(source: File, storedName: String): StoredBookFile? =
        withContext(Dispatchers.IO) {
            operationMutex.withLock {
                val treeUri = currentTreeUri()
                if (treeUri == null) {
                    moveIntoInternal(source, storedName)
                } else {
                    copyIntoTree(source, treeUri, storedName)?.also { source.delete() }
                }
            }
        }

    suspend fun moveLibrary(
        targetTreeUri: Uri?,
        onProgress: (doneBytes: Long, totalBytes: Long, title: String) -> Unit = { _, _, _ -> }
    ): LibraryMoveResult = withContext(Dispatchers.IO) {
        operationMutex.withLock {
            val targetInfo = targetTreeUri?.let { describeFolder(it) }
            if (targetInfo != null && !targetInfo.available) {
                return@withLock LibraryMoveResult(false, error = "Папка недоступна для записи")
            }

            val books = database.bookDao().getAll()
            val sourceTree = currentTreeUri()
            if (sourceTree != null && !isReadableTree(sourceTree) &&
                books.any { isContentLocator(it.filePath) }
            ) {
                return@withLock LibraryMoveResult(false, error = "Текущая папка библиотеки недоступна")
            }
            var missingBooks = 0
            var totalBytes = 0L
            val plans = ArrayList<MovePlan>()
            for (book in books) {
                val locator = book.filePath
                if (locator.isBlank()) continue
                if (!bookFileExists(context, locator)) {
                    missingBooks++
                    continue
                }
                val sourceName = book.fileName?.takeIf { it.isNotBlank() }
                    ?: bookFileDisplayName(context, locator)
                val size = bookFileSize(context, locator) ?: book.fileSize.coerceAtLeast(0L)
                if (locatorInTarget(locator, targetTreeUri)) {
                    plans += MovePlan(book, locator, locator, book.fileName ?: sourceName, false, 0L)
                } else {
                    val displayName = sharedFileDisplayName(sourceName)
                    val safeDisplay = safeBookFileName(displayName)
                    val newName = if (targetTreeUri == null) {
                        "${UUID.randomUUID()}_$safeDisplay"
                    } else {
                        safeDisplay
                    }
                    plans += MovePlan(book, locator, "", newName, true, size)
                    totalBytes += size
                }
            }

            onProgress(0L, totalBytes, "")
            val copied = ArrayList<MovePlan>()
            var doneBytes = 0L
            try {
                for (plan in plans.filter { it.needsCopy }) {
                    val stored = if (targetTreeUri == null) {
                        copyLocatorToInternal(plan.oldLocator, plan.newFileName, plan.size)
                    } else {
                        copyLocatorToTree(plan.oldLocator, targetTreeUri, plan.newFileName, plan.size)
                    } ?: throw IOException("Не удалось скопировать файл «${plan.book.title}»")
                    copied += plan.copy(newLocator = stored.locator, newFileName = stored.fileName)
                    doneBytes += plan.size
                    onProgress(doneBytes, totalBytes, plan.book.title)
                }

                val finalPlans = plans.map { plan ->
                    copied.firstOrNull { it.book.id == plan.book.id } ?: plan
                }
                val changed = finalPlans.filter {
                    it.book.filePath != it.newLocator || (it.book.fileName ?: "") != it.newFileName
                }
                database.withTransaction {
                    for (plan in changed) {
                        database.bookDao().updateFilePathAndName(plan.book.id, plan.newLocator, plan.newFileName)
                    }
                }
                try {
                    settingsRepository.update { settings ->
                        settings.copy(libraryFolderUri = targetTreeUri?.toString())
                    }
                } catch (e: Exception) {
                    database.withTransaction {
                        for (plan in changed) {
                            database.bookDao().updateFilePathAndName(
                                plan.book.id,
                                plan.book.filePath,
                                plan.book.fileName
                            )
                        }
                    }
                    throw e
                }

                val finalLocators = finalPlans.map { it.newLocator }.toSet()
                var cleanupFailures = 0
                for (plan in changed) {
                    if (plan.book.filePath == plan.newLocator) continue
                    if (plan.book.filePath in finalLocators) continue
                    if (!deleteManagedFileUnlocked(plan.book.filePath)) cleanupFailures++
                }
                LibraryMoveResult(
                    success = true,
                    movedBooks = plans.count { it.needsCopy },
                    missingBooks = missingBooks,
                    cleanupFailures = cleanupFailures
                )
            } catch (e: CancellationException) {
                for (plan in copied) deleteManagedFileUnlocked(plan.newLocator)
                throw e
            } catch (e: Exception) {
                for (plan in copied) deleteManagedFileUnlocked(plan.newLocator)
                Log.w("LibraryStorage", "Library move failed", e)
                LibraryMoveResult(false, error = e.message ?: "Не удалось перенести библиотеку")
            }
        }
    }

    suspend fun deleteManagedFile(locator: String): Boolean =
        withContext(Dispatchers.IO) {
            operationMutex.withLock { deleteManagedFileUnlocked(locator) }
        }

    suspend fun deleteAllManagedFiles() = withContext(Dispatchers.IO) {
        operationMutex.withLock {
            database.bookDao().getAll().forEach { book ->
                if (book.filePath.isNotBlank()) deleteManagedFileUnlocked(book.filePath)
            }
        }
    }

    private fun deleteManagedFileUnlocked(locator: String): Boolean {
        if (locator.isBlank()) return true
        return if (isContentLocator(locator)) {
            runCatching {
                DocumentFile.fromSingleUri(context, Uri.parse(locator))?.delete() == true
            }.getOrDefault(false)
        } else {
            val file = File(locator)
            !file.exists() || file.delete()
        }
    }

    private fun locatorInTarget(locator: String, targetTreeUri: Uri?): Boolean {
        return if (targetTreeUri == null) {
            !isContentLocator(locator) && runCatching {
                File(locator).canonicalFile.parentFile == internalBooksDir().canonicalFile
            }.getOrDefault(false)
        } else {
            if (!isContentLocator(locator)) return false
            runCatching {
                val locatorUri = Uri.parse(locator)
                DocumentsContract.getTreeDocumentId(locatorUri) ==
                    DocumentsContract.getTreeDocumentId(targetTreeUri)
            }.getOrDefault(false)
        }
    }

    private fun moveIntoInternal(source: File, storedName: String): StoredBookFile? {
        val dir = internalBooksDir()
        val target = File(dir, storedName)
        val expected = source.length()
        if (target.exists() || expected <= 0L) return null
        val renamed = runCatching { source.renameTo(target) }.getOrDefault(false)
        if (!renamed) {
            val temp = File(dir, ".${UUID.randomUUID()}.part")
            try {
                source.inputStream().buffered().use { input ->
                    temp.outputStream().buffered().use { output -> input.copyTo(output, 64 * 1024) }
                }
                if (temp.length() != expected || target.exists() || !temp.renameTo(target)) {
                    throw IOException("Не удалось сохранить файл во внутренней папке")
                }
            } catch (e: Exception) {
                temp.delete()
                target.delete()
                Log.w("LibraryStorage", "Cannot persist imported file", e)
                return null
            }
            source.delete()
        }
        if (!target.isFile || target.length() != expected) {
            target.delete()
            return null
        }
        return StoredBookFile(target.absolutePath, target.name)
    }

    private fun copyIntoTree(source: File, treeUri: Uri, storedName: String): StoredBookFile? {
        val root = runCatching { DocumentFile.fromTreeUri(context, treeUri) }.getOrNull()
        if (root == null || !root.exists() || !root.canWrite()) return null
        val expected = source.length()
        val displayName = safeBookFileName(sharedFileDisplayName(storedName))
        val targetName = uniqueChildName(root, displayName)
        val document = runCatching {
            root.createFile(bookFileMimeType(targetName), targetName)
        }.getOrNull() ?: return null
        return try {
            val output = resolver.openOutputStream(document.uri, "wt")
                ?: throw IOException("Не удалось открыть файл для записи")
            output.buffered().use { out ->
                source.inputStream().buffered().use { input -> input.copyTo(out, 64 * 1024) }
            }
            verifyWrittenSize(document.uri, expected)
            StoredBookFile(document.uri.toString(), document.name?.takeIf { it.isNotBlank() } ?: targetName)
        } catch (e: Exception) {
            runCatching { document.delete() }
            Log.w("LibraryStorage", "Cannot write book to selected folder", e)
            null
        }
    }

    private fun copyLocatorToInternal(locator: String, targetName: String, expectedSize: Long): StoredBookFile? {
        val dir = internalBooksDir()
        val target = File(dir, targetName)
        if (target.exists()) return null
        val temp = File(dir, ".${UUID.randomUUID()}.part")
        return try {
            val input = openBookInputStream(context, locator)
                ?: throw IOException("Не удалось открыть исходный файл")
            input.buffered().use { source ->
                temp.outputStream().buffered().use { output -> source.copyTo(output, 64 * 1024) }
            }
            if (expectedSize > 0 && temp.length() != expectedSize) {
                throw IOException("Размер скопированного файла не совпадает")
            }
            if (target.exists() || !temp.renameTo(target)) {
                throw IOException("Не удалось сохранить файл во внутренней папке")
            }
            StoredBookFile(target.absolutePath, target.name)
        } catch (e: Exception) {
            temp.delete()
            target.delete()
            Log.w("LibraryStorage", "Cannot move book into internal storage", e)
            null
        }
    }

    private fun copyLocatorToTree(
        locator: String,
        targetTreeUri: Uri,
        targetName: String,
        expectedSize: Long
    ): StoredBookFile? {
        val root = runCatching { DocumentFile.fromTreeUri(context, targetTreeUri) }.getOrNull()
        if (root == null || !root.exists() || !root.canWrite()) return null
        val finalName = uniqueChildName(root, targetName)
        val document = runCatching {
            root.createFile(bookFileMimeType(finalName), finalName)
        }.getOrNull() ?: return null
        return try {
            val input = openBookInputStream(context, locator)
                ?: throw IOException("Не удалось открыть исходный файл")
            val output = resolver.openOutputStream(document.uri, "wt")
                ?: throw IOException("Не удалось открыть файл для записи")
            output.buffered().use { out ->
                input.buffered().use { source ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = source.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                    }
                }
            }
            verifyWrittenSize(document.uri, expectedSize)
            StoredBookFile(document.uri.toString(), document.name?.takeIf { it.isNotBlank() } ?: finalName)
        } catch (e: Exception) {
            runCatching { document.delete() }
            Log.w("LibraryStorage", "Cannot move book to selected folder", e)
            null
        }
    }

    private fun verifyWrittenSize(uri: Uri, expectedSize: Long) {
        if (expectedSize <= 0L) return
        val actual = runCatching {
            resolver.openFileDescriptor(uri, "r")?.use { it.statSize }
        }.getOrNull() ?: bookFileSize(context, uri.toString())
        if (actual != null && actual != expectedSize) {
            throw IOException("Размер скопированного файла не совпадает")
        }
    }

    private fun uniqueChildName(root: DocumentFile, requestedName: String): String {
        val safeName = safeBookFileName(requestedName)
        if (root.findFile(safeName) == null) return safeName
        val lower = safeName.lowercase()
        val extension = when {
            lower.endsWith(".fb2.zip") -> safeName.takeLast(8)
            '.' in safeName -> "." + safeName.substringAfterLast('.')
            else -> ""
        }
        val base = safeName.dropLast(extension.length)
        for (index in 2..999) {
            val candidate = "$base ($index)$extension"
            if (root.findFile(candidate) == null) return safeBookFileName(candidate)
        }
        return safeBookFileName("${base}_${UUID.randomUUID()}$extension")
    }

    private data class MovePlan(
        val book: BookEntity,
        val oldLocator: String,
        val newLocator: String,
        val newFileName: String,
        val needsCopy: Boolean,
        val size: Long
    )
}
