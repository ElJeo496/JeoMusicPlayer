package com.neon.music

import android.Manifest
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.Indication
import androidx.compose.foundation.IndicationInstance
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import android.speech.RecognizerIntent
import java.text.Normalizer
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.Text
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GSize
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object ThemeState {
    var accent by mutableStateOf(Color(0xFF19B5FF))
    var accent2 by mutableStateOf(Color(0xFFFF7A1A))
}
val Neon: Color get() = ThemeState.accent
val Accent2: Color get() = ThemeState.accent2
val PAL_ACCENT = listOf(
    Color(0xFF19B5FF) to Color(0xFFFF7A1A),
    Color(0xFF19B5FF) to Color(0xFF00FFD5),
    Color(0xFF39FF88) to Color(0xFF00C2A8),
    Color(0xFFFFE600) to Color(0xFFFF2D2D),
    Color(0xFF00FFD5) to Color(0xFFFF4FD8)
)
val Bg = Color(0xFF070B10)
val Dim = Color(0xFF778899)
val Mono = FontFamily.Monospace
val AUDIO_URI = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI

val EQ_PRESETS = listOf(
    listOf(Color(0xFF19B5FF), Color(0xFFFF7A1A)),
    listOf(Color(0xFF19B5FF), Color(0xFF00FFD5)),
    listOf(Color(0xFF39FF88), Color(0xFF0A8A5A)),
    listOf(Color(0xFFFF2D2D), Color(0xFFFFE600), Color(0xFF00FF5A)),
    listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta)
)
val EQ_NAMES = listOf("fuego-hielo", "acero", "carbono-verde", "carro", "arcoíris")

data class Song(val id: Long, val title: String, val artist: String, val ext: String, val sec: Long, val path: String = "", val mod: Long = 0, val album: String = "", val year: Int = 0)

fun fmt(sec: Long) = "%d:%02d".format(sec / 60, sec % 60)

fun loadSongs(ctx: Context): List<Song> {
    val out = mutableListOf<Song>()
    val cols = arrayOf(
        MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
        MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.DATA,
        MediaStore.Audio.Media.DATE_MODIFIED, MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.YEAR
    )
    ctx.contentResolver.query(AUDIO_URI, cols, null, null, MediaStore.Audio.Media.TITLE)?.use { c ->
        while (c.moveToNext()) {
            out.add(
                Song(
                    c.getLong(0), c.getString(1) ?: "?", c.getString(2) ?: "",
                    (c.getString(3) ?: "").substringAfterLast('.', "").lowercase(), c.getLong(4) / 1000, c.getString(5) ?: "", c.getLong(6), c.getString(7) ?: "", c.getInt(8)
                )
            )
        }
    }
    return out
}

fun toItem(s: Song) = MediaItem.Builder()
    .setMediaId(s.id.toString())
    .setUri(if (s.path.startsWith("http")) android.net.Uri.parse(s.path) else ContentUris.withAppendedId(AUDIO_URI, s.id))
    .setMediaMetadata(
        MediaMetadata.Builder().setTitle(s.title).setArtist(s.artist).setAlbumTitle(s.album)
            .setExtras(android.os.Bundle().apply {
                putString("path", s.path)
                putString("title0", s.title)
                putString("artist0", s.artist)
                putString("album0", s.album)
            }).build()
    )
    .build()

private object NoIndicationInstance : IndicationInstance {
    override fun ContentDrawScope.drawIndication() {
        drawContent()
    }
}

/** Quita el recuadro gris que Compose dibuja al tocar textos. */
object NoIndication : Indication {
    @Composable
    override fun rememberUpdatedInstance(interactionSource: InteractionSource): IndicationInstance = NoIndicationInstance
}

class MainActivity : ComponentActivity() {
    private var pending by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pending = intent?.getStringExtra("jeo_action")
        setContent {
            CompositionLocalProvider(LocalIndication provides NoIndication) { App(pending) { pending = null } }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        pending = intent.getStringExtra("jeo_action")
    }
}

@Composable
fun Eq(playing: Boolean, colors: List<Color>, h: Dp = 40.dp, onTap: () -> Unit) {
    val t = rememberInfiniteTransition(label = "eq")
    Row(
        Modifier.fillMaxWidth().height(h).clickable { onTap() },
        horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom
    ) {
        for (i in 0 until 24) {
            val bar by t.animateFloat(
                0.15f, 1f,
                infiniteRepeatable(tween(450 + (i * 97) % 700, easing = LinearEasing), RepeatMode.Reverse),
                label = "b$i"
            )
            Box(
                Modifier.weight(1f).fillMaxHeight(if (playing) bar else 0.1f)
                    .background(Brush.verticalGradient(colors))
            )
        }
    }
}

@Composable
fun Btn(label: String, on: Boolean = false, onClick: () -> Unit) {
    Text(
        label, color = if (on) Neon else Dim, fontFamily = Mono, fontSize = 20.sp,
        modifier = Modifier.defaultMinSize(48.dp, 48.dp).clickable { onClick() }.padding(10.dp)
    )
}

fun Modifier.glass(r: Dp = 20.dp): Modifier =
    this.clip(RoundedCornerShape(r)).background(Color.White.copy(alpha = 0.07f))
        .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(r))

fun norm(s: String): String =
    Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()

@Composable
fun MicIcon(onClick: () -> Unit) {
    Canvas(Modifier.size(48.dp).clickable { onClick() }) {
        val w = size.width
        val c = Offset(w / 2f, w / 2f)
        val u = w * 0.17f
        drawRoundRect(Neon, Offset(c.x - u * 0.6f, c.y - u * 1.6f), GSize(u * 1.2f, u * 2.2f), CornerRadius(u * 0.6f, u * 0.6f))
        drawArc(
            color = Neon, startAngle = 0f, sweepAngle = 180f, useCenter = false,
            topLeft = Offset(c.x - u * 1.1f, c.y - u * 0.9f), size = GSize(u * 2.2f, u * 2.0f),
            style = Stroke(3f, cap = StrokeCap.Round)
        )
        drawLine(Neon, Offset(c.x, c.y + u * 1.1f), Offset(c.x, c.y + u * 1.7f), 3f, StrokeCap.Round)
        drawLine(Neon, Offset(c.x - u * 0.6f, c.y + u * 1.7f), Offset(c.x + u * 0.6f, c.y + u * 1.7f), 3f, StrokeCap.Round)
    }
}

fun clean(x: String) = if (x.isBlank() || x == "<unknown>") "Desconocido" else x

fun keyOf(kind: String, s: Song) = when (kind) {
    "artist" -> clean(s.artist)
    "album" -> clean(s.album)
    else -> s.path.substringBeforeLast('/', "")
}

fun labelOf(kind: String, k: String) = if (kind == "folder") k.substringAfterLast('/').ifBlank { "/" } else k

@Composable
fun HomeIcon(kind: Int) {
    Canvas(Modifier.size(40.dp)) {
        val w = size.width
        val c = Offset(w / 2f, w / 2f)
        val u = w * 0.3f
        val st = Stroke(3f, cap = StrokeCap.Round)
        when (kind) {
            0 -> {
                drawCircle(Neon, u * 0.45f, Offset(c.x - u * 0.5f, c.y + u * 0.7f), style = st)
                drawLine(Neon, Offset(c.x - u * 0.05f, c.y + u * 0.7f), Offset(c.x - u * 0.05f, c.y - u * 1.1f), 3f, StrokeCap.Round)
                drawLine(Neon, Offset(c.x - u * 0.05f, c.y - u * 1.1f), Offset(c.x + u * 0.9f, c.y - u * 0.7f), 3f, StrokeCap.Round)
            }
            1 -> {
                drawCircle(Neon, u * 0.6f, Offset(c.x, c.y - u * 0.5f), style = st)
                drawArc(color = Neon, startAngle = 180f, sweepAngle = 180f, useCenter = false,
                    topLeft = Offset(c.x - u, c.y + u * 0.1f), size = GSize(u * 2f, u * 1.6f), style = st)
            }
            2 -> {
                drawCircle(Neon, u * 1.1f, c, style = st)
                drawCircle(Neon, u * 0.3f, c, style = st)
            }
            3 -> {
                drawRoundRect(Neon, Offset(c.x - u * 1.2f, c.y - u * 0.7f), GSize(u * 2.4f, u * 1.6f), CornerRadius(6f, 6f), style = st)
                drawLine(Neon, Offset(c.x - u * 1.2f, c.y - u * 0.7f), Offset(c.x - u * 0.4f, c.y - u * 1.1f), 3f, StrokeCap.Round)
            }
            4 -> {
                drawCircle(Neon, u * 0.55f, Offset(c.x - u * 0.5f, c.y - u * 0.3f))
                drawCircle(Neon, u * 0.55f, Offset(c.x + u * 0.5f, c.y - u * 0.3f))
                val p = Path()
                p.moveTo(c.x - u * 1.0f, c.y - u * 0.05f); p.lineTo(c.x + u * 1.0f, c.y - u * 0.05f)
                p.lineTo(c.x, c.y + u * 1.1f); p.close()
                drawPath(p, Neon)
            }
            5 -> {
                drawCircle(Neon, u * 1.2f, c, style = st)
                drawLine(Neon, c, Offset(c.x, c.y - u * 0.8f), 3f, StrokeCap.Round)
                drawLine(Neon, c, Offset(c.x + u * 0.6f, c.y + u * 0.3f), 3f, StrokeCap.Round)
            }
            6 -> {
                drawRoundRect(Neon, Offset(c.x - u * 1.2f, c.y - u * 0.6f), GSize(u * 2.4f, u * 1.7f), CornerRadius(6f, 6f), style = st)
                drawRoundRect(Neon, Offset(c.x - u * 0.5f, c.y - u * 1.1f), GSize(u * 1.0f, u * 0.5f), CornerRadius(4f, 4f), style = st)
            }
            8 -> {
                for (i in 0..2) drawLine(Neon, Offset(c.x - u * 1.2f, c.y - u * 0.8f + i * u * 0.8f),
                    Offset(c.x + u * 0.3f, c.y - u * 0.8f + i * u * 0.8f), 3f, StrokeCap.Round)
                drawCircle(Neon, u * 0.4f, Offset(c.x + u * 0.8f, c.y + u * 0.8f), style = st)
                drawLine(Neon, Offset(c.x + u * 1.2f, c.y + u * 0.8f), Offset(c.x + u * 1.2f, c.y - u * 0.2f), 3f, StrokeCap.Round)
            }
            13 -> {
                drawCircle(Neon, u * 1.2f, c, style = st)
                drawLine(Neon, Offset(c.x, c.y - u * 1.2f), Offset(c.x, c.y + u * 1.2f), 2f, StrokeCap.Round)
                drawLine(Neon, Offset(c.x - u * 1.2f, c.y), Offset(c.x + u * 1.2f, c.y), 2f, StrokeCap.Round)
                drawCircle(Neon, u * 0.45f, c, style = st)
            }
            12 -> {
                drawCircle(Neon, u * 1.2f, c, style = st)
                drawCircle(Neon, 3f, Offset(c.x, c.y - u * 0.6f))
                drawLine(Neon, Offset(c.x, c.y - u * 0.2f), Offset(c.x, c.y + u * 0.7f), 4f, StrokeCap.Round)
            }
            11 -> {
                drawLine(Neon, Offset(c.x - u * 0.9f, c.y + u), Offset(c.x - u * 0.9f, c.y - u * 0.2f), 5f, StrokeCap.Round)
                drawLine(Neon, Offset(c.x, c.y + u), Offset(c.x, c.y - u * 1.1f), 5f, StrokeCap.Round)
                drawLine(Neon, Offset(c.x + u * 0.9f, c.y + u), Offset(c.x + u * 0.9f, c.y + u * 0.2f), 5f, StrokeCap.Round)
            }
            10 -> {
                drawCircle(Neon, u * 1.2f, c, style = st)
                val p = Path()
                p.moveTo(c.x - u * 0.4f, c.y - u * 0.6f); p.lineTo(c.x - u * 0.4f, c.y + u * 0.6f)
                p.lineTo(c.x + u * 0.7f, c.y); p.close()
                drawPath(p, Neon)
            }
            9 -> {
                drawCircle(Neon, u * 1.2f, c, style = st)
                drawCircle(Neon, 3f, Offset(c.x - u * 0.45f, c.y - u * 0.3f))
                drawCircle(Neon, 3f, Offset(c.x + u * 0.45f, c.y - u * 0.3f))
                drawArc(color = Neon, startAngle = 20f, sweepAngle = 140f, useCenter = false,
                    topLeft = Offset(c.x - u * 0.6f, c.y - u * 0.4f), size = GSize(u * 1.2f, u * 1.0f), style = st)
            }
            else -> {
                drawCircle(Neon, u * 1.1f, c, style = st)
                drawCircle(Neon, u * 0.4f, c, style = st)
            }
        }
    }
}

@Composable
fun HomeRow(kind: Int, title: String, count: String, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp).glass().clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HomeIcon(kind)
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Text(title, color = if (enabled) Color(0xFFE8F6FF) else Dim, fontFamily = Mono, fontSize = 15.sp)
            if (count.isNotEmpty()) Text(count, color = Dim, fontFamily = Mono, fontSize = 11.sp)
        }
        Text("›", color = Dim, fontSize = 22.sp)
    }
}

fun loadPl(prefs: android.content.SharedPreferences): Map<String, List<Long>> {
    val out = LinkedHashMap<String, List<Long>>()
    try {
        val o = org.json.JSONObject(prefs.getString("pl", "{}") ?: "{}")
        val ks = o.keys()
        while (ks.hasNext()) {
            val k = ks.next()
            val a = o.getJSONArray(k)
            out[k] = List(a.length()) { i -> a.getLong(i) }
        }
    } catch (e: Exception) { }
    return out
}

fun savePl(prefs: android.content.SharedPreferences, m: Map<String, List<Long>>) {
    val o = org.json.JSONObject()
    for ((k, v) in m) o.put(k, org.json.JSONArray(v))
    prefs.edit().putString("pl", o.toString()).apply()
}

@Composable
fun App(startAction: String? = null, onHandled: () -> Unit = {}) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("jeo", Context.MODE_PRIVATE) }
    var rawSongs by remember { mutableStateOf(listOf<Song>()) }
    var meta by remember { mutableStateOf<Map<Long, Map<String, String>>>(loadMeta(prefs)) }
    val songs = remember(rawSongs, meta) { rawSongs.map { applyMeta(it, meta[it.id]) } }
    var hidden by remember { mutableStateOf((prefs.getStringSet("hidden", setOf("opus", "amr")) ?: setOf()).toSet()) }
    var favs by remember { mutableStateOf((prefs.getStringSet("favs", emptySet()) ?: setOf()).toSet()) }
    var eqPreset by remember { mutableStateOf(prefs.getInt("pal", 0)) }
    var tab by remember { mutableStateOf(prefs.getInt("tab", 0)) }
    var sort by remember { mutableStateOf(prefs.getInt("sort", 0)) }
    var tick by remember { mutableStateOf(0) }
    var full by remember { mutableStateOf(false) }
    var screen by remember { mutableStateOf("inicio") }
    var kind by remember { mutableStateOf("artist") }
    var selected by remember { mutableStateOf<String?>(null) }
    var playlists by remember { mutableStateOf<Map<String, List<Long>>>(loadPl(prefs)) }
    var showNew by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var addTarget by remember { mutableStateOf<Song?>(null) }
    var delTarget by remember { mutableStateOf<String?>(null) }
    var plMenu by remember { mutableStateOf(false) }
    var repMode by remember { mutableStateOf(prefs.getInt("rep", 0)) }
    var query by remember { mutableStateOf("") }
    var moods by remember { mutableStateOf(loadMoods(prefs)) }
    var analyzing by remember { mutableStateOf(false) }
    var stopFlag by remember { mutableStateOf(false) }
    var aDone by remember { mutableStateOf(0) }
    var aTotal by remember { mutableStateOf(0) }
    var activeMood by remember { mutableStateOf(prefs.getString("mood", "") ?: "") }
    var carOn by remember { mutableStateOf(prefs.getBoolean("carlyrics", false)) }
    var xfade by remember { mutableStateOf(prefs.getInt("xfade", 0)) }
    var wStyle by remember { mutableStateOf(prefs.getInt("wstyle", 0)) }
    var wAccent by remember { mutableStateOf(prefs.getInt("waccent", 0)) }
    val scope = rememberCoroutineScope()
    var lyricsBack by remember { mutableStateOf("toolbox") }
    SideEffect {
        ThemeState.accent = PAL_ACCENT[eqPreset].first
        ThemeState.accent2 = PAL_ACCENT[eqPreset].second
    }

    var controller by remember { mutableStateOf<MediaController?>(null) }
    var playing by remember { mutableStateOf(false) }
    var curId by remember { mutableStateOf("") }
    var curTitle by remember { mutableStateOf("") }
    var curArtist by remember { mutableStateOf("") }
    var shuffle by remember { mutableStateOf(false) }
    var repeat by remember { mutableStateOf(Player.REPEAT_MODE_OFF) }
    var pos by remember { mutableStateOf(0L) }
    var dur by remember { mutableStateOf(0L) }

    DisposableEffect(Unit) {
        val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
        val f = MediaController.Builder(ctx, token).buildAsync()
        f.addListener({ controller = f.get() }, ContextCompat.getMainExecutor(ctx))
        onDispose { MediaController.releaseFuture(f) }
    }
    DisposableEffect(controller) {
        val c = controller
        val l = object : Player.Listener {
            override fun onEvents(p: Player, events: Player.Events) {
                playing = p.isPlaying
                curId = p.currentMediaItem?.mediaId ?: ""
                curTitle = p.mediaMetadata.title?.toString() ?: ""
                curArtist = p.mediaMetadata.artist?.toString() ?: ""
                shuffle = p.shuffleModeEnabled
                repeat = p.repeatMode
                prefs.edit().putBoolean("shuffle", p.shuffleModeEnabled).putInt("repeat", p.repeatMode).apply()
            }
        }
        if (c != null) {
            c.shuffleModeEnabled = prefs.getBoolean("shuffle", false)
            c.repeatMode = if (prefs.getInt("rep", 0) == 0) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE
            c.addListener(l)
            playing = c.isPlaying; curId = c.currentMediaItem?.mediaId ?: ""
            curTitle = c.mediaMetadata.title?.toString() ?: ""
            curArtist = c.mediaMetadata.artist?.toString() ?: ""
            shuffle = c.shuffleModeEnabled; repeat = c.repeatMode
        }
        onDispose { c?.removeListener(l) }
    }
    LaunchedEffect(controller) {
        while (true) {
            controller?.let { pos = it.currentPosition; dur = it.duration.coerceAtLeast(0L) }
            delay(500)
        }
    }

    val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
               else Manifest.permission.READ_EXTERNAL_STORAGE
    val perms = if (Build.VERSION.SDK_INT >= 33) arrayOf(perm, Manifest.permission.POST_NOTIFICATIONS) else arrayOf(perm)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r[perm] == true) rawSongs = loadSongs(ctx)
    }
    LaunchedEffect(Unit) { launcher.launch(perms) }
    LaunchedEffect(LibraryState.ver) { if (LibraryState.ver > 0) rawSongs = loadSongs(ctx) }
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val txt = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (r.resultCode == Activity.RESULT_OK && !txt.isNullOrBlank()) query = txt
    }
    val startVoice: () -> Unit = {
        try {
            voice.launch(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PROMPT, "Di el título, el artista o el álbum")
            )
        } catch (e: Exception) {
            android.widget.Toast.makeText(ctx, "Este teléfono no tiene reconocimiento de voz disponible",
                android.widget.Toast.LENGTH_LONG).show()
        }
    }

    var realViz by remember { mutableStateOf(prefs.getBoolean("realviz", false)) }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) {
            realViz = true
            prefs.edit().putBoolean("realviz", true).apply()
            ctx.startService(Intent(ctx, PlaybackService::class.java).setAction("jeo.VIZ"))
        } else {
            android.widget.Toast.makeText(ctx, "Sin ese permiso no se puede usar el audio real",
                android.widget.Toast.LENGTH_LONG).show()
        }
    }
    val setRealViz: (Boolean) -> Unit = { on ->
        if (on) {
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                realViz = true
                prefs.edit().putBoolean("realviz", true).apply()
                ctx.startService(Intent(ctx, PlaybackService::class.java).setAction("jeo.VIZ"))
            } else {
                micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        } else {
            realViz = false
            prefs.edit().putBoolean("realviz", false).apply()
            ctx.startService(Intent(ctx, PlaybackService::class.java).setAction("jeo.VIZ"))
        }
    }
    val exts = songs.map { it.ext }.filter { it.isNotEmpty() }.distinct().sorted()
    val shown = songs.filter { it.ext !in hidden && it.sec >= 30 && (activeMood.isEmpty() || moods[it.id] == activeMood) }
    val counts = remember(songs, tick) { songs.associate { it.id to prefs.getInt("p${it.id}", 0) } }
    val sorted = if (sort == 0) shown.sortedBy { it.title.lowercase() } else shown.sortedByDescending { it.mod }
    val sel = selected
    val baseList = if (sel != null && kind == "playlist") (playlists[sel] ?: listOf()).mapNotNull { id -> songs.find { it.id == id } }
    else if (sel != null) sorted.filter { keyOf(kind, it) == sel } else when (tab) {
        1 -> sorted.filter { it.id.toString() in favs }
        2 -> shown.filter { (counts[it.id] ?: 0) > 0 }.sortedByDescending { counts[it.id] ?: 0 }
        else -> sorted
    }
    val list = if (query.isBlank()) baseList else {
        val q = norm(query)
        baseList.filter { norm(it.title).contains(q) || norm(it.artist).contains(q) || norm(it.album).contains(q) }
    }
    LaunchedEffect(screen, selected) { query = "" }

    val curSong = songs.find { it.id.toString() == curId } ?: curId.toLongOrNull()?.let { StreamRegistry.songs[it] }
    val goBack: () -> Unit = {
        when {
            full -> full = false
            screen == "lyrics" -> { if (lyricsBack == "player") { screen = "home"; full = true } else screen = "toolbox" }
            screen == "covers" -> screen = "toolbox"
            screen == "meta" -> { if (lyricsBack == "player") { screen = "home"; full = true } else screen = "toolbox" }
            screen == "equalizer" -> { screen = "home"; if (lyricsBack == "player") full = true }
            screen == "songs" && selected != null -> { selected = null; screen = if (kind == "playlist") "playlists" else "groups" }
            screen == "home" -> screen = "inicio"
            else -> { selected = null; screen = "home" }
        }
    }
    BackHandler(enabled = full || screen != "inicio") { goBack() }

    LaunchedEffect(startAction, songs.size, curId) {
        if (startAction == "addToList") {
            val s = songs.find { it.id.toString() == curId }
            if (s != null) { addTarget = s; onHandled() }
        }
    }
    DisposableEffect(Unit) {
        val l = android.content.SharedPreferences.OnSharedPreferenceChangeListener { sp, k ->
            if (k == "favs") favs = (sp.getStringSet("favs", emptySet()) ?: setOf()).toSet()
            if (k == "rep") repMode = sp.getInt("rep", 0)
        }
        prefs.registerOnSharedPreferenceChangeListener(l)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(l) }
    }

    if (showNew) AlertDialog(
        onDismissRequest = { showNew = false },
        containerColor = Color(0xFF0B141C),
        title = { Text("Nueva lista", color = Neon, fontFamily = Mono, fontSize = 14.sp) },
        text = {
            BasicTextField(
                value = newName, onValueChange = { newName = it }, singleLine = true,
                textStyle = TextStyle(color = Color(0xFFCCFFEE), fontFamily = Mono, fontSize = 15.sp),
                cursorBrush = SolidColor(Neon),
                modifier = Modifier.fillMaxWidth().border(1.dp, Neon).padding(12.dp)
            )
        },
        confirmButton = {
            Text("CREAR", color = Neon, fontFamily = Mono, fontSize = 13.sp, modifier = Modifier.clickable {
                val nm = newName.trim()
                if (nm.isNotEmpty() && nm !in playlists.keys) {
                    val m = LinkedHashMap(playlists)
                    m[nm] = addTarget?.let { listOf(it.id) } ?: listOf()
                    playlists = m; savePl(prefs, m)
                }
                newName = ""; addTarget = null; showNew = false
            }.padding(12.dp))
        },
        dismissButton = {
            Text("CANCELAR", color = Dim, fontFamily = Mono, fontSize = 13.sp,
                modifier = Modifier.clickable { showNew = false }.padding(12.dp))
        }
    )
    val at = addTarget
    if (at != null && !showNew) AlertDialog(
        onDismissRequest = { addTarget = null },
        containerColor = Color(0xFF0B141C),
        title = { Text("Agregar a lista", color = Neon, fontFamily = Mono, fontSize = 14.sp) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("+ NUEVA LISTA", color = Neon, fontFamily = Mono, fontSize = 13.sp,
                    modifier = Modifier.fillMaxWidth().clickable { newName = ""; showNew = true }.padding(vertical = 12.dp))
                playlists.forEach { (name, ids) ->
                    Text("$name  (${ids.size})", color = Color(0xFFCCFFEE), fontFamily = Mono, fontSize = 13.sp,
                        modifier = Modifier.fillMaxWidth().clickable {
                            val m = LinkedHashMap(playlists)
                            if (at.id !in ids) m[name] = ids + at.id
                            playlists = m; savePl(prefs, m); addTarget = null
                        }.padding(vertical = 12.dp))
                }
            }
        },
        confirmButton = {
            Text("CERRAR", color = Dim, fontFamily = Mono, fontSize = 13.sp,
                modifier = Modifier.clickable { addTarget = null }.padding(12.dp))
        }
    )
    val dt = delTarget
    if (dt != null) AlertDialog(
        onDismissRequest = { delTarget = null },
        containerColor = Color(0xFF0B141C),
        title = { Text("¿Borrar la lista $dt?", color = Neon, fontFamily = Mono, fontSize = 14.sp) },
        text = { Text("Las canciones no se borran, solo la lista.", color = Dim, fontFamily = Mono, fontSize = 12.sp) },
        confirmButton = {
            Text("BORRAR", color = Neon, fontFamily = Mono, fontSize = 13.sp, modifier = Modifier.clickable {
                val m = LinkedHashMap(playlists)
                m.remove(dt)
                playlists = m; savePl(prefs, m); delTarget = null
            }.padding(12.dp))
        },
        dismissButton = {
            Text("CANCELAR", color = Dim, fontFamily = Mono, fontSize = 13.sp,
                modifier = Modifier.clickable { delTarget = null }.padding(12.dp))
        }
    )

    val bgCover by produceState<Bitmap?>(null, curId, CoverState.ver) {
        value = curId.toLongOrNull()?.let { loadCover(ctx, it) }?.let { Bitmap.createScaledBitmap(it, 24, 24, true) }
    }
    val bc = bgCover
    val cycleRep: () -> Unit = {
        val nm = (repMode + 1) % 3
        prefs.edit().putInt("rep", nm).apply()
        repMode = nm
        controller?.repeatMode = if (nm == 0) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE
    }

    if (full && curTitle.isNotEmpty()) {
        NowPlaying(curSong, playing, pos, dur, shuffle, repMode, controller, eqPreset,
            { eqPreset = (eqPreset + 1) % EQ_PRESETS.size; prefs.edit().putInt("pal", eqPreset).apply() },
            prefs, { full = false }, { lyricsBack = "player"; full = false; screen = "lyrics" }, cycleRep,
            { addTarget = curSong },
            { lyricsBack = "player"; full = false; screen = "meta" },
            { lyricsBack = "player"; full = false; screen = "equalizer" })
    } else {
    Box(Modifier.fillMaxSize().background(Bg)) {
    if (bc != null) Image(bc.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.4f)
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xCC070B10), Color(0xF2070B10)))))
    Column(Modifier.fillMaxSize().padding(16.dp).statusBarsPadding()) {
        Column(Modifier.weight(1f)) {
            if (screen == "inicio") {
                InicioScreen(
                    shown, prefs, counts, moods, favs,
                    onPlayList = { l, i ->
                        controller?.let { c ->
                            c.setMediaItems(l.map { toItem(it) }, i, 0L)
                            c.prepare(); c.play()
                            full = true
                        }
                    },
                    onOpenArtist = { a -> kind = "artist"; selected = a; screen = "songs" },
                    onMood = { code ->
                        val l = songs.filter { moods[it.id] == code }.shuffled()
                        controller?.let { c ->
                            if (l.isNotEmpty()) {
                                c.setMediaItems(l.map { toItem(it) }, 0, 0L)
                                c.prepare(); c.play()
                                full = true
                            }
                        }
                    },
                    onLibrary = { screen = "home" },
                    onStream = { screen = "stream" },
                    onDiscover = { screen = "discover" }
                )
            } else if (screen == "stream") {
                StreamScreen { goBack() }
            } else if (screen == "discover") {
                DiscoverScreen(prefs, { t ->
                    val s = StreamRegistry.register(t)
                    scope.launch(Dispatchers.IO) {
                        try {
                            val cv = t.cover
                            if (!cv.isNullOrEmpty()) {
                                coverFile(ctx, s.id).writeBytes(httpBytes(cv))
                                CoverState.ver++
                            }
                        } catch (e: Exception) { }
                    }
                    controller?.let { c ->
                        c.setMediaItems(listOf(toItem(s)), 0, 0L)
                        c.prepare(); c.play()
                        full = true
                    }
                }) { goBack() }
            } else if (screen == "info") {
                InfoScreen { goBack() }
            } else if (screen == "equalizer") {
                EqualizerScreen(prefs) { goBack() }
            } else if (screen == "home") {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    Text("root@musicivje:~# biblioteca", color = Neon, fontFamily = Mono, fontSize = 12.sp,
                        modifier = Modifier.padding(vertical = 8.dp))
                    HomeRow(0, "Todas las canciones", "${shown.size} canciones") { tab = 0; selected = null; screen = "songs" }
                    HomeRow(1, "Artistas", "${shown.map { keyOf("artist", it) }.distinct().size} artistas") { kind = "artist"; screen = "groups" }
                    HomeRow(2, "Álbumes", "${shown.map { keyOf("album", it) }.distinct().size} álbumes") { kind = "album"; screen = "groups" }
                    HomeRow(3, "Carpetas", "${shown.map { keyOf("folder", it) }.distinct().size} carpetas") { kind = "folder"; screen = "groups" }
                    HomeRow(8, "Listas de reproducción", "${playlists.size} listas") { screen = "playlists" }
                    HomeRow(10, "Streaming", "YouTube, Spotify y Deezer") { screen = "stream" }
                    HomeRow(11, "Ecualizador", "graves, agudos y efectos de sonido") { lyricsBack = "home"; screen = "equalizer" }
                    HomeRow(13, "Descubrir", "música libre: escucha y descarga") { screen = "discover" }
                    HomeRow(12, "Info", "quién hizo MusicIvJe y cómo contactarlo") { screen = "info" }
                    HomeRow(4, "Favorita", "${shown.count { it.id.toString() in favs }} canciones") { tab = 1; selected = null; screen = "songs" }
                    HomeRow(5, "Más escuchadas", "${shown.count { (counts[it.id] ?: 0) > 0 }} canciones") { tab = 2; selected = null; screen = "songs" }
                    HomeRow(6, "Caja de herramientas", "letras, portadas y datos") { screen = "toolbox" }
                    HomeRow(9, "Estado de ánimo", if (activeMood.isEmpty()) "elige un ánimo y filtra tu música" else "ACTIVO: " + moodName(activeMood)) { screen = "mood" }
                    HomeRow(7, "Ajustes", "letra en el carro") { screen = "settings" }
                }
            } else if (screen == "groups") {
                val groups = shown.groupBy { keyOf(kind, it) }.toList().sortedBy { labelOf(kind, it.first).lowercase() }
                Text("◀ " + when (kind) { "artist" -> "Artistas"; "album" -> "Álbumes"; else -> "Carpetas" },
                    color = Neon, fontFamily = Mono, fontSize = 13.sp,
                    modifier = Modifier.clickable { goBack() }.padding(vertical = 10.dp))
                LazyColumn(Modifier.weight(1f)) {
                    items(groups) { g ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 5.dp).glass().clickable { selected = g.first; screen = "songs" }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(labelOf(kind, g.first), color = Color(0xFFCCFFEE), fontFamily = Mono, fontSize = 14.sp, maxLines = 1)
                                Text("${g.second.size} canciones", color = Dim, fontFamily = Mono, fontSize = 11.sp)
                            }
                            Text("›", color = Dim, fontSize = 22.sp)
                        }
                    }
                }
            } else if (screen == "mood") {
                MoodScreen(
                    songs, moods, analyzing, aDone, aTotal, activeMood,
                    onAnalyze = {
                        if (!analyzing) {
                            analyzing = true
                            stopFlag = false
                            aDone = 0
                            aTotal = 0
                            scope.launch {
                                try {
                                    moods = analyzeAll(ctx, songs, moods, { stopFlag }, { d, t -> aDone = d; aTotal = t }) { saveMoods(prefs, it) }
                                } catch (e: Exception) { }
                                analyzing = false
                            }
                        }
                    },
                    onStop = { stopFlag = true },
                    onPick = { code ->
                        activeMood = if (activeMood == code) "" else code
                        prefs.edit().putString("mood", activeMood).apply()
                    },
                    onPlay = { code ->
                        val l = songs.filter { moods[it.id] == code }.shuffled()
                        controller?.let { c ->
                            if (l.isNotEmpty()) {
                                c.setMediaItems(l.map { toItem(it) }, 0, 0L)
                                c.prepare(); c.play()
                                full = true
                            }
                        }
                    },
                    onBack = { goBack() }
                )
            } else if (screen == "settings") {
                SettingsScreen(carOn, { carOn = it; prefs.edit().putBoolean("carlyrics", it).apply() },
                    xfade, { xfade = it; prefs.edit().putInt("xfade", it).apply() },
                    realViz, setRealViz,
                    wStyle, { wStyle = it; prefs.edit().putInt("wstyle", it).apply(); PlayerWidget.refresh(ctx) },
                    wAccent, { wAccent = it; prefs.edit().putInt("waccent", it).apply(); PlayerWidget.refresh(ctx) },
                    { goBack() })
            } else if (screen == "toolbox") {
                ToolboxHome({ goBack() }, { lyricsBack = "toolbox"; screen = "lyrics" }, { screen = "covers" }, { lyricsBack = "toolbox"; screen = "meta" })
            } else if (screen == "lyrics") {
                LyricsTool(songs, songs.find { it.id.toString() == curId }, { goBack() })
            } else if (screen == "meta") {
                MetaTool(songs, songs.find { it.id.toString() == curId }, meta.keys,
                    { id, mm ->
                        val nm = LinkedHashMap(meta)
                        if (mm == null) nm.remove(id) else nm[id] = mm
                        meta = nm
                        saveMeta(prefs, nm)
                    }, { goBack() })
            } else if (screen == "covers") {
                CoverTool(songs, songs.find { it.id.toString() == curId }, { goBack() })
            } else if (screen == "playlists") {
                Text("◀ Listas de reproducción", color = Neon, fontFamily = Mono, fontSize = 13.sp,
                    modifier = Modifier.clickable { goBack() }.padding(vertical = 10.dp))
                Text("+ NUEVA LISTA", color = Neon, fontFamily = Mono, fontSize = 12.sp,
                    modifier = Modifier.border(1.dp, Neon).clickable { addTarget = null; newName = ""; showNew = true }
                        .padding(horizontal = 12.dp, vertical = 12.dp))
                if (playlists.isEmpty()) Text("Aún no tienes listas. Crea una, o toca + en cualquier canción.",
                    color = Dim, fontFamily = Mono, fontSize = 12.sp, modifier = Modifier.padding(top = 16.dp))
                LazyColumn(Modifier.weight(1f)) {
                    items(playlists.toList()) { p ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 5.dp).glass()
                                .clickable { kind = "playlist"; selected = p.first; screen = "songs" }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(p.first, color = Color(0xFFCCFFEE), fontFamily = Mono, fontSize = 14.sp, maxLines = 1)
                                Text("${p.second.size} canciones", color = Dim, fontFamily = Mono, fontSize = 11.sp)
                            }
                            Text("✕", color = Dim, fontSize = 18.sp,
                                modifier = Modifier.defaultMinSize(48.dp, 48.dp).clickable { delTarget = p.first }.padding(12.dp))
                            Text("›", color = Dim, fontSize = 22.sp)
                        }
                    }
                }
            } else {
                Text("◀ " + (sel?.let { labelOf(kind, it) } ?: "biblioteca"), color = Neon, fontFamily = Mono, fontSize = 13.sp,
                    maxLines = 1, modifier = Modifier.clickable { goBack() }.padding(vertical = 10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NeonField(query, { query = it }, "buscar canción, artista o álbum", Modifier.weight(1f))
                    MicIcon(startVoice)
                }
                if (activeMood.isNotEmpty()) Text("ÁNIMO: " + moodName(activeMood) + "  ✕", color = Accent2, fontFamily = Mono, fontSize = 11.sp,
                    modifier = Modifier.clickable { activeMood = ""; prefs.edit().putString("mood", "").apply() }.padding(vertical = 8.dp))
                if (query.isNotBlank()) Text("${list.size} resultados", color = Dim, fontFamily = Mono, fontSize = 10.sp,
                    modifier = Modifier.padding(top = 6.dp))
                if (sel == null || kind == "playlist") {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        listOf("TODAS", "♥ ME ENCANTA", "MÁS ESCUCHADAS").forEachIndexed { i, n ->
                            Text(
                                n, color = if (sel == null && tab == i) Neon else Dim, fontFamily = Mono, fontSize = 12.sp,
                                maxLines = 1,
                                modifier = Modifier.clickable { selected = null; tab = i; prefs.edit().putInt("tab", i).apply() }
                                    .padding(horizontal = 8.dp, vertical = 12.dp)
                            )
                        }
                        Box {
                            Text(
                                "LISTAS ▾", color = if (sel != null && kind == "playlist") Neon else Dim,
                                fontFamily = Mono, fontSize = 12.sp, maxLines = 1,
                                modifier = Modifier.clickable { plMenu = true }.padding(horizontal = 8.dp, vertical = 12.dp)
                            )
                            DropdownMenu(
                                expanded = plMenu, onDismissRequest = { plMenu = false },
                                modifier = Modifier.background(Color(0xFF0B141C))
                            ) {
                                DropdownMenuItem(
                                    text = { Text("+ NUEVA LISTA", color = Neon, fontFamily = Mono, fontSize = 13.sp) },
                                    onClick = { plMenu = false; addTarget = null; newName = ""; showNew = true }
                                )
                                playlists.forEach { (name, ids) ->
                                    DropdownMenuItem(
                                        text = { Text("$name (${ids.size})", color = Color(0xFFCCFFEE), fontFamily = Mono, fontSize = 13.sp) },
                                        onClick = { plMenu = false; kind = "playlist"; selected = name; screen = "songs" }
                                    )
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("filtro .ext (toca):", color = Dim, fontFamily = Mono, fontSize = 11.sp)
                    Spacer(Modifier.weight(1f))
                    Text(if (sort == 0) "ORDEN: NOMBRE A-Z" else "ORDEN: FECHA MODIF.", color = Neon, fontFamily = Mono, fontSize = 11.sp,
                        modifier = Modifier
                            .clickable { sort = 1 - sort; prefs.edit().putInt("sort", sort).apply() }
                            .padding(horizontal = 8.dp, vertical = 12.dp))
                }
                Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    exts.take(8).forEach { e ->
                        val on = e !in hidden
                        Text(
                            ".$e", color = if (on) Neon else Color(0xFF556677), fontFamily = Mono, fontSize = 12.sp,
                            modifier = Modifier
                                .clickable {
                                    hidden = if (on) hidden + e else hidden - e
                                    prefs.edit().putStringSet("hidden", hidden).apply()
                                }
                                .padding(horizontal = 8.dp, vertical = 12.dp)
                        )
                    }
                }
                LazyColumn(Modifier.weight(1f)) {
                    if (sel != null && kind == "playlist") item {
                        PlaylistHeader(sel, list,
                            onPlay = {
                                controller?.let { c ->
                                    if (list.isNotEmpty()) {
                                        c.shuffleModeEnabled = false
                                        c.setMediaItems(list.map { toItem(it) }, 0, 0L)
                                        c.prepare(); c.play()
                                        full = true
                                    }
                                }
                            },
                            onShuffle = {
                                controller?.let { c ->
                                    if (list.isNotEmpty()) {
                                        c.shuffleModeEnabled = true
                                        c.setMediaItems(list.map { toItem(it) }, list.indices.random(), 0L)
                                        c.prepare(); c.play()
                                        full = true
                                    }
                                }
                            })
                    }
                    itemsIndexed(list) { idx, s ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                controller?.let { c ->
                                    c.setMediaItems(list.map { toItem(it) }, idx, 0L)
                                    c.prepare(); c.play()
                                    full = true
                                }
                                prefs.edit().putInt("p${s.id}", (counts[s.id] ?: 0) + 1).apply(); tick++
                            }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CoverThumb(s, Modifier.size(52.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(s.title, color = if (curId == s.id.toString()) Neon else Color(0xFFCCFFEE),
                                    fontFamily = Mono, fontSize = 14.sp)
                                Text("${s.artist} · .${s.ext} · ${fmt(s.sec)}", color = Dim, fontFamily = Mono, fontSize = 11.sp)
                            }
                            val fav = s.id.toString() in favs
                            Text(
                                if (fav) "♥" else "♡", color = if (fav) Neon else Dim, fontSize = 22.sp,
                                modifier = Modifier.defaultMinSize(48.dp, 48.dp).clickable {
                                    favs = if (fav) favs - s.id.toString() else favs + s.id.toString()
                                    prefs.edit().putStringSet("favs", favs).apply()
                                }.padding(12.dp)
                            )
                            if (sel != null && kind == "playlist") Text(
                                "−", color = Dim, fontSize = 22.sp,
                                modifier = Modifier.defaultMinSize(48.dp, 48.dp).clickable {
                                    val m = LinkedHashMap(playlists)
                                    m[sel] = (m[sel] ?: listOf()).filter { id -> id != s.id }
                                    playlists = m; savePl(prefs, m)
                                }.padding(12.dp)
                            ) else Text(
                                "+", color = Dim, fontSize = 22.sp,
                                modifier = Modifier.defaultMinSize(48.dp, 48.dp).clickable { addTarget = s }.padding(12.dp)
                            )
                        }
                    }
                }
            }
        }
        if (curTitle.isNotEmpty()) {
            MiniBar(curSong?.title ?: curTitle,
                curSong?.artist ?: curArtist, curId, playing, pos, dur, EQ_PRESETS[eqPreset],
                onEq = { eqPreset = (eqPreset + 1) % EQ_PRESETS.size; prefs.edit().putInt("pal", eqPreset).apply() },
                onPlay = { controller?.let { if (it.isPlaying) it.pause() else it.play() } },
                onNext = { controller?.seekToNextMediaItem() },
                onOpen = { full = true })
        }
    }
    }
    }
}

@Composable
fun MiniBar(
    title: String, artist: String, id: String, playing: Boolean, pos: Long, dur: Long, colors: List<Color>,
    onEq: () -> Unit, onPlay: () -> Unit, onNext: () -> Unit, onOpen: () -> Unit
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val bmp by produceState<Bitmap?>(null, id, CoverState.ver) { value = id.toLongOrNull()?.let { loadCover(ctx, it) } }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.09f))) {
        Eq(playing, colors, 18.dp, onEq)
        Row(Modifier.fillMaxWidth().clickable { onOpen() }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            val b = bmp
            if (b != null) Image(b.asImageBitmap(), "portada", Modifier.size(48.dp), contentScale = ContentScale.Crop)
            else Box(Modifier.size(48.dp).background(Color(0xFF16222C)), contentAlignment = Alignment.Center) {
                Text("♪", color = Neon, fontSize = 22.sp)
            }
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(title, color = Color(0xFFCCFFEE), fontFamily = Mono, fontSize = 14.sp, maxLines = 1)
                Text(artist, color = Dim, fontFamily = Mono, fontSize = 11.sp, maxLines = 1)
            }
            PlayRing(playing, if (dur > 0) pos.toFloat() / dur else 0f, onPlay)
            MiniIcon(0, onNext)
            MiniIcon(1, onOpen)
        }
    }
}

@Composable
fun PlayRing(playing: Boolean, progress: Float, onClick: () -> Unit) {
    Canvas(Modifier.size(48.dp).clickable { onClick() }) {
        val w = size.width
        val c = Offset(w / 2f, w / 2f)
        val u = w * 0.17f
        val pad = 3f
        drawCircle(Neon.copy(alpha = 0.25f), w / 2f - pad, c, style = Stroke(4f))
        drawArc(
            color = Neon, startAngle = -90f, sweepAngle = 360f * progress.coerceIn(0f, 1f), useCenter = false,
            topLeft = Offset(pad, pad), size = GSize(w - 2 * pad, w - 2 * pad), style = Stroke(4f, cap = StrokeCap.Round)
        )
        if (playing) {
            drawRect(Neon, Offset(c.x - u * 0.9f, c.y - u), GSize(u * 0.7f, u * 2f))
            drawRect(Neon, Offset(c.x + u * 0.2f, c.y - u), GSize(u * 0.7f, u * 2f))
        } else {
            val p = Path()
            p.moveTo(c.x - u * 0.7f, c.y - u * 1.2f); p.lineTo(c.x - u * 0.7f, c.y + u * 1.2f)
            p.lineTo(c.x + u * 1.1f, c.y); p.close()
            drawPath(p, Neon)
        }
    }
}

@Composable
fun MiniIcon(kind: Int, onClick: () -> Unit) {
    Canvas(Modifier.size(44.dp).clickable { onClick() }) {
        val w = size.width
        val c = Offset(w / 2f, w / 2f)
        val u = w * 0.2f
        if (kind == 0) {
            val p = Path()
            p.moveTo(c.x - u * 1.1f, c.y - u); p.lineTo(c.x - u * 1.1f, c.y + u)
            p.lineTo(c.x + u * 0.7f, c.y); p.close()
            drawPath(p, Neon)
            drawRect(Neon, Offset(c.x + u * 0.85f, c.y - u), GSize(u * 0.35f, u * 2f))
        } else {
            for (i in 0..2) drawLine(Neon, Offset(c.x - u * 1.3f, c.y - u + i * u), Offset(c.x + u * 0.5f, c.y - u + i * u), 3f, StrokeCap.Round)
            drawCircle(Neon, u * 0.45f, Offset(c.x + u * 0.9f, c.y + u))
            drawLine(Neon, Offset(c.x + u * 1.3f, c.y + u), Offset(c.x + u * 1.3f, c.y - u * 0.5f), 3f, StrokeCap.Round)
        }
    }
}
