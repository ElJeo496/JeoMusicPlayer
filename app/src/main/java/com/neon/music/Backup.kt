package com.neon.music

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Respaldo: ajustes, listas, favoritos, estrellas, ánimos, hábitos, datos editados y portadas personalizadas. */
object Backup {
    private val SKIP = setOf("sleep_end")

    fun export(ctx: Context, prefs: SharedPreferences, out: OutputStream): String? {
        return try {
            ZipOutputStream(out).use { z ->
                val j = JSONObject()
                for ((k, v) in prefs.all) {
                    if (k in SKIP) continue
                    val o = JSONObject()
                    when (v) {
                        is String -> { o.put("t", "s"); o.put("v", v) }
                        is Int -> { o.put("t", "i"); o.put("v", v) }
                        is Long -> { o.put("t", "l"); o.put("v", v) }
                        is Float -> { o.put("t", "f"); o.put("v", v.toDouble()) }
                        is Boolean -> { o.put("t", "b"); o.put("v", v) }
                        is Set<*> -> { o.put("t", "set"); o.put("v", JSONArray(v.map { it.toString() })) }
                        else -> continue
                    }
                    j.put(k, o)
                }
                z.putNextEntry(ZipEntry("prefs.json"))
                z.write(j.toString().toByteArray(Charsets.UTF_8))
                z.closeEntry()
                File(ctx.filesDir, "covers").listFiles()?.forEach { f ->
                    z.putNextEntry(ZipEntry("covers/" + f.name))
                    f.inputStream().use { it.copyTo(z) }
                    z.closeEntry()
                }
            }
            null
        } catch (e: Exception) {
            e.message ?: "error desconocido"
        }
    }

    fun restore(ctx: Context, prefs: SharedPreferences, input: InputStream): String? {
        return try {
            var json: JSONObject? = null
            val covers = File(ctx.filesDir, "covers")
            covers.mkdirs()
            ZipInputStream(input).use { z ->
                var e = z.nextEntry
                while (e != null) {
                    val name = e.name
                    if (name == "prefs.json") {
                        json = JSONObject(String(z.readBytes(), Charsets.UTF_8))
                    } else if (name.startsWith("covers/") && !name.contains("..")) {
                        File(covers, name.substringAfter("covers/")).outputStream().use { o -> z.copyTo(o) }
                    }
                    z.closeEntry()
                    e = z.nextEntry
                }
            }
            val j = json ?: return "el archivo no es un respaldo válido"
            val ed = prefs.edit()
            ed.clear()
            val ks = j.keys()
            while (ks.hasNext()) {
                val k = ks.next()
                val o = j.getJSONObject(k)
                when (o.getString("t")) {
                    "s" -> ed.putString(k, o.getString("v"))
                    "i" -> ed.putInt(k, o.getInt("v"))
                    "l" -> ed.putLong(k, o.getLong("v"))
                    "f" -> ed.putFloat(k, o.getDouble("v").toFloat())
                    "b" -> ed.putBoolean(k, o.getBoolean("v"))
                    "set" -> {
                        val a = o.getJSONArray("v")
                        ed.putStringSet(k, (0 until a.length()).map { a.getString(it) }.toSet())
                    }
                }
            }
            ed.commit()
            null
        } catch (e: Exception) {
            e.message ?: "error desconocido"
        }
    }
}
