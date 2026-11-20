package com.neon.music

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import kotlin.math.ln

/** 0 madrugada, 1 mañana, 2 tarde, 3 noche */
fun bucketNow(): Int {
    val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when {
        h < 6 -> 0
        h < 12 -> 1
        h < 19 -> 2
        else -> 3
    }
}

/** Por canción: [reproducciones, saltos, última vez, madrugada, mañana, tarde, noche] */
fun loadBeh(prefs: SharedPreferences): MutableMap<Long, LongArray> {
    val out = LinkedHashMap<Long, LongArray>()
    try {
        val o = JSONObject(prefs.getString("beh", "{}") ?: "{}")
        val ks = o.keys()
        while (ks.hasNext()) {
            val k = ks.next()
            val a = o.getJSONArray(k)
            out[k.toLong()] = LongArray(7) { i -> if (i < a.length()) a.getLong(i) else 0L }
        }
    } catch (e: Exception) { }
    return out
}

private fun saveBeh(prefs: SharedPreferences, m: Map<Long, LongArray>) {
    val o = JSONObject()
    for ((k, v) in m) {
        val a = JSONArray()
        for (x in v) a.put(x)
        o.put(k.toString(), a)
    }
    prefs.edit().putString("beh", o.toString()).apply()
}

fun recordStart(prefs: SharedPreferences, id: Long) {
    val m = loadBeh(prefs)
    val a = m.getOrPut(id) { LongArray(7) }
    a[0]++
    a[2] = System.currentTimeMillis()
    a[3 + bucketNow()]++
    saveBeh(prefs, m)
}

fun recordSkip(prefs: SharedPreferences, id: Long) {
    val m = loadBeh(prefs)
    val a = m.getOrPut(id) { LongArray(7) }
    a[1]++
    saveBeh(prefs, m)
}

fun learnScore(a: LongArray?, fav: Boolean, rate: Int, now: Long, bucket: Int): Float {
    var s = (if (fav) 1f else 0f) + 0.25f * rate
    if (a != null && a[0] > 0L) {
        val plays = a[0].toFloat()
        val days = (now - a[2]) / 86_400_000f
        val rec = 1f / (1f + days / 7f)
        val hour = a[3 + bucket] / plays
        val skipRate = a[1] / (plays + a[1])
        s += ln(1f + plays) + 1.2f * rec + hour - 1.5f * skipRate
    }
    return s
}
