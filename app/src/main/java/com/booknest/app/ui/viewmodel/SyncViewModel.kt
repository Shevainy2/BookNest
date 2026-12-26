package com.booknest.app.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.booknest.app.data.backup.BackupResult
import com.booknest.app.data.prefs.SettingsRepository
import com.booknest.app.data.sync.SyncInspection
import com.booknest.app.data.sync.SyncManager
import com.booknest.app.domain.model.AppSettings
import com.booknest.app.domain.model.SyncResolution
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class SyncViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val syncManager: SyncManager,
    settingsRepository: SettingsRepository
) : ViewModel() {
    val settings = settingsRepository.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    suspend fun export(treeUri: Uri, includeFiles: Boolean): BackupResult = syncManager.export(treeUri, includeFiles)
    suspend fun inspect(treeUri: Uri): SyncInspection = syncManager.inspect(treeUri)
    suspend fun apply(treeUri: Uri, resolutions: Map<String, SyncResolution>): BackupResult = syncManager.apply(treeUri, resolutions)
}
