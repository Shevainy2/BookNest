package com.booknest.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.booknest.app.R
import com.booknest.app.ui.components.NestCard
import com.booknest.app.ui.components.formatBytes
import com.booknest.app.ui.viewmodel.LibraryStorageViewModel
import com.booknest.app.ui.viewmodel.LibraryViewModel
import com.booknest.app.ui.viewmodel.SettingsViewModel
import com.booknest.app.ui.viewmodel.StorageMoveState

private sealed interface StorageTarget {
    data object Internal : StorageTarget
    data class External(val uri: Uri) : StorageTarget
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryStorageScreen(
    settingsVm: SettingsViewModel,
    libraryVm: LibraryViewModel,
    onBack: () -> Unit,
    viewModel: LibraryStorageViewModel = hiltViewModel()
) {
    val settings by settingsVm.settings.collectAsStateWithLifecycle()
    val books by libraryVm.books.collectAsStateWithLifecycle()
    val moveState by viewModel.moveState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val currentUri = remember(settings.libraryFolderUri) {
        settings.libraryFolderUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
    }
    val currentInfo = remember(currentUri) { viewModel.describeFolder(currentUri) }
    val pickerInitialUri = remember(currentUri, currentInfo?.available) {
        currentUri?.takeIf { currentInfo?.available == true }
    }
    val fileBooks = remember(books) { books.filter { it.filePath.isNotBlank() } }
    val totalBytes = remember(fileBooks) { fileBooks.sumOf { it.fileSize.coerceAtLeast(0L) } }
    val hasBooks = fileBooks.isNotEmpty()
    var confirmTarget by remember { mutableStateOf<StorageTarget?>(null) }

    fun folderLabel(target: StorageTarget): String = when (target) {
        StorageTarget.Internal -> context.getString(R.string.storage_internal_name)
        is StorageTarget.External -> viewModel.describeFolder(target.uri)?.name
            ?.takeIf { it.isNotBlank() }
            ?: context.getString(R.string.storage_folder_fallback)
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val granted = runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }.isSuccess
            if (!granted) {
                Toast.makeText(context, R.string.storage_permission_failed, Toast.LENGTH_LONG).show()
            } else {
                val info = viewModel.describeFolder(uri)
                if (info == null || !info.available) {
                    Toast.makeText(context, R.string.storage_folder_unavailable, Toast.LENGTH_LONG).show()
                } else {
                    confirmTarget = StorageTarget.External(uri)
                }
            }
        }
    }

    LaunchedEffect(moveState) {
        val state = moveState
        if (state is StorageMoveState.Finished) {
            val result = state.result
            val message = if (!result.success) {
                context.getString(R.string.storage_move_failed)
            } else {
                val base = when {
                    result.movedBooks > 0 && result.missingBooks > 0 ->
                        context.getString(R.string.storage_move_done_skipped, result.movedBooks, result.missingBooks)
                    result.movedBooks > 0 ->
                        context.getString(R.string.storage_move_done, result.movedBooks)
                    result.missingBooks > 0 ->
                        context.getString(R.string.storage_move_done_skipped, 0, result.missingBooks)
                    else -> context.getString(R.string.storage_folder_changed)
                }
                if (result.cleanupFailures > 0) {
                    base + " " + context.getString(R.string.storage_cleanup_warning, result.cleanupFailures)
                } else {
                    base
                }
            }
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            viewModel.clearResult()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.storage_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item("intro") {
                NestCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(18.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.FolderOpen, null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(30.dp)
                            )
                            Text(
                                stringResource(R.string.storage_intro_title),
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.padding(start = 10.dp)
                            )
                        }
                        Text(
                            stringResource(R.string.storage_intro_text),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
            }
            item("current") {
                NestCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(18.dp)) {
                        Text(
                            stringResource(R.string.storage_current_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            if (currentUri == null) {
                                stringResource(R.string.storage_internal_name)
                            } else {
                                currentInfo?.name?.takeIf { it.isNotBlank() }
                                    ?: stringResource(R.string.storage_folder_fallback)
                            },
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                        if (currentUri != null) {
                            currentInfo?.pathHint?.takeIf { it.isNotBlank() }?.let { path ->
                                Text(
                                    path,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                        }
                        Text(
                            stringResource(
                                if (currentUri == null) R.string.storage_internal_hint
                                else R.string.storage_external_hint
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                        if (currentUri != null && currentInfo?.available == false) {
                            Text(
                                stringResource(R.string.storage_folder_unavailable),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                        Text(
                            stringResource(R.string.storage_books_with_files, fileBooks.size, formatBytes(totalBytes)),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 12.dp)
                        )
                    }
                }
            }
            item("actions") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val primaryLabel = when {
                        currentUri != null && currentInfo?.available == false -> R.string.storage_choose_folder
                        currentUri != null && hasBooks -> R.string.storage_move_other
                        currentUri != null -> R.string.storage_choose_other_folder
                        hasBooks -> R.string.storage_choose_and_move
                        else -> R.string.storage_choose_folder
                    }
                    Button(
                        onClick = {
                            picker.launch(pickerInitialUri)
                        },
                        enabled = moveState !is StorageMoveState.Running,
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(17.dp)
                    ) {
                        Icon(Icons.Rounded.FolderOpen, null, Modifier.size(20.dp))
                        Spacer(Modifier.size(8.dp))
                        Text(stringResource(primaryLabel))
                    }
                    if (currentUri != null) {
                        OutlinedButton(
                            onClick = { confirmTarget = StorageTarget.Internal },
                            enabled = moveState !is StorageMoveState.Running,
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                            shape = RoundedCornerShape(17.dp)
                        ) {
                            Icon(Icons.Rounded.Folder, null, Modifier.size(19.dp))
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(R.string.storage_return_internal))
                        }
                    }
                    Text(
                        stringResource(R.string.storage_transfer_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }

    confirmTarget?.let { target ->
        val targetInfo = (target as? StorageTarget.External)?.let { viewModel.describeFolder(it.uri) }
        val targetLabel = folderLabel(target)
        AlertDialog(
            onDismissRequest = { confirmTarget = null },
            title = {
                Text(
                    stringResource(
                        if (hasBooks) R.string.storage_confirm_title else R.string.storage_confirm_empty_title
                    )
                )
            },
            text = {
                Text(
                    if (hasBooks) {
                        stringResource(
                            R.string.storage_confirm_text,
                            fileBooks.size,
                            formatBytes(totalBytes),
                            targetLabel
                        )
                    } else {
                        stringResource(R.string.storage_confirm_empty_text, targetLabel)
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmTarget = null
                        viewModel.moveTo((target as? StorageTarget.External)?.uri)
                    },
                    enabled = targetInfo?.available != false
                ) {
                    Text(stringResource(if (hasBooks) R.string.storage_confirm_move else R.string.storage_confirm_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmTarget = null }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    val running = moveState as? StorageMoveState.Running
    if (running != null) {
        val progress = if (running.totalBytes > 0L) {
            (running.doneBytes.toFloat() / running.totalBytes.toFloat()).coerceIn(0f, 1f)
        } else null
        AlertDialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
            title = { Text(stringResource(R.string.storage_moving_title)) },
            text = {
                Column {
                    if (progress != null) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    Text(
                        stringResource(
                            R.string.storage_progress,
                            formatBytes(running.doneBytes),
                            formatBytes(running.totalBytes)
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 14.dp)
                    )
                    if (running.title.isNotBlank()) {
                        Text(
                            running.title,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            },
            confirmButton = {}
        )
    }
}
