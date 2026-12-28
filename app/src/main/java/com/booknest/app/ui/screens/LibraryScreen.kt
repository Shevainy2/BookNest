package com.booknest.app.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.booknest.app.R
import com.booknest.app.data.local.BookEntity
import com.booknest.app.data.local.hasReadableFile
import com.booknest.app.domain.model.AppSettings
import com.booknest.app.domain.model.LibraryFilter
import com.booknest.app.domain.model.LibraryMode
import com.booknest.app.domain.model.LibrarySort
import com.booknest.app.domain.model.STATUS_FINISHED
import com.booknest.app.domain.model.STATUS_READING
import com.booknest.app.domain.model.STATUS_WANT
import com.booknest.app.domain.model.SeasonalTheme
import com.booknest.app.ui.components.BookCoverImage
import com.booknest.app.ui.components.BookGridCard
import com.booknest.app.ui.components.BookListCard
import com.booknest.app.ui.components.BookNestTopBar
import com.booknest.app.ui.components.CozyBanner
import com.booknest.app.ui.components.EmptyState
import com.booknest.app.ui.components.ImportOverlay
import com.booknest.app.ui.components.NestCard
import com.booknest.app.ui.components.PillTag
import com.booknest.app.ui.components.SectionTitle
import com.booknest.app.ui.theme.effectiveSeason
import com.booknest.app.ui.theme.effectiveDecorationIntensity
import com.booknest.app.ui.viewmodel.ImportViewModel
import com.booknest.app.ui.viewmodel.LibraryViewModel
import com.booknest.app.ui.viewmodel.SettingsViewModel
import com.booknest.app.tts.TtsController
import com.booknest.app.tts.TtsService
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    libraryVm: LibraryViewModel,
    settingsVm: SettingsViewModel,
    importVm: ImportViewModel,
    onMenu: () -> Unit,
    onOpenBook: (String) -> Unit,
    onReadBook: (String) -> Unit,
    onOpenTts: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenShelf: (String) -> Unit,
    onOpenCollection: (String) -> Unit,
    onOpenGroup: (String, String) -> Unit,
    initialTab: Int = 0
) {
    val settings by settingsVm.settings.collectAsStateWithLifecycle()
    val heroGreeting = settings.libraryHeroGreeting?.takeIf { it.isNotBlank() } ?: stringResource(R.string.library_hero_greeting)
    val books by libraryVm.books.collectAsStateWithLifecycle()
    val progress by importVm.progress.collectAsStateWithLifecycle()
    val results by importVm.results.collectAsStateWithLifecycle()
    val resultsVisible by importVm.resultsVisible.collectAsStateWithLifecycle()
    var tab by rememberSaveable(initialTab) { mutableIntStateOf(initialTab) }
    var searchActive by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var showImportSheet by remember { mutableStateOf(false) }
    val context = LocalContext.current

    val filesLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { uri -> runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
        importVm.importUris(uris)
    }
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            importVm.importFromTree(uri)
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // The hero banner is the top of the screen. The drawer, greeting and search share
            // one row over it; there is no overflow menu or tab row any more.
            Box(Modifier.fillMaxWidth()) {
                CozyBanner(
                    season = effectiveSeason(settings), intensity = effectiveDecorationIntensity(settings),
                    heroImagePath = settings.libraryHeroImage,
                    modifier = Modifier.fillMaxWidth().height(168.dp)
                ) {}
                Row(
                    Modifier.align(Alignment.TopStart).fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onMenu) {
                        Icon(Icons.Rounded.Menu, stringResource(R.string.menu_open), tint = Color.White)
                    }
                    Column(Modifier.weight(1f).padding(start = 4.dp)) {
                        Text(
                            heroGreeting,
                            color = Color(0xFFFFF6E7), style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold, maxLines = 2
                        )
                        Text(
                            stringResource(R.string.library_hero_subtitle),
                            color = Color(0xFFF5E7D7).copy(alpha = 0.86f), style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 1.dp)
                        )
                    }
                    IconButton(onClick = {
                        if (tab == 0 && searchActive) {
                            searchActive = false; query = ""
                        } else {
                            tab = 0; searchActive = true
                        }
                    }) {
                        Icon(
                            if (tab == 0 && searchActive) Icons.Rounded.Clear else Icons.Rounded.Search,
                            stringResource(if (tab == 0 && searchActive) R.string.search_close else R.string.search_open),
                            tint = Color.White
                        )
                    }
                }
            }
            if (tab == 0 && searchActive) {
                OutlinedTextField(
                    value = query, onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    placeholder = { Text(stringResource(R.string.search_library_hint)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Clear, stringResource(R.string.clear)) }
                    },
                    singleLine = true, shape = RoundedCornerShape(18.dp)
                )
            }
            when (tab) {
                0 -> LibraryTabContent(
                    books = books, settings = settings, query = query,
                    onOpenBook = onOpenBook, onReadBook = onReadBook, onOpenTts = onOpenTts, onImport = { showImportSheet = true },
                    onSamples = { importVm.importSamples() },
                    onSort = { value -> settingsVm.update { it.copy(sort = value.storage) } },
                    onFilter = { value -> settingsVm.update { it.copy(filter = value.storage) } },
                    onMode = { value -> settingsVm.update { it.copy(libraryMode = value.name) } }
                )
                1 -> ShelvesTabContent(
                    libraryVm = libraryVm, settings = settings, settingsVm = settingsVm,
                    onOpenShelf = onOpenShelf,
                    onOpenBook = onOpenBook
                )
                else -> CollectionsTabContent(
                    libraryVm = libraryVm, settings = settings,
                    onOpenCollection = onOpenCollection,
                    onOpenGroup = onOpenGroup,
                    onOpenBook = onOpenBook
                )
            }
        }
        FloatingActionButton(
            onClick = { showImportSheet = true },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = CircleShape,
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 16.dp, bottom = 20.dp)
        ) { Icon(Icons.Rounded.Add, stringResource(R.string.import_add)) }
    }

    if (showImportSheet) {
        ModalBottomSheet(onDismissRequest = { showImportSheet = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            ImportSourceSheet(
                onFiles = {
                    showImportSheet = false
                    filesLauncher.launch(BookMimeTypes)
                },
                onFolder = {
                    showImportSheet = false
                    folderLauncher.launch(null)
                },
                onSamples = {
                    showImportSheet = false
                    importVm.importSamples()
                }
            )
        }
    }
    ImportOverlay(
        progress = progress, onCancel = importVm::cancel,
        resultsVisible = resultsVisible, results = results,
        onDismissResults = importVm::dismissResults,
        onOpenBook = onOpenBook
    )
}

@Composable
private fun LibraryTabs(selected: Int, onSelect: (Int) -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.62f)
    ) {
        Row(Modifier.fillMaxWidth().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val titles = listOf(R.string.tab_library, R.string.tab_shelves, R.string.tab_collections)
            val icons = listOf(Icons.Rounded.AutoStories, Icons.Rounded.ViewList, Icons.Rounded.Folder)
            titles.forEachIndexed { index, title ->
                val active = selected == index
                Surface(
                    modifier = Modifier.weight(1f).clickable { onSelect(index) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (active) MaterialTheme.colorScheme.surface else Color.Transparent,
                    shadowElevation = if (active) 2.dp else 0.dp
                ) {
                    Row(Modifier.padding(vertical = 10.dp, horizontal = 6.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Icon(icons[index], null, tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            stringResource(title),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryTabContent(
    books: List<BookEntity>,
    settings: AppSettings,
    query: String,
    onOpenBook: (String) -> Unit,
    onReadBook: (String) -> Unit,
    onOpenTts: (String) -> Unit,
    onImport: () -> Unit,
    onSamples: () -> Unit,
    onSort: (LibrarySort) -> Unit,
    onFilter: (LibraryFilter) -> Unit,
    onMode: (LibraryMode) -> Unit
) {
    val filter = LibraryFilter.entries.firstOrNull { it.storage == settings.filter } ?: LibraryFilter.ALL
    val sort = LibrarySort.entries.firstOrNull { it.storage == settings.sort } ?: LibrarySort.LAST_OPENED
    val mode = if (settings.libraryMode == LibraryMode.LIST.name) LibraryMode.LIST else LibraryMode.GRID
    val season = effectiveSeason(settings)
    val locale = Locale.getDefault()
    val filtered = remember(books, query, filter, sort, locale) {
        val hasSearchQuery = query.isNotBlank()
        books.asSequence()
            .filter { book ->
                // Search should find a book even when it is hidden by the active status
                // filter (e.g. an imported book whose status changed).
                if (hasSearchQuery) true else libraryFilterMatches(book, filter)
            }
            .filter { book ->
                val q = query.trim()
                q.isEmpty() || book.title.contains(q, true) || book.author.contains(q, true) ||
                    book.series.orEmpty().contains(q, true) || book.genres.contains(q, true) ||
                    book.description.contains(q, true)
            }
            .sortedWith(bookComparator(sort, locale))
            .toList()
    }
    val filterCounts = remember(books) {
        LibraryFilter.entries.associateWith { entry -> books.count { libraryFilterMatches(it, entry) } }
    }
    val continueBook = remember(books) {
        books.filter { it.hasReadableFile() && it.status == STATUS_READING && it.progress < 0.999f }.maxByOrNull { it.lastOpenedAt ?: it.addedAt }
            ?: books.filter { it.hasReadableFile() && it.progress > 0f && it.status != STATUS_FINISHED }.maxByOrNull { it.lastOpenedAt ?: it.addedAt }
    }
    var sortExpanded by remember { mutableStateOf(false) }
    var columns by remember { mutableIntStateOf(2) }
    // Do not restore a scroll index saved with the old layout (it had the hero and a top
    // tab row before the book list); otherwise the new Continue-reading card can be skipped.
    val listState = remember { LazyListState() }
    var hadContinueBook by remember { mutableStateOf(false) }
    LaunchedEffect(continueBook?.id) {
        // Books arrive asynchronously. If the Continue card is prepended after the list has
        // already anchored on the "Моя библиотека" header, LazyColumn would leave it above
        // the viewport; bring it into view when it first appears.
        if (continueBook != null && !hadContinueBook) listState.scrollToItem(0)
        hadContinueBook = continueBook != null
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        columns = when {
            maxWidth >= 840.dp -> 5
            maxWidth >= 600.dp -> 4
            maxWidth >= 420.dp -> 3
            else -> 2
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 100.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (continueBook != null && query.isBlank()) {
                item(key = "continue") {
                    ContinueReadingCard(
                        book = continueBook,
                        onContinue = { onReadBook(continueBook.id) },
                        onOpenTts = { onOpenTts(continueBook.id) }
                    )
                }
            }
            item(key = "library_header") {
                SectionTitle(text = stringResource(R.string.my_library_with_count, books.size))
            }
            item(key = "filters") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(LibraryFilter.entries) { item ->
                        PillTag(
                            text = "${filterLabel(item)} · ${filterCounts[item] ?: 0}",
                            selected = filter == item, onClick = { onFilter(item) }
                        )
                    }
                }
            }
            item(key = "tools") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        TextButton(onClick = { sortExpanded = true }) {
                            Icon(Icons.Rounded.Sort, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.sort_prefix, sortLabel(sort)), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        }
                        DropdownMenu(expanded = sortExpanded, onDismissRequest = { sortExpanded = false }) {
                            LibrarySort.entries.forEach { entry ->
                                DropdownMenuItem(
                                    text = { Text(sortLabel(entry)) },
                                    leadingIcon = { if (entry == sort) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary) },
                                    onClick = { sortExpanded = false; onSort(entry) }
                                )
                            }
                        }
                    }
                    if (books.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)) {
                            Row(Modifier.padding(3.dp)) {
                                IconButton(onClick = { onMode(LibraryMode.GRID) }, modifier = Modifier.size(38.dp)) {
                                    Icon(Icons.Rounded.GridView, stringResource(R.string.view_grid), tint = if (mode == LibraryMode.GRID) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { onMode(LibraryMode.LIST) }, modifier = Modifier.size(38.dp)) {
                                    Icon(Icons.Rounded.ViewList, stringResource(R.string.view_list), tint = if (mode == LibraryMode.LIST) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
            if (filtered.isEmpty()) {
                item(key = "empty") {
                    if (books.isEmpty() && query.isBlank()) {
                        EmptyState(
                            icon = Icons.Rounded.AutoStories, title = stringResource(R.string.library_empty_title),
                            text = stringResource(R.string.library_empty_text), actionText = stringResource(R.string.import_add),
                            onAction = onImport, secondaryText = stringResource(R.string.import_samples), onSecondary = onSamples
                        )
                    } else {
                        EmptyState(
                            icon = Icons.Rounded.Search, title = stringResource(R.string.library_no_matches_title),
                            text = if (query.isNotBlank()) stringResource(R.string.library_no_matches_search) else stringResource(R.string.library_no_matches_filter)
                        )
                    }
                }
            } else if (mode == LibraryMode.GRID) {
                val rows = filtered.chunked(columns)
                itemsIndexed(rows, key = { _, row -> "row_${row.first().id}" }) { _, row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { book ->
                            BookGridCard(book, onClick = { onOpenBook(book.id) }, modifier = Modifier.weight(1f))
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            } else {
                items(filtered, key = { it.id }) { book ->
                    BookListCard(book, onClick = { onOpenBook(book.id) })
                }
            }
        }
    }
}

@Composable
private fun ContinueReadingCard(book: BookEntity, onContinue: () -> Unit, onOpenTts: () -> Unit) {
    val context = LocalContext.current
    val tts by TtsController.state.collectAsStateWithLifecycle()
    val ttsActive = tts.bookId == book.id && (tts.isPlaying || tts.isPreparing || tts.isPaused)
    val ttsRunning = tts.bookId == book.id && (tts.isPlaying || tts.isPreparing)
    val borderTransition = rememberInfiniteTransition(label = "tts_card_border")
    val borderAngle by borderTransition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
        label = "tts_card_border_angle"
    )
    val borderColors = listOf(
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.tertiary,
        MaterialTheme.colorScheme.secondary,
        MaterialTheme.colorScheme.primary
    )
    Box(Modifier.fillMaxWidth().then(if (ttsRunning) Modifier.ttsAnimatedBorder(borderAngle, borderColors) else Modifier)) {
    NestCard(modifier = Modifier.fillMaxWidth(), onClick = { if (ttsActive) onOpenTts() else onContinue() }) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(if (ttsActive) R.string.continue_reading_active else R.string.continue_reading),
                    style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                BookCoverImage(book.coverPath, book.title, Modifier.width(76.dp).height(108.dp), corner = 12.dp)
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(book.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        book.author.ifBlank { stringResource(R.string.unknown_author) },
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f).height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
                            Box(Modifier.fillMaxWidth(book.progress.coerceIn(0f, 1f)).height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                        }
                        Text(stringResource(R.string.percent_short, (book.progress * 100).roundToInt()), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 10.dp))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            if (ttsActive) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { TtsService.command(context, TtsService.ACTION_PREV) },
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.tts_previous), modifier = Modifier.size(28.dp))
                    }
                    Surface(
                        shape = CircleShape, color = MaterialTheme.colorScheme.primary,
                        shadowElevation = 2.dp,
                        modifier = Modifier.padding(horizontal = 8.dp).size(52.dp).clickable {
                            if (tts.isPlaying || tts.isPreparing) {
                                TtsService.command(context, TtsService.ACTION_PAUSE)
                            } else {
                                TtsService.command(context, TtsService.ACTION_RESUME)
                            }
                        }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (tts.isPreparing && !tts.isPlaying) {
                                CircularProgressIndicator(
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.5.dp, modifier = Modifier.size(23.dp)
                                )
                            } else {
                                Icon(
                                    if (tts.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    stringResource(if (tts.isPlaying) R.string.tts_pause else R.string.tts_resume),
                                    tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(29.dp)
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = { TtsService.command(context, TtsService.ACTION_NEXT) },
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(Icons.Rounded.SkipNext, stringResource(R.string.tts_next), modifier = Modifier.size(28.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    // Stop is the square symbol without a visible caption, as requested.
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.size(44.dp).clickable { TtsService.command(context, TtsService.ACTION_STOP) }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.Stop, stringResource(R.string.tts_stop),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            } else {
                Button(
                    onClick = onContinue, modifier = Modifier.fillMaxWidth().height(46.dp), shape = RoundedCornerShape(15.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Icon(Icons.Rounded.PlayArrow, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(if (book.progress > 0f) R.string.continue_reading_action else R.string.start_reading))
                }
            }
        }
    }
    }
}

/** Sweeping gradient strip around the Continue card while narration is actually running. */
private fun Modifier.ttsAnimatedBorder(angle: Float, colors: List<Color>): Modifier = drawWithContent {
    drawContent()
    val glow = 8.dp.toPx()
    val stroke = 3.dp.toPx()
    val inset = glow / 2f
    val center = Offset(size.width / 2f, size.height / 2f)
    val corner = CornerRadius(24.dp.toPx())
    val shader = android.graphics.SweepGradient(
        center.x, center.y, colors.map { it.toArgb() }.toIntArray(), null
    ).apply {
        setLocalMatrix(android.graphics.Matrix().apply { setRotate(angle, center.x, center.y) })
    }
    val brush = object : ShaderBrush() {
        override fun createShader(size: Size): Shader = shader
    }
    drawRoundRect(
        brush = brush, topLeft = Offset(inset, inset),
        size = Size(size.width - glow, size.height - glow), cornerRadius = corner,
        style = Stroke(width = glow), alpha = 0.18f
    )
    drawRoundRect(
        brush = brush, topLeft = Offset(inset, inset),
        size = Size(size.width - glow, size.height - glow), cornerRadius = corner,
        style = Stroke(width = stroke)
    )
}

private fun bookComparator(sort: LibrarySort, locale: Locale): Comparator<BookEntity> {
    val title: (BookEntity) -> String = { it.title.lowercase(locale) }
    return when (sort) {
        LibrarySort.TITLE -> compareBy(title).thenBy { it.author.lowercase(locale) }
        LibrarySort.AUTHOR -> compareBy<BookEntity> { it.author.lowercase(locale) }.thenBy(title)
        LibrarySort.ADDED -> compareByDescending { it.addedAt }
        LibrarySort.LAST_OPENED -> compareByDescending<BookEntity> { it.lastOpenedAt ?: Long.MIN_VALUE }
        LibrarySort.PROGRESS -> compareByDescending<BookEntity> { it.progress }.thenBy(title)
        LibrarySort.FILE_SIZE -> compareByDescending { it.fileSize }
        LibrarySort.SERIES -> compareBy<BookEntity> { it.series ?: "\uFFFF" }.thenBy { it.seriesIndex ?: Float.MAX_VALUE }.thenBy(title)
        LibrarySort.RATING -> compareByDescending<BookEntity> { it.rating }.thenByDescending { it.progress }.thenBy(title)
    }
}

private fun libraryFilterMatches(book: BookEntity, filter: LibraryFilter): Boolean = when (filter) {
    LibraryFilter.ALL -> true
    LibraryFilter.READING -> book.status == STATUS_READING
    LibraryFilter.UNSTARTED -> book.progress <= 0f && book.status != STATUS_FINISHED
    LibraryFilter.FINISHED -> book.status == STATUS_FINISHED
    LibraryFilter.FAVORITE -> book.favorite
    LibraryFilter.WANT -> book.status == STATUS_WANT
}

@Composable
private fun filterLabel(filter: LibraryFilter): String = when (filter) {
    LibraryFilter.ALL -> stringResource(R.string.filter_all)
    LibraryFilter.READING -> stringResource(R.string.filter_reading)
    LibraryFilter.UNSTARTED -> stringResource(R.string.filter_unstarted)
    LibraryFilter.FINISHED -> stringResource(R.string.filter_finished)
    LibraryFilter.FAVORITE -> stringResource(R.string.filter_favorite)
    LibraryFilter.WANT -> stringResource(R.string.filter_want)
}

@Composable
private fun sortLabel(sort: LibrarySort): String = when (sort) {
    LibrarySort.TITLE -> stringResource(R.string.sort_title)
    LibrarySort.AUTHOR -> stringResource(R.string.sort_author)
    LibrarySort.ADDED -> stringResource(R.string.sort_added)
    LibrarySort.LAST_OPENED -> stringResource(R.string.sort_last_opened)
    LibrarySort.PROGRESS -> stringResource(R.string.sort_progress)
    LibrarySort.FILE_SIZE -> stringResource(R.string.sort_size)
    LibrarySort.SERIES -> stringResource(R.string.sort_series)
    LibrarySort.RATING -> stringResource(R.string.sort_rating)
}

@Composable
private fun ImportSourceSheet(onFiles: () -> Unit, onFolder: () -> Unit, onSamples: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 36.dp)) {
        Text(stringResource(R.string.import_sheet_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.import_sheet_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp, bottom = 14.dp))
        ImportOption(Icons.Rounded.UploadFile, stringResource(R.string.import_choose_files), stringResource(R.string.import_choose_files_desc), onFiles)
        ImportOption(Icons.Rounded.FolderOpen, stringResource(R.string.import_choose_folder), stringResource(R.string.import_choose_folder_desc), onFolder)
        ImportOption(Icons.Rounded.AutoStories, stringResource(R.string.import_samples), stringResource(R.string.import_samples_desc), onSamples)
    }
}

@Composable
private fun ImportOption(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(48.dp)) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) }
        }
        Column(Modifier.padding(start = 14.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private val BookMimeTypes = arrayOf(
    "application/epub+zip", "application/pdf", "text/plain", "text/html",
    "application/xml", "application/zip", "application/octet-stream",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
)
