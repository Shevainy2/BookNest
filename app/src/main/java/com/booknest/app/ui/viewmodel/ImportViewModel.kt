package com.booknest.app.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.booknest.app.data.importer.BookImportManager
import com.booknest.app.R
import com.booknest.app.domain.model.ImportProgress
import com.booknest.app.domain.model.ImportResult
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class AttachFileUiState(
    val busy: Boolean = false,
    val message: String? = null,
    val error: Boolean = false,
    val resultBookId: String? = null
)

@HiltViewModel
class ImportViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val importManager: BookImportManager
) : ViewModel() {
    private val _progress = MutableStateFlow(ImportProgress())
    val progress: StateFlow<ImportProgress> = _progress
    private val _results = MutableStateFlow<List<ImportResult>>(emptyList())
    val results: StateFlow<List<ImportResult>> = _results
    private val _resultsVisible = MutableStateFlow(false)
    val resultsVisible: StateFlow<Boolean> = _resultsVisible
    private val _attachState = MutableStateFlow(AttachFileUiState())
    val attachState: StateFlow<AttachFileUiState> = _attachState
    private var job: Job? = null

    fun importUris(uris: List<Uri>) {
        if (uris.isEmpty() || job?.isActive == true) return
        startBatch {
            uris.forEachIndexed { index, uri ->
                val name = importManager.nameForUri(uri)
                _progress.value = ImportProgress(true, index + 1, uris.size, name, "copying")
                val result = importManager.importUri(uri) { stage ->
                    _progress.value = _progress.value.copy(stage = stage)
                }
                _results.value = _results.value + result
            }
        }
    }

    fun importFromTree(treeUri: Uri) {
        if (job?.isActive == true) return
        startBatch {
            _progress.value = ImportProgress(true, 0, 0, "", "scanning")
            val uris = withContext(Dispatchers.IO) { importManager.collectTreeUris(treeUri) }
            uris.forEachIndexed { index, uri ->
                val name = importManager.nameForUri(uri)
                _progress.value = ImportProgress(true, index + 1, uris.size, name, "copying")
                val result = importManager.importUri(uri) { stage -> _progress.value = _progress.value.copy(stage = stage) }
                _results.value = _results.value + result
            }
        }
    }

    fun importSamples() {
        if (job?.isActive == true) return
        startBatch {
            val names = withContext(Dispatchers.IO) {
                runCatching { context.assets.list("samples")?.filter { it.endsWith(".fb2") }?.sorted().orEmpty() }.getOrDefault(emptyList())
            }
            names.forEachIndexed { index, name ->
                _progress.value = ImportProgress(true, index + 1, names.size, name, "copying")
                val result = withContext(Dispatchers.IO) {
                    context.assets.open("samples/$name").use { input ->
                        importManager.importStream(name, input) { stage -> _progress.value = _progress.value.copy(stage = stage) }
                    }
                }
                _results.value = _results.value + result
            }
        }
    }

    private fun startBatch(block: suspend () -> Unit) {
        _results.value = emptyList()
        _resultsVisible.value = false
        job = viewModelScope.launch {
            try {
                block()
            } catch (_: CancellationException) {
                _progress.value = _progress.value.copy(active = false)
            } catch (e: Exception) {
                _results.value = _results.value + ImportResult.Failure("", com.booknest.app.domain.model.ImportError.IO, e.message ?: "")
            } finally {
                _progress.value = _progress.value.copy(active = false)
                _resultsVisible.value = true
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }

    fun dismissResults() {
        _resultsVisible.value = false
    }

    fun attachFileToBook(bookId: String, uri: Uri) {
        if (_attachState.value.busy) return
        _attachState.value = AttachFileUiState(busy = true)
        viewModelScope.launch {
            val result = try {
                withContext(Dispatchers.IO) { importManager.attachUri(bookId, uri) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ImportResult.Failure(nameForUriSafe(uri), com.booknest.app.domain.model.ImportError.IO, e.message ?: "")
            }
            _attachState.value = when (result) {
                is ImportResult.Success -> {
                    val messageRes = if (result.bookId == bookId) R.string.attach_file_success else R.string.attach_file_merged
                    AttachFileUiState(
                        message = context.getString(messageRes, result.title),
                        resultBookId = result.bookId
                    )
                }
                is ImportResult.Failure -> AttachFileUiState(
                    error = true,
                    message = context.getString(
                        R.string.attach_file_error,
                        (result.detail.ifBlank { result.error.name }).take(180)
                    )
                )
                is ImportResult.Duplicate -> AttachFileUiState(
                    error = true,
                    message = context.getString(R.string.attach_file_duplicate, result.title)
                )
                is ImportResult.Cancelled -> AttachFileUiState()
            }
        }
    }

    fun clearAttachMessage() {
        _attachState.value = _attachState.value.copy(message = null, error = false, resultBookId = null)
    }

    private fun nameForUriSafe(uri: Uri): String =
        runCatching { importManager.nameForUri(uri) }.getOrDefault("book")
}
