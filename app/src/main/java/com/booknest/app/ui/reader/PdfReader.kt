package com.booknest.app.ui.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.booknest.app.R
import com.booknest.app.data.local.ChapterEntity
import com.booknest.app.data.storage.openBookFileDescriptor
import com.booknest.app.domain.model.AppSettings
import com.booknest.app.domain.model.ReaderAnchor
import com.booknest.app.ui.components.PillTag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

@Composable
fun PdfReaderBody(
    filePath: String,
    chapters: List<ChapterEntity>,
    settings: AppSettings,
    initialAnchor: ReaderAnchor,
    seekTarget: ReaderSeek?,
    onSeekHandled: () -> Unit,
    onLocationChanged: (ReaderLocation) -> Unit,
    onToggleControls: () -> Unit,
    onActivity: () -> Unit,
    onEndReached: () -> Unit
) {
    if (chapters.isEmpty()) return
    val lastIndex = chapters.lastIndex
    var index by remember(chapters) {
        mutableIntStateOf(initialAnchor.chapterIndex.coerceIn(0, lastIndex))
    }
    LaunchedEffect(index, chapters) {
        val progress = if (chapters.size <= 1) 1f else index.toFloat() / lastIndex
        onLocationChanged(
            ReaderLocation(
                pageIndex = index, totalPages = chapters.size,
                anchor = ReaderAnchor(index, 0, 0), progress = progress,
                chapterTitle = chapters.getOrNull(index)?.title.orEmpty(), excerpt = ""
            )
        )
    }
    LaunchedEffect(seekTarget, chapters) {
        val target = seekTarget ?: return@LaunchedEffect
        val targetIndex = target.anchor?.chapterIndex ?: target.page
        if (targetIndex != null) index = targetIndex.coerceIn(0, lastIndex)
        onSeekHandled()
    }
    val prev = { onActivity(); if (index > 0) index -= 1 }
    val next = { onActivity(); if (index < lastIndex) index += 1 else onEndReached() }
    Box(
        Modifier.fillMaxSize()
            .pointerInput(chapters, index) {
                var total = 0f
                detectHorizontalDragGestures(
                    onDragStart = { total = 0f },
                    onHorizontalDrag = { change, amount -> total += amount },
                    onDragEnd = { if (total < -64f) next() else if (total > 64f) prev() }
                )
            }
            .readerTapZones(settings.reader.tapZonePreset, prev, next) { onActivity(); onToggleControls() }
    ) {
        ZoomablePdfPage(filePath, index, Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 4.dp))
    }
}

@Composable
private fun ZoomablePdfPage(filePath: String, pageIndex: Int, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var scale by remember(pageIndex) { mutableFloatStateOf(1f) }
    var offset by remember(pageIndex) { mutableStateOf(Offset.Zero) }
    var failed by remember(pageIndex) { mutableStateOf(false) }
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = filePath, key2 = pageIndex) {
        val result = withContext(Dispatchers.IO) { renderPdfPage(context, filePath, pageIndex, 1440) }
        failed = result == null
        value = result
    }
    Box(
        modifier = modifier
            .background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.92f))
            .pointerInput(pageIndex) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.size >= 2) {
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            val newScale = (scale * zoom).coerceIn(1f, 4f)
                            scale = newScale
                            val maxX = size.width * (newScale - 1f) / 2f
                            val maxY = size.height * (newScale - 1f) / 2f
                            offset = Offset((offset.x + pan.x).coerceIn(-maxX, maxX), (offset.y + pan.y).coerceIn(-maxY, maxY))
                            event.changes.forEach { it.consume() }
                        } else if (pressed.size == 1 && scale > 1f) {
                            val change = pressed.first()
                            val delta = change.position - change.previousPosition
                            val maxX = size.width * (scale - 1f) / 2f
                            val maxY = size.height * (scale - 1f) / 2f
                            offset = Offset((offset.x + delta.x).coerceIn(-maxX, maxX), (offset.y + delta.y).coerceIn(-maxY, maxY))
                            change.consume()
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center
    ) {
        when {
            failed -> Text(
                stringResource(R.string.pdf_page_error), style = MaterialTheme.typography.bodyMedium,
                color = androidx.compose.ui.graphics.Color.DarkGray, textAlign = TextAlign.Center,
                modifier = Modifier.padding(24.dp)
            )
            bitmap == null -> CircularProgressIndicator()
            else -> Image(
                bitmap = bitmap!!.asImageBitmap(), contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    scaleX = scale; scaleY = scale
                    translationX = offset.x; translationY = offset.y
                }
            )
        }
    }
}

private fun renderPdfPage(context: Context, filePath: String, pageIndex: Int, targetWidth: Int): Bitmap? {
    return try {
        openBookFileDescriptor(context, filePath, "r")?.use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                if (pageIndex !in 0 until renderer.pageCount) return null
                renderer.openPage(pageIndex).use { page ->
                    val width = targetWidth.coerceAtLeast(page.width)
                    val height = (width * page.height / page.width.toFloat()).coerceAtLeast(1f).toInt()
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    android.graphics.Canvas(bitmap).drawColor(AndroidColor.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            }
        } ?: return null
    } catch (_: Exception) {
        null
    }
}
