package com.neon.music

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.util.Size
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.min
import kotlin.math.sin

data class Lrc(val t: Long, val text: String)

fun parseLrc(txt: String): List<Lrc> {
    val re = Regex("\\[(\\d+):(\\d+)(?:[.:](\\d+))?]")
    val out = mutableListOf<Lrc>()
    for (line in txt.lines()) {
        val ms = re.findAll(line).toList()
        if (ms.isEmpty()) continue
        val text = line.replace(re, "").trim()
        for (m in ms) {
            val frac = m.groupValues[3]
            val msv = if (frac.isEmpty()) 0L else frac.padEnd(3, '0').take(3).toLong()
            out.add(Lrc(m.groupValues[1].toLong() * 60000 + m.groupValues[2].toLong() * 1000 + msv, text))
        }
    }
    return out.sortedBy { it.t }
}

fun readLyrics(path: String): String? {
    if (path.isEmpty()) return null
    return try {
        val f = File(path.substringBeforeLast('.', path) + ".lrc")
        if (f.exists()) f.readText() else null
    } catch (e: Exception) { null }
}

suspend fun loadCover(ctx: Context, id: Long): Bitmap? = withContext(Dispatchers.IO) {
    val mine = File(File(ctx.filesDir, "covers"), "$id.jpg")
    val custom = if (mine.exists()) android.graphics.BitmapFactory.decodeFile(mine.path) else null
    if (custom != null) custom
    else try {
        if (Build.VERSION.SDK_INT >= 29)
            ctx.contentResolver.loadThumbnail(ContentUris.withAppendedId(AUDIO_URI, id), Size(600, 600), null)
        else null
    } catch (e: Exception) { null }
}

fun colorAt(c: List<Color>, f: Float): Color {
    if (c.size == 1) return c[0]
    val x = f.coerceIn(0f, 1f) * (c.size - 1)
    val i = x.toInt().coerceAtMost(c.size - 2)
    return androidx.compose.ui.graphics.lerp(c[i], c[i + 1], x - i)
}

fun amp(i: Int, t: Float): Float =
    (0.5f + 0.5f * sin(t * (2f + (i % 5) * 0.7f) + i * 1.3f)) * (0.55f + 0.45f * sin(t * 0.9f + i * 0.37f))

@Composable
fun Viz(style: Int, colors: List<Color>, playing: Boolean, speed: Float, bright: Float, modifier: Modifier) {
    var t by remember { mutableStateOf(0f) }
    LaunchedEffect(playing, speed) {
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            if (playing) t += (now - last) / 1e9f * speed
            last = now
        }
    }
    val k = if (playing) 1f else 0.08f
    Canvas(modifier) {
        val w = size.width; val h = size.height; val mid = h / 2f
        when (style) {
            0 -> {
                val n = 32; val bw = w / n
                for (i in 0 until n) {
                    val a = amp(i, t) * k; val bh = a * h * 0.95f + 3f
                    drawRect(colorAt(colors, a), Offset(i * bw + 2f, h - bh),
                        androidx.compose.ui.geometry.Size(bw - 4f, bh), alpha = bright)
                }
            }
            1 -> for (j in 0..2) {
                val p = Path(); var x = 0f
                p.moveTo(0f, mid)
                while (x <= w) {
                    p.lineTo(x, mid + sin(x / w * 2f * PI.toFloat() * (j + 1.5f) + t * (1f + j * 0.6f)) * h * 0.3f * (0.3f + amp(j, t)) * k)
                    x += 6f
                }
                drawPath(p, colorAt(colors, j / 2f), alpha = bright, style = Stroke(width = 4f))
            }
            2 -> {
                val c = Offset(w / 2f, mid); val r0 = min(w, h) * 0.28f; val n = 48
                for (i in 0 until n) {
                    val a = i.toFloat() / n * 2f * PI.toFloat(); val len = amp(i, t) * k * min(w, h) * 0.2f + 4f
                    drawLine(colorAt(colors, i.toFloat() / n),
                        c + Offset(cos(a) * r0, sin(a) * r0), c + Offset(cos(a) * (r0 + len), sin(a) * (r0 + len)),
                        strokeWidth = 6f, cap = StrokeCap.Round, alpha = bright)
                }
            }
            3 -> {
                val p = Path(); var x = 0f
                p.moveTo(0f, mid)
                while (x <= w) {
                    val v = sin(x * 0.05f + t * 6f) + 0.5f * sin(x * 0.13f - t * 4f) + 0.3f * sin(x * 0.31f + t * 9f)
                    p.lineTo(x, mid + v * h * 0.18f * (0.3f + amp(0, t)) * k)
                    x += 4f
                }
                drawPath(p, colorAt(colors, 0.5f), alpha = bright, style = Stroke(width = 3f))
            }
            5 -> {
                val n = 41; val bw = w / n
                for (i in 0 until n) {
                    val env = exp(-(((i - n / 2f) / (n / 3.2f)).pow(2)))
                    val a = amp(i, t) * k * env * h * 0.48f + 2f
                    val col = colorAt(colors, i.toFloat() / n)
                    drawRect(col, Offset(i * bw, mid - a), GSize(bw, 2f * a), alpha = bright * 0.25f)
                    drawRect(col, Offset(i * bw + bw * 0.25f, mid - a), GSize(bw * 0.5f, 2f * a), alpha = bright)
                }
            }
            6 -> {
                val n = 71; val bw = w / n
                for (i in 0 until n) {
                    val a = amp(i, t) * k * h * 0.42f + 2f
                    drawRect(Color.White, Offset(i * bw + bw * 0.2f, mid - a), GSize(bw * 0.6f, 2f * a), alpha = bright)
                }
            }
            7 -> for (j in 0..6) {
                val p = Path(); var x = 0f
                p.moveTo(0f, mid)
                while (x <= w) {
                    val env = sin(x / w * PI.toFloat())
                    p.lineTo(x, mid + sin(x / w * 2f * PI.toFloat() * (2.2f + j * 0.12f) + t * (1f + j * 0.15f) + j * 0.35f) * h * 0.3f * (0.3f + amp(j, t)) * k * env)
                    x += 5f
                }
                drawPath(p, colorAt(colors, j / 6f), alpha = bright * (1f - j * 0.1f), style = Stroke(width = 2f))
            }
            8 -> {
                for (rep in 0..1) {
                    val base = if (rep == 0) h * 0.36f else h * 0.64f
                    val sg = if (rep == 0) 1f else -1f
                    val ma = if (rep == 0) 1f else 0.28f
                    for (j in 0..2) {
                        val p = Path(); var x = 0f
                        p.moveTo(0f, base)
                        while (x <= w) {
                            p.lineTo(x, base + sg * sin(x / w * 2f * PI.toFloat() * (1.6f + j * 0.5f) + t * (0.8f + j * 0.3f) + j * 0.9f) * h * (0.2f - j * 0.04f) * (0.4f + amp(j, t)) * k)
                            x += 6f
                        }
                        drawPath(p, colorAt(colors, j / 2f), alpha = bright * 0.45f * ma, style = Stroke(width = 26f - j * 7f, cap = StrokeCap.Round))
                    }
                }
                drawLine(colorAt(colors, 0.5f), Offset(0f, mid), Offset(w, mid), strokeWidth = 1.5f, alpha = 0.25f)
            }
            else -> for (i in 0 until 40) {
                val px = ((i * 0.618034f + t * 0.03f * (1 + i % 3)) % 1f) * w
                val py = (0.5f + 0.45f * sin(t * (0.8f + (i % 4) * 0.3f) + i)) * h
                drawCircle(colorAt(colors, i / 40f), 3f + amp(i, t) * k * 10f, Offset(px, py), alpha = bright * 0.9f)
            }
        }
    }
}

@Composable
fun LyricsView(lrc: List<Lrc>, plain: String?, pos: Long, bright: Float, blurAmt: Float,
               colors: List<Color>, hasAll: Boolean, onFind: () -> Unit, onGrant: () -> Unit) {
    if (lrc.isNotEmpty()) {
        val cur = lrc.indexOfLast { it.t <= pos }
        Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally) {
            for (k in -2..2) {
                val i = cur + k
                if (i in lrc.indices) {
                    val d = abs(k)
                    val hot = k == 0
                    Text(
                        lrc[i].text.ifEmpty { "♪" }, textAlign = TextAlign.Center,
                        color = if (hot) colorAt(colors, 0.5f) else Color(0xFF99AABB),
                        fontSize = if (hot) 20.sp else 14.sp, fontFamily = Mono,
                        fontWeight = if (hot) FontWeight.Bold else FontWeight.Normal,
                        style = if (hot) TextStyle(shadow = Shadow(colorAt(colors, 0.5f), blurRadius = 18f)) else TextStyle.Default,
                        modifier = Modifier.padding(vertical = 6.dp).alpha(bright * (1f - d * 0.22f))
                            .blur((d * blurAmt * 3f).dp)
                    )
                }
            }
        }
    } else if (plain != null) {
        Text(plain, color = Color(0xFFCCFFEE).copy(alpha = bright), fontFamily = Mono, fontSize = 13.sp,
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp))
    } else {
        Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text("sin letra (.lrc) para esta canción", color = Dim, fontFamily = Mono, fontSize = 12.sp)
            Text("[ buscar letra en línea ]", color = Neon, fontFamily = Mono, fontSize = 12.sp,
                modifier = Modifier.clickable { onFind() }.padding(12.dp))
            if (!hasAll) Text("[ dar acceso a archivos para leer .lrc ]", color = Neon, fontFamily = Mono, fontSize = 12.sp,
                modifier = Modifier.clickable { onGrant() }.padding(12.dp))
        }
    }
}

@Composable
fun Chip(label: String, on: Boolean, onClick: () -> Unit) {
    Text(label, color = if (on) Neon else Dim, fontFamily = Mono, fontSize = 11.sp,
        modifier = Modifier.border(1.dp, if (on) Neon else Color(0xFF223344)).clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 12.dp))
}

@Composable
fun Knob(label: String, v: Float, lo: Float, hi: Float, onChange: (Float) -> Unit, done: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Dim, fontFamily = Mono, fontSize = 11.sp, modifier = Modifier.width(96.dp))
        Slider(v, onChange, Modifier.weight(1f), valueRange = lo..hi, onValueChangeFinished = done,
            colors = SliderDefaults.colors(thumbColor = Neon, activeTrackColor = Neon))
    }
}

@Composable
fun IconBtn(kind: Int, on: Boolean = false, big: Boolean = false, plain: Boolean = false, onClick: () -> Unit) {
    val s = if (big) 64.dp else 44.dp
    val col = if (plain && big) Bg else if (on) Neon else if (plain) Color(0xFFE8F6FF) else if (big) Neon else Dim
    Canvas(Modifier.size(s).clickable { onClick() }) {
        val w = size.width
        val c = Offset(w / 2f, w / 2f)
        val u = w * (if (big) 0.2f else 0.18f)
        if (plain) {
            if (big) drawCircle(Neon, w / 2f - 2f, c)
        } else {
            drawCircle(col, w / 2f - 2f, c, style = Stroke(if (big) 3f else 2f))
            if (big) drawCircle(Neon.copy(alpha = 0.15f), w / 2f - 2f, c)
        }
        fun tri(a: Offset, b: Offset, d: Offset) {
            val p = Path(); p.moveTo(a.x, a.y); p.lineTo(b.x, b.y); p.lineTo(d.x, d.y); p.close()
            drawPath(p, col)
        }
        when (kind) {
            0 -> {
                drawRect(col, Offset(c.x - u * 1.2f, c.y - u), GSize(u * 0.35f, u * 2f))
                tri(Offset(c.x + u, c.y - u), Offset(c.x + u, c.y + u), Offset(c.x - u * 0.7f, c.y))
            }
            1 -> tri(Offset(c.x - u * 0.7f, c.y - u * 1.2f), Offset(c.x - u * 0.7f, c.y + u * 1.2f), Offset(c.x + u * 1.1f, c.y))
            2 -> {
                drawRect(col, Offset(c.x - u * 0.9f, c.y - u), GSize(u * 0.7f, u * 2f))
                drawRect(col, Offset(c.x + u * 0.2f, c.y - u), GSize(u * 0.7f, u * 2f))
            }
            3 -> {
                drawRect(col, Offset(c.x + u * 0.85f, c.y - u), GSize(u * 0.35f, u * 2f))
                tri(Offset(c.x - u, c.y - u), Offset(c.x - u, c.y + u), Offset(c.x + u * 0.7f, c.y))
            }
            4 -> {
                drawLine(col, Offset(c.x - u * 1.2f, c.y - u * 0.8f), Offset(c.x + u * 0.6f, c.y + u * 0.8f), 3f, StrokeCap.Round)
                drawLine(col, Offset(c.x - u * 1.2f, c.y + u * 0.8f), Offset(c.x + u * 0.6f, c.y - u * 0.8f), 3f, StrokeCap.Round)
                tri(Offset(c.x + u * 0.5f, c.y + u * 0.3f), Offset(c.x + u * 0.5f, c.y + u * 1.3f), Offset(c.x + u * 1.3f, c.y + u * 0.8f))
                tri(Offset(c.x + u * 0.5f, c.y - u * 1.3f), Offset(c.x + u * 0.5f, c.y - u * 0.3f), Offset(c.x + u * 1.3f, c.y - u * 0.8f))
            }
            5, 6 -> {
                drawLine(col, Offset(c.x - u * 1.2f, c.y - u * 0.1f), Offset(c.x - u * 1.2f, c.y - u * 0.7f), 3f, StrokeCap.Round)
                drawLine(col, Offset(c.x - u * 1.2f, c.y - u * 0.7f), Offset(c.x + u * 0.6f, c.y - u * 0.7f), 3f, StrokeCap.Round)
                tri(Offset(c.x + u * 0.5f, c.y - u * 1.15f), Offset(c.x + u * 0.5f, c.y - u * 0.25f), Offset(c.x + u * 1.2f, c.y - u * 0.7f))
                drawLine(col, Offset(c.x + u * 1.2f, c.y + u * 0.1f), Offset(c.x + u * 1.2f, c.y + u * 0.7f), 3f, StrokeCap.Round)
                drawLine(col, Offset(c.x + u * 1.2f, c.y + u * 0.7f), Offset(c.x - u * 0.6f, c.y + u * 0.7f), 3f, StrokeCap.Round)
                tri(Offset(c.x - u * 0.5f, c.y + u * 0.25f), Offset(c.x - u * 0.5f, c.y + u * 1.15f), Offset(c.x - u * 1.2f, c.y + u * 0.7f))
                if (kind == 6) {
                    drawLine(col, Offset(c.x, c.y - u * 0.3f), Offset(c.x, c.y + u * 0.3f), 3f, StrokeCap.Round)
                    drawLine(col, Offset(c.x - u * 0.25f, c.y - u * 0.1f), Offset(c.x, c.y - u * 0.3f), 3f, StrokeCap.Round)
                }
            }
            else -> drawRect(col, Offset(c.x - u, c.y - u), GSize(u * 2f, u * 2f))
        }
    }
}

@Composable
fun Stage(
    mode: Int, style: Int, colors: List<Color>, playing: Boolean, speed: Float, bright: Float, blurAmt: Float,
    cover: Bitmap?, lrc: List<Lrc>, plain: String?, pos: Long, hasAll: Boolean, song: Song?,
    onFind: () -> Unit, onGrant: () -> Unit, modifier: Modifier
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        if (mode == 2 || mode == 3)
            Viz(style, colors, playing, speed, if (mode == 2) bright * 0.35f else bright, Modifier.fillMaxSize())
        if (mode == 3 && style == 6) Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(song?.title ?: "", color = Color.White, fontFamily = Mono, fontSize = 20.sp, maxLines = 1,
                style = TextStyle(shadow = Shadow(Color.White, blurRadius = 16f)))
            Text(song?.artist ?: "", color = Color.White, fontFamily = Mono, fontSize = 12.sp, maxLines = 1)
        }
        if (mode == 0 || mode == 1 || mode == 4) {
            if (cover != null) Image(cover.asImageBitmap(), "portada", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Text("♪", color = Neon, fontSize = 90.sp)
        }
        if (mode == 4) Viz(style, colors, playing, speed, bright * 0.7f, Modifier.fillMaxSize())
        if (mode == 1) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)))
        if (mode == 1 || mode == 2) LyricsView(lrc, plain, pos, bright, blurAmt, colors, hasAll, onFind) { onGrant() }
    }
}

@Composable
fun NowPlaying(
    song: Song?, playing: Boolean, pos: Long, dur: Long, shuffle: Boolean, repeat: Int,
    c: MediaController?, eqPreset: Int, onEq: () -> Unit, prefs: SharedPreferences, onClose: () -> Unit, onFindLyrics: () -> Unit, onRepeat: () -> Unit,
    onAddToList: () -> Unit, onEdit: () -> Unit
) {
    val ctx = LocalContext.current
    val colors = EQ_PRESETS[eqPreset]
    val hasAll = Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()
    var skin by remember { mutableStateOf(prefs.getInt("skin2", 0)) }
    var mode by remember { mutableStateOf(prefs.getInt("mode", 0)) }
    var style by remember { mutableStateOf(prefs.getInt("vstyle", 5)) }
    var speed by remember { mutableStateOf(prefs.getFloat("vspeed", 1f)) }
    var bright by remember { mutableStateOf(prefs.getFloat("vbright", 0.9f)) }
    var blurAmt by remember { mutableStateOf(prefs.getFloat("lblur", 0.5f)) }
    var menu by remember { mutableStateOf(false) }
    var bgFx by remember { mutableStateOf(prefs.getBoolean("bgfx", true)) }
    var cover by remember(song?.id) { mutableStateOf<Bitmap?>(null) }
    var lrc by remember(song?.id) { mutableStateOf(listOf<Lrc>()) }
    var plain by remember(song?.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(song?.id, hasAll, CoverState.ver) {
        if (song != null) {
            cover = loadCover(ctx, song.id)
            val txt = withContext(Dispatchers.IO) { readLyrics(song.path) }
            val parsed = if (txt != null) parseLrc(txt) else listOf()
            lrc = parsed
            plain = if (txt != null && parsed.isEmpty()) txt else null
        }
    }
    val grant: () -> Unit = {
        ctx.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            Uri.parse("package:" + ctx.packageName)))
    }
    val progress = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
    val bgMod = if (skin == 1) Modifier.background(Brush.verticalGradient(listOf(Color(0xFF0B1F3F), Color(0xFF050A14))))
                else Modifier.background(Bg)

    Box(Modifier.fillMaxSize().then(bgMod)) {
        if (skin != 0) Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("◀ volver", color = Neon, fontFamily = Mono, fontSize = 12.sp,
                    modifier = Modifier.clickable { onClose() }.padding(vertical = 12.dp, horizontal = 4.dp))
                Spacer(Modifier.weight(1f))
                Text("COMPARTIR", color = Neon, fontFamily = Mono, fontSize = 11.sp,
                    modifier = Modifier.clickable {
                        val ci = lrc.indexOfLast { it.t <= pos }
                        val line = if (ci >= 0) lrc[ci].text else ""
                        shareCard(ctx, buildCard(song?.title ?: "", song?.artist ?: "", line, cover,
                            Neon.toArgb(), Accent2.toArgb()))
                    }.padding(horizontal = 10.dp, vertical = 12.dp))
                Text(if (menu) "⚙ OPCIONES ▴" else "⚙ OPCIONES ▾", color = Neon, fontFamily = Mono, fontSize = 11.sp,
                    modifier = Modifier.clickable { menu = !menu }
                        .padding(horizontal = 10.dp, vertical = 12.dp))
            }
            Spacer(Modifier.height(8.dp))
            if (skin == 1) {
                Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val w = size.width
                        val ctr = Offset(w / 2f, size.height / 2f)
                        val r0 = w / 2f - 6f
                        drawCircle(Neon.copy(alpha = 0.35f), r0, ctr, style = Stroke(2f))
                        drawCircle(Accent2.copy(alpha = 0.6f), r0 * 0.92f, ctr,
                            style = Stroke(3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 14f))))
                        for (i in 0 until 60) {
                            val a = i * 6f * PI.toFloat() / 180f
                            val r1 = r0 * 0.985f
                            val r2 = r0 * (if (i % 5 == 0) 0.945f else 0.965f)
                            drawLine(Neon.copy(alpha = 0.3f), ctr + Offset(cos(a) * r1, sin(a) * r1),
                                ctr + Offset(cos(a) * r2, sin(a) * r2), 2f)
                        }
                        rotate(-90f, ctr) {
                            drawArc(
                                brush = Brush.sweepGradient(
                                    0f to Neon.copy(alpha = 0f), progress.coerceIn(0.02f, 1f) to Neon, center = ctr
                                ),
                                startAngle = 0f, sweepAngle = 360f * progress, useCenter = false,
                                topLeft = Offset(6f, 6f), size = GSize(w - 12f, size.height - 12f),
                                style = Stroke(8f, cap = StrokeCap.Round)
                            )
                        }
                        val ang = (-90f + 360f * progress) * PI.toFloat() / 180f
                        drawCircle(Neon, 12f, ctr + Offset(cos(ang) * r0, sin(ang) * r0))
                        drawCircle(Accent2, 8f, ctr + Offset(-r0, 0f))
                    }
                    Stage(mode, style, colors, playing, speed, bright, blurAmt, cover, lrc, plain, pos, hasAll, song, onFindLyrics, grant,
                        Modifier.fillMaxSize(0.8f).clip(CircleShape).border(2.dp, Neon, CircleShape))
                }
                Viz(style, colors, playing, speed, bright, Modifier.fillMaxWidth().height(60.dp))
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${(song?.ext ?: "").uppercase()} · ${fmt(dur / 1000)}", color = Dim, fontFamily = Mono, fontSize = 10.sp)
                    Text("paleta: ${EQ_NAMES[eqPreset]}", color = Dim, fontFamily = Mono, fontSize = 10.sp)
                }
            } else {
                Stage(mode, style, colors, playing, speed, bright, blurAmt, cover, lrc, plain, pos, hasAll, song, onFindLyrics, grant,
                    Modifier.fillMaxWidth().aspectRatio(1f).border(1.dp, Neon))
                if (mode == 0 || mode == 1)
                    Viz(style, colors, playing, speed, bright, Modifier.fillMaxWidth().height(70.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text(song?.title ?: "", color = Color(0xFFCCFFEE), fontFamily = Mono, fontSize = 18.sp, maxLines = 1)
            Text(song?.artist ?: "", color = Dim, fontFamily = Mono, fontSize = 12.sp, maxLines = 1)
            Slider(
                value = pos.toFloat().coerceAtMost(dur.toFloat().coerceAtLeast(1f)),
                onValueChange = { c?.seekTo(it.toLong()) },
                valueRange = 0f..dur.toFloat().coerceAtLeast(1f),
                colors = SliderDefaults.colors(thumbColor = Neon, activeTrackColor = Neon)
            )
            Text("${fmt(pos / 1000)} / ${fmt(dur / 1000)}", color = Dim, fontFamily = Mono, fontSize = 11.sp)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically) {
                IconBtn(4, shuffle) { c?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }
                IconBtn(0) { c?.seekToPreviousMediaItem() }
                IconBtn(if (playing) 2 else 1, big = true) { c?.let { if (it.isPlaying) it.pause() else it.play() } }
                IconBtn(3) { c?.seekToNextMediaItem() }
                IconBtn(if (repeat == 1) 6 else 5, repeat != 0) { onRepeat() }
                IconBtn(7) { c?.let { it.stop(); it.clearMediaItems() }; onClose() }
            }
            Spacer(Modifier.height(if (menu) 360.dp else 16.dp))
        }
        if (skin == 0) CristalSkin(
            song, playing, pos, dur, shuffle, repeat, c, cover, lrc, plain, hasAll,
            mode, style, colors, speed, bright, blurAmt, bgFx, prefs,
            onClose, onFindLyrics, grant, onRepeat, { menu = !menu }, onAddToList, onEdit,
            {
                val ci = lrc.indexOfLast { it.t <= pos }
                val line = if (ci >= 0) lrc[ci].text else ""
                shareCard(ctx, buildCard(song?.title ?: "", song?.artist ?: "", line, cover, Neon.toArgb(), Accent2.toArgb()))
            },
            { style = (style + 1) % 9; prefs.edit().putInt("vstyle", style).apply() }
        )
        if (menu) Box(
            Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { menu = false }
        )
        if (menu) Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = 380.dp)
                .background(Color(0xF00B141C)).border(1.dp, Neon)
                .verticalScroll(rememberScrollState()).padding(16.dp)
        ) {
            Text("skin", color = Dim, fontFamily = Mono, fontSize = 11.sp)
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("CRISTAL", "HUD", "CLÁSICO").forEachIndexed { i, n ->
                    Chip(n, skin == i) { skin = i; prefs.edit().putInt("skin2", i).apply() }
                }
            }
            Text("vista", color = Dim, fontFamily = Mono, fontSize = 11.sp)
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("PORTADA", "LETRA+PORTADA", "SOLO LETRA", "VISUAL", "PORTADA+EFECTO").forEachIndexed { i, n ->
                    Chip(n, mode == i) { mode = i; prefs.edit().putInt("mode", i).apply() }
                }
            }
            Text("visualizador", color = Dim, fontFamily = Mono, fontSize = 11.sp)
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("BARRAS", "ONDAS", "CÍRCULO", "OSCILOSCOPIO", "PARTÍCULAS", "ESPEJO", "BARRAS BLANCAS", "CINTAS", "CINTAS 3D").forEachIndexed { i, n ->
                    Chip(n, style == i) { style = i; prefs.edit().putInt("vstyle", i).apply() }
                }
            }
            Knob("velocidad", speed, 0.3f, 3f, { speed = it }) { prefs.edit().putFloat("vspeed", speed).apply() }
            Knob("brillo", bright, 0.2f, 1f, { bright = it }) { prefs.edit().putFloat("vbright", bright).apply() }
            Knob("difuminado", blurAmt, 0f, 1f, { blurAmt = it }) { prefs.edit().putFloat("lblur", blurAmt).apply() }
            Chip(if (bgFx) "EFECTO DE FONDO: SÍ" else "EFECTO DE FONDO: NO", bgFx) {
                bgFx = !bgFx
                prefs.edit().putBoolean("bgfx", bgFx).apply()
            }
            Text("colores: ${EQ_NAMES[eqPreset]} (toca para cambiar)", color = Neon, fontFamily = Mono, fontSize = 11.sp,
                modifier = Modifier.clickable { onEq() }.padding(vertical = 12.dp))
            Text("DETENER REPRODUCCIÓN", color = Dim, fontFamily = Mono, fontSize = 11.sp,
                modifier = Modifier.clickable { c?.let { it.stop(); it.clearMediaItems() }; onClose() }.padding(vertical = 12.dp))
        }
    }
}
