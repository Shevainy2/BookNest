package com.booknest.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.booknest.app.R
import com.booknest.app.data.JsonCodec
import com.booknest.app.data.local.BookEntity
import com.booknest.app.data.local.CollectionBookEntity
import com.booknest.app.data.local.CollectionEntity
import com.booknest.app.data.genreList
import com.booknest.app.domain.SmartCollectionEvaluator
import com.booknest.app.domain.model.AppSettings
import com.booknest.app.domain.model.STATUS_FINISHED
import com.booknest.app.domain.model.STATUS_READING
import com.booknest.app.domain.model.STATUS_WANT
import com.booknest.app.domain.model.SmartRules
import com.booknest.app.ui.components.BookCoverImage
import com.booknest.app.ui.components.BookListCard
import com.booknest.app.ui.components.EmptyState
import com.booknest.app.ui.components.NestCard
import com.booknest.app.ui.components.PillTag
import com.booknest.app.ui.components.SectionTitle
import com.booknest.app.ui.components.statusLabel
import com.booknest.app.ui.viewmodel.LibraryViewModel
import kotlin.math.abs

@Composable
fun collectionDisplayName(collection: CollectionEntity): String = when (collection.nameKey) {
    "collection_favorite_scifi" -> stringResource(R.string.collection_favorite_scifi)
    else -> collection.name
}

private enum class CollectionsTab(val titleRes: Int, val icon: ImageVector) {
    COLLECTIONS(R.string.collections_tab_collections, Icons.Rounded.CollectionsBookmark),
    AUTHORS(R.string.collections_tab_authors, Icons.Rounded.Person),
    GENRES(R.string.collections_tab_genres, Icons.Rounded.Category),
    SERIES(R.string.collections_tab_series, Icons.Rounded.AutoStories)
}

private data class GroupItem(val key: String, val title: String, val count: Int)

@Composable
fun CollectionsTabContent(
    libraryVm: LibraryViewModel,
    settings: AppSettings,
    onOpenCollection: (String) -> Unit,
    onOpenGroup: (String, String) -> Unit,
    onOpenBook: (String) -> Unit
) {
    val books by libraryVm.books.collectAsStateWithLifecycle()
    val collections by libraryVm.collections.collectAsStateWithLifecycle()
    val collectionBooks by libraryVm.collectionBooks.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableStateOf(CollectionsTab.COLLECTIONS) }
    var showEditor by remember { mutableStateOf(false) }
    val unknownAuthor = stringResource(R.string.unknown_author)
    val unknownGenre = stringResource(R.string.unknown_genre)
    val noSeries = stringResource(R.string.unknown_series)

    val groups: List<GroupItem> = remember(books, selectedTab, unknownAuthor, unknownGenre, noSeries) {
        when (selectedTab) {
            CollectionsTab.AUTHORS -> books.flatMap { book ->
                book.author.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf("__unknown__") }
            }.groupingBy { it }.eachCount().map { (key, count) ->
                GroupItem(key, if (key == "__unknown__") unknownAuthor else key, count)
            }
            CollectionsTab.GENRES -> books.flatMap { book ->
                book.genreList().ifEmpty { listOf("__none__") }
            }.groupingBy { it }.eachCount().map { (key, count) ->
                GroupItem(key, if (key == "__none__") unknownGenre else key.replaceFirstChar { it.titlecase() }, count)
            }
            CollectionsTab.SERIES -> books.groupBy { it.series?.takeIf { s -> s.isNotBlank() } ?: "__none__" }.map { (key, list) ->
                GroupItem(key, if (key == "__none__") noSeries else key, list.size)
            }
            else -> emptyList()
        }.sortedWith(compareByDescending<GroupItem> { it.count }.thenBy { it.title.lowercase() })
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item("tabs") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(CollectionsTab.entries) { tab ->
                    PillTag(stringResource(tab.titleRes), selected = selectedTab == tab, onClick = { selectedTab = tab }, leading = tab.icon)
                }
            }
        }
        if (selectedTab == CollectionsTab.COLLECTIONS) {
            item("heading") {
                SectionTitle(stringResource(R.string.collections_title), action = stringResource(R.string.collection_create)) { showEditor = true }
                Text(
                    stringResource(R.string.collections_subtitle),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
            if (collections.isEmpty()) {
                item("empty") {
                    EmptyState(
                        icon = Icons.Rounded.FolderSpecial, title = stringResource(R.string.collections_empty_title),
                        text = stringResource(R.string.collections_empty_text), actionText = stringResource(R.string.collection_create),
                        onAction = { showEditor = true }
                    )
                }
            }
            items(collections, key = { it.id }) { collection ->
                val rules = remember(collection.rulesJson) { JsonCodec.decodeRules(collection.rulesJson) }
                val count = if (collection.kind == "SMART") books.count { SmartCollectionEvaluator.matches(it, rules) }
                else collectionBooks.count { it.collectionId == collection.id }
                CollectionTile(collection, books, collectionBooks, count) { onOpenCollection(collection.id) }
            }
        } else {
            val kind = when (selectedTab) {
                CollectionsTab.AUTHORS -> "author"
                CollectionsTab.GENRES -> "genre"
                else -> "series"
            }
            item("heading") {
                val heading = when (selectedTab) {
                    CollectionsTab.AUTHORS -> stringResource(R.string.collections_authors_title)
                    CollectionsTab.GENRES -> stringResource(R.string.collections_genres_title)
                    else -> stringResource(R.string.collections_series_title)
                }
                Text(heading, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(horizontal = 4.dp))
                Text(
                    stringResource(R.string.collections_auto_subtitle),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                )
            }
            if (groups.isEmpty()) {
                item("empty") { EmptyState(Icons.Rounded.Category, stringResource(R.string.collections_empty_title), stringResource(R.string.collections_auto_empty)) }
            }
            items(groups, key = { it.key }) { group ->
                val icon = when (selectedTab) {
                    CollectionsTab.AUTHORS -> Icons.Rounded.Person
                    CollectionsTab.GENRES -> Icons.Rounded.Category
                    else -> Icons.Rounded.AutoStories
                }
                NestCard(modifier = Modifier.fillMaxWidth(), onClick = { onOpenGroup(kind, group.key) }) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(48.dp)) {
                            Box(contentAlignment = Alignment.Center) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) }
                        }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(group.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(pluralStringResource(R.plurals.books_count, group.count, group.count), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.Rounded.Style, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }

    if (showEditor) {
        CollectionEditorDialog(
            initial = null, books = books, existingItems = collectionBooks,
            onDismiss = { showEditor = false },
            onSubmit = { name, kind, rules, bookIds, coverBookId ->
                libraryVm.createCollection(name, kind, rules, bookIds, coverBookId)
                showEditor = false
            }
        )
    }
}

@Composable
private fun CollectionTile(
    collection: CollectionEntity, books: List<BookEntity>, collectionBooks: List<CollectionBookEntity>,
    count: Int, onClick: () -> Unit
) {
    val coverBook = if (collection.kind == "MANUAL") {
        val firstId = collection.coverBookId ?: collectionBooks.firstOrNull { it.collectionId == collection.id }?.bookId
        books.firstOrNull { it.id == firstId }
    } else null
    NestCard(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (coverBook != null) {
                BookCoverImage(coverBook.coverPath, coverBook.title, Modifier.width(58.dp).height(84.dp), corner = 12.dp)
            } else {
                Box(
                    Modifier.width(58.dp).height(84.dp).clip(RoundedCornerShape(12.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF5D3D70), Color(0xFF9A6B8C)))),
                    contentAlignment = Alignment.Center
                ) { Icon(if (collection.kind == "SMART") Icons.Rounded.AutoAwesome else Icons.Rounded.FolderSpecial, null, tint = Color(0xFFFFE8C8), modifier = Modifier.size(28.dp)) }
            }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(collectionDisplayName(collection), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(3.dp))
                Text(
                    stringResource(if (collection.kind == "SMART") R.string.collection_smart else R.string.collection_manual),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary
                )
                Text(
                    pluralStringResource(R.plurals.books_count, count, count),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
                if (collection.kind == "SMART") {
                    Text(ruleSummary(JsonCodec.decodeRules(collection.rulesJson)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Icon(Icons.Rounded.Style, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun ruleSummary(rules: SmartRules): String {
    val parts = mutableListOf<String>()
    if (rules.genre.isNotBlank()) parts += stringResource(R.string.rule_genre_short, rules.genre)
    if (rules.minRating > 0) parts += stringResource(R.string.rule_rating_short, rules.minRating)
    if (!rules.status.isNullOrBlank()) parts += when (rules.status) {
        STATUS_FINISHED -> stringResource(R.string.status_finished)
        STATUS_READING -> stringResource(R.string.status_reading)
        else -> stringResource(R.string.status_want)
    }
    if (rules.favoriteOnly) parts += stringResource(R.string.filter_favorite)
    if (rules.author.isNotBlank()) parts += stringResource(R.string.rule_author_short, rules.author)
    return parts.joinToString(" · ").ifBlank { stringResource(R.string.rule_any) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CollectionEditorDialog(
    initial: CollectionEntity?,
    books: List<BookEntity>,
    existingItems: List<CollectionBookEntity>,
    onDismiss: () -> Unit,
    onSubmit: (name: String, kind: String, rules: SmartRules?, bookIds: List<String>, coverBookId: String?) -> Unit
) {
    var name by remember { mutableStateOf(initial?.let { if (it.nameKey != null) "" else it.name } ?: "") }
    var kind by remember { mutableStateOf(initial?.kind ?: "MANUAL") }
    var rules by remember { mutableStateOf(JsonCodec.decodeRules(initial?.rulesJson)) }
    var selected by remember {
        mutableStateOf(existingItems.filter { it.collectionId == initial?.id }.sortedBy { it.position }.map { it.bookId }.toSet())
    }
    var coverBookId by remember { mutableStateOf(initial?.coverBookId ?: selected.firstOrNull()) }
    var customGenre by remember { mutableStateOf(rules.genre) }
    var customAuthor by remember { mutableStateOf(rules.author) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial == null) R.string.collection_create else R.string.collection_edit)) },
        text = {
            Column(Modifier.heightIn(max = 540.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text(stringResource(R.string.collection_name)) },
                    placeholder = { Text(stringResource(R.string.collection_name_hint)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)
                )
                if (initial == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillTag(stringResource(R.string.collection_manual), selected = kind == "MANUAL", onClick = { kind = "MANUAL" })
                        PillTag(stringResource(R.string.collection_smart), selected = kind == "SMART", onClick = { kind = "SMART" }, leading = Icons.Rounded.AutoAwesome)
                    }
                }
                if (kind == "SMART") {
                    Text(stringResource(R.string.smart_rules_title), style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(
                        value = customGenre, onValueChange = { customGenre = it },
                        label = { Text(stringResource(R.string.smart_genre)) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)
                    )
                    OutlinedTextField(
                        value = customAuthor, onValueChange = { customAuthor = it },
                        label = { Text(stringResource(R.string.smart_author)) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)
                    )
                    Text(stringResource(R.string.smart_min_rating), style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        (0..5).forEach { value ->
                            PillTag(if (value == 0) stringResource(R.string.any) else "★ $value", selected = rules.minRating == value, onClick = { rules = rules.copy(minRating = value) })
                        }
                    }
                    Text(stringResource(R.string.smart_status), style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        PillTag(stringResource(R.string.any), selected = rules.status == null, onClick = { rules = rules.copy(status = null) })
                        listOf(STATUS_WANT, STATUS_READING, STATUS_FINISHED).forEach { status ->
                            PillTag(statusLabel(status), selected = rules.status == status, onClick = { rules = rules.copy(status = status) })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Checkbox(checked = rules.favoriteOnly, onCheckedChange = { rules = rules.copy(favoriteOnly = it) })
                        Text(stringResource(R.string.smart_favorite_only))
                    }
                    Text(stringResource(R.string.smart_rules_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text(stringResource(R.string.collection_select_books), style = MaterialTheme.typography.titleSmall)
                    if (books.isEmpty()) {
                        Text(stringResource(R.string.collection_no_books), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        if (selected.isNotEmpty()) {
                            Text(stringResource(R.string.collection_cover_choose), style = MaterialTheme.typography.labelLarge)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(books.filter { it.id in selected }, key = { it.id }) { book ->
                                    val isCover = coverBookId == book.id
                                    Box(Modifier.clickable { coverBookId = book.id }) {
                                        BookCoverImage(book.coverPath, book.title, Modifier.width(42.dp).height(60.dp).border(
                                            if (isCover) 2.dp else 0.dp, if (isCover) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(7.dp)
                                        ), corner = 7.dp)
                                        if (isCover) {
                                            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, modifier = Modifier.align(Alignment.TopEnd).padding(2.dp).size(16.dp)) {
                                                Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.padding(2.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        Column(Modifier.heightIn(max = 230.dp).verticalScroll(rememberScrollState())) {
                            books.forEach { book ->
                                val checked = book.id in selected
                                Row(
                                    Modifier.fillMaxWidth().clickable {
                                        selected = if (checked) selected - book.id else selected + book.id
                                        if (coverBookId == null || coverBookId == book.id) coverBookId = if (checked) null else book.id
                                    }.padding(vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(checked = checked, onCheckedChange = {
                                        selected = if (it) selected + book.id else selected - book.id
                                        if (it && coverBookId == null) coverBookId = book.id
                                        if (!it && coverBookId == book.id) coverBookId = (selected - book.id).firstOrNull()
                                    })
                                    BookCoverImage(book.coverPath, book.title, Modifier.width(30.dp).height(44.dp), corner = 5.dp)
                                    Text(book.title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    val finalRules = rules.copy(genre = customGenre.trim(), author = customAuthor.trim())
                    onSubmit(
                        name.trim(), kind, if (kind == "SMART") finalRules else null,
                        selected.toList(), coverBookId?.takeIf { it in selected }
                    )
                }
            ) { Text(stringResource(if (initial == null) R.string.create else R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionDetailScreen(
    collectionId: String,
    libraryVm: LibraryViewModel,
    onBack: () -> Unit,
    onOpenBook: (String) -> Unit
) {
    val collections by libraryVm.collections.collectAsStateWithLifecycle()
    val books by libraryVm.books.collectAsStateWithLifecycle()
    val collectionBooks by libraryVm.collectionBooks.collectAsStateWithLifecycle()
    val collection = collections.firstOrNull { it.id == collectionId }
    var showEdit by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    val rules = remember(collection?.rulesJson) { JsonCodec.decodeRules(collection?.rulesJson) }
    val ordered = if (collection?.kind == "SMART") {
        books.filter { SmartCollectionEvaluator.matches(it, rules) }.sortedBy { it.title.lowercase() }
    } else {
        val map = books.associateBy { it.id }
        collectionBooks.filter { it.collectionId == collectionId }.sortedBy { it.position }.mapNotNull { map[it.bookId] }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(collection?.let { collectionDisplayName(it) } ?: stringResource(R.string.collections_title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
                actions = {
                    if (collection != null && !collection.builtIn) {
                        IconButton(onClick = { showEdit = true }) { Icon(Icons.Rounded.Edit, stringResource(R.string.edit)) }
                        IconButton(onClick = { showDelete = true }) { Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.delete)) }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        if (collection == null) {
            EmptyState(Icons.Rounded.FolderSpecial, stringResource(R.string.collection_not_found), "", Modifier.fillMaxSize().padding(padding),
                actionText = stringResource(R.string.back), onAction = onBack)
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item("header") {
                    NestCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth().padding(18.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(48.dp)) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(if (collection.kind == "SMART") Icons.Rounded.AutoAwesome else Icons.Rounded.FolderSpecial, null, tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                Column(Modifier.padding(start = 12.dp)) {
                                    Text(stringResource(if (collection.kind == "SMART") R.string.collection_smart else R.string.collection_manual), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                    Text(pluralStringResource(R.plurals.books_count, ordered.size, ordered.size), style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            if (collection.kind == "SMART") {
                                Text(ruleSummary(rules), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
                                Text(stringResource(R.string.collection_smart_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                    }
                }
                if (collection.kind == "MANUAL" && !collection.builtIn) {
                    item("edit") {
                        TextButton(onClick = { showEdit = true }) {
                            Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text(stringResource(R.string.collection_edit_books))
                        }
                    }
                }
                if (ordered.isEmpty()) {
                    item("empty") {
                        EmptyState(
                            icon = Icons.Rounded.CollectionsBookmark,
                            title = stringResource(R.string.collection_empty_title),
                            text = stringResource(if (collection.kind == "SMART") R.string.collection_empty_smart else R.string.collection_empty_manual)
                        )
                    }
                } else {
                    items(ordered, key = { it.id }) { book ->
                        BookListCard(book, onClick = { onOpenBook(book.id) }) {
                            if (collection.kind == "MANUAL" && !collection.builtIn) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Row {
                                        IconButton(onClick = { libraryVm.moveCollectionBook(collection.id, book.id, -1) }, modifier = Modifier.size(34.dp)) {
                                            Icon(Icons.Rounded.ArrowUpward, stringResource(R.string.move_up), modifier = Modifier.size(19.dp))
                                        }
                                        IconButton(onClick = { libraryVm.moveCollectionBook(collection.id, book.id, 1) }, modifier = Modifier.size(34.dp)) {
                                            Icon(Icons.Rounded.ArrowDownward, stringResource(R.string.move_down), modifier = Modifier.size(19.dp))
                                        }
                                    }
                                    IconButton(onClick = {
                                        val remaining = ordered.map { it.id } - book.id
                                        libraryVm.setCollectionBooks(collection.id, remaining)
                                        if (collection.coverBookId == book.id) {
                                            libraryVm.updateCollection(collection, collection.name, null, remaining, remaining.firstOrNull())
                                        }
                                    }, modifier = Modifier.size(34.dp)) {
                                        Icon(Icons.Rounded.RemoveCircleOutline, stringResource(R.string.shelf_remove_book), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(19.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (showEdit && collection != null) {
        CollectionEditorDialog(
            initial = collection, books = books, existingItems = collectionBooks,
            onDismiss = { showEdit = false },
            onSubmit = { name, kind, newRules, bookIds, coverBookId ->
                libraryVm.updateCollection(collection, name, newRules, bookIds, coverBookId)
                showEdit = false
            }
        )
    }
    if (showDelete && collection != null) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text(stringResource(R.string.collection_delete_title)) },
            text = { Text(stringResource(R.string.collection_delete_text, collectionDisplayName(collection))) },
            confirmButton = {
                TextButton(onClick = { libraryVm.deleteCollection(collection); showDelete = false; onBack() }) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { showDelete = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupDetailScreen(
    kind: String, value: String, libraryVm: LibraryViewModel,
    onBack: () -> Unit, onOpenBook: (String) -> Unit
) {
    val books by libraryVm.books.collectAsStateWithLifecycle()
    val unknownAuthor = stringResource(R.string.unknown_author)
    val unknownGenre = stringResource(R.string.unknown_genre)
    val noSeries = stringResource(R.string.unknown_series)
    val grouped = remember(books, kind, value) {
        when (kind) {
            "author" -> books.filter { book ->
                val authors = book.author.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
                if (value == "__unknown__") authors.isEmpty() else value in authors
            }
            "genre" -> books.filter { book ->
                val genres = book.genreList()
                if (value == "__none__") genres.isEmpty() else value in genres
            }
            "series" -> books.filter { book -> if (value == "__none__") book.series.isNullOrBlank() else book.series == value }
            else -> emptyList()
        }.sortedBy { it.title.lowercase() }
    }
    val title = when {
        kind == "author" && value == "__unknown__" -> unknownAuthor
        kind == "genre" && value == "__none__" -> unknownGenre
        kind == "series" && value == "__none__" -> noSeries
        kind == "genre" -> value.replaceFirstChar { it.titlecase() }
        else -> value
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text(pluralStringResource(R.plurals.books_count, grouped.size, grouped.size), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (grouped.isEmpty()) item {
                EmptyState(Icons.Rounded.AutoStories, stringResource(R.string.library_no_matches_title), stringResource(R.string.collections_auto_empty))
            }
            items(grouped, key = { it.id }) { book -> BookListCard(book, onClick = { onOpenBook(book.id) }) }
        }
    }
}
