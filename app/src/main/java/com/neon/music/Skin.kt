package com.neon.music

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size as GSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.session.MediaController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.sin
import kotlin.random.Random

fun audioInfo(ctx: Context, s: Song): String {
    var sr = 0
    var br = 0
    try {
        val uri = ContentUris.withAppendedId(AUDIO_URI, s.id)
        val e = MediaExtractor()
        try {
            e.setDataSource(ctx, uri, null)
            for (i in 0 until e.trackCount) {
                val f = e.getTrackFormat(i)
                if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) {
                    if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) sr = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    if (f.containsKey(MediaFormat.KEY_BIT_RATE)) br = f.getInteger(MediaFormat.KEY_BIT_RATE)
                    break
                }
            }
        } finally {
            e.release()
        }
        if (br <= 0 && s.sec > 0) {
            val size = ctx.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: 0L
            if (size > 0) br = (size * 8 / s.sec).toInt()
        }
    } catch (e: Exception) { }
    val parts = ArrayList<String>()
    if (s.ext.isNotEmpty()) parts.add(s.ext.uppercase())
    if (br > 0) parts.add("${br / 1000} kbps")
    if (sr > 0) parts.add("%.1f kHz".format(sr / 1000f))
    return parts.joinToString(" · ")
}

fun waveBase(id: Long, n: Int): FloatArray {
    val r = Random(id)
    var v = 0.5f
    return FloatArray(n) { i ->
        v += (r.nextFloat() - 0.5f) * 0.55f
        v = v.coerceIn(0.18f, 1f)
        val edge = minOf(i, n - 1 - i) / 6f
        v * (0.55f + 0.45f * minOf(1f, edge))
    }
}

@Composable
fun WaveSeek(id: Long, real: FloatArray?, progress: Float, playing: Boolean, onSeek: (Float) -> Unit, modifier: Modifier) {
    val base = remember(id, real) { real ?: waveBase(id, 90) }
    val cb by rememberUpdatedState(onSeek)
    var t by remember { mutableStateOf(0f) }
    LaunchedEffect(playing) {
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            if (playing) t += (now - last) / 1e9f
            last = now
        }
    }
    Canvas(
        modifier
            .pointerInput(Unit) { detectTapGestures { o -> cb((o.x / size.width).coerceIn(0f, 1f)) } }
            .pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> cb((change.position.x / size.width).coerceIn(0f, 1f)) } }
    ) {
        val n = base.size
        val bw = size.width / n
        val mid = size.height / 2f
        for (i in 0 until n) {
            val f = i.toFloat() / n
            val mod = if (playing) 1f + 0.18f * sin(t * 4f + i * 0.45f) else 1f
            val h = (base[i] * mod).coerceAtMost(1f) * size.height * 0.5f
            drawRect(
                if (f <= progress) Neon else Color.White.copy(alpha = 0.35f),
                Offset(i * bw + bw * 0.2f, mid - h), GSize(bw * 0.6f, 2f * h)
            )
        }
        drawRect(Color.White, Offset(progress * size.width - 1.5f, 0f), GSize(3f, size.height))
    }
}

@Composable
fun Ico(kind: Int, color: Color = Color(0xFFE8F6FF)) {
    Canvas(Modifier.size(24.dp)) {
        val w = size.width
        val c = Offset(w / 2f, w / 2f)
        val u = w * 0.3f
        val st = Stroke(3f, cap = StrokeCap.Round)
        when (kind) {
            0 -> {
                drawLine(color, Offset(c.x - u, c.y - u * 0.4f), Offset(c.x, c.y + u * 0.5f), 3f, StrokeCap.Round)
                drawLine(color, Offset(c.x, c.y + u * 0.5f), Offset(c.x + u, c.y - u * 0.4f), 3f, StrokeCap.Round)
            }
            1 -> {
                for (i in 0..2) drawLine(color, Offset(c.x - u * 1.1f, c.y - u * 0.9f + i * u * 0.8f),
                    Offset(c.x + u * 0.3f, c.y - u * 0.9f + i * u * 0.8f), 3f, StrokeCap.Round)
                drawCircle(color, u * 0.35f, Offset(c.x + u * 0.5f, c.y + u * 0.7f))
                drawLine(color, Offset(c.x + u * 0.85f, c.y + u * 0.7f), Offset(c.x + u * 0.85f, c.y - u * 0.3f), 3f, StrokeCap.Round)
            }
            2 -> {
                drawLine(color, Offset(c.x - u, c.y + u), Offset(c.x - u, c.y - u * 0.2f), 5f, StrokeCap.Round)
                drawLine(color, Offset(c.x, c.y + u), Offset(c.x, c.y - u * 1.1f), 5f, StrokeCap.Round)
                drawLine(color, Offset(c.x + u, c.y + u), Offset(c.x + u, c.y + u * 0.1f), 5f, StrokeCap.Round)
            }
            3 -> {
                drawLine(color, Offset(c.x - u, c.y + u), Offset(c.x + u * 0.8f, c.y - u * 0.8f), 4f, StrokeCap.Round)
                drawLine(color, Offset(c.x - u, c.y + u), Offset(c.x - u * 0.95f, c.y + u * 0.35f), 4f, StrokeCap.Round)
                drawLine(color, Offset(c.x - u, c.y + u), Offset(c.x - u * 0.35f, c.y + u * 0.95f), 4f, StrokeCap.Round)
            }
            4 -> {
                drawLine(color, Offset(c.x, c.y + u * 0.3f), Offset(c.x, c.y - u * 1.1f), 3f, StrokeCap.Round)
                drawLine(color, Offset(c.x, c.y - u * 1.1f), Offset(c.x - u * 0.5f, c.y - u * 0.6f), 3f, StrokeCap.Round)
                drawLine(color, Offset(c.x, c.y - u * 1.1f), Offset(c.x + u * 0.5f, c.y - u * 0.6f), 3f, StrokeCap.Round)
                drawLine(color, Offset(c.x - u, c.y), Offset(c.x - u, c.y + u), 3f, StrokeCap.Round)
                drawLine(color, Offset(c.x - u, c.y + u), Offset(c.x + u, c.y + u), 3f, StrokeCap.Round)
                drawLine(color, Offset(c.x + u, c.y + u), Offset(c.x + u, c.y), 3f, StrokeCap.Round)
            }
            5 -> {
                for (i in 0..2) drawLine(color, Offset(c.x - u * 1.1f, c.y - u * 0.9f + i * u * 0.8f),
                    Offset(c.x + u * 0.3f, c.y - u * 0.9f + i * u * 0.8f), 3f, StrokeCap.Round)
                drawLine(color, Offset(c.x + u * 0.5f, c.y + u * 0.7f), Offset(c.x + u * 1.2f, c.y + u * 0.7f), 3f, StrokeCap.Round)
                drawLine(color, Offset(c.x + u * 0.85f, c.y + u * 0.35f), Offset(c.x + u * 0.85f, c.y + u * 1.05f), 3f, StrokeCap.Round)
            }
            6 -> {
                val a = Path().apply { addOval(Rect(center = c, radius = u * 1.1f)) }
                val b = Path().apply { addOval(Rect(center = Offset(c.x + u * 0.7f, c.y - u * 0.4f), radius = u * 0.95f)) }
                drawPath(Path.combine(PathOperation.Difference, a, b), color)
            }
            8 -> {
                drawLine(color, Offset(c.x, c.y - u * 1.1f), Offset(c.x, c.y + u * 0.5f), 3f, StrokeCap.Round)
                drawLine(color, Offset(c.x, c.y + u * 0.5f), Offset(c.x - u * 0.5f, c.y), 3f, StrokeCap.Round)
                drawLine(color, Offset(c.x, c.y + u * 0.5f), Offset(c.x + u * 0.5f, c.y), 3f, StrokeCap.Round)
                drawLine(color, Offset(c.x - u, c.y + u), Offset(c.x + u, c.y + u), 3f, StrokeCap.Round)
            }
            else -> {
                drawCircle(color, u * 1.1f, c, style = st)
                drawCircle(color, u * 0.5f, c)
            }
        }
    }
}

@Composable
fun GlassBtn(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.10f))
            .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape).clickable { onClick() },
        contentAlignment = Alignment.Center
    ) { content() }
}

@Composable
fun CristalSkin(
    song: Song?, playing: Boolean, pos: Long, dur: Long, shuffle: Boolean, repeat: Int, c: MediaController?,
    cover: Bitmap?, lrc: List<Lrc>, plain: String?, hasAll: Boolean,
    mode: Int, style: Int, colors: List<Color>, speed: Float, bright: Float, blurAmt: Float, bgFx: Boolean,
    prefs: SharedPreferences,
    onClose: () -> Unit, onFind: () -> Unit, onGrant: () -> Unit, onRepeat: () -> Unit, onOptions: () -> Unit,
    onAddToList: () -> Unit, onEdit: () -> Unit, onStyle: () -> Unit
) {
    val ctx = LocalContext.current
    val id = song?.id ?: -1L
    val real by produceState<FloatArray?>(null, id) { value = if (id >= 0L) waveFor(ctx, id) else null }
    var info by remember(id) { mutableStateOf("") }
    LaunchedEffect(id) {
        if (song != null) info = withContext(Dispatchers.IO) { audioInfo(ctx, song) }
    }
    var rate by remember(id) { mutableStateOf(prefs.getInt("rate_$id", 0)) }
    var queue by remember { mutableStateOf(false) }
    var sleepMenu by remember { mutableStateOf(false) }
    var shareMenu by remember { mutableStateOf(false) }
    var gen by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    var favTick by remember { mutableStateOf(0) }
    val favs = prefs.getStringSet("favs", emptySet()) ?: emptySet()
    val isFav = favTick >= 0 && favs.contains(id.toString())
    val toggleFav: () -> Unit = {
        val s = (prefs.getStringSet("favs", emptySet()) ?: emptySet()).toMutableSet()
        if (!s.add(id.toString())) s.remove(id.toString())
        prefs.edit().putStringSet("favs", s).apply()
        favTick++
    }
    val sleepEnd = prefs.getLong("sleep_end", 0L)
    val leftMs = sleepEnd - System.currentTimeMillis()
    val sleepText = when {
        sleepEnd == -1L -> "☾ al terminar la canción"
        sleepEnd > 0L && leftMs > 0L -> "☾ " + (leftMs / 60000L + 1) + " min"
        else -> ""
    }
    val progress = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
    val white = Color(0xFFE8F6FF)
    val album = song?.album?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Ahora suena"
    val doShare: () -> Unit = {
        val ci = lrc.indexOfLast { it.t <= pos }
        val line = if (ci >= 0) lrc[ci].text else ""
        shareCard(ctx, buildCard(song?.title ?: "", song?.artist ?: "", album, line, cover,
            Neon.toArgb(), Accent2.toArgb(), info, real, progress, pos, dur))
    }
    val doVideo: (Long) -> Unit = { startMs ->
        if (gen.isEmpty() && song != null) {
            val st = minOf(startMs, maxOf(0L, dur - 15_000L))
            val len = minOf(15_000L, dur - st).coerceAtLeast(3_000L)
            gen = "Generando video… 0 %"
            scope.launch {
                val f = try {
                    withContext(Dispatchers.Default) {
                        renderVideo(ctx, song, cover, real, lrc, info, Neon.toArgb(), Accent2.toArgb(), st, len, dur) { pct ->
                            gen = "Generando video… $pct %"
                        }
                    }
                } catch (e: Exception) { null }
                gen = ""
                if (f != null) shareVideo(ctx, f)
                else android.widget.Toast.makeText(ctx, "No se pudo generar el video en este teléfono",
                    android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        val small = remember(cover) { cover?.let { Bitmap.createScaledBitmap(it, 24, 24, true) } }
        if (small != null) Image(small.asImageBitmap(), null, Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop, alpha = 0.6f)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xAA050A14), Color(0xF0050A14)))))
        if (bgFx) Viz(style, colors, playing, speed, bright * 0.3f, Modifier.fillMaxSize())

        Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassBtn(onClose) { Ico(0) }
                Text(album, color = Color.White.copy(alpha = 0.8f), fontFamily = Mono, fontSize = 13.sp, maxLines = 1,
                    textAlign = TextAlign.Center, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
                GlassBtn({ queue = true }) { Ico(1) }
                Spacer(Modifier.width(8.dp))
                GlassBtn(onOptions) { Ico(2) }
            }
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                val side = if (maxWidth < maxHeight) maxWidth else maxHeight
                Box(Modifier.size(side)) {
                    Stage(mode, style, colors, playing, speed, bright, blurAmt, cover, lrc, plain, pos, hasAll, song,
                        onFind, onGrant, Modifier.fillMaxSize().clip(RoundedCornerShape(28.dp)))
                    Column(Modifier.align(Alignment.TopEnd).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val stTrack = StreamRegistry.tracks[id]
                        if (stTrack != null) GlassBtn({ DownloadCenter.start(ctx, stTrack) }) { Ico(8) }
                        GlassBtn(onEdit) { Ico(3) }
                        Box {
                            GlassBtn({ shareMenu = true }) { Ico(4) }
                            DropdownMenu(expanded = shareMenu, onDismissRequest = { shareMenu = false },
                                modifier = Modifier.background(Color(0xFF0B141C))) {
                                listOf("IMAGEN" to 0, "VIDEO 15 s · desde aquí" to 1, "VIDEO 15 s · desde el inicio" to 2,
                                    "VIDEO 15 s · estribillo (40 %)" to 3).forEach { (t, k) ->
                                    DropdownMenuItem(
                                        text = { Text(t, color = Color(0xFFCCFFEE), fontFamily = Mono, fontSize = 13.sp) },
                                        onClick = {
                                            shareMenu = false
                                            when (k) {
                                                0 -> doShare()
                                                1 -> doVideo((pos - 1500L).coerceAtLeast(0L))
                                                2 -> doVideo(0L)
                                                else -> doVideo((dur * 0.4f).toLong())
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Text(song?.title ?: "", color = white, fontFamily = Mono, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Text(song?.artist ?: "", color = Accent2, fontFamily = Mono, fontSize = 14.sp, maxLines = 1,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 2.dp))
            if (info.isNotEmpty()) Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                Text(info, color = Color.White.copy(alpha = 0.75f), fontFamily = Mono, fontSize = 11.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(50))
                        .padding(horizontal = 14.dp, vertical = 6.dp))
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                GlassBtn(toggleFav) {
                    Text(if (isFav) "♥" else "♡", color = if (isFav) Accent2 else white, fontSize = 22.sp)
                }
                GlassBtn(onAddToList) { Ico(5) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    for (i in 1..5) Text(if (i <= rate) "★" else "☆", color = if (i <= rate) Accent2 else Color.White.copy(alpha = 0.6f),
                        fontSize = 24.sp, modifier = Modifier.clickable {
                            rate = if (rate == i) 0 else i
                            prefs.edit().putInt("rate_$id", rate).apply()
                        }.padding(horizontal = 2.dp, vertical = 8.dp))
                }
                Box {
                    GlassBtn({ sleepMenu = true }) { Ico(6) }
                    DropdownMenu(expanded = sleepMenu, onDismissRequest = { sleepMenu = false },
                        modifier = Modifier.background(Color(0xFF0B141C))) {
                        listOf("15 min" to 15, "30 min" to 30, "45 min" to 45, "60 min" to 60,
                            "Al terminar la canción" to -1, "Desactivar temporizador" to 0).forEach { (t, m) ->
                            DropdownMenuItem(
                                text = { Text(t, color = Color(0xFFCCFFEE), fontFamily = Mono, fontSize = 13.sp) },
                                onClick = {
                                    sleepMenu = false
                                    ctx.startService(Intent(ctx, PlaybackService::class.java).setAction("jeo.SLEEP").putExtra("min", m))
                                }
                            )
                        }
                    }
                }
                GlassBtn(onStyle) { Ico(7) }
            }
            WaveSeek(id, real, progress, playing, { f -> c?.seekTo((f * dur).toLong()) },
                Modifier.fillMaxWidth().padding(top = 12.dp).height(64.dp))
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(fmt(pos / 1000), color = Color.White.copy(alpha = 0.7f), fontFamily = Mono, fontSize = 12.sp)
                Spacer(Modifier.weight(1f))
                if (sleepText.isNotEmpty()) Text(sleepText, color = Color.White.copy(alpha = 0.8f), fontFamily = Mono, fontSize = 11.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(50))
                        .padding(horizontal = 12.dp, vertical = 5.dp))
                Spacer(Modifier.weight(1f))
                Text(fmt(dur / 1000), color = Color.White.copy(alpha = 0.7f), fontFamily = Mono, fontSize = 12.sp)
            }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 14.dp).clip(RoundedCornerShape(44.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(44.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically
            ) {
                IconBtn(4, shuffle, plain = true) { c?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }
                IconBtn(0, plain = true) { c?.seekToPreviousMediaItem() }
                IconBtn(if (playing) 2 else 1, big = true, plain = true) { c?.let { if (it.isPlaying) it.pause() else it.play() } }
                IconBtn(3, plain = true) { c?.seekToNextMediaItem() }
                IconBtn(if (repeat == 1) 6 else 5, repeat != 0, plain = true) { onRepeat() }
            }
        }

        if (gen.isNotEmpty()) Box(
            Modifier.fillMaxSize().background(Color(0xDD050A14))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { },
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(gen, color = Neon, fontFamily = Mono, fontSize = 16.sp)
                Text("Puede tardar unos segundos. No cierres la app.", color = Dim, fontFamily = Mono, fontSize = 11.sp,
                    modifier = Modifier.padding(top = 8.dp))
            }
        }
        if (queue) Box(
            Modifier.fillMaxSize().background(Color(0xF2050A14))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { queue = false }
        ) {
            Column(Modifier.fillMaxSize().statusBarsPadding().padding(16.dp)) {
                Text("COLA DE REPRODUCCIÓN  ✕", color = Neon, fontFamily = Mono, fontSize = 13.sp,
                    modifier = Modifier.clickable { queue = false }.padding(vertical = 10.dp))
                val n = c?.mediaItemCount ?: 0
                val cur = c?.currentMediaItemIndex ?: -1
                LazyColumn {
                    items(n) { i ->
                        val t = c?.getMediaItemAt(i)?.mediaMetadata?.title?.toString() ?: "?"
                        Text(t, color = if (i == cur) Neon else Color(0xFFCCFFEE), fontFamily = Mono, fontSize = 14.sp, maxLines = 1,
                            modifier = Modifier.fillMaxWidth().clickable { c?.seekTo(i, 0L); c?.play(); queue = false }
                                .padding(vertical = 12.dp))
                    }
                }
            }
        }
    }
}
