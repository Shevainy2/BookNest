package com.booknest.app.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.booknest.app.data.backup.BackupManager
import com.booknest.app.data.backup.BackupResult
import com.booknest.app.data.backup.BackupValidation
import com.booknest.app.data.prefs.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

@HiltViewModel
class BackupViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val backupManager: BackupManager,
    settingsRepository: SettingsRepository
) : ViewModel() {
    val settings = settingsRepository.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), com.booknest.app.domain.model.AppSettings())
    private val _backups = MutableStateFlow<List<File>>(emptyList())
    val backups: StateFlow<List<File>> = _backups

    init { refresh() }

    fun refresh() {
        _backups.value = backupManager.listInternalBackups()
    }

    suspend fun createBackup(uri: Uri, includeFiles: Boolean): BackupResult {
        val result = backupManager.createBackup(uri, includeFiles)
        refresh()
        return result
    }

    suspend fun validate(uri: Uri): BackupValidation = backupManager.validateUri(uri)
    suspend fun validateFile(file: File): BackupValidation = backupManager.validateFile(file)

    suspend fun restore(uri: Uri, confirmed: Boolean): BackupResult {
        val result = backupManager.restoreUri(uri, confirmed)
        refresh()
        return result
    }

    suspend fun restoreFile(file: File): BackupResult {
        val result = backupManager.restoreFile(file, true)
        refresh()
        return result
    }

    suspend fun createInternalNow(): File? {
        val file = backupManager.createInternalBackup(includeFiles = false, prefix = "auto")
        refresh()
        return file
    }
}
