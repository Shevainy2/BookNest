package com.booknest.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.booknest.app.R
import com.booknest.app.BuildConfig
import com.booknest.app.domain.model.resolvePageTheme
import com.booknest.app.ui.components.BookNestTopBar
import com.booknest.app.ui.components.NestCard
import com.booknest.app.ui.components.PillTag
import com.booknest.app.ui.viewmodel.LibraryViewModel
import com.booknest.app.ui.viewmodel.SettingsViewModel
import com.booknest.app.update.AppUpdateManager
import com.booknest.app.update.UpdateCheckResult
import com.booknest.app.update.UpdateRelease
import kotlinx.coroutines.launch
import java.io.File

private sealed interface UpdateUiState {
    object Idle : UpdateUiState
    object Checking : UpdateUiState
    data class UpToDate(val version: String) : UpdateUiState
    data class Available(val release: UpdateRelease) : UpdateUiState
    data class Downloading(val release: UpdateRelease) : UpdateUiState
    data class Ready(val release: UpdateRelease, val file: File) : UpdateUiState
    data class Error(val message: String) : UpdateUiState
}

@Composable
fun SettingsScreen(
    settingsVm: SettingsViewModel,
    libraryVm: LibraryViewModel,
    onMenu: () -> Unit,
    onOpenReadingSettings: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenSync: () -> Unit,
    onOpenStorage: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenUpdateHistory: () -> Unit
) {
    val settings by settingsVm.settings.collectAsStateWithLifecycle()
    val books by libraryVm.books.collectAsStateWithLifecycle()
    var confirmWipe by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val updateManager = remember(context) { AppUpdateManager(context.applicationContext) }
    var updateState by remember { mutableStateOf<UpdateUiState>(UpdateUiState.Idle) }
    var updateDialogVisible by remember { mutableStateOf(false) }
    val currentVersion = BuildConfig.VERSION_NAME.substringBefore('-')
    val checkUpdates: (Boolean) -> Unit = { manual ->
        if (updateState !is UpdateUiState.Checking && updateState !is UpdateUiState.Downloading) {
            updateState = UpdateUiState.Checking
            scope.launch {
                when (val result = updateManager.checkForUpdate()) {
                    UpdateCheckResult.UpToDate -> updateState = UpdateUiState.UpToDate(currentVersion)
                    is UpdateCheckResult.Available -> {
                        updateState = UpdateUiState.Available(result.release)
                        updateDialogVisible = true
                    }
                    is UpdateCheckResult.Failed -> {
                        updateState = UpdateUiState.Error(result.message)
                        if (manual) updateDialogVisible = true
                    }
                }
            }
        }
    }
    val downloadUpdate: (UpdateRelease) -> Unit = { release ->
        if (updateState !is UpdateUiState.Downloading) {
            updateState = UpdateUiState.Downloading(release)
            scope.launch {
                updateManager.downloadUpdate(release)
                    .onSuccess { file -> updateState = UpdateUiState.Ready(release, file) }
                    .onFailure { error ->
                        updateState = UpdateUiState.Error(error.message ?: "Не удалось скачать обновление")
                    }
            }
        }
    }
    val installUpdate: (UpdateRelease, File) -> Unit = { release, file ->
        if (!updateManager.canInstallPackages()) {
            updateManager.openInstallPermissionSettings()
            updateState = UpdateUiState.Ready(release, file)
            updateDialogVisible = false
        } else {
            updateManager.installDownloaded(file)
                .onSuccess { updateDialogVisible = false }
                .onFailure { error ->
                    updateState = UpdateUiState.Error(error.message ?: "Не удалось открыть установщик APK")
                }
        }
    }
    val updateSubtitle = when (val state = updateState) {
        UpdateUiState.Idle -> "Текущая версия $currentVersion"
        UpdateUiState.Checking -> "Проверяем обновления на GitHub…"
        is UpdateUiState.UpToDate -> "Установлена последняя версия $currentVersion"
        is UpdateUiState.Available -> "Доступно обновление ${state.release.tagName}"
        is UpdateUiState.Downloading -> "Загрузка обновления ${state.release.versionName}…"
        is UpdateUiState.Ready -> "Обновление ${state.release.versionName} загружено — нажмите, чтобы установить"
        is UpdateUiState.Error -> "Не удалось проверить обновления — нажмите, чтобы повторить"
    }
    LaunchedEffect(Unit) { if (updateState is UpdateUiState.Idle) checkUpdates(false) }
    Scaffold(
        topBar = { BookNestTopBar(title = stringResource(R.string.settings_title), onMenu = onMenu) },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 100.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item("appearance") {
                SettingsGroup(stringResource(R.string.settings_group_appearance)) {
                    SettingsRow(Icons.Rounded.AutoStories, stringResource(R.string.reading_settings_title), stringResource(R.string.settings_reading_subtitle, resolvePageTheme(settings).name, settings.reader.fontSize.toInt()), onOpenReadingSettings)
                    SettingsDivider()
                    SettingsRow(Icons.Rounded.Palette, stringResource(R.string.appearance_title), stringResource(R.string.settings_appearance_subtitle), onOpenAppearance)
                }
            }
            item("theme") {
                SettingsGroup(stringResource(R.string.settings_group_theme)) {
                    Column(Modifier.padding(14.dp)) {
                        Text(stringResource(R.string.settings_app_theme), style = MaterialTheme.typography.titleSmall)
                        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("system" to R.string.theme_system, "light" to R.string.theme_light, "dark" to R.string.theme_dark).forEach { (mode, label) ->
                                PillTag(stringResource(label), selected = settings.themeMode == mode, onClick = {
                                    settingsVm.update { it.copy(themeMode = mode) }
                                }, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            item("data") {
                SettingsGroup(stringResource(R.string.settings_group_data)) {
                    SettingsRow(Icons.Rounded.Folder, stringResource(R.string.storage_title), stringResource(R.string.settings_storage_subtitle), onOpenStorage)
                    SettingsDivider()
                    SettingsRow(Icons.Rounded.Backup, stringResource(R.string.backup_title), stringResource(R.string.settings_backup_subtitle), onOpenBackup)
                    SettingsDivider()
                    SettingsRow(Icons.Rounded.CloudSync, stringResource(R.string.sync_title), stringResource(R.string.settings_sync_subtitle), onOpenSync)
                }
            }
            item("language") {
                SettingsGroup(stringResource(R.string.settings_group_language)) {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        LanguageRow("ru", stringResource(R.string.language_russian), settings.language) { settingsVm.setLanguage("ru") }
                        LanguageRow("uk", stringResource(R.string.language_ukrainian), settings.language) { settingsVm.setLanguage("uk") }
                        LanguageRow("en", stringResource(R.string.language_english), settings.language) { settingsVm.setLanguage("en") }
                    }
                }
            }
            item("about") {
                SettingsGroup(stringResource(R.string.settings_group_about)) {
                    SettingsRow(Icons.Rounded.Info, stringResource(R.string.about_title), stringResource(R.string.settings_about_subtitle), onOpenAbout)
                    SettingsDivider()
                    SettingsRow(Icons.Rounded.SystemUpdate, "Обновления", updateSubtitle) {
                        when (updateState) {
                            is UpdateUiState.Available, is UpdateUiState.Ready -> updateDialogVisible = true
                            is UpdateUiState.Checking, is UpdateUiState.Downloading -> Unit
                            else -> checkUpdates(true)
                        }
                    }
                    SettingsDivider()
                    SettingsRow(Icons.Rounded.History, "История обновлений", "Что менялось в каждой версии BookNest", onOpenUpdateHistory)
                }
            }
            item("wipe") {
                OutlinedButton(
                    onClick = { confirmWipe = true }, modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Rounded.DeleteForever, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.padding(3.dp))
                    Text(stringResource(R.string.settings_delete_all), color = MaterialTheme.colorScheme.error)
                }
            }
            item("privacy") {
                Text(
                    stringResource(R.string.settings_privacy_note),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }
        }
    }
    if (confirmWipe) {
        AlertDialog(
            onDismissRequest = { confirmWipe = false },
            title = { Text(stringResource(R.string.settings_delete_all_title)) },
            text = { Text(stringResource(R.string.settings_delete_all_text, books.size)) },
            confirmButton = {
                Button(
                    onClick = { confirmWipe = false; settingsVm.wipeAllData() },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text(stringResource(R.string.settings_delete_all_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmWipe = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
    if (updateDialogVisible) {
        UpdateDialog(
            state = updateState,
            onDismiss = { updateDialogVisible = false },
            onDownload = downloadUpdate,
            onInstall = installUpdate,
            onRetry = { checkUpdates(true) }
        )
    }
}

@Composable
private fun UpdateDialog(
    state: UpdateUiState,
    onDismiss: () -> Unit,
    onDownload: (UpdateRelease) -> Unit,
    onInstall: (UpdateRelease, File) -> Unit,
    onRetry: () -> Unit
) {
    val downloading = state is UpdateUiState.Downloading
    AlertDialog(
        onDismissRequest = { if (!downloading) onDismiss() },
        title = { Text("Обновление BookNest") },
        text = {
            Column {
                when (state) {
                    is UpdateUiState.Available -> {
                        Text("Доступна версия ${state.release.versionName}.")
                        if (state.release.notes.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                state.release.notes, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 14, overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    is UpdateUiState.Downloading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp)
                        Text("Загружаем APK обновления…", modifier = Modifier.padding(start = 12.dp))
                    }
                    is UpdateUiState.Ready -> Text(
                        "Обновление ${state.release.versionName} загружено. Нажмите «Установить» — откроется системный установщик APK."
                    )
                    is UpdateUiState.Error -> Text(state.message)
                    UpdateUiState.Checking -> Text("Проверяем обновления на GitHub…")
                    UpdateUiState.Idle, is UpdateUiState.UpToDate -> Text("Проверка обновлений…")
                }
            }
        },
        confirmButton = {
            when (state) {
                is UpdateUiState.Available -> Button(onClick = { onDownload(state.release) }) { Text("Скачать") }
                is UpdateUiState.Ready -> Button(onClick = { onInstall(state.release, state.file) }) { Text("Установить") }
                is UpdateUiState.Error -> Button(onClick = onRetry) { Text("Повторить") }
                else -> {}
            }
        },
        dismissButton = {
            if (!downloading) TextButton(onClick = onDismiss) { Text("Позже") }
        }
    )
}

@Composable
private fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 6.dp, bottom = 6.dp))
        NestCard(Modifier.fillMaxWidth()) { Column { content() } }
    }
}

@Composable
private fun SettingsRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(40.dp)) {
            androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(21.dp))
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SettingsDivider() {
    Surface(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f), modifier = Modifier.fillMaxWidth().height(1.dp).padding(horizontal = 14.dp)) {}
}

@Composable
private fun LanguageRow(tag: String, label: String, selected: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected == tag, onClick = onClick)
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}
