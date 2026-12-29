package com.booknest.app.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.booknest.app.data.storage.LibraryFolderInfo
import com.booknest.app.data.storage.LibraryMoveResult
import com.booknest.app.data.storage.LibraryStorage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface StorageMoveState {
    data object Idle : StorageMoveState
    data class Running(val doneBytes: Long, val totalBytes: Long, val title: String) : StorageMoveState
    data class Finished(val result: LibraryMoveResult) : StorageMoveState
}

@HiltViewModel
class LibraryStorageViewModel @Inject constructor(
    private val libraryStorage: LibraryStorage
) : ViewModel() {
    private val _moveState = MutableStateFlow<StorageMoveState>(StorageMoveState.Idle)
    val moveState: StateFlow<StorageMoveState> = _moveState.asStateFlow()

    fun describeFolder(uri: Uri?): LibraryFolderInfo? = uri?.let { libraryStorage.describeFolder(it) }

    fun moveTo(targetTreeUri: Uri?) {
        if (_moveState.value is StorageMoveState.Running) return
        viewModelScope.launch {
            _moveState.value = StorageMoveState.Running(0L, 0L, "")
            val result = try {
                libraryStorage.moveLibrary(targetTreeUri) { done, total, title ->
                    _moveState.value = StorageMoveState.Running(done, total, title)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LibraryMoveResult(false, error = e.message ?: "Не удалось перенести библиотеку")
            }
            _moveState.value = StorageMoveState.Finished(result)
        }
    }

    fun clearResult() {
        if (_moveState.value is StorageMoveState.Finished) _moveState.value = StorageMoveState.Idle
    }
}
