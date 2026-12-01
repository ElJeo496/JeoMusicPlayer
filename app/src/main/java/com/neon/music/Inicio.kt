package com.neon.music

import android.content.SharedPreferences
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Calendar
import kotlin.math.max

data class Sec(val key: String, val title: String)

val ALL_SECS = listOf(
    Sec("para_ti", "PARA TI"),
    Sec("mas", "MÁS ESCUCHADAS"),
    Sec("artistas", "ARTISTAS FAVORITOS"),
    Sec("recientes", "AGREGADAS RECIENTEMENTE"),
    Sec("animo", "ÁNIMO"),
    Sec("seleccion", "MI SELECCIÓN")
)

fun moodColor(code: String): Color = when (code) {
    "energetica" -> Color(0xFFFF7A1A)
    "alegre" -> Color(0xFFFFC14D)
    "tranquila" -> Color(0xFF19B5FF)
    else -> Color(0xFF6A7BFF)
}

@Composable
fun CoverCard(
    song: Song?, title: String, sub: String, round: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier,
    overlay: @Composable BoxScope.() -> Unit
) {
    val ctx = LocalContext.current
    val bmp by produceState<Bitmap?>(null, song?.id, CoverState.ver) {
        value = song?.let { s -> loadCover(ctx, s.id)?.let { Bitmap.createScaledBitmap(it, 240, 240, true) } }
    }
    Column(modifier.width(120.dp).clickable { onClick() }) {
        Box(
            Modifier.size(120.dp).clip(if (round) CircleShape else RoundedCornerShape(18.dp))
                .background(Color(0xFF16222C))
        ) {
            val b = bmp
            if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Text("♪", color = Neon, fontSize = 36.sp, modifier = Modifier.align(Alignment.Center))
            overlay()
        }
        Text(title, color = Color(0xFFE8F6FF), fontFamily = Mono, fontSize = 12.sp, maxLines = 1,
            modifier = Modifier.padding(top = 6.dp))
        if (sub.isNotEmpty()) Text(sub, color = Dim, fontFamily = Mono, fontSize = 10.sp, maxLines = 1)
    }
}

@Composable
private fun SecHeader(
    title: String, edit: Boolean, hidden: Boolean,
    onUp: () -> Unit, onDown: () -> Unit, onToggle: () -> Unit
) {
    Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = if (hidden) Dim else Neon, fontFamily = Mono, fontSize = 12.sp, modifier = Modifier.weight(1f))
        if (edit) {
            Text("▲", color = Neon, fontSize = 16.sp, modifier = Modifier.clickable { onUp() }.padding(10.dp))
            Text("▼", color = Neon, fontSize = 16.sp, modifier = Modifier.clickable { onDown() }.padding(10.dp))
            Text(if (hidden) "MOSTRAR" else "OCULTAR", color = Dim, fontFamily = Mono, fontSize = 10.sp,
                modifier = Modifier.clickable { onToggle() }.padding(10.dp))
        }
    }
}

@Composable
private fun MiniBtn(label: String, modifier: Modifier, onClick: () -> Unit) {
    Text(label, color = Color.White, fontSize = 13.sp, modifier = modifier.clip(CircleShape)
        .background(Color(0xCC050A14)).clickable { onClick() }.padding(horizontal = 8.dp, vertical = 4.dp))
}

@Composable
fun InicioScreen(
    songs: List<Song>, prefs: SharedPreferences, counts: Map<Long, Int>, moods: Map<Long, String>, favs: Set<String>,
    onPlayList: (List<Song>, Int) -> Unit, onOpenArtist: (String) -> Unit, onMood: (String) -> Unit,
    onLibrary: () -> Unit, onStream: () -> Unit, onDiscover: () -> Unit
) {
    val keys = ALL_SECS.map { it.key }
    var order by remember {
        val saved = (prefs.getString("inicio_order", "") ?: "").split(",").filter { it in keys }
        mutableStateOf(saved + keys.filter { it !in saved })
    }
    var hidden by remember {
        mutableStateOf((prefs.getString("inicio_hidden", "") ?: "").split(",").filter { it.isNotEmpty() }.toSet())
    }
    var pins by remember {
        mutableStateOf((prefs.getString("inicio_pins", "") ?: "").split(",").mapNotNull { it.toLongOrNull() })
    }
    var edit by remember { mutableStateOf(false) }
    var dragId by remember { mutableStateOf(-1L) }
    var dragDx by remember { mutableStateOf(0f) }
    val step = with(LocalDensity.current) { 132.dp.toPx() }

    fun move(key: String, d: Int) {
        val i = order.indexOf(key)
        val j = i + d
        if (i >= 0 && j in order.indices) {
            val l = order.toMutableList()
            l[i] = l[j]
            l[j] = key
            order = l
            prefs.edit().putString("inicio_order", l.joinToString(",")).apply()
        }
    }
    fun toggle(key: String) {
        hidden = if (key in hidden) hidden - key else hidden + key
        prefs.edit().putString("inicio_hidden", hidden.joinToString(",")).apply()
    }
    fun setPins(l: List<Long>) {
        pins = l
        prefs.edit().putString("inicio_pins", l.joinToString(",")).apply()
    }

    val now = System.currentTimeMillis()
    val bucket = bucketNow()
    val beh = remember(songs.size) { loadBeh(prefs) }
    val plays: (Song) -> Int = { s -> max((beh[s.id]?.get(0) ?: 0L).toInt(), counts[s.id] ?: 0) }
    val lists = remember(songs.size, moods.size, pins, counts.size) {
        val m = HashMap<String, List<Song>>()
        m["para_ti"] = songs
            .map { it to learnScore(beh[it.id], it.id.toString() in favs, prefs.getInt("rate_${it.id}", 0), now, bucket) }
            .filter { it.second > 0.3f }.sortedByDescending { it.second }.take(20).map { it.first }
        m["mas"] = songs.filter { plays(it) > 0 }.sortedByDescending { plays(it) }.take(20)
        m["recientes"] = songs.sortedByDescending { it.mod }.take(20)
        m["seleccion"] = pins.mapNotNull { id -> songs.find { it.id == id } }
        m
    }
    val artists = remember(songs.size, counts.size) {
        songs.filter { clean(it.artist) != "Desconocido" }.groupBy { clean(it.artist) }
            .map { (a, l) -> Triple(a, l.maxByOrNull { plays(it) } ?: l.first(), l.sumOf { plays(it) }) }
            .filter { it.third > 0 }.sortedByDescending { it.third }.take(12)
    }

    val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val greet = if (h < 12) "Buenos días" else if (h < 19) "Buenas tardes" else "Buenas noches"

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("root@musicivje:~# inicio", color = Neon, fontFamily = Mono, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(if (edit) "LISTO" else "EDITAR", color = if (edit) Accent2 else Dim, fontFamily = Mono, fontSize = 12.sp,
                modifier = Modifier.clickable { edit = !edit }.padding(10.dp))
        }
        Text(greet, color = Color(0xFFE8F6FF), fontFamily = Mono, fontSize = 24.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("BIBLIOTECA ›", color = Neon, fontFamily = Mono, fontSize = 12.sp,
                modifier = Modifier.glass(50.dp).clickable { onLibrary() }.padding(horizontal = 16.dp, vertical = 12.dp))
            Text("STREAMING ›", color = Neon, fontFamily = Mono, fontSize = 12.sp,
                modifier = Modifier.glass(50.dp).clickable { onStream() }.padding(horizontal = 16.dp, vertical = 12.dp))
            Text("DESCUBRIR ›", color = Neon, fontFamily = Mono, fontSize = 12.sp,
                modifier = Modifier.glass(50.dp).clickable { onDiscover() }.padding(horizontal = 16.dp, vertical = 12.dp))
        }
        if (edit) Text("Mueve las secciones con ▲ ▼, ocúltalas, y fija canciones en MI SELECCIÓN con ＋. " +
            "En MI SELECCIÓN mantén presionada una portada y arrástrala para ordenarla; ✕ la quita.", color = Dim, fontFamily = Mono, fontSize = 10.sp,
            modifier = Modifier.padding(top = 10.dp))

        for (key in order) {
            val sec = ALL_SECS.find { it.key == key } ?: continue
            val isHidden = key in hidden
            if (isHidden && !edit) continue
            SecHeader(sec.title, edit, isHidden, { move(key, -1) }, { move(key, 1) }, { toggle(key) })
            Box(if (isHidden) Modifier.alpha(0.4f) else Modifier) {
                when (key) {
                    "artistas" -> {
                        if (artists.isEmpty()) Text("Aquí aparecerán tus artistas más escuchados.", color = Dim,
                            fontFamily = Mono, fontSize = 11.sp)
                        else LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            itemsIndexed(artists) { _, t ->
                                CoverCard(t.second, t.first, t.third.toString() + " reproducciones", true, { onOpenArtist(t.first) }) { }
                            }
                        }
                    }
                    "animo" -> {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            MOODS.forEach { (code, name) ->
                                val cnt = songs.count { moods[it.id] == code }
                                Column(
                                    Modifier.size(120.dp).clip(RoundedCornerShape(18.dp))
                                        .background(Brush.linearGradient(listOf(moodColor(code).copy(alpha = 0.9f), moodColor(code).copy(alpha = 0.3f))))
                                        .clickable { onMood(code) }.padding(12.dp),
                                    verticalArrangement = Arrangement.Bottom
                                ) {
                                    Text(name, color = Color.White, fontFamily = Mono, fontSize = 12.sp)
                                    Text("$cnt canciones", color = Color.White.copy(alpha = 0.8f), fontFamily = Mono, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                    else -> {
                        val list = lists[key] ?: emptyList()
                        if (list.isEmpty()) Text(
                            when (key) {
                                "para_ti" -> "Escucha música y la app aprenderá tus gustos y tus horarios."
                                "seleccion" -> "Pulsa EDITAR y fija canciones con ＋."
                                else -> "Todavía no hay nada aquí."
                            }, color = Dim, fontFamily = Mono, fontSize = 11.sp
                        ) else LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            itemsIndexed(list, key = { _, s -> s.id }) { i, s ->
                                val dragMod = if (edit && key == "seleccion") Modifier
                                    .zIndex(if (dragId == s.id) 1f else 0f)
                                    .offset { IntOffset(if (dragId == s.id) dragDx.toInt() else 0, 0) }
                                    .pointerInput(s.id) {
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = { dragId = s.id; dragDx = 0f },
                                            onDrag = { change, amount ->
                                                change.consume()
                                                dragDx += amount.x
                                                val idx = pins.indexOf(s.id)
                                                if (dragDx > step / 2f && idx >= 0 && idx < pins.size - 1) {
                                                    val l = pins.toMutableList()
                                                    l[idx] = l[idx + 1]
                                                    l[idx + 1] = s.id
                                                    setPins(l)
                                                    dragDx -= step
                                                } else if (dragDx < -step / 2f && idx > 0) {
                                                    val l = pins.toMutableList()
                                                    l[idx] = l[idx - 1]
                                                    l[idx - 1] = s.id
                                                    setPins(l)
                                                    dragDx += step
                                                }
                                            },
                                            onDragEnd = { dragId = -1L; dragDx = 0f },
                                            onDragCancel = { dragId = -1L; dragDx = 0f }
                                        )
                                    } else Modifier
                                CoverCard(s, s.title, clean(s.artist), false, { onPlayList(list, i) }, dragMod) {
                                    if (edit && key != "seleccion") MiniBtn("＋", Modifier.align(Alignment.TopEnd).padding(6.dp)) {
                                        if (s.id !in pins) setPins(pins + s.id)
                                    }
                                    if (edit && key == "seleccion") {
                                        MiniBtn("✕", Modifier.align(Alignment.TopEnd).padding(6.dp)) { setPins(pins - s.id) }
                                        MiniBtn("◀", Modifier.align(Alignment.BottomStart).padding(6.dp)) {
                                            val idx = pins.indexOf(s.id)
                                            if (idx > 0) {
                                                val l = pins.toMutableList()
                                                l[idx] = l[idx - 1]
                                                l[idx - 1] = s.id
                                                setPins(l)
                                            }
                                        }
                                        MiniBtn("▶", Modifier.align(Alignment.BottomEnd).padding(6.dp)) {
                                            val idx = pins.indexOf(s.id)
                                            if (idx >= 0 && idx < pins.size - 1) {
                                                val l = pins.toMutableList()
                                                l[idx] = l[idx + 1]
                                                l[idx + 1] = s.id
                                                setPins(l)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
