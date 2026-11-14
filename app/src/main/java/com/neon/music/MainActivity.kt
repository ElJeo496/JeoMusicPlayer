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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.geometry.CornerRadius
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

data class Song(val id: Long, val title: String, val artist: String, val ext: String, val sec: Long, val path: String = "", val mod: Long = 0, val album: String = "")

fun fmt(sec: Long) = "%d:%02d".format(sec / 60, sec % 60)

fun loadSongs(ctx: Context): List<Song> {
    val out = mutableListOf<Song>()
    val cols = arrayOf(
        MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
        MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.DATA,
        MediaStore.Audio.Media.DATE_MODIFIED, MediaStore.Audio.Media.ALBUM
    )
    ctx.contentResolver.query(AUDIO_URI, cols, null, null, MediaStore.Audio.Media.TITLE)?.use { c ->
        while (c.moveToNext()) {
            out.add(
                Song(
                    c.getLong(0), c.getString(1) ?: "?", c.getString(2) ?: "",
                    (c.getString(3) ?: "").substringAfterLast('.', "").lowercase(), c.getLong(4) / 1000, c.getString(5) ?: "", c.getLong(6), c.getString(7) ?: ""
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
                drawArc(color = Neon,
