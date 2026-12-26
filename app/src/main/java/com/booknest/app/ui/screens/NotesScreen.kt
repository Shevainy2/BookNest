package com.booknest.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.RateReview
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.booknest.app.R
import com.booknest.app.data.local.AnnotationEntity
import com.booknest.app.data.local.BookEntity
import com.booknest.app.data.local.BookmarkEntity
import com.booknest.app.domain.model.ReaderAnchor
import com.booknest.app.domain.model.highlightColors
import com.booknest.app.domain.model.parseHexColor
import com.booknest.app.ui.components.EmptyState
import com.booknest.app.ui.components.NestCard
import com.booknest.app.ui.components.PillTag
import com.booknest.app.ui.viewmodel.LibraryViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesScreen(
    bookId: String?,
    libraryVm: LibraryViewModel,
    onBack: () -> Unit,
    onOpenReader: (String) -> Unit
) {
    val books by libraryVm.books.collectAsStateWithLifecycle()
    val allAnnotations by libraryVm.allAnnotations.collectAsStateWithLifecycle()
    val allBookmarks by libraryVm.allBookmarks.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<AnnotationEntity?>(null) }
    val bookMap = remember(books) { books.associateBy { it.id } }
    val annotations = remember(allAnnotations, bookId) {
        allAnnotations.filter { bookId == null || it.bookId == bookId }.sortedWith(compareBy({ bookMap[it.bookId]?.title.orEmpty().lowercase() }, { it.chapterIndex }, { it.blockIndex }, { it.startOffset }))
    }
    val bookmarks = remember(allBookmarks, bookId) {
        allBookmarks.filter { bookId == null || it.bookId == bookId }.sortedByDescending { it.createdAt }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri, "wt")?.bufferedWriter()?.use {
                            it.write(buildNotesMarkdown(context, annotations, bookmarks, bookMap))
                        } ?: false
                        true
                    }.getOrDefault(false)
                }
                android.widget.Toast.makeText(context, context.getString(if (ok) R.string.notes_exported else R.string.notes_export_failed), android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.notes_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
                actions = {
                    IconButton(onClick = { exportLauncher.launch("booknest-notes.md") }, enabled = annotations.isNotEmpty() || bookmarks.isNotEmpty()) {
                        Icon(Icons.Rounded.Share, stringResource(R.string.notes_export))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillTag(stringResource(R.string.notes_tab_notes, annotations.size), selected = tab == 0, onClick = { tab = 0 }, leading = Icons.Rounded.RateReview)
                PillTag(stringResource(R.string.notes_tab_bookmarks, bookmarks.size), selected = tab == 1, onClick = { tab = 1 }, leading = Icons.Rounded.BookmarkBorder)
            }
            if (bookId != null) {
                val title = bookMap[bookId]?.title
                if (title != null) {
                    Text(stringResource(R.string.notes_for_book, title), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (tab == 0) {
                if (annotations.isEmpty()) {
                    EmptyState(
                        icon = Icons.Rounded.RateReview, title = stringResource(R.string.notes_empty_title),
                        text = stringResource(R.string.notes_empty_text), modifier = Modifier.fillMaxSize()
                    )
                } else {
                    LazyColumn(
                        Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(annotations, key = { it.id }) { annotation ->
                            AnnotationCard(
                                annotation = annotation, book = bookMap[annotation.bookId],
                                onOpen = {
                                    libraryVm.jumpToAnchor(annotation.bookId, ReaderAnchor(annotation.chapterIndex, annotation.blockIndex, annotation.startOffset)) {
                                        onOpenReader(annotation.bookId)
                                    }
                                },
                                onEdit = { editing = annotation },
                                onDelete = { libraryVm.deleteAnnotation(annotation) }
                            )
                        }
                    }
                }
            } else {
                if (bookmarks.isEmpty()) {
                    EmptyState(
                        icon = Icons.Rounded.BookmarkBorder, title = stringResource(R.string.bookmarks_empty_title),
                        text = stringResource(R.string.bookmarks_empty_all), modifier = Modifier.fillMaxSize()
                    )
                } else {
                    LazyColumn(
                        Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(bookmarks, key = { it.id }) { bookmark ->
                            BookmarkCard(
                                bookmark = bookmark, book = bookMap[bookmark.bookId],
                                onOpen = {
                                    libraryVm.jumpToAnchor(bookmark.bookId, ReaderAnchor(bookmark.chapterIndex, bookmark.blockIndex, bookmark.charOffset)) {
                                        onOpenReader(bookmark.bookId)
                                    }
                                },
                                onDelete = { libraryVm.deleteBookmark(bookmark) }
                            )
                        }
                    }
                }
            }
        }
    }
    editing?.let { annotation ->
        EditNoteDialog(
            annotation = annotation,
            onDismiss = { editing = null },
            onSave = { color, note ->
                libraryVm.saveAnnotation(annotation.copy(color = color, note = note, updatedAt = System.currentTimeMillis()))
                editing = null
            }
        )
    }
}

@Composable
private fun AnnotationCard(
    annotation: AnnotationEntity, book: BookEntity?,
    onOpen: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit
) {
    val colorMap = remember { highlightColors.toMap() }
    val highlight = parseHexColor(colorMap[annotation.color] ?: "#F3C969", Color(0xFFF3C969))
    NestCard(Modifier.fillMaxWidth(), onClick = onOpen) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(book?.title ?: stringResource(R.string.unknown_book), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        stringResource(R.string.notes_chapter_position, annotation.chapterIndex + 1),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) { Icon(Icons.Rounded.Edit, stringResource(R.string.edit), modifier = Modifier.size(18.dp)) }
                IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) { Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.delete), modifier = Modifier.size(18.dp)) }
            }
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(top = 8.dp)) {
                Box(Modifier.width(4.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(highlight))
                Text(
                    "«${annotation.selectedText}»", style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                    modifier = Modifier.padding(start = 10.dp), maxLines = 5, overflow = TextOverflow.Ellipsis
                )
            }
            if (annotation.note.isNotBlank()) {
                Text(annotation.note, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(DateTimeFormat(annotation.updatedAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                Icon(Icons.Rounded.OpenInNew, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                Text(stringResource(R.string.notes_open_in_book), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp))
            }
        }
    }
}

@Composable
private fun BookmarkCard(bookmark: BookmarkEntity, book: BookEntity?, onOpen: () -> Unit, onDelete: () -> Unit) {
    NestCard(Modifier.fillMaxWidth(), onClick = onOpen) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(book?.title ?: stringResource(R.string.unknown_book), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(bookmark.title.ifBlank { stringResource(R.string.bookmark_chapter_fallback, bookmark.chapterIndex + 1) }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) { Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.delete), modifier = Modifier.size(18.dp)) }
            }
            if (bookmark.excerpt.isNotBlank()) {
                Text(bookmark.excerpt, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp), maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(DateTimeFormat(bookmark.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                Icon(Icons.Rounded.OpenInNew, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                Text(stringResource(R.string.notes_open_in_book), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp))
            }
        }
    }
}

@Composable
private fun EditNoteDialog(annotation: AnnotationEntity, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var note by remember(annotation.id) { mutableStateOf(annotation.note) }
    var color by remember(annotation.id) { mutableStateOf(annotation.color) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.notes_edit_title)) },
        text = {
            Column {
                Text("«${annotation.selectedText.take(180)}${if (annotation.selectedText.length > 180) "…" else ""}»", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.reader_highlight_color), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp))
                Row(Modifier.padding(top = 6.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    highlightColors.forEach { (name, hex) ->
                        Box(Modifier.size(28.dp).clip(CircleShape).background(parseHexColor(hex, Color(0xFFF3C969)))
                            .border(if (color == name) 3.dp else 1.dp, if (color == name) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
                            .clickable { color = name })
                    }
                }
                OutlinedTextField(
                    value = note, onValueChange = { note = it },
                    label = { Text(stringResource(R.string.reader_note_hint)) },
                    modifier = Modifier.fillMaxWidth(), minLines = 3, shape = RoundedCornerShape(14.dp)
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(color, note.trim()) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun DateTimeFormat(timestamp: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.getDefault()).format(Date(timestamp))

private fun buildNotesMarkdown(
    context: android.content.Context, annotations: List<AnnotationEntity>, bookmarks: List<BookmarkEntity>,
    bookMap: Map<String, BookEntity>
): String {
    val sb = StringBuilder()
    sb.appendLine("# ${context.getString(R.string.notes_export_heading)}")
    sb.appendLine()
    sb.appendLine("## ${context.getString(R.string.notes_tab_notes, annotations.size)}")
    val grouped = annotations.groupBy { it.bookId }
    if (grouped.isEmpty()) sb.appendLine("_${context.getString(R.string.notes_export_empty)}_")
    for ((id, list) in grouped) {
        val book = bookMap[id]
        sb.appendLine("### ${book?.title ?: context.getString(R.string.unknown_book)}")
        if (book != null && book.author.isNotBlank()) sb.appendLine("*${book.author}*")
        for (annotation in list) {
            sb.appendLine("> ${annotation.selectedText.replace("\n", "\n> ")}")
            if (annotation.note.isNotBlank()) sb.appendLine().appendLine(annotation.note)
            sb.appendLine()
        }
    }
    sb.appendLine("## ${context.getString(R.string.notes_tab_bookmarks, bookmarks.size)}")
    if (bookmarks.isEmpty()) sb.appendLine("_${context.getString(R.string.notes_export_empty)}_")
    for ((id, list) in bookmarks.groupBy { it.bookId }) {
        val book = bookMap[id]
        sb.appendLine("### ${book?.title ?: context.getString(R.string.unknown_book)}")
        for (bookmark in list) {
            sb.appendLine("- **${bookmark.title.ifBlank { context.getString(R.string.bookmark_chapter_fallback, bookmark.chapterIndex + 1) }}** — ${bookmark.excerpt}")
        }
        sb.appendLine()
    }
    return sb.toString()
}
