package com.booknest.app.data.backup

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.booknest.app.BuildConfig
import com.booknest.app.data.JsonCodec
import com.booknest.app.data.local.BookNestDatabase
import com.booknest.app.data.prefs.SettingsRepository
import com.booknest.app.data.repository.LibraryRepository
import com.booknest.app.domain.model.AppSettings
import com.booknest.app.domain.model.CustomFont
import com.google.gson.GsonBuilder
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: BookNestDatabase,
    private val repository: LibraryRepository,
    private val settingsRepository: SettingsRepository
) {
    private val gson = GsonBuilder().serializeNulls().create()

    private suspend fun snapshot(includeFiles: Boolean, createdAt: Long = System.currentTimeMillis()): BackupPayload {
        val settings = settingsRepository.current()
        val books = database.bookDao().getAll()
        val base = BackupPayload(
            createdAt = createdAt,
            appVersion = BuildConfig.VERSION_NAME,
            books = books,
            chapters = database.chapterDao().getAll(),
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
        return if (includeFiles) base.copy(files = collectFiles(books, settings)) else base
    }

    private fun collectFiles(books: List<com.booknest.app.data.local.BookEntity>, settings: AppSettings): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        var total = 0L
        fun add(key: String, file: File?) {
            if (file == null || !file.isFile) return
            if (file.length() <= 0 || total + file.length() > MAX_EMBEDDED_BYTES) return
            val safeKey = key.replace('\\', '/')
            if (!safeKey.startsWith("files/") || ".." in safeKey.split('/')) return
            val bytes = runCatching { file.readBytes() }.getOrNull() ?: return
            val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
            result[safeKey] = encoded
            total += file.length()
        }
        for (book in books) {
            add("files/books/${File(book.filePath).name}", File(book.filePath))
            book.coverPath?.let { add("files/covers/${File(it).name}", File(it)) }
            val media = File(context.filesDir, "media/${book.id}")
            media.listFiles()?.forEach { f -> add("files/media/${book.id}/${f.name}", f) }
        }
        settings.customFonts.forEach { font ->
            add("files/fonts/${File(font.path).name}", File(font.path))
        }
        settings.libraryHeroImage?.let { add("files/hero/${File(it).name}", File(it)) }
        return result
    }

    private fun envelope(payload: BackupPayload): BackupEnvelope {
        val hash = sha256(gson.toJson(payload))
        return BackupEnvelope(sha256 = hash, payload = payload)
    }

    suspend fun exportEnvelopeJson(includeFiles: Boolean): String = gson.toJson(envelope(snapshot(includeFiles)))

    fun parseEnvelope(json: String): BackupValidation {
        return try {
            if (json.length > MAX_JSON_CHARS) {
                return BackupValidation(BackupSummary(false, error = "Файл резервной копии слишком большой"), null)
            }
            val env = gson.fromJson(json, BackupEnvelope::class.java)
                ?: return BackupValidation(BackupSummary(false, error = "Пустой файл"), null)
            if (env.format != "booknest-backup") {
                return BackupValidation(BackupSummary(false, error = "Неизвестный формат файла"), null)
            }
            if (env.version != 1 || env.payload.schemaVersion != 1) {
                return BackupValidation(BackupSummary(false, error = "Неподдерживаемая версия резервной копии"), null)
            }
            val actual = sha256(gson.toJson(env.payload))
            if (actual != env.sha256) {
                return BackupValidation(BackupSummary(false, error = "Проверка целостности не пройдена"), null)
            }
            val files = env.payload.files.orEmpty()
            BackupValidation(
                BackupSummary(
                    valid = true, createdAt = env.payload.createdAt,
                    appVersion = env.payload.appVersion,
                    bookCount = env.payload.books.size,
                    bookmarkCount = env.payload.bookmarks.size,
                    annotationCount = env.payload.annotations.size,
                    collectionCount = env.payload.collections.size,
                    sessionCount = env.payload.sessions.size,
                    hasFiles = files.isNotEmpty(), includedFileCount = files.size,
                    includedBytes = files.values.sumOf { (it.length * 3L / 4L) }
                ),
                env
            )
        } catch (e: Exception) {
            BackupValidation(BackupSummary(false, error = e.message ?: "Повреждённый файл"), null)
        }
    }

    suspend fun createBackup(uri: Uri, includeFiles: Boolean): BackupResult = withContext(Dispatchers.IO) {
        try {
            val env = envelope(snapshot(includeFiles))
            val json = gson.toJson(env)
            context.contentResolver.openOutputStream(uri, "wt")?.bufferedWriter()?.use { it.write(json) }
                ?: return@withContext BackupResult.Error("Не удалось открыть файл для записи")
            val summary = parseEnvelope(json).summary
            settingsRepository.update { it.copy(lastBackupAt = System.currentTimeMillis()) }
            BackupResult.Success(summary)
        } catch (e: Exception) {
            BackupResult.Error("Ошибка создания резервной копии", e.message ?: "")
        }
    }

    suspend fun createInternalBackup(includeFiles: Boolean = false, prefix: String = "auto"): File? = withContext(Dispatchers.IO) {
        try {
            val dir = File(context.filesDir, "auto_backups").apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val file = File(dir, "${prefix}_${stamp}.json")
            val env = envelope(snapshot(includeFiles))
            file.writeText(gson.toJson(env))
            if (prefix == "auto") {
                dir.listFiles()?.filter { it.name.startsWith("auto_") }?.sortedByDescending { it.lastModified() }
                    ?.drop(KEEP_AUTO_BACKUPS)?.forEach { it.delete() }
                settingsRepository.update { it.copy(lastBackupAt = System.currentTimeMillis()) }
            }
            file
        } catch (_: Exception) {
            null
        }
    }

    suspend fun validateUri(uri: Uri): BackupValidation = withContext(Dispatchers.IO) {
        try {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: return@withContext BackupValidation(BackupSummary(false, error = "Не удалось открыть файл"), null)
            parseEnvelope(text)
        } catch (e: Exception) {
            BackupValidation(BackupSummary(false, error = e.message ?: "Ошибка чтения"), null)
        }
    }

    fun validateFile(file: File): BackupValidation = try {
        parseEnvelope(file.readText())
    } catch (e: Exception) {
        BackupValidation(BackupSummary(false, error = e.message ?: "Ошибка чтения"), null)
    }

    suspend fun restoreUri(uri: Uri, confirmed: Boolean = false): BackupResult = withContext(Dispatchers.IO) {
        if (!confirmed) return@withContext BackupResult.Error("Требуется подтверждение восстановления")
        val validation = validateUri(uri)
        val env = validation.envelope
        if (!validation.summary.valid || env == null) {
            return@withContext BackupResult.Error(validation.summary.error ?: "Некорректная резервная копия")
        }
        try {
            createInternalBackup(includeFiles = false, prefix = "pre_restore")
            applyEnvelope(env, validation.summary)
        } catch (e: Exception) {
            BackupResult.Error("Не удалось восстановить данные", e.message ?: "")
        }
    }

    suspend fun restoreFile(file: File, confirmed: Boolean = true): BackupResult = withContext(Dispatchers.IO) {
        if (!confirmed) return@withContext BackupResult.Error("Требуется подтверждение восстановления")
        val validation = validateFile(file)
        val env = validation.envelope
        if (!validation.summary.valid || env == null) return@withContext BackupResult.Error(validation.summary.error ?: "Некорректная копия")
        try {
            if (file.name.startsWith("auto_")) {
                runCatching { createInternalBackup(false, "pre_restore") }
            }
            applyEnvelope(env, validation.summary)
        } catch (e: Exception) {
            BackupResult.Error("Не удалось восстановить данные", e.message ?: "")
        }
    }

    private suspend fun applyEnvelope(env: BackupEnvelope, summary: BackupSummary): BackupResult {
        return applyPayload(env.payload, summary, restoreSettings = true)
    }

    /**
     * Applies a verified payload. Sync uses this entry point with a merged payload and local settings preserved.
     */
    suspend fun applyPayload(payload: BackupPayload, summary: BackupSummary, restoreSettings: Boolean = true): BackupResult {
        var restoredSettings = if (restoreSettings) payload.settings?.copy(onboardingDone = true) else null
        if (!payload.files.isNullOrEmpty()) {
            restoredSettings = restoreEmbeddedFiles(payload, restoredSettings)
        }
        repository.replaceAll(
            books = payload.books, chapters = payload.chapters, shelves = payload.shelves,
            shelfBooks = payload.shelfBooks, collections = payload.collections,
            collectionBooks = payload.collectionBooks, bookmarks = payload.bookmarks,
            annotations = payload.annotations, sessions = payload.sessions,
            diaryNotes = payload.diaryNotes, diaryQuotes = payload.diaryQuotes,
            progressHistory = payload.progressHistory, readingGoals = payload.readingGoals
        )
        applyPendingPathRemaps()
        if (restoredSettings != null) {
            settingsRepository.update { restoredSettings }
            settingsRepository.setLanguage(restoredSettings.language)
        }
        return BackupResult.Success(summary)
    }

    /**
     * Writes files from the verified backup to sandboxed app paths and rewrites file references.
     * Paths are checked against traversal; only the four expected top-level folders are accepted.
     */
    private fun restoreEmbeddedFiles(payload: BackupPayload, incomingSettings: AppSettings?): AppSettings? {
        for ((key, encoded) in payload.files.orEmpty()) {
            val parts = key.replace('\\', '/').split('/').filter { it.isNotEmpty() }
            if (parts.size < 3 || parts[0] != "files" || parts.any { it == ".." || it == "." }) continue
            val bytes = runCatching { Base64.decode(encoded, Base64.DEFAULT) }.getOrNull() ?: continue
            val folder = parts[1]
            val target = when (folder) {
                "books" -> File(repository.booksDir(), parts.last())
                "covers" -> File(repository.coversDir(), parts.last())
                "fonts" -> File(File(context.filesDir, "fonts").apply { mkdirs() }, parts.last())
                "hero" -> File(File(context.filesDir, "hero").apply { mkdirs() }, parts.last())
                "media" -> if (parts.size >= 4) File(File(context.filesDir, "media/${parts[2]}").apply { mkdirs() }, parts.last()) else continue
                else -> continue
            }
            runCatching { target.writeBytes(bytes) }
        }
        val booksDir = repository.booksDir()
        val coversDir = repository.coversDir()
        val bookNames = payload.files.orEmpty().keys.filter { it.startsWith("files/books/") }.map { it.substringAfterLast('/') }.toSet()
        val coverNames = payload.files.orEmpty().keys.filter { it.startsWith("files/covers/") }.map { it.substringAfterLast('/') }.toSet()
        // Remapping is applied in memory to Room books through a second pass after restore is committed.
        pendingPathRemaps = payload.books.associate { it.id to Pair(
            if (File(it.filePath).name in bookNames) File(booksDir, File(it.filePath).name).absolutePath else it.filePath,
            it.coverPath?.let { c -> if (File(c).name in coverNames) File(coversDir, File(c).name).absolutePath else c }
        ) }
        val fontsDir = File(context.filesDir, "fonts")
        return incomingSettings?.let { s ->
            s.copy(
                customFonts = s.customFonts.map { font ->
                    val name = File(font.path).name
                    if (payload.files.orEmpty().keys.any { it == "files/fonts/$name" }) font.copy(path = File(fontsDir, name).absolutePath) else font
                },
                libraryHeroImage = s.libraryHeroImage?.let { hero ->
                    val name = File(hero).name
                    if (payload.files.orEmpty().containsKey("files/hero/$name")) File(File(context.filesDir, "hero"), name).absolutePath else hero
                }
            )
        }
    }

    private var pendingPathRemaps: Map<String, Pair<String, String?>> = emptyMap()

    /**
     * Called after repository.replaceAll() to remap files restored from another device.
     */
    suspend fun applyPendingPathRemaps() {
        val remaps = pendingPathRemaps
        pendingPathRemaps = emptyMap()
        for ((id, paths) in remaps) {
            val book = database.bookDao().getById(id) ?: continue
            database.bookDao().upsert(book.copy(filePath = paths.first, coverPath = paths.second ?: book.coverPath))
        }
    }

    fun listInternalBackups(): List<File> {
        val dir = File(context.filesDir, "auto_backups")
        return dir.listFiles()?.filter { it.name.endsWith(".json") }?.sortedByDescending { it.lastModified() }.orEmpty()
    }

    fun formatDate(timestamp: Long, locale: Locale): String =
        SimpleDateFormat("d MMM yyyy, HH:mm", locale).format(Date(timestamp))

    private fun sha256(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
    }

    companion object {
        private const val MAX_EMBEDDED_BYTES = 48L * 1024 * 1024
        private const val MAX_JSON_CHARS = 80 * 1024 * 1024
        private const val KEEP_AUTO_BACKUPS = 10
    }
}
