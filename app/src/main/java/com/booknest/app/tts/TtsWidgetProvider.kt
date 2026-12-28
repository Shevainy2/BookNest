package com.booknest.app.tts

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.View
import android.widget.RemoteViews
import com.booknest.app.MainActivity
import com.booknest.app.R
import com.booknest.app.data.local.BookEntity
import com.booknest.app.data.local.ReadingProgressEntity
import com.booknest.app.data.local.hasReadableFile
import com.booknest.app.data.repository.LibraryRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

@EntryPoint
@InstallIn(SingletonComponent::class)
interface TtsWidgetEntryPoint {
    fun libraryRepository(): LibraryRepository
}

private data class WidgetDisplay(
    val bookId: String?,
    val header: String,
    val title: String,
    val author: String,
    val subtitle: String,
    val coverPath: String?,
    val active: Boolean,
    val playing: Boolean,
    val progress: Float
)

/** Home-screen widget: cover of the current book + controls / quick TTS start. */
class TtsWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateFromStateOrLibrary(context.applicationContext, TtsController.state.value)
    }

    companion object {
        private val generation = AtomicLong(0)
        @Volatile private var cachedCoverPath: String? = null
        @Volatile private var cachedCover: Bitmap? = null

        fun update(context: Context, state: TtsUiState) {
            updateFromStateOrLibrary(context.applicationContext, state)
        }

        private fun updateFromStateOrLibrary(context: Context, state: TtsUiState) {
            val gen = generation.incrementAndGet()
            if (state.bookId != null) {
                val page = state.readerPage
                val total = state.readerPageTotal
                val subtitle = if (page != null && total != null && total > 0) {
                    context.getString(R.string.reader_page_of, page, total)
                } else {
                    context.getString(R.string.tts_title)
                }
                val finished = !state.isPlaying && !state.isPreparing && !state.isPaused
                val progress = when {
                    state.paragraphCount > 0 && finished -> 1f
                    state.paragraphCount > 0 -> state.paragraphIndex.toFloat() / state.paragraphCount
                    else -> 0f
                }.coerceIn(0f, 1f)
                apply(context, WidgetDisplay(
                    bookId = state.bookId, header = context.getString(R.string.continue_reading_active),
                    title = state.bookTitle.ifBlank { context.getString(R.string.app_name) },
                    author = state.author, subtitle = subtitle, coverPath = state.coverPath, active = true,
                    playing = state.isPlaying || state.isPreparing, progress = progress
                ))
                return
            }
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                val reading = currentReading(context)
                if (gen != generation.get()) return@launch
                val display = if (reading != null) {
                    val (book, history) = reading
                    val page = history?.page?.takeIf { it > 0 }
                    val total = history?.totalPages?.takeIf { it > 0 }
                    val subtitle = when {
                        page != null && total != null -> context.getString(R.string.reader_page_of, page, total)
                        page != null -> context.getString(R.string.tts_widget_page, page)
                        else -> context.getString(R.string.tts_ready)
                    }
                    WidgetDisplay(
                        bookId = book.id, header = context.getString(R.string.continue_reading),
                        title = book.title, author = book.author,
                        subtitle = subtitle,
                        coverPath = book.coverPath, active = false, playing = false,
                        progress = book.progress.coerceIn(0f, 1f)
                    )
                } else {
                    WidgetDisplay(
                        null, context.getString(R.string.app_name), context.getString(R.string.tts_widget_idle),
                        "", "", null, false, false, 0f
                    )
                }
                withContext(Dispatchers.Main) {
                    if (gen == generation.get()) apply(context, display)
                }
            }
        }

        private suspend fun currentReading(context: Context): Pair<BookEntity, ReadingProgressEntity?>? {
            return runCatching {
                val repository = EntryPointAccessors.fromApplication(
                    context.applicationContext, TtsWidgetEntryPoint::class.java
                ).libraryRepository()
                val books = repository.getAllBooks().filter { it.hasReadableFile() }
                val book = books.filter { it.status == com.booknest.app.domain.model.STATUS_READING && it.progress < 0.999f }
                    .maxByOrNull { it.lastOpenedAt ?: it.addedAt }
                    ?: books.filter {
                        it.progress > 0f && it.status != com.booknest.app.domain.model.STATUS_FINISHED
                    }.maxByOrNull { it.lastOpenedAt ?: it.addedAt }
                book?.let { it to repository.latestReadingProgress(it.id) }
            }.getOrNull()
        }

        private fun apply(context: Context, display: WidgetDisplay) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, TtsWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val views = RemoteViews(context.packageName, R.layout.widget_tts)
            val dark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            val controlTint = if (dark) 0xFFFFF4E4.toInt() else 0xFF62524C.toInt()
            views.setInt(
                R.id.widget_root, "setBackgroundResource",
                if (dark) R.drawable.widget_tts_background else R.drawable.widget_tts_background_light
            )
            views.setInt(
                R.id.widget_play, "setBackgroundResource",
                if (dark) R.drawable.widget_play_button_bg else R.drawable.widget_play_button_bg_light
            )
            views.setInt(
                R.id.widget_prev, "setBackgroundResource",
                if (dark) R.drawable.widget_button_bg else R.drawable.widget_button_bg_light
            )
            views.setInt(
                R.id.widget_next, "setBackgroundResource",
                if (dark) R.drawable.widget_button_bg else R.drawable.widget_button_bg_light
            )
            views.setInt(
                R.id.widget_stop, "setBackgroundResource",
                if (dark) R.drawable.widget_stop_button_bg else R.drawable.widget_stop_button_bg_light
            )
            views.setInt(R.id.widget_prev, "setColorFilter", controlTint)
            views.setInt(R.id.widget_next, "setColorFilter", controlTint)
            views.setInt(R.id.widget_stop, "setColorFilter", controlTint)
            views.setInt(R.id.widget_play, "setColorFilter", 0xFFFFFFFF.toInt())
            val titleColor = if (dark) 0xFFFFF1E0.toInt() else 0xFF2C2224.toInt()
            val secondaryColor = if (dark) 0xFFE1D0EA.toInt() else 0xFF62524C.toInt()
            val subtitleColor = if (dark) 0xFFC6A9D4.toInt() else 0xFF62524C.toInt()
            views.setTextColor(R.id.widget_header, titleColor)
            views.setTextColor(R.id.widget_title, titleColor)
            views.setTextColor(R.id.widget_author, secondaryColor)
            views.setTextColor(R.id.widget_subtitle, subtitleColor)
            views.setTextViewText(R.id.widget_header, display.header)
            views.setTextViewText(R.id.widget_title, display.title)
            views.setTextViewText(R.id.widget_author, display.author)
            views.setTextViewText(R.id.widget_subtitle, display.subtitle)
            val percent = (display.progress.coerceIn(0f, 1f) * 100).roundToInt()
            views.setProgressBar(R.id.widget_reading_progress, 1000, (percent * 10).coerceIn(0, 1000), false)
            views.setContentDescription(
                R.id.widget_reading_progress,
                context.getString(R.string.tts_widget_progress, percent)
            )
            views.setContentDescription(
                R.id.widget_play,
                context.getString(if (display.active && display.playing) R.string.tts_pause else R.string.tts_resume)
            )
            val cover = loadCover(display.coverPath)
            if (cover != null) views.setImageViewBitmap(R.id.widget_cover, cover)
            else views.setImageViewResource(R.id.widget_cover, R.drawable.ic_stat_book)

            if (display.bookId == null) {
                views.setViewVisibility(R.id.widget_controls, View.GONE)
                views.setViewVisibility(R.id.widget_reading_progress, View.GONE)
                views.setOnClickPendingIntent(R.id.widget_root, openAppIntent(context, null))
            } else {
                views.setViewVisibility(R.id.widget_controls, View.VISIBLE)
                views.setViewVisibility(R.id.widget_reading_progress, View.VISIBLE)
                views.setOnClickPendingIntent(R.id.widget_root, openAppIntent(context, display.bookId))
                if (display.active) {
                    views.setViewVisibility(R.id.widget_prev, View.VISIBLE)
                    views.setViewVisibility(R.id.widget_next, View.VISIBLE)
                    views.setViewVisibility(R.id.widget_stop, View.VISIBLE)
                    views.setImageViewResource(R.id.widget_play, if (display.playing) R.drawable.ic_widget_pause else R.drawable.ic_widget_play)
                    views.setOnClickPendingIntent(
                        R.id.widget_play,
                        serviceIntent(context, if (display.playing) TtsService.ACTION_PAUSE else TtsService.ACTION_RESUME, 103)
                    )
                    views.setOnClickPendingIntent(R.id.widget_prev, serviceIntent(context, TtsService.ACTION_PREV, 101))
                    views.setOnClickPendingIntent(R.id.widget_next, serviceIntent(context, TtsService.ACTION_NEXT, 102))
                    views.setOnClickPendingIntent(R.id.widget_stop, serviceIntent(context, TtsService.ACTION_STOP, 104))
                } else {
                    // No live TTS session: show only Play; opening the narration screen
                    // starts the saved reading position automatically via its existing flow.
                    views.setViewVisibility(R.id.widget_prev, View.GONE)
                    views.setViewVisibility(R.id.widget_next, View.GONE)
                    views.setViewVisibility(R.id.widget_stop, View.GONE)
                    views.setImageViewResource(R.id.widget_play, R.drawable.ic_widget_play)
                    views.setOnClickPendingIntent(R.id.widget_play, openAppIntent(context, display.bookId))
                }
            }
            ids.forEach { manager.updateAppWidget(it, views) }
        }

        private fun loadCover(path: String?): Bitmap? {
            if (path.isNullOrBlank()) return null
            if (path == cachedCoverPath) return cachedCover
            return runCatching {
                val file = File(path)
                if (!file.isFile) return null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= 160 && bounds.outHeight / (sample * 2) >= 200) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                BitmapFactory.decodeFile(path, opts)?.also {
                    cachedCoverPath = path
                    cachedCover = it
                }
            }.getOrNull()
        }

        private fun serviceIntent(context: Context, action: String, requestCode: Int): PendingIntent {
            val intent = Intent(context, TtsService::class.java).setAction(action)
            return PendingIntent.getService(
                context, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun openAppIntent(context: Context, bookId: String?): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                if (bookId != null) putExtra(MainActivity.EXTRA_OPEN_TTS_BOOK, bookId)
            }
            return PendingIntent.getActivity(
                context, if (bookId == null) 201 else 202, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
