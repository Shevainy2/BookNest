package com.booknest.app.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.booknest.app.data.backup.BackupManager
import com.booknest.app.data.backup.BackupProgress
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
    private val _progress = MutableStateFlow<BackupProgress?>(null)
    val progress: StateFlow<BackupProgress?> = _progress

    init { refresh() }

    fun refresh() {
        _backups.value = backupManager.listInternalBackups()
    }

    suspend fun createBackup(uri: Uri, includeFiles: Boolean): BackupResult {
        return try {
            val result = backupManager.createBackup(uri, includeFiles) { _progress.value = it }
            refresh()
            result
        } finally {
            _progress.value = null
        }
    }

    suspend fun validate(uri: Uri): BackupValidation = try {
        backupManager.validateUri(uri) { _progress.value = it }
    } finally {
        _progress.value = null
    }

    suspend fun validateFile(file: File): BackupValidation = try {
        backupManager.validateFile(file) { _progress.value = it }
    } finally {
        _progress.value = null
    }

    suspend fun restore(uri: Uri, confirmed: Boolean): BackupResult {
        return try {
            val result = backupManager.restoreUri(uri, confirmed) { _progress.value = it }
            refresh()
            result
        } finally {
            _progress.value = null
        }
    }

    suspend fun restoreFile(file: File): BackupResult {
        return try {
            val result = backupManager.restoreFile(file, true) { _progress.value = it }
            refresh()
            result
        } finally {
            _progress.value = null
        }
    }

    suspend fun createInternalNow(includeFiles: Boolean): File? {
        return try {
            val file = backupManager.createInternalBackup(
                includeFiles = includeFiles, prefix = "auto",
                onProgress = { _progress.value = it }
            )
            refresh()
            file
        } finally {
            _progress.value = null
        }
    }
}
