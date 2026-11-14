package com.neon.music

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs

data class LrcHit(val track: String, val artist: String, val album: String, val dur: Int, val synced: String?, val plain: String?)

private fun JSONObject.str(k: String): String? = if (isNull(k)) null else getString(k)

fun lrcFile(s: Song) = File(s.path.substringBeforeLast('.', s.path) + ".lrc")

suspend fun searchLrclib(track: String, artist: String): List<LrcHit> = withContext(Dispatchers.IO) {
    val q = StringBuilder("track_name=" + URLEncoder.encode(track, "UTF-8"))
    if (artist.isNotBlank()) q.append("&artist_name=").append(URLEncoder.encode(artist, "UTF-8"))
    val c = URL("https://lrclib.net/api/search?" + q.toString()).openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 10000
        c.readTimeout = 15000
        c.setRequestProperty("User-Agent", "JeoMusicPlayer/0.3 (uso personal)")
        if (c.responseCode != 200) throw RuntimeException("HTTP " + c.responseCode)
        val arr = JSONArray(c.inputStream.bufferedReader().use { it.readText() })
        val out = ArrayList<LrcHit>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val syn = o.str("syncedLyrics")?.takeIf { it.isNotBlank() }
            val pl = o.str("plainLyrics")?.takeIf { it.isNotBlank() }
            if (syn == null && pl == null) continue
            out.add(LrcHit(o.str("trackName") ?: o.str("name") ?: "?", o.str("artistName") ?: "",
                o.str("albumName") ?: "", o.optInt("duration"), syn, pl))
        }
        out
    } finally {
        c.disconnect()
    }
}

@Composable
fun NeonField(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier) {
    Box(modifier.border(1.dp, Dim).padding(12.dp)) {
        if (value.isEmpty()) Text(hint, color = Dim, fontFamily = Mono, fontSize = 14.sp)
        BasicTextField(
            value, onChange, singleLine = true,
            textStyle = TextStyle(color = Color(0xFFCCFFEE), fontFamily = Mono, fontSize = 14.sp),
            cursorBrush = SolidColor(Neon), modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun ToolboxHome(onBack: () -> Unit, onLyrics: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Text("◀ Caja de herramientas", color = Neon, fontFamily = Mono, fontSize = 13.sp,
            modifier = Modifier.clickable { onBack() }.padding(vertical = 10.dp))
        HomeRow(0, "Buscar letras en línea", "guarda un .lrc junto a la canción") { onLyrics() }
        HomeRow(2, "Buscar portadas", "próximamente", false) { }
        HomeRow(1, "Editar datos de la canción", "próximamente", false) { }
    }
}

@Composable
fun LyricsTool(songs: List<Song>, current: Song?, onBack: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val hasAll = Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()
    var target by remember { mutableStateOf(current) }
    var title by remember { mutableStateOf("") }
    var artist by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf(listOf<LrcHit>()) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("") }

    val search: () -> Unit = {
        if (title.isNotBlank() && !busy) {
            busy = true
            status = "buscando…"
            scope.launch {
                try {
                    val t = target
                    val r = searchLrclib(title.trim(), artist.trim())
                    hits = if (t != null) r.sortedBy { abs(it.dur - t.sec) } else r
                    status = if (r.isEmpty()) "sin resultados; prueba con otro título o artista"
                             else "${r.size} resultados: toca uno para guardarlo"
                } catch (e: Exception) {
                    status = "no se pudo buscar (¿hay internet?): " + (e.message ?: "")
                }
                busy = false
            }
        }
    }
    LaunchedEffect(target?.id) {
        val t = target
        if (t != null) {
            title = t.title
            artist = if (t.artist.isBlank() || t.artist == "<unknown>") "" else t.artist
            hits = listOf()
            search()
        }
    }

    fun save(h: LrcHit) {
        val t = target
        if (t == null) { status = "elige una canción primero"; return }
        if (!hasAll) { status = "falta el acceso a archivos (botón de abajo)"; return }
        val txt = h.synced ?: h.plain ?: return
        scope.launch {
            try {
                withContext(Dispatchers.IO) { lrcFile(t).writeText(txt) }
                status = "✓ guardada como " + lrcFile(t).name
            } catch (e: Exception) {
                status = "no se pudo guardar: " + (e.message ?: "")
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Text("◀ Buscar letras", color = Neon, fontFamily = Mono, fontSize = 13.sp,
            modifier = Modifier.clickable { if (picker) picker = false else onBack() }.padding(vertical = 10.dp))
        if (picker) {
            NeonField(filter, { filter = it }, "filtrar canciones", Modifier.fillMaxWidth())
            val fl = songs.filter { filter.isBlank() || it.title.contains(filter, true) || it.artist.contains(filter, true) }
            LazyColumn(Modifier.weight(1f)) {
                items(fl) { s ->
                    Column(Modifier.fillMaxWidth().clickable { target = s; picker = false }.padding(vertical = 10.dp)) {
                        Text(s.title, color = Color(0xFFCCFFEE), fontFamily = Mono, fontSize = 14.sp, maxLines = 1)
                        Text(s.artist, color = Dim, fontFamily = Mono, fontSize = 11.sp, maxLines = 1)
                    }
                }
            }
        } else {
            Text("canción: " + (target?.title ?: "ninguna"), color = Color(0xFFCCFFEE), fontFamily = Mono, fontSize = 13.sp, maxLines = 1)
            Text("ELEGIR OTRA CANCIÓN", color = Neon, fontFamily = Mono, fontSize = 12.sp,
                modifier = Modifier.clickable { picker = true; filter = "" }.padding(vertical = 12.dp))
            NeonField(title, { title = it }, "título", Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            NeonField(artist, { artist = it }, "artista (opcional)", Modifier.fillMaxWidth())
            Text(if (busy) "BUSCANDO…" else "BUSCAR", color = Neon, fontFamily = Mono, fontSize = 13.sp,
                modifier = Modifier.clickable { search() }.padding(vertical = 14.dp))
            Text(status, color = Dim, fontFamily = Mono, fontSize = 11.sp)
            if (!hasAll) Text("[ dar acceso a archivos para poder guardar ]", color = Neon, fontFamily = Mono, fontSize = 12.sp,
                modifier = Modifier.clickable {
                    ctx.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:" + ctx.packageName)))
                }.padding(vertical = 12.dp))
            val t = target
            LazyColumn(Modifier.weight(1f)) {
                items(hits) { h ->
                    val match = t != null && abs(h.dur - t.sec) <= 3
                    Column(Modifier.fillMaxWidth().clickable { save(h) }.padding(vertical = 10.dp)) {
                        Text(h.track + " — " + h.artist, color = Color(0xFFCCFFEE), fontFamily = Mono, fontSize = 13.sp, maxLines = 1)
                        Text(h.album + " · " + fmt(h.dur.toLong()) + " · " + (if (h.synced != null) "SINCRONIZADA" else "SOLO TEXTO") +
                            (if (match) " · DURACIÓN COINCIDE" else ""),
                            color = if (match) Neon else Dim, fontFamily = Mono, fontSize = 10.sp)
                    }
                }
            }
        }
    }
}
