package com.booknest.app.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.RateReview
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.navigation.compose.hiltViewModel
import com.booknest.app.R
import com.booknest.app.data.local.BookEntity
import com.booknest.app.data.local.isReaderDiaryOnlyImport
import com.booknest.app.domain.model.AppSettings
import com.booknest.app.domain.model.STATUS_FINISHED
import com.booknest.app.domain.model.STATUS_READING
import com.booknest.app.domain.model.STATUS_WANT
import com.booknest.app.ui.components.BookCoverImage
import com.booknest.app.ui.components.BookNestTopBar
import com.booknest.app.ui.components.CozyBanner
import com.booknest.app.ui.components.EmptyState
import com.booknest.app.ui.components.NestCard
import com.booknest.app.ui.components.PillTag
import com.booknest.app.ui.components.RatingStars
import com.booknest.app.ui.components.statusLabel
import com.booknest.app.ui.theme.effectiveSeason
import com.booknest.app.ui.theme.effectiveDecorationIntensity
import com.booknest.app.ui.viewmodel.LibraryViewModel
import com.booknest.app.ui.viewmodel.ReaderDiaryImportViewModel
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private enum class DiaryTab(val titleRes: Int) {
    FINISHED(R.string.diary_tab_finished),
    READING(R.string.diary_tab_reading),
    WANT(R.string.diary_tab_planned),
    REVIEWS(R.string.diary_tab_reviews)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiaryScreen(
    libraryVm: LibraryViewModel,
    settingsVm: com.booknest.app.ui.viewmodel.SettingsViewModel,
    onMenu: () -> Unit,
    onOpenBook: (String) -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenGoals: () -> Unit = {},
    onOpenHistory: () -> Unit = {},
    onOpenNotesQuotes: () -> Unit = {},
    importVm: ReaderDiaryImportViewModel = hiltViewModel()
) {
    val settings by settingsVm.settings.collectAsStateWithLifecycle()
    val books by libraryVm.books.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val importState = importVm.state
    val pickReaderDiary = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importVm.startImport(uri)
    }
    LaunchedEffect(importState.message, importState.error) {
        val text = importState.message ?: importState.error
        if (text != null) {
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
            importVm.clearMessage()
        }
    }
    var tabName by rememberSaveable { mutableStateOf(DiaryTab.FINISHED.name) }
    val tab = DiaryTab.entries.firstOrNull { it.name == tabName && it != DiaryTab.REVIEWS } ?: DiaryTab.FINISHED
    val diaryOnlyCount = remember(books) { books.count { it.isReaderDiaryOnlyImport() } }
    var confirmDiaryCleanup by remember { mutableStateOf(false) }
    var editingBookId by remember { mutableStateOf<String?>(null) }
    val editingBook = books.firstOrNull { it.id == editingBookId }
    val locale = Locale.getDefault()
    var diaryMenuExpanded by remember { mutableStateOf(false) }
    var searchActive by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    // A book with reading progress is always "Читаю", even if an earlier write left its
    // status as WANT_TO_READ. The two diary sections are therefore mutually exclusive.
    val readingBooks = remember(books) {
        books.filter { it.status == STATUS_READING || (it.status == STATUS_WANT && it.progress > 0f) }
    }
    val plannedBooks = remember(books) {
        // Also hide a duplicate planned record of a book that is already being read or
        // finished (same title+author or same content hash). Such duplicates came from
        // older imports and otherwise stayed in "Планирую" next to the real reading card.
        val active = books.filter {
            it.status == STATUS_READING || it.status == STATUS_FINISHED ||
                (it.status == STATUS_WANT && it.progress > 0f)
        }
        val activeKeys = active.map { diaryWorkKey(it) }.toSet()
        val activeHashes = active.mapNotNull {
            it.contentHash.trim().lowercase().takeIf { hash -> hash.isNotEmpty() }
        }.toSet()
        books.filter { book ->
            book.status == STATUS_WANT && book.progress <= 0f &&
                diaryWorkKey(book) !in activeKeys &&
                (book.contentHash.isBlank() || book.contentHash.trim().lowercase() !in activeHashes)
        }
    }
    val filtered = remember(books, tab, query, readingBooks, plannedBooks) {
        val base = when (tab) {
            DiaryTab.FINISHED -> books.filter { it.status == STATUS_FINISHED }.sortedByDescending { it.finishedAt ?: it.updatedAt }
            DiaryTab.READING -> readingBooks.sortedByDescending { it.lastOpenedAt ?: it.updatedAt }
            DiaryTab.WANT -> plannedBooks.sortedByDescending { it.addedAt }
            DiaryTab.REVIEWS -> books.filter { it.review.isNotBlank() }.sortedByDescending { it.updatedAt }
        }
        val q = query.trim()
        if (q.isEmpty()) base else base.filter { book ->
            book.title.contains(q, true) || book.author.contains(q, true) ||
                book.series.orEmpty().contains(q, true) || book.genres.contains(q, true) ||
                book.review.contains(q, true)
        }
    }
    val finishedCount = books.count { it.status == STATUS_FINISHED }
    val readingCount = readingBooks.size
    val wantCount = plannedBooks.size
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth()) {
            CozyBanner(
                season = effectiveSeason(settings), intensity = effectiveDecorationIntensity(settings),
                modifier = Modifier.fillMaxWidth().height(168.dp)
            ) {}
            Row(
                Modifier.align(Alignment.TopStart).fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onMenu) { Icon(Icons.Rounded.Menu, stringResource(R.string.menu_open), tint = Color.White) }
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Text(
                        stringResource(R.string.diary_hero_title), color = Color(0xFFFFF5E6),
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1
                    )
                    Text(
                        stringResource(R.string.diary_hero_subtitle), color = Color(0xFFF5E7D8).copy(alpha = 0.85f),
                        style = MaterialTheme.typography.bodySmall, maxLines = 2, modifier = Modifier.padding(top = 1.dp)
                    )
                }
                IconButton(onClick = {
                    if (searchActive) { searchActive = false; query = "" } else searchActive = true
                }) {
                    Icon(
                        if (searchActive) Icons.Rounded.Clear else Icons.Rounded.Search,
                        stringResource(if (searchActive) R.string.search_close else R.string.search_open),
                        tint = Color.White
                    )
                }
                Box {
                    IconButton(onClick = { diaryMenuExpanded = true }) {
                        Icon(Icons.Rounded.MoreVert, stringResource(R.string.reader_more), tint = Color.White)
                    }
                    DropdownMenu(expanded = diaryMenuExpanded, onDismissRequest = { diaryMenuExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.diary_goals)) },
                            leadingIcon = { Icon(Icons.Rounded.AutoStories, null) },
                            onClick = { diaryMenuExpanded = false; onOpenGoals() }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.diary_history)) },
                            leadingIcon = { Icon(Icons.Rounded.AutoStories, null) },
                            onClick = { diaryMenuExpanded = false; onOpenHistory() }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.diary_notes_quotes)) },
                            leadingIcon = { Icon(Icons.Rounded.RateReview, null) },
                            onClick = { diaryMenuExpanded = false; onOpenNotesQuotes() }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.diary_import_reader)) },
                            leadingIcon = { Icon(Icons.Rounded.UploadFile, null) },
                            onClick = {
                                diaryMenuExpanded = false
                                pickReaderDiary.launch(
                                    arrayOf(
                                        "application/json", "text/plain",
                                        "application/zip", "application/x-zip-compressed",
                                        "application/octet-stream"
                                    )
                                )
                            }
                        )
                        if (diaryOnlyCount > 0) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.diary_cleanup_imported, diaryOnlyCount)) },
                                leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null) },
                                onClick = { diaryMenuExpanded = false; confirmDiaryCleanup = true }
                            )
                        }
                    }
                }
            }
        }
        if (searchActive) {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                placeholder = { Text(stringResource(R.string.diary_search_hint)) },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Clear, stringResource(R.string.clear)) }
                },
                singleLine = true, shape = RoundedCornerShape(18.dp)
            )
        }
        if (importState.importing) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(
                    stringResource(R.string.diary_import_in_progress),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 100.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item("summary") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DiaryCounter(
                        stringResource(R.string.status_finished), finishedCount, Modifier.weight(1f),
                        selected = tab == DiaryTab.FINISHED, onClick = { tabName = DiaryTab.FINISHED.name }
                    )
                    DiaryCounter(
                        stringResource(R.string.status_reading), readingCount, Modifier.weight(1f),
                        selected = tab == DiaryTab.READING, onClick = { tabName = DiaryTab.READING.name }
                    )
                    DiaryCounter(
                        stringResource(R.string.diary_counter_planned), wantCount, Modifier.weight(1f),
                        selected = tab == DiaryTab.WANT, onClick = { tabName = DiaryTab.WANT.name }
                    )
                }
            }
            if (filtered.isEmpty()) {
                item("empty") {
                    if (query.isNotBlank()) {
                        EmptyState(
                            icon = Icons.Rounded.Search,
                            title = stringResource(R.string.diary_search_empty_title),
                            text = stringResource(R.string.diary_search_empty_text)
                        )
                    } else {
                        EmptyState(
                            icon = if (tab == DiaryTab.REVIEWS) Icons.Rounded.RateReview else Icons.Rounded.AutoStories,
                            title = stringResource(if (books.isEmpty()) R.string.diary_empty_title else R.string.diary_no_entries_title),
                            text = if (books.isEmpty()) stringResource(R.string.diary_empty_text) else stringResource(R.string.diary_no_entries_text),
                            actionText = if (books.isEmpty()) stringResource(R.string.open_library) else null,
                            onAction = if (books.isEmpty()) onOpenLibrary else null
                        )
                    }
                }
            }
            items(filtered, key = { it.id }) { book ->
                DiaryBookCard(
                    book = book, locale = locale,
                    onClick = { onOpenBook(book.id) },
                    onEdit = { editingBookId = book.id }
                )
            }
        }
    }

    if (editingBook != null) {
        DiaryEntryDialog(
            book = editingBook, onDismiss = { editingBookId = null },
            onSave = { status, rating, review ->
                libraryVm.setStatus(editingBook.id, status)
                libraryVm.setRatingReview(editingBook.id, rating, review)
                editingBookId = null
            }
        )
    }
    if (confirmDiaryCleanup) {
        AlertDialog(
            onDismissRequest = { confirmDiaryCleanup = false },
            title = { Text(stringResource(R.string.diary_cleanup_title)) },
            text = { Text(stringResource(R.string.diary_cleanup_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiaryCleanup = false
                    libraryVm.deleteDiaryOnlyBooks { count ->
                        Toast.makeText(context, context.getString(R.string.diary_cleanup_done, count), Toast.LENGTH_SHORT).show()
                    }
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmDiaryCleanup = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

private fun diaryWorkKey(book: BookEntity): String =
    book.title.trim().lowercase(Locale.getDefault()) + "|" + book.author.trim().lowercase(Locale.getDefault())

@Composable
private fun DiaryCounter(
    label: String,
    count: Int,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick, modifier = modifier, shape = RoundedCornerShape(18.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Column(Modifier.padding(vertical = 11.dp, horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(count.toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun DiaryBookCard(book: BookEntity, locale: Locale, onClick: () -> Unit, onEdit: () -> Unit) {
    NestCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.fillMaxWidth().padding(12.dp)) {
                BookCoverImage(book.coverPath, book.title, Modifier.width(76.dp).height(112.dp), corner = 11.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            book.author.ifBlank { stringResource(R.string.unknown_author) },
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.Edit, stringResource(R.string.diary_edit_entry), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(statusLabel(book.status), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                    }
                    if (book.rating > 0) RatingStars(book.rating, Modifier.padding(start = 4.dp), starSize = 15.dp)
                }
                val date = when (book.status) {
                    STATUS_FINISHED -> book.finishedAt
                    STATUS_READING -> book.startedAt
                    else -> null
                }
                if (date != null) {
                    Text(
                        when (book.status) {
                            STATUS_FINISHED -> stringResource(R.string.diary_finished_on, formatDate(date, locale))
                            else -> stringResource(R.string.diary_started_on, formatDate(date, locale))
                        },
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 3.dp)
                    )
                }
                if (book.status == STATUS_READING) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                        Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
                            Box(Modifier.fillMaxWidth(book.progress.coerceIn(0f, 1f)).height(4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                        }
                        Text(stringResource(R.string.percent_short, (book.progress * 100).roundToInt()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp))
                    }
                }
                if (book.review.isNotBlank()) {
                    Text(
                        "«${book.review.take(150)}${if (book.review.length > 150) "…" else ""}»",
                        style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DiaryEntryDialog(book: BookEntity, onDismiss: () -> Unit, onSave: (String, Int, String) -> Unit) {
    var status by remember(book.id) { mutableStateOf(book.status) }
    var rating by remember(book.id) { mutableStateOf(book.rating) }
    var review by remember(book.id) { mutableStateOf(book.review) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.diary_edit_entry)) },
        text = {
            Column {
                Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(stringResource(R.string.diary_status_label), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                    listOf(STATUS_WANT, STATUS_READING, STATUS_FINISHED).forEach { s ->
                        PillTag(statusLabel(s), selected = status == s, onClick = { status = s })
                    }
                }
                Text(stringResource(R.string.diary_rating_label), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 14.dp))
                RatingStars(rating, Modifier.padding(top = 2.dp), onRatingChange = { rating = it })
                OutlinedTextField(
                    value = review, onValueChange = { review = it },
                    label = { Text(stringResource(R.string.diary_review_label)) },
                    placeholder = { Text(stringResource(R.string.review_hint)) },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp).heightIn(min = 130.dp),
                    shape = RoundedCornerShape(14.dp)
                )
                if (book.startedAt != null) {
                    Text(stringResource(R.string.diary_started_on, formatDate(book.startedAt, Locale.getDefault())), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                }
                if (book.finishedAt != null) {
                    Text(stringResource(R.string.diary_finished_on, formatDate(book.finishedAt, Locale.getDefault())), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { Button(onClick = { onSave(status, rating, review.trim()) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

private fun formatDate(timestamp: Long, locale: Locale): String =
    DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(Date(timestamp))
