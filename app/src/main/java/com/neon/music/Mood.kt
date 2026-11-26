package com.neon.music

import android.content.ContentUris
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.nio.ByteOrder
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

val MOODS = listOf(
    "energetica" to "ENERGÉTICA",
    "alegre" to "ALEGRE",
    "tranquila" to "TRANQUILA",
    "melancolica" to "MELANCÓLICA"
)

fun moodName(code: String): String = MOODS.find { it.first == code }?.second ?: code.uppercase()

fun loadMoods(prefs: android.content.SharedPreferences): Map<Long, String> {
    val out = LinkedHashMap<Long, String>()
    try {
        val o = JSONObject(prefs.getString("moods", "{}") ?: "{}")
        val ks = o.keys()
        while (ks.hasNext()) {
            val k = ks.next()
            out[k.toLong()] = o.getString(k)
        }
    } catch (e: Exception) { }
    return out
}

fun saveMoods(prefs: android.content.SharedPreferences, m: Map<Long, String>) {
    val o = JSONObject()
    for ((k, v) in m) o.put(k.toString(), v)
    prefs.edit().putString("moods", o.toString()).apply()
}

fun classify(db: Float, tempo: Float, zcr: Float): String {
    val loud = db > -17f
    val quiet = db < -23f
    val fast = tempo >= 112f
    val slow = tempo < 90f
    val bright = zcr > 0.08f
    return when {
        loud && fast -> "energetica"
        !quiet && (fast || (tempo >= 98f && bright)) -> "alegre"
        quiet || slow -> if (bright) "tranquila" else "melancolica"
        else -> "tranquila"
    }
}

/** Devuelve (decibeles medios, tempo estimado, brillo) o null si no se pudo decodificar. */
fun analyzeSong(ctx: Context, id: Long): Triple<Float, Float, Float>? {
    var ex: MediaExtractor? = null
    var codec: MediaCodec? = null
    try {
        val e = MediaExtractor()
        ex = e
        e.setDataSource(ctx, ContentUris.withAppendedId(AUDIO_URI, id), null)
        var fmt: MediaFormat? = null
        for (i in 0 until e.trackCount) {
            val f = e.getTrackFormat(i)
            if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) {
                e.selectTrack(i)
                fmt = f
                break
            }
        }
        if (fmt == null) return null
        val mime = fmt.getString(MediaFormat.KEY_MIME) ?: return null
        val sr = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val durUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) else 0L
        if (durUs > 60_000_000L) e.seekTo(durUs / 3, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        val c = MediaCodec.createDecoderByType(mime)
        codec = c
        c.configure(fmt, null, null, 0)
        c.start()

        val info = MediaCodec.BufferInfo()
        val hop = sr / 50
        val rms = ArrayList<Float>()
        val zcr = ArrayList<Float>()
        var acc = 0.0
        var zc = 0
        var n = 0
        var prev = 0
        var inputDone = false
        var outputDone = false
        var guard = 0
        while (!outputDone && rms.size < 1000 && guard < 8000) {
            guard++
            if (!inputDone) {
                val ib = c.dequeueInputBuffer(5000)
                if (ib >= 0) {
                    val buf = c.getInputBuffer(ib) ?: return null
                    val sz = e.readSampleData(buf, 0)
                    if (sz < 0) {
                        c.queueInputBuffer(ib, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        c.queueInputBuffer(ib, 0, sz, e.sampleTime, 0)
                        e.advance()
                    }
                }
            }
            val ob = c.dequeueOutputBuffer(info, 5000)
            if (ob >= 0) {
                val out = c.getOutputBuffer(ob)
                if (out != null && info.size > 0) {
                    out.position(info.offset)
                    out.limit(info.offset + info.size)
                    val sb = out.order(ByteOrder.nativeOrder()).asShortBuffer()
                    val total = sb.remaining()
                    var j = 0
                    while (j + ch <= total) {
                        var s = 0
                        for (k in 0 until ch) s += sb.get(j + k).toInt()
                        val v = s / ch
                        acc += v.toDouble() * v
                        if ((v >= 0) != (prev >= 0)) zc++
                        prev = v
                        n++
                        if (n >= hop) {
                            rms.add((sqrt(acc / n) / 32768.0).toFloat())
                            zcr.add(zc.toFloat() / n)
                            acc = 0.0
                            zc = 0
                            n = 0
                        }
                        j += ch
                    }
                }
                c.releaseOutputBuffer(ob, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
            }
        }
        if (rms.size < 100) return null

        val meanRms = max(rms.average().toFloat(), 1e-5f)
        val db = 20f * log10(meanRms)
        val z = zcr.average().toFloat()
        val env = FloatArray(rms.size) { i -> if (i == 0) 0f else max(0f, rms[i] - rms[i - 1]) }
        val meanEnv = env.average().toFloat()
        var best = 0f
        var bestLag = 30
        for (lag in 17..50) {
            var s = 0f
            var cnt = 0
            for (i in lag until env.size) {
                s += (env[i] - meanEnv) * (env[i - lag] - meanEnv)
                cnt++
            }
            val v = if (cnt > 0) s / cnt else 0f
            if (v > best) { best = v; bestLag = lag }
        }
        return Triple(db, 3000f / bestLag, z)
    } catch (e: Exception) {
        return null
    } finally {
        try { codec?.stop() } catch (e: Exception) { }
        try { codec?.release() } catch (e: Exception) { }
        try { ex?.release() } catch (e: Exception) { }
    }
}

suspend fun analyzeAll(
    ctx: Context, songs: List<Song>, current: Map<Long, String>, cancel: () -> Boolean,
    onProgress: (Int, Int) -> Unit, onSave: (Map<Long, String>) -> Unit
): Map<Long, String> = withContext(Dispatchers.Default) {
    val out = LinkedHashMap<Long, String>(current)
    val todo = songs.filter { it.id !in out }
    var done = 0
    for (s in todo) {
        if (cancel()) break
        val f = analyzeSong(ctx, s.id)
        out[s.id] = if (f != null) classify(f.first, f.second, f.third) else "?"
        done++
        onProgress(done, todo.size)
        if (done % 20 == 0) onSave(LinkedHashMap(out))
    }
    onSave(LinkedHashMap(out))
    out
}

@Composable
fun MoodScreen(
    songs: List<Song>, moods: Map<Long, String>, analyzing: Boolean, done: Int, total: Int, active: String,
    onAnalyze: () -> Unit, onStop: () -> Unit, onPick: (String) -> Unit, onPlay: (String) -> Unit, onBack: () -> Unit
) {
    val analyzed = songs.count { moods.containsKey(it.id) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text("◀ Estado de ánimo", color = Neon, fontFamily = Mono, fontSize = 13.sp,
            modifier = Modifier.clickable { onBack() }.padding(vertical = 10.dp))
        Text("$analyzed de ${songs.size} canciones analizadas", color = Dim, fontFamily = Mono, fontSize = 12.sp)
        Text(
            if (analyzing) "ANALIZANDO… $done / $total (toca para detener)"
            else if (analyzed < songs.size) "ANALIZAR BIBLIOTECA" else "BUSCAR CANCIONES NUEVAS",
            color = Neon, fontFamily = Mono, fontSize = 13.sp,
            modifier = Modifier.clickable { if (analyzing) onStop() else onAnalyze() }.padding(vertical = 14.dp)
        )
        Text("Elige un ánimo y toda la app mostrará solo canciones de ese tipo. Toca otra vez para desactivarlo.",
            color = Dim, fontFamily = Mono, fontSize = 10.sp)
        Spacer(Modifier.height(8.dp))
        MOODS.forEach { (code, name) ->
            val cnt = songs.count { moods[it.id] == code }
            Row(Modifier.fillMaxWidth().clickable { onPick(code) }.padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, color = if (active == code) Neon else Color(0xFFCCFFEE), fontFamily = Mono, fontSize = 15.sp)
                    Text("$cnt canciones" + (if (active == code) " · ACTIVO" else ""), color = Dim,
                        fontFamily = Mono, fontSize = 11.sp)
                }
                Text("MEZCLA", color = Neon, fontFamily = Mono, fontSize = 12.sp,
                    modifier = Modifier.clickable { onPlay(code) }.padding(12.dp))
            }
        }
        if (active.isNotEmpty()) Text("DESACTIVAR ÁNIMO", color = Dim, fontFamily = Mono, fontSize = 12.sp,
            modifier = Modifier.clickable { onPick(active) }.padding(vertical = 14.dp))
        Text("El análisis mide energía, ritmo y brillo del audio (no entiende la letra), así que es aproximado.",
            color = Dim, fontFamily = Mono, fontSize = 10.sp, modifier = Modifier.padding(top = 12.dp))
    }
}

@Composable
fun SettingsScreen(
    carOn: Boolean, onCar: (Boolean) -> Unit, xfade: Int, onXfade: (Int) -> Unit,
    realViz: Boolean, onRealViz: (Boolean) -> Unit,
    wStyle: Int, onWStyle: (Int) -> Unit, wAccent: Int, onWAccent: (Int) -> Unit, onBack: () -> Unit
) {
    val ctx = LocalContext.current
    val bprefs = remember { ctx.getSharedPreferences("jeo", Context.MODE_PRIVATE) }
    var bStatus by remember { mutableStateOf("") }
    val exportL = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            val os = ctx.contentResolver.openOutputStream(uri)
            val err: String? = if (os == null) "no se pudo abrir el destino" else Backup.export(ctx, bprefs, os)
            bStatus = if (err == null) "✓ Respaldo creado" else "Error: $err"
        }
    }
    val importL = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val ins = ctx.contentResolver.openInputStream(uri)
            val err: String? = if (ins == null) "no se pudo abrir el archivo" else Backup.restore(ctx, bprefs, ins)
            if (err == null) {
                ctx.startService(Intent(ctx, PlaybackService::class.java).setAction("jeo.FX"))
                (ctx as? Activity)?.recreate()
            } else {
                bStatus = "Error: $err"
            }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text("◀ Ajustes", color = Neon, fontFamily = Mono, fontSize = 13.sp,
            modifier = Modifier.clickable { onBack() }.padding(vertical = 10.dp))
        Row(Modifier.fillMaxWidth().clickable { onCar(!carOn) }.padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text("Letra en la notificación y en la pantalla del carro", color = Color(0xFFCCFFEE), fontFamily = Mono, fontSize = 14.sp)
                Text("El título y el artista quedan fijos y solo cambia la línea de letra que va sonando (notificación, Bluetooth y Android Auto). " +
                    "Solo canciones con letra .lrc sincronizada. Experimental.",
                    color = Dim, fontFamily = Mono, fontSize = 10.sp)
            }
            Text(if (carOn) "ACTIVADO" else "DESACTIVADO", color = if (carOn) Neon else Dim, fontFamily = Mono, fontSize = 12.sp)
        }
        Row(Modifier.fillMaxWidth().clickable { onRealViz(!realViz) }.padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text("Visualizador con el audio real", color = Color(0xFFCCFFEE), fontFamily = Mono, fontSize = 14.sp)
                Text("Los efectos visuales se mueven con el sonido que sale de la app. Android exige el permiso de " +
                    "micrófono para leer ese audio, pero la app no graba la voz ni guarda nada.",
                    color = Dim, fontFamily = Mono, fontSize = 10.sp)
            }
            Text(if (realViz) "ACTIVADO" else "DESACTIVADO", color = if (realViz) Neon else Dim, fontFamily = Mono, fontSize = 12.sp)
        }
        Column(Modifier.fillMaxWidth().padding(top = 18.dp)) {
            Text("Transición entre canciones", color = Color(0xFFCCFFEE), fontFamily = Mono, fontSize = 14.sp)
            Text("La siguiente canción empieza unos segundos antes de que termine la actual, con fundido. " +
                "No se aplica cuando repites una sola canción. Experimental.",
                color = Dim, fontFamily = Mono, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0, 3, 5, 8, 10, 12).forEach { sec ->
                    Text(if (sec == 0) "DESACTIVADA" else "$sec s", color = if (xfade == sec) Neon else Dim,
                        fontFamily = Mono, fontSize = 12.sp,
                        modifier = Modifier.clickable { onXfade(sec) }.padding(horizontal = 8.dp, vertical = 12.dp))
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(top = 18.dp)) {
            Text("Estilo del widget", color = Color(0xFFCCFFEE), fontFamily = Mono, fontSize = 14.sp)
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("CRISTAL", "TRANSPARENTE", "CLARO").forEachIndexed { i, n ->
                    Text(n, color = if (wStyle == i) Neon else Dim, fontFamily = Mono, fontSize = 12.sp,
                        modifier = Modifier.clickable { onWStyle(i) }.padding(horizontal = 8.dp, vertical = 12.dp))
                }
            }
            Text("Color de acento del widget", color = Color(0xFFCCFFEE), fontFamily = Mono, fontSize = 14.sp,
                modifier = Modifier.padding(top = 8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("HIELO", "FUEGO", "VERDE", "BLANCO").forEachIndexed { i, n ->
                    Text(n, color = if (wAccent == i) Neon else Dim, fontFamily = Mono, fontSize = 12.sp,
                        modifier = Modifier.clickable { onWAccent(i) }.padding(horizontal = 8.dp, vertical = 12.dp))
                }
            }
            Text("Se aplica al instante al widget que tengas en el escritorio.", color = Dim, fontFamily = Mono, fontSize = 10.sp,
                modifier = Modifier.padding(top = 4.dp))
        }
        Column(Modifier.fillMaxWidth().padding(top = 18.dp)) {
            Text("Respaldo y restauración", color = Color(0xFFCCFFEE), fontFamily = Mono, fontSize = 14.sp)
            Text("Guarda en un archivo tus listas, favoritos, estrellas, ánimos, hábitos, datos editados, portadas " +
                "personalizadas y todos los ajustes. Al restaurar, la app se reinicia sola.",
                color = Dim, fontFamily = Mono, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("CREAR RESPALDO", color = Neon, fontFamily = Mono, fontSize = 12.sp,
                    modifier = Modifier.clickable { exportL.launch("MusicIvJe_respaldo.zip") }.padding(horizontal = 8.dp, vertical = 12.dp))
                Text("RESTAURAR RESPALDO", color = Neon, fontFamily = Mono, fontSize = 12.sp,
                    modifier = Modifier.clickable { importL.launch(arrayOf("*/*")) }.padding(horizontal = 8.dp, vertical = 12.dp))
            }
            if (bStatus.isNotEmpty()) Text(bStatus, color = Dim, fontFamily = Mono, fontSize = 11.sp)
        }
    }
}
