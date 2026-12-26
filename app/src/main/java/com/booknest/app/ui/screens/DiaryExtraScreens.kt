package com.booknest.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.booknest.app.R
import com.booknest.app.data.local.BookEntity
import com.booknest.app.data.local.DiaryNoteEntity
import com.booknest.app.data.local.DiaryQuoteEntity
import com.booknest.app.data.local.ReadingProgressEntity
import com.booknest.app.data.local.ReadingSessionEntity
import com.booknest.app.domain.model.STATUS_FINISHED
import com.booknest.app.ui.components.BookNestTopBar
import com.booknest.app.ui.components.EmptyState
import com.booknest.app.ui.components.NestCard
import com.booknest.app.ui.components.PillTag
import com.booknest.app.ui.viewmodel.LibraryViewModel
import java.text.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private fun yearOf(timestamp: Long): Int =
    Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).year

private fun dateTime(timestamp: Long, locale: Locale): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale).format(Date(timestamp))

private fun dateOnly(timestamp: Long, locale: Locale): String =
    DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(Date(timestamp))

@Composable
private fun DiaryBackIcon(onBack: () -> Unit) {
    IconButton(onClick = onBack) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back))
    }
}

private fun readingDuration(seconds: Long, locale: Locale): String {
    val totalMinutes = (seconds / 60).coerceAtLeast(1)
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return when {
        locale.language == "ru" -> if (hours > 0) "$hours ч $minutes мин" else "$minutes мин"
        locale.language == "uk" -> if (hours > 0) "$hours год $minutes хв" else "$minutes хв"
        else -> if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
    }
}

@Composable
fun DiaryGoalsScreen(libraryVm: LibraryViewModel, onBack: () -> Unit) {
    val books by libraryVm.books.collectAsStateWithLifecycle()
    val sessions by libraryVm.sessions.collectAsStateWithLifecycle()
    val progress by libraryVm.progressHistory.collectAsStateWithLifecycle()
    val goals by libraryVm.readingGoals.collectAsStateWithLifecycle()
    val currentYear = remember { LocalDate.now().year }
    var year by rememberSaveable { mutableStateOf(currentYear) }
    var booksText by remember { mutableStateOf("") }
    var pagesText by remember { mutableStateOf("") }
    var personalText by remember { mutableStateOf("") }
    val context = LocalContext.current
    val goal = goals.firstOrNull { it.year == year }
    val years = remember(goals, year, currentYear) {
        (goals.map { it.year } + currentYear + (currentYear + 1)).distinct().sortedDescending()
    }
    val finishedBooks = remember(books, year) {
        books.filter { it.status == STATUS_FINISHED && it.finishedAt?.let(::yearOf) == year }
    }
    val pagesRead = remember(finishedBooks, progress) {
        finishedBooks.sumOf { book ->
            progress.filter { it.bookId == book.id }.maxByOrNull { it.recordedAt }?.totalPages ?: 0
        }
    }
    val timeSeconds = remember(sessions, year) {
        sessions.filter { yearOf(it.startedAt) == year }.sumOf { it.durationSeconds }
    }
    val localLocale = Locale.getDefault()
    LaunchedEffect(year, goal?.updatedAt) {
        booksText = goal?.targetBooks?.toString().orEmpty()
        pagesText = goal?.targetPages?.toString().orEmpty()
        personalText = goal?.personalGoal.orEmpty()
    }
    fun save() {
        val bookTarget = booksText.toIntOrNull()
        val pageTarget = pagesText.toIntOrNull()
        when {
            (bookTarget != null && bookTarget <= 0) || (pageTarget != null && pageTarget <= 0) -> {
                Toast.makeText(context, context.getString(R.string.diary_goal_error_positive), Toast.LENGTH_SHORT).show()
            }
            bookTarget == null && pageTarget == null && personalText.isBlank() -> {
                Toast.makeText(context, context.getString(R.string.diary_goal_error_one), Toast.LENGTH_SHORT).show()
            }
            else -> {
                libraryVm.saveReadingGoal(year, bookTarget, pageTarget, personalText.ifBlank { null })
                Toast.makeText(context, context.getString(R.string.diary_goal_saved), Toast.LENGTH_SHORT).show()
            }
        }
    }
    Scaffold(
        topBar = {
            BookNestTopBar(
                title = stringResource(R.string.diary_goals),
                navigationIcon = { DiaryBackIcon(onBack) },
                subtitle = stringResource(R.string.diary_goal_edit, year)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item("years") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(years) { y -> PillTag(y.toString(), selected = y == year, onClick = { year = y }) }
                }
            }
            item("result") {
                NestCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.diary_goal_result, year), style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            GoalStat(stringResource(R.string.diary_goal_books_read), finishedBooks.size.toString(), Modifier.weight(1f))
                            GoalStat(stringResource(R.string.diary_goal_pages_read), pagesRead.toString(), Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "${stringResource(R.string.diary_goal_time_read)}: ${readingDuration(timeSeconds, localLocale)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (goal != null && ((goal.targetBooks != null && finishedBooks.size >= goal.targetBooks) ||
                        (goal.targetPages != null && pagesRead >= goal.targetPages))) {
                item("reached") {
                    NestCard(Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.EmojiEvents, null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(28.dp))
                            Column(Modifier.padding(start = 10.dp)) {
                                Text(stringResource(R.string.diary_goal_reached), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(stringResource(R.string.diary_goal_reached_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            if (goal != null) {
                item("progress") {
                    NestCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(stringResource(R.string.diary_goal_progress), style = MaterialTheme.typography.titleMedium)
                            goal.targetBooks?.let { GoalBar(stringResource(R.string.diary_goal_books), finishedBooks.size, it) }
                            goal.targetPages?.let { GoalBar(stringResource(R.string.diary_goal_pages), pagesRead, it) }
                            goal.personalGoal?.takeIf { it.isNotBlank() }?.let {
                                Text(it, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
            item("edit") {
                NestCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.diary_goal_edit, year), style = MaterialTheme.typography.titleLarge)
                        Text(
                            stringResource(R.string.diary_goal_edit_hint),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        OutlinedTextField(
                            value = booksText, onValueChange = { booksText = it.filter(Char::isDigit).take(6) },
                            label = { Text(stringResource(R.string.diary_goal_books_hint)) },
                            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp), shape = RoundedCornerShape(14.dp)
                        )
                        OutlinedTextField(
                            value = pagesText, onValueChange = { pagesText = it.filter(Char::isDigit).take(9) },
                            label = { Text(stringResource(R.string.diary_goal_pages_hint)) },
                            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp), shape = RoundedCornerShape(14.dp)
                        )
                        OutlinedTextField(
                            value = personalText, onValueChange = { personalText = it.take(600) },
                            label = { Text(stringResource(R.string.diary_goal_personal_hint)) },
                            placeholder = { Text(stringResource(R.string.diary_goal_personal_placeholder)) },
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp), shape = RoundedCornerShape(14.dp), minLines = 2
                        )
                        Button(onClick = { save() }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                            Text(stringResource(R.string.diary_goal_save))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GoalStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun GoalBar(label: String, current: Int, target: Int) {
    val fraction = (current.toFloat() / target.coerceAtLeast(1)).coerceIn(0f, 1f)
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$label: ${stringResource(R.string.diary_goal_of, current, target)}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(stringResource(R.string.percent_short, (fraction * 100).roundToInt()), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        Box(Modifier.fillMaxWidth().padding(top = 5.dp).height(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
            Box(Modifier.fillMaxWidth(fraction).height(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
        }
    }
}

@Composable
fun DiaryHistoryScreen(libraryVm: LibraryViewModel, onBack: () -> Unit) {
    val books by libraryVm.books.collectAsStateWithLifecycle()
    val sessions by libraryVm.sessions.collectAsStateWithLifecycle()
    val progress by libraryVm.progressHistory.collectAsStateWithLifecycle()
    val bookMap = remember(books) { books.associateBy { it.id } }
    var tab by rememberSaveable { mutableStateOf("sessions") }
    val localLocale = Locale.getDefault()
    val orderedSessions = remember(sessions) { sessions.sortedByDescending { it.startedAt } }
    val orderedProgress = remember(progress) { progress.sortedByDescending { it.recordedAt } }
    Scaffold(
        topBar = {
            BookNestTopBar(title = stringResource(R.string.diary_history), navigationIcon = { DiaryBackIcon(onBack) })
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item("tabs") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillTag(stringResource(R.string.diary_history_sessions), selected = tab == "sessions", onClick = { tab = "sessions" })
                    PillTag(stringResource(R.string.diary_history_progress), selected = tab == "progress", onClick = { tab = "progress" })
                }
            }
            if (tab == "sessions" && orderedSessions.isEmpty()) {
                item("empty") {
                    EmptyState(
                        icon = Icons.Rounded.EmojiEvents,
                        title = stringResource(R.string.diary_history_no_sessions),
                        text = stringResource(R.string.diary_history_no_sessions_desc)
                    )
                }
            }
            if (tab == "sessions") {
                items(orderedSessions, key = { it.id }) { session ->
                    SessionHistoryCard(session, bookMap[session.bookId]?.title, localLocale)
                }
            }
            if (tab == "progress" && orderedProgress.isEmpty()) {
                item("empty") {
                    EmptyState(
                        icon = Icons.Rounded.EmojiEvents,
                        title = stringResource(R.string.diary_history_no_progress),
                        text = stringResource(R.string.diary_history_no_progress_desc)
                    )
                }
            }
            if (tab == "progress") {
                items(orderedProgress, key = { it.id }) { item ->
                    ProgressHistoryCard(item, bookMap[item.bookId]?.title, localLocale)
                }
            }
        }
    }
}

@Composable
private fun SessionHistoryCard(session: ReadingSessionEntity, bookTitle: String?, locale: Locale) {
    val durationOrPages = when {
        session.durationSeconds > 0 -> readingDuration(session.durationSeconds, locale)
        session.charsRead > 0 -> "${session.charsRead} ${stringResource(R.string.diary_history_pages)}"
        else -> null
    }
    NestCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(bookTitle ?: stringResource(R.string.diary_history_book_deleted), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(dateTime(session.startedAt, locale), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (durationOrPages != null) {
                    Text(durationOrPages, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
            }
            Text(stringResource(R.string.diary_history_session_of), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun ProgressHistoryCard(progress: ReadingProgressEntity, bookTitle: String?, locale: Locale) {
    NestCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text(bookTitle ?: stringResource(R.string.diary_history_book_deleted), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Text(
                    if (progress.totalPages != null && progress.totalPages > 0) {
                        stringResource(R.string.reader_page_of, progress.page, progress.totalPages)
                    } else {
                        "${stringResource(R.string.diary_entry_page)} ${progress.page}"
                    },
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f)
                )
                Text(dateTime(progress.recordedAt, locale), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private enum class DiaryEntryKind { NOTE, QUOTE }

private data class DiaryEntryEdit(
    val kind: DiaryEntryKind,
    val id: Long,
    val bookId: String,
    val text: String,
    val page: Int?,
    val chapter: String?,
    val createdAt: Long
)

@Composable
fun DiaryNotesQuotesScreen(libraryVm: LibraryViewModel, onBack: () -> Unit) {
    val books by libraryVm.books.collectAsStateWithLifecycle()
    val notes by libraryVm.diaryNotes.collectAsStateWithLifecycle()
    val quotes by libraryVm.diaryQuotes.collectAsStateWithLifecycle()
    val bookMap = remember(books) { books.associateBy { it.id } }
    var tab by rememberSaveable { mutableStateOf(DiaryEntryKind.NOTE.name) }
    val kind = DiaryEntryKind.entries.firstOrNull { it.name == tab } ?: DiaryEntryKind.NOTE
    var editor by remember { mutableStateOf<DiaryEntryEdit?>(null) }
    var pendingNoteDelete by remember { mutableStateOf<DiaryNoteEntity?>(null) }
    var pendingQuoteDelete by remember { mutableStateOf<DiaryQuoteEntity?>(null) }
    val context = LocalContext.current
    val locale = Locale.getDefault()
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    Scaffold(
        topBar = {
            BookNestTopBar(title = stringResource(R.string.diary_notes_quotes), navigationIcon = { DiaryBackIcon(onBack) })
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item("actions") {
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillTag(stringResource(R.string.diary_notes_tab), selected = kind == DiaryEntryKind.NOTE, onClick = { tab = DiaryEntryKind.NOTE.name })
                        PillTag(stringResource(R.string.diary_quotes_tab), selected = kind == DiaryEntryKind.QUOTE, onClick = { tab = DiaryEntryKind.QUOTE.name })
                    }
                    Button(
                        onClick = {
                            val firstBook = books.firstOrNull()?.id.orEmpty()
                            editor = DiaryEntryEdit(
                                kind, 0L, firstBook, "", null, null, 0L
                            )
                        },
                        enabled = books.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                    ) {
                        Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(if (kind == DiaryEntryKind.NOTE) R.string.diary_note_add else R.string.diary_quote_add))
                    }
                }
            }
            if (kind == DiaryEntryKind.NOTE && notes.isEmpty()) {
                item("empty") {
                    EmptyState(icon = Icons.Rounded.Edit, title = stringResource(R.string.diary_notes_empty), text = stringResource(R.string.diary_notes_empty_desc))
                }
            }
            if (kind == DiaryEntryKind.NOTE) {
                items(notes, key = { it.id }) { note ->
                    DiaryEntryCard(
                        bookTitle = bookMap[note.bookId]?.title,
                        text = note.text, page = note.page, chapter = note.chapter,
                        date = dateOnly(note.createdAt, locale),
                        italic = false,
                        onEdit = { editor = DiaryEntryEdit(DiaryEntryKind.NOTE, note.id, note.bookId, note.text, note.page, note.chapter, note.createdAt) },
                        onDelete = { pendingNoteDelete = note },
                        onCopy = null
                    )
                }
            }
            if (kind == DiaryEntryKind.QUOTE && quotes.isEmpty()) {
                item("empty") {
                    EmptyState(icon = Icons.Rounded.ContentCopy, title = stringResource(R.string.diary_quotes_empty), text = stringResource(R.string.diary_quotes_empty_desc))
                }
            }
            if (kind == DiaryEntryKind.QUOTE) {
                items(quotes, key = { it.id }) { quote ->
                    DiaryEntryCard(
                        bookTitle = bookMap[quote.bookId]?.title,
                        text = "«${quote.text}»", page = quote.page, chapter = quote.chapter,
                        date = dateOnly(quote.createdAt, locale), italic = true,
                        onEdit = { editor = DiaryEntryEdit(DiaryEntryKind.QUOTE, quote.id, quote.bookId, quote.text, quote.page, quote.chapter, quote.createdAt) },
                        onDelete = { pendingQuoteDelete = quote },
                        onCopy = {
                            clipboard?.setPrimaryClip(ClipData.newPlainText("BookNest quote", quote.text))
                            Toast.makeText(context, context.getString(R.string.diary_quote_copied), Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            }
        }
    }
    editor?.let { initial ->
        DiaryEntryDialog(
            initial = initial, books = books,
            onDismiss = { editor = null },
            onSave = { saved ->
                if (saved.kind == DiaryEntryKind.NOTE) {
                    val existing = notes.firstOrNull { it.id == saved.id }
                    libraryVm.saveDiaryNote(
                        DiaryNoteEntity(
                            id = saved.id, bookId = saved.bookId, text = saved.text,
                            page = saved.page, chapter = saved.chapter,
                            createdAt = existing?.createdAt ?: System.currentTimeMillis()
                        )
                    )
                } else {
                    val existing = quotes.firstOrNull { it.id == saved.id }
                    libraryVm.saveDiaryQuote(
                        DiaryQuoteEntity(
                            id = saved.id, bookId = saved.bookId, text = saved.text,
                            page = saved.page, chapter = saved.chapter,
                            createdAt = existing?.createdAt ?: System.currentTimeMillis()
                        )
                    )
                }
                editor = null
            }
        )
    }
    pendingNoteDelete?.let { note ->
        DiaryDeleteDialog(onDismiss = { pendingNoteDelete = null }, onConfirm = {
            libraryVm.deleteDiaryNote(note)
            pendingNoteDelete = null
        })
    }
    pendingQuoteDelete?.let { quote ->
        DiaryDeleteDialog(onDismiss = { pendingQuoteDelete = null }, onConfirm = {
            libraryVm.deleteDiaryQuote(quote)
            pendingQuoteDelete = null
        })
    }
}

@Composable
private fun DiaryEntryCard(
    bookTitle: String?, text: String, page: Int?, chapter: String?, date: String, italic: Boolean,
    onEdit: () -> Unit, onDelete: () -> Unit, onCopy: (() -> Unit)?
) {
    NestCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    bookTitle ?: stringResource(R.string.diary_history_book_deleted),
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.Edit, stringResource(R.string.diary_edit), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.delete), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }
            Text(
                text, style = MaterialTheme.typography.bodyMedium.copy(fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal),
                modifier = Modifier.padding(top = 4.dp)
            )
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                Text(
                    buildString {
                        if (page != null) append(stringResource(R.string.diary_entry_page)).append(" $page · ")
                        if (!chapter.isNullOrBlank()) append(chapter).append(" · ")
                        append(date)
                    },
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                if (onCopy != null) {
                    TextButton(onClick = onCopy) { Text(stringResource(R.string.diary_copy)) }
                }
            }
        }
    }
}

@Composable
private fun DiaryDeleteDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.diary_delete_entry_title)) },
        text = { Text(stringResource(R.string.diary_delete_entry_text)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.delete)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DiaryEntryDialog(
    initial: DiaryEntryEdit, books: List<BookEntity>, onDismiss: () -> Unit, onSave: (DiaryEntryEdit) -> Unit
) {
    var bookId by remember(initial) { mutableStateOf(initial.bookId) }
    var text by remember(initial) { mutableStateOf(initial.text) }
    var pageText by remember(initial) { mutableStateOf(initial.page?.toString().orEmpty()) }
    var chapter by remember(initial) { mutableStateOf(initial.chapter.orEmpty()) }
    var bookMenu by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val selectedBook = books.firstOrNull { it.id == bookId }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    when (initial.kind) {
                        DiaryEntryKind.NOTE -> if (initial.id == 0L) R.string.diary_note_add else R.string.diary_note_edit
                        DiaryEntryKind.QUOTE -> if (initial.id == 0L) R.string.diary_quote_add else R.string.diary_quote_edit
                    }
                )
            )
        },
        text = {
            Column {
                Text(stringResource(R.string.diary_entry_book), style = MaterialTheme.typography.labelLarge)
                Box {
                    OutlinedButton(onClick = { bookMenu = true }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        Text(
                            selectedBook?.title ?: stringResource(R.string.diary_entry_choose_book),
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    DropdownMenu(expanded = bookMenu, onDismissRequest = { bookMenu = false }) {
                        books.forEach { book ->
                            DropdownMenuItem(
                                text = { Text(book.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                                onClick = { bookId = book.id; bookMenu = false }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = text, onValueChange = { text = it; error = false },
                    label = { Text(stringResource(R.string.diary_entry_text)) },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 110.dp),
                    shape = RoundedCornerShape(14.dp)
                )
                OutlinedTextField(
                    value = pageText, onValueChange = { pageText = it.filter(Char::isDigit).take(6) },
                    label = { Text(stringResource(R.string.diary_entry_page_optional)) },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp), shape = RoundedCornerShape(14.dp)
                )
                OutlinedTextField(
                    value = chapter, onValueChange = { chapter = it.take(120) },
                    label = { Text(stringResource(R.string.diary_entry_chapter_optional)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp), shape = RoundedCornerShape(14.dp)
                )
                if (error) {
                    Text(stringResource(R.string.diary_entry_required), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (text.isBlank() || bookId.isBlank()) error = true
                else onSave(
                    initial.copy(
                        bookId = bookId, text = text.trim(), page = pageText.toIntOrNull(),
                        chapter = chapter.trim().takeIf { it.isNotEmpty() }
                    )
                )
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
