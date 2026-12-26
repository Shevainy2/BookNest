package com.booknest.app.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.RateReview
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.booknest.app.R
import com.booknest.app.data.JsonCodec
import com.booknest.app.data.local.AnnotationEntity
import com.booknest.app.data.local.BookmarkEntity
import com.booknest.app.data.local.ChapterEntity
import com.booknest.app.domain.model.AppSettings
import com.booknest.app.domain.model.PageTurnMode
import com.booknest.app.domain.model.ReaderAnchor
import com.booknest.app.domain.model.highlightColors
import com.booknest.app.domain.model.parseHexColor
import com.booknest.app.ui.components.PillTag
import com.booknest.app.ui.viewmodel.ReaderViewModel
import com.booknest.app.ui.viewmodel.SearchHit
import com.booknest.formats.BlockType
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TocSheet(
    chapters: List<ChapterEntity>, currentChapter: Int,
    onSelect: (TocEntry) -> Unit, onDismiss: () -> Unit
) {
    val entries by produceState<List<TocEntry>?>(initialValue = ReaderTocCache.get(chapters), chapters) {
        if (value == null) {
            val built = withContext(Dispatchers.Default) { buildTocEntries(chapters) }
            ReaderTocCache.put(chapters, built)
            value = built
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 20.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.FormatListBulleted, null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.toc_title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 10.dp))
            }
            Spacer(Modifier.height(10.dp))
            val toc = entries
            if (toc == null) {
                Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                return@ModalBottomSheet
            }
            LazyColumn(Modifier.heightIn(max = 460.dp)) {
                itemsIndexed(toc, key = { _, entry -> "${entry.chapterIndex}:${entry.blockIndex}:${entry.isChapter}" }) { index, entry ->
                    val active = entry.isChapter && entry.chapterIndex == currentChapter
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .background(if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .clickable { onSelect(entry) }
                            .padding(start = (12 + 22 * entry.level).dp, end = 12.dp, top = if (entry.isChapter) 12.dp else 8.dp, bottom = if (entry.isChapter) 12.dp else 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (entry.isChapter) (entry.chapterIndex + 1).toString() else "", style = MaterialTheme.typography.labelLarge,
                            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(32.dp)
                        )
                        Text(
                            entry.title, style = if (entry.isChapter) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
                            fontWeight = if (active || (entry.isChapter && entry.chapterIndex == currentChapter)) FontWeight.Bold else FontWeight.Normal,
                            color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            maxLines = if (entry.isChapter) 2 else 3, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarksSheet(
    bookmarks: List<BookmarkEntity>, currentBookmarked: Boolean,
    onToggleCurrent: () -> Unit, onSeek: (ReaderAnchor) -> Unit,
    onDelete: (BookmarkEntity) -> Unit, onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 20.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.BookmarkBorder, null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.bookmarks_title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 10.dp).weight(1f))
                TextButton(onClick = onToggleCurrent) {
                    Icon(if (currentBookmarked) Icons.Rounded.DeleteOutline else Icons.Rounded.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(if (currentBookmarked) R.string.bookmark_remove_current else R.string.bookmark_add_current))
                }
            }
            if (bookmarks.isEmpty()) {
                Text(
                    stringResource(R.string.bookmarks_empty),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 28.dp * 1f)
                )
            } else {
                LazyColumn(Modifier.heightIn(max = 430.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(bookmarks, key = { it.id }) { bookmark ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                .clickable { onSeek(ReaderAnchor(bookmark.chapterIndex, bookmark.blockIndex, bookmark.charOffset)) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(bookmark.title.ifBlank { stringResource(R.string.bookmark_chapter_fallback, bookmark.chapterIndex + 1) }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                if (bookmark.excerpt.isNotBlank()) Text(bookmark.excerpt, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(
                                    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, Locale.getDefault()).format(Date(bookmark.createdAt)),
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onDelete(bookmark) }) { Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.delete)) }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReaderMoreSheet(
    settings: AppSettings,
    nightActive: Boolean,
    isPdf: Boolean,
    onModeChange: (PageTurnMode) -> Unit,
    onNightChange: (Boolean) -> Unit,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onSearch: () -> Unit,
    onSelectText: () -> Unit,
    onReadingSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 24.dp).navigationBarsPadding()
                .verticalScroll(rememberScrollState())
        ) {
            Text(stringResource(R.string.reader_more_title), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.reader_night_mode), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.reader_night_mode_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = nightActive, onCheckedChange = onNightChange)
            }
            Spacer(Modifier.height(10.dp))
            Text(stringResource(R.string.reader_brightness), style = MaterialTheme.typography.labelLarge)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.TextFields, null, modifier = Modifier.size(18.dp))
                Slider(
                    value = settings.reader.brightness.coerceIn(0.4f, 1f),
                    onValueChange = { value -> onUpdate { it.copy(reader = it.reader.copy(brightness = value)) } },
                    valueRange = 0.4f..1f, modifier = Modifier.weight(1f).padding(horizontal = 10.dp)
                )
                Text("${(settings.reader.brightness * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
            }
            Text(
                stringResource(R.string.reader_text_layout), style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(top = 12.dp)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.reading_margin), style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(112.dp))
                Slider(
                    value = settings.reader.margin.coerceIn(12f, 40f),
                    onValueChange = { value -> onUpdate { it.copy(reader = it.reader.copy(margin = value)) } },
                    valueRange = 12f..40f, modifier = Modifier.weight(1f).padding(horizontal = 6.dp)
                )
                Text("${settings.reader.margin.roundToInt()} dp", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(46.dp), textAlign = TextAlign.End)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.reading_line_height), style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(112.dp))
                Slider(
                    value = settings.reader.lineHeight.coerceIn(1.2f, 2.2f),
                    onValueChange = { value -> onUpdate { it.copy(reader = it.reader.copy(lineHeight = value)) } },
                    valueRange = 1.2f..2.2f, modifier = Modifier.weight(1f).padding(horizontal = 6.dp)
                )
                Text(String.format(Locale.US, "%.2f", settings.reader.lineHeight), style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(46.dp), textAlign = TextAlign.End)
            }
            Text(stringResource(R.string.reader_page_turn_mode), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                PageTurnMode.entries.forEach { mode ->
                    PillTag(pageTurnModeLabel(mode), selected = settings.reader.pageTurnMode == mode.name, onClick = { onModeChange(mode) })
                }
            }
            Text(stringResource(R.string.reader_panel_elements), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 16.dp))
            ToggleRow(stringResource(R.string.reader_show_clock), settings.showReaderClock) { checked -> onUpdate { it.copy(showReaderClock = checked) } }
            ToggleRow(stringResource(R.string.reader_show_battery), settings.showReaderBattery) { checked -> onUpdate { it.copy(showReaderBattery = checked) } }
            ToggleRow(stringResource(R.string.reader_show_chapter), settings.showReaderChapter) { checked -> onUpdate { it.copy(showReaderChapter = checked) } }
            Spacer(Modifier.height(10.dp))
            if (!isPdf) {
                MoreRow(Icons.Rounded.RateReview, stringResource(R.string.reader_select_text), onSelectText)
                MoreRow(Icons.Rounded.Search, stringResource(R.string.reader_search_in_book), onSearch)
            }
            MoreRow(Icons.Rounded.TextFields, stringResource(R.string.reading_settings_title), onReadingSettings)
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun MoreRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
    }
}

@Composable
fun pageTurnModeLabel(mode: PageTurnMode): String = when (mode) {
    PageTurnMode.CURL -> stringResource(R.string.page_turn_curl)
    PageTurnMode.SLIDE -> stringResource(R.string.page_turn_slide)
    PageTurnMode.SCROLL -> stringResource(R.string.page_turn_scroll)
    PageTurnMode.NONE -> stringResource(R.string.page_turn_none)
}

@Composable
fun ReaderSearchDialog(
    vm: ReaderViewModel,
    onDismiss: () -> Unit,
    onSelect: (ReaderSeek) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<SearchHit>>(emptyList()) }
    var searched by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val primaryContainerColor = MaterialTheme.colorScheme.primaryContainer
    LaunchedEffect(Unit) {
        delay(180)
        focusRequester.requestFocus()
        keyboard?.show()
    }
    LaunchedEffect(query) {
        val q = query.trim()
        if (q.isEmpty()) {
            results = emptyList(); searched = ""; searching = false
            return@LaunchedEffect
        }
        delay(320)
        searching = true
        results = vm.search(q)
        searched = q
        searching = false
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) }
                    OutlinedTextField(
                        value = query, onValueChange = { query = it },
                        placeholder = { Text(stringResource(R.string.search_in_book_hint)) },
                        leadingIcon = { Icon(Icons.Rounded.Search, null) },
                        trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, stringResource(R.string.clear)) } },
                        singleLine = true, shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.weight(1f).padding(end = 8.dp).focusRequester(focusRequester)
                    )
                }
                if (searching) LinearProgressIndicator(Modifier.fillMaxWidth())
                when {
                    query.isBlank() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.search_in_book_description), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp))
                    }
                    searching -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    results.isEmpty() && searched.isNotEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.search_no_matches, searched), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp))
                    }
                    else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        item { Text(stringResource(R.string.search_matches_count, results.size), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        itemsIndexed(results) { _, hit ->
                            Column(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface)
                                    .clickable { onSelect(ReaderSeek(anchor = ReaderAnchor(hit.chapterIndex, hit.blockIndex, hit.charOffset))) }
                                    .padding(14.dp)
                            ) {
                                Text(hit.chapterTitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                Text(
                                    buildAnnotatedString {
                                        append("…${hit.before}")
                                        pushStyle(SpanStyle(fontWeight = FontWeight.Bold, color = primaryColor, background = primaryContainerColor))
                                        append(hit.match)
                                        pop()
                                        append("${hit.after}…")
                                    },
                                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class TextSelection(val blockIndex: Int, val start: Int, val end: Int)

@Composable
fun ReaderSelectionDialog(
    chapter: ChapterEntity?,
    settings: AppSettings,
    family: FontFamily,
    textColor: Color,
    backgroundColor: Color,
    onDismiss: () -> Unit,
    onSave: (blockIndex: Int, start: Int, end: Int, text: String, color: String, note: String) -> Unit
) {
    val blocks = remember(chapter?.blocksJson) { JsonCodec.decodeBlocks(chapter?.blocksJson.orEmpty()) }
    var selection by remember { mutableStateOf<TextSelection?>(null) }
    var color by remember { mutableStateOf("amber") }
    var note by remember { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current
    val selectedText = selection?.let { s -> blocks.getOrNull(s.blockIndex)?.text?.substring(s.start.coerceIn(0, blocks[s.blockIndex].text.length), s.end.coerceIn(0, blocks[s.blockIndex].text.length)).orEmpty() }.orEmpty()
    val colorMap = remember { highlightColors.toMap() }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = backgroundColor) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, stringResource(R.string.close), tint = textColor) }
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.reader_select_text), color = textColor, style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(R.string.reader_select_text_hint).let { base ->
                                if (chapter != null) "$base · ${chapter.title}" else base
                            },
                            color = textColor.copy(alpha = 0.62f), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = settings.reader.margin.dp, vertical = 10.dp)) {
                    itemsIndexed(blocks) { index, block ->
                        when (block.type) {
                            BlockType.IMAGE -> Text(
                                stringResource(R.string.reader_illustration_marker), color = textColor.copy(alpha = 0.45f),
                                style = MaterialTheme.typography.labelSmall, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                            )
                            BlockType.SEPARATOR -> Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                                Box(Modifier.width(48.dp).height(1.dp).background(textColor.copy(alpha = 0.3f)))
                            }
                            else -> {
                                val blockSelection = selection?.takeIf { it.blockIndex == index }
                                val style = ReaderTextStyles.styleFor(block.type, settings, family, textColor, true)
                                val gapDp = with(LocalDensity.current) { ReaderTextStyles.gapAfter(block.type, settings).toDp() }
                                var layout by remember(block.text) { mutableStateOf<TextLayoutResult?>(null) }
                                val range = blockSelection?.let { it.start..it.end }
                                BasicText(
                                    text = block.text, style = style, onTextLayout = { layout = it },
                                    modifier = Modifier.fillMaxWidth().padding(bottom = gapDp)
                                        .pointerInput(block.text) {
                                            detectTapGestures(onLongPress = { offset ->
                                                layout?.let { l ->
                                                    val idx = l.getOffsetForPosition(offset).coerceIn(0, (block.text.length - 1).coerceAtLeast(0))
                                                    selection = TextSelection(index, idx, idx)
                                                }
                                            })
                                        }
                                        .pointerInput(block.text) {
                                            detectDragGesturesAfterLongPress(
                                                onDragStart = { offset ->
                                                    layout?.let { l ->
                                                        val idx = l.getOffsetForPosition(offset).coerceIn(0, (block.text.length - 1).coerceAtLeast(0))
                                                        selection = TextSelection(index, idx, idx)
                                                    }
                                                },
                                                onDrag = { change, _ ->
                                                    change.consume()
                                                    layout?.let { l ->
                                                        val idx = l.getOffsetForPosition(change.position).coerceIn(0, (block.text.length - 1).coerceAtLeast(0))
                                                        val current = selection
                                                        selection = if (current != null && current.blockIndex == index) {
                                                            TextSelection(index, minOf(current.start, idx), maxOf(current.end, idx))
                                                        } else TextSelection(index, idx, idx)
                                                    }
                                                }
                                            )
                                        }
                                        .then(
                                            Modifier.drawBehind {
                                                if (range != null && layout != null && !range.isEmpty() && range.first < block.text.length) {
                                                    val end = (range.last + 1).coerceAtMost(block.text.length)
                                                    val path = layout?.getPathForRange(range.first, end)
                                                    if (path != null) {
                                                        drawPath(path, parseHexColor(colorMap[color] ?: "#F3C969", Color(0xFFF3C969)).copy(alpha = 0.55f))
                                                    }
                                                }
                                            }
                                        )
                                )
                            }
                        }
                    }
                }
                Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), shadowElevation = 8.dp) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)) {
                        if (selection == null) {
                            Text(
                                stringResource(R.string.reader_select_text_hint),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 10.dp)
                            )
                        } else {
                            Text(
                                "«${selectedText.take(160)}${if (selectedText.length > 160) "…" else ""}»",
                                style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis
                            )
                            Row(Modifier.padding(top = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(R.string.reader_highlight_color), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(end = 8.dp))
                                highlightColors.forEach { (name, hex) ->
                                    Box(
                                        Modifier.padding(end = 8.dp).size(28.dp).clip(CircleShape)
                                            .background(parseHexColor(hex, Color(0xFFF3C969)))
                                            .border(if (color == name) 3.dp else 1.dp, if (color == name) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
                                            .clickable { color = name }
                                    )
                                }
                                Spacer(Modifier.weight(1f))
                                TextButton(onClick = { clipboard.setText(AnnotatedString(selectedText)) }) { Text(stringResource(R.string.copy)) }
                            }
                            OutlinedTextField(
                                value = note, onValueChange = { note = it },
                                placeholder = { Text(stringResource(R.string.reader_note_hint)) },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), maxLines = 3, shape = RoundedCornerShape(14.dp)
                            )
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                                TextButton(onClick = { selection = null; note = "" }) { Text(stringResource(R.string.clear)) }
                                Spacer(Modifier.width(8.dp))
                                Button(
                                    onClick = {
                                        selection?.let { s ->
                                            val blockText = blocks.getOrNull(s.blockIndex)?.text ?: return@let
                                            val start = s.start.coerceIn(0, blockText.length)
                                            val end = (s.end + 1).coerceIn(start, blockText.length)
                                            val text = blockText.substring(start, end)
                                            if (text.isNotBlank()) onSave(s.blockIndex, start, end, text, color, note.trim())
                                        }
                                    },
                                    enabled = selectedText.isNotBlank()
                                ) { Text(stringResource(R.string.save_note)) }
                            }
                        }
                    }
                }
            }
        }
    }
}
