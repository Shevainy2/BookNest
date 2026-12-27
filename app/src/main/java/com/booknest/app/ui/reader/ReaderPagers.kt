package com.booknest.app.ui.reader

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.platform.LocalContext
import com.booknest.app.data.local.AnnotationEntity
import com.booknest.app.domain.model.AppSettings
import com.booknest.app.domain.model.PageTurnMode
import com.booknest.app.domain.model.highlightColors
import com.booknest.app.domain.model.parseHexColor
import com.booknest.app.tts.TtsController
import com.booknest.app.tts.TtsUiState
import com.booknest.app.ui.theme.Gold
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs
import kotlin.math.PI
import kotlin.math.sin

/** While narration is active in the background, tapping the page pauses it and opens TTS. */
val LocalReaderTtsTapOverride = compositionLocalOf<(() -> Unit)?> { null }

/** Vertical edge-swipe callback; argument is the brightness delta (fraction). */
val LocalReaderBrightnessGesture = compositionLocalOf<((Float) -> Unit)?> { null }

private data class JustifiedRun(val layout: TextLayoutResult, val x: Float, val y: Float)

/**
 * Device-independent justified paragraph. Platform TextAlign.Justify is ignored by some
 * vendor text stacks (notably several Android 14 firmware builds). This composable lays the
 * paragraph out with the normal Compose measurer (so hyphenation and line breaks are kept),
 * then paints every full line word by word and distributes the remaining width between the
 * words itself. The final line of a paragraph (or a one-word line) stays natural.
 */
@Composable
internal fun JustifiedTextBlock(
    annotated: AnnotatedString, style: TextStyle, blockEnded: Boolean, gapAfter: Dp,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 48)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val widthPx = constraints.maxWidth.coerceAtLeast(1)
        val layout = remember(annotated, style, widthPx) {
            measurer.measure(
                text = annotated, style = style, softWrap = true,
                maxLines = Int.MAX_VALUE, constraints = Constraints(maxWidth = widthPx)
            )
        }
        val firstLineIndentPx = with(density) { style.textIndent?.firstLine?.toPx() ?: 0f }.coerceIn(0f, widthPx / 2f)
        val plan = remember(layout, annotated, style, widthPx, blockEnded, firstLineIndentPx) {
            val text = annotated.text
            // Standalone words must not apply paragraph indent again: the first-line indent
            // is added once via startX below.
            val wordStyle = style.copy(
                textAlign = TextAlign.Start, hyphens = Hyphens.None, textIndent = TextIndent.None
            )
            val runs = mutableListOf<JustifiedRun>()
            fun wordText(start: Int, endExclusive: Int, addHyphen: Boolean): AnnotatedString = buildAnnotatedString {
                append(annotated.subSequence(start, endExclusive))
                if (addHyphen) append("-")
            }
            for (line in 0 until layout.lineCount) {
                val lineStart = layout.getLineStart(line)
                val rawLineEnd = layout.getLineEnd(line).coerceAtMost(text.length)
                var lineEnd = rawLineEnd
                while (lineEnd > lineStart && text[lineEnd - 1].isWhitespace()) lineEnd--
                if (lineEnd <= lineStart) continue
                val nextStart = if (line < layout.lineCount - 1) layout.getLineStart(line + 1) else text.length
                val hyphenated = line < layout.lineCount - 1 && lineEnd > lineStart && nextStart < text.length &&
                    text[lineEnd - 1].isLetterOrDigit() && text[nextStart].isLetterOrDigit() &&
                    text.substring(lineEnd, nextStart).none { it.isWhitespace() }
                val ranges = mutableListOf<IntRange>()
                var pos = lineStart
                while (pos < lineEnd) {
                    while (pos < lineEnd && text[pos].isWhitespace()) pos++
                    val start = pos
                    while (pos < lineEnd && !text[pos].isWhitespace()) pos++
                    if (pos > start) ranges += start until pos
                }
                if (ranges.isEmpty()) continue
                val y = layout.getLineTop(line).toFloat()
                val startX = if (line == 0) firstLineIndentPx else 0f
                val justifyLine = (line < layout.lineCount - 1 || !blockEnded) && ranges.size > 1
                if (justifyLine) {
                    val wordLayouts = ranges.mapIndexed { index, range ->
                        val word = wordText(range.first, range.last + 1, hyphenated && index == ranges.lastIndex)
                        word to measurer.measure(
                            text = word, style = wordStyle, softWrap = false, maxLines = 1,
                            constraints = Constraints(maxWidth = widthPx)
                        )
                    }
                    val totalWidth = wordLayouts.sumOf { it.second.size.width.toDouble() }.toFloat()
                    val available = (widthPx - startX).coerceAtLeast(1f)
                    val gap = ((available - totalWidth) / (ranges.size - 1)).coerceAtLeast(0f)
                    var x = startX
                    wordLayouts.forEach { (_, wordLayout) ->
                        runs += JustifiedRun(wordLayout, x, y)
                        x += wordLayout.size.width + gap
                    }
                } else {
                    val lineText = wordText(lineStart, lineEnd, hyphenated)
                    val lineLayout = measurer.measure(
                        text = lineText, style = wordStyle, softWrap = false, maxLines = 1,
                        constraints = Constraints(maxWidth = widthPx)
                    )
                    runs += JustifiedRun(lineLayout, startX, y)
                }
            }
            runs
        }
        Canvas(
            Modifier.fillMaxWidth().height(with(density) { layout.size.height.toDp() + gapAfter })
                .semantics { contentDescription = annotated.text }
        ) {
            plan.forEach { run -> drawText(run.layout, topLeft = Offset(run.x, run.y)) }
        }
    }
}

@Composable
fun ReaderPageContent(
    page: ReaderPage,
    chapterIndex: Int,
    mediaFiles: Map<String, File>,
    settings: AppSettings,
    family: FontFamily,
    textColor: Color,
    annotations: List<AnnotationEntity>,
    tts: TtsUiState,
    bookId: String,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val context = LocalContext.current
    val hyphenationLocale = LocalReaderHyphenationLocale.current
    val highlightMap = remember { highlightColors.toMap() }
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = settings.reader.margin.dp, vertical = 8.dp)
    ) {
        if (page.items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(page.chapterTitle, color = textColor.copy(alpha = 0.6f), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            }
        }
        page.items.forEach { item ->
            when (item) {
                is PageItem.TextItem -> {
                    val style = ReaderTextStyles.styleFor(item.type, settings, family, textColor, item.firstInBlock, hyphenationLocale)
                    val annotated = buildAnnotatedString {
                        append(item.text)
                        if (tts.bookId == bookId && tts.chapterIndex == page.chapterIndex && tts.blockIndex == item.blockIndex &&
                            (tts.isPlaying || tts.isPaused || tts.isPreparing)
                        ) {
                            addStyle(SpanStyle(background = Gold.copy(alpha = 0.36f)), 0, item.text.length)
                        }
                        annotations.forEach { annotation ->
                            if (annotation.bookId == bookId && annotation.chapterIndex == page.chapterIndex && annotation.blockIndex == item.blockIndex) {
                                val start = (annotation.startOffset - item.start).coerceIn(0, item.text.length)
                                val end = (annotation.endOffset - item.start).coerceIn(0, item.text.length)
                                if (end > start) {
                                    val color = parseHexColor(highlightMap[annotation.color] ?: "#F3C969", Color(0xFFF3C969))
                                    addStyle(SpanStyle(background = color.copy(alpha = 0.58f)), start, end)
                                }
                            }
                        }
                    }
                    if (settings.reader.textAlign == "justify") {
                        JustifiedTextBlock(annotated, style, item.blockEnded, item.gapAfter)
                    } else {
                        BasicText(
                            text = annotated, style = style,
                            modifier = Modifier.fillMaxWidth().padding(bottom = item.gapAfter)
                        )
                    }
                }
                is PageItem.ImageItem -> {
                    val file = mediaFiles[item.mediaKey]
                    if (file != null && file.exists()) {
                        val w = with(density) { item.widthPx.toDp() }
                        val h = with(density) { item.heightPx.toDp() }
                        Box(Modifier.fillMaxWidth().padding(bottom = item.gapAfter), contentAlignment = Alignment.Center) {
                            AsyncImage(
                                model = ImageRequest.Builder(context).data(file).crossfade(150).build(),
                                contentDescription = null, contentScale = ContentScale.Fit,
                                modifier = Modifier.width(w).height(h).clip(RoundedCornerShape(8.dp))
                            )
                        }
                    }
                }
                is PageItem.SeparatorItem -> {
                    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp).padding(bottom = item.gapAfter), contentAlignment = Alignment.Center) {
                        Box(Modifier.width(54.dp).height(1.dp).background(textColor.copy(alpha = 0.35f)))
                    }
                }
            }
        }
    }
}

@Composable
internal fun Modifier.readerTapZones(preset: String, onPrev: () -> Unit, onNext: () -> Unit, onCenter: () -> Unit): Modifier {
    // pointerInput keeps its coroutine alive while the key is unchanged. Capturing onNext
    // directly made the node use the lambda from the first composition forever: a chapter
    // that was still paginating when the first page appeared kept paginationDone=false in
    // this closure and could never advance to the next chapter. Always read the latest
    // callbacks instead.
    val currentOnPrev by rememberUpdatedState(onPrev)
    val currentOnNext by rememberUpdatedState(onNext)
    val currentOnCenter by rememberUpdatedState(onCenter)
    val currentTtsOverride by rememberUpdatedState(LocalReaderTtsTapOverride.current)
    val currentBrightnessGesture by rememberUpdatedState(LocalReaderBrightnessGesture.current)
    return this.pointerInput(preset) {
        detectTapGestures { offset ->
            currentTtsOverride?.let { override ->
                override()
                return@detectTapGestures
            }
            val fraction = offset.x / size.width.coerceAtLeast(1)
            val (left, right) = when (preset) {
                "left_hand" -> 0.34f to 0.22f
                "right_hand" -> 0.22f to 0.34f
                else -> 0.28f to 0.28f
            }
            when {
                fraction < left -> currentOnPrev()
                fraction > 1f - right -> currentOnNext()
                else -> currentOnCenter()
            }
        }
    }.pointerInput(Unit) {
        val edgePx = 28.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val callback = currentBrightnessGesture ?: return@awaitEachGesture
            if (down.position.x > edgePx && down.position.x < size.width - edgePx) return@awaitEachGesture
            var totalY = 0f
            var totalX = 0f
            var active = false
            val pointerId = down.id
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                if (!change.pressed) break
                val delta = change.positionChange()
                if (!active) {
                    totalY += delta.y
                    totalX += delta.x
                    if (abs(totalY) > viewConfiguration.touchSlop && abs(totalY) > abs(totalX)) {
                        active = true
                    } else if (abs(totalX) > viewConfiguration.touchSlop) {
                        break
                    }
                } else {
                    change.consume()
                    callback((-delta.y / (size.height.coerceAtLeast(1) * 0.72f)).coerceIn(-0.15f, 0.15f))
                }
            }
        }
    }
}

private fun resolvePage(pages: List<ReaderPage>, current: Int, target: ReaderSeek?): Int? {
    if (target == null) return null
    val targetPage = when {
        target.anchor != null -> findPageForAnchor(pages, target.anchor)
        target.page != null -> target.page
        else -> current
    }
    return targetPage.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
}

@Composable
fun PagedReaderBody(
    pages: List<ReaderPage>,
    settings: AppSettings,
    family: FontFamily,
    textColor: Color,
    pageBackground: Color = Color(0xFFF7F0E4),
    annotations: List<AnnotationEntity>,
    tts: TtsUiState,
    bookId: String,
    mediaFiles: Map<String, File>,
    initialAnchor: com.booknest.app.domain.model.ReaderAnchor,
    seekTarget: ReaderSeek?,
    onSeekHandled: () -> Unit,
    onLocationChanged: (ReaderLocation) -> Unit,
    onPageMap: (Int, Map<Int, Int>) -> Unit,
    onToggleControls: () -> Unit,
    onActivity: () -> Unit,
    pageHeightPx: Int,
    onEndReached: () -> Unit,
    onStartReached: () -> Unit,
    hyphenationLocale: LocaleList? = null
) {
    val density = LocalDensity.current
    val mode = PageTurnMode.entries.firstOrNull { it.name == settings.reader.pageTurnMode } ?: PageTurnMode.CURL
    val duration = (240f / settings.reader.animationSpeed.coerceIn(0.5f, 2f)).toInt().coerceIn(80, 700)
    // pages is a SnapshotStateList while a chapter is being paginated. Keying by size
    // publishes the growing page count to the reader UI (e.g. "Страница 1 из 35").
    LaunchedEffect(pages.size, pages) { onPageMap(pages.size, chapterStartPages(pages)) }
    if (pages.isEmpty()) return
    CompositionLocalProvider(LocalReaderHyphenationLocale provides hyphenationLocale) {
    key(pages) {
        when (mode) {
            PageTurnMode.SLIDE -> SlidePagerContent(
                pages, settings, family, textColor, annotations, tts, bookId, mediaFiles,
                initialAnchor, seekTarget, onSeekHandled, onLocationChanged, onToggleControls, onActivity, duration,
                onEndReached, onStartReached
            )
            PageTurnMode.SCROLL -> ScrollPagerContent(
                pages, settings, family, textColor, annotations, tts, bookId, mediaFiles,
                initialAnchor, seekTarget, onSeekHandled, onLocationChanged, onToggleControls, onActivity, pageHeightPx,
                onEndReached, onStartReached
            )
            PageTurnMode.NONE -> NoAnimationPagerContent(
                pages, settings, family, textColor, annotations, tts, bookId, mediaFiles,
                initialAnchor, seekTarget, onSeekHandled, onLocationChanged, onToggleControls, onActivity,
                onEndReached, onStartReached
            )
            PageTurnMode.CURL -> CurlPagerContent(
                pages, settings, family, textColor, pageBackground, annotations, tts, bookId, mediaFiles,
                initialAnchor, seekTarget, onSeekHandled, onLocationChanged, onToggleControls, onActivity, duration,
                onEndReached, onStartReached
            )
        }
    }
    }
}

@Composable
private fun SlidePagerContent(
    pages: List<ReaderPage>, settings: AppSettings, family: FontFamily, textColor: Color,
    annotations: List<AnnotationEntity>, tts: TtsUiState, bookId: String, mediaFiles: Map<String, File>,
    initialAnchor: com.booknest.app.domain.model.ReaderAnchor, seekTarget: ReaderSeek?, onSeekHandled: () -> Unit,
    onLocationChanged: (ReaderLocation) -> Unit, onToggleControls: () -> Unit, onActivity: () -> Unit,
    duration: Int, onEndReached: () -> Unit, onStartReached: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val state = rememberPagerState(initialPage = findPageForAnchor(pages, initialAnchor), pageCount = { pages.size })
    LaunchedEffect(state) {
        snapshotFlow { state.settledPage }.distinctUntilChanged().collect { index ->
            onLocationChanged(locationForPagerPage(pages, index))
        }
    }
    LaunchedEffect(seekTarget, state) {
        val target = resolvePage(pages, state.currentPage, seekTarget)
        if (target != null) {
            state.scrollToPage(target)
            onSeekHandled()
        }
    }
    HorizontalPager(state = state, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 1) { pageIndex ->
        val prev: () -> Unit = {
            onActivity()
            if (state.currentPage <= 0) onStartReached() else {
                val target = (state.currentPage - 1).coerceAtLeast(0)
                scope.launch { state.animateScrollToPage(target, animationSpec = tween(duration)) }
            }
        }
        val next: () -> Unit = {
            onActivity()
            if (state.currentPage >= pages.lastIndex) onEndReached() else {
                val target = (state.currentPage + 1).coerceAtMost(pages.lastIndex)
                scope.launch { state.animateScrollToPage(target, animationSpec = tween(duration)) }
            }
        }
        Box(Modifier.fillMaxSize().readerTapZones(settings.reader.tapZonePreset, prev, next) { onActivity(); onToggleControls() }) {
            ReaderPageContent(pages[pageIndex], pages[pageIndex].chapterIndex, mediaFiles, settings, family, textColor, annotations, tts, bookId)
        }
    }
}

@Composable
private fun ScrollPagerContent(
    pages: List<ReaderPage>, settings: AppSettings, family: FontFamily, textColor: Color,
    annotations: List<AnnotationEntity>, tts: TtsUiState, bookId: String, mediaFiles: Map<String, File>,
    initialAnchor: com.booknest.app.domain.model.ReaderAnchor, seekTarget: ReaderSeek?, onSeekHandled: () -> Unit,
    onLocationChanged: (ReaderLocation) -> Unit, onToggleControls: () -> Unit, onActivity: () -> Unit,
    pageHeightPx: Int, onEndReached: () -> Unit, onStartReached: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val state = rememberLazyListState(initialFirstVisibleItemIndex = findPageForAnchor(pages, initialAnchor))
    val pageHeight = with(LocalDensity.current) { pageHeightPx.toDp() }
    LaunchedEffect(state) {
        snapshotFlow { state.firstVisibleItemIndex }.distinctUntilChanged().collect { index ->
            if (index in pages.indices) onLocationChanged(locationForPagerPage(pages, index))
        }
    }
    LaunchedEffect(seekTarget, state) {
        val target = resolvePage(pages, state.firstVisibleItemIndex, seekTarget)
        if (target != null) {
            state.scrollToItem(target)
            onSeekHandled()
        }
    }
    LazyColumn(state = state, modifier = Modifier.fillMaxSize()) {
        items(pages.size, key = { it }) { index ->
            val prev: () -> Unit = {
                onActivity()
                if (state.firstVisibleItemIndex <= 0) onStartReached()
                else scope.launch { state.animateScrollToItem((state.firstVisibleItemIndex - 1).coerceAtLeast(0)) }
            }
            val next: () -> Unit = {
                onActivity()
                if (state.firstVisibleItemIndex >= pages.lastIndex) onEndReached()
                else scope.launch { state.animateScrollToItem((state.firstVisibleItemIndex + 1).coerceAtMost(pages.lastIndex)) }
            }
            Box(Modifier.fillMaxWidth().height(pageHeight).readerTapZones(settings.reader.tapZonePreset, prev, next) { onActivity(); onToggleControls() }) {
                ReaderPageContent(pages[index], pages[index].chapterIndex, mediaFiles, settings, family, textColor, annotations, tts, bookId)
            }
        }
    }
}

@Composable
private fun NoAnimationPagerContent(
    pages: List<ReaderPage>, settings: AppSettings, family: FontFamily, textColor: Color,
    annotations: List<AnnotationEntity>, tts: TtsUiState, bookId: String, mediaFiles: Map<String, File>,
    initialAnchor: com.booknest.app.domain.model.ReaderAnchor, seekTarget: ReaderSeek?, onSeekHandled: () -> Unit,
    onLocationChanged: (ReaderLocation) -> Unit, onToggleControls: () -> Unit, onActivity: () -> Unit,
    onEndReached: () -> Unit, onStartReached: () -> Unit
) {
    var index by remember(pages) { mutableIntStateOf(findPageForAnchor(pages, initialAnchor)) }
    LaunchedEffect(index, pages) { onLocationChanged(locationForPagerPage(pages, index)) }
    LaunchedEffect(seekTarget) {
        val target = resolvePage(pages, index, seekTarget)
        if (target != null) { index = target; onSeekHandled() }
    }
    val prev = { onActivity(); if (index > 0) index -= 1 else onStartReached() }
    val next = { onActivity(); if (index < pages.lastIndex) index += 1 else onEndReached() }
    val currentPrev by rememberUpdatedState(prev)
    val currentNext by rememberUpdatedState(next)
    Box(
        Modifier.fillMaxSize()
            .pointerInput(pages, index) {
                var total = 0f
                detectHorizontalDragGestures(
                    onDragStart = { total = 0f },
                    onHorizontalDrag = { change, amount -> change.consume(); total += amount },
                    onDragEnd = {
                        if (total < -60f) currentNext() else if (total > 60f) currentPrev()
                    }
                )
            }
            .readerTapZones(settings.reader.tapZonePreset, prev, next) { onActivity(); onToggleControls() }
    ) {
        ReaderPageContent(pages[index], pages[index].chapterIndex, mediaFiles, settings, family, textColor, annotations, tts, bookId)
    }
}

@Composable
private fun CurlPagerContent(
    pages: List<ReaderPage>, settings: AppSettings, family: FontFamily, textColor: Color,
    pageBackground: Color = Color(0xFFF7F0E4),
    annotations: List<AnnotationEntity>, tts: TtsUiState, bookId: String, mediaFiles: Map<String, File>,
    initialAnchor: com.booknest.app.domain.model.ReaderAnchor, seekTarget: ReaderSeek?, onSeekHandled: () -> Unit,
    onLocationChanged: (ReaderLocation) -> Unit, onToggleControls: () -> Unit, onActivity: () -> Unit,
    duration: Int, onEndReached: () -> Unit, onStartReached: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val currentOnEndReached by rememberUpdatedState(onEndReached)
    val currentOnStartReached by rememberUpdatedState(onStartReached)
    var index by remember(pages) { mutableIntStateOf(findPageForAnchor(pages, initialAnchor)) }
    val anim = remember(pages) { Animatable(0f) }
    val drag = anim.value
    var pullY by remember { mutableStateOf(0.58f) }
    LaunchedEffect(index, pages) { onLocationChanged(locationForPagerPage(pages, index)) }
    LaunchedEffect(seekTarget, pages) {
        val target = resolvePage(pages, index, seekTarget)
        if (target != null) {
            if (abs(anim.value) > 0.01f) anim.snapTo(0f)
            index = target
            onSeekHandled()
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
        val widthPx = constraints.maxWidth.coerceAtLeast(1).toFloat()
        val forward = drag < -0.001f
        val backward = drag > 0.001f
        val pageShape: androidx.compose.ui.graphics.Shape = remember(drag, pullY) {
            GenericShape { size, _ ->
                val w = size.width
                val h = size.height
                val t = abs(drag).coerceIn(0f, 1f)
                val isForward = drag < 0f
                val fold = curlFold(w, t, isForward)
                val bend = curlBend(w, t)
                val y0 = pullY * h
                val path: Path = this
                if (isForward) {
                    path.moveTo(0f, 0f)
                    for (i in 0..32) {
                        val y = h * i / 32f
                        path.lineTo(curlBoundary(y, h, fold, bend, y0, true), y)
                    }
                    path.lineTo(0f, h)
                    path.close()
                } else {
                    for (i in 0..32) {
                        val y = h * i / 32f
                        val x = curlBoundary(y, h, fold, bend, y0, false)
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    path.lineTo(w, h)
                    path.lineTo(w, 0f)
                    path.close()
                }
            }
        }
        val backgroundIndex = when {
            forward && index < pages.lastIndex -> index + 1
            backward && index > 0 -> index - 1
            else -> null
        }
        if (backgroundIndex != null) {
            Box(Modifier.fillMaxSize().background(pageBackground)) {
                ReaderPageContent(pages[backgroundIndex], pages[backgroundIndex].chapterIndex, mediaFiles, settings, family, textColor, annotations, tts, bookId)
            }
        }
        val prev: () -> Unit = {
            onActivity()
            if (index > 0) {
                scope.launch {
                    anim.snapTo(0f)
                    index -= 1
                }
            } else onStartReached()
        }
        val next: () -> Unit = {
            onActivity()
            if (index >= pages.lastIndex) {
                onEndReached()
            } else {
                scope.launch {
                    anim.snapTo(0f)
                    index += 1
                }
            }
        }
        Box(
            Modifier.fillMaxSize()
                .clip(pageShape)
                .background(pageBackground)
                .pointerInput(pages, index) {
                    var edgePull = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            edgePull = 0f
                            val dy = offset.y / size.height.coerceAtLeast(1).toFloat()
                            pullY = dy.coerceIn(0.08f, 0.92f)
                        },
                        onHorizontalDrag = { change, amount ->
                            change.consume()
                            val pullingPastChapterEnd = index == pages.lastIndex && amount < 0f
                            val pullingBeforeChapterStart = index == 0 && amount > 0f
                            if (pullingPastChapterEnd || pullingBeforeChapterStart) {
                                // Allow a swipe past a chapter boundary to request the
                                // neighbouring chapter. Without this the curl gesture was
                                // rubber-banded to zero and only a tap could advance.
                                edgePull += amount
                            } else {
                                edgePull = 0f
                                // Swiping left gives a negative drag amount and must turn to
                                // the NEXT page. The old minus sign inverted every curl swipe:
                                // a left swipe went back, a right swipe went forward.
                                val candidate = (anim.value + amount / widthPx).coerceIn(-1f, 1f)
                                val limited = when {
                                    candidate < 0f && index == pages.lastIndex -> 0f
                                    candidate > 0f && index == 0 -> 0f
                                    else -> candidate
                                }
                                scope.launch { anim.snapTo(limited) }
                            }
                        },
                        onDragEnd = {
                            val pulled = edgePull
                            edgePull = 0f
                            when {
                                index == pages.lastIndex && pulled < -widthPx * 0.16f -> {
                                    scope.launch { anim.snapTo(0f) }
                                    currentOnEndReached()
                                }
                                index == 0 && pulled > widthPx * 0.16f -> {
                                    scope.launch { anim.snapTo(0f) }
                                    currentOnStartReached()
                                }
                                else -> {
                            val value = anim.value
                            val target = when {
                                value < -0.22f && index < pages.lastIndex -> -1f
                                value > 0.22f && index > 0 -> 1f
                                else -> 0f
                            }
                            scope.launch {
                                anim.animateTo(target, tween(if (target == 0f) duration / 2 else duration))
                                if (target != 0f) {
                                    index += if (target < 0f) 1 else -1
                                    anim.snapTo(0f)
                                }
                            }
                                }
                            }
                        },
                        onDragCancel = {
                            edgePull = 0f
                            scope.launch { anim.animateTo(0f, tween(duration / 2)) }
                        }
                    )
                }
                .readerTapZones(settings.reader.tapZonePreset, prev, next) { onActivity(); onToggleControls() }
        ) {
            ReaderPageContent(pages[index], pages[index].chapterIndex, mediaFiles, settings, family, textColor, annotations, tts, bookId)
            if (abs(drag) > 0.01f) {
                Canvas(Modifier.fillMaxSize()) { drawCurlOverlay(drag, pullY, pageBackground) }
            }
        }
    }
}

private fun curlFold(width: Float, t: Float, forward: Boolean): Float =
    if (forward) width * (1f - t) else width * t

private fun curlBend(width: Float, t: Float): Float =
    width * 0.18f * sin(PI * t).toFloat()

/** Curved boundary of the flat part of the sheet; it bends most at the point being pulled. */
private fun curlBoundary(
    y: Float, height: Float, fold: Float, bend: Float, pullY: Float, forward: Boolean
): Float {
    val dy = (y - pullY) / height.coerceAtLeast(1f)
    val curve = bend * dy * dy
    return if (forward) fold + curve else fold - curve
}

private fun curlShade(color: Color, factor: Float): Color =
    Color(color.red * factor, color.green * factor, color.blue * factor, 1f)

/**
 * Opaque curled-back sheet and its soft shadow. The old implementation rotated the whole
 * page in 3D and washed it with a translucent gradient; now only the pulled edge bends and
 * the page surface stays fully opaque.
 */
private fun DrawScope.drawCurlOverlay(drag: Float, pullYFraction: Float, pageBackground: Color) {
    val t = abs(drag).coerceIn(0f, 1f)
    if (t <= 0.001f) return
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return
    val forward = drag < 0f
    val fold = curlFold(w, t, forward)
    val bend = curlBend(w, t)
    val y0 = pullYFraction.coerceIn(0.02f, 0.98f) * h
    val boundary = Path()
    for (i in 0..36) {
        val y = h * i / 36f
        val x = curlBoundary(y, h, fold, bend, y0, forward)
        if (i == 0) boundary.moveTo(x, y) else boundary.lineTo(x, y)
    }
    val flap = Path()
    for (i in 0..36) {
        val y = h * i / 36f
        val x = curlBoundary(y, h, fold, bend, y0, forward)
        if (i == 0) flap.moveTo(x, y) else flap.lineTo(x, y)
    }
    val flapMax = w * 0.22f * t
    for (i in 36 downTo 0) {
        val y = h * i / 36f
        val dy = (y - y0) / (h * 0.8f)
        val bell = (1f - dy * dy).coerceAtLeast(0f)
        val flapWidth = flapMax * bell
        val x = curlBoundary(y, h, fold, bend, y0, forward) +
            if (forward) -flapWidth else flapWidth
        flap.lineTo(x, y)
    }
    flap.close()

    // The lifted sheet casts a soft shadow onto the flat remainder below it.
    drawPath(flap, color = Color.Black.copy(alpha = 0.20f * t))
    val paperShade = Brush.horizontalGradient(
        colors = listOf(
            curlShade(pageBackground, 0.98f),
            curlShade(pageBackground, 0.84f),
            curlShade(pageBackground, 0.72f)
        ),
        startX = fold,
        endX = if (forward) fold - flapMax else fold + flapMax
    )
    drawPath(flap, brush = paperShade)
    drawPath(
        flap, color = curlShade(pageBackground, 0.55f).copy(alpha = 0.55f),
        style = Stroke(width = 1.4f)
    )
    // A subtle crease along the fold adds depth without making the page transparent.
    drawPath(boundary, color = Color.Black.copy(alpha = 0.16f * t), style = Stroke(width = 2f))
}
