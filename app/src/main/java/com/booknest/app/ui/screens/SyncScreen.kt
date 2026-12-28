package com.booknest.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.booknest.app.R
import com.booknest.app.data.backup.BackupProgress
import com.booknest.app.data.backup.BackupResult
import com.booknest.app.data.sync.SyncInspection
import com.booknest.app.domain.model.SyncConflict
import com.booknest.app.domain.model.SyncResolution
import com.booknest.app.ui.components.NestCard
import com.booknest.app.ui.viewmodel.SettingsViewModel
import com.booknest.app.ui.viewmodel.SyncViewModel
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SyncScreen(
    settingsVm: SettingsViewModel,
    onBack: () -> Unit,
    viewModel: SyncViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingInspection by remember { mutableStateOf<SyncInspection?>(null) }
    val resolutions = remember { mutableStateMapOf<String, SyncResolution>() }
    var busy by remember { mutableStateOf(false) }
    val folder = settings.syncFolderUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
    fun toast(text: String) { Toast.makeText(context, text, Toast.LENGTH_LONG).show() }
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            settingsVm.update { it.copy(syncFolderUri = uri.toString()) }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.sync_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item("intro") {
                NestCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(18.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.CloudSync, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
                            Text(stringResource(R.string.sync_intro_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 10.dp))
                        }
                        Text(stringResource(R.string.sync_intro_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 10.dp)) {
                            Icon(Icons.Rounded.CloudOff, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                            Text(stringResource(R.string.sync_offline_note), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                }
            }
            item("folder") {
                NestCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.primary)
                            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                Text(stringResource(R.string.sync_folder_title), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    folder?.lastPathSegment?.takeIf { it.isNotBlank() } ?: stringResource(R.string.sync_folder_not_selected),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                            }
                            OutlinedButton(onClick = { folderLauncher.launch(null) }, shape = RoundedCornerShape(14.dp)) { Text(stringResource(R.string.sync_choose_folder)) }
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.sync_include_files), style = MaterialTheme.typography.bodyMedium)
                                Text(stringResource(R.string.sync_include_files_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = settings.syncBookFiles, onCheckedChange = { checked -> settingsVm.update { it.copy(syncBookFiles = checked) } })
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    val target = folder ?: return@Button
                                    scope.launch {
                                        busy = true
                                        val result = viewModel.export(target, settings.syncBookFiles)
                                        busy = false
                                        when (result) {
                                            is BackupResult.Success -> toast(context.getString(R.string.sync_exported))
                                            is BackupResult.Error -> toast(result.message + if (result.detail.isNotBlank()) ": ${result.detail}" else "")
                                        }
                                    }
                                },
                                enabled = folder != null && !busy, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)
                            ) { Text(stringResource(R.string.sync_export)) }
                            OutlinedButton(
                                onClick = {
                                    val target = folder ?: return@OutlinedButton
                                    scope.launch {
                                        busy = true
                                        val inspection = viewModel.inspect(target)
                                        busy = false
                                        if (inspection.validation.summary.valid) {
                                            resolutions.clear()
                                            pendingInspection = inspection
                                        } else toast(inspection.validation.summary.error ?: context.getString(R.string.sync_invalid_file))
                                    }
                                },
                                enabled = folder != null && !busy, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)
                            ) { Text(stringResource(R.string.sync_inspect)) }
                        }
                    }
                }
            }
            item("providers") {
                Text(stringResource(R.string.sync_cloud_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
            }
            item("google") { CloudProviderCard("Google Drive", "Google Drive API · OAuth 2.0") }
            item("onedrive") { CloudProviderCard("OneDrive", "Microsoft Graph · OAuth 2.0") }
            item("cloud_note") {
                Text(
                    stringResource(R.string.sync_cloud_note),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
            item("limitations") {
                NestCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(stringResource(R.string.sync_how_title), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.sync_how_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
        }
        val currentProgress = progress
        AnimatedVisibility(
            visible = currentProgress != null,
            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp)
        ) {
            if (currentProgress != null) BackupProgressCard(currentProgress)
        }
        }
    }

    val inspection = pendingInspection
    if (inspection != null) {
        val conflicts = inspection.conflicts
        AlertDialog(
            onDismissRequest = { pendingInspection = null },
            title = { Text(stringResource(R.string.sync_dialog_title)) },
            text = {
                Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.sync_dialog_summary, inspection.localBookCount, inspection.remoteBookCount, inspection.newBookCount), style = MaterialTheme.typography.bodyMedium)
                    val summary = inspection.validation.summary
                    Text(
                        if (summary.hasFiles) stringResource(
                            R.string.backup_summary_files,
                            summary.includedFileCount,
                            summary.includedBytes / 1024 / 1024
                        ) else stringResource(R.string.backup_summary_no_files),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    if (conflicts.isEmpty()) {
                        Text(stringResource(R.string.sync_no_conflicts), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
                    } else {
                        Text(stringResource(R.string.sync_conflicts_title, conflicts.size), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                        val chosenCount = conflicts.count { it.bookId in resolutions }
                        Text(
                            if (chosenCount == conflicts.size) stringResource(R.string.sync_conflicts_ready)
                            else stringResource(R.string.sync_conflicts_hint, chosenCount, conflicts.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (chosenCount == conflicts.size) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                        conflicts.forEach { conflict -> ConflictRow(conflict, resolutions[conflict.bookId]) { choice -> resolutions[conflict.bookId] = choice } }
                    }
                    Text(stringResource(R.string.sync_dialog_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = {
                Button(
                    enabled = !busy && conflicts.all { it.bookId in resolutions },
                    onClick = {
                        val target = folder ?: return@Button
                        val decisions = resolutions.toMap()
                        pendingInspection = null
                        scope.launch {
                            busy = true
                            val result = viewModel.apply(target, decisions)
                            busy = false
                            when (result) {
                                is BackupResult.Success -> toast(context.getString(R.string.sync_applied))
                                is BackupResult.Error -> toast(result.message + if (result.detail.isNotBlank()) ": ${result.detail}" else "")
                            }
                        }
                    }
                ) { Text(stringResource(R.string.sync_apply)) }
            },
            dismissButton = { TextButton(onClick = { pendingInspection = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConflictRow(conflict: SyncConflict, selected: SyncResolution?, onSelect: (SyncResolution) -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text(conflict.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.sync_conflict_position), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
            FlowRow(
                Modifier.padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ConflictChoice(
                    text = stringResource(R.string.sync_keep_local, (conflict.localProgress * 100).roundToInt()),
                    selected = selected == SyncResolution.KEEP_LOCAL,
                    onClick = { onSelect(SyncResolution.KEEP_LOCAL) }
                )
                ConflictChoice(
                    text = stringResource(R.string.sync_take_remote, (conflict.remoteProgress * 100).roundToInt()),
                    selected = selected == SyncResolution.TAKE_REMOTE,
                    onClick = { onSelect(SyncResolution.TAKE_REMOTE) }
                )
            }
        }
    }
}

@Composable
private fun ConflictChoice(text: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    if (selected) {
        Button(onClick = onClick, shape = shape, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
            Icon(Icons.Rounded.Check, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(text)
        }
    } else {
        OutlinedButton(onClick = onClick, shape = shape, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
            Text(text)
        }
    }
}

@Composable
private fun CloudProviderCard(name: String, subtitle: String) {
    NestCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.size(42.dp)) {
                androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.CloudSync, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(name, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
                Text(stringResource(R.string.sync_not_configured), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp))
            }
        }
    }
}
