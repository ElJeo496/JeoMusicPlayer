package com.neon.music

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.widget.RemoteViews
import java.io.File
import java.io.FileOutputStream

data class WState(
    val title: String = "", val artist: String = "", val lyric: String = "",
    val pos: Long = 0, val dur: Long = 0, val playing: Boolean = false,
    val shuffle: Boolean = false, val fav: Boolean = false, val cover: Bitmap? = null
)

class PlayerWidget : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        val sp = ctx.getSharedPreferences("jeo_widget", Context.MODE_PRIVATE)
        val f = File(ctx.cacheDir, "widget_cover.jpg")
        val st = WState(
            sp.getString("t", "") ?: "", sp.getString("a", "") ?: "", sp.getString("l", "") ?: "",
            sp.getLong("pos", 0L), sp.getLong("dur", 0L), sp.getBoolean("p", false),
            sp.getBoolean("s", false), sp.getBoolean("f", false),
            if (f.exists()) BitmapFactory.decodeFile(f.path) else null
        )
        for (id in ids) mgr.updateAppWidget(id, views(ctx, st))
    }

    companion object {
        private val NEON = Color.parseColor("#19B5FF")
        private val DIM = Color.parseColor("#778899")

        private fun time(ms: Long): String = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

        private fun fillProgress(v: RemoteViews, st: WState) {
            v.setTextViewText(R.id.w_lyric, st.lyric)
            v.setTextViewText(R.id.w_pos, time(st.pos))
            v.setTextViewText(R.id.w_dur, time(st.dur))
            val pr = if (st.dur > 0) (st.pos * 1000 / st.dur).toInt().coerceIn(0, 1000) else 0
            v.setProgressBar(R.id.w_bar, 1000, pr, false)
        }

        private fun svc(ctx: Context, action: String, code: Int): PendingIntent =
            PendingIntent.getService(
                ctx, code, Intent(ctx, PlaybackService::class.java).setAction(action),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

        fun views(ctx: Context, st: WState): RemoteViews {
            val v = RemoteViews(ctx.packageName, R.layout.widget_player)
            v.setTextViewText(R.id.w_title, if (st.title.isEmpty()) "Neon Music" else st.title)
            v.setTextViewText(R.id.w_artist, if (st.title.isEmpty()) "reproduce algo para empezar" else st.artist)
            fillProgress(v, st)
            v.setTextViewText(R.id.w_play, if (st.playing) "||" else "▶")
            v.setTextColor(R.id.w_shuf, if (st.shuffle) NEON else DIM)
            v.setTextViewText(R.id.w_fav, if (st.fav) "♥" else "♡")
            v.setTextColor(R.id.w_fav, if (st.fav) NEON else DIM)
            if (st.cover != null) v.setImageViewBitmap(R.id.w_cover, st.cover)
            v.setOnClickPendingIntent(R.id.w_shuf, svc(ctx, "jeo.SHUFFLE", 5))
            v.setOnClickPendingIntent(R.id.w_prev, svc(ctx, "jeo.PREV", 3))
            v.setOnClickPendingIntent(R.id.w_play, svc(ctx, "jeo.PLAYPAUSE", 1))
            v.setOnClickPendingIntent(R.id.w_next, svc(ctx, "jeo.NEXT", 2))
            v.setOnClickPendingIntent(R.id.w_fav, svc(ctx, "jeo.FAV", 6))
            val add = PendingIntent.getActivity(
                ctx, 7, Intent(ctx, MainActivity::class.java).putExtra("jeo_action", "addToList"),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            v.setOnClickPendingIntent(R.id.w_add, add)
            val open = PendingIntent.getActivity(
                ctx, 4, Intent(ctx, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            v.setOnClickPendingIntent(R.id.w_root, open)
            return v
        }

        private fun ids(ctx: Context): IntArray =
            AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, PlayerWidget::class.java))

        fun count(ctx: Context): Int = ids(ctx).size

        fun saveCover(ctx: Context, cover: Bitmap?) {
            val f = File(ctx.cacheDir, "widget_cover.jpg")
            try {
                if (cover != null) FileOutputStream(f).use { cover.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                else f.delete()
            } catch (e: Exception) { }
        }

        fun render(ctx: Context, st: WState) {
            ctx.getSharedPreferences("jeo_widget", Context.MODE_PRIVATE).edit()
                .putString("t", st.title).putString("a", st.artist).putString("l", st.lyric)
                .putLong("pos", st.pos).putLong("dur", st.dur).putBoolean("p", st.playing)
                .putBoolean("s", st.shuffle).putBoolean("f", st.fav).apply()
            val all = ids(ctx)
            if (all.isEmpty()) return
            AppWidgetManager.getInstance(ctx).updateAppWidget(all, views(ctx, st))
        }

        fun partial(ctx: Context, st: WState) {
            val all = ids(ctx)
            if (all.isEmpty()) return
            val v = RemoteViews(ctx.packageName, R.layout.widget_player)
            fillProgress(v, st)
            AppWidgetManager.getInstance(ctx).partiallyUpdateAppWidget(all, v)
        }
    }
}
