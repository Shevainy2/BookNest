package com.booknest.app.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.booknest.app.R
import com.booknest.app.data.backup.BackupResult
import com.booknest.app.data.backup.BackupProgress
import com.booknest.app.data.backup.BackupSummary
import com.booknest.app.data.backup.BackupValidation
import com.booknest.app.ui.components.NestCard
import com.booknest.app.ui.viewmodel.BackupViewModel
import com.booknest.app.ui.viewmodel.SettingsViewModel
import kotlinx.coroutines.launch
import java.io.File
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupScreen(
    settingsVm: SettingsViewModel,
    onBack: () -> Unit,
    viewModel: BackupViewModel = hiltViewModel()
) {
    val settings by settingsVm.settings.collectAsStateWithLifecycle()
    val internalBackups by viewModel.backups.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var includeFiles by rememberSaveable { mutableStateOf(false) }
    var pendingUri by remember { mutableStateOf<Uri?>(null) }
    var pendingFile by remember { mutableStateOf<File?>(null) }
    var pendingValidation by remember { mutableStateOf<BackupValidation?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun toast(text: String) { Toast.makeText(context, text, Toast.LENGTH_LONG).show() }

    fun startCreate(uri: Uri?, withFiles: Boolean) {
        if (uri == null) return
        scope.launch {
            busy = true
            try {
                when (val result = viewModel.createBackup(uri, withFiles)) {
                    is BackupResult.Success -> toast(context.getString(R.string.backup_created))
                    is BackupResult.Error -> toast(result.message + if (result.detail.isNotBlank()) ": ${result.detail}" else "")
                }
            } finally {
                busy = false
            }
        }
    }
    val createLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        startCreate(uri, withFiles = false)
    }
    val createZipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        startCreate(uri, withFiles = true)
    }
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                busy = true
                val validation = viewModel.validate(uri)
                busy = false
                if (validation.summary.valid) {
                    pendingUri = uri
                    pendingFile = null
                    pendingValidation = validation
                } else toast(validation.summary.error ?: context.getString(R.string.backup_invalid))
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.backup_title)) },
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
                            Icon(Icons.Rounded.Backup, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
                            Text(stringResource(R.string.backup_intro_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 10.dp))
                        }
                        Text(stringResource(R.string.backup_intro_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                        Text(
                            if (settings.lastBackupAt > 0L) stringResource(R.string.backup_last_at, DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.getDefault()).format(Date(settings.lastBackupAt)))
                            else stringResource(R.string.backup_never),
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 10.dp)
                        )
                    }
                }
            }
            item("create") {
                NestCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(stringResource(R.string.backup_create_title), style = MaterialTheme.typography.titleMedium)
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.backup_include_files), style = MaterialTheme.typography.bodyMedium)
                                Text(stringResource(R.string.backup_include_files_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = includeFiles, onCheckedChange = { includeFiles = it })
                        }
                        Button(
                            onClick = {
                                val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US).format(Date())
                                if (includeFiles) {
                                    createZipLauncher.launch("booknest-backup-$stamp.zip")
                                } else {
                                    createLauncher.launch("booknest-backup-$stamp.json")
                                }
                            },
                            enabled = !busy, modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(48.dp), shape = RoundedCornerShape(15.dp)
                        ) {
                            Icon(Icons.Rounded.Save, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.backup_create_action))
                        }
                        OutlinedButton(
                            onClick = {
                                openLauncher.launch(
                                    arrayOf(
                                        "application/json", "application/zip", "application/x-zip-compressed",
                                        "application/octet-stream", "text/plain"
                                    )
                                )
                            },
                            enabled = !busy, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(48.dp), shape = RoundedCornerShape(15.dp)
                        ) {
                            Icon(Icons.Rounded.FileOpen, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.backup_restore_from_file))
                        }
                        Text(stringResource(R.string.backup_restore_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
            item("auto") {
                NestCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.backup_auto_title), style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(R.string.backup_auto_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = settings.autoBackupEnabled, onCheckedChange = { settingsVm.setAutoBackup(it) })
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    val file = viewModel.createInternalNow(includeFiles)
                                    toast(context.getString(if (file != null) R.string.backup_created else R.string.backup_failed))
                                }
                            },
                            modifier = Modifier.padding(top = 10.dp), shape = RoundedCornerShape(14.dp)
                        ) { Icon(Icons.Rounded.Backup, null, Modifier.size(17.dp)); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.backup_create_local_now)) }
                    }
                }
            }
            item("internal_title") {
                Text(stringResource(R.string.backup_internal_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
            }
            if (internalBackups.isEmpty()) {
                item("internal_empty") {
                    Text(stringResource(R.string.backup_internal_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
                }
            }
            items(internalBackups, key = { it.absolutePath }) { file ->
                val isSafety = file.name.startsWith("pre_restore_")
                NestCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (isSafety) Icons.Rounded.Restore else Icons.Rounded.CloudDownload, null, tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                            Text(if (isSafety) stringResource(R.string.backup_safety_title) else stringResource(R.string.backup_auto_item_title), style = MaterialTheme.typography.titleSmall)
                            Text(
                                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.getDefault()).format(Date(file.lastModified())) + " · ${file.length() / 1024} KB",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = {
                            scope.launch {
                                busy = true
                                val validation = viewModel.validateFile(file)
                                busy = false
                                if (validation.summary.valid) {
                                    pendingFile = file; pendingUri = null; pendingValidation = validation
                                } else toast(validation.summary.error ?: context.getString(R.string.backup_invalid))
                            }
                        }) { Text(stringResource(R.string.restore)) }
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
    val pendingSummary = pendingValidation?.summary
    if (pendingSummary != null && (pendingUri != null || pendingFile != null)) {
        AlertDialog(
            onDismissRequest = { pendingUri = null; pendingFile = null; pendingValidation = null },
            title = { Text(stringResource(R.string.backup_confirm_title)) },
            text = { BackupSummaryText(pendingSummary, context) },
            confirmButton = {
                Button(
                    onClick = {
                        val uri = pendingUri
                        val file = pendingFile
                        pendingUri = null; pendingFile = null; pendingValidation = null
                        scope.launch {
                            busy = true
                            val result = if (uri != null) viewModel.restore(uri, true) else if (file != null) viewModel.restoreFile(file) else null
                            busy = false
                            when (result) {
                                is BackupResult.Success -> toast(context.getString(R.string.backup_restored))
                                is BackupResult.Error -> toast(result.message + if (result.detail.isNotBlank()) ": ${result.detail}" else "")
                                null -> {}
                            }
                        }
                    }
                ) { Text(stringResource(R.string.backup_confirm_action)) }
            },
            dismissButton = { TextButton(onClick = { pendingUri = null; pendingFile = null; pendingValidation = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

@Composable
private fun BackupSummaryText(summary: BackupSummary, context: android.content.Context) {
    val date = if (summary.createdAt > 0) DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(summary.createdAt)) else "—"
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(context.getString(R.string.backup_summary_date, date), style = MaterialTheme.typography.bodyMedium)
        Text(context.getString(R.string.backup_summary_books, summary.bookCount), fontWeight = FontWeight.SemiBold)
        Text(context.getString(R.string.backup_summary_content, summary.bookmarkCount, summary.annotationCount, summary.collectionCount, summary.sessionCount), style = MaterialTheme.typography.bodyMedium)
        Text(
            if (summary.hasFiles) context.getString(R.string.backup_summary_files, summary.includedFileCount, summary.includedBytes / 1024 / 1024)
            else context.getString(R.string.backup_summary_no_files),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(context.getString(R.string.backup_confirm_warning), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
internal fun BackupProgressCard(progress: BackupProgress) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(progress.message, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                progress.fraction?.let { fraction ->
                    Text(
                        "${(fraction.coerceIn(0f, 1f) * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 12.dp)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            val fraction = progress.fraction
            val barModifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50))
            if (fraction == null) {
                LinearProgressIndicator(
                    modifier = barModifier,
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            } else {
                LinearProgressIndicator(
                    progress = { fraction.coerceIn(0f, 1f) },
                    modifier = barModifier,
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }
        }
    }
}
