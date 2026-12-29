package com.booknest.app.ui.screens

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RateReview
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.booknest.app.R
import com.booknest.app.data.local.BookEntity
import com.booknest.app.data.local.hasReadableFile
import com.booknest.app.data.local.CollectionEntity
import com.booknest.app.domain.model.STATUS_FINISHED
import com.booknest.app.domain.model.STATUS_READING
import com.booknest.app.domain.model.STATUS_WANT
import com.booknest.app.share.shareBookFile
import com.booknest.app.ui.components.BookCoverImage
import com.booknest.app.ui.components.EmptyState
import com.booknest.app.ui.components.NestCard
import com.booknest.app.ui.components.RatingStars
import com.booknest.app.ui.components.formatBytes
import com.booknest.app.ui.components.statusLabel
import com.booknest.app.ui.viewmodel.LibraryViewModel
import com.booknest.app.ui.viewmodel.ImportViewModel
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookDetailScreen(
    bookId: String,
    libraryVm: LibraryViewModel,
    onBack: () -> Unit,
    onRead: (String) -> Unit,
    onOpenNotes: (String) -> Unit,
    importVm: ImportViewModel,
    onOpenBook: (String) -> Unit = {},
    onOpenMetadata: (String) -> Unit = {}
) {
    val books by libraryVm.books.collectAsStateWithLifecycle()
    val shelves by libraryVm.shelves.collectAsStateWithLifecycle()
    val shelfBooks by libraryVm.shelfBooks.collectAsStateWithLifecycle()
    val collections by libraryVm.collections.collectAsStateWithLifecycle()
    val collectionBooks by libraryVm.collectionBooks.collectAsStateWithLifecycle()
    val annotations by libraryVm.allAnnotations.collectAsStateWithLifecycle()
    val book = books.firstOrNull { it.id == bookId }
    val hasReadableFile = book?.hasReadableFile() == true
    val context = LocalContext.current
    val attachState by importVm.attachState.collectAsStateWithLifecycle()
    val attachLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importVm.attachFileToBook(bookId, uri)
    }
    LaunchedEffect(attachState.message, attachState.resultBookId) {
        val message = attachState.message
        if (message != null) Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        val resultBookId = attachState.resultBookId
        if (message != null || resultBookId != null) {
            importVm.clearAttachMessage()
            if (resultBookId != null && resultBookId != bookId) onOpenBook(resultBookId)
        }
    }
    var showReview by remember { mutableStateOf(false) }
    var showEdit by remember { mutableStateOf(false) }
    var showOrganize by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var shareExpanded by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(book?.title ?: stringResource(R.string.book_details), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
                actions = {
                    if (book != null) {
                        Box {
                            IconButton(onClick = { shareExpanded = true }) {
                                Icon(Icons.Rounded.Share, stringResource(R.string.share_book))
                            }
                            DropdownMenu(
                                expanded = shareExpanded,
                                onDismissRequest = { shareExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.share_text)) },
                                    leadingIcon = { Icon(Icons.Rounded.Share, null) },
                                    onClick = {
                                        shareExpanded = false
                                        val text = buildShareText(context, book)
                                        val intent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_SUBJECT, book.title)
                                            putExtra(Intent.EXTRA_TEXT, text)
                                        }
                                        context.startActivity(Intent.createChooser(intent, context.getString(R.string.share_book)))
                                    }
                                )
                                if (hasReadableFile) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.share_file)) },
                                        leadingIcon = { Icon(Icons.Rounded.UploadFile, null) },
                                        onClick = {
                                            shareExpanded = false
                                            if (!shareBookFile(context, book)) {
                                                Toast.makeText(context, R.string.share_file_failed, Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    )
                                }
                            }
                        }
                        IconButton(onClick = { showEdit = true }) { Icon(Icons.Rounded.Edit, stringResource(R.string.edit)) }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        if (book == null) {
            EmptyState(Icons.Rounded.AutoStories, stringResource(R.string.book_not_found), "", Modifier.fillMaxSize().padding(padding),
                actionText = stringResource(R.string.back), onAction = onBack)
        } else {
            val noteCount = annotations.count { it.bookId == book.id && it.note.isNotBlank() }
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item("hero") {
                    NestCard(Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth().padding(16.dp)) {
                    BookCoverImage(book.coverPath, book.title, Modifier.width(124.dp).height(184.dp), corner = 14.dp)
                            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                                Text(book.title, style = MaterialTheme.typography.headlineSmall, maxLines = 4, overflow = TextOverflow.Ellipsis)
                                Text(
                                    book.author.ifBlank { stringResource(R.string.unknown_author) },
                                    style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                                if (!book.series.isNullOrBlank()) {
                                    Text(
                                        stringResource(R.string.series_with_index, book.series, book.seriesIndex?.let { " #${it.toInt()}" }.orEmpty()),
                                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(top = 6.dp)
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
                                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primaryContainer) {
                                    Text(statusLabel(book.status), color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                                }
                                if (book.progress > 0f || book.status == STATUS_READING) {
                                    Spacer(Modifier.height(12.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
                                            Box(Modifier.fillMaxWidth(book.progress.coerceIn(0f, 1f)).height(5.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                                        }
                                        Text(stringResource(R.string.percent_short, (book.progress * 100).roundToInt()), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 8.dp))
                                    }
                                }
                            }
                        }
                    }
                }
                item("primary") {
                    if (!hasReadableFile) {
                        Column(Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { attachLauncher.launch(arrayOf("*/*")) },
                                enabled = !attachState.busy,
                                modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(17.dp)
                            ) {
                                if (attachState.busy) {
                                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                                } else {
                                    Icon(Icons.AutoMirrored.Rounded.MenuBook, null, Modifier.size(20.dp))
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(if (attachState.busy) R.string.attach_file_busy else R.string.attach_file))
                            }
                            Text(
                                stringResource(R.string.attach_file_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 5.dp, start = 4.dp, end = 4.dp)
                            )
                        }
                    } else {
                        Button(onClick = { onRead(book.id) }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(17.dp)) {
                            Icon(if (book.progress > 0f) Icons.Rounded.PlayArrow else Icons.AutoMirrored.Rounded.MenuBook, null, Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                when {
                                    book.status == STATUS_FINISHED -> stringResource(R.string.read_again)
                                    book.progress > 0f || book.status == STATUS_READING -> stringResource(R.string.continue_reading_action)
                                    else -> stringResource(R.string.start_reading)
                                }
                            )
                        }
                    }
                }
                item("actions") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QuickAction(
                            icon = if (book.favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            label = stringResource(if (book.favorite) R.string.in_favorites else R.string.to_favorites),
                            active = book.favorite, modifier = Modifier.weight(1f)
                        ) { libraryVm.setFavorite(book.id, !book.favorite) }
                        QuickAction(Icons.Rounded.FolderSpecial, stringResource(R.string.organize), false, Modifier.weight(1f)) { showOrganize = true }
                        QuickAction(Icons.Rounded.RateReview, stringResource(R.string.notes_with_count, noteCount), noteCount > 0, Modifier.weight(1f)) { onOpenNotes(book.id) }
                    }
                }
                item("metadata") {
                    OutlinedButton(
                        onClick = { onOpenMetadata(book.id) },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(Icons.Rounded.Public, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.metadata_online_action))
                    }
                }
                item("status") {
                    NestCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text(stringResource(R.string.reading_status), style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(STATUS_WANT, STATUS_READING, STATUS_FINISHED).forEach { status ->
                                    val active = book.status == status
                                    Surface(
                                        shape = RoundedCornerShape(50), color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier.weight(1f).clickable { libraryVm.setStatus(book.id, status) }
                                    ) {
                                        Text(
                                            statusLabel(status), style = MaterialTheme.typography.labelMedium,
                                            color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 9.dp, horizontal = 4.dp), maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                item("impression") {
                    NestCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(R.string.my_impression), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                TextButton(onClick = { showReview = true }) {
                                    Icon(Icons.Rounded.Edit, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp))
                                    Text(stringResource(if (book.review.isBlank()) R.string.add_review else R.string.edit_review))
                                }
                            }
                            RatingStars(book.rating, onRatingChange = { newRating -> libraryVm.setRatingReview(book.id, newRating, book.review) })
                            if (book.review.isNotBlank()) {
                                Text(book.review, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
                            } else {
                                Text(stringResource(R.string.no_review_yet), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                            }
                            if (book.rating > 0 || book.review.isNotBlank()) {
                                Row(Modifier.padding(top = 8.dp)) {
                                    Icon(Icons.Rounded.DeleteOutline, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                                    TextButton(onClick = { libraryVm.setRatingReview(book.id, 0, "") }) { Text(stringResource(R.string.clear_impression)) }
                                }
                            }
                        }
                    }
                }
                item("description") {
                    NestCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text(stringResource(R.string.annotation), style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(8.dp))
                            Text(book.description.ifBlank { stringResource(R.string.no_description) }, style = MaterialTheme.typography.bodyMedium, color = if (book.description.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
                item("details") {
                    NestCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Text(stringResource(R.string.details_title), style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(2.dp))
                            if (book.genres.isNotBlank()) DetailRow(stringResource(R.string.field_genres), book.genres)
                            if (!book.series.isNullOrBlank()) DetailRow(stringResource(R.string.field_series), book.series + (book.seriesIndex?.let { " · #${it.toInt()}" } ?: ""))
                            if (!book.publisher.isNullOrBlank() || book.year != null) DetailRow(stringResource(R.string.field_published), listOfNotNull(book.publisher?.takeIf { it.isNotBlank() }, book.year?.toString()).joinToString(", "))
                            if (!book.language.isNullOrBlank()) DetailRow(stringResource(R.string.field_language), book.language)
                            if (!book.isbn.isNullOrBlank()) DetailRow("ISBN", book.isbn)
                            DetailRow(stringResource(R.string.field_format), "${book.format} · ${formatBytes(book.fileSize)}")
                            DetailRow(stringResource(R.string.field_chapters), book.chapterCount.toString())
                            book.startedAt?.let { DetailRow(stringResource(R.string.field_started), formatDate(it)) }
                            book.finishedAt?.let { DetailRow(stringResource(R.string.field_finished), formatDate(it)) }
                            DetailRow(stringResource(R.string.field_added), formatDate(book.addedAt))
                        }
                    }
                }
                item("delete") {
                    OutlinedButton(
                        onClick = { showDelete = true }, modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.delete_from_library), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    if (book != null) {
        if (showReview) {
            ReviewDialog(book, onDismiss = { showReview = false }) { rating, review ->
                libraryVm.setRatingReview(book.id, rating, review)
                showReview = false
            }
        }
        if (showEdit) {
            EditMetadataDialog(book, onDismiss = { showEdit = false }) { updated ->
                libraryVm.updateBook(updated)
                showEdit = false
            }
        }
        if (showOrganize) {
            OrganizeBookDialog(
                book = book, shelves = shelves, shelfBooks = shelfBooks,
                collections = collections, collectionBooks = collectionBooks,
                libraryVm = libraryVm, onDismiss = { showOrganize = false }
            )
        }
        if (showDelete) {
            DeleteBookDialog(book, onDismiss = { showDelete = false }) { deleteFiles ->
                libraryVm.deleteBook(book, deleteFiles)
                showDelete = false
                onBack()
            }
        }
    }
}

@Composable
private fun QuickAction(icon: ImageVector, label: String, active: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp), color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp, modifier = modifier.clickable(onClick = onClick)
    ) {
        Column(Modifier.padding(vertical = 12.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(23.dp))
            Spacer(Modifier.height(5.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(108.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun ReviewDialog(book: BookEntity, onDismiss: () -> Unit, onSave: (Int, String) -> Unit) {
    var rating by remember { mutableStateOf(book.rating) }
    var review by remember { mutableStateOf(book.review) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.review_title)) },
        text = {
            Column {
                Text(book.title, style = MaterialTheme.typography.titleMedium)
                RatingStars(rating, modifier = Modifier.padding(top = 6.dp), onRatingChange = { rating = it })
                OutlinedTextField(
                    value = review, onValueChange = { review = it },
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 140.dp),
                    placeholder = { Text(stringResource(R.string.review_hint)) }, shape = RoundedCornerShape(14.dp)
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(rating, review.trim()) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun EditMetadataDialog(book: BookEntity, onDismiss: () -> Unit, onSave: (BookEntity) -> Unit) {
    var title by remember { mutableStateOf(book.title) }
    var author by remember { mutableStateOf(book.author) }
    var description by remember { mutableStateOf(book.description) }
    var genres by remember { mutableStateOf(book.genres) }
    var series by remember { mutableStateOf(book.series.orEmpty()) }
    var seriesIndex by remember { mutableStateOf(book.seriesIndex?.toString().orEmpty()) }
    var language by remember { mutableStateOf(book.language.orEmpty()) }
    var publisher by remember { mutableStateOf(book.publisher.orEmpty()) }
    var year by remember { mutableStateOf(book.year?.toString().orEmpty()) }
    var isbn by remember { mutableStateOf(book.isbn.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_metadata)) },
        text = {
            Column(Modifier.heightIn(max = 540.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                MetaField(stringResource(R.string.field_title), title) { title = it }
                MetaField(stringResource(R.string.field_author), author) { author = it }
                MetaField(stringResource(R.string.field_genres), genres) { genres = it }
                MetaField(stringResource(R.string.field_series), series) { series = it }
                MetaField(stringResource(R.string.field_series_index), seriesIndex, KeyboardType.Decimal) { seriesIndex = it }
                MetaField(stringResource(R.string.field_language), language) { language = it }
                MetaField(stringResource(R.string.field_publisher), publisher) { publisher = it }
                MetaField(stringResource(R.string.field_year), year, KeyboardType.Number) { year = it }
                MetaField("ISBN", isbn) { isbn = it }
                OutlinedTextField(
                    value = description, onValueChange = { description = it },
                    label = { Text(stringResource(R.string.field_description)) }, modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp),
                    shape = RoundedCornerShape(14.dp)
                )
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank(), onClick = {
                onSave(
                    book.copy(
                        title = title.trim(), author = author.trim(), description = description.trim(),
                        genres = genres.trim(), series = series.trim().ifBlank { null },
                        seriesIndex = seriesIndex.replace(',', '.').toFloatOrNull(),
                        language = language.trim().ifBlank { null }, publisher = publisher.trim().ifBlank { null },
                        year = year.trim().toIntOrNull(), isbn = isbn.trim().ifBlank { null }
                    )
                )
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun MetaField(label: String, value: String, keyboardType: KeyboardType = KeyboardType.Text, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType), modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)
    )
}

@Composable
private fun OrganizeBookDialog(
    book: BookEntity, shelves: List<com.booknest.app.data.local.ShelfEntity>,
    shelfBooks: List<com.booknest.app.data.local.ShelfBookEntity>,
    collections: List<CollectionEntity>, collectionBooks: List<com.booknest.app.data.local.CollectionBookEntity>,
    libraryVm: LibraryViewModel, onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.organize_title)) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.organize_shelves), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                shelves.forEach { shelf ->
                    val checked = shelfBooks.any { it.shelfId == shelf.id && it.bookId == book.id }
                    Row(Modifier.fillMaxWidth().clickable {
                        if (checked) libraryVm.removeBookFromShelf(shelf.id, book.id) else libraryVm.addBookToShelf(shelf.id, book.id)
                    }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = checked, onCheckedChange = null)
                        Text(shelfDisplayName(shelf), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Text(stringResource(R.string.organize_collections), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 12.dp))
                val manual = collections.filter { it.kind == "MANUAL" }
                if (manual.isEmpty()) {
                    Text(stringResource(R.string.organize_no_collections), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                }
                manual.forEach { collection ->
                    val currentIds = collectionBooks.filter { it.collectionId == collection.id }.sortedBy { it.position }.map { it.bookId }
                    val checked = book.id in currentIds
                    Row(Modifier.fillMaxWidth().clickable {
                        val next = if (checked) currentIds - book.id else currentIds + book.id
                        libraryVm.setCollectionBooks(collection.id, next)
                    }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = checked, onCheckedChange = null)
                        Text(collectionDisplayName(collection), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (collections.any { it.kind == "SMART" }) {
                    Text(stringResource(R.string.organize_smart_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) } }
    )
}

@Composable
private fun DeleteBookDialog(book: BookEntity, onDismiss: () -> Unit, onDelete: (Boolean) -> Unit) {
    var deleteFile by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.delete_book_title)) },
        text = {
            Column {
                Text(stringResource(R.string.delete_book_text, book.title))
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth().clickable { deleteFile = false }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = !deleteFile, onClick = { deleteFile = false })
                    Text(stringResource(R.string.delete_record_only), style = MaterialTheme.typography.bodyMedium)
                }
                Row(Modifier.fillMaxWidth().clickable { deleteFile = true }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = deleteFile, onClick = { deleteFile = true })
                    Text(stringResource(R.string.delete_with_file), style = MaterialTheme.typography.bodyMedium)
                }
                Text(stringResource(R.string.delete_original_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            }
        },
        confirmButton = { TextButton(onClick = { onDelete(deleteFile) }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

private fun formatDate(timestamp: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault()).format(Date(timestamp))

private fun buildShareText(context: android.content.Context, book: BookEntity): String {
    val sb = StringBuilder()
    sb.appendLine(context.getString(R.string.share_line_title, book.title))
    if (book.author.isNotBlank()) sb.appendLine(context.getString(R.string.share_line_author, book.author))
    sb.appendLine(context.getString(R.string.share_line_status, context.getString(when (book.status) {
        STATUS_READING -> R.string.status_reading
        STATUS_FINISHED -> R.string.status_finished
        else -> R.string.status_want
    })))
    sb.appendLine(context.getString(R.string.share_line_progress, (book.progress * 100).roundToInt()))
    if (book.rating > 0) sb.appendLine(context.getString(R.string.share_line_rating, book.rating))
    if (book.review.isNotBlank()) sb.appendLine().appendLine(book.review)
    sb.append(context.getString(R.string.share_line_signature))
    return sb.toString()
}
