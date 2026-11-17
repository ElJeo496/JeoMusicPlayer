package com.neon.music

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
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
import kotlin.random.Random

fun buildCard(title: String, artist: String, lyric: String, cover: Bitmap?, accent: Int, accent2: Int): Bitmap {
    val w = 1080
    val h = 1920
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), 0xFF0B1F3F.toInt(), 0xFF050A14.toInt(), Shader.TileMode.CLAMP)
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
    p.shader = null

    val cx = w / 2f
    val cy = 640f
    val r = 330f
    p.style = Paint.Style.STROKE
    p.strokeWidth = 4f
    p.color = accent
    p.alpha = 90
    c.drawCircle(cx, cy, r + 120f, p)
    p.strokeWidth = 6f
    p.color = accent2
    p.alpha = 160
    p.pathEffect = DashPathEffect(floatArrayOf(6f, 24f), 0f)
    c.drawCircle(cx, cy, r + 70f, p)
    p.pathEffect = null

    p.style = Paint.Style.FILL
    p.alpha = 255
    val path = Path()
    path.addCircle(cx, cy, r, Path.Direction.CW)
    c.save()
    c.clipPath(path)
    if (cover != null) {
        c.drawBitmap(cover, null, RectF(cx - r, cy - r, cx + r, cy + r), p)
    } else {
        p.color = 0xFF16222C.toInt()
        c.drawCircle(cx, cy, r, p)
    }
    c.restore()
    p.style = Paint.Style.STROKE
    p.strokeWidth = 8f
    p.color = accent
    c.drawCircle(cx, cy, r, p)

    p.style = Paint.Style.FILL
    val rnd = Random(title.hashCode())
    val n = 41
    val bw = (w - 160f) / n
    val my = 1230f
    for (i in 0 until n) {
        val env = Math.exp(-Math.pow((i - n / 2.0) / (n / 3.2), 2.0)).toFloat()
        val a = (0.2f + 0.8f * rnd.nextFloat()) * env * 130f + 4f
        p.shader = LinearGradient(0f, my - a, 0f, my + a, accent, accent2, Shader.TileMode.CLAMP)
        c.drawRect(80f + i * bw + 3f, my - a, 80f + (i + 1) * bw - 3f, my + a, p)
    }
    p.shader = null

    val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
    tp.typeface = Typeface.MONOSPACE
    tp.textAlign = Paint.Align.CENTER
    tp.color = 0xFFCCFFEE.toInt()
    tp.textSize = 58f
    tp.isFakeBoldText = true
    c.drawText(TextUtils.ellipsize(title, tp, w - 140f, TextUtils.TruncateAt.END).toString(), cx, 1480f, tp)
    tp.isFakeBoldText = false
    tp.color = 0xFF99AABB.toInt()
    tp.textSize = 40f
    c.drawText(TextUtils.ellipsize(artist, tp, w - 140f, TextUtils.TruncateAt.END).toString(), cx, 1550f, tp)
    if (lyric.isNotBlank()) {
        tp.textAlign = Paint.Align.LEFT
        tp.color = accent
        tp.textSize = 44f
        val sl = StaticLayout.Builder.obtain(lyric, 0, lyric.length, tp, w - 200)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setMaxLines(3)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
        c.save()
        c.translate(100f, 1620f)
        sl.draw(c)
        c.restore()
    }
    tp.textAlign = Paint.Align.CENTER
    tp.textSize = 30f
    tp.color = 0xFF778899.toInt()
    c.drawText("neon music · escuchando ahora", cx, 1860f, tp)
    return bmp
}

fun shareCard(ctx: Context, bmp: Bitmap) {
    val dir = File(ctx.cacheDir, "share")
    dir.mkdirs()
    val f = File(dir, "neon_card.png")
    FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
    val send = Intent(Intent.ACTION_SEND)
    send.type = "image/png"
    send.putExtra(Intent.EXTRA_STREAM, uri)
    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(send, "Compartir lo que escucho"))
}
