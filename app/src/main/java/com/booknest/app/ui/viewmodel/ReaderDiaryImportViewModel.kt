package com.booknest.app.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.booknest.app.R
import com.booknest.app.data.importer.ReaderDiaryImportException
import com.booknest.app.data.importer.ReaderDiaryImportSummary
import com.booknest.app.data.importer.ReaderDiaryImporter
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class ReaderDiaryImportUiState(
    val importing: Boolean = false,
    val message: String? = null,
    val error: String? = null,
    val summary: ReaderDiaryImportSummary? = null
)

@HiltViewModel
class ReaderDiaryImportViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val importer: ReaderDiaryImporter
) : ViewModel() {
    var state by mutableStateOf(ReaderDiaryImportUiState())
        private set

    fun startImport(uri: Uri) {
        if (state.importing) return
        state = ReaderDiaryImportUiState(importing = true)
        viewModelScope.launch {
            val result = runCatching { withContext(Dispatchers.IO) { importer.import(uri) } }
            val summary = result.getOrNull()
            if (summary != null) {
                state = ReaderDiaryImportUiState(
                    message = context.getString(
                        R.string.diary_import_done,
                        summary.books, summary.notes, summary.quotes, summary.sessions, summary.goals
                    ),
                    summary = summary
                )
            } else {
                val error = result.exceptionOrNull()
                val text = when ((error as? ReaderDiaryImportException)?.reason) {
                    ReaderDiaryImportException.Reason.NOT_READER_DIARY -> context.getString(R.string.diary_import_no_data)
                    ReaderDiaryImportException.Reason.EMPTY -> context.getString(R.string.diary_import_no_files)
                    else -> context.getString(R.string.diary_import_error, error?.message ?: "")
                }
                state = ReaderDiaryImportUiState(error = text)
            }
        }
    }

    fun clearMessage() {
        state = state.copy(message = null, error = null)
    }
}
