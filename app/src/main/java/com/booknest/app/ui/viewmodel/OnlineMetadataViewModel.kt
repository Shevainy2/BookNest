package com.booknest.app.ui.viewmodel

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.booknest.app.R
import com.booknest.app.data.local.BookEntity
import com.booknest.app.data.metadata.MetadataCoverStore
import com.booknest.app.data.metadata.MetadataDiff
import com.booknest.app.data.metadata.MetadataField
import com.booknest.app.data.metadata.MetadataSearchService
import com.booknest.app.data.metadata.MetadataUpdateBuilder
import com.booknest.app.data.metadata.RemoteBook
import com.booknest.app.data.metadata.SearchOutcome
import com.booknest.app.data.metadata.SourceError
import com.booknest.app.data.metadata.SourceFailure
import com.booknest.app.data.metadata.SourceType
import com.booknest.app.data.repository.LibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

data class OnlineMetadataUiState(
    val query: String = "",
    val selectedSources: Set<SourceType> = SourceType.entries.toSet(),
    val loading: Boolean = false,
    val searched: Boolean = false,
    val results: List<RemoteBook> = emptyList(),
    val errors: List<SourceError> = emptyList(),
    val loadingDetailKey: String? = null,
    val preview: RemoteBook? = null,
    val diffs: List<MetadataDiff> = emptyList(),
    val selectedFields: Set<MetadataField> = emptySet(),
    val applying: Boolean = false,
    @StringRes val noticeRes: Int? = null
)

sealed interface MetadataApplyResult {
    data class Success(val coverFailed: Boolean = false) : MetadataApplyResult
    data class Error(@StringRes val messageRes: Int? = null, val detail: String? = null) : MetadataApplyResult
}

@HiltViewModel
class OnlineMetadataViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: LibraryRepository,
    private val searchService: MetadataSearchService,
    private val coverStore: MetadataCoverStore
) : ViewModel() {
    private val bookId: String = savedStateHandle.get<String>("bookId").orEmpty()
    private val _state = MutableStateFlow(OnlineMetadataUiState())
    val state: StateFlow<OnlineMetadataUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val book = repository.getBook(bookId) ?: return@launch
            _state.update { it.copy(query = defaultQuery(book)) }
        }
    }

    fun updateQuery(value: String) {
        _state.update { it.copy(query = value.take(300), noticeRes = null) }
    }

    fun toggleSource(source: SourceType) {
        _state.update {
            val selected = if (source in it.selectedSources) it.selectedSources - source else it.selectedSources + source
            it.copy(selectedSources = selected, noticeRes = null)
        }
    }

    fun consumeNotice() {
        _state.update { it.copy(noticeRes = null) }
    }

    fun search() {
        val current = _state.value
        if (current.loading) return
        val query = current.query.trim()
        val isUrl = query.startsWith("http://") || query.startsWith("https://")
        if (query.isBlank()) {
            _state.update { it.copy(noticeRes = R.string.metadata_empty_query) }
            return
        }
        if (!isUrl && current.selectedSources.isEmpty()) {
            _state.update { it.copy(noticeRes = R.string.metadata_select_source) }
            return
        }
        val sources = current.selectedSources
        _state.update {
            it.copy(
                loading = true, searched = true, results = emptyList(), errors = emptyList(),
                loadingDetailKey = null, preview = null, diffs = emptyList(), selectedFields = emptySet(),
                noticeRes = null
            )
        }
        viewModelScope.launch {
            val outcome = runCatching {
                if (isUrl) searchService.fetch(query) else searchService.search(query, sources)
            }.getOrElse {
                SearchOutcome(emptyList(), listOf(SourceError(reason = SourceFailure.PARSE_ERROR)))
            }
            _state.update { it.copy(loading = false, results = outcome.results, errors = outcome.errors) }
        }
    }

    fun selectResult(remote: RemoteBook) {
        val current = _state.value
        if (current.loadingDetailKey != null || current.applying) return
        _state.update { it.copy(loadingDetailKey = remote.sourceKey, noticeRes = null) }
        viewModelScope.launch {
            val detailed = runCatching { searchService.enrichDetails(remote) }.getOrDefault(remote)
            val book = repository.getBook(bookId)
            if (book == null) {
                _state.update { it.copy(loadingDetailKey = null, noticeRes = R.string.metadata_book_not_found) }
                return@launch
            }
            val diffs = MetadataUpdateBuilder.build(book, detailed)
            if (diffs.isEmpty()) {
                _state.update { it.copy(loadingDetailKey = null, noticeRes = R.string.metadata_no_new_fields) }
                return@launch
            }
            val notice = if (!remote.detailLoaded && !detailed.detailLoaded) R.string.metadata_details_partial else null
            _state.update {
                it.copy(
                    loadingDetailKey = null,
                    preview = detailed,
                    diffs = diffs,
                    selectedFields = diffs.filter { diff -> diff.defaultSelected }.map { diff -> diff.field }.toSet(),
                    noticeRes = notice
                )
            }
        }
    }

    fun dismissPreview() {
        if (_state.value.applying) return
        _state.update { it.copy(preview = null, diffs = emptyList(), selectedFields = emptySet()) }
    }

    fun toggleField(field: MetadataField) {
        if (_state.value.applying) return
        _state.update {
            val selected = if (field in it.selectedFields) it.selectedFields - field else it.selectedFields + field
            it.copy(selectedFields = selected)
        }
    }

    fun toggleAllFields() {
        if (_state.value.applying) return
        _state.update {
            val all = it.diffs.map { diff -> diff.field }.toSet()
            it.copy(selectedFields = if (it.selectedFields.size == all.size) emptySet() else all)
        }
    }

    suspend fun applySelected(): MetadataApplyResult {
        val current = _state.value
        val remote = current.preview ?: return MetadataApplyResult.Error(R.string.metadata_no_new_fields)
        if (current.applying) return MetadataApplyResult.Error(R.string.metadata_applying)
        if (current.selectedFields.isEmpty()) return MetadataApplyResult.Error(R.string.metadata_nothing_selected)
        _state.update { it.copy(applying = true, noticeRes = null) }

        var newCover: String? = null
        try {
            val book = repository.getBook(bookId) ?: return MetadataApplyResult.Error(R.string.metadata_book_not_found)
            var coverFailed = false
            if (MetadataField.COVER in current.selectedFields && remote.coverUrl != null) {
                newCover = coverStore.saveFromUrl(remote.coverUrl, book.id)
                if (newCover == null) coverFailed = true
            }
            val hasTextChanges = current.selectedFields.any { it != MetadataField.COVER }
            if (coverFailed && !hasTextChanges) {
                return MetadataApplyResult.Error(R.string.metadata_cover_failed)
            }
            val updated = MetadataUpdateBuilder.apply(book, remote, current.selectedFields, newCover)
            repository.updateBook(updated)
            val oldCover = book.coverPath
            if (newCover != null && !oldCover.isNullOrBlank() && oldCover != newCover) {
                deleteOldCoverIfUnused(oldCover, book.id)
            }
            _state.update { it.copy(preview = null, diffs = emptyList(), selectedFields = emptySet()) }
            return MetadataApplyResult.Success(coverFailed = coverFailed)
        } catch (e: Exception) {
            if (newCover != null) runCatching { File(newCover).delete() }
            return MetadataApplyResult.Error(detail = e.message)
        } finally {
            _state.update { it.copy(applying = false) }
        }
    }

    private suspend fun deleteOldCoverIfUnused(oldPath: String, bookId: String) {
        runCatching {
            if (repository.getAllBooks().any { it.id != bookId && it.coverPath == oldPath }) return
            val file = File(oldPath)
            if (file.isFile && file.parentFile?.canonicalPath == repository.coversDir().canonicalPath) file.delete()
        }
    }

    private fun defaultQuery(book: BookEntity): String = when {
        book.title.isNotBlank() && book.author.isNotBlank() -> "${book.title.trim()} ${book.author.trim()}"
        book.title.isNotBlank() -> book.title.trim()
        book.author.isNotBlank() -> book.author.trim()
        else -> book.isbn.orEmpty().trim()
    }.take(300)
}
