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
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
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
    try {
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
               colors: List<Color>, hasAll: Boolean, onGrant: () -> Unit) {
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
fun NowPlaying(
    song: Song?, playing: Boolean, pos: Long, dur: Long, shuffle: Boolean, repeat: Int,
    c: MediaController?, eqPreset: Int, onEq: () -> Unit, prefs: SharedPreferences, onClose: () -> Unit
) {
    val ctx = LocalContext.current
    val colors = EQ_PRESETS[eqPreset]
    val hasAll = Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()
    var mode by remember { mutableStateOf(prefs.getInt("mode", 0)) }
    var style by remember { mutableStateOf(prefs.getInt("vstyle", 0)) }
    var speed by remember { mutableStateOf(prefs.getFloat("vspeed", 1f)) }
    var bright by remember { mutableStateOf(prefs.getFloat("vbright", 0.9f)) }
    var blurAmt by remember { mutableStateOf(prefs.getFloat("lblur", 0.5f)) }
    var cover by remember(song?.id) { mutableStateOf<Bitmap?>(null) }
    var lrc by remember(song?.id) { mutableStateOf(listOf<Lrc>()) }
    var plain by remember(song?.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(song?.id, hasAll) {
        if (song != null) {
            cover = loadCover(ctx, song.id)
            val txt = withContext(Dispatchers.IO) { readLyrics(song.path) }
            val parsed = if (txt != null) parseLrc(txt) else listOf()
            lrc = parsed
            plain = if (txt != null && parsed.isEmpty()) txt else null
        }
    }

    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding()
        .verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("◀ volver   root@neon-music:~# now_playing", color = Neon, fontFamily = Mono, fontSize = 12.sp,
            modifier = Modifier.clickable { onClose() }.padding(vertical = 12.dp))
        Text(song?.title ?: "", color = Color(0xFFCCFFEE), fontFamily = Mono, fontSize = 18.sp)
        Text(song?.artist ?: "", color = Dim, fontFamily = Mono, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(300.dp).border(1.dp, Neon), contentAlignment = Alignment.Center) {
            val cv = cover
            if (mode == 2 || mode == 3)
                Viz(style, colors, playing, speed, if (mode == 2) bright * 0.35f else bright, Modifier.fillMaxSize())
            if (mode == 0 || mode == 1) {
                if (cv != null) Image(cv.asImageBitmap(), "portada", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Text("♪", color = Neon, fontSize = 90.sp)
            }
            if (mode == 1) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)))
            if (mode == 1 || mode == 2) LyricsView(lrc, plain, pos, bright, blurAmt, colors, hasAll) {
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + ctx.packageName)))
            }
        }
        if (mode == 0 || mode == 1)
            Viz(style, colors, playing, speed, bright, Modifier.fillMaxWidth().height(90.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("PORTADA", "LETRA+PORTADA", "SOLO LETRA", "VISUAL").forEachIndexed { i, n ->
                Chip(n, mode == i) { mode = i; prefs.edit().putInt("mode", i).apply() }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("BARRAS", "ONDAS", "CÍRCULO", "OSCILOSCOPIO", "PARTÍCULAS").forEachIndexed { i, n ->
                Chip(n, style == i) { style = i; prefs.edit().putInt("vstyle", i).apply() }
            }
        }
        Knob("velocidad", speed, 0.3f, 3f, { speed = it }) { prefs.edit().putFloat("vspeed", speed).apply() }
        Knob("brillo", bright, 0.2f, 1f, { bright = it }) { prefs.edit().putFloat("vbright", bright).apply() }
        Knob("difuminado", blurAmt, 0f, 1f, { blurAmt = it }) { prefs.edit().putFloat("lblur", blurAmt).apply() }
        Text("colores: ${EQ_NAMES[eqPreset]} (toca para cambiar)", color = Neon, fontFamily = Mono, fontSize = 11.sp,
            modifier = Modifier.clickable { onEq() }.padding(vertical = 12.dp))
        Slider(
            value = pos.toFloat().coerceAtMost(dur.toFloat().coerceAtLeast(1f)),
            onValueChange = { c?.seekTo(it.toLong()) },
            valueRange = 0f..dur.toFloat().coerceAtLeast(1f),
            colors = SliderDefaults.colors(thumbColor = Neon, activeTrackColor = Neon)
        )
        Text("${fmt(pos / 1000)} / ${fmt(dur / 1000)}", color = Dim, fontFamily = Mono, fontSize = 11.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Btn("🔀", shuffle) { c?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }
            Btn("⏮") { c?.seekToPreviousMediaItem() }
            Btn(if (playing) "⏸" else "▶", true) { c?.let { if (it.isPlaying) it.pause() else it.play() } }
            Btn("⏭") { c?.seekToNextMediaItem() }
            Btn(if (repeat == Player.REPEAT_MODE_ONE) "🔂" else "🔁", repeat != Player.REPEAT_MODE_OFF) {
                c?.let {
                    it.repeatMode = when (it.repeatMode) {
                        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                        else -> Player.REPEAT_MODE_OFF
                    }
                }
            }
        }
    }
}
