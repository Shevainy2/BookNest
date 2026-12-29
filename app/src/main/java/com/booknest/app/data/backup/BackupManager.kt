package com.booknest.app.data.backup

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.booknest.app.BuildConfig
import com.booknest.app.data.JsonCodec
import com.booknest.app.data.local.BookEntity
import com.booknest.app.data.local.BookNestDatabase
import com.booknest.app.data.prefs.SettingsRepository
import com.booknest.app.data.repository.LibraryRepository
import com.booknest.app.data.storage.LibraryStorage
import com.booknest.app.data.storage.bookFileSize
import com.booknest.app.data.storage.fileNameHint
import com.booknest.app.data.storage.openBookInputStream
import com.booknest.app.data.storage.safeBookFileName
import com.booknest.app.domain.model.AppSettings
import com.booknest.app.domain.model.CustomFont
import com.google.gson.GsonBuilder
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.io.Reader
import java.io.StringReader
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: BookNestDatabase,
    private val repository: LibraryRepository,
    private val settingsRepository: SettingsRepository,
    private val libraryStorage: LibraryStorage
) {
    private val gson = GsonBuilder().serializeNulls().create()

    private suspend fun snapshot(
        includeFiles: Boolean,
        createdAt: Long = System.currentTimeMillis(),
        onProgress: (BackupProgress) -> Unit = {}
    ): BackupPayload {
        onProgress(BackupProgress("Чтение библиотеки", 0.03f))
        val settings = settingsRepository.current()
        val books = database.bookDao().getAll()
        onProgress(BackupProgress("Чтение библиотеки", 0.08f))
        val chapters = database.chapterDao().getAll()
        onProgress(BackupProgress("Чтение глав", 0.14f))
        val base = BackupPayload(
            createdAt = createdAt,
            appVersion = BuildConfig.VERSION_NAME,
            books = books,
            chapters = chapters,
            shelves = database.shelfDao().getShelves(),
            shelfBooks = database.shelfDao().getShelfBooks(),
            collections = database.collectionDao().getCollections(),
            collectionBooks = database.collectionDao().getCollectionBooks(),
            bookmarks = database.bookmarkDao().getAll(),
            annotations = database.annotationDao().getAll(),
            sessions = database.sessionDao().getAll(),
            diaryNotes = database.diaryNoteDao().getAll(),
            diaryQuotes = database.diaryQuoteDao().getAll(),
            progressHistory = database.readingProgressDao().getAll(),
            readingGoals = database.readingGoalDao().getAll(),
            settings = settings
        )
        onProgress(BackupProgress("Чтение библиотеки", 0.20f))
        return if (includeFiles) base.copy(files = collectFiles(books, settings, onProgress)) else base
    }

    private fun collectFiles(
        books: List<com.booknest.app.data.local.BookEntity>,
        settings: AppSettings,
        onProgress: (BackupProgress) -> Unit
    ): Map<String, String> {
        val candidates = fileCandidates(books, settings)
        val total = candidates.sumOf { it.size }
        val result = LinkedHashMap<String, String>()
        var done = 0L
        onProgress(BackupProgress("Подготовка файлов", 0.20f))
        for (candidate in candidates) {
            val encoded = encodeEmbeddedFile(candidate) ?: continue
            result[candidate.key] = encoded
            done += candidate.size
            onProgress(
                BackupProgress(
                    "Подготовка файлов",
                    0.20f + 0.25f * (done.toFloat() / total.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
                )
            )
        }
        onProgress(BackupProgress("Подготовка файлов", 0.45f))
        return result
    }

    private data class EmbeddedFile(
        val key: String,
        val size: Long,
        val open: () -> InputStream?
    )

    private fun fileCandidates(
        books: List<com.booknest.app.data.local.BookEntity>,
        settings: AppSettings,
        maxBytes: Long = MAX_EMBEDDED_BYTES
    ): List<EmbeddedFile> {
        val candidates = LinkedHashMap<String, EmbeddedFile>()
        var total = 0L
        fun add(key: String, size: Long, open: () -> InputStream?) {
            if (size <= 0L || total + size > maxBytes) return
            val safeKey = key.replace('\\', '/')
            if (!safeKey.startsWith("files/") || ".." in safeKey.split('/')) return
            if (safeKey in candidates) return
            candidates[safeKey] = EmbeddedFile(safeKey, size, open)
            total += size
        }
        fun addFile(key: String, file: File?) {
            if (file == null || !file.isFile) return
            add(key, file.length()) { file.inputStream() }
        }
        for (book in books) {
            if (book.filePath.isNotBlank()) {
                val locator = book.filePath
                val size = bookFileSize(context, locator) ?: book.fileSize
                val name = safeBookFileName(
                    book.fileName?.takeIf { it.isNotBlank() } ?: fileNameHint(locator)
                )
                add("files/books/$name", size) { openBookInputStream(context, locator) }
            }
            book.coverPath?.let { addFile("files/covers/${File(it).name}", File(it)) }
            val media = File(context.filesDir, "media/${book.id}")
            media.listFiles()?.forEach { f -> addFile("files/media/${book.id}/${f.name}", f) }
        }
        settings.customFonts.forEach { font ->
            addFile("files/fonts/${File(font.path).name}", File(font.path))
        }
        settings.libraryHeroImage?.let { addFile("files/hero/${File(it).name}", File(it)) }
        return candidates.values.toList()
    }

    /**
     * Compresses each embedded file before Base64 encoding. A 23 MB FB2 expanded to a 30.7 MB
     * Base64 String and crashed the process; gzip shrinks it to ~6 MB and the streamed
     * compression never holds the whole raw file in memory. Old uncompressed files stay readable.
     */
    private fun encodeEmbeddedFile(candidate: EmbeddedFile): String? = runCatching {
        val compressed = ByteArrayOutputStream()
        GZIPOutputStream(compressed).use { gzip ->
            candidate.open()?.buffered()?.use { input -> input.copyTo(gzip, 64 * 1024) }
                ?: throw IllegalStateException("Не удалось открыть файл")
        }
        val base64 = Base64.encodeToString(compressed.toByteArray(), Base64.NO_WRAP)
        "$COMPRESSED_FILE_PREFIX${candidate.size}:$base64"
    }.getOrNull()

    private fun embeddedFileSize(encoded: String): Long {
        if (encoded.startsWith(COMPRESSED_FILE_PREFIX)) {
            val declared = encoded.removePrefix(COMPRESSED_FILE_PREFIX).substringBefore(':').toLongOrNull()
            if (declared != null && declared >= 0L) return declared
        }
        return encoded.length * 3L / 4L
    }

    private fun summaryOf(payload: BackupPayload, embeddedFiles: List<BackupFileInfo>? = null): BackupSummary {
        val files = payload.files.orEmpty()
        val fileCount = embeddedFiles?.size ?: files.size
        val includedBytes = embeddedFiles?.sumOf { it.size } ?: files.values.sumOf(::embeddedFileSize)
        return BackupSummary(
            valid = true, createdAt = payload.createdAt, appVersion = payload.appVersion,
            bookCount = payload.books.size,
            bookmarkCount = payload.bookmarks.size,
            annotationCount = payload.annotations.size,
            collectionCount = payload.collections.size,
            sessionCount = payload.sessions.size,
            hasFiles = fileCount > 0, includedFileCount = fileCount,
            includedBytes = includedBytes
        )
    }

    /**
     * Writes the payload directly to the destination and computes its SHA-256 in a second
     * streaming pass. Building the whole JSON as a String duplicated 20+ MB of chapter text
     * and file data and crashed large-library backups with OutOfMemoryError.
     */
    private data class PayloadDigest(val hash: String, val size: Long)

    private fun payloadDigest(payload: BackupPayload): PayloadDigest {
        val digest = MessageDigest.getInstance("SHA-256")
        var size = 0L
        val sink = object : OutputStream() {
            override fun write(b: Int) {
                digest.update(b.toByte())
                size += 1L
            }

            override fun write(b: ByteArray, off: Int, len: Int) {
                digest.update(b, off, len)
                size += len.toLong()
            }
        }
        OutputStreamWriter(sink, Charsets.UTF_8).use { writer ->
            gson.toJson(payload, writer)
            writer.flush()
        }
        return PayloadDigest(hex(digest.digest()), size)
    }

    private fun writeEnvelope(
        out: OutputStream,
        payload: BackupPayload,
        digest: PayloadDigest,
        onProgress: (BackupProgress) -> Unit
    ) {
        out.write("{\"format\":\"booknest-backup\",\"version\":2,\"sha256\":\"${digest.hash}\",\"payload\":".toByteArray(Charsets.UTF_8))
        val totalBytes = digest.size + 1L
        var written = 0L
        var lastPercent = -1
        fun reportProgress() {
            val percent = ((written * 100L) / totalBytes.coerceAtLeast(1L)).toInt()
            if (percent != lastPercent) {
                lastPercent = percent
                onProgress(
                    BackupProgress(
                        "Запись копии",
                        (0.55f + 0.44f * written.toFloat() / totalBytes.toFloat()).coerceIn(0.55f, 0.99f)
                    )
                )
            }
        }
        val counting = object : OutputStream() {
            override fun write(b: Int) {
                out.write(b)
                written += 1L
                reportProgress()
            }

            override fun write(b: ByteArray, off: Int, len: Int) {
                out.write(b, off, len)
                written += len.toLong()
                reportProgress()
            }
        }
        val writer = OutputStreamWriter(counting, Charsets.UTF_8)
        gson.toJson(payload, writer)
        writer.flush()
        out.write("}".toByteArray(Charsets.UTF_8))
        written += 1L
        reportProgress()
        onProgress(BackupProgress("Запись копии", 1f))
    }

    /**
     * Streams a complete backup envelope to [out]. The snapshot stays in memory, but the
     * serialized JSON is never materialized as a single String.
     */
    suspend fun exportEnvelopeToStream(
        includeFiles: Boolean,
        out: OutputStream,
        onProgress: (BackupProgress) -> Unit = {}
    ): BackupSummary = withContext(Dispatchers.IO) {
        val payload = snapshot(includeFiles, onProgress = onProgress)
        onProgress(BackupProgress("Подготовка данных", null))
        val digest = payloadDigest(payload)
        writeEnvelope(out, payload, digest, onProgress)
        summaryOf(payload)
    }

    /**
     * Backup files are stored as binary entries of a ZIP archive next to the JSON metadata.
     * This avoids Base64 inflation and keeps memory flat even for large books and covers.
     */
    private suspend fun writeZipBackup(
        out: OutputStream,
        onProgress: (BackupProgress) -> Unit,
        includeFiles: Boolean = true
    ): BackupSummary {
        val payload = snapshot(includeFiles = false, onProgress = onProgress)
        val candidates = if (includeFiles) {
            fileCandidates(payload.books, payload.settings ?: AppSettings(), maxBytes = Long.MAX_VALUE)
        } else emptyList()
        val manifest = candidates.map { BackupFileInfo(it.key, it.size) }
        onProgress(BackupProgress("Подготовка данных", null))
        val digest = payloadDigest(payload)
        onProgress(BackupProgress("Запись архива", null))
        ZipOutputStream(out.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(BACKUP_METADATA_ENTRY))
            writeZipMetadata(zip, payload, digest, manifest)
            zip.closeEntry()
            val total = candidates.sumOf { it.size }.coerceAtLeast(1L)
            var done = 0L
            onProgress(BackupProgress("Запись архива", 0.40f))
            for (candidate in candidates) {
                zip.putNextEntry(ZipEntry(candidate.key))
                candidate.open()?.buffered()?.use { input -> input.copyTo(zip, 64 * 1024) }
                    ?: throw IllegalStateException("Не удалось открыть файл ${candidate.key}")
                zip.closeEntry()
                done += candidate.size
                onProgress(
                    BackupProgress(
                        "Запись архива",
                        0.40f + 0.58f * (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                    )
                )
            }
            zip.finish()
        }
        onProgress(BackupProgress("Запись архива", 1f))
        return summaryOf(payload, manifest)
    }

    /**
     * Folder sync always uses the ZIP snapshot format. With [includeFiles] disabled only the
     * metadata entry is written; the archive still carries the same versioned envelope.
     */
    suspend fun exportSyncArchiveToStream(
        includeFiles: Boolean,
        out: OutputStream,
        onProgress: (BackupProgress) -> Unit = {}
    ): BackupSummary = withContext(Dispatchers.IO) {
        writeZipBackup(out, onProgress, includeFiles)
    }

    private fun writeZipMetadata(
        out: OutputStream,
        payload: BackupPayload,
        digest: PayloadDigest,
        files: List<BackupFileInfo>
    ) {
        out.write("{\"format\":\"booknest-backup\",\"version\":2,\"sha256\":\"${digest.hash}\",\"payload\":".toByteArray(Charsets.UTF_8))
        val writer = OutputStreamWriter(out, Charsets.UTF_8)
        gson.toJson(payload, writer)
        writer.flush()
        out.write(",\"embeddedFiles\":".toByteArray(Charsets.UTF_8))
        val listWriter = OutputStreamWriter(out, Charsets.UTF_8)
        gson.toJson(files, listWriter)
        listWriter.flush()
        out.write("}".toByteArray(Charsets.UTF_8))
    }

    fun parseEnvelope(json: String): BackupValidation {
        if (json.length > MAX_JSON_CHARS) {
            return BackupValidation(BackupSummary(false, error = "Файл резервной копии слишком большой"), null)
        }
        return parseEnvelope(StringReader(json))
    }

    fun parseEnvelope(input: Reader, onProgress: (BackupProgress) -> Unit = {}): BackupValidation {
        return try {
            onProgress(BackupProgress("Чтение резервной копии", null))
            val env = gson.fromJson(input, BackupEnvelope::class.java)
                ?: return BackupValidation(BackupSummary(false, error = "Пустой файл"), null)
            if (env.format != "booknest-backup") {
                return BackupValidation(BackupSummary(false, error = "Неизвестный формат файла"), null)
            }
            if (env.version !in 1..2 || env.payload.schemaVersion != 1) {
                return BackupValidation(BackupSummary(false, error = "Неподдерживаемая версия резервной копии"), null)
            }
            onProgress(BackupProgress("Проверка целостности", null))
            if (payloadDigest(env.payload).hash != env.sha256) {
                return BackupValidation(BackupSummary(false, error = "Проверка целостности не пройдена"), null)
            }
            BackupValidation(summaryOf(env.payload, env.embeddedFiles), env)
        } catch (e: OutOfMemoryError) {
            BackupValidation(BackupSummary(false, error = "Недостаточно памяти для чтения резервной копии"), null)
        } catch (e: Exception) {
            BackupValidation(BackupSummary(false, error = e.message ?: "Повреждённый файл"), null)
        }
    }

    private fun parseEnvelope(input: InputStream, onProgress: (BackupProgress) -> Unit = {}): BackupValidation =
        input.bufferedReader(Charsets.UTF_8).use { parseEnvelope(it, onProgress) }

    private fun parseSource(input: InputStream, onProgress: (BackupProgress) -> Unit): BackupValidation {
        val buffered = input.buffered()
        buffered.mark(4)
        val magic = ByteArray(4)
        val read = buffered.read(magic)
        buffered.reset()
        val zip = read == 4 && magic[0] == 'P'.code.toByte() && magic[1] == 'K'.code.toByte() &&
            magic[2] == 3.toByte() && magic[3] == 4.toByte()
        return if (zip) parseZipEnvelope(buffered, onProgress) else parseEnvelope(buffered, onProgress)
    }

    private fun parseZipEnvelope(input: InputStream, onProgress: (BackupProgress) -> Unit): BackupValidation {
        return try {
            ZipInputStream(input).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name == BACKUP_METADATA_ENTRY) {
                        return parseEnvelope(zip, onProgress)
                    }
                    entry = zip.nextEntry
                }
            }
            BackupValidation(BackupSummary(false, error = "В архиве нет файла метаданных"), null)
        } catch (e: OutOfMemoryError) {
            BackupValidation(BackupSummary(false, error = "Недостаточно памяти для чтения резервной копии"), null)
        } catch (e: Exception) {
            BackupValidation(BackupSummary(false, error = e.message ?: "Повреждённый архив"), null)
        }
    }

    suspend fun createBackup(
        uri: Uri,
        includeFiles: Boolean,
        onProgress: (BackupProgress) -> Unit = {}
    ): BackupResult = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openOutputStream(uri, "wt")?.buffered()?.use { out ->
                val summary = if (includeFiles) {
                    writeZipBackup(out, onProgress)
                } else {
                    exportEnvelopeToStream(false, out, onProgress)
                }
                settingsRepository.update { it.copy(lastBackupAt = System.currentTimeMillis()) }
                BackupResult.Success(summary)
            }
                ?: return@withContext BackupResult.Error("Не удалось открыть файл для записи")
        } catch (e: OutOfMemoryError) {
            BackupResult.Error("Недостаточно памяти для создания резервной копии")
        } catch (e: Exception) {
            BackupResult.Error("Ошибка создания резервной копии", e.message ?: "")
        }
    }

    suspend fun createInternalBackup(
        includeFiles: Boolean = false,
        prefix: String = "auto",
        onProgress: (BackupProgress) -> Unit = {}
    ): File? = withContext(Dispatchers.IO) {
        var temp: File? = null
        try {
            val dir = File(context.filesDir, "auto_backups").apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val extension = if (includeFiles) "zip" else "json"
            val file = File(dir, "${prefix}_${stamp}.$extension")
            temp = File(dir, "${file.name}.tmp")
            temp.outputStream().buffered().use { out ->
                if (includeFiles) {
                    writeZipBackup(out, onProgress)
                } else {
                    val payload = snapshot(includeFiles = false, onProgress = onProgress)
                    onProgress(BackupProgress("Подготовка данных", null))
                    val digest = payloadDigest(payload)
                    writeEnvelope(out, payload, digest, onProgress)
                }
            }
            if (!temp.renameTo(file)) {
                temp.copyTo(file, overwrite = true)
                temp.delete()
            }
            temp = null
            if (prefix == "auto") {
                dir.listFiles()?.filter { it.name.startsWith("auto_") }?.sortedByDescending { it.lastModified() }
                    ?.drop(KEEP_AUTO_BACKUPS)?.forEach { it.delete() }
                settingsRepository.update { it.copy(lastBackupAt = System.currentTimeMillis()) }
            }
            file
        } catch (_: OutOfMemoryError) {
            temp?.delete()
            null
        } catch (_: Exception) {
            temp?.delete()
            null
        }
    }

    suspend fun validateUri(uri: Uri, onProgress: (BackupProgress) -> Unit = {}): BackupValidation = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openInputStream(uri)?.use { input -> parseSource(input, onProgress) }
                ?: return@withContext BackupValidation(BackupSummary(false, error = "Не удалось открыть файл"), null)
        } catch (e: OutOfMemoryError) {
            BackupValidation(BackupSummary(false, error = "Недостаточно памяти для чтения резервной копии"), null)
        } catch (e: Exception) {
            BackupValidation(BackupSummary(false, error = e.message ?: "Ошибка чтения"), null)
        }
    }

    suspend fun validateFile(file: File, onProgress: (BackupProgress) -> Unit = {}): BackupValidation = withContext(Dispatchers.IO) {
        try {
            file.inputStream().use { parseSource(it, onProgress) }
        } catch (e: OutOfMemoryError) {
            BackupValidation(BackupSummary(false, error = "Недостаточно памяти для чтения резервной копии"), null)
        } catch (e: Exception) {
            BackupValidation(BackupSummary(false, error = e.message ?: "Ошибка чтения"), null)
        }
    }

    suspend fun restoreUri(
        uri: Uri,
        confirmed: Boolean = false,
        onProgress: (BackupProgress) -> Unit = {}
    ): BackupResult = withContext(Dispatchers.IO) {
        if (!confirmed) return@withContext BackupResult.Error("Требуется подтверждение восстановления")
        val validation = validateUri(uri, onProgress)
        val env = validation.envelope
        if (!validation.summary.valid || env == null) {
            return@withContext BackupResult.Error(validation.summary.error ?: "Некорректная резервная копия")
        }
        try {
            onProgress(BackupProgress("Страховочная копия", null))
            createInternalBackup(includeFiles = false, prefix = "pre_restore")
            if (env.embeddedFiles != null) {
                val input = context.contentResolver.openInputStream(uri)
                    ?: return@withContext BackupResult.Error("Не удалось открыть архив резервной копии")
                input.use { return@withContext restoreArchive(it, env, validation.summary, onProgress) }
            }
            applyEnvelope(env, validation.summary, onProgress)
        } catch (e: OutOfMemoryError) {
            BackupResult.Error("Недостаточно памяти для восстановления")
        } catch (e: Exception) {
            BackupResult.Error("Не удалось восстановить данные", e.message ?: "")
        }
    }

    suspend fun restoreFile(
        file: File,
        confirmed: Boolean = true,
        onProgress: (BackupProgress) -> Unit = {}
    ): BackupResult = withContext(Dispatchers.IO) {
        if (!confirmed) return@withContext BackupResult.Error("Требуется подтверждение восстановления")
        val validation = validateFile(file, onProgress)
        val env = validation.envelope
        if (!validation.summary.valid || env == null) return@withContext BackupResult.Error(validation.summary.error ?: "Некорректная копия")
        try {
            if (file.name.startsWith("auto_")) {
                onProgress(BackupProgress("Страховочная копия", null))
                runCatching { createInternalBackup(false, "pre_restore") }
            }
            if (env.embeddedFiles != null) {
                return@withContext file.inputStream().use { restoreArchive(it, env, validation.summary, onProgress) }
            }
            applyEnvelope(env, validation.summary, onProgress)
        } catch (e: OutOfMemoryError) {
            BackupResult.Error("Недостаточно памяти для восстановления")
        } catch (e: Exception) {
            BackupResult.Error("Не удалось восстановить данные", e.message ?: "")
        }
    }

    private suspend fun applyEnvelope(
        env: BackupEnvelope,
        summary: BackupSummary,
        onProgress: (BackupProgress) -> Unit
    ): BackupResult {
        return applyPayload(env.payload, summary, restoreSettings = true, onProgress = onProgress)
    }

    private suspend fun restoreArchive(
        input: InputStream,
        env: BackupEnvelope,
        summary: BackupSummary,
        onProgress: (BackupProgress) -> Unit
    ): BackupResult = applyArchivePayload(
        input, env.embeddedFiles.orEmpty(), env.payload, summary,
        restoreSettings = true, onProgress = onProgress
    )

    /**
     * Applies a payload whose files live in a ZIP archive (backup restore or a merged sync
     * snapshot). Paths are rewritten before replaceAll so no observer sees another package's
     * sandbox paths.
     */
    suspend fun applyArchivePayload(
        input: InputStream,
        embeddedFiles: List<BackupFileInfo>,
        payload: BackupPayload,
        summary: BackupSummary,
        restoreSettings: Boolean,
        onProgress: (BackupProgress) -> Unit = {}
    ): BackupResult {
        val imported = extractZipFiles(input, embeddedFiles, onProgress)
        val remapped = remapPayloadFiles(payload, imported, if (restoreSettings) payload.settings else null)
        return applyPayload(
            payload.copy(
                books = remapped.books,
                files = null,
                settings = if (restoreSettings) remapped.settings else null
            ),
            summary, restoreSettings = restoreSettings, onProgress = onProgress
        )
    }

    /**
     * Applies a verified payload. Sync uses this entry point with a merged payload and local settings preserved.
     */
    suspend fun applyPayload(
        payload: BackupPayload,
        summary: BackupSummary,
        restoreSettings: Boolean = true,
        onProgress: (BackupProgress) -> Unit = {}
    ): BackupResult {
        val currentFolder = settingsRepository.current().libraryFolderUri
        val restoreFolder = currentFolder?.takeIf { value ->
            val uri = libraryStorage.treeUriFrom(value)
            uri != null && libraryStorage.describeFolder(uri).available
        }
        var restoredSettings = if (restoreSettings) {
            payload.settings?.copy(onboardingDone = true, libraryFolderUri = restoreFolder)
        } else null
        var booksToRestore = payload.books
        if (!payload.files.isNullOrEmpty()) {
            val imported = restoreEmbeddedFiles(payload, onProgress)
            val remapped = remapPayloadFiles(payload, imported, restoredSettings)
            booksToRestore = remapped.books
            restoredSettings = remapped.settings?.copy(libraryFolderUri = restoreFolder)
        }
        onProgress(BackupProgress("Применение данных", null))
        repository.replaceAll(
            books = booksToRestore, chapters = payload.chapters, shelves = payload.shelves,
            shelfBooks = payload.shelfBooks, collections = payload.collections,
            collectionBooks = payload.collectionBooks, bookmarks = payload.bookmarks,
            annotations = payload.annotations, sessions = payload.sessions,
            diaryNotes = payload.diaryNotes, diaryQuotes = payload.diaryQuotes,
            progressHistory = payload.progressHistory, readingGoals = payload.readingGoals
        )
        if (restoredSettings != null) {
            settingsRepository.update { restoredSettings }
            settingsRepository.setLanguage(restoredSettings.language)
        }
        if (restoreFolder != null) {
            val target = libraryStorage.treeUriFrom(restoreFolder)
            if (target != null) {
                onProgress(BackupProgress("Размещение файлов в папке библиотеки", 0.92f))
                val move = libraryStorage.moveLibrary(target) { done, total, _ ->
                    val fraction = if (total > 0) {
                        0.92f + 0.07f * (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                    } else null
                    onProgress(BackupProgress("Размещение файлов в папке библиотеки", fraction))
                }
                if (!move.success) {
                    // Files are already restored into the private folder; keep the app consistent.
                    settingsRepository.update { it.copy(libraryFolderUri = null) }
                }
            }
        }
        onProgress(BackupProgress("Готово", 1f))
        return BackupResult.Success(summary)
    }

    /**
     * Writes files from the verified backup to sandboxed app paths and rewrites file references.
     * Paths are checked against traversal; only the four expected top-level folders are accepted.
     */
    private fun restoreEmbeddedFiles(
        payload: BackupPayload,
        onProgress: (BackupProgress) -> Unit
    ): Set<String> {
        val files = payload.files.orEmpty()
        val totalSize = files.values.sumOf { it.length.toLong() }.coerceAtLeast(1L)
        var done = 0L
        val imported = mutableSetOf<String>()
        onProgress(BackupProgress("Восстановление файлов", 0f))
        for ((key, encoded) in files) {
            val target = embeddedTarget(key) ?: continue
            if (writeEmbeddedFile(target, encoded)) imported += key
            done += encoded.length
            onProgress(
                BackupProgress(
                    "Восстановление файлов",
                    (0.15f + 0.55f * done.toFloat() / totalSize.toFloat()).coerceIn(0f, 0.70f)
                )
            )
        }
        onProgress(BackupProgress("Восстановление файлов", 0.70f))
        return imported
    }

    private fun embeddedTarget(key: String): File? {
        val parts = key.replace('\\', '/').split('/').filter { it.isNotEmpty() }
        if (parts.size < 3 || parts[0] != "files" || parts.any { it == ".." || it == "." }) return null
        return when (parts[1]) {
            "books" -> File(repository.booksDir(), parts.last())
            "covers" -> File(repository.coversDir(), parts.last())
            "fonts" -> File(File(context.filesDir, "fonts").apply { mkdirs() }, parts.last())
            "hero" -> File(File(context.filesDir, "hero").apply { mkdirs() }, parts.last())
            "media" -> if (parts.size >= 4) File(File(context.filesDir, "media/${parts[2]}").apply { mkdirs() }, parts.last()) else null
            else -> null
        }
    }

    private data class RemappedPayload(
        val books: List<BookEntity>,
        val settings: AppSettings?
    )

    /**
     * Rewrites sandbox paths from the source device before any row reaches Room. Doing this
     * before replaceAll (rather than as a second pass) leaves no window where observers can
     * see stale paths from another package's data directory.
     */
    private fun remapPayloadFiles(
        payload: BackupPayload,
        importedKeys: Set<String>,
        incomingSettings: AppSettings?
    ): RemappedPayload {
        val booksDir = repository.booksDir()
        val coversDir = repository.coversDir()
        val coverNames = importedKeys.filter { it.startsWith("files/covers/") }.map { it.substringAfterLast('/') }.toSet()
        val books = payload.books.map { book ->
            val fileName = safeBookFileName(
                book.fileName?.takeIf { it.isNotBlank() } ?: fileNameHint(book.filePath)
            )
            val restored = "files/books/$fileName" in importedKeys
            val cover = book.coverPath
            book.copy(
                filePath = if (restored) File(booksDir, fileName).absolutePath else book.filePath,
                fileName = if (restored) fileName else book.fileName,
                coverPath = cover?.let { c ->
                    val name = File(c).name
                    if (name in coverNames) File(coversDir, name).absolutePath else c
                }
            )
        }
        val fontsDir = File(context.filesDir, "fonts")
        val settings = incomingSettings?.let { s ->
            s.copy(
                customFonts = s.customFonts.map { font ->
                    val name = File(font.path).name
                    if (importedKeys.any { it == "files/fonts/$name" }) font.copy(path = File(fontsDir, name).absolutePath) else font
                },
                libraryHeroImage = s.libraryHeroImage?.let { hero ->
                    val name = File(hero).name
                    if ("files/hero/$name" in importedKeys) File(File(context.filesDir, "hero"), name).absolutePath else hero
                }
            )
        }
        return RemappedPayload(books, settings)
    }

    private fun extractZipFiles(
        input: InputStream,
        files: List<BackupFileInfo>,
        onProgress: (BackupProgress) -> Unit
    ): Set<String> {
        val expected = files.associateBy { it.path }
        val total = files.sumOf { it.size }.coerceAtLeast(1L)
        val imported = mutableSetOf<String>()
        var done = 0L
        onProgress(BackupProgress("Восстановление файлов", 0f))
        ZipInputStream(input.buffered()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val key = entry.name.replace('\\', '/')
                    val info = expected[key]
                    val target = if (info != null) embeddedTarget(key) else null
                    if (target != null && info != null) {
                        target.outputStream().buffered().use { out -> zip.copyTo(out, 64 * 1024) }
                        if (target.length() != info.size) {
                            throw IllegalStateException("Размер восстановленного файла не совпадает: ${target.name}")
                        }
                        imported += key
                        done += info.size
                        onProgress(
                            BackupProgress(
                                "Восстановление файлов",
                                (0.70f * done.toFloat() / total.toFloat()).coerceIn(0f, 0.70f)
                            )
                        )
                    }
                }
                entry = zip.nextEntry
            }
        }
        val missing = expected.keys - imported
        if (missing.isNotEmpty()) {
            throw IllegalStateException("В архиве отсутствуют файлы: ${missing.size}")
        }
        onProgress(BackupProgress("Восстановление файлов", 0.70f))
        return imported
    }

    private fun writeEmbeddedFile(target: File, encoded: String): Boolean {
        val ok = runCatching {
            if (encoded.startsWith(COMPRESSED_FILE_PREFIX)) {
                val rest = encoded.removePrefix(COMPRESSED_FILE_PREFIX)
                val separator = rest.indexOf(':')
                val base64 = if (separator >= 0) rest.substring(separator + 1) else rest
                val expectedSize = if (separator >= 0) rest.substring(0, separator).toLongOrNull() else null
                val compressed = Base64.decode(base64, Base64.DEFAULT)
                GZIPInputStream(ByteArrayInputStream(compressed)).use { input ->
                    target.outputStream().buffered().use { output -> input.copyTo(output, 64 * 1024) }
                }
                if (expectedSize != null && target.length() != expectedSize) {
                    throw IllegalStateException("Размер восстановленного файла не совпадает")
                }
            } else {
                target.writeBytes(Base64.decode(encoded, Base64.DEFAULT))
            }
        }.isSuccess
        if (!ok) runCatching { target.delete() }
        return ok
    }

    fun listInternalBackups(): List<File> {
        val dir = File(context.filesDir, "auto_backups")
        return dir.listFiles()?.filter { it.name.endsWith(".json") || it.name.endsWith(".zip") }
            ?.sortedByDescending { it.lastModified() }.orEmpty()
    }

    fun formatDate(timestamp: Long, locale: Locale): String =
        SimpleDateFormat("d MMM yyyy, HH:mm", locale).format(Date(timestamp))

    private fun hex(bytes: ByteArray): String =
        bytes.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    companion object {
        private const val BACKUP_METADATA_ENTRY = "booknest-backup.json"
        private const val COMPRESSED_FILE_PREFIX = "gz1:"
        private const val MAX_EMBEDDED_BYTES = 48L * 1024 * 1024
        private const val MAX_JSON_CHARS = 80 * 1024 * 1024
        private const val KEEP_AUTO_BACKUPS = 10
    }
}
