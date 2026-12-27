package com.booknest.app.tts

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.booknest.app.MainActivity
import com.booknest.app.R

/** Home-screen widget with prev / play-pause / next / stop controls for live TTS. */
class TtsWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateWidgets(context, appWidgetManager, appWidgetIds, TtsController.state.value)
    }

    companion object {
        fun update(context: Context, state: TtsUiState) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, TtsWidgetProvider::class.java))
            if (ids.isEmpty()) return
            updateWidgets(context, manager, ids, state)
        }

        private fun updateWidgets(
            context: Context,
            manager: AppWidgetManager,
            ids: IntArray,
            state: TtsUiState
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_tts)
            val active = state.bookId != null
            views.setViewVisibility(R.id.widget_controls, if (active) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_idle, if (active) View.GONE else View.VISIBLE)
            if (active) {
                views.setTextViewText(R.id.widget_title, state.bookTitle.ifBlank { context.getString(R.string.app_name) })
                val page = state.readerPage
                val total = state.readerPageTotal
                val subtitle = if (page != null && total != null && total > 0) {
                    context.getString(R.string.reader_page_of, page, total)
                } else {
                    state.author.ifBlank { context.getString(R.string.tts_title) }
                }
                views.setTextViewText(R.id.widget_subtitle, subtitle)
                val playing = state.isPlaying || state.isPreparing
                views.setImageViewResource(R.id.widget_play, if (playing) R.drawable.ic_widget_pause else R.drawable.ic_widget_play)
                views.setOnClickPendingIntent(
                    R.id.widget_play,
                    serviceIntent(context, if (playing) TtsService.ACTION_PAUSE else TtsService.ACTION_RESUME, 103)
                )
                views.setOnClickPendingIntent(R.id.widget_prev, serviceIntent(context, TtsService.ACTION_PREV, 101))
                views.setOnClickPendingIntent(R.id.widget_next, serviceIntent(context, TtsService.ACTION_NEXT, 102))
                views.setOnClickPendingIntent(R.id.widget_stop, serviceIntent(context, TtsService.ACTION_STOP, 104))
                views.setOnClickPendingIntent(R.id.widget_root, openAppIntent(context, state.bookId))
            } else {
                views.setTextViewText(R.id.widget_title, context.getString(R.string.app_name))
                views.setTextViewText(R.id.widget_subtitle, context.getString(R.string.tts_widget_idle))
                views.setOnClickPendingIntent(R.id.widget_root, openAppIntent(context, null))
            }
            ids.forEach { manager.updateAppWidget(it, views) }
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
                context, 201, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
