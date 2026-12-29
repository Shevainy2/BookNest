package com.booknest.app.data.importer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.booknest.app.data.JsonCodec
import com.booknest.app.data.local.BookEntity
import com.booknest.app.data.local.ChapterEntity
import com.booknest.app.data.repository.LibraryRepository
import com.booknest.app.data.storage.LibraryStorage
import com.booknest.app.data.storage.StoredBookFile
import com.booknest.app.data.storage.safeBookFileName
import com.booknest.app.domain.BookCoverGenerator
import com.booknest.app.domain.model.ImportError
import com.booknest.app.domain.model.ImportResult
import com.booknest.app.domain.model.STATUS_WANT
import com.booknest.formats.BookFormat
import com.booknest.formats.BookFormatException
import com.booknest.formats.BookFormats
import com.booknest.formats.ContentBlock
import com.booknest.formats.ParsedBook
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

@Singleton
class BookImportManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: LibraryRepository,
    private val libraryStorage: LibraryStorage
) {
    fun nameForUri(uri: Uri): String {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val name = c.getString(0)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "book"
    }

    suspend fun importUri(uri: Uri, onStage: (String) -> Unit = {}): ImportResult {
        val displayName = nameForUri(uri)
        return try {
            onStage("copying")
            val input = context.contentResolver.openInputStream(uri)
                ?: return ImportResult.Failure(displayName, ImportError.IO, "Cannot open stream")
            input.use { importStream(displayName, it, onStage = onStage) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: SecurityException) {
            ImportResult.Failure(displayName, ImportError.IO, e.message ?: "")
        } catch (e: Exception) {
            ImportResult.Failure(displayName, ImportError.IO, e.message ?: "")
        }
    }

    /** Adds a real book file to an existing diary-only record, keeping all its diary data. */
    suspend fun attachUri(bookId: String, uri: Uri, onStage: (String) -> Unit = {}): ImportResult {
        val displayName = nameForUri(uri)
        return try {
            onStage("copying")
            val input = context.contentResolver.openInputStream(uri)
                ?: return ImportResult.Failure(displayName, ImportError.IO, "Cannot open stream")
            input.use { importStream(displayName, it, attachToBookId = bookId, onStage = onStage) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: SecurityException) {
            ImportResult.Failure(displayName, ImportError.IO, e.message ?: "")
        } catch (e: Exception) {
            ImportResult.Failure(displayName, ImportError.IO, e.message ?: "")
        }
    }

    /**
     * Copies the stream into an app-managed file while hashing; the caller keeps ownership of [input].
     */
    suspend fun importStream(
        fileName: String, input: InputStream, attachToBookId: String? = null,
        onStage: (String) -> Unit = {}
    ): ImportResult =
        withContext(Dispatchers.IO) {
            val safeName = safeBookFileName(fileName)
            val storedName = "${UUID.randomUUID()}_$safeName"
            val temp = File(File(context.cacheDir, "imports").apply { mkdirs() }, storedName)
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            try {
                temp.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        total += read
                        if (total > MAX_FILE_BYTES) throw BookFormatException("Файл слишком большой")
                    }
                }
                if (total == 0L) {
                    temp.delete()
                    return@withContext ImportResult.Failure(fileName, ImportError.EMPTY)
                }
                val hash = digest.digest().joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
                repository.findDuplicate(hash)?.let { existing ->
                    temp.delete()
                    if (attachToBookId == null || attachToBookId == existing.id) {
                        return@withContext ImportResult.Duplicate(existing.id, existing.title)
                    }
                    // The same file already exists as another BookNest book. Move the diary
                    // records from the file-less imported duplicate to that real book.
                    return@withContext if (repository.mergeDiaryOnlyBookInto(attachToBookId, existing.id)) {
                        ImportResult.Success(existing.id, existing.title, existing.status)
                    } else {
                        ImportResult.Duplicate(existing.id, existing.title)
                    }
                }
                onStage("parsing")
                finishImport(temp, storedName, safeName, total, hash, onStage, attachToBookId)
            } catch (e: kotlinx.coroutines.CancellationException) {
                temp.delete()
                ImportResult.Cancelled(fileName)
            } catch (e: BookFormatException) {
                temp.delete()
                val text = (e.message ?: "").lowercase()
                val error = when {
                    "поврежд" in text || "corrupt" in text || "xml" in text || "zip" in text || "epub" in text || "fb2" in text -> ImportError.CORRUPTED
                    "слишком" in text || "large" in text || "limit" in text -> ImportError.CORRUPTED
                    "pdf" in text -> ImportError.CORRUPTED
                    else -> ImportError.CORRUPTED
                }
                ImportResult.Failure(fileName, error, e.message ?: "")
            } catch (e: OutOfMemoryError) {
                temp.delete()
                ImportResult.Failure(fileName, ImportError.CORRUPTED, "Out of memory")
            } catch (e: Exception) {
                temp.delete()
                ImportResult.Failure(fileName, ImportError.IO, e.message ?: "")
            }
        }

    private suspend fun finishImport(
        temp: File,
        storedName: String,
        fileName: String,
        total: Long,
        hash: String,
        onStage: (String) -> Unit,
        attachToBookId: String? = null
    ): ImportResult {
        val format = BookFormats.detect(fileName, temp)
        if (format == BookFormat.UNKNOWN) {
            temp.delete()
            return ImportResult.Failure(fileName, ImportError.UNSUPPORTED)
        }
        if (format == BookFormat.PDF) return finishPdf(temp, storedName, fileName, total, hash, onStage, attachToBookId)

        val parsed = BookFormats.parse(temp, format)
        if (parsed.chapters.isEmpty() || parsed.chapters.all { it.blocks.isEmpty() }) {
            temp.delete()
            return ImportResult.Failure(fileName, ImportError.EMPTY)
        }
        onStage("saving")
        return saveParsedBook(temp, storedName, fileName, total, hash, parsed, onStage, attachToBookId)
    }

    private suspend fun saveParsedBook(
        temp: File,
        storedName: String,
        fileName: String,
        total: Long,
        hash: String,
        parsed: ParsedBook,
        onStage: (String) -> Unit,
        attachToBookId: String? = null
    ): ImportResult {
        val id = attachToBookId ?: UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val existing = if (attachToBookId != null) repository.getBook(attachToBookId) else null
        if (attachToBookId != null && existing == null) {
            runCatching { temp.delete() }
            return ImportResult.Failure(fileName, ImportError.IO, "Book not found")
        }
        val title = parsed.metadata.title.trim().ifBlank { titleFromFileName(fileName) }
        val mediaDir = repository.mediaDir(id).apply {
            if (attachToBookId != null) deleteRecursively()
            mkdirs()
        }
        val renamed = mutableMapOf<String, String>()
        var storedFile: StoredBookFile? = null
        try {
            for ((key, bytes) in parsed.media) {
                coroutineContext.ensureActive()
                if (bytes.isEmpty() || bytes.size > MAX_MEDIA_ITEM_BYTES) continue
                val safe = safeMediaName(key)
                if (renamed.values.contains(safe)) continue
                File(mediaDir, safe).writeBytes(bytes)
                renamed[key] = safe
            }
            val chapters = parsed.chapters.mapIndexed { index, chapter ->
                val blocks = chapter.blocks.map { block ->
                    if (block.type == com.booknest.formats.BlockType.IMAGE) {
                        val newKey = block.mediaKey?.let { renamed[it] }
                        if (newKey == null) null else block.copy(mediaKey = newKey)
                    } else block
                }.filterNotNull()
                ChapterEntity(
                    bookId = id,
                    chapterIndex = index,
                    title = chapter.title.ifBlank { "Глава ${index + 1}" },
                    blocksJson = JsonCodec.encodeBlocks(blocks),
                    anchor = chapter.anchor
                )
            }
            val parsedCover = saveCover(id, parsed.cover, parsed.coverExtension, title, parsed.metadata.author)
            val persisted = libraryStorage.persistImportedFile(temp, storedName)
                ?: throw IOException("Не удалось сохранить файл в папке библиотеки")
            storedFile = persisted
            val genresText = parsed.metadata.genres.joinToString(", ") { it.trim() }.trim(',', ' ')
            val entity = if (existing != null) {
                val keptCover = existing.coverPath?.takeIf { File(it).isFile } ?: parsedCover
                existing.copy(
                    title = existing.title.ifBlank { title },
                    author = existing.author.ifBlank { parsed.metadata.author.trim() },
                    description = existing.description.ifBlank { parsed.metadata.description.trim() },
                    genres = existing.genres.ifBlank { genresText },
                    series = existing.series ?: parsed.metadata.series?.trim()?.takeIf { it.isNotEmpty() },
                    seriesIndex = existing.seriesIndex ?: parsed.metadata.seriesIndex,
                    language = existing.language ?: parsed.metadata.language?.trim()?.takeIf { it.isNotEmpty() },
                    publisher = existing.publisher ?: parsed.metadata.publisher?.trim()?.takeIf { it.isNotEmpty() },
                    year = existing.year ?: parsed.metadata.year,
                    isbn = existing.isbn ?: parsed.metadata.isbn?.trim()?.takeIf { it.isNotEmpty() },
                    format = parsed.format.name, filePath = persisted.locator, fileName = persisted.fileName,
                    coverPath = keptCover, fileSize = total, contentHash = hash,
                    updatedAt = now, chapterCount = chapters.size
                )
            } else {
                BookEntity(
                    id = id, title = title, author = parsed.metadata.author.trim(),
                    description = parsed.metadata.description.trim(),
                    genres = genresText,
                    series = parsed.metadata.series?.trim()?.takeIf { it.isNotEmpty() },
                    seriesIndex = parsed.metadata.seriesIndex,
                    language = parsed.metadata.language?.trim()?.takeIf { it.isNotEmpty() },
                    publisher = parsed.metadata.publisher?.trim()?.takeIf { it.isNotEmpty() },
                    year = parsed.metadata.year,
                    isbn = parsed.metadata.isbn?.trim()?.takeIf { it.isNotEmpty() },
                    format = parsed.format.name, filePath = persisted.locator, fileName = persisted.fileName,
                    coverPath = parsedCover, fileSize = total, contentHash = hash,
                    addedAt = now, status = STATUS_WANT, chapterCount = chapters.size
                )
            }
            if (existing != null) repository.replaceBookContent(entity, chapters)
            else repository.insertImportedBook(entity, chapters)
            onStage("done")
            return ImportResult.Success(id, entity.title, entity.status)
        } catch (e: Exception) {
            runCatching { temp.delete() }
            storedFile?.let { runCatching { libraryStorage.deleteManagedFile(it.locator) } }
            runCatching { mediaDir.deleteRecursively() }
            throw e
        }
    }

    private suspend fun finishPdf(
        temp: File, storedName: String, fileName: String, total: Long, hash: String,
        onStage: (String) -> Unit, attachToBookId: String? = null
    ): ImportResult {
        val id = attachToBookId ?: UUID.randomUUID().toString()
        val title = titleFromFileName(fileName)
        val now = System.currentTimeMillis()
        val existing = if (attachToBookId != null) repository.getBook(attachToBookId) else null
        if (attachToBookId != null && existing == null) {
            runCatching { temp.delete() }
            return ImportResult.Failure(fileName, ImportError.IO, "Book not found")
        }
        var pageCount = 0
        var coverPath: String? = null
        try {
            ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    pageCount = renderer.pageCount
                    if (pageCount <= 0) throw BookFormatException("PDF не содержит страниц")
                    renderer.openPage(0).use { page ->
                        val width = 480
                        val height = (width * page.height / page.width.toFloat()).coerceAtLeast(1f).toInt()
                        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        Canvas(bitmap).drawColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        val target = File(repository.coversDir(), "$id.jpg")
                        FileOutputStream(target).use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out) }
                        bitmap.recycle()
                        coverPath = target.absolutePath
                    }
                }
            }
        } catch (e: Exception) {
            temp.delete()
            return ImportResult.Failure(fileName, ImportError.CORRUPTED, e.message ?: "PDF")
        }
        onStage("saving")
        val chapters = (0 until pageCount).map { index ->
            ChapterEntity(bookId = id, chapterIndex = index, title = "Страница ${index + 1}", blocksJson = "[]")
        }
        val keptCover = existing?.coverPath?.takeIf { File(it).isFile } ?: coverPath
        val storedFile = libraryStorage.persistImportedFile(temp, storedName)
        if (storedFile == null) {
            temp.delete()
            return ImportResult.Failure(fileName, ImportError.IO, "Не удалось сохранить файл в папке библиотеки")
        }
        val entity = if (existing != null) {
            existing.copy(
                title = existing.title.ifBlank { title }, format = BookFormat.PDF.name,
                filePath = storedFile.locator, fileName = storedFile.fileName, coverPath = keptCover, fileSize = total,
                contentHash = hash, updatedAt = now, chapterCount = pageCount
            )
        } else {
            BookEntity(
                id = id, title = title, format = BookFormat.PDF.name,
                filePath = storedFile.locator, fileName = storedFile.fileName,
                coverPath = keptCover, fileSize = total, contentHash = hash, addedAt = now,
                status = STATUS_WANT, chapterCount = pageCount
            )
        }
        return try {
            if (existing != null) repository.replaceBookContent(entity, chapters)
            else repository.insertImportedBook(entity, chapters)
            onStage("done")
            ImportResult.Success(id, entity.title, entity.status)
        } catch (e: Exception) {
            runCatching { temp.delete() }
            runCatching { libraryStorage.deleteManagedFile(storedFile.locator) }
            ImportResult.Failure(fileName, ImportError.IO, e.message ?: "")
        }
    }

    private fun saveCover(bookId: String, bytes: ByteArray?, extension: String?, title: String, author: String): String {
        val target = File(repository.coversDir(), "$bookId.jpg")
        if (bytes != null && bytes.isNotEmpty()) {
            val ext = extension?.lowercase()?.filter { it.isLetterOrDigit() }?.take(5)
            val dest = if (ext in listOf("jpg", "jpeg", "png", "webp")) File(repository.coversDir(), "$bookId.$ext") else target
            runCatching {
                dest.writeBytes(bytes)
                return if (dest.exists()) dest.absolutePath else target.absolutePath
            }
        }
        BookCoverGenerator.generate(bookId, title, author, target)
        return target.absolutePath
    }

    /** Enumerates supported document URIs in a SAF tree, without reading the files. */
    fun collectTreeUris(treeUri: Uri): List<Uri> {
        val result = mutableListOf<Uri>()
        val visited = mutableSetOf<String>()
        fun walk(parentDocumentId: String) {
            if (!visited.add(parentDocumentId) || visited.size > 5000) return
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocumentId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            )
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val docId = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: ""
                    val mime = cursor.getString(2) ?: ""
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        walk(docId)
                    } else if (isSupportedName(name)) {
                        result += DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    }
                }
            }
        }
        runCatching {
            val root = DocumentsContract.getTreeDocumentId(treeUri)
            walk(root)
        }
        return result
    }

    private fun isSupportedName(name: String): Boolean {
        val n = name.lowercase()
        return ACCEPTED_SUFFIXES.any { n.endsWith(it) }
    }

    private fun titleFromFileName(fileName: String): String {
        var name = fileName.substringAfterLast('/')
        val lower = name.lowercase()
        for (ext in listOf(".fb2.zip", ".epub", ".fb2", ".txt", ".html", ".htm", ".xhtml", ".docx", ".pdf", ".zip")) {
            if (lower.endsWith(ext)) return name.dropLast(ext.length).replace('_', ' ').trim().ifBlank { "Без названия" }
        }
        return name.substringBeforeLast('.').replace('_', ' ').trim().ifBlank { "Без названия" }
    }

    private fun safeMediaName(key: String): String {
        val base = key.replace('\\', '/').substringAfterLast('/')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
        val safe = base.take(96).trim('.')
        return safe.ifBlank { "image_${key.hashCode().toUInt()}.bin" }
    }

    companion object {
        private const val MAX_FILE_BYTES = 512L * 1024 * 1024
        private const val MAX_MEDIA_ITEM_BYTES = 15 * 1024 * 1024
        private val ACCEPTED_SUFFIXES = listOf(".fb2", ".fb2.zip", ".epub", ".txt", ".html", ".htm", ".xhtml", ".docx", ".pdf")
    }
}
