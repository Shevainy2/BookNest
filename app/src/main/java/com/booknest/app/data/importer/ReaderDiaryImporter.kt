package com.booknest.app.data.importer

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.booknest.app.data.local.BookEntity
import com.booknest.app.data.local.BookNestDatabase
import com.booknest.app.data.local.DiaryNoteEntity
import com.booknest.app.data.local.DiaryQuoteEntity
import com.booknest.app.data.local.ReadingGoalEntity
import com.booknest.app.data.local.ReadingProgressEntity
import com.booknest.app.data.local.ReadingSessionEntity
import com.booknest.app.data.repository.LibraryRepository
import com.booknest.app.domain.model.STATUS_FINISHED
import com.booknest.app.domain.model.STATUS_READING
import com.booknest.app.domain.model.STATUS_WANT
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

data class ReaderDiaryImportSummary(
    val booksAdded: Int = 0,
    val booksMatched: Int = 0,
    val notes: Int = 0,
    val quotes: Int = 0,
    val sessions: Int = 0,
    val goals: Int = 0,
    val progress: Int = 0,
    val covers: Int = 0
) {
    val books: Int get() = booksAdded + booksMatched
}

class ReaderDiaryImportException(val reason: Reason) : Exception(reason.name) {
    enum class Reason { NOT_READER_DIARY, EMPTY, INVALID, IO }
}

/**
 * Imports a backup produced by the standalone “Читательский дневник” (ReaderDiary) app.
 * Supports both its JSON envelope and its ZIP backup (backup.json plus covers/…).
 * The import is additive/merging: existing BookNest files, reading positions and notes are
 * kept; diary fields are filled from the backup. Books without a readable file are stored
 * as diary-only records (empty filePath), which BookDetail shows without a Read button.
 */
@Singleton
class ReaderDiaryImporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: BookNestDatabase,
    private val repository: LibraryRepository
) {
    private data class ParsedBackup(val root: JsonObject, val covers: Map<String, ByteArray>)

    suspend fun import(uri: Uri): ReaderDiaryImportSummary = withContext(Dispatchers.IO) {
        val parsed = readBackup(uri)
        val root = parsed.root
        if (root.string("format") != "reader-diary-backup") throw ReaderDiaryImportException(ReaderDiaryImportException.Reason.NOT_READER_DIARY)
        val version = root.long("version") ?: 1L
        if (version < 1L || version > 2L) throw ReaderDiaryImportException(ReaderDiaryImportException.Reason.INVALID)
        val sourceBooks = root.objArray("books")
        if (sourceBooks.isEmpty()) throw ReaderDiaryImportException(ReaderDiaryImportException.Reason.EMPTY)

        val authors = root.objArray("authors").associate { it.long("id") to (it.string("name") ?: "") }
        val genres = root.objArray("genres").associate { it.long("id") to (it.string("name") ?: "") }
        val series = root.objArray("series").associate { it.long("id") to it }
        val bookAuthors = root.objArray("bookAuthors").groupBy({ it.long("bookId") }, { it.long("authorId") })
        val bookGenres = root.objArray("bookGenres").groupBy({ it.long("bookId") }, { it.long("genreId") })
        val sourceNotes = root.objArray("notes")
        val sourceQuotes = root.objArray("quotes")
        val sourceReviews = root.objArray("reviews").groupBy { it.long("bookId") }
        val sourceSessions = root.objArray("sessions")
        val sourceProgress = root.objArray("progress")
        val sourceGoals = root.objArray("goals")

        var added = 0
        var matched = 0
        var importedNotes = 0
        var importedQuotes = 0
        var importedSessions = 0
        var importedGoals = 0
        var importedProgress = 0
        var importedCovers = 0

        val existingBooks = database.bookDao().getAll()
        val existingByTitle = existingBooks.groupBy { normalize(it.title) }
        val existingByIsbn = existingBooks.mapNotNull { book -> book.isbn?.takeIf { it.isNotBlank() }?.let { normalizeIsbn(it) to book } }.toMap()
        val usedDestIds = mutableSetOf<String>()
        val destBySourceId = mutableMapOf<Long, String>()
        val newOrUpdatedBooks = mutableListOf<BookEntity>()
        val coversDir = File(context.filesDir, "covers").apply { mkdirs() }

        for (src in sourceBooks) {
            val sourceId = src.long("id") ?: continue
            val title = src.string("title")?.trim().orEmpty()
            if (title.isEmpty()) continue
            val authorsText = bookAuthors[sourceId].orEmpty().mapNotNull { authors[it]?.takeIf { name -> name.isNotBlank() } }.distinct().joinToString(", ")
            val genresText = bookGenres[sourceId].orEmpty().mapNotNull { genres[it]?.takeIf { name -> name.isNotBlank() } }.distinct().joinToString(", ")
            val seriesObj = src.long("seriesId")?.let { series[it] }
            val seriesName = seriesObj?.string("name")?.takeIf { it.isNotBlank() }
            val sourceStatus = src.string("status") ?: "WANT"
            val sourceFormat = src.string("format") ?: "OTHER"
            val totalPages = src.int("totalPages")?.takeIf { it > 0 }
            val currentPage = src.int("currentPage")?.coerceAtLeast(0)
            val sourceProgress = when {
                sourceStatus == "READ" -> 1f
                totalPages != null && currentPage != null -> (currentPage.toFloat() / totalPages).coerceIn(0f, 1f)
                else -> 0f
            }
            val latestReview = sourceReviews[sourceId].orEmpty().maxByOrNull { it.long("updatedAt") ?: it.long("createdAt") ?: 0L }
            val reviewText = latestReview?.string("text")?.trim().orEmpty()
            val sourceRating = (src.int("rating") ?: latestReview?.int("rating") ?: 0).coerceIn(0, 5)
            val sourceIsbn = src.string("isbn")?.takeIf { it.isNotBlank() }
            val normalizedTitle = normalize(title)
            val existingCandidate = sourceIsbn?.let { existingByIsbn[normalizeIsbn(it)] }
                ?: existingByTitle[normalizedTitle]?.firstOrNull { normalizeAuthor(it.author) == normalizeAuthor(authorsText) || normalize(it.author).contains(normalizeAuthor(authorsText)) }
                ?: existingByTitle[normalizedTitle]?.firstOrNull()
            val existing = existingCandidate?.takeIf { it.id !in usedDestIds }
            val now = System.currentTimeMillis()
            val destId: String
            if (existing != null) {
                destId = existing.id
                usedDestIds += destId
                matched++
                // IMPORTANT: an existing BookNest book is matched only to attach imported
                // notes/quotes/sessions. Its reading state, progress, rating, review, dates,
                // favourite flag, cover and file stay exactly as they were in BookNest.
            } else {
                destId = uniqueBookId("rd_$sourceId", usedDestIds)
                usedDestIds += destId
                added++
                var coverPath: String? = null
                val coverName = src.string("coverFile")
                val coverBytes = coverName?.let { parsed.covers[it] }
                if (coverBytes != null) {
                    val file = File(coversDir, "reader_diary_${sourceId}_${File(coverName).name}")
                    runCatching { file.writeBytes(coverBytes) }.onSuccess { coverPath = file.absolutePath; importedCovers++ }
                }
                newOrUpdatedBooks += BookEntity(
                    id = destId, title = title, author = authorsText,
                    description = listOfNotNull(src.string("subtitle")?.takeIf { it.isNotBlank() }, src.string("annotation")?.takeIf { it.isNotBlank() }).joinToString("\n\n"),
                    genres = genresText, series = seriesName, seriesIndex = src.float("seriesNumber"),
                    language = src.string("language"), publisher = src.string("publisher"),
                    year = src.int("publicationYear"), isbn = sourceIsbn,
                    format = sourceFormat, filePath = "", coverPath = coverPath,
                    fileSize = 0L, contentHash = "",
                    addedAt = src.long("addedAt") ?: now, lastOpenedAt = src.long("updatedAt") ?: now,
                    status = when (sourceStatus) {
                        "READ" -> STATUS_FINISHED; "READING" -> STATUS_READING; else -> STATUS_WANT
                    },
                    progress = sourceProgress, rating = sourceRating, review = reviewText,
                    favorite = src.bool("favorite"),
                    startedAt = src.long("startedAt"), finishedAt = src.long("finishedAt"),
                    updatedAt = src.long("updatedAt") ?: now, chapterCount = 0
                )
            }
            destBySourceId[sourceId] = destId
        }

        database.withTransaction {
            newOrUpdatedBooks.forEach { database.bookDao().upsert(it) }

            val existingNoteKeys = database.diaryNoteDao().getAll()
                .map { Triple(it.bookId, it.createdAt, it.text) }.toMutableSet()
            val newNotes = mutableListOf<DiaryNoteEntity>()
            for (src in sourceNotes) {
                val destBook = destBySourceId[src.long("bookId") ?: continue] ?: continue
                val text = src.string("text")?.trim().orEmpty()
                if (text.isBlank()) continue
                val createdAt = src.long("createdAt") ?: System.currentTimeMillis()
                if (existingNoteKeys.add(Triple(destBook, createdAt, text))) {
                    newNotes += DiaryNoteEntity(
                        bookId = destBook, text = text, page = src.int("page"),
                        chapter = src.string("chapter"), createdAt = createdAt,
                        updatedAt = src.long("updatedAt") ?: createdAt
                    )
                }
            }
            if (newNotes.isNotEmpty()) {
                database.diaryNoteDao().insertAll(newNotes)
                importedNotes = newNotes.size
            }

            val existingQuoteKeys = database.diaryQuoteDao().getAll()
                .map { Triple(it.bookId, it.createdAt, it.text) }.toMutableSet()
            val newQuotes = mutableListOf<DiaryQuoteEntity>()
            for (src in sourceQuotes) {
                val destBook = destBySourceId[src.long("bookId") ?: continue] ?: continue
                val text = src.string("text")?.trim().orEmpty()
                if (text.isBlank()) continue
                val createdAt = src.long("createdAt") ?: System.currentTimeMillis()
                if (existingQuoteKeys.add(Triple(destBook, createdAt, text))) {
                    newQuotes += DiaryQuoteEntity(
                        bookId = destBook, text = text, page = src.int("page"),
                        chapter = src.string("chapter"), createdAt = createdAt,
                        updatedAt = src.long("updatedAt") ?: createdAt
                    )
                }
            }
            if (newQuotes.isNotEmpty()) {
                database.diaryQuoteDao().insertAll(newQuotes)
                importedQuotes = newQuotes.size
            }

            val existingSessions = database.sessionDao().getAll().map { Triple(it.bookId, it.startedAt, it.endedAt) }.toMutableSet()
            val newSessions = mutableListOf<ReadingSessionEntity>()
            for (src in sourceSessions) {
                val destBook = destBySourceId[src.long("bookId") ?: continue] ?: continue
                val started = src.long("startedAt") ?: continue
                val finished = src.long("finishedAt") ?: continue
                if (started <= 0L || finished < started) continue
                val rawDuration = ((finished - started) / 1000L).coerceAtLeast(0L)
                // ReaderDiary sessions are reading periods (often spanning many days), not
                // timed reading sessions. Only short events contribute to BookNest reading
                // time; period rows are kept as history with no timed duration.
                val duration = if (rawDuration in 5..MAX_TIMED_SESSION_SECONDS) rawDuration else 0L
                if (existingSessions.add(Triple(destBook, started, finished))) {
                    newSessions += ReadingSessionEntity(
                        bookId = destBook, startedAt = started, endedAt = finished,
                        durationSeconds = duration, charsRead = (src.int("pagesRead") ?: 0).toLong()
                    )
                }
            }
            if (newSessions.isNotEmpty()) {
                database.sessionDao().insertAll(newSessions)
                importedSessions = newSessions.size
            }

            val existingProgress = database.readingProgressDao().getAll().map { listOf(it.bookId, it.page, it.totalPages ?: 0, it.recordedAt) }.toMutableSet()
            val newProgress = mutableListOf<ReadingProgressEntity>()
            for (src in sourceProgress) {
                val destBook = destBySourceId[src.long("bookId") ?: continue] ?: continue
                val page = src.int("page") ?: continue
                val total = src.int("totalPages")?.takeIf { it > 0 }
                val recordedAt = src.long("recordedAt") ?: continue
                if (existingProgress.add(listOf(destBook, page, total ?: 0, recordedAt))) {
                    newProgress += ReadingProgressEntity(bookId = destBook, page = page, totalPages = total, recordedAt = recordedAt)
                }
            }
            // Make sure imported books have a page total snapshot even if the old backup
            // contained no progress rows; this feeds the pages goal.
            val progressBooks = database.readingProgressDao().getAll()
                .filter { it.totalPages != null && it.totalPages > 0 }.map { it.bookId }.toMutableSet()
            for (src in sourceBooks) {
                val destBook = destBySourceId[src.long("id") ?: continue] ?: continue
                val total = src.int("totalPages")?.takeIf { it > 0 } ?: continue
                if (destBook in progressBooks) continue
                val page = if (src.string("status") == "READ") total else (src.int("currentPage") ?: total).coerceIn(0, total)
                newProgress += ReadingProgressEntity(
                    bookId = destBook, page = page, totalPages = total,
                    recordedAt = src.long("finishedAt") ?: src.long("updatedAt") ?: System.currentTimeMillis()
                )
                progressBooks += destBook
            }
            if (newProgress.isNotEmpty()) {
                database.readingProgressDao().insertAll(newProgress)
                importedProgress = newProgress.size
            }

            val existingGoals = database.readingGoalDao().getAll().associateBy { it.year }
            val goalsToWrite = mutableListOf<ReadingGoalEntity>()
            for (src in sourceGoals) {
                val year = src.int("year") ?: continue
                val goal = ReadingGoalEntity(
                    year = year,
                    targetBooks = src.int("targetBooks")?.takeIf { it > 0 },
                    targetPages = src.int("targetPages")?.takeIf { it > 0 },
                    personalGoal = src.string("personalGoal")?.trim()?.takeIf { it.isNotEmpty() },
                    updatedAt = src.long("updatedAt") ?: System.currentTimeMillis()
                )
                if (goal.targetBooks == null && goal.targetPages == null && goal.personalGoal == null) continue
                val existing = existingGoals[year]
                if (existing == null || goal.updatedAt > existing.updatedAt) {
                    goalsToWrite += goal
                    importedGoals++
                }
            }
            if (goalsToWrite.isNotEmpty()) database.readingGoalDao().insertAll(goalsToWrite)
        }

        ReaderDiaryImportSummary(
            booksAdded = added, booksMatched = matched, notes = importedNotes,
            quotes = importedQuotes, sessions = importedSessions, goals = importedGoals,
            progress = importedProgress, covers = importedCovers
        )
    }

    private suspend fun readBackup(uri: Uri): ParsedBackup {
        val bytes = try {
            context.contentResolver.openInputStream(uri)?.use { readLimited(it, MAX_FILE_BYTES) }
                ?: throw ReaderDiaryImportException(ReaderDiaryImportException.Reason.IO)
        } catch (e: ReaderDiaryImportException) {
            throw e
        } catch (_: Exception) {
            throw ReaderDiaryImportException(ReaderDiaryImportException.Reason.IO)
        }
        if (bytes.isEmpty()) throw ReaderDiaryImportException(ReaderDiaryImportException.Reason.EMPTY)
        val jsonBytes: ByteArray
        val covers = linkedMapOf<String, ByteArray>()
        if (bytes.size >= 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
            var json: ByteArray? = null
            try {
                ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                    var entries = 0
                    var total = 0L
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        if (++entries > MAX_ZIP_ENTRIES) throw ReaderDiaryImportException(ReaderDiaryImportException.Reason.INVALID)
                        val name = entry.name.replace('\\', '/')
                        if (name.startsWith("/") || name.split('/').any { it == ".." }) {
                            throw ReaderDiaryImportException(ReaderDiaryImportException.Reason.INVALID)
                        }
                        if (entry.isDirectory) continue
                        when {
                            name == "backup.json" -> {
                                val loaded = readLimited(zip, MAX_JSON_BYTES)
                                json = loaded
                                total += loaded.size
                            }
                            name.startsWith("covers/") -> {
                                val coverName = name.removePrefix("covers/")
                                if (coverName.isBlank() || File(coverName).name != coverName || coverName.startsWith(".")) {
                                    throw ReaderDiaryImportException(ReaderDiaryImportException.Reason.INVALID)
                                }
                                if (covers.size >= MAX_COVERS) throw ReaderDiaryImportException(ReaderDiaryImportException.Reason.INVALID)
                                val cover = readLimited(zip, MAX_COVER_BYTES)
                                total += cover.size
                                if (total > MAX_UNCOMPRESSED) throw ReaderDiaryImportException(ReaderDiaryImportException.Reason.INVALID)
                                covers[coverName] = cover
                            }
                        }
                    }
                }
            } catch (e: ReaderDiaryImportException) {
                throw e
            } catch (_: Exception) {
                throw ReaderDiaryImportException(ReaderDiaryImportException.Reason.INVALID)
            }
            val parsedJson = json ?: throw ReaderDiaryImportException(ReaderDiaryImportException.Reason.INVALID)
            jsonBytes = parsedJson
        } else {
            jsonBytes = bytes
        }
        val root = try {
            JsonParser.parseString(String(jsonBytes, Charsets.UTF_8)).asJsonObject
        } catch (_: Exception) {
            throw ReaderDiaryImportException(ReaderDiaryImportException.Reason.INVALID)
        }
        return ParsedBackup(root, covers)
    }

    private fun readLimited(input: InputStream, limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(32 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > limit) throw ReaderDiaryImportException(ReaderDiaryImportException.Reason.INVALID)
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private fun normalize(value: String): String =
        value.lowercase().trim().replace(Regex("\\s+"), " ").replace(Regex("[«»\"'`]"), "")

    private fun normalizeAuthor(value: String): String =
        value.lowercase().substringBefore("http").substringBefore("https").replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    private fun normalizeIsbn(value: String): String = value.filter { it.isDigit() || it == 'X' || it == 'x' }

    private fun uniqueBookId(base: String, used: MutableSet<String>): String {
        var id = base
        while (id in used) id = base + "_" + UUID.randomUUID().toString().take(6)
        return id
    }

    private fun JsonObject.string(name: String): String? = get(name)?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.asString
    private fun JsonObject.long(name: String): Long? = get(name)?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.let { runCatching { it.asLong }.getOrNull() }
    private fun JsonObject.int(name: String): Int? = long(name)?.toInt()
    private fun JsonObject.float(name: String): Float? = get(name)?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.let { runCatching { it.asFloat }.getOrNull() }
    private fun JsonObject.bool(name: String): Boolean = get(name)?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.let { runCatching { it.asBoolean }.getOrNull() } ?: false
    private fun JsonObject.objArray(name: String): List<JsonObject> {
        val value: JsonElement = get(name) ?: return emptyList()
        if (!value.isJsonArray) return emptyList()
        return value.asJsonArray.mapNotNull { it.takeIf { e -> e.isJsonObject }?.asJsonObject }
    }

    companion object {
        private const val MAX_FILE_BYTES = 128 * 1024 * 1024
        private const val MAX_JSON_BYTES = 32 * 1024 * 1024
        private const val MAX_COVER_BYTES = 8 * 1024 * 1024
        private const val MAX_UNCOMPRESSED = 128L * 1024 * 1024
        private const val MAX_ZIP_ENTRIES = 5000
        private const val MAX_COVERS = 1000
        private const val MAX_TIMED_SESSION_SECONDS = 8L * 60 * 60
    }
}
