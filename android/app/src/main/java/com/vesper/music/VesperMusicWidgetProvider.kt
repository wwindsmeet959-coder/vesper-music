package com.vesper.music

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.vesper.music.data.VesperStore

class VesperMusicWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = update(context, manager, ids)

    companion object {
        const val ACTION_OPEN = "com.vesper.music.widget.OPEN"
        const val ACTION_TOGGLE = "com.vesper.music.widget.TOGGLE"
        const val ACTION_NEXT = "com.vesper.music.widget.NEXT"

        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, VesperMusicWidgetProvider::class.java))
            if (ids.isNotEmpty()) update(context, manager, ids)
        }

        private fun update(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val state = VesperStore(context).load()
            val track = state.lastQueue.getOrNull(state.lastQueueIndex)
            ids.forEach { widgetId ->
                val views = RemoteViews(context.packageName, R.layout.vesper_music_widget).apply {
                    setTextViewText(R.id.widget_title, track?.title ?: "Vesper")
                    setTextViewText(R.id.widget_artist, track?.artist ?: "Your music, ready")
                    setOnClickPendingIntent(R.id.widget_open, activityIntent(context, ACTION_OPEN, widgetId * 2))
                    setOnClickPendingIntent(R.id.widget_toggle, activityIntent(context, ACTION_TOGGLE, widgetId * 3))
                    setOnClickPendingIntent(R.id.widget_next, activityIntent(context, ACTION_NEXT, widgetId * 2 + 1))
                }
                manager.updateAppWidget(widgetId, views)
            }
        }

        private fun activityIntent(context: Context, action: String, requestCode: Int): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).setAction(action)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            return PendingIntent.getActivity(context, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
    }
}
