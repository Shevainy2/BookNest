package com.booknest.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.booknest.app.R
import com.booknest.app.data.local.BookEntity
import com.booknest.app.data.local.ShelfEntity
import com.booknest.app.domain.model.AppSettings
import com.booknest.app.domain.model.ShelfStyle
import com.booknest.app.ui.components.BookCoverImage
import com.booknest.app.ui.components.BookListCard
import com.booknest.app.ui.components.CompactBookRow
import com.booknest.app.ui.components.EmptyState
import com.booknest.app.ui.components.PillTag
import com.booknest.app.ui.components.SectionTitle
import com.booknest.app.ui.viewmodel.LibraryViewModel
import com.booknest.app.ui.viewmodel.SettingsViewModel
import kotlin.math.abs

@Composable
fun shelfDisplayName(shelf: ShelfEntity): String = when (shelf.nameKey) {
    "shelf_scifi" -> stringResource(R.string.shelf_scifi)
    "shelf_fantasy" -> stringResource(R.string.shelf_fantasy)
    "shelf_classics" -> stringResource(R.string.shelf_classics)
    "shelf_favorites" -> stringResource(R.string.shelf_favorites)
    else -> shelf.name
}

@Composable
fun ShelvesTabContent(
    libraryVm: LibraryViewModel,
    settings: AppSettings,
    settingsVm: SettingsViewModel,
    onOpenShelf: (String) -> Unit,
    onOpenBook: (String) -> Unit
) {
    val shelves by libraryVm.shelves.collectAsStateWithLifecycle()
    val shelfBooks by libraryVm.shelfBooks.collectAsStateWithLifecycle()
    val books by libraryVm.books.collectAsStateWithLifecycle()
    var showCreate by remember { mutableStateOf(false) }
    val selectedStyle = ShelfStyle.entries.firstOrNull { it.storage == settings.shelfStyle } ?: ShelfStyle.CLASSIC
    val bookMap = remember(books) { books.associateBy { it.id } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.shelves_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = { showCreate = true }) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.shelf_create))
                }
            }
            Text(
                stringResource(R.string.shelves_subtitle),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
        item {
            Column {
                Text(stringResource(R.string.shelf_style), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ShelfStyle.entries) { style ->
                        PillTag(shelfStyleLabel(style), selected = selectedStyle == style, onClick = {
                            settingsVm.update { it.copy(shelfStyle = style.storage) }
                        })
                    }
                }
            }
        }
        if (shelves.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Rounded.LibraryAdd, title = stringResource(R.string.shelves_empty_title),
                    text = stringResource(R.string.shelves_empty_text), actionText = stringResource(R.string.shelf_create),
                    onAction = { showCreate = true }
                )
            }
        }
        items(shelves, key = { it.id }) { shelf ->
            val shelfBookIds = shelfBooks.filter { it.shelfId == shelf.id }.sortedBy { it.position }.map { it.bookId }
            val shelfBookList = shelfBookIds.mapNotNull { bookMap[it] }
            ShelfPanel(
                shelf = shelf, books = shelfBookList, style = selectedStyle,
                onOpenShelf = { onOpenShelf(shelf.id) }, onOpenBook = onOpenBook
            )
        }
    }
    if (showCreate) {
        NameDialog(
            title = stringResource(R.string.shelf_create), initial = "",
            hint = stringResource(R.string.shelf_name_hint), confirm = stringResource(R.string.create),
            onDismiss = { showCreate = false },
            onConfirm = { name -> libraryVm.createShelf(name); showCreate = false }
        )
    }
}

@Composable
fun ShelfPanel(
    shelf: ShelfEntity,
    books: List<BookEntity>,
    style: ShelfStyle,
    onOpenShelf: () -> Unit,
    onOpenBook: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = shelfColors(style)
    Box(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
            .background(Brush.verticalGradient(listOf(colors.top, colors.bottom)))
    ) {
        Canvas(Modifier.matchParentSize()) {
            // Subtle wood grain and upper shadow, drawn decoratively behind the books.
            repeat(16) { index ->
                val y = (index + 1) * size.height / 17f
                val start = abs(shelf.id.hashCode() + index * 31) % 48
                drawLine(
                    colors.grain.copy(alpha = if (style == ShelfStyle.GLASS || style == ShelfStyle.MINIMAL) 0.13f else 0.22f),
                    Offset(start.toFloat(), y), Offset(size.width - start * 0.6f, y + 2f), strokeWidth = 1.4f
                )
            }
            drawRect(
                Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.2f), Color.Transparent)),
                topLeft = Offset.Zero, size = Size(size.width, 34f)
            )
        }
        Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onOpenShelf).padding(horizontal = 18.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(shelfDisplayName(shelf), color = colors.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        pluralStringResource(R.plurals.books_count, books.size, books.size),
                        color = colors.title.copy(alpha = 0.72f), style = MaterialTheme.typography.labelMedium
                    )
                }
                Icon(Icons.Rounded.ArrowForward, stringResource(R.string.shelf_open), tint = colors.title.copy(alpha = 0.8f), modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.height(8.dp))
            if (books.isEmpty()) {
                Box(Modifier.fillMaxWidth().height(104.dp).padding(horizontal = 18.dp), contentAlignment = Alignment.CenterStart) {
                    Text(stringResource(R.string.shelf_empty), color = colors.title.copy(alpha = 0.65f), style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().height(108.dp).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    books.take(4).forEachIndexed { index, book ->
                        val tilt = when ((book.id.hashCode() + index) % 5) {
                            0 -> -2.2f
                            1 -> 1.4f
                            2 -> -0.8f
                            else -> 0f
                        }
                        Box(
                            modifier = Modifier.weight(1f).fillMaxHeight().padding(horizontal = 4.dp, vertical = 4.dp)
                                .clickable { onOpenBook(book.id) },
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            BookCoverImage(
                                coverPath = book.coverPath, title = book.title,
                                modifier = Modifier.fillMaxHeight(if (index % 2 == 0) 0.92f else 0.84f).aspectRatio(0.68f)
                                    .graphicsRotate(tilt),
                                corner = 5.dp
                            )
                        }
                    }
                    if (books.size <= 3) {
                        Box(Modifier.width(62.dp).fillMaxHeight(), contentAlignment = Alignment.BottomCenter) {
                            ShelfDecor(style, shelf.id.hashCode(), colors, Modifier.fillMaxWidth().fillMaxHeight(0.84f))
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(11.dp).background(colors.board)) {
                Box(Modifier.fillMaxWidth().height(2.dp).background(colors.title.copy(alpha = 0.28f)))
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

private fun Modifier.graphicsRotate(degrees: Float): Modifier = this.then(
    Modifier.graphicsLayer { rotationZ = degrees; transformOrigin = TransformOrigin(0.5f, 1f) }
)

private data class ShelfColors(
    val top: Color, val bottom: Color, val board: Color, val grain: Color, val title: Color
)

private fun shelfColors(style: ShelfStyle): ShelfColors = when (style) {
    ShelfStyle.LIGHT -> ShelfColors(Color(0xFFD8AE85), Color(0xFFBB885D), Color(0xFF8D5D3C), Color(0xFFFFE7C8), Color(0xFF3D2718))
    ShelfStyle.DARK -> ShelfColors(Color(0xFF443630), Color(0xFF211918), Color(0xFF110D0C), Color(0xFFB69A82), Color(0xFFF2E3CD))
    ShelfStyle.GLASS -> ShelfColors(Color(0xFFD5DFE3), Color(0xFFA5B7BE), Color(0xFF6A828E), Color(0xFFFFFFFF), Color(0xFF20323B))
    ShelfStyle.MINIMAL -> ShelfColors(Color(0xFFF1E8DD), Color(0xFFDED0C0), Color(0xFFB5A08B), Color(0xFFFFFFFF), Color(0xFF3E2F2A))
    else -> ShelfColors(Color(0xFF8A593D), Color(0xFF56321F), Color(0xFF311B11), Color(0xFFC89766), Color(0xFFFFECCE))
}

@Composable
private fun ShelfDecor(style: ShelfStyle, seed: Int, colors: ShelfColors, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val baseY = h
        when (abs(seed) % 4) {
            0 -> {
                // Potted plant.
                val pot = Path().apply {
                    moveTo(w * 0.3f, baseY - h * 0.29f); lineTo(w * 0.7f, baseY - h * 0.29f)
                    lineTo(w * 0.63f, baseY); lineTo(w * 0.37f, baseY); close()
                }
                drawPath(pot, Color(0xFFB56C4B))
                val leafColor = if (style == ShelfStyle.DARK) Color(0xFF7DA483) else Color(0xFF5D8B68)
                for ((dx, dy, rot) in listOf(Triple(-0.2f, 0.2f, -35f), Triple(0.19f, 0.1f, 32f), Triple(0f, 0f, 0f))) {
                    drawOval(
                        leafColor, topLeft = Offset(w * (0.5f + dx) - w * 0.12f, baseY - h * 0.57f - h * dy),
                        size = Size(w * 0.24f, h * 0.3f)
                    )
                }
                drawLine(Color(0xFF4A7754), Offset(w * 0.5f, baseY - h * 0.3f), Offset(w * 0.5f, baseY - h * 0.52f), strokeWidth = 2f)
            }
            1 -> {
                // Warm lantern with a soft glow.
                drawCircle(
                    Brush.radialGradient(listOf(Color(0xFFFFD58A).copy(alpha = 0.45f), Color.Transparent), center = Offset(w * 0.5f, baseY - h * 0.43f), radius = w * 0.55f),
                    radius = w * 0.55f, center = Offset(w * 0.5f, baseY - h * 0.43f)
                )
                drawRoundRect(Color(0xFF2D2422), Offset(w * 0.32f, baseY - h * 0.66f), Size(w * 0.36f, h * 0.58f), CornerRadius(5f))
                drawRoundRect(Color(0xFFF6C76F), Offset(w * 0.38f, baseY - h * 0.58f), Size(w * 0.24f, h * 0.4f), CornerRadius(4f))
                drawLine(Color(0xFF2D2422), Offset(w * 0.5f, baseY - h * 0.58f), Offset(w * 0.5f, baseY - h * 0.18f), strokeWidth = 2f)
                drawArc(Color(0xFF2D2422), 180f, 180f, false, Offset(w * 0.36f, baseY - h * 0.77f), Size(w * 0.28f, h * 0.24f), style = Stroke(3f))
                drawCircle(Color(0xFFFFF2C0), w * 0.055f, Offset(w * 0.5f, baseY - h * 0.4f))
            }
            2 -> {
                // Sleeping cat.
                val fur = if (style == ShelfStyle.DARK) Color(0xFFBCA996) else Color(0xFF6D5142)
                drawOval(fur, Offset(w * 0.18f, baseY - h * 0.34f), Size(w * 0.66f, h * 0.32f))
                drawCircle(fur, w * 0.2f, Offset(w * 0.28f, baseY - h * 0.36f))
                drawPath(Path().apply {
                    moveTo(w * 0.15f, baseY - h * 0.5f); lineTo(w * 0.2f, baseY - h * 0.66f); lineTo(w * 0.29f, baseY - h * 0.51f); close()
                }, fur)
                drawPath(Path().apply {
                    moveTo(w * 0.27f, baseY - h * 0.51f); lineTo(w * 0.35f, baseY - h * 0.64f); lineTo(w * 0.38f, baseY - h * 0.46f); close()
                }, fur)
                drawArc(fur, 15f, 150f, false, Offset(w * 0.48f, baseY - h * 0.25f), Size(w * 0.46f, h * 0.28f), style = Stroke(w * 0.1f))
                drawLine(Color(0xFFF2D7B0), Offset(w * 0.21f, baseY - h * 0.39f), Offset(w * 0.26f, baseY - h * 0.39f), strokeWidth = 1.5f)
                drawLine(Color(0xFFF2D7B0), Offset(w * 0.3f, baseY - h * 0.39f), Offset(w * 0.35f, baseY - h * 0.39f), strokeWidth = 1.5f)
            }
            else -> {
                // Candle with books.
                drawRoundRect(Color(0xFF7C4E55), Offset(w * 0.25f, baseY - h * 0.23f), Size(w * 0.5f, h * 0.23f), CornerRadius(3f))
                drawRoundRect(Color(0xFFF4E4BD), Offset(w * 0.4f, baseY - h * 0.54f), Size(w * 0.2f, h * 0.33f), CornerRadius(3f))
                drawOval(Color(0xFFFFCF74), Offset(w * 0.43f, baseY - h * 0.7f), Size(w * 0.14f, h * 0.2f))
                drawCircle(Color(0xFFFFF1B7), w * 0.035f, Offset(w * 0.5f, baseY - h * 0.61f))
            }
        }
    }
}

@Composable
private fun shelfStyleLabel(style: ShelfStyle): String = when (style) {
    ShelfStyle.CLASSIC -> stringResource(R.string.shelf_style_classic)
    ShelfStyle.LIGHT -> stringResource(R.string.shelf_style_light)
    ShelfStyle.DARK -> stringResource(R.string.shelf_style_dark)
    ShelfStyle.GLASS -> stringResource(R.string.shelf_style_glass)
    ShelfStyle.MINIMAL -> stringResource(R.string.shelf_style_minimal)
}

@Composable
fun NameDialog(
    title: String, initial: String, hint: String, confirm: String,
    onDismiss: () -> Unit, onConfirm: (String) -> Unit
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value, onValueChange = { value = it },
                label = { Text(hint) }, singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                shape = RoundedCornerShape(14.dp)
            )
        },
        confirmButton = {
            TextButton(onClick = { if (value.isNotBlank()) { onConfirm(value.trim()); } }, enabled = value.isNotBlank()) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShelfDetailScreen(
    shelfId: String,
    libraryVm: LibraryViewModel,
    settingsVm: SettingsViewModel,
    onBack: () -> Unit,
    onOpenBook: (String) -> Unit
) {
    val shelves by libraryVm.shelves.collectAsStateWithLifecycle()
    val shelfBooks by libraryVm.shelfBooks.collectAsStateWithLifecycle()
    val books by libraryVm.books.collectAsStateWithLifecycle()
    val settings by settingsVm.settings.collectAsStateWithLifecycle()
    val shelf = shelves.firstOrNull { it.id == shelfId }
    val style = ShelfStyle.entries.firstOrNull { it.storage == settings.shelfStyle } ?: ShelfStyle.CLASSIC
    val bookMap = remember(books) { books.associateBy { it.id } }
    val ordered = shelfBooks.filter { it.shelfId == shelfId }.sortedBy { it.position }.mapNotNull { bookMap[it.bookId] }
    var showRename by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(shelf?.let { shelfDisplayName(it) } ?: stringResource(R.string.shelves_title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
                actions = {
                    IconButton(onClick = { showAdd = true }, enabled = shelf != null) { Icon(Icons.Rounded.LibraryAdd, stringResource(R.string.shelf_add_books)) }
                    IconButton(onClick = { showRename = true }, enabled = shelf != null) { Icon(Icons.Rounded.Edit, stringResource(R.string.rename)) }
                    IconButton(onClick = { showDelete = true }, enabled = shelf != null) { Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.delete)) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        if (shelf == null) {
            EmptyState(Icons.Rounded.LibraryAdd, stringResource(R.string.shelf_not_found), "", Modifier.fillMaxSize().padding(padding),
                actionText = stringResource(R.string.back), onAction = onBack)
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item("panel") {
                    ShelfPanel(shelf, ordered, style, onOpenShelf = {}, onOpenBook = onOpenBook)
                }
                item("hint") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.shelf_reorder_hint),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { showAdd = true }) {
                            Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text(stringResource(R.string.shelf_add_books))
                        }
                    }
                }
                if (ordered.isEmpty()) {
                    item("empty") {
                        EmptyState(
                            icon = Icons.Rounded.LibraryAdd, title = stringResource(R.string.shelf_empty),
                            text = stringResource(R.string.shelf_empty_detail),
                            actionText = stringResource(R.string.shelf_add_books), onAction = { showAdd = true }
                        )
                    }
                } else {
                    items(ordered, key = { it.id }) { book ->
                        BookListCard(book, onClick = { onOpenBook(book.id) }) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Row {
                                    IconButton(onClick = { libraryVm.moveShelfBook(shelf.id, book.id, -1) }, modifier = Modifier.size(34.dp)) {
                                        Icon(Icons.Rounded.ArrowUpward, stringResource(R.string.move_up), modifier = Modifier.size(19.dp))
                                    }
                                    IconButton(onClick = { libraryVm.moveShelfBook(shelf.id, book.id, 1) }, modifier = Modifier.size(34.dp)) {
                                        Icon(Icons.Rounded.ArrowDownward, stringResource(R.string.move_down), modifier = Modifier.size(19.dp))
                                    }
                                }
                                IconButton(onClick = { libraryVm.removeBookFromShelf(shelf.id, book.id) }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Rounded.RemoveCircleOutline, stringResource(R.string.shelf_remove_book), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(19.dp))
                                }
                            }
                        }
                    }
                }
                item("bottom") { Spacer(Modifier.height(28.dp)) }
            }
        }
    }

    if (showRename && shelf != null) {
        NameDialog(
            title = stringResource(R.string.shelf_rename), initial = shelfDisplayName(shelf),
            hint = stringResource(R.string.shelf_name_hint), confirm = stringResource(R.string.save),
            onDismiss = { showRename = false },
            onConfirm = { name -> libraryVm.renameShelf(shelf, name); showRename = false }
        )
    }
    if (showDelete && shelf != null) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text(stringResource(if (shelf.builtIn) R.string.shelf_clear_title else R.string.shelf_delete_title)) },
            text = { Text(stringResource(if (shelf.builtIn) R.string.shelf_clear_text else R.string.shelf_delete_text, shelfDisplayName(shelf))) },
            confirmButton = {
                TextButton(onClick = { libraryVm.deleteShelf(shelf); showDelete = false; if (!shelf.builtIn) onBack() }) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { showDelete = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
    if (showAdd && shelf != null) {
        val onShelf = ordered.map { it.id }.toSet()
        var selection by remember { mutableStateOf(onShelf) }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text(stringResource(R.string.shelf_add_books)) },
            text = {
                if (books.isEmpty()) Text(stringResource(R.string.shelf_add_no_books))
                else Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    books.forEach { book ->
                        val checked = book.id in selection
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                selection = if (checked) selection - book.id else selection + book.id
                            }.padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = checked, onCheckedChange = { selection = if (it) selection + book.id else selection - book.id })
                            CompactBookRow(book, onClick = { selection = if (checked) selection - book.id else selection + book.id })
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val toAdd = selection - onShelf
                    val toRemove = onShelf - selection
                    toAdd.forEach { libraryVm.addBookToShelf(shelf.id, it) }
                    toRemove.forEach { libraryVm.removeBookFromShelf(shelf.id, it) }
                    showAdd = false
                }) { Text(stringResource(R.string.apply)) }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}
