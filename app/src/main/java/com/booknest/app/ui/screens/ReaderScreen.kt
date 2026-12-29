package com.booknest.app.ui.screens

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.BitmapFactory
import android.os.BatteryManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.booknest.app.R
import com.booknest.app.data.JsonCodec
import com.booknest.app.data.local.ChapterEntity
import com.booknest.app.domain.model.PageTurnMode
import com.booknest.app.domain.model.ReaderAnchor
import com.booknest.app.domain.model.builtInPageThemes
import com.booknest.app.domain.model.contrastAdjustedText
import com.booknest.app.domain.model.parseHexColor
import com.booknest.app.domain.model.resolvePageTheme
import com.booknest.app.tts.TtsController
import com.booknest.app.tts.TtsService
import com.booknest.app.ui.components.EmptyState
import com.booknest.app.ui.components.PillTag
import com.booknest.app.ui.reader.BookmarksSheet
import com.booknest.app.ui.reader.ImageDimensions
import com.booknest.app.ui.reader.PageItem
import com.booknest.app.ui.reader.PagedReaderBody
import com.booknest.app.ui.reader.PdfReaderBody
import com.booknest.app.ui.reader.ReaderPage
import com.booknest.app.ui.reader.ReaderPageCache
import com.booknest.app.ui.reader.ReaderProgressTick
import com.booknest.app.ui.reader.ReaderPaginator
import com.booknest.app.ui.reader.LocalReaderTtsTapOverride
import com.booknest.app.ui.reader.LocalReaderBrightnessGesture
import com.booknest.app.ui.reader.ReaderLocation
import com.booknest.app.ui.reader.ReaderMoreSheet
import com.booknest.app.ui.reader.ReaderNavigationRequests
import com.booknest.app.ui.reader.ReaderBlockCache
import com.booknest.app.ui.reader.ReaderCountScanDispatcher
import com.booknest.app.ui.reader.ReaderPageCountStore
import com.booknest.app.ui.reader.ReaderSearchDialog
import com.booknest.app.ui.reader.ReaderSeek
import com.booknest.app.ui.reader.ReaderSelectionDialog
import com.booknest.app.ui.reader.ReaderViewport
import com.booknest.app.ui.reader.TocSheet
import com.booknest.app.ui.reader.buildPdfProgressTicks
import com.booknest.app.ui.reader.buildReaderProgressTicks
import com.booknest.app.ui.reader.chapterSubheadingTickPositions
import com.booknest.app.ui.reader.chapterSubheadings
import com.booknest.app.ui.reader.findExactPageForAnchor
import com.booknest.app.ui.reader.readerHyphenationLocale
import com.booknest.app.ui.reader.readerLayoutSignature
import com.booknest.app.ui.reader.readerFontFamily
import com.booknest.app.ui.reader.readerChapterDisplayTitle
import com.booknest.app.ui.reader.readerPageCacheKey
import com.booknest.app.ui.reader.readerProgressAtChapterStart
import com.booknest.app.ui.reader.readerProgressChapters
import com.booknest.app.ui.reader.readerProgressForPage
import com.booknest.app.ui.reader.remapSubchapterTicksToProgressScale
import com.booknest.app.ui.theme.Gold
import com.booknest.app.ui.viewmodel.ReaderViewModel
import com.booknest.app.ui.viewmodel.SettingsViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class ReaderSheet { TOC, BOOKMARKS, MORE }

@Composable
fun ReaderScreen(
    bookId: String,
    settingsVm: SettingsViewModel,
    onBack: () -> Unit,
    onOpenTts: (String, ReaderAnchor?) -> Unit,
    onOpenReadingSettings: () -> Unit,
    readerVm: ReaderViewModel = hiltViewModel()
) {
    val book by readerVm.book.collectAsStateWithLifecycle()
    val chapters by readerVm.chapters.collectAsStateWithLifecycle()
    val chaptersLoaded by readerVm.chaptersLoaded.collectAsStateWithLifecycle()
    val bookmarks by readerVm.bookmarks.collectAsStateWithLifecycle()
    val annotations by readerVm.annotations.collectAsStateWithLifecycle()
    val settings by readerVm.settings.collectAsStateWithLifecycle()
    val ttsState by TtsController.state.collectAsStateWithLifecycle()
    val pendingReaderSeek by ReaderNavigationRequests.pending.collectAsStateWithLifecycle()
    val pageCountTables by ReaderPageCountStore.counts.collectAsStateWithLifecycle()
    val headingTickTables by ReaderPageCountStore.headingTicks.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var location by remember(bookId) { mutableStateOf(ReaderLocation()) }
    var locationInitialized by remember(bookId) { mutableStateOf(false) }
    var readerPositionReady by remember(bookId) { mutableStateOf(false) }
    var pageCount by remember(bookId) { mutableIntStateOf(0) }
    var currentChapterIndex by remember(bookId) { mutableIntStateOf(-1) }
    var windowBaseChapterIndex by remember(bookId) { mutableIntStateOf(-1) }
    var windowFirstChapterIndex by remember(bookId) { mutableIntStateOf(-1) }
    var chapterPageRanges by remember(bookId) { mutableStateOf<Map<Int, IntRange>>(emptyMap()) }
    var chapterInitialAnchor by remember(bookId) { mutableStateOf<ReaderAnchor?>(null) }
    var controlsVisible by rememberSaveable(bookId) { mutableStateOf(true) }
    var sheet by remember { mutableStateOf<ReaderSheet?>(null) }
    var showSearch by remember { mutableStateOf(false) }
    var showSelection by remember { mutableStateOf(false) }
    var seekTarget by remember { mutableStateOf<ReaderSeek?>(null) }
    var sliderValue by remember { mutableStateOf<Float?>(null) }
    var startPromptSeen by rememberSaveable(bookId) { mutableStateOf(false) }
    var finishPromptSeen by rememberSaveable(bookId) { mutableStateOf(false) }
    var reachedEnd by remember(bookId) { mutableStateOf(false) }
    val batteryLevel = rememberBatteryLevel()
    val now by produceState(initialValue = LocalTime.now()) {
        while (true) {
            delay(30_000)
            value = LocalTime.now()
        }
    }
    val clock = remember { DateTimeFormatter.ofPattern("HH:mm") }.format(now)
    val orderedChapters = remember(chapters) { chapters.sortedBy { it.chapterIndex } }
    val isPdf = book?.format == "PDF"
    val nightActive = settings.nightMode || (settings.nightScheduleEnabled && isNightMinute(now.hour * 60 + now.minute, settings.nightStartMinute, settings.nightEndMinute))

    // Reader pages are paginated one chapter at a time. Opening a book no longer measures
    // the entire book on the main thread (which caused long startup and an ANR for large
    // books); only the current chapter is laid out and the rest is prepared when needed.
    // When a target chapter belongs to the pages currently loaded in the pager window
    // (current chapter and prefetched following chapters), simply seek inside that pager.
    // This makes swipes across chapter boundaries ordinary page turns. Only a jump outside
    // the window resets the window and starts a new pagination pass.
    fun resetWindow(anchor: ReaderAnchor) {
        val targetChapter = chapters.firstOrNull { it.chapterIndex == anchor.chapterIndex } ?: return
        chapterPageRanges = emptyMap()
        windowBaseChapterIndex = anchor.chapterIndex
        windowFirstChapterIndex = anchor.chapterIndex
        currentChapterIndex = anchor.chapterIndex
        chapterInitialAnchor = anchor
        pageCount = 0
        seekTarget = null
        sliderValue = null
        location = location.copy(
            pageIndex = 0, totalPages = 0, anchor = anchor,
            progress = readerProgressAtChapterStart(orderedChapters, anchor.chapterIndex),
            chapterTitle = readerChapterDisplayTitle(targetChapter), excerpt = ""
        )
    }

    fun seekToAnchor(anchor: ReaderAnchor) {
        if (isPdf) {
            seekTarget = ReaderSeek(anchor = anchor)
            return
        }
        if (chapters.none { it.chapterIndex == anchor.chapterIndex }) return
        val range = chapterPageRanges[anchor.chapterIndex]
        if (range != null) {
            seekTarget = if (anchor.blockIndex == Int.MAX_VALUE) {
                ReaderSeek(page = range.last)
            } else {
                ReaderSeek(anchor = anchor)
            }
            return
        }
        resetWindow(anchor)
    }

    LaunchedEffect(book?.id, chaptersLoaded) {
        val current = book
        if (current != null && chaptersLoaded && !locationInitialized) {
            val ordered = chapters.sortedBy { it.chapterIndex }
            val startChapter = ordered.firstOrNull { it.chapterIndex == current.currentChapter }?.chapterIndex
                ?: ordered.firstOrNull()?.chapterIndex ?: current.currentChapter.coerceAtLeast(0)
            val anchor = if (startChapter == current.currentChapter) {
                ReaderAnchor(startChapter, current.currentBlock, current.currentChar)
            } else {
                ReaderAnchor(startChapter, 0, 0)
            }
            windowBaseChapterIndex = startChapter
            windowFirstChapterIndex = startChapter
            chapterPageRanges = emptyMap()
            currentChapterIndex = startChapter
            chapterInitialAnchor = anchor
            location = ReaderLocation(
                pageIndex = if (isPdf) startChapter.coerceAtLeast(0) else 0,
                totalPages = 0,
                anchor = anchor,
                progress = current.progress,
                chapterTitle = ordered.firstOrNull { it.chapterIndex == startChapter }
                    ?.let(::readerChapterDisplayTitle).orEmpty(),
                excerpt = ""
            )
            locationInitialized = true
        }
    }
    LaunchedEffect(pendingReaderSeek, chaptersLoaded) {
        val request = pendingReaderSeek
        if (request != null && request.bookId == bookId && chaptersLoaded) {
            seekToAnchor(request.anchor)
            ReaderNavigationRequests.consume(request)
        }
    }
    val window = (view.context as? Activity)?.window
    val originalWindowBrightness = remember(window) {
        window?.attributes?.screenBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    }
    var readerWindowBrightness by remember(window) { mutableStateOf<Float?>(null) }
    var brightnessIndicator by remember(window) { mutableStateOf<Float?>(null) }
    var brightnessIndicatorSeq by remember(window) { mutableIntStateOf(0) }
    val latestReaderWindowBrightness by rememberUpdatedState(readerWindowBrightness)

    fun applyReaderWindowBrightness(value: Float) {
        val w = window ?: return
        val attrs = w.attributes
        attrs.screenBrightness = value
        w.attributes = attrs
    }
    fun restoreOriginalWindowBrightness() {
        applyReaderWindowBrightness(originalWindowBrightness)
    }
    fun systemBrightnessFraction(): Float {
        val override = window?.attributes?.screenBrightness ?: -1f
        if (override >= 0f) return override
        return runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
        }.getOrDefault(0.5f).coerceIn(0.02f, 1f)
    }
    fun adjustReaderBrightness(delta: Float) {
        if (window == null) return
        val current = readerWindowBrightness ?: systemBrightnessFraction()
        val next = (current + delta).coerceIn(0.02f, 1f)
        readerWindowBrightness = next
        applyReaderWindowBrightness(next)
        brightnessIndicator = next
        brightnessIndicatorSeq++
    }
    LaunchedEffect(brightnessIndicatorSeq) {
        if (brightnessIndicatorSeq > 0) {
            delay(900)
            brightnessIndicator = null
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    readerVm.startSession()
                    latestReaderWindowBrightness?.let { applyReaderWindowBrightness(it) }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    readerVm.pauseSession()
                    restoreOriginalWindowBrightness()
                    brightnessIndicator = null
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) readerVm.startSession()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            readerVm.pauseSession()
            restoreOriginalWindowBrightness()
        }
    }
    DisposableEffect(view, settings.reader.keepScreenOn) {
        view.keepScreenOn = settings.reader.keepScreenOn
        onDispose { view.keepScreenOn = false }
    }
    LaunchedEffect(ttsState.bookId, ttsState.isPlaying, ttsState.isPaused, ttsState.chapterIndex, ttsState.blockIndex) {
        // Follow the narration also while it is paused: after moving to another paragraph in
        // the TTS screen and returning to the reader (with Back or after narration stops),
        // the page containing the current narration paragraph must be shown.
        if (ttsState.bookId == bookId && (ttsState.isPlaying || ttsState.isPreparing || ttsState.isPaused) && !isPdf) {
            val anchor = location.anchor
            if (anchor.chapterIndex != ttsState.chapterIndex || anchor.blockIndex != ttsState.blockIndex) {
                seekToAnchor(ReaderAnchor(ttsState.chapterIndex, ttsState.blockIndex, 0))
            }
        }
    }

    val preset = if (nightActive) builtInPageThemes.first { it.id == "night" } else resolvePageTheme(settings)
    val background = parseHexColor(preset.background, Color(0xFFF7F0E4))
    val textColor = contrastAdjustedText(parseHexColor(preset.foreground, Color(0xFF352820)), background, settings.reader.contrast)
    val family = readerFontFamily(settings)
    val hyphenationLocale = remember(book?.language, settings.language) {
        readerHyphenationLocale(settings, book?.language)
    }
    val layoutSignature = readerLayoutSignature(
        bookId, settings, family, ReaderViewport.contentWidthPx, ReaderViewport.contentHeightPx
    )
    val wholeCounts = pageCountTables[layoutSignature].orEmpty()
    val headingTicksForLayout = headingTickTables[layoutSignature].orEmpty()
    val progressChapters = remember(orderedChapters) { readerProgressChapters(orderedChapters) }
    val progressSubchapterPositions = remember(orderedChapters, headingTicksForLayout) {
        remapSubchapterTicksToProgressScale(orderedChapters, headingTicksForLayout)
    }
    val progressTicks = remember(
        progressChapters.size, progressSubchapterPositions, isPdf, pageCount
    ) {
        if (isPdf) {
            buildPdfProgressTicks(pageCount.takeIf { it > 0 } ?: orderedChapters.size)
        } else {
            buildReaderProgressTicks(
                chapterCount = progressChapters.size,
                subchapterPositions = progressSubchapterPositions
            )
        }
    }
    val readingChapterPosition = orderedChapters.indexOfFirst { it.chapterIndex == location.anchor.chapterIndex }
    val countsBeforeReadingKnown = !isPdf && readingChapterPosition >= 0 &&
        orderedChapters.take(readingChapterPosition).all { wholeCounts[it.chapterIndex] != null }
    val allCountsKnown = !isPdf && orderedChapters.isNotEmpty() &&
        orderedChapters.all { wholeCounts[it.chapterIndex] != null }
    val wholePageNumber = when {
        isPdf -> location.pageIndex + 1
        countsBeforeReadingKnown -> orderedChapters.take(readingChapterPosition).sumOf { wholeCounts[it.chapterIndex] ?: 0 } + location.pageIndex + 1
        else -> null
    }
    val wholePageTotal = when {
        isPdf -> pageCount
        allCountsKnown -> orderedChapters.sumOf { wholeCounts[it.chapterIndex] ?: 0 }
        else -> null
    }
    val pageNumberForDisplay = if (wholePageNumber != null && wholePageTotal != null && wholePageTotal > 0) wholePageNumber else null
    val pageTotalForDisplay = if (wholePageNumber != null && wholePageTotal != null && wholePageTotal > 0) wholePageTotal else null

    // Pagination and the background page counter finish after the first onLocation. Recompute
    // the current progress once the full chapter count arrives, so a cold open does not stay
    // at a partial chapter fraction or at the chapter start for a one-page chapter.
    LaunchedEffect(
        wholeCounts, location.anchor, location.pageIndex, location.totalPages,
        orderedChapters, isPdf, locationInitialized
    ) {
        if (isPdf || !locationInitialized || location.totalPages <= 0) return@LaunchedEffect
        val chapterTotal = wholeCounts[location.anchor.chapterIndex] ?: return@LaunchedEffect
        val recomputed = readerProgressForPage(
            chapters = orderedChapters,
            chapterIndex = location.anchor.chapterIndex,
            pageIndex = location.pageIndex,
            totalPages = chapterTotal
        )
        if (abs(recomputed - location.progress) < 0.0001f) return@LaunchedEffect
        val chapterPosition = orderedChapters.indexOfFirst { it.chapterIndex == location.anchor.chapterIndex }
        val beforeKnown = chapterPosition >= 0 &&
            orderedChapters.take(chapterPosition).all { wholeCounts[it.chapterIndex] != null }
        val pageNumber = if (beforeKnown) {
            orderedChapters.take(chapterPosition).sumOf { wholeCounts[it.chapterIndex] ?: 0 } +
                location.pageIndex + 1
        } else null
        val totalPages = if (allCountsKnown) {
            orderedChapters.sumOf { wholeCounts[it.chapterIndex] ?: 0 }
        } else null
        location = location.copy(progress = recomputed)
        readerVm.savePosition(location.anchor, recomputed, pageNumber, totalPages)
    }

    SideEffect {
        val window = (view.context as? Activity)?.window
        if (window != null) {
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = background.luminance() > 0.45f
        }
    }
    val appDark = when (settings.themeMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    DisposableEffect(view, appDark) {
        onDispose {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !appDark
            }
        }
    }

    fun onLocation(newLocation: ReaderLocation) {
        if (newLocation.totalPages <= 0) return
        val adjusted = if (isPdf) newLocation else {
            // Use the fully counted chapter length, not the number of pages emitted so far
            // by the streaming paginator. Until that count is known (0), the progress stays
            // at the chapter start and is refreshed when the background count arrives.
            val countedPages = wholeCounts[newLocation.anchor.chapterIndex] ?: 0
            newLocation.copy(
                progress = readerProgressForPage(
                    chapters = orderedChapters,
                    chapterIndex = newLocation.anchor.chapterIndex,
                    pageIndex = newLocation.pageIndex,
                    totalPages = countedPages
                )
            )
        }
        location = adjusted
        pageCount = adjusted.totalPages
        // Track the chapter actually being read. This is deliberately separate from
        // windowBaseChapterIndex: when the reader swipes into a prefetched chapter we keep the
        // same pager pages list and do not rebuild it (no flash, no spinner, real page curl).
        if (adjusted.anchor.chapterIndex != currentChapterIndex) {
            currentChapterIndex = adjusted.anchor.chapterIndex
        }
        chapterInitialAnchor = null
        // Controls are an overlay: a fully opaque top bar used to hide the first lines of
        // the new page (a one-line final page could look completely blank). Whenever the
        // page or chapter changes, hide the controls so the new text is visible at once;
        // a central tap brings them back.
        controlsVisible = false
        val historyPosition = orderedChapters.indexOfFirst { it.chapterIndex == adjusted.anchor.chapterIndex }
        val historyBeforeKnown = historyPosition >= 0 &&
            orderedChapters.take(historyPosition).all { wholeCounts[it.chapterIndex] != null }
        val historyPage = when {
            isPdf -> adjusted.pageIndex + 1
            historyBeforeKnown -> orderedChapters.take(historyPosition).sumOf { wholeCounts[it.chapterIndex] ?: 0 } + adjusted.pageIndex + 1
            else -> null
        }
        val historyTotal = when {
            isPdf -> adjusted.totalPages
            allCountsKnown -> orderedChapters.sumOf { wholeCounts[it.chapterIndex] ?: 0 }
            else -> null
        }
        readerVm.savePosition(adjusted.anchor, adjusted.progress, historyPage, historyTotal)
        readerVm.noteActivity()
    }

    fun updateSliderValue(value: Float) {
        if (orderedChapters.size > 1 || pageCount > 1) {
            sliderValue = value
            readerVm.noteActivity()
        }
    }

    fun finishSliderSeek() {
        val current = sliderValue
        if (current == null) return
        sliderValue = null
        if (isPdf) {
            val target = (current * (pageCount - 1).coerceAtLeast(0)).roundToInt()
                .coerceIn(0, (pageCount - 1).coerceAtLeast(0))
            if (target != location.pageIndex) seekTarget = ReaderSeek(page = target)
        } else if (orderedChapters.isNotEmpty()) {
            if (current >= 0.995f) {
                val last = orderedChapters.last()
                seekToAnchor(ReaderAnchor(last.chapterIndex, Int.MAX_VALUE, Int.MAX_VALUE))
            } else {
                val scaleChapters = readerProgressChapters(orderedChapters)
                if (scaleChapters.isEmpty()) return
                val scaled = current.coerceIn(0f, 1f) * scaleChapters.size
                val chapterPosition = scaled.toInt().coerceIn(0, scaleChapters.lastIndex)
                val targetChapter = scaleChapters[chapterPosition]
                if (targetChapter.chapterIndex == currentChapterIndex) {
                    val fractionWithin = (scaled - chapterPosition).coerceIn(0f, 1f)
                    val targetPage = (fractionWithin * (pageCount - 1).coerceAtLeast(0))
                        .roundToInt().coerceIn(0, (pageCount - 1).coerceAtLeast(0))
                    if (targetPage != location.pageIndex) seekTarget = ReaderSeek(page = targetPage)
                } else {
                    seekToAnchor(ReaderAnchor(targetChapter.chapterIndex, 0, 0))
                }
            }
        }
    }

    fun openTtsFromReader() {
        val state = TtsController.state.value
        val activeSession = state.bookId == bookId &&
            (state.isPlaying || state.isPreparing || state.isPaused)
        if (activeSession) {
            // Keep the existing narration running uninterrupted. TtsScreen with a null
            // anchor attaches to the live session instead of restarting from the page.
            onOpenTts(bookId, null)
        } else {
            onOpenTts(bookId, location.anchor)
        }
    }

    Box(Modifier.fillMaxSize().background(background)) {
        val ttsTapOverride: (() -> Unit)? = if (!isPdf) {
            val state = TtsController.state.value
            if (state.bookId == bookId && (state.isPlaying || state.isPreparing || state.isPaused)) {
                { openTtsFromReader() }
            } else null
        } else null
        CompositionLocalProvider(
            LocalReaderTtsTapOverride provides ttsTapOverride,
            LocalReaderBrightnessGesture provides { delta -> adjustReaderBrightness(delta) }
        ) {
        when {
            book == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            !chaptersLoaded || !locationInitialized -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = textColor) }
            isPdf -> Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(top = ReaderTopEdgeHeight, bottom = ReaderBottomEdgeHeight)) {
                PdfReaderBody(
                    filePath = book!!.filePath, chapters = chapters, settings = settings,
                    initialAnchor = location.anchor, seekTarget = seekTarget,
                    onSeekHandled = { seekTarget = null }, onLocationChanged = ::onLocation,
                    onToggleControls = { controlsVisible = !controlsVisible }, onActivity = readerVm::noteActivity,
                    onEndReached = { reachedEnd = true }
                )
            }
            else -> BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(top = ReaderTopEdgeHeight, bottom = ReaderBottomEdgeHeight)) {
                val chapter = orderedChapters.firstOrNull { it.chapterIndex == windowBaseChapterIndex }
                if (chapter == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = textColor) }
                    return@BoxWithConstraints
                }
                val density = LocalDensity.current
                val marginPx = with(density) { settings.reader.margin.dp.roundToPx() }
                val verticalPaddingPx = with(density) { 16.dp.roundToPx() }
                val contentWidth = (constraints.maxWidth - marginPx * 2).coerceAtLeast(80)
                val contentHeight = (constraints.maxHeight - verticalPaddingPx).coerceAtLeast(80)
                SideEffect {
                    ReaderViewport.contentWidthPx = contentWidth
                    ReaderViewport.contentHeightPx = contentHeight
                }
                val countLayoutSignature = remember(bookId, settings.reader, settings.customFonts, family, contentWidth, contentHeight) {
                    readerLayoutSignature(bookId, settings, family, contentWidth, contentHeight)
                }
                val measurer = rememberTextMeasurer(cacheSize = 28)
                val scanMeasurer = rememberTextMeasurer(cacheSize = 8)
                val mediaDir = remember(bookId) { File(context.filesDir, "media/$bookId") }
                val imageDims = remember(chapter, mediaDir) {
                    ReaderBlockCache.blocks(chapter)
                        .filter { it.type == com.booknest.formats.BlockType.IMAGE }
                        .mapNotNull { it.mediaKey }.distinct()
                        .associateWith { File(mediaDir, it) }.filterValues { it.exists() }
                        .mapValues { (_, file) -> decodeImageDimensions(file) }
                        .filterValues { it.width > 0 && it.height > 0 }
                }
                // A font/margin/size/orientation change invalidates the loaded pages. Restart
                // the window at the chapter the user is actually reading, not at the older
                // first chapter of the window.
                LaunchedEffect(settings.reader, settings.customFonts, family, contentWidth, contentHeight) {
                    if (locationInitialized && currentChapterIndex >= 0 && windowBaseChapterIndex != currentChapterIndex) {
                        chapterPageRanges = emptyMap()
                        windowBaseChapterIndex = currentChapterIndex
                        windowFirstChapterIndex = currentChapterIndex
                        chapterInitialAnchor = location.anchor
                        pageCount = 0
                        seekTarget = null
                        sliderValue = null
                    }
                }
                val paginationKey = arrayOf<Any>(
                    chapter, settings.reader, settings.customFonts, family,
                    contentWidth, contentHeight, imageDims, hyphenationLocale ?: ""
                )
                val paginationStartAnchor = remember(*paginationKey) { chapterInitialAnchor ?: location.anchor }
                val pageCacheKey = remember(chapter, countLayoutSignature, imageDims, hyphenationLocale) {
                    readerPageCacheKey(countLayoutSignature, chapter, imageDims, hyphenationLocale)
                }
                val cachedPages = remember(pageCacheKey) { ReaderPageCache.get(pageCacheKey) }
                val pages = remember(*paginationKey) {
                    mutableStateListOf<ReaderPage>().apply { cachedPages?.let { addAll(it) } }
                }
                var paginationDone by remember(*paginationKey) { mutableStateOf(cachedPages != null) }
                LaunchedEffect(*paginationKey) {
                    val cached = ReaderPageCache.load(pageCacheKey)
                    if (cached != null) {
                        pages.clear()
                        pages.addAll(cached)
                        chapterPageRanges = emptyMap()
                        paginationDone = true
                        ReaderPageCountStore.put(countLayoutSignature, chapter.chapterIndex, cached.size)
                        Log.d("BookNestPerf", "chapter ${chapter.chapterIndex}: restored ${cached.size} pages from cache")
                        return@LaunchedEffect
                    }
                    pages.clear()
                    chapterPageRanges = emptyMap()
                    paginationDone = false
                    val startedAt = SystemClock.uptimeMillis()
                    var firstLogged = false
                    ReaderPaginator(measurer, density).paginate(
                        chapters = listOf(chapter), settings = settings, family = family,
                        textColor = textColor, widthPx = contentWidth, heightPx = contentHeight,
                        images = imageDims, hyphenationLocale = hyphenationLocale
                    ) { page ->
                        pages += page
                        if (!firstLogged) {
                            firstLogged = true
                            Log.d("BookNestPerf", "chapter ${chapter.chapterIndex}: first page emitted in ${SystemClock.uptimeMillis() - startedAt} ms")
                        }
                    }
                    ReaderPageCountStore.put(countLayoutSignature, chapter.chapterIndex, pages.size)
                    withContext(Dispatchers.IO) { ReaderPageCache.put(pageCacheKey, pages.toList()) }
                    paginationDone = true
                    Log.d("BookNestPerf", "chapter ${chapter.chapterIndex}: paginated ${pages.size} pages in ${SystemClock.uptimeMillis() - startedAt} ms")
                }
                // Keep one following chapter ready. It is appended to the SAME pager list, so
                // a swipe / scroll simply crosses into the next chapter with the normal page
                // animation: no reset, no loading screen, and it works in every page-turn mode.
                // Only one chapter ahead is held; after the user crosses the boundary the next
                // one is prepared on demand.
                LaunchedEffect(
                    chapter, settings.reader, settings.customFonts, family,
                    contentWidth, contentHeight, paginationDone, currentChapterIndex
                ) {
                    if (!paginationDone || pages.isEmpty()) return@LaunchedEffect
                    val readingPosition = orderedChapters.indexOfFirst { it.chapterIndex == currentChapterIndex }
                    val lastLoadedPosition = orderedChapters.indexOfFirst { it.chapterIndex == pages.last().chapterIndex }
                    Log.d("BookNestPerf", "prefetch check reading=$readingPosition lastLoaded=$lastLoadedPosition pages=${pages.size}")
                    if (readingPosition < 0 || lastLoadedPosition < 0 || lastLoadedPosition > readingPosition) return@LaunchedEffect
                    val nextChapter = orderedChapters.getOrNull(lastLoadedPosition + 1) ?: return@LaunchedEffect
                    val nextDims = chapterImageDimensions(nextChapter, mediaDir)
                    val nextCacheKey = readerPageCacheKey(countLayoutSignature, nextChapter, nextDims, hyphenationLocale)
                    val appended = mutableListOf<ReaderPage>()
                    val cachedNext = ReaderPageCache.load(nextCacheKey)
                    if (cachedNext != null) {
                        appended.addAll(cachedNext)
                        Log.d("BookNestPerf", "prefetch chapter ${nextChapter.chapterIndex}: ${appended.size} pages from cache")
                    } else {
                        ReaderPaginator(measurer, density).paginate(
                            chapters = listOf(nextChapter), settings = settings, family = family,
                            textColor = textColor, widthPx = contentWidth, heightPx = contentHeight,
                            images = nextDims, hyphenationLocale = hyphenationLocale
                        ) { appended += it }
                        withContext(Dispatchers.IO) { ReaderPageCache.put(nextCacheKey, appended) }
                        Log.d("BookNestPerf", "prefetch chapter ${nextChapter.chapterIndex}: ${appended.size} pages")
                    }
                    if (appended.isNotEmpty()) {
                        ReaderPageCountStore.put(countLayoutSignature, nextChapter.chapterIndex, appended.size)
                        pages.addAll(appended)
                    }
                }
                // Prefetch the chapter BEFORE the loaded window as well. When it is ready it
                // is prepended to the same pager list and the current page is restored by
                // anchor, so a right swipe from the first page continues seamlessly into the
                // previous chapter's last page — no window reset and no loading screen.
                LaunchedEffect(
                    chapter, settings.reader, settings.customFonts, family,
                    contentWidth, contentHeight, paginationDone, currentChapterIndex, windowFirstChapterIndex
                ) {
                    if (!paginationDone || pages.isEmpty()) return@LaunchedEffect
                    val readingPosition = orderedChapters.indexOfFirst { it.chapterIndex == currentChapterIndex }
                    val firstLoadedPosition = orderedChapters.indexOfFirst { it.chapterIndex == pages.first().chapterIndex }
                    if (readingPosition < 0 || firstLoadedPosition <= 0 || readingPosition != firstLoadedPosition) {
                        return@LaunchedEffect
                    }
                    val previousChapter = orderedChapters.getOrNull(firstLoadedPosition - 1) ?: return@LaunchedEffect
                    val previousDims = chapterImageDimensions(previousChapter, mediaDir)
                    val previousCacheKey = readerPageCacheKey(countLayoutSignature, previousChapter, previousDims, hyphenationLocale)
                    val prepended = mutableListOf<ReaderPage>()
                    val cachedPrevious = ReaderPageCache.load(previousCacheKey)
                    if (cachedPrevious != null) {
                        prepended.addAll(cachedPrevious)
                        Log.d("BookNestPerf", "prefetch previous chapter ${previousChapter.chapterIndex}: ${prepended.size} pages from cache")
                    } else {
                        ReaderPaginator(measurer, density).paginate(
                            chapters = listOf(previousChapter), settings = settings, family = family,
                            textColor = textColor, widthPx = contentWidth, heightPx = contentHeight,
                            images = previousDims, hyphenationLocale = hyphenationLocale
                        ) { prepended += it }
                        withContext(Dispatchers.IO) { ReaderPageCache.put(previousCacheKey, prepended) }
                    }
                    if (prepended.isNotEmpty()) {
                        Log.d("BookNestPerf", "prefetch previous chapter ${previousChapter.chapterIndex}: ${prepended.size} pages")
                        ReaderPageCountStore.put(countLayoutSignature, previousChapter.chapterIndex, prepended.size)
                        pages.addAll(0, prepended)
                        windowFirstChapterIndex = previousChapter.chapterIndex
                        seekTarget = ReaderSeek(anchor = location.anchor)
                    }
                }
                // Fill in page counts and subchapter tick positions for all remaining chapters
                // in the background so the reader (and the TTS screen) can show numbering for
                // the WHOLE book and a tick for every chapter/subchapter. Each chapter is
                // paginated with exactly the same geometry/typography as the visible pages.
                LaunchedEffect(countLayoutSignature, chapters, paginationDone) {
                    if (!paginationDone || chapters.isEmpty()) return@LaunchedEffect
                    for ((chapterPosition, ch) in orderedChapters.withIndex()) {
                        val knownCounts = ReaderPageCountStore.counts.value[countLayoutSignature].orEmpty()
                        val knownTicks = ReaderPageCountStore.headingTicks.value[countLayoutSignature].orEmpty()
                        if (knownCounts.containsKey(ch.chapterIndex) && knownTicks.containsKey(ch.chapterIndex)) continue
                        val dims = chapterImageDimensions(ch, mediaDir)
                        var count = 0
                        val subheadingBlocks = withContext(Dispatchers.Default) {
                            chapterSubheadings(ch).map { it.blockIndex }.toSet()
                        }
                        val headingPages = mutableMapOf<Int, Int>()
                        ReaderPaginator(scanMeasurer, density).paginate(
                            chapters = listOf(ch), settings = settings, family = family,
                            textColor = textColor, widthPx = contentWidth, heightPx = contentHeight,
                            images = dims, hyphenationLocale = hyphenationLocale,
                            dispatcher = ReaderCountScanDispatcher
                        ) { page ->
                            if (subheadingBlocks.isNotEmpty()) {
                                page.items.forEach { item ->
                                    if (item.blockIndex in subheadingBlocks) {
                                        headingPages.putIfAbsent(item.blockIndex, count)
                                    }
                                }
                            }
                            count++
                        }
                        ReaderPageCountStore.put(countLayoutSignature, ch.chapterIndex, count)
                        ReaderPageCountStore.putHeadingTicks(
                            countLayoutSignature,
                            ch.chapterIndex,
                            chapterSubheadingTickPositions(
                                chapterPosition = chapterPosition,
                                chapterCount = orderedChapters.size,
                                chapterPageCount = count,
                                headingPageIndexes = headingPages.values
                            )
                        )
                    }
                }
                val mediaFiles = pages.flatMap { page ->
                    page.items.mapNotNull { (it as? PageItem.ImageItem)?.mediaKey }
                }.distinct().associateWith { File(mediaDir, it) }.filterValues { it.exists() }
                // If the reader opens at the first page of a chapter, show that page as soon
                // as it is ready and stream the remaining pages in the background. For a
                // destination deeper inside the chapter, wait for pagination to finish so the
                // correct page is selected and the reading progress is not overestimated.
                val startsOnFirstPage = findExactPageForAnchor(pages, paginationStartAnchor) == 0
                val canShowPager = pages.isNotEmpty() && (paginationDone || startsOnFirstPage)
                SideEffect { readerPositionReady = canShowPager }
                if (canShowPager) {
                    PagedReaderBody(
                        pages = pages, settings = settings, family = family, textColor = textColor, pageBackground = background,
                        annotations = annotations, tts = ttsState, bookId = bookId, mediaFiles = mediaFiles,
                        initialAnchor = paginationStartAnchor, seekTarget = seekTarget,
                        onSeekHandled = { seekTarget = null }, onLocationChanged = ::onLocation,
                        onPageMap = { count, starts ->
                            val sorted = starts.entries.sortedBy { it.value }
                            val ranges = sorted.mapIndexed { index, entry ->
                                entry.key to (entry.value..(sorted.getOrNull(index + 1)?.value?.minus(1) ?: (count - 1)))
                            }.toMap()
                            chapterPageRanges = ranges
                            val localRange = ranges[location.anchor.chapterIndex] ?: ranges[currentChapterIndex]
                            if (localRange != null) pageCount = localRange.count()
                        },
                        onToggleControls = { controlsVisible = !controlsVisible }, onActivity = readerVm::noteActivity,
                        pageHeightPx = constraints.maxHeight,
                        hyphenationLocale = hyphenationLocale,
                        onEndReached = {
                            // End of the currently loaded window. If more chapters exist, the
                            // prefetch effect appends the next one; once it is there the pager
                            // will simply turn into it instead of calling onEndReached.
                            val lastLoaded = pages.lastOrNull()?.chapterIndex
                            if (paginationDone && lastLoaded != null && lastLoaded == orderedChapters.lastOrNull()?.chapterIndex) {
                                reachedEnd = true
                            }
                        },
                        onStartReached = {
                            val basePosition = orderedChapters.indexOfFirst { it.chapterIndex == windowFirstChapterIndex }
                            val previous = orderedChapters.getOrNull(basePosition - 1)
                            if (previous != null) {
                                resetWindow(ReaderAnchor(previous.chapterIndex, Int.MAX_VALUE, Int.MAX_VALUE))
                            }
                        }
                    )
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = textColor) }
                }
            }
        }

        }

        if (nightActive && settings.nightWarmth > 0f) {
            Box(Modifier.matchParentSize().background(Color(0xFFFF9A52).copy(alpha = settings.nightWarmth.coerceIn(0f, 1f) * 0.10f)))
        }
        if (settings.reader.brightness < 0.999f) {
            Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = ((1f - settings.reader.brightness) * 0.78f).coerceIn(0f, 0.65f))))
        }
        brightnessIndicator?.let { value ->
            Surface(
                color = Color(0xFF21191D).copy(alpha = 0.92f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.BrightnessMedium, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${stringResource(R.string.reader_brightness)} ${(value * 100).roundToInt()}%",
                        color = Color.White, style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }

        if (book != null && chaptersLoaded && locationInitialized) {
            ReaderTitleEdge(
                title = book!!.title,
                author = book!!.author.ifBlank { stringResource(R.string.unknown_author) },
                background = background, textColor = textColor,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }

        // Top overlay: a solid reading bar hides the first lines completely, so controls never
        // collide with page text. A short gradient strip softens the transition below it.
        AnimatedVisibility(
            visible = controlsVisible && book != null,
            enter = fadeIn() + slideInVertically { -it / 3 },
            exit = fadeOut() + slideOutVertically { -it / 3 },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().background(Color(0xFF21191D)).statusBarsPadding().padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back), tint = Color.White) }
                Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    Text(book?.title.orEmpty(), color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (settings.showReaderChapter && location.chapterTitle.isNotBlank()) {
                        Text(location.chapterTitle, color = Color.White.copy(alpha = 0.72f), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (!isPdf) {
                    IconButton(onClick = {
                        readerVm.noteActivity()
                        sheet = null
                        showSearch = true
                    }) {
                        Icon(Icons.Rounded.Search, stringResource(R.string.reader_search_in_book), tint = Color.White)
                    }
                }
                if (settings.showReaderClock) {
                    Text(clock, color = Color.White, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 8.dp))
                }
                if (settings.showReaderBattery) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 10.dp)) {
                        Icon(Icons.Rounded.BatteryFull, null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Text("$batteryLevel%", color = Color.White, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 2.dp))
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(18.dp).background(Brush.verticalGradient(listOf(Color(0xFF21191D), Color.Transparent))))
            }
        }

        // Bottom overlay
        AnimatedVisibility(
            visible = controlsVisible && book != null,
            enter = fadeIn() + slideInVertically { it / 3 },
            exit = fadeOut() + slideOutVertically { it / 3 },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                Modifier.fillMaxWidth().background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.12f to Color.Black.copy(alpha = 0.72f),
                        0.34f to Color.Black.copy(alpha = 0.92f),
                        1f to Color.Black.copy(alpha = 0.97f)
                    )
                )
                    .navigationBarsPadding().padding(horizontal = 14.dp).padding(top = 28.dp, bottom = ReaderBottomEdgeHeight + 8.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    ReaderControl(Icons.Rounded.FormatListBulleted, stringResource(R.string.reader_toc)) { readerVm.noteActivity(); sheet = ReaderSheet.TOC }
                    ReaderControl(Icons.Rounded.BookmarkBorder, stringResource(R.string.reader_bookmarks)) { readerVm.noteActivity(); sheet = ReaderSheet.BOOKMARKS }
                    ReaderControl(Icons.Rounded.TextFields, stringResource(R.string.reader_appearance)) { readerVm.noteActivity(); onOpenReadingSettings() }
                    ReaderControl(Icons.Rounded.Headphones, stringResource(R.string.reader_listen)) {
                        readerVm.noteActivity()
                        if (isPdf) Toast.makeText(context, R.string.tts_pdf_unsupported, Toast.LENGTH_SHORT).show() else openTtsFromReader()
                    }
                    ReaderControl(Icons.Rounded.Tune, stringResource(R.string.reader_more)) { readerVm.noteActivity(); sheet = ReaderSheet.MORE }
                }
            }
        }

        if (book != null && chaptersLoaded && locationInitialized && (isPdf || readerPositionReady)) {
            ReaderProgressEdge(
                progress = location.progress, sliderValue = sliderValue,
                pageNumber = pageNumberForDisplay, pageTotal = pageTotalForDisplay,
                ticks = progressTicks,
                enabled = orderedChapters.size > 1 || pageCount > 1,
                background = background, textColor = textColor,
                onValueChange = { value -> updateSliderValue(value) },
                onValueChangeFinished = { finishSliderSeek() },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }

    if (book != null && book!!.status == com.booknest.app.domain.model.STATUS_WANT && !startPromptSeen) {
        AlertDialog(
            onDismissRequest = { startPromptSeen = true },
            title = { Text(stringResource(R.string.start_prompt_title)) },
            text = { Text(stringResource(R.string.start_prompt_text, book!!.title)) },
            confirmButton = {
                Button(onClick = { readerVm.acceptReading(); startPromptSeen = true }) { Text(stringResource(R.string.start_prompt_accept)) }
            },
            dismissButton = { TextButton(onClick = { startPromptSeen = true }) { Text(stringResource(R.string.later)) } }
        )
    }
    if (book != null && reachedEnd && book!!.status != com.booknest.app.domain.model.STATUS_FINISHED && !finishPromptSeen) {
        AlertDialog(
            onDismissRequest = { finishPromptSeen = true },
            title = { Text(stringResource(R.string.finish_prompt_title)) },
            text = { Text(stringResource(R.string.finish_prompt_text, book!!.title)) },
            confirmButton = { Button(onClick = { readerVm.acceptFinished(); finishPromptSeen = true }) { Text(stringResource(R.string.finish_prompt_accept)) } },
            dismissButton = { TextButton(onClick = { finishPromptSeen = true }) { Text(stringResource(R.string.later)) } }
        )
    }

    when (sheet) {
        ReaderSheet.TOC -> TocSheet(
            chapters = chapters, currentChapter = location.anchor.chapterIndex,
            onSelect = { entry ->
                sheet = null
                if (isPdf) seekTarget = ReaderSeek(page = entry.chapterIndex)
                else seekToAnchor(ReaderAnchor(entry.chapterIndex, entry.blockIndex, 0))
            },
            onDismiss = { sheet = null }
        )
        ReaderSheet.BOOKMARKS -> {
            val currentBookmarked = bookmarks.any {
                it.chapterIndex == location.anchor.chapterIndex && it.blockIndex == location.anchor.blockIndex &&
                    abs(it.charOffset - location.anchor.charOffset) <= 2
            }
            BookmarksSheet(
                bookmarks = bookmarks,
                currentBookmarked = currentBookmarked,
                onToggleCurrent = {
                    readerVm.toggleBookmark(location.anchor, location.chapterTitle, location.excerpt)
                },
                onSeek = { anchor -> seekToAnchor(anchor); sheet = null },
                onDelete = { readerVm.deleteBookmark(it) },
                onDismiss = { sheet = null }
            )
        }
        ReaderSheet.MORE -> ReaderMoreSheet(
            settings = settings, nightActive = nightActive, isPdf = isPdf,
            onModeChange = { mode ->
                settingsVm.updateReader { it.copy(pageTurnMode = mode.name) }
                readerVm.noteActivity()
            },
            onNightChange = { enabled ->
                settingsVm.update { s ->
                    if (enabled) s.copy(nightMode = true, reader = s.reader.copy(pageTheme = "night"))
                    else s.copy(
                        nightMode = false, nightScheduleEnabled = false,
                        reader = s.reader.copy(pageTheme = if (s.reader.pageTheme == "night") "cream" else s.reader.pageTheme)
                    )
                }
            },
            onUpdate = { transform -> settingsVm.update(transform) },
            onSearch = { sheet = null; showSearch = true },
            onSelectText = { sheet = null; showSelection = true },
            onReadingSettings = { sheet = null; onOpenReadingSettings() },
            onDismiss = { sheet = null }
        )
        null -> {}
    }
    if (showSearch) {
        ReaderSearchDialog(vm = readerVm, onDismiss = { showSearch = false }) { target ->
            val targetAnchor = target.anchor
            if (targetAnchor != null) seekToAnchor(targetAnchor) else seekTarget = target
            showSearch = false
        }
    }
    if (showSelection) {
        val currentChapter = chapters.firstOrNull { it.chapterIndex == location.anchor.chapterIndex }
        ReaderSelectionDialog(
            chapter = currentChapter, settings = settings, family = family,
            textColor = textColor, backgroundColor = background,
            onDismiss = { showSelection = false },
            onSave = { blockIndex, start, end, text, color, note ->
                readerVm.saveAnnotation(
                    chapterIndex = currentChapter?.chapterIndex ?: 0,
                    blockIndex = blockIndex, startOffset = start, endOffset = end,
                    selectedText = text, color = color, note = note
                )
                showSelection = false
            }
        )
    }
}

private val ReaderTopEdgeHeight = 44.dp
private val ReaderBottomEdgeHeight = 44.dp

private fun decodeImageDimensions(file: File): ImageDimensions {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, opts)
    return ImageDimensions(opts.outWidth, opts.outHeight)
}

private suspend fun chapterImageDimensions(chapter: ChapterEntity, mediaDir: File): Map<String, ImageDimensions> =
    withContext(Dispatchers.IO) {
        ReaderBlockCache.blocks(chapter)
            .filter { it.type == com.booknest.formats.BlockType.IMAGE }
            .mapNotNull { it.mediaKey }.distinct()
            .associateWith { File(mediaDir, it) }.filterValues { it.exists() }
            .mapValues { (_, file) -> decodeImageDimensions(file) }
            .filterValues { it.width > 0 && it.height > 0 }
    }

@Composable
private fun ReaderTitleEdge(
    title: String, author: String, background: Color, textColor: Color, modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxWidth().background(background.copy(alpha = 0.98f))) {
        Column(
            Modifier.fillMaxWidth().statusBarsPadding().height(ReaderTopEdgeHeight)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                title, color = textColor, style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                author, color = textColor.copy(alpha = 0.62f), style = MaterialTheme.typography.labelSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(textColor.copy(alpha = 0.09f)))
    }
}

@Composable
private fun ReaderProgressEdge(
    progress: Float, sliderValue: Float?, pageNumber: Int?, pageTotal: Int?,
    ticks: List<ReaderProgressTick>,
    enabled: Boolean, background: Color, textColor: Color,
    onValueChange: (Float) -> Unit, onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier.fillMaxWidth().background(background.copy(alpha = 0.98f)).navigationBarsPadding()
            .height(ReaderBottomEdgeHeight).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (pageNumber == null || pageTotal == null) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(12.dp),
                        color = textColor.copy(alpha = 0.82f), strokeWidth = 1.6.dp
                    )
                    Spacer(Modifier.width(5.dp))
                }
                Text(
                    if (pageNumber != null && pageTotal != null) {
                        stringResource(R.string.reader_page_of, pageNumber.coerceAtLeast(1), pageTotal.coerceAtLeast(1))
                    } else {
                        stringResource(R.string.tts_page_loading)
                    },
                    color = textColor.copy(alpha = 0.82f), style = MaterialTheme.typography.labelSmall
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                stringResource(R.string.percent_short, (progress * 100).roundToInt()),
                color = textColor, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold
            )
        }
        Box(Modifier.fillMaxWidth().height(22.dp), contentAlignment = Alignment.Center) {
            Slider(
                value = (sliderValue ?: progress).coerceIn(0f, 1f),
                onValueChange = onValueChange, onValueChangeFinished = onValueChangeFinished,
                valueRange = 0f..1f, enabled = enabled,
                colors = SliderDefaults.colors(
                    thumbColor = Gold, activeTrackColor = Gold,
                    inactiveTrackColor = textColor.copy(alpha = 0.20f),
                    disabledActiveTrackColor = Gold.copy(alpha = 0.55f),
                    disabledInactiveTrackColor = textColor.copy(alpha = 0.15f),
                    disabledThumbColor = Gold.copy(alpha = 0.75f)
                ),
                modifier = Modifier.fillMaxWidth().height(22.dp)
            )
            if (ticks.isNotEmpty()) {
                Canvas(Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(14.dp)) {
                    ticks.forEach { tick ->
                        val x = size.width * tick.position.coerceIn(0f, 1f)
                        val halfHeight = if (tick.major) 4.dp.toPx() else 2.4.dp.toPx()
                        drawLine(
                            color = textColor.copy(alpha = if (tick.major) 0.62f else 0.42f),
                            start = Offset(x, size.height / 2f - halfHeight),
                            end = Offset(x, size.height / 2f + halfHeight),
                            strokeWidth = if (tick.major) 1.3.dp.toPx() else 1.dp.toPx()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderControl(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, label, tint = Color.White, modifier = Modifier.size(24.dp))
        Text(label, color = Color.White.copy(alpha = 0.82f), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 3.dp), maxLines = 1)
    }
}

private fun isNightMinute(minute: Int, start: Int, end: Int): Boolean {
    if (start == end) return false
    return if (start < end) minute in start until end else minute >= start || minute < end
}

@Composable
private fun rememberBatteryLevel(): Int {
    val context = LocalContext.current
    fun readFrom(intent: Intent?): Int? {
        if (intent == null) return null
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        return if (level >= 0 && scale > 0) (level * 100f / scale).roundToInt().coerceIn(0, 100) else null
    }
    var level by remember { mutableIntStateOf(readFrom(context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))) ?: 100) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                readFrom(intent)?.let { level = it }
            }
        }
        val sticky = ContextCompat.registerReceiver(context, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        readFrom(sticky)?.let { level = it }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return level
}
