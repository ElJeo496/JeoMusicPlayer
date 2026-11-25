package com.neon.music

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import kotlin.math.sin
import kotlin.random.Random

/** Capa fija de la tarjeta (espacio de diseño 1080x1920). */
fun drawStatic(c: Canvas, title: String, artist: String, album: String, cover: Bitmap?, accent2: Int, info: String) {
    val w = 1080
    val h = 1920
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.isFilterBitmap = true
    c.drawColor(0xFF050A14.toInt())
    if (cover != null) {
        val small = Bitmap.createScaledBitmap(cover, 24, 24, true)
        p.alpha = 150
        c.drawBitmap(small, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), p)
        p.alpha = 255
    }
    p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), 0xAA050A14.toInt(), 0xF0050A14.toInt(), Shader.TileMode.CLAMP)
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
    p.shader = null

    val cx = w / 2f
    val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
    tp.typeface = Typeface.MONOSPACE
    tp.textAlign = Paint.Align.CENTER
    tp.color = 0xCCFFFFFF.toInt()
    tp.textSize = 36f
    c.drawText(TextUtils.ellipsize(album, tp, w - 300f, TextUtils.TruncateAt.END).toString(), cx, 130f, tp)

    val rect = RectF(120f, 200f, 960f, 1040f)
    val clip = Path()
    clip.addRoundRect(rect, 64f, 64f, Path.Direction.CW)
    c.save()
    c.clipPath(clip)
    if (cover != null) {
        c.drawBitmap(cover, null, rect, p)
    } else {
        p.color = 0xFF16222C.toInt()
        c.drawRect(rect, p)
    }
    c.restore()
    p.style = Paint.Style.STROKE
    p.strokeWidth = 3f
    p.color = 0x55FFFFFF
    c.drawRoundRect(rect, 64f, 64f, p)
    p.style = Paint.Style.FILL

    tp.color = 0xFFE8F6FF.toInt()
    tp.textSize = 66f
    tp.isFakeBoldText = true
    c.drawText(TextUtils.ellipsize(title, tp, w - 140f, TextUtils.TruncateAt.END).toString(), cx, 1135f, tp)
    tp.isFakeBoldText = false
    tp.color = accent2
    tp.textSize = 44f
    c.drawText(TextUtils.ellipsize(artist, tp, w - 140f, TextUtils.TruncateAt.END).toString(), cx, 1205f, tp)

    if (info.isNotBlank()) {
        tp.color = 0xBBFFFFFF.toInt()
        tp.textSize = 30f
        val tw = tp.measureText(info)
        val chip = RectF(cx - tw / 2f - 32f, 1245f, cx + tw / 2f + 32f, 1305f)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 3f
        p.color = 0x66FFFFFF
        c.drawRoundRect(chip, 30f, 30f, p)
        p.style = Paint.Style.FILL
        c.drawText(info, cx, 1285f, tp)
    }
    tp.textAlign = Paint.Align.CENTER
    tp.textSize = 28f
    tp.color = 0xFF778899.toInt()
    c.drawText("MusicIvJe · escuchando ahora", cx, 1860f, tp)
}

/** Capa que cambia en cada cuadro: onda, progreso, tiempos y letra. */
fun drawDynamic(
    c: Canvas, seed: Int, lyric: String, accent: Int, wave: FloatArray?, progress: Float,
    pos: Long, dur: Long, anim: Float?, glow: Float
) {
    val w = 1080
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    if (glow > 0f) {
        p.style = Paint.Style.STROKE
        p.strokeWidth = 6f
        p.color = accent
        p.alpha = (40 + 110 * glow).toInt()
        c.drawRoundRect(RectF(112f, 192f, 968f, 1048f), 70f, 70f, p)
        p.style = Paint.Style.FILL
    }
    val n = 90
    val src: FloatArray = wave ?: FloatArray(n) { i -> 0.3f + 0.5f * Random(seed + i).nextFloat() }
    val bw = (w - 180f) / n
    val my = 1470f
    for (i in 0 until n) {
        var v = src[(i * src.size / n).coerceAtMost(src.size - 1)]
        if (anim != null) v = (v * (1f + 0.15f * sin(anim * 4f + i * 0.45f))).coerceAtMost(1f)
        val hh = v * 75f + 4f
        p.color = if (i.toFloat() / n <= progress) accent else 0x59FFFFFF
        c.drawRect(90f + i * bw + bw * 0.2f, my - hh, 90f + i * bw + bw * 0.8f, my + hh, p)
    }
    p.color = 0xFFFFFFFF.toInt()
    val px = 90f + progress * (w - 180f)
    c.drawRect(px - 2f, my - 92f, px + 2f, my + 92f, p)

    val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
    tp.typeface = Typeface.MONOSPACE
    tp.color = 0xB3FFFFFF.toInt()
    tp.textSize = 30f
    tp.textAlign = Paint.Align.LEFT
    c.drawText(fmt(pos / 1000), 90f, 1610f, tp)
    tp.textAlign = Paint.Align.RIGHT
    c.drawText(fmt(dur / 1000), w - 90f, 1610f, tp)

    if (lyric.isNotBlank()) {
        tp.textAlign = Paint.Align.LEFT
        tp.color = accent
        tp.textSize = 44f
        val sl = StaticLayout.Builder.obtain(lyric, 0, lyric.length, tp, w - 200)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setMaxLines(2)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
        c.save()
        c.translate(100f, 1665f)
        sl.draw(c)
        c.restore()
    }
}

fun buildCard(
    title: String, artist: String, album: String, lyric: String, cover: Bitmap?,
    accent: Int, accent2: Int, info: String, wave: FloatArray?, progress: Float, pos: Long, dur: Long
): Bitmap {
    val bmp = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    drawStatic(c, title, artist, album, cover, accent2, info)
    drawDynamic(c, title.hashCode(), lyric, accent, wave, progress, pos, dur, null, 0f)
    return bmp
}

fun shareCard(ctx: Context, bmp: Bitmap) {
    val dir = File(ctx.cacheDir, "share")
    dir.mkdirs()
    dir.listFiles()?.forEach { if (it.name.endsWith(".png")) it.delete() }
    val f = File(dir, "card_" + System.currentTimeMillis() + ".png")
    FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
    val send = Intent(Intent.ACTION_SEND)
    send.type = "image/png"
    send.putExtra(Intent.EXTRA_STREAM, uri)
    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(send, "Compartir lo que escucho"))
}

fun shareVideo(ctx: Context, f: File) {
    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
    val send = Intent(Intent.ACTION_SEND)
    send.type = "video/mp4"
    send.putExtra(Intent.EXTRA_STREAM, uri)
    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(send, "Compartir video"))
}
