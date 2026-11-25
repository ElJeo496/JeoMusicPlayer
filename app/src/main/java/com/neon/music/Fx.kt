package com.neon.music

import android.content.SharedPreferences
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.floor

/** Datos del audio real (los escribe el servicio, los lee el visualizador). */
object AudioViz {
    @Volatile var bands = FloatArray(32)
    @Volatile var stamp = 0L
    @Volatile var n = 32

    fun fresh(): Boolean = System.currentTimeMillis() - stamp < 400L

    fun band(i: Int, count: Int): Float {
        val b = bands
        return b[(i * b.size / maxOf(count, 1)).coerceIn(0, b.size - 1)]
    }
}

/** Información del ecualizador del teléfono (la llena el servicio). */
object FxInfo {
    @Volatile var ready = false
    @Volatile var bands = 0
    @Volatile var min = -1500
    @Volatile var max = 1500
    @Volatile var centers = IntArray(0)
}

/** Efectos de audio activos (los crea el servicio). */
object Fx {
    var eq: Equalizer? = null
    var bass: BassBoost? = null
    var virt: Virtualizer? = null
    var loud: LoudnessEnhancer? = null
}

val EQ_PRESETS_DB = listOf(
    "NORMAL" to floatArrayOf(0f, 0f, 0f, 0f, 0f),
    "ROCK" to floatArrayOf(4f, 2f, -1f, 3f, 4f),
    "POP" to floatArrayOf(-1f, 2f, 4f, 2f, -1f),
    "JAZZ" to floatArrayOf(3f, 2f, -2f, 2f, 4f),
    "GRAVES+" to floatArrayOf(6f, 4f, 0f, -1f, -1f),
    "BAJOS++" to floatArrayOf(9f, 7f, 1f, -1f, -1f),
    "VOCES" to floatArrayOf(-2f, 0f, 4f, 3f, 0f),
    "ELECTRÓNICA" to floatArrayOf(4f, 3f, 0f, 2f, 4f),
    "CLÁSICA" to floatArrayOf(4f, 3f, -1f, 3f, 3f)
)

fun presetLevels(arr: FloatArray, bands: Int, min: Int, max: Int): List<Int> =
    List(bands) { b ->
        val pos = if (bands <= 1) 0f else b.toFloat() / (bands - 1) * (arr.size - 1)
        val i0 = floor(pos).toInt().coerceIn(0, arr.size - 1)
        val i1 = minOf(i0 + 1, arr.size - 1)
        val fr = pos - i0
        val db = arr[i0] * (1f - fr) + arr[i1] * fr
        (db * 100f).toInt().coerceIn(min, max)
    }

private fun hzLabel(hz: Int): String = if (hz >= 1000) "%.1f kHz".format(hz / 1000f) else "$hz Hz"

@Composable
fun EqControls(prefs: SharedPreferences) {
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (!FxInfo.ready) {
            delay(500)
            tick++
        }
    }
    val bands = if (tick >= 0) FxInfo.bands else 0
    var on by remember { mutableStateOf(prefs.getBoolean("eq_on", false)) }
    var preset by remember { mutableStateOf(prefs.getString("eq_preset", "NORMAL") ?: "NORMAL") }
    var levels by remember(bands) {
        val saved = (prefs.getString("eq_levels", "") ?: "").split(",").mapNotNull { it.toIntOrNull() }
        mutableStateOf(List(bands) { b -> saved.getOrNull(b) ?: 0 })
    }
    var bass by remember { mutableStateOf(prefs.getInt("bass", 0)) }
    var virt by remember { mutableStateOf(prefs.getInt("virt", 0)) }
    var loud by remember { mutableStateOf(prefs.getInt("loud", 0)) }

    fun lift(b: Int): Int = if (FxInfo.centers.getOrElse(b) { 99999 } <= 250) (bass * 0.8f).toInt() else 0

    fun applyEq() {
        Fx.eq?.let { e ->
            try {
                e.setEnabled(on)
                for (b in 0 until minOf(bands, levels.size)) {
                    e.setBandLevel(b.toShort(), (levels[b] + lift(b)).coerceIn(FxInfo.min, FxInfo.max).toShort())
                }
            } catch (x: Exception) { }
        }
        prefs.edit().putString("eq_levels", levels.joinToString(",")).putBoolean("eq_on", on)
            .putString("eq_preset", preset).apply()
    }
    fun applyOther() {
        try { Fx.bass?.let { it.setStrength(bass.toShort()); it.setEnabled(bass > 0) } } catch (x: Exception) { }
        try { Fx.virt?.let { it.setStrength(virt.toShort()); it.setEnabled(virt > 0) } } catch (x: Exception) { }
        try { Fx.loud?.let { it.setTargetGain(loud); it.setEnabled(loud > 0) } } catch (x: Exception) { }
        prefs.edit().putInt("bass", bass).putInt("virt", virt).putInt("loud", loud).apply()
        applyEq()
    }
    val sc = SliderDefaults.colors(thumbColor = Neon, activeTrackColor = Neon)

    Column(Modifier.fillMaxWidth()) {
        if (bands == 0) {
            Text("El ecualizador se activa cuando suena una canción. Reproduce una y vuelve aquí.",
                color = Dim, fontFamily = Mono, fontSize = 12.sp, modifier = Modifier.padding(vertical = 12.dp))
        } else {
            Text(if (on) "ECUALIZADOR: ACTIVADO" else "ECUALIZADOR: DESACTIVADO", color = if (on) Neon else Dim,
                fontFamily = Mono, fontSize = 13.sp,
                modifier = Modifier.clickable { on = !on; applyEq() }.padding(vertical = 12.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EQ_PRESETS_DB.forEach { (name, arr) ->
                    Chip(name, preset == name) {
                        levels = presetLevels(arr, bands, FxInfo.min, FxInfo.max)
                        preset = name
                        on = true
                        if (name == "BAJOS++" && bass < 800) bass = 800
                        applyOther()
                    }
                }
            }
            Text("BANDAS" + (if (preset == "PERSONALIZADO") "  (personalizado)" else ""), color = Dim,
                fontFamily = Mono, fontSize = 10.sp, modifier = Modifier.padding(top = 16.dp))
            for (b in 0 until minOf(bands, levels.size)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(hzLabel(FxInfo.centers.getOrElse(b) { 0 }), color = Color(0xFFCCFFEE), fontFamily = Mono,
                        fontSize = 11.sp, modifier = Modifier.width(76.dp))
                    Slider(
                        value = levels[b].toFloat(),
                        onValueChange = { v ->
                            val l = levels.toMutableList()
                            l[b] = v.toInt()
                            levels = l
                            preset = "PERSONALIZADO"
                            on = true
                            applyEq()
                        },
                        valueRange = FxInfo.min.toFloat()..FxInfo.max.toFloat(),
                        modifier = Modifier.weight(1f), colors = sc
                    )
                    Text("%+.1f".format(levels[b] / 100f), color = Dim, fontFamily = Mono, fontSize = 10.sp,
                        modifier = Modifier.width(44.dp))
                }
            }
        }
        Text("EFECTOS", color = Dim, fontFamily = Mono, fontSize = 10.sp, modifier = Modifier.padding(top = 16.dp))
        Text("Acentuar bajos (graves potentes)", color = Color(0xFFCCFFEE), fontFamily = Mono, fontSize = 12.sp,
            modifier = Modifier.padding(top = 8.dp))
        Slider(value = bass.toFloat(), onValueChange = { bass = it.toInt(); applyOther() },
            valueRange = 0f..1000f, colors = sc)
        Text("Sonido envolvente", color = Color(0xFFCCFFEE), fontFamily = Mono, fontSize = 12.sp)
        Slider(value = virt.toFloat(), onValueChange = { virt = it.toInt(); applyOther() },
            valueRange = 0f..1000f, colors = sc)
        Text("Volumen extra", color = Color(0xFFCCFFEE), fontFamily = Mono, fontSize = 12.sp)
        Slider(value = loud.toFloat(), onValueChange = { loud = it.toInt(); applyOther() },
            valueRange = 0f..1500f, colors = sc)
        Text("Acentuar bajos usa el refuerzo de graves del teléfono y además sube las bandas más graves. " +
            "Algunos teléfonos no admiten graves, envolvente o volumen extra. El ecualizador actúa sobre la música de la app, " +
            "no sobre el apartado de streaming.", color = Dim, fontFamily = Mono, fontSize = 10.sp,
            modifier = Modifier.padding(vertical = 12.dp))
    }
}

@Composable
fun EqualizerScreen(prefs: SharedPreferences, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text("◀ Ecualizador", color = Neon, fontFamily = Mono, fontSize = 13.sp,
            modifier = Modifier.clickable { onBack() }.padding(vertical = 10.dp))
        EqControls(prefs)
    }
}
