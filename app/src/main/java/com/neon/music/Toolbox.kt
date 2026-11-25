package com.neon.music

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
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

data class LrcHit(
    val track: String, val artist: String, val album: String, val dur: Int, val synced: String?, val plain: String?,
    val source: String = "LRCLIB"
)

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

private fun encPath(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

private fun httpGetRef(u: String, referer: String): String {
    val c = URL(u).openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 10000
        c.readTimeout = 15000
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36")
        c.setRequestProperty("Referer", referer)
        if (c.responseCode != 200) throw RuntimeException("HTTP " + c.responseCode)
        return c.inputStream.bufferedReader().use { it.readText() }
    } finally {
        c.disconnect()
    }
}

/** Busca letras en varias fuentes: LRCLIB, LYRICS.OVH y NETEASE (no oficial). */
suspend fun searchLyricsAll(track: String, artist: String): List<LrcHit> = withContext(Dispatchers.IO) {
    val out = ArrayList<LrcHit>()
    try { out.addAll(searchLrclib(track, artist)) } catch (e: Exception) { }
    if (artist.isNotBlank()) {
        try {
            val j = JSONObject(httpGetRef("https://api.lyrics.ovh/v1/" + encPath(artist) + "/" + encPath(track), "https://lyrics.ovh"))
            val l = j.str("lyrics")
            if (!l.isNullOrBlank()) out.add(LrcHit(track, artist, "", 0, null, l.trim(), "LYRICS.OVH"))
        } catch (e: Exception) { }
    }
    try {
        val q = URLEncoder.encode((artist + " " + track).trim(), "UTF-8")
        val songs = JSONObject(httpGetRef("https://music.163.com/api/search/get/web?s=$q&type=1&offset=0&limit=5", "https://music.163.com"))
            .getJSONObject("result").getJSONArray("songs")
        for (i in 0 until minOf(songs.length(), 5)) {
            val o = songs.getJSONObject(i)
            val id = o.getLong("id")
            val lyr = try {
                JSONObject(httpGetRef("https://music.163.com/api/song/lyric?id=$id&lv=1&kv=1&tv=-1", "https://music.163.com"))
                    .optJSONObject("lrc")?.str("lyric")
            } catch (e: Exception) { null }
            if (!lyr.isNullOrBlank()) {
                val ar = o.optJSONArray("artists")
                val an = if (ar != null && ar.length() > 0) ar.getJSONObject(0).optString("name") else ""
                val al = o.optJSONObject("album")?.optString("name") ?: ""
                val timed = lyr.contains("[0")
                out.add(LrcHit(o.optString("name"), an, al, (o.optLong("duration") / 1000).toInt(),
                    if (timed) lyr else null, if (timed) null else lyr, "NETEASE"))
            }
        }
    } catch (e: Exception) { }
    out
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
fun ToolboxHome(onBack: () -> Unit, onLyrics: () -> Unit, onCovers: () -> Unit, onMeta: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Text("◀ Caja de herramientas", color = Neon, fontFamily = Mono, fontSize = 13.sp,
            modifier = Modifier.clickable { onBack() }.padding(vertical = 10.dp))
        HomeRow(0, "Buscar letras en línea", "guarda un .lrc junto a la canción") { onLyrics() }
        HomeRow(2, "Buscar portadas", "iTunes y Deezer, se guardan en la app") { onCovers() }
        HomeRow(1, "Editar datos de la canción", "título, artista, álbum, año") { onMeta() }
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
                    val r = searchLyricsAll(title.trim(), artist.trim())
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
                        Text(h.source + " · " + h.album + " · " + fmt(h.dur.toLong()) + " · " + (if (h.synced != null) "SINCRONIZADA" else "SOLO TEXTO") +
                            (if (match) " · DURACIÓN COINCIDE" else ""),
                            color = if (match) Neon else Dim, fontFamily = Mono, fontSize = 10.sp)
                    }
                }
            }
        }
    }
}

object CoverState {
    var ver by mutableStateOf(0)
}

data class CoverHit(val title: String, val artist: String, val album: String, val thumb: String, val full: String, val source: String)

fun coverFile(ctx: Context, id: Long): File {
    val dir = File(ctx.filesDir, "covers")
    dir.mkdirs()
    return File(dir, "$id.jpg")
}

fun httpGet(u: String): String {
    val c = URL(u).openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 10000
        c.readTimeout = 15000
        c.setRequestProperty("User-Agent", "JeoMusicPlayer/0.3 (uso personal)")
        if (c.responseCode != 200) throw RuntimeException("HTTP " + c.responseCode)
        return c.inputStream.bufferedReader().use { it.readText() }
    } finally {
        c.disconnect()
    }
}

fun httpBytes(u: String): ByteArray {
    val c = URL(u).openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 10000
        c.readTimeout = 20000
        c.setRequestProperty("User-Agent", "JeoMusicPlayer/0.3 (uso personal)")
        if (c.responseCode != 200) throw RuntimeException("HTTP " + c.responseCode)
        return c.inputStream.use { it.readBytes() }
    } finally {
        c.disconnect()
    }
}

suspend fun searchCovers(term: String): List<CoverHit> = withContext(Dispatchers.IO) {
    val out = ArrayList<CoverHit>()
    val enc = URLEncoder.encode(term, "UTF-8")
    try {
        val a = JSONObject(httpGet("https://itunes.apple.com/search?term=$enc&entity=song&limit=15")).getJSONArray("results")
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            val u = o.str("artworkUrl100") ?: continue
            out.add(CoverHit(o.str("trackName") ?: "", o.str("artistName") ?: "", o.str("collectionName") ?: "",
                u, u.replace("100x100bb", "1000x1000bb"), "iTunes"))
        }
    } catch (e: Exception) { }
    try {
        val a = JSONObject(httpGet("https://api.deezer.com/search?q=$enc&limit=15")).getJSONArray("data")
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            val al = o.getJSONObject("album")
            val full = al.str("cover_xl") ?: al.str("cover_big") ?: continue
            out.add(CoverHit(o.str("title") ?: "", o.getJSONObject("artist").str("name") ?: "",
                al.str("title") ?: "", al.str("cover_medium") ?: full, full, "Deezer"))
        }
    } catch (e: Exception) { }
    out.distinctBy { it.full }
}

@Composable
fun RemoteImage(url: String, modifier: Modifier) {
    val bmp by produceState<Bitmap?>(null, url) {
        value = withContext(Dispatchers.IO) {
            try {
                val b = httpBytes(url)
                BitmapFactory.decodeByteArray(b, 0, b.size)
            } catch (e: Exception) { null }
        }
    }
    val b = bmp
    if (b != null) Image(b.asImageBitmap(), null, modifier, contentScale = ContentScale.Crop)
    else Box(modifier.background(Color(0xFF16222C)))
}

@Composable
fun CoverTool(songs: List<Song>, current: Song?, onBack: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var target by remember { mutableStateOf(current) }
    var title by remember { mutableStateOf("") }
    var artist by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf(listOf<CoverHit>()) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("") }
    var embed by remember { mutableStateOf(ctx.getSharedPreferences("jeo", Context.MODE_PRIVATE).getBoolean("embed_tags", false)) }

    val search: () -> Unit = {
        if (title.isNotBlank() && !busy) {
            busy = true
            status = "buscando…"
            scope.launch {
                try {
                    val r = searchCovers((artist.trim() + " " + title.trim()).trim())
                    hits = r
                    status = if (r.isEmpty()) "sin resultados; prueba con otro título o artista"
                             else "${r.size} portadas: toca una para usarla"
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

    fun save(h: CoverHit) {
        val t = target
        if (t == null) { status = "elige una canción primero"; return }
        scope.launch {
            status = "descargando…"
            try {
                val bytes = withContext(Dispatchers.IO) { httpBytes(h.full) }
                withContext(Dispatchers.IO) { coverFile(ctx, t.id).writeBytes(bytes) }
                CoverState.ver++
                if (embed) {
                    status = "escribiendo en el archivo…"
                    val err = withContext(Dispatchers.IO) { TagWriter.write(ctx, t, null, null, null, null, bytes) }
                    status = if (err == null) "✓ portada guardada en la app y en el archivo (con copia de respaldo)"
                             else "Portada guardada en la app. Archivo: " + err
                } else {
                    status = "✓ portada guardada para " + t.title
                }
            } catch (e: Exception) {
                status = "no se pudo guardar: " + (e.message ?: "")
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Text("◀ Buscar portadas", color = Neon, fontFamily = Mono, fontSize = 13.sp,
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
            Row {
                Text("ELEGIR OTRA CANCIÓN", color = Neon, fontFamily = Mono, fontSize = 12.sp,
                    modifier = Modifier.clickable { picker = true; filter = "" }.padding(vertical = 12.dp, horizontal = 4.dp))
                Spacer(Modifier.width(16.dp))
                Text("USAR LA PORTADA ORIGINAL", color = Dim, fontFamily = Mono, fontSize = 12.sp,
                    modifier = Modifier.clickable {
                        val t = target
                        if (t != null) {
                            coverFile(ctx, t.id).delete()
                            CoverState.ver++
                            status = "portada original restaurada"
                        }
                    }.padding(vertical = 12.dp, horizontal = 4.dp))
            }
            Text(if (embed) "ESCRIBIR TAMBIÉN EN EL ARCHIVO: SÍ" else "ESCRIBIR TAMBIÉN EN EL ARCHIVO: NO",
                color = if (embed) Neon else Dim, fontFamily = Mono, fontSize = 11.sp,
                modifier = Modifier.clickable {
                    embed = !embed
                    ctx.getSharedPreferences("jeo", Context.MODE_PRIVATE).edit().putBoolean("embed_tags", embed).apply()
                }.padding(vertical = 8.dp, horizontal = 4.dp))
            NeonField(title, { title = it }, "título", Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            NeonField(artist, { artist = it }, "artista (opcional)", Modifier.fillMaxWidth())
            Text(if (busy) "BUSCANDO…" else "BUSCAR", color = Neon, fontFamily = Mono, fontSize = 13.sp,
                modifier = Modifier.clickable { search() }.padding(vertical = 14.dp))
            Text(status, color = Dim, fontFamily = Mono, fontSize = 11.sp)
            LazyColumn(Modifier.weight(1f)) {
                items(hits) { h ->
                    Row(Modifier.fillMaxWidth().clickable { save(h) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        RemoteImage(h.thumb, Modifier.size(72.dp))
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(h.album.ifBlank { h.title }, color = Color(0xFFCCFFEE), fontFamily = Mono, fontSize = 13.sp, maxLines = 1)
                            Text(h.artist + " · " + h.source, color = Dim, fontFamily = Mono, fontSize = 10.sp, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

fun loadMeta(prefs: android.content.SharedPreferences): Map<Long, Map<String, String>> {
    val out = LinkedHashMap<Long, Map<String, String>>()
    try {
        val o = JSONObject(prefs.getString("meta", "{}") ?: "{}")
        val ks = o.keys()
        while (ks.hasNext()) {
            val k = ks.next()
            val ob = o.getJSONObject(k)
            val m = HashMap<String, String>()
            val es = ob.keys()
            while (es.hasNext()) {
                val ek = es.next()
                m[ek] = ob.getString(ek)
            }
            out[k.toLong()] = m
        }
    } catch (e: Exception) { }
    return out
}

fun saveMeta(prefs: android.content.SharedPreferences, m: Map<Long, Map<String, String>>) {
    val o = JSONObject()
    for ((k, v) in m) {
        val ob = JSONObject()
        for ((a, b) in v) ob.put(a, b)
        o.put(k.toString(), ob)
    }
    prefs.edit().putString("meta", o.toString()).apply()
}

fun applyMeta(s: Song, m: Map<String, String>?): Song =
    if (m == null) s else s.copy(
        title = m["t"]?.takeIf { it.isNotBlank() } ?: s.title,
        artist = m["a"]?.takeIf { it.isNotBlank() } ?: s.artist,
        album = m["al"]?.takeIf { it.isNotBlank() } ?: s.album,
        year = m["y"]?.toIntOrNull() ?: s.year
    )

@Composable
fun MetaTool(
    songs: List<Song>, current: Song?, edited: Set<Long>,
    onSave: (Long, Map<String, String>?) -> Unit, onBack: () -> Unit
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var embed by remember { mutableStateOf(ctx.getSharedPreferences("jeo", Context.MODE_PRIVATE).getBoolean("embed_tags", false)) }
    var targetId by remember { mutableStateOf(current?.id) }
    val target = songs.find { it.id == targetId }
    var t by remember { mutableStateOf("") }
    var a by remember { mutableStateOf("") }
    var al by remember { mutableStateOf("") }
    var y by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var picker by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("") }

    LaunchedEffect(target) {
        if (target != null) {
            t = target.title
            a = if (target.artist.isBlank() || target.artist == "<unknown>") "" else target.artist
            al = if (target.album.isBlank() || target.album == "<unknown>") "" else target.album
            y = if (target.year > 0) target.year.toString() else ""
        }
    }

    Column(Modifier.fillMaxSize()) {
        Text("◀ Editar datos", color = Neon, fontFamily = Mono, fontSize = 13.sp,
            modifier = Modifier.clickable { if (picker) picker = false else onBack() }.padding(vertical = 10.dp))
        if (picker) {
            NeonField(filter, { filter = it }, "filtrar canciones", Modifier.fillMaxWidth())
            val fl = songs.filter { filter.isBlank() || it.title.contains(filter, true) || it.artist.contains(filter, true) }
            LazyColumn(Modifier.weight(1f)) {
                items(fl) { s ->
                    Column(Modifier.fillMaxWidth().clickable { targetId = s.id; picker = false }.padding(vertical = 10.dp)) {
                        Text(s.title + (if (s.id in edited) "  (editada)" else ""), color = Color(0xFFCCFFEE),
                            fontFamily = Mono, fontSize = 14.sp, maxLines = 1)
                        Text(s.artist, color = Dim, fontFamily = Mono, fontSize = 11.sp, maxLines = 1)
                    }
                }
            }
        } else {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Text("archivo: " + (target?.path?.substringAfterLast('/') ?: "ninguna canción"), color = Dim,
                    fontFamily = Mono, fontSize = 11.sp, maxLines = 1)
                Text("ELEGIR OTRA CANCIÓN", color = Neon, fontFamily = Mono, fontSize = 12.sp,
                    modifier = Modifier.clickable { picker = true; filter = "" }.padding(vertical = 12.dp, horizontal = 4.dp))
                NeonField(t, { t = it }, "título", Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                NeonField(a, { a = it }, "artista", Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                NeonField(al, { al = it }, "álbum", Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                NeonField(y, { y = it }, "año", Modifier.fillMaxWidth())
                Text(if (embed) "ESCRIBIR TAMBIÉN EN EL ARCHIVO: SÍ" else "ESCRIBIR TAMBIÉN EN EL ARCHIVO: NO",
                    color = if (embed) Neon else Dim, fontFamily = Mono, fontSize = 11.sp,
                    modifier = Modifier.clickable {
                        embed = !embed
                        ctx.getSharedPreferences("jeo", Context.MODE_PRIVATE).edit().putBoolean("embed_tags", embed).apply()
                    }.padding(vertical = 12.dp, horizontal = 4.dp))
                Text("GUARDAR CAMBIOS", color = Neon, fontFamily = Mono, fontSize = 13.sp,
                    modifier = Modifier.clickable {
                        val tg = target
                        if (tg != null) {
                            onSave(tg.id, mapOf("t" to t.trim(), "a" to a.trim(), "al" to al.trim(), "y" to y.trim()))
                            if (embed) {
                                status = "escribiendo en el archivo…"
                                scope.launch {
                                    val err = withContext(Dispatchers.IO) {
                                        TagWriter.write(ctx, tg, t.trim(), a.trim(), al.trim(), y.trim(), null)
                                    }
                                    status = if (err == null) "✓ guardado en la app y en el archivo (con copia de respaldo)"
                                             else "Guardado en la app. Archivo: " + err
                                }
                            } else {
                                status = "✓ guardado"
                            }
                        } else status = "elige una canción primero"
                    }.padding(vertical = 16.dp, horizontal = 4.dp))
                if (target != null && target.id in edited) Text("RESTAURAR LOS DATOS ORIGINALES", color = Dim,
                    fontFamily = Mono, fontSize = 12.sp,
                    modifier = Modifier.clickable {
                        onSave(target.id, null)
                        status = "datos originales restaurados"
                    }.padding(vertical = 12.dp, horizontal = 4.dp))
                Text(status, color = Dim, fontFamily = Mono, fontSize = 11.sp)
                Text("Los cambios se guardan en la app y se usan en la biblioteca, listas y reproductor; el archivo de audio no se modifica.",
                    color = Dim, fontFamily = Mono, fontSize = 10.sp, modifier = Modifier.padding(top = 12.dp))
            }
        }
    }
}
