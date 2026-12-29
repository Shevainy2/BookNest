package com.booknest.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.booknest.app.R
import com.booknest.app.data.JsonCodec
import com.booknest.app.data.local.BookEntity
import com.booknest.app.data.local.ChapterEntity
import com.booknest.app.domain.model.AppSettings
import com.booknest.app.domain.model.ReaderAnchor
import com.booknest.app.domain.model.contrastAdjustedText
import com.booknest.app.domain.model.parseHexColor
import com.booknest.app.domain.model.resolvePageTheme
import com.booknest.app.tts.TtsController
import com.booknest.app.tts.TtsParagraph
import com.booknest.app.tts.TtsService
import com.booknest.app.tts.TtsText
import com.booknest.app.tts.TtsUiState
import com.booknest.app.ui.components.BookCoverImage
import com.booknest.app.ui.components.EmptyState
import com.booknest.app.ui.components.NestCard
import com.booknest.app.ui.components.PillTag
import com.booknest.app.ui.reader.ReaderTextStyles
import com.booknest.app.ui.reader.ImageDimensions
import com.booknest.app.ui.reader.ReaderNavigationRequests
import com.booknest.app.ui.reader.ReaderBlockCache
import com.booknest.app.ui.reader.ReaderCountScanDispatcher
import com.booknest.app.ui.reader.ReaderPageCountStore
import com.booknest.app.ui.reader.ReaderPaginator
import com.booknest.app.ui.reader.ReaderViewport
import com.booknest.app.ui.reader.JustifiedTextBlock
import com.booknest.app.ui.reader.readerChapterDisplayTitle
import com.booknest.app.ui.reader.readerHyphenationLocale
import com.booknest.app.ui.reader.readerLayoutSignature
import com.booknest.app.ui.reader.readerFontFamily
import com.booknest.app.ui.viewmodel.ReaderViewModel
import com.booknest.app.ui.viewmodel.SettingsViewModel
import com.booknest.formats.BlockType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TtsScreen(
    bookId: String,
    settingsVm: SettingsViewModel,
    startAnchor: ReaderAnchor? = null,
    onBack: () -> Unit,
    onNarrationFinished: () -> Unit = {},
    onOpenReadingSettings: () -> Unit,
    readerVm: ReaderViewModel = hiltViewModel()
) {
    val book by readerVm.book.collectAsStateWithLifecycle()
    val chapters by readerVm.chapters.collectAsStateWithLifecycle()
    val loaded by readerVm.chaptersLoaded.collectAsStateWithLifecycle()
    val settings by settingsVm.settings.collectAsStateWithLifecycle()
    val tts by TtsController.state.collectAsStateWithLifecycle()
    val pageCountTables by ReaderPageCountStore.counts.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val active = tts.bookId == bookId
    val languageTag = book?.language?.takeIf { it.isNotBlank() } ?: settings.language

    val paragraphCacheKey = remember(bookId, chapters) {
        "$bookId|${chapters.size}|${chapters.sumOf { it.blocksJson.length }}"
    }
    val paragraphsState by produceState<List<TtsParagraph>?>(
        initialValue = TtsParagraphCache.get(paragraphCacheKey),
        paragraphCacheKey, chapters
    ) {
        // produceState keeps its old value when keys change, so check the cache for the
        // current key instead of checking `value == null` (which was already non-null from
        // the initial empty-chapters composition).
        val cached = TtsParagraphCache.get(paragraphCacheKey)
        if (cached != null) {
            value = cached
        } else {
            android.util.Log.d("BookNestPerf", "tts paragraphs start key=$paragraphCacheKey chapters=${chapters.size}")
            value = withContext(Dispatchers.Default) {
                val result = mutableListOf<TtsParagraph>()
                chapters.forEach { chapter ->
                    ReaderBlockCache.blocks(chapter).forEachIndexed { index, block ->
                        if (block.type != BlockType.IMAGE && block.type != BlockType.SEPARATOR &&
                            TtsText.hasSpeakableContent(block.text)
                        ) {
                            result += TtsParagraph(chapter.chapterIndex, index, block.text.trim(), block.type)
                        }
                    }
                }
                TtsParagraphCache.put(paragraphCacheKey, result)
                android.util.Log.d("BookNestPerf", "tts paragraphs done key=$paragraphCacheKey size=${result.size}")
                result
            }
        }
    }
    val paragraphsReady = paragraphsState != null
    val paragraphs = paragraphsState ?: emptyList()

    val listState = rememberLazyListState()
    var noText by remember { mutableStateOf(false) }
    var showPlaybackSettings by remember { mutableStateOf(false) }
    var showTextSettings by remember { mutableStateOf(false) }
    var showVoices by remember { mutableStateOf(false) }
    var showCustomSleep by remember { mutableStateOf(false) }
    var customSleepText by remember { mutableStateOf("15") }
    var speed by remember(bookId) { mutableStateOf(settings.ttsSpeed) }
    var pitch by remember(bookId) { mutableStateOf(settings.ttsPitch) }
    var paragraphPauseMs by remember(bookId) {
        mutableIntStateOf(settings.ttsParagraphPauseMs.coerceIn(0, TtsService.MAX_PARAGRAPH_PAUSE_MS))
    }
    var notificationAsked by remember { mutableStateOf(false) }
    var autoStartHandled by rememberSaveable(bookId) { mutableStateOf(false) }
    val initialCompletionToken = remember(bookId) { TtsController.state.value.completionToken }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    fun indexForAnchor(anchor: ReaderAnchor): Int {
        // If the opened page starts in the middle of a paragraph, begin narration with the
        // first paragraph that starts on this page. Starting the partial paragraph from its
        // beginning would speak text from the previous page and report the previous page.
        val next = paragraphs.indexOfFirst {
            it.chapterIndex > anchor.chapterIndex ||
                (it.chapterIndex == anchor.chapterIndex &&
                    (it.blockIndex > anchor.blockIndex || (it.blockIndex == anchor.blockIndex && anchor.charOffset == 0)))
        }
        if (next >= 0) return next
        // Last page of the book may consist only of the tail of the final paragraph; in that
        // case read that paragraph rather than jumping back to the beginning of the book.
        val previous = paragraphs.indexOfLast {
            it.chapterIndex < anchor.chapterIndex ||
                (it.chapterIndex == anchor.chapterIndex && it.blockIndex <= anchor.blockIndex)
        }
        return if (previous >= 0) previous else 0
    }
    fun savedStartIndex(current: BookEntity): Int =
        indexForAnchor(ReaderAnchor(current.currentChapter, current.currentBlock, current.currentChar))

    fun playFrom(index: Int) {
        val current = book ?: return
        if (!paragraphsReady) return
        if (paragraphs.isEmpty()) {
            noText = true
            return
        }
        TtsService.start(
            context = context, bookId = current.id, title = current.title,
            author = current.author.ifBlank { context.getString(R.string.unknown_author) },
            coverPath = current.coverPath, paragraphs = paragraphs,
            index = index.coerceIn(0, paragraphs.lastIndex),
            speed = speed, pitch = pitch,
            voice = tts.selectedVoice ?: settings.ttsVoice,
            languageTag = languageTag, paragraphPauseMs = paragraphPauseMs
        )
    }

    fun stopNarration() {
        val live = TtsController.state.value
        if (live.bookId == bookId) {
            // Return the reader to the paragraph narration has reached, then stop the service.
            ReaderNavigationRequests.request(
                bookId,
                ReaderAnchor(live.chapterIndex, live.blockIndex, 0)
            )
            TtsService.command(context, TtsService.ACTION_STOP)
        }
        onNarrationFinished()
    }

    LaunchedEffect(tts.bookId, tts.speed, tts.pitch, tts.paragraphPauseMs) {
        if (tts.bookId == bookId) {
            speed = tts.speed
            pitch = tts.pitch
            paragraphPauseMs = tts.paragraphPauseMs
        }
    }
    val sleepAt = tts.sleepAt
    val sleepNow by produceState(initialValue = System.currentTimeMillis(), sleepAt) {
        // Keep the target in a local value. `tts` is a delegated State and becomes null as
        // soon as the timer fires, while this coroutine may still be between delay() ticks.
        // Reading tts.sleepAt directly in the loop caused a NullPointerException and killed
        // the process (and the foreground TTS service) exactly when the sleep timer expired.
        val deadline = sleepAt
        if (deadline == null) {
            value = System.currentTimeMillis()
            return@produceState
        }
        while (true) {
            value = System.currentTimeMillis()
            if (value >= deadline) break
            delay(500)
        }
    }
    val sleepRemaining = if (active) formatSleepRemaining(tts.sleepAt, sleepNow) else null
    val selectedSleepMinutes = if (active) tts.sleepTotalMinutes else 0
    LaunchedEffect(loaded, book?.id, startAnchor, paragraphsReady, paragraphs.size) {
        // This screen must start narration only once. Without this guard, an explicit
        // startAnchor could restart the book from the old page after "Остановить" or after
        // a configuration change.
        if (autoStartHandled) return@LaunchedEffect
        val current = book ?: return@LaunchedEffect
        if (!loaded || chapters.isEmpty() || !paragraphsReady || current.format == "PDF") return@LaunchedEffect
        // An explicit start anchor always wins: narration must begin from the page that was
        // open in the reader, not from the previously interrupted paragraph. Only screens
        // opened without an anchor (e.g. from the notification) keep the existing session.
        if (startAnchor == null && TtsController.state.value.bookId == current.id) {
            autoStartHandled = true
            return@LaunchedEffect
        }
        if (paragraphs.isEmpty()) {
            noText = true
            return@LaunchedEffect
        }
        noText = false
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !notificationAsked
        ) {
            notificationAsked = true
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        TtsService.start(
            context = context, bookId = current.id, title = current.title,
            author = current.author.ifBlank { context.getString(R.string.unknown_author) },
            coverPath = current.coverPath, paragraphs = paragraphs,
            index = if (startAnchor != null) indexForAnchor(startAnchor) else savedStartIndex(current),
            speed = settings.ttsSpeed, pitch = settings.ttsPitch,
            voice = settings.ttsVoice, languageTag = languageTag,
            paragraphPauseMs = settings.ttsParagraphPauseMs
        )
        autoStartHandled = true
    }
    LaunchedEffect(tts.completionToken, tts.bookId) {
        if (tts.bookId == bookId && tts.completionToken > initialCompletionToken) {
            val spoken = paragraphs.getOrNull(tts.paragraphIndex)
            val anchor = ReaderAnchor(
                chapterIndex = tts.chapterIndex,
                blockIndex = tts.blockIndex,
                charOffset = ((spoken?.text?.length ?: 1) - 1).coerceAtLeast(0)
            )
            ReaderNavigationRequests.request(bookId, anchor)
            onNarrationFinished()
        }
    }
    val preset = resolvePageTheme(settings)
    val pageBg = parseHexColor(preset.background, Color(0xFFF7F0E4))
    val pageText = contrastAdjustedText(parseHexColor(preset.foreground, Color(0xFF352820)), pageBg, settings.reader.contrast)
    val family = readerFontFamily(settings)
    val ttsHyphenationLocale = remember(book?.language, settings.language) {
        readerHyphenationLocale(settings, book?.language)
    }
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val ttsMeasurer = rememberTextMeasurer(cacheSize = 16)
    val scanMeasurer = rememberTextMeasurer(cacheSize = 8)
    // The TTS screen reports the reader page that contains the paragraph being spoken.
    // Pagination uses the same width/height and typography as the reader (captured when the
    // reader was visible), so "Страница X из Y" matches the reader's page numbers.
    val readerWidthPx = ReaderViewport.contentWidthPx.takeIf { it > 0 } ?: with(density) {
        (configuration.screenWidthDp.dp.toPx() - settings.reader.margin.dp.toPx() * 2f).toInt().coerceAtLeast(80)
    }
    val readerHeightPx = ReaderViewport.contentHeightPx.takeIf { it > 0 } ?: with(density) {
        (configuration.screenHeightDp.dp.toPx() - 128.dp.toPx()).toInt().coerceAtLeast(160)
    }
    val ttsLayoutSignature = remember(bookId, settings.reader, settings.customFonts, family, readerWidthPx, readerHeightPx) {
        readerLayoutSignature(bookId, settings, family, readerWidthPx, readerHeightPx)
    }
    val probeParagraph = if (active) {
        paragraphs.getOrNull(tts.paragraphIndex)
    } else if (startAnchor != null) {
        paragraphs.getOrNull(indexForAnchor(startAnchor))
    } else {
        paragraphs.firstOrNull { it.chapterIndex >= (book?.currentChapter ?: 0) }
    }
    val displayedChapterIndex = probeParagraph?.chapterIndex ?: startAnchor?.chapterIndex ?: book?.currentChapter ?: 0
    var pageLocation by remember { mutableStateOf<TtsPageLocation?>(null) }
    LaunchedEffect(chapters, displayedChapterIndex, readerWidthPx, readerHeightPx, settings.reader, settings.customFonts, pageText) {
        android.util.Log.d("BookNestPerf", "tts pages start chapter=$displayedChapterIndex w=$readerWidthPx h=$readerHeightPx")
        val chapter = chapters.firstOrNull { it.chapterIndex == displayedChapterIndex } ?: return@LaunchedEffect
        val dims = ttsChapterImageDimensions(chapter, File(context.filesDir, "media/$bookId"))
        val map = mutableMapOf<Int, Int>()
        var pageCount = 0
        ReaderPaginator(ttsMeasurer, density).paginate(
            chapters = listOf(chapter), settings = settings, family = family,
            textColor = pageText, widthPx = readerWidthPx, heightPx = readerHeightPx, images = dims,
            hyphenationLocale = ttsHyphenationLocale
        ) { page ->
            page.items.forEach { item -> if (item.blockIndex !in map) map[item.blockIndex] = pageCount }
            pageCount++
        }
        android.util.Log.d("BookNestPerf", "tts pages done chapter=$displayedChapterIndex count=$pageCount mapped=${map.size} probeBlock=${probeParagraph?.blockIndex}")
        ReaderPageCountStore.put(ttsLayoutSignature, displayedChapterIndex, pageCount)
        pageLocation = TtsPageLocation(displayedChapterIndex, pageCount, map)
    }
    val chapterForPages = chapters.firstOrNull { it.chapterIndex == displayedChapterIndex }
    val currentReaderPage = if (pageLocation?.chapterIndex == displayedChapterIndex) {
        probeParagraph?.let { pageLocation?.pageByBlock?.get(it.blockIndex)?.plus(1) }
    } else null
    val readerPageCount = if (pageLocation?.chapterIndex == displayedChapterIndex) pageLocation?.pageCount else null
    val ttsCounts = pageCountTables[ttsLayoutSignature].orEmpty()
    val displayedChapterPosition = chapters.indexOfFirst { it.chapterIndex == displayedChapterIndex }
    val ttsCountsBeforeKnown = displayedChapterPosition >= 0 &&
        chapters.take(displayedChapterPosition).all { ttsCounts[it.chapterIndex] != null }
    val allTtsCountsKnown = chapters.isNotEmpty() && chapters.all { ttsCounts[it.chapterIndex] != null }
    val wholeBookPageForTts = if (ttsCountsBeforeKnown && currentReaderPage != null) {
        chapters.take(displayedChapterPosition).sumOf { ttsCounts[it.chapterIndex] ?: 0 } + currentReaderPage
    } else null
    val wholeBookTotalForTts = if (allTtsCountsKnown) chapters.sumOf { ttsCounts[it.chapterIndex] ?: 0 } else null
    val displayPageForTts = if (wholeBookPageForTts != null && wholeBookTotalForTts != null && wholeBookTotalForTts > 0) wholeBookPageForTts else null
    val displayTotalForTts = if (wholeBookPageForTts != null && wholeBookTotalForTts != null && wholeBookTotalForTts > 0) wholeBookTotalForTts else null
    LaunchedEffect(displayPageForTts, displayTotalForTts, tts.bookId, bookId) {
        if (tts.bookId == bookId && displayPageForTts != null && displayTotalForTts != null) {
            TtsController.setReaderPageInfo(bookId, displayPageForTts, displayTotalForTts)
            TtsService.refresh(context)
        }
    }
    // Make sure whole-book numbering is available even when TTS was opened without a live
    // reader composition (e.g. from the notification in a fresh process).
    LaunchedEffect(ttsLayoutSignature, chapters) {
        if (chapters.isEmpty()) return@LaunchedEffect
        val mediaDir = File(context.filesDir, "media/$bookId")
        for (ch in chapters) {
            if (ReaderPageCountStore.counts.value[ttsLayoutSignature]?.containsKey(ch.chapterIndex) == true) continue
            val dims = ttsChapterImageDimensions(ch, mediaDir)
            var count = 0
            ReaderPaginator(scanMeasurer, density).paginate(
                chapters = listOf(ch), settings = settings, family = family,
                textColor = pageText, widthPx = readerWidthPx, heightPx = readerHeightPx,
                images = dims, hyphenationLocale = ttsHyphenationLocale,
                dispatcher = ReaderCountScanDispatcher
            ) { count++ }
            ReaderPageCountStore.put(ttsLayoutSignature, ch.chapterIndex, count)
        }
    }
    // Follow the paragraph that is being spoken. The TTS screen is a reading surface too:
    // the active paragraph stays highlighted and is scrolled into view automatically.
    LaunchedEffect(active, tts.paragraphIndex, paragraphs.size) {
        if (active && tts.paragraphIndex in paragraphs.indices) {
            listState.animateScrollToItem(tts.paragraphIndex + 1)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tts_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        val current = book
        if (current == null || !loaded || chapters.isEmpty() || !paragraphsReady) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (current.format == "PDF" || noText) {
            EmptyState(
                icon = Icons.Rounded.RecordVoiceOver, title = stringResource(R.string.tts_unavailable_title),
                text = stringResource(if (current.format == "PDF") R.string.tts_pdf_unsupported else R.string.tts_no_text),
                modifier = Modifier.fillMaxSize().padding(padding), actionText = stringResource(R.string.back), onAction = onBack
            )
        } else {
            val highlight = MaterialTheme.colorScheme.primary.copy(alpha = if (pageBg.luminance() > 0.45f) 0.19f else 0.42f)
            val activeBorder = MaterialTheme.colorScheme.primary.copy(alpha = 0.62f)
            val total = if (active) tts.paragraphCount.coerceAtLeast(1) else paragraphs.size.coerceAtLeast(1)
            val currentParagraph = if (active) (tts.paragraphIndex + 1).coerceIn(1, total) else 0
            val isPlayingUi = active && tts.isPlaying

            Column(Modifier.fillMaxSize().padding(padding)) {
                Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 14.dp, end = 8.dp, top = 4.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BookCoverImage(current.coverPath, current.title, Modifier.width(46.dp).height(64.dp), corner = 8.dp)
                        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                            Text(current.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                current.author.ifBlank { stringResource(R.string.unknown_author) },
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { showTextSettings = true }, modifier = Modifier.size(40.dp)) {
                            Icon(Icons.Rounded.TextFields, stringResource(R.string.tts_text_settings_title), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(21.dp))
                        }
                        IconButton(onClick = { showPlaybackSettings = true }, modifier = Modifier.size(40.dp)) {
                            Icon(Icons.Rounded.Tune, stringResource(R.string.tts_settings_title), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(21.dp))
                        }
                    }
                }

                Box(Modifier.fillMaxWidth().weight(1f).background(pageBg)) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = settings.reader.margin.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        item(key = "text_heading") {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.RecordVoiceOver, null, tint = pageText.copy(alpha = 0.6f), modifier = Modifier.size(16.dp))
                                Text(
                                    stringResource(R.string.tts_text_title),
                                    style = MaterialTheme.typography.labelLarge, color = pageText.copy(alpha = 0.62f),
                                    modifier = Modifier.padding(start = 6.dp)
                                )
                                Spacer(Modifier.weight(1f))
                                Text(
                                    stringResource(R.string.tts_text_settings_title),
                                    style = MaterialTheme.typography.labelSmall, color = pageText.copy(alpha = 0.55f),
                                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { showTextSettings = true }.padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                            }
                        }
                        itemsIndexed(
                            paragraphs,
                            key = { index, paragraph -> "${paragraph.chapterIndex}_${paragraph.blockIndex}_$index" }
                        ) { index, paragraph ->
                            val isActive = active && tts.paragraphIndex == index
                            val style = ReaderTextStyles.styleFor(paragraph.type, settings, family, pageText, true, ttsHyphenationLocale)
                            Box(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                    .background(if (isActive) highlight else Color.Transparent)
                                    .then(if (isActive) Modifier.border(1.dp, activeBorder, RoundedCornerShape(14.dp)) else Modifier)
                                    .clickable { playFrom(index) }
                            ) {
                                if (settings.reader.textAlign == "justify") {
                                    val annotatedParagraph = remember(paragraph.text) { AnnotatedString(paragraph.text) }
                                    JustifiedTextBlock(
                                        annotated = annotatedParagraph, style = style,
                                        blockEnded = true, gapAfter = 0.dp,
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)
                                    )
                                } else {
                                    Text(
                                        paragraph.text, style = style, color = pageText,
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                        item(key = "text_end") { Spacer(Modifier.height(28.dp)) }
                    }
                }
                // Playback controls live at the bottom so they are reachable with one hand.
                Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
                    val leftHanded = settings.ttsHandedness == "left"
                    val chapterTitle = chapterForPages?.let(::readerChapterDisplayTitle)
                        ?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.tts_title)
                    val pageText = if (displayPageForTts != null && displayTotalForTts != null) {
                        stringResource(R.string.reader_page_of, displayPageForTts, displayTotalForTts.coerceAtLeast(1))
                    } else {
                        stringResource(R.string.tts_page_loading)
                    }
                    val progress = if (active) (tts.paragraphIndex + 1f) / total else 0f
                    Row(
                        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!leftHanded) {
                            TtsPlaybackProgress(
                                chapterTitle, progress, pageText, sleepRemaining,
                                Modifier.weight(1f).padding(end = 8.dp)
                            )
                        }
                        TtsTransportControls(
                            active = active, playing = isPlayingUi,
                            preparing = active && tts.isPreparing && !tts.isPlaying,
                            onPrev = { if (active) TtsService.command(context, TtsService.ACTION_PREV) },
                            onPlayPause = {
                                when {
                                    !active -> playFrom(savedStartIndex(current))
                                    tts.isPlaying || tts.isPreparing -> TtsService.command(context, TtsService.ACTION_PAUSE)
                                    tts.isPaused -> TtsService.command(context, TtsService.ACTION_RESUME)
                                    else -> playFrom(if (tts.paragraphIndex >= paragraphs.lastIndex) 0 else tts.paragraphIndex.coerceAtLeast(0))
                                }
                            },
                            onNext = { if (active) TtsService.command(context, TtsService.ACTION_NEXT) }
                        )
                        if (leftHanded) {
                            TtsPlaybackProgress(
                                chapterTitle, progress, pageText, sleepRemaining,
                                Modifier.weight(1f).padding(start = 8.dp)
                            )
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { stopNarration() },
                            enabled = active,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.tts_stop))
                        }
                    }
                    if (active && tts.error != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 8.dp)
                        ) {
                            Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(tts.error.orEmpty(), color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                TextButton(onClick = {
                                    if (tts.isPaused) TtsService.command(context, TtsService.ACTION_RESUME)
                                    else playFrom(tts.paragraphIndex.coerceIn(0, (paragraphs.size - 1).coerceAtLeast(0)))
                                }) { Text(stringResource(R.string.tts_resume)) }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPlaybackSettings) {
        ModalBottomSheet(onDismissRequest = { showPlaybackSettings = false }) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(stringResource(R.string.tts_settings_title), style = MaterialTheme.typography.headlineSmall)
                NestCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.RecordVoiceOver, null, tint = MaterialTheme.colorScheme.primary)
                            Text(stringResource(R.string.tts_voice), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 8.dp).weight(1f))
                            TextButton(onClick = { showVoices = true }, enabled = active) {
                                val voice = tts.voices.firstOrNull { it.name == (tts.selectedVoice ?: settings.ttsVoice) }
                                Text(voice?.let { "${it.locale} · ${it.name.take(16)}" } ?: stringResource(R.string.tts_choose_voice), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (tts.voices.isEmpty() && active) {
                            Text(stringResource(R.string.tts_voices_loading), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.GraphicEq, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                            Text(stringResource(R.string.tts_speed), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 8.dp).width(88.dp))
                            Slider(
                                value = speed, onValueChange = { speed = it },
                                onValueChangeFinished = {
                                    TtsService.setSpeed(context, speed)
                                    settingsVm.update { it.copy(ttsSpeed = speed) }
                                },
                                valueRange = 0.5f..2.5f, modifier = Modifier.weight(1f)
                            )
                            Text(String.format(Locale.US, "%.1f×", speed), style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(44.dp))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.GraphicEq, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                            Text(stringResource(R.string.tts_pitch), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 8.dp).width(88.dp))
                            Slider(
                                value = pitch, onValueChange = { pitch = it },
                                onValueChangeFinished = {
                                    TtsService.setPitch(context, pitch)
                                    settingsVm.update { it.copy(ttsPitch = pitch) }
                                },
                                valueRange = 0.5f..2f, modifier = Modifier.weight(1f)
                            )
                            Text(String.format(Locale.US, "%.2f", pitch), style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(44.dp))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Timer, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                            Text(
                                stringResource(R.string.tts_paragraph_pause),
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(start = 8.dp).width(112.dp)
                            )
                            Slider(
                                value = paragraphPauseMs.toFloat(),
                                onValueChange = { raw ->
                                    paragraphPauseMs = ((raw / 50f).roundToInt() * 50)
                                        .coerceIn(0, TtsService.MAX_PARAGRAPH_PAUSE_MS)
                                },
                                onValueChangeFinished = {
                                    TtsService.setParagraphPause(context, paragraphPauseMs)
                                    settingsVm.update { it.copy(ttsParagraphPauseMs = paragraphPauseMs) }
                                },
                                valueRange = 0f..TtsService.MAX_PARAGRAPH_PAUSE_MS.toFloat(),
                                steps = (TtsService.MAX_PARAGRAPH_PAUSE_MS / 50) - 1,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                stringResource(R.string.tts_paragraph_pause_value, paragraphPauseMs),
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.width(54.dp)
                            )
                        }
                    }
                }
                NestCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Tune, null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                stringResource(R.string.tts_handedness_title),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(start = 8.dp).weight(1f)
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 10.dp)
                        ) {
                            PillTag(
                                stringResource(R.string.tts_handedness_right),
                                selected = settings.ttsHandedness != "left",
                                onClick = { settingsVm.update { it.copy(ttsHandedness = "right") } }
                            )
                            PillTag(
                                stringResource(R.string.tts_handedness_left),
                                selected = settings.ttsHandedness == "left",
                                onClick = { settingsVm.update { it.copy(ttsHandedness = "left") } }
                            )
                        }
                        Text(
                            stringResource(R.string.tts_handedness_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
                NestCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Bedtime, null, tint = MaterialTheme.colorScheme.primary)
                            Text(stringResource(R.string.tts_sleep_timer), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 8.dp).weight(1f))
                            if (active && sleepRemaining != null) {
                                Text(
                                    stringResource(R.string.tts_sleep_remaining_time, sleepRemaining),
                                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 10.dp)) {
                            listOf(
                                0 to stringResource(R.string.tts_sleep_off),
                                5 to stringResource(R.string.tts_sleep_5),
                                10 to stringResource(R.string.tts_sleep_10),
                                15 to stringResource(R.string.tts_sleep_15),
                                30 to stringResource(R.string.tts_sleep_30),
                                60 to stringResource(R.string.tts_sleep_60)
                            ).forEach { (minutes, label) ->
                                PillTag(label, selected = selectedSleepMinutes == minutes, onClick = {
                                    TtsService.setSleep(context, minutes)
                                })
                            }
                            PillTag(
                                stringResource(R.string.tts_sleep_custom),
                                selected = selectedSleepMinutes > 0 && selectedSleepMinutes !in listOf(5, 10, 15, 30, 60),
                                onClick = { showCustomSleep = true }
                            )
                        }
                    }
                }
                Text(
                    stringResource(R.string.tts_background_note),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                OutlinedButton(
                    onClick = { showPlaybackSettings = false; onOpenReadingSettings() },
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)
                ) { Text(stringResource(R.string.reading_settings_title)) }
            }
        }
    }

    if (showTextSettings) {
        ModalBottomSheet(onDismissRequest = { showTextSettings = false }) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(stringResource(R.string.tts_text_settings_title), style = MaterialTheme.typography.headlineSmall)
                Text(
                    stringResource(R.string.onboarding_reading_text),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
                TtsSettingSlider(
                    label = stringResource(R.string.reading_font_size),
                    valueText = "${settings.reader.fontSize.roundToInt()} sp",
                    value = settings.reader.fontSize, range = 15f..28f
                ) { value -> settingsVm.updateReader { it.copy(fontSize = value) } }
                TtsSettingSlider(
                    label = stringResource(R.string.reading_line_height),
                    valueText = String.format(Locale.US, "%.2f", settings.reader.lineHeight),
                    value = settings.reader.lineHeight, range = 1.2f..2.2f
                ) { value -> settingsVm.updateReader { it.copy(lineHeight = value) } }
                TtsSettingSlider(
                    label = stringResource(R.string.reading_margin),
                    valueText = "${settings.reader.margin.roundToInt()} dp",
                    value = settings.reader.margin, range = 12f..40f
                ) { value -> settingsVm.updateReader { it.copy(margin = value) } }
                TtsSettingSlider(
                    label = stringResource(R.string.reading_paragraph_spacing),
                    valueText = "${settings.reader.paragraphSpacing.roundToInt()} sp",
                    value = settings.reader.paragraphSpacing, range = 0f..24f
                ) { value -> settingsVm.updateReader { it.copy(paragraphSpacing = value) } }
                OutlinedButton(
                    onClick = { showTextSettings = false; onOpenReadingSettings() },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp), shape = RoundedCornerShape(14.dp)
                ) { Text(stringResource(R.string.reading_settings_title)) }
            }
        }
    }

    if (showVoices) {
        val language = languageTag.lowercase(Locale.ROOT).take(2)
        val matchingVoices = remember(tts.voices, language) {
            val preferred = tts.voices.filter { it.locale.lowercase(Locale.ROOT).startsWith(language) }
            if (preferred.isNotEmpty()) preferred else tts.voices
        }
        AlertDialog(
            onDismissRequest = { showVoices = false },
            title = { Text(stringResource(R.string.tts_choose_voice)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (matchingVoices.isEmpty()) Text(stringResource(R.string.tts_no_voices), style = MaterialTheme.typography.bodyMedium)
                    matchingVoices.forEach { voice ->
                        val selected = voice.name == tts.selectedVoice
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                if (active) TtsService.setVoice(context, voice.name)
                                settingsVm.update { it.copy(ttsVoice = voice.name) }
                                showVoices = false
                            }.padding(vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(shape = CircleShape, color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.size(12.dp)) {}
                            Column(Modifier.padding(start = 10.dp)) {
                                Text(voice.locale, style = MaterialTheme.typography.bodyLarge)
                                Text(voice.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showVoices = false }) { Text(stringResource(R.string.close)) } }
        )
    }
    if (showCustomSleep) {
        AlertDialog(
            onDismissRequest = { showCustomSleep = false },
            title = { Text(stringResource(R.string.tts_sleep_custom)) },
            text = {
                OutlinedTextField(
                    value = customSleepText, onValueChange = { value -> customSleepText = value.filter { it.isDigit() }.take(3) },
                    label = { Text(stringResource(R.string.tts_sleep_minutes)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(14.dp)
                )
            },
            confirmButton = {
                Button(
                    enabled = customSleepText.toIntOrNull()?.let { it in 1..240 } == true,
                    onClick = {
                        val minutes = customSleepText.toIntOrNull()?.coerceIn(1, 240) ?: 15
                        TtsService.setSleep(context, minutes)
                        showCustomSleep = false
                    }
                ) { Text(stringResource(R.string.apply)) }
            },
            dismissButton = { TextButton(onClick = { showCustomSleep = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

@Composable
private fun TtsTransportControls(
    active: Boolean,
    playing: Boolean,
    preparing: Boolean,
    onPrev: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onPrev, enabled = active, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.tts_previous), modifier = Modifier.size(28.dp))
        }
        Surface(
            shape = CircleShape, color = MaterialTheme.colorScheme.primary,
            shadowElevation = 3.dp, modifier = Modifier.size(52.dp).clickable(onClick = onPlayPause)
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (preparing) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.5.dp, modifier = Modifier.size(23.dp))
                } else {
                    Icon(
                        if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        stringResource(if (playing) R.string.tts_pause else R.string.tts_resume),
                        tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(29.dp)
                    )
                }
            }
        }
        IconButton(onClick = onNext, enabled = active, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Rounded.SkipNext, stringResource(R.string.tts_next), modifier = Modifier.size(28.dp))
        }
    }
}

@Composable
private fun TtsPlaybackProgress(
    chapterTitle: String,
    progress: Float,
    pageText: String,
    sleepRemaining: String?,
    modifier: Modifier = Modifier
) {
    Column(modifier) {
        Text(
            chapterTitle, style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth().height(5.dp),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant
        )
        Text(
            pageText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        if (sleepRemaining != null) {
            Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.Bedtime, contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(12.dp)
                )
                Text(
                    stringResource(R.string.tts_sleep_remaining_time, sleepRemaining),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 4.dp), maxLines = 1
                )
            }
        }
    }
}

private fun formatSleepRemaining(sleepAt: Long?, now: Long): String? {
    if (sleepAt == null) return null
    val totalSeconds = ((sleepAt - now).coerceAtLeast(0L) + 999L) / 1000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return String.format(Locale.US, "%02d:%02d", minutes, seconds)
}

@Composable
private fun TtsSettingSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column(Modifier.padding(top = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(valueText, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange, valueRange = range,
            modifier = Modifier.fillMaxWidth().height(34.dp)
        )
    }
}

private data class TtsPageLocation(
    val chapterIndex: Int,
    val pageCount: Int,
    val pageByBlock: Map<Int, Int>
)

private suspend fun ttsChapterImageDimensions(chapter: ChapterEntity, mediaDir: File): Map<String, ImageDimensions> =
    withContext(Dispatchers.IO) {
        ReaderBlockCache.blocks(chapter)
            .filter { it.type == BlockType.IMAGE }
            .mapNotNull { it.mediaKey }.distinct()
            .associateWith { File(mediaDir, it) }.filterValues { it.exists() }
            .mapValues { (_, file) ->
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, opts)
                ImageDimensions(opts.outWidth, opts.outHeight)
            }.filterValues { it.width > 0 && it.height > 0 }
    }

/** Keeps the last two prepared TTS paragraph lists so reopening the narration screen is instant. */
private object TtsParagraphCache {
    private val cache = object : LinkedHashMap<String, List<TtsParagraph>>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<TtsParagraph>>?): Boolean = size > 2
    }
    @Synchronized fun get(key: String): List<TtsParagraph>? = cache[key]
    @Synchronized fun put(key: String, value: List<TtsParagraph>) { cache[key] = value }
}
