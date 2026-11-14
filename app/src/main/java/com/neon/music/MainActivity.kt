package com.neon.music

import android.Manifest
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.os.Build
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.delay

val Neon = Color(0xFF00FFD5)
val Bg = Color(0xFF070B10)
val Dim = Color(0xFF778899)
val Mono = FontFamily.Monospace
val AUDIO_URI = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI

val EQ_PRESETS = listOf(
    listOf(Color(0xFFFF2D2D), Color(0xFFFFE600), Color(0xFF00FF5A)),
    listOf(Color(0xFFFF4FD8), Color(0xFF3D7BFF)),
    listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta),
    listOf(Neon, Neon)
)
val EQ_NAMES = listOf("carro", "azul-rosa", "arcoíris", "neón")

data class Song(val id: Long, val title: String, val artist: String, val ext: String, val sec: Long, val path: String = "")

fun fmt(sec: Long) = "%d:%02d".format(sec / 60, sec % 60)

fun loadSongs(ctx: Context): List<Song> {
    val out = mutableListOf<Song>()
    val cols = arrayOf(
        MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
        MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.DATA
    )
    ctx.contentResolver.query(AUDIO_URI, cols, null, null, MediaStore.Audio.Media.TITLE)?.use { c ->
        while (c.moveToNext()) {
            out.add(
                Song(
                    c.getLong(0), c.getString(1) ?: "?", c.getString(2) ?: "",
                    (c.getString(3) ?: "").substringAfterLast('.', "").lowercase(), c.getLong(4) / 1000, c.getString(5) ?: ""
                )
            )
        }
    }
    return out
}

fun toItem(s: Song) = MediaItem.Builder()
    .setMediaId(s.id.toString())
    .setUri(ContentUris.withAppendedId(AUDIO_URI, s.id))
    .setMediaMetadata(MediaMetadata.Builder().setTitle(s.title).setArtist(s.artist).build())
    .build()

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { App() }
    }
}

@Composable
fun Eq(playing: Boolean, colors: List<Color>, onTap: () -> Unit) {
    val t = rememberInfiniteTransition(label = "eq")
    Row(
        Modifier.fillMaxWidth().height(40.dp).clickable { onTap() },
        horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom
    ) {
        for (i in 0 until 24) {
            val h by t.animateFloat(
                0.15f, 1f,
                infiniteRepeatable(tween(450 + (i * 97) % 700, easing = LinearEasing), RepeatMode.Reverse),
                label = "b$i"
            )
            Box(
                Modifier.weight(1f).fillMaxHeight(if (playing) h else 0.1f)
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

@Composable
fun App() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("jeo", Context.MODE_PRIVATE) }
    var songs by remember { mutableStateOf(listOf<Song>()) }
    var hidden by remember { mutableStateOf((prefs.getStringSet("hidden", setOf("opus", "amr")) ?: setOf()).toSet()) }
    var favs by remember { mutableStateOf((prefs.getStringSet("favs", emptySet()) ?: setOf()).toSet()) }
    var eqPreset by remember { mutableStateOf(prefs.getInt("eq", 0)) }
    var tab by remember { mutableStateOf(prefs.getInt("tab", 0)) }
    var tick by remember { mutableStateOf(0) }
    var full by remember { mutableStateOf(false) }

    var controller by remember { mutableStateOf<MediaController?>(null) }
    var playing by remember { mutableStateOf(false) }
    var curId by remember { mutableStateOf("") }
    var curTitle by remember { mutableStateOf("") }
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
                shuffle = p.shuffleModeEnabled
                repeat = p.repeatMode
                prefs.edit().putBoolean("shuffle", p.shuffleModeEnabled).putInt("repeat", p.repeatMode).apply()
            }
        }
        if (c != null) {
            c.shuffleModeEnabled = prefs.getBoolean("shuffle", false)
            c.repeatMode = prefs.getInt("repeat", Player.REPEAT_MODE_OFF)
            c.addListener(l)
            playing = c.isPlaying; curId = c.currentMediaItem?.mediaId ?: ""
            curTitle = c.mediaMetadata.title?.toString() ?: ""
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
        if (r[perm] == true) songs = loadSongs(ctx)
    }
    LaunchedEffect(Unit) { launcher.launch(perms) }

    val exts = songs.map { it.ext }.filter { it.isNotEmpty() }.distinct().sorted()
    val shown = songs.filter { it.ext !in hidden && it.sec >= 30 }
    val counts = remember(songs, tick) { songs.associate { it.id to prefs.getInt("p${it.id}", 0) } }
    val list = when (tab) {
        1 -> shown.filter { it.id.toString() in favs }
        2 -> shown.filter { (counts[it.id] ?: 0) > 0 }.sortedByDescending { counts[it.id] ?: 0 }
        else -> shown
    }

    BackHandler(enabled = full) { full = false }
    if (full && curTitle.isNotEmpty()) {
        NowPlaying(songs.find { it.id.toString() == curId }, playing, pos, dur, shuffle, repeat, controller, eqPreset,
            { eqPreset = (eqPreset + 1) % EQ_PRESETS.size; prefs.edit().putInt("eq", eqPreset).apply() },
            prefs, { full = false })
    } else {
    Column(Modifier.fillMaxSize().background(Bg).padding(16.dp).statusBarsPadding()) {
        Text("root@neon-music:~# ls ~/musica", color = Neon, fontFamily = Mono, fontSize = 12.sp)
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("TODAS", "♥ ME ENCANTA", "MÁS ESCUCHADAS").forEachIndexed { i, n ->
                Text(
                    n, color = if (tab == i) Neon else Dim, fontFamily = Mono, fontSize = 11.sp,
                    modifier = Modifier.border(1.dp, if (tab == i) Neon else Color(0xFF223344))
                        .clickable { tab = i; prefs.edit().putInt("tab", i).apply() }.padding(horizontal = 10.dp, vertical = 12.dp)
                )
            }
        }
        Text("filtro .ext (toca para ocultar/mostrar):", color = Dim, fontFamily = Mono, fontSize = 11.sp,
            modifier = Modifier.padding(top = 10.dp))
        Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            exts.take(8).forEach { e ->
                val on = e !in hidden
                Text(
                    ".$e", color = if (on) Neon else Color(0xFF556677), fontFamily = Mono, fontSize = 12.sp,
                    modifier = Modifier
                        .border(1.dp, if (on) Neon else Color(0xFF223344))
                        .clickable {
                            hidden = if (on) hidden + e else hidden - e
                            prefs.edit().putStringSet("hidden", hidden).apply()
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }
        LazyColumn(Modifier.weight(1f)) {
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
                }
            }
        }
        if (curTitle.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().border(1.dp, Neon).padding(12.dp)) {
                Text("▶ $curTitle  ⤢", color = Neon, fontFamily = Mono, fontSize = 13.sp, maxLines = 1,
                    modifier = Modifier.fillMaxWidth().clickable { full = true }.padding(vertical = 8.dp))
                Eq(playing, EQ_PRESETS[eqPreset]) {
                    eqPreset = (eqPreset + 1) % EQ_PRESETS.size
                    prefs.edit().putInt("eq", eqPreset).apply()
                }
                Text("eq: ${EQ_NAMES[eqPreset]} (toca para cambiar)", color = Dim, fontFamily = Mono, fontSize = 10.sp)
                Slider(
                    value = pos.toFloat().coerceAtMost(dur.toFloat().coerceAtLeast(1f)),
                    onValueChange = { pos = it.toLong(); controller?.seekTo(it.toLong()) },
                    valueRange = 0f..dur.toFloat().coerceAtLeast(1f),
                    colors = SliderDefaults.colors(thumbColor = Neon, activeTrackColor = Neon)
                )
                Text("${fmt(pos / 1000)} / ${fmt(dur / 1000)}", color = Dim, fontFamily = Mono, fontSize = 11.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically) {
                    IconBtn(4, shuffle) { controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }
                    IconBtn(0) { controller?.seekToPreviousMediaItem() }
                    IconBtn(if (playing) 2 else 1, big = true) {
                        controller?.let { if (it.isPlaying) it.pause() else it.play() }
                    }
                    IconBtn(3) { controller?.seekToNextMediaItem() }
                    IconBtn(if (repeat == Player.REPEAT_MODE_ONE) 6 else 5, repeat != Player.REPEAT_MODE_OFF) {
                        controller?.let {
                            it.repeatMode = when (it.repeatMode) {
                                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                                else -> Player.REPEAT_MODE_OFF
                            }
                        }
                    }
                    IconBtn(7) { controller?.let { it.stop(); it.clearMediaItems() }; curTitle = "" }
                }
            }
        }
    }
    }
}
