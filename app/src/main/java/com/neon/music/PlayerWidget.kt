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

data class WState(
    val title: String = "", val artist: String = "", val lyric: String = "",
    val pos: Long = 0, val dur: Long = 0, val playing: Boolean = false,
    val shuffle: Boolean = false, val fav: Boolean = false, val cover: Bitmap? = null
)

class PlayerWidget : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        val st = lastState(ctx)
        for (id in ids) mgr.updateAppWidget(id, views(ctx, st))
    }

    companion object {
        private val ACCENTS = intArrayOf(0xFF19B5FF.toInt(), 0xFFFF7A1A.toInt(), 0xFF39FF88.toInt(), 0xFFFFFFFF.toInt())
        private val DIM = 0xFF778899.toInt()

        private fun time(ms: Long): String = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

        fun lastState(ctx: Context): WState {
            val sp = ctx.getSharedPreferences("jeo_widget", Context.MODE_PRIVATE)
            val f = File(ctx.cacheDir, "widget_cover.jpg")
            return WState(
                sp.getString("t", "") ?: "", sp.getString("a", "") ?: "", sp.getString("l", "") ?: "",
                sp.getLong("pos", 0L), sp.getLong("dur", 0L), sp.getBoolean("p", false),
                sp.getBoolean("s", false), sp.getBoolean("f", false),
                if (f.exists()) BitmapFactory.decodeFile(f.path) else null
            )
        }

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
            val sp = ctx.getSharedPreferences("jeo", Context.MODE_PRIVATE)
            val style = sp.getInt("wstyle", 0)
            val acc = ACCENTS[sp.getInt("waccent", 0).coerceIn(0, ACCENTS.size - 1)]
            val bg = when (style) {
                1 -> R.drawable.widget_bg_clear
                2 -> R.drawable.widget_bg_light
                else -> R.drawable.widget_bg
            }
            val titleC = if (style == 0) 0xFFCCFFEE.toInt() else 0xFFFFFFFF.toInt()
            val artistC = if (style == 0) DIM else 0xCCFFFFFF.toInt()

            val v = RemoteViews(ctx.packageName, R.layout.widget_player)
            v.setInt(R.id.w_root, "setBackgroundResource", bg)
            v.setTextViewText(R.id.w_title, if (st.title.isEmpty()) "MusicIvJe" else st.title)
            v.setTextViewText(R.id.w_artist, if (st.title.isEmpty()) "reproduce algo para empezar" else st.artist)
            v.setTextColor(R.id.w_title, titleC)
            v.setTextColor(R.id.w_artist, artistC)
            v.setTextColor(R.id.w_lyric, acc)
            v.setTextColor(R.id.w_prev, acc)
            v.setTextColor(R.id.w_play, acc)
            v.setTextColor(R.id.w_next, acc)
            v.setTextColor(R.id.w_add, acc)
            v.setTextColor(R.id.w_dl, acc)
            fillProgress(v, st)
            v.setTextViewText(R.id.w_play, if (st.playing) "||" else "▶")
            v.setTextColor(R.id.w_shuf, if (st.shuffle) acc else artistC)
            v.setTextViewText(R.id.w_fav, if (st.fav) "♥" else "♡")
            v.setTextColor(R.id.w_fav, if (st.fav) acc else artistC)
            if (st.cover != null) v.setImageViewBitmap(R.id.w_cover, st.cover)
            v.setOnClickPendingIntent(R.id.w_shuf, svc(ctx, "jeo.SHUFFLE", 5))
            v.setOnClickPendingIntent(R.id.w_prev, svc(ctx, "jeo.PREV", 3))
            v.setOnClickPendingIntent(R.id.w_play, svc(ctx, "jeo.PLAYPAUSE", 1))
            v.setOnClickPendingIntent(R.id.w_next, svc(ctx, "jeo.NEXT", 2))
            v.setOnClickPendingIntent(R.id.w_fav, svc(ctx, "jeo.FAV", 6))
            v.setOnClickPendingIntent(R.id.w_dl, svc(ctx, "jeo.DL", 8))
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

        /** Vuelve a dibujar todos los widgets con el último estado guardado (por ejemplo al cambiar de estilo). */
        fun refresh(ctx: Context) {
            val all = ids(ctx)
            if (all.isEmpty()) return
            AppWidgetManager.getInstance(ctx).updateAppWidget(all, views(ctx, lastState(ctx)))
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
