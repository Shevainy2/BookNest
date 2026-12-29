package com.booknest.app.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.booknest.app.data.JsonCodec
import com.booknest.app.data.local.AnnotationEntity
import com.booknest.app.data.local.BookmarkEntity
import com.booknest.app.data.local.ChapterEntity
import com.booknest.app.data.prefs.SettingsRepository
import com.booknest.app.data.repository.LibraryRepository
import com.booknest.app.domain.model.AppSettings
import com.booknest.app.domain.model.ReaderAnchor
import com.booknest.app.domain.model.STATUS_FINISHED
import com.booknest.app.domain.model.STATUS_READING
import com.booknest.app.ui.reader.readerChapterDisplayTitle
import com.booknest.formats.BlockType
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject

data class SearchHit(
    val chapterIndex: Int,
    val blockIndex: Int,
    val charOffset: Int,
    val chapterTitle: String,
    val before: String,
    val match: String,
    val after: String
)

@HiltViewModel
class ReaderViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val repository: LibraryRepository,
    settingsRepository: SettingsRepository
) : ViewModel() {
    val bookId: String = savedStateHandle.get<String>("bookId") ?: ""
    val book = repository.observeBook(bookId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val bookmarks: StateFlow<List<BookmarkEntity>> = repository.observeBookmarks(bookId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val annotations: StateFlow<List<AnnotationEntity>> = repository.observeAnnotations(bookId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val settings: StateFlow<AppSettings> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    private val _chapters = MutableStateFlow<List<ChapterEntity>>(emptyList())
    val chapters: StateFlow<List<ChapterEntity>> = _chapters
    private val _chaptersLoaded = MutableStateFlow(false)
    val chaptersLoaded: StateFlow<Boolean> = _chaptersLoaded

    private var tickerJob: Job? = null
    private var sessionActive = false
    private var activeSeconds = 0L
    private var lastInteraction = 0L

    init {
        viewModelScope.launch {
            _chapters.value = repository.getChapters(bookId)
            _chaptersLoaded.value = true
            repository.markOpened(bookId)
        }
    }

    fun savePosition(anchor: ReaderAnchor, progress: Float, pageNumber: Int? = null, totalPages: Int? = null) {
        // Persist even if the reader destination is popped immediately after a page turn:
        // otherwise canceling viewModelScope could drop the latest library-card progress.
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable) {
                repository.saveProgress(bookId, anchor, progress, pageNumber = pageNumber, totalPages = totalPages)
            }
        }
    }

    fun setStatus(status: String) {
        viewModelScope.launch { repository.setStatus(bookId, status) }
    }

    fun acceptReading() = setStatus(STATUS_READING)
    fun acceptFinished() = setStatus(STATUS_FINISHED)

    fun toggleBookmark(anchor: ReaderAnchor, chapterTitle: String, excerpt: String) {
        viewModelScope.launch {
            val existing = bookmarks.value.firstOrNull { bookmark ->
                bookmark.chapterIndex == anchor.chapterIndex && bookmark.blockIndex == anchor.blockIndex &&
                    kotlin.math.abs(bookmark.charOffset - anchor.charOffset) < 2
            }
            if (existing != null) {
                repository.deleteBookmark(existing)
            } else {
                repository.addBookmark(
                    BookmarkEntity(
                        id = UUID.randomUUID().toString(), bookId = bookId,
                        chapterIndex = anchor.chapterIndex, blockIndex = anchor.blockIndex,
                        charOffset = anchor.charOffset, title = chapterTitle,
                        excerpt = excerpt.trim().take(220), createdAt = System.currentTimeMillis()
                    )
                )
            }
        }
    }

    fun saveAnnotation(
        chapterIndex: Int, blockIndex: Int, startOffset: Int, endOffset: Int,
        selectedText: String, color: String, note: String, existingId: String? = null
    ) {
        if (selectedText.isBlank()) return
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            val existing = existingId?.let { id -> annotations.value.firstOrNull { it.id == id } }
            repository.saveAnnotation(
                AnnotationEntity(
                    id = existing?.id ?: UUID.randomUUID().toString(), bookId = bookId,
                    chapterIndex = chapterIndex, blockIndex = blockIndex,
                    startOffset = startOffset.coerceAtLeast(0), endOffset = endOffset.coerceAtLeast(startOffset + 1),
                    selectedText = selectedText, color = color, note = note,
                    createdAt = existing?.createdAt ?: now, updatedAt = now
                )
            )
        }
    }

    fun deleteAnnotation(annotation: AnnotationEntity) {
        viewModelScope.launch { repository.deleteAnnotation(annotation) }
    }

    fun deleteBookmark(bookmark: BookmarkEntity) {
        viewModelScope.launch { repository.deleteBookmark(bookmark) }
    }

    suspend fun search(query: String): List<SearchHit> = withContext(Dispatchers.Default) {
        val needle = query.trim()
        if (needle.isEmpty()) return@withContext emptyList()
        // Readers usually type «е» instead of «ё»; keep indices identical by replacing
        // one character with one character before case-insensitive matching.
        val foldedNeedle = needle.replace('ё', 'е').replace('Ё', 'Е')
        val result = mutableListOf<SearchHit>()
        for (chapter in _chapters.value) {
            val blocks = JsonCodec.decodeBlocks(chapter.blocksJson)
            for ((blockIndex, block) in blocks.withIndex()) {
                if (block.type == BlockType.IMAGE || block.type == BlockType.SEPARATOR) continue
                val text = block.text
                val foldedText = text.replace('ё', 'е').replace('Ё', 'Е')
                var from = 0
                while (result.size < 300) {
                    val index = foldedText.indexOf(foldedNeedle, from, ignoreCase = true)
                    if (index < 0) break
                    result += SearchHit(
                        chapterIndex = chapter.chapterIndex, blockIndex = blockIndex, charOffset = index,
                        chapterTitle = readerChapterDisplayTitle(chapter),
                        before = text.substring((index - 45).coerceAtLeast(0), index),
                        match = text.substring(index, index + needle.length),
                        after = text.substring(index + needle.length, (index + needle.length + 65).coerceAtMost(text.length))
                    )
                    from = index + needle.length.coerceAtLeast(1)
                }
            }
        }
        result
    }

    suspend fun exportNotes(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            val currentBook = book.value ?: return@withContext false
            val sb = StringBuilder()
            sb.appendLine("# ${currentBook.title}")
            if (currentBook.author.isNotBlank()) sb.appendLine("_${currentBook.author}_")
            sb.appendLine()
            sb.appendLine("## Заметки и выделения")
            if (annotations.value.isEmpty()) sb.appendLine("_Пока нет заметок._")
            val chapterTitles = _chapters.value.associate { it.chapterIndex to it.title }
            annotations.value.sortedWith(compareBy({ it.chapterIndex }, { it.blockIndex }, { it.startOffset })).forEach { annotation ->
                sb.appendLine("### ${chapterTitles[annotation.chapterIndex] ?: "Глава ${annotation.chapterIndex + 1}"}")
                sb.appendLine("> ${annotation.selectedText.replace("\n", "\n> ")}")
                if (annotation.note.isNotBlank()) sb.appendLine().appendLine(annotation.note)
                sb.appendLine()
            }
            sb.appendLine("## Закладки")
            if (bookmarks.value.isEmpty()) sb.appendLine("_Пока нет закладок._")
            bookmarks.value.sortedBy { it.chapterIndex }.forEach { bookmark ->
                sb.appendLine("- **${chapterTitles[bookmark.chapterIndex] ?: "Глава ${bookmark.chapterIndex + 1}"}** — ${bookmark.excerpt}")
            }
            context.contentResolver.openOutputStream(uri, "wt")?.bufferedWriter()?.use { it.write(sb.toString()) }
                ?: return@withContext false
            true
        } catch (_: Exception) {
            false
        }
    }

    fun startSession() {
        if (sessionActive) return
        sessionActive = true
        lastInteraction = SystemClock.elapsedRealtime()
        tickerJob = viewModelScope.launch {
            while (isActive) {
                delay(15_000)
                if (SystemClock.elapsedRealtime() - lastInteraction <= 120_000) {
                    activeSeconds += 15
                }
            }
        }
    }

    fun noteActivity() {
        lastInteraction = SystemClock.elapsedRealtime()
    }

    fun pauseSession() {
        if (!sessionActive) return
        sessionActive = false
        tickerJob?.cancel()
        tickerJob = null
        val seconds = activeSeconds
        activeSeconds = 0
        if (seconds >= 5) {
            val now = System.currentTimeMillis()
            viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
                withContext(NonCancellable) { repository.addSession(bookId, now - seconds * 1000, now, seconds) }
            }
        }
    }

    override fun onCleared() {
        tickerJob?.cancel()
        super.onCleared()
    }
}
