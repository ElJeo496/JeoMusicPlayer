package com.neon.music

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.net.HttpURLConnection
import java.net.URL

object LibraryState {
    var ver by mutableStateOf(0)
}

/** Pistas en streaming que están sonando o sonaron (para mostrarlas en el reproductor). */
object StreamRegistry {
    val songs = HashMap<Long, Song>()
    val tracks = HashMap<Long, Track>()

    fun idOf(t: Track): Long = -Math.abs((t.source + ":" + t.id).hashCode().toLong()) - 1L

    fun register(t: Track): Song {
        val id = idOf(t)
        val s = Song(id, t.title, t.artist, t.ext, t.dur.toLong(), t.stream, System.currentTimeMillis() / 1000, t.album)
        songs[id] = s
        tracks[id] = t
        return s
    }
}

private fun toast(ctx: Context, msg: String) {
    Handler(Looper.getMainLooper()).post { Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show() }
}

private fun openFollow(u: String): HttpURLConnection {
    var url = u
    for (i in 0 until 6) {
        val c = URL(url).openConnection() as HttpURLConnection
        c.instanceFollowRedirects = false
        c.connectTimeout = 15000
        c.readTimeout = 30000
        c.setRequestProperty("User-Agent", "MusicIvJe/1.0 (uso personal)")
        val code = c.responseCode
        if (code in 300..399) {
            val loc = c.getHeaderField("Location") ?: throw RuntimeException("redirección inválida")
            url = URL(URL(url), loc).toString()
            c.disconnect()
            continue
        }
        if (code != 200) {
            c.disconnect()
            throw RuntimeException("HTTP $code")
        }
        return c
    }
    throw RuntimeException("demasiadas redirecciones")
}

private fun saveToLibrary(ctx: Context, t: Track, url: String, onPct: (Int) -> Unit): Long {
    if (Build.VERSION.SDK_INT < 29) throw RuntimeException("la descarga requiere Android 10 o superior")
    val ext = cleanExt(t.ext)
    val mime = when (ext) {
        "mp3" -> "audio/mpeg"
        "ogg", "oga", "opus" -> "audio/ogg"
        "flac" -> "audio/flac"
        "m4a", "mp4", "aac" -> "audio/mp4"
        "wav" -> "audio/x-wav"
        else -> "audio/mpeg"
    }
    val safe = (t.artist + " - " + t.title).replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().take(90)
    val values = ContentValues().apply {
        put(MediaStore.Audio.Media.DISPLAY_NAME, "$safe.$ext")
        put(MediaStore.Audio.Media.MIME_TYPE, mime)
        put(MediaStore.Audio.Media.TITLE, t.title)
        put(MediaStore.Audio.Media.ARTIST, t.artist)
        if (t.album.isNotBlank()) put(MediaStore.Audio.Media.ALBUM, t.album)
        put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/MusicIvJe")
        put(MediaStore.Audio.Media.IS_PENDING, 1)
    }
    val resolver = ctx.contentResolver
    val uri = resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
        ?: throw RuntimeException("no se pudo crear el archivo")
    try {
        val c = openFollow(url)
        try {
            val total = c.contentLengthLong
            val out = resolver.openOutputStream(uri) ?: throw RuntimeException("no se pudo escribir")
            out.use { o ->
                c.inputStream.use { inp ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var last = -1
                    while (true) {
                        val n = inp.read(buf)
                        if (n < 0) break
                        o.write(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val p = (done * 100 / total).toInt()
                            if (p != last) {
                                last = p
                                onPct(p)
                            }
                        }
                    }
                }
            }
        } finally {
            c.disconnect()
        }
        val v2 = ContentValues()
        v2.put(MediaStore.Audio.Media.IS_PENDING, 0)
        resolver.update(uri, v2, null, null)
        return ContentUris.parseId(uri)
    } catch (e: Exception) {
        try { resolver.delete(uri, null, null) } catch (x: Exception) { }
        throw e
    }
}

/** Descarga pistas de fuentes libres a Música/MusicIvJe y las suma a la biblioteca local. */
object DownloadCenter {
    val status = mutableStateMapOf<String, String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun key(t: Track): String = t.source + ":" + t.id

    fun start(ctx: Context, t0: Track) {
        val k = key(t0)
        val cur = status[k]
        if (cur != null && !cur.startsWith("error")) return
        status[k] = "0 %"
        val app = ctx.applicationContext
        toast(app, "Descargando «" + t0.title + "»…")
        scope.launch {
            try {
                val t = resolveTrack(t0)
                val url = t.download ?: throw RuntimeException("la fuente o el artista no permiten descargar esta pista")
                val id = saveToLibrary(app, t, url) { p -> status[k] = "$p %" }
                val cv = t.cover
                if (!cv.isNullOrEmpty()) {
                    try { coverFile(app, id).writeBytes(httpBytes(cv)) } catch (e: Exception) { }
                }
                status[k] = "✓ en tu biblioteca"
                LibraryState.ver++
                CoverState.ver++
                toast(app, "✓ «" + t.title + "» ya está en tu biblioteca (Música/MusicIvJe)")
            } catch (e: Exception) {
                status[k] = "error: " + (e.message ?: "falló la descarga")
                toast(app, "No se pudo descargar: " + (e.message ?: "error"))
            }
        }
    }
}

@Composable
fun DiscoverScreen(prefs: SharedPreferences, onPlay: (Track) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var source by remember { mutableStateOf(prefs.getString("disc_src", "OPENVERSE") ?: "OPENVERSE") }
    var q by remember { mutableStateOf("") }
    var key by remember { mutableStateOf(prefs.getString("jamendo_key", "") ?: "") }
    var results by remember { mutableStateOf(listOf<Track>()) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val search: () -> Unit = {
        if (q.isNotBlank() && !busy) {
            busy = true
            status = "buscando…"
            scope.launch {
                try {
                    results = searchSources(q.trim(), source, key)
                    status = if (results.isEmpty()) "sin resultados" else "${results.size} resultados"
                } catch (e: Exception) {
                    status = "no se pudo buscar: " + (e.message ?: "")
                }
                busy = false
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Text("◀ Descubrir (música libre)", color = Neon, fontFamily = Mono, fontSize = 13.sp,
            modifier = Modifier.clickable { onBack() }.padding(vertical = 10.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SOURCES.forEach { s ->
                Chip(s, source == s) {
                    source = s
                    prefs.edit().putString("disc_src", s).apply()
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            NeonField(q, { q = it }, "buscar por título o artista", Modifier.weight(1f))
            Text(if (busy) "…" else "IR", color = Neon, fontFamily = Mono, fontSize = 13.sp,
                modifier = Modifier.clickable { search() }.padding(14.dp))
        }
        if (source == "JAMENDO") Row(verticalAlignment = Alignment.CenterVertically) {
            NeonField(key, { key = it }, "clave gratuita de developer.jamendo.com", Modifier.weight(1f))
            Text("GUARDAR", color = Neon, fontFamily = Mono, fontSize = 11.sp,
                modifier = Modifier.clickable { prefs.edit().putString("jamendo_key", key.trim()).apply(); status = "clave guardada" }
                    .padding(12.dp))
        }
        Text(status, color = Dim, fontFamily = Mono, fontSize = 11.sp)
        Text("Solo fuentes con licencias abiertas o que el artista permite. Las descargas quedan en Música/MusicIvJe " +
            "y aparecen en tu biblioteca. Respeta la licencia de cada pista.",
            color = Dim, fontFamily = Mono, fontSize = 9.sp, modifier = Modifier.padding(vertical = 4.dp))
        LazyColumn(Modifier.weight(1f)) {
            items(results) { t ->
                val st = DownloadCenter.status[DownloadCenter.key(t)]
                val canDl = t.download != null || t.source == "ARCHIVE"
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    RemoteImage(t.cover ?: "", Modifier.size(56.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(t.title, color = Color(0xFFE8F6FF), fontFamily = Mono, fontSize = 13.sp, maxLines = 1)
                        Text(t.artist + " · " + t.source + " · " + t.license, color = Dim, fontFamily = Mono,
                            fontSize = 10.sp, maxLines = 2)
                    }
                    Text("▶", color = Neon, fontSize = 22.sp, modifier = Modifier.clickable {
                        scope.launch {
                            try {
                                onPlay(resolveTrack(t))
                            } catch (e: Exception) {
                                status = "no se pudo reproducir: " + (e.message ?: "")
                            }
                        }
                    }.padding(10.dp))
                    Text(
                        st ?: if (canDl) "DESCARGAR" else "SIN DESCARGA",
                        color = if (st != null && st.startsWith("error")) Accent2 else if (canDl) Neon else Dim,
                        fontFamily = Mono, fontSize = 9.sp,
                        modifier = Modifier.width(78.dp).clickable(enabled = canDl) { DownloadCenter.start(ctx, t) }.padding(6.dp)
                    )
                }
            }
        }
    }
}
