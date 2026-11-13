package com.neon.music

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer

val Neon = Color(0xFF00FFD5)
val Bg = Color(0xFF070B10)
val Mono = FontFamily.Monospace
val AUDIO_URI = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI

data class Song(val id: Long, val title: String, val artist: String, val ext: String, val sec: Long)

fun loadSongs(ctx: Context): List<Song> {
    val out = mutableListOf<Song>()
    val cols = arrayOf(
        MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
        MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.DURATION
    )
    ctx.contentResolver.query(AUDIO_URI, cols, null, null, MediaStore.Audio.Media.TITLE)?.use { c ->
        while (c.moveToNext()) {
            out.add(
                Song(
                    c.getLong(0), c.getString(1) ?: "?", c.getString(2) ?: "",
                    (c.getString(3) ?: "").substringAfterLast('.', "").lowercase(), c.getLong(4) / 1000
                )
            )
        }
    }
    return out
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val player = ExoPlayer.Builder(this).build()
        setContent { App(player) }
    }
}

@Composable
fun App(player: ExoPlayer) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var songs by remember { mutableStateOf(listOf<Song>()) }
    var hidden by remember { mutableStateOf(setOf("opus", "amr")) }
    var current by remember { mutableStateOf<Song?>(null) }
    val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
               else Manifest.permission.READ_EXTERNAL_STORAGE
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) songs = loadSongs(ctx)
    }
    LaunchedEffect(Unit) { launcher.launch(perm) }

    val exts = songs.map { it.ext }.filter { it.isNotEmpty() }.distinct().sorted()
    val shown = songs.filter { it.ext !in hidden && it.sec >= 30 }

    Column(Modifier.fillMaxSize().background(Bg).padding(16.dp).statusBarsPadding()) {
        Text("root@neon-music:~# ls ~/musica", color = Neon, fontFamily = Mono, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        Text("filtro .ext (toca para ocultar/mostrar):", color = Color(0xFF778899), fontFamily = Mono, fontSize = 11.sp)
        Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            exts.take(8).forEach { e ->
                val on = e !in hidden
                Text(
                    ".$e", color = if (on) Neon else Color(0xFF556677), fontFamily = Mono, fontSize = 12.sp,
                    modifier = Modifier
                        .border(1.dp, if (on) Neon else Color(0xFF223344))
                        .clickable { hidden = if (on) hidden + e else hidden - e }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }
        LazyColumn(Modifier.weight(1f)) {
            items(shown) { s ->
                Column(Modifier.fillMaxWidth().clickable {
                    current = s
                    player.setMediaItem(MediaItem.fromUri(ContentUris.withAppendedId(AUDIO_URI, s.id)))
                    player.prepare(); player.play()
                }.padding(vertical = 10.dp)) {
                    Text(s.title, color = Color(0xFFCCFFEE), fontFamily = Mono, fontSize = 14.sp)
                    Text("${s.artist} · .${s.ext}", color = Color(0xFF778899), fontFamily = Mono, fontSize = 11.sp)
                }
            }
        }
        current?.let {
            Text("▶ ${it.title}", color = Neon, fontFamily = Mono, fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth().border(1.dp, Neon).clickable {
                    if (player.isPlaying) player.pause() else player.play()
                }.padding(12.dp))
        }
    }
}
