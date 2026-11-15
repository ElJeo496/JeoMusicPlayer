package com.neon.music

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.RemoteViews
import java.io.File
import java.io.FileOutputStream

class PlayerWidget : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        val sp = ctx.getSharedPreferences("jeo_widget", Context.MODE_PRIVATE)
        val f = File(ctx.cacheDir, "widget_cover.jpg")
        val cover = if (f.exists()) BitmapFactory.decodeFile(f.path) else null
        for (id in ids) {
            mgr.updateAppWidget(
                id,
                views(ctx, sp.getString("t", "") ?: "", sp.getString("a", "") ?: "", sp.getBoolean("p", false), cover)
            )
        }
    }

    companion object {
        fun views(ctx: Context, title: String, artist: String, playing: Boolean, cover: Bitmap?): RemoteViews {
            val v = RemoteViews(ctx.packageName, R.layout.widget_player)
            v.setTextViewText(R.id.w_title, if (title.isEmpty()) "Neon Music" else title)
            v.setTextViewText(R.id.w_artist, if (title.isEmpty()) "toca para abrir" else artist)
            v.setTextViewText(R.id.w_play, if (playing) "||" else "▶")
            if (cover != null) v.setImageViewBitmap(R.id.w_cover, cover)
            v.setOnClickPendingIntent(R.id.w_play, svc(ctx, "jeo.PLAYPAUSE", 1))
            v.setOnClickPendingIntent(R.id.w_next, svc(ctx, "jeo.NEXT", 2))
            v.setOnClickPendingIntent(R.id.w_prev, svc(ctx, "jeo.PREV", 3))
            val open = PendingIntent.getActivity(
                ctx, 4, Intent(ctx, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            v.setOnClickPendingIntent(R.id.w_root, open)
            return v
        }

        private fun svc(ctx: Context, action: String, code: Int): PendingIntent =
            PendingIntent.getService(
                ctx, code, Intent(ctx, PlaybackService::class.java).setAction(action),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

        fun render(ctx: Context, title: String, artist: String, playing: Boolean, cover: Bitmap?) {
            ctx.getSharedPreferences("jeo_widget", Context.MODE_PRIVATE).edit()
                .putString("t", title).putString("a", artist).putBoolean("p", playing).apply()
            val f = File(ctx.cacheDir, "widget_cover.jpg")
            try {
                if (cover != null) FileOutputStream(f).use { cover.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                else f.delete()
            } catch (e: Exception) { }
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, PlayerWidget::class.java))
            for (id in ids) mgr.updateAppWidget(id, views(ctx, title, artist, playing, cover))
        }
    }
}
