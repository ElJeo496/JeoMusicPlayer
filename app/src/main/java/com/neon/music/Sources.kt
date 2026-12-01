package com.neon.music

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Pista de una fuente de música libre (licencias abiertas o permitidas por el artista). */
data class Track(
    val source: String, val id: String, val title: String, val artist: String, val album: String,
    val cover: String?, val stream: String, val download: String?, val dur: Int, val license: String, val ext: String
)

val SOURCES = listOf("TODAS", "OPENVERSE", "ARCHIVE", "AUDIUS", "JAMENDO", "CCMIXTER", "WIKIMEDIA")

private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
private fun js(o: JSONObject, k: String): String = if (o.isNull(k)) "" else o.optString(k, "")
fun cleanExt(e: String): String {
    val x = e.lowercase().trim()
    return if (x in setOf("mp3", "ogg", "oga", "opus", "flac", "wav", "m4a", "mp4", "aac")) x else "mp3"
}

fun httpText(u: String): String {
    val c = URL(u).openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 12000
        c.readTimeout = 20000
        c.setRequestProperty("User-Agent", "MusicIvJe/1.0 (uso personal)")
        c.setRequestProperty("Accept", "application/json")
        if (c.responseCode != 200) throw RuntimeException("HTTP " + c.responseCode)
        return c.inputStream.bufferedReader().use { it.readText() }
    } finally {
        c.disconnect()
    }
}

private fun searchOpenverse(q: String): List<Track> {
    val a = JSONObject(httpText("https://api.openverse.org/v1/audio/?q=${enc(q)}&page_size=20&mature=false")).getJSONArray("results")
    val out = ArrayList<Track>()
    for (i in 0 until a.length()) {
        val o = a.getJSONObject(i)
        val url = js(o, "url")
        if (url.isEmpty()) continue
        val ext = cleanExt(js(o, "filetype").ifEmpty { url.substringBefore('?').substringAfterLast('.', "mp3") })
        val lic = ("CC " + js(o, "license") + " " + js(o, "license_version")).trim().uppercase()
        out.add(Track("OPENVERSE", js(o, "id"), js(o, "title").ifEmpty { "Sin título" },
            js(o, "creator").ifEmpty { "Desconocido" }, js(o, "album_title"),
            js(o, "thumbnail").ifEmpty { null }, url, url, o.optInt("duration") / 1000, lic, ext))
    }
    return out
}

private fun searchArchive(q: String): List<Track> {
    val query = enc("($q) AND mediatype:audio")
    val u = "https://archive.org/advancedsearch.php?q=$query&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=creator&rows=15&page=1&output=json"
    val docs = JSONObject(httpText(u)).getJSONObject("response").getJSONArray("docs")
    val out = ArrayList<Track>()
    for (i in 0 until docs.length()) {
        val o = docs.getJSONObject(i)
        val id = js(o, "identifier")
        if (id.isEmpty()) continue
        val cr = o.opt("creator")
        val creator = when (cr) {
            is JSONArray -> cr.optString(0)
            null -> ""
            else -> cr.toString()
        }
        out.add(Track("ARCHIVE", id, js(o, "title").ifEmpty { id }, creator.ifEmpty { "Desconocido" }, "",
            "https://archive.org/services/img/$id", "", null, 0, "ver licencia en archive.org", "mp3"))
    }
    return out
}

private fun audiusHost(): String = JSONObject(httpText("https://api.audius.co")).getJSONArray("data").getString(0)

private fun searchAudius(q: String): List<Track> {
    val host = audiusHost()
    val a = JSONObject(httpText("$host/v1/tracks/search?query=${enc(q)}&limit=15&app_name=MusicIvJe")).getJSONArray("data")
    val out = ArrayList<Track>()
    for (i in 0 until a.length()) {
        val o = a.getJSONObject(i)
        val id = js(o, "id")
        if (id.isEmpty()) continue
        val user = o.optJSONObject("user")?.optString("name") ?: ""
        val art = o.optJSONObject("artwork")?.let { js(it, "480x480").ifEmpty { js(it, "150x150") } } ?: ""
        val dl = o.optBoolean("downloadable") || o.optBoolean("is_downloadable") ||
            (o.optJSONObject("download")?.optBoolean("is_downloadable") == true)
        out.add(Track("AUDIUS", id, js(o, "title"), user.ifEmpty { "Desconocido" }, "", art.ifEmpty { null },
            "$host/v1/tracks/$id/stream?app_name=MusicIvJe",
            if (dl) "$host/v1/tracks/$id/download?app_name=MusicIvJe" else null,
            o.optInt("duration"), "© del artista (descarga solo si la permite)", "mp3"))
    }
    return out
}

private fun searchJamendo(q: String, key: String): List<Track> {
    if (key.isBlank()) throw RuntimeException("falta tu clave gratuita de Jamendo")
    val u = "https://api.jamendo.com/v3.0/tracks/?client_id=${enc(key)}&format=json&limit=15&search=${enc(q)}&audiodlformat=mp32"
    val a = JSONObject(httpText(u)).getJSONArray("results")
    val out = ArrayList<Track>()
    for (i in 0 until a.length()) {
        val o = a.getJSONObject(i)
        val allowed = o.optBoolean("audiodownload_allowed", true)
        val lic = js(o, "license_ccurl").substringAfter("licenses/", "").substringBefore("/").uppercase()
        out.add(Track("JAMENDO", js(o, "id"), js(o, "name"), js(o, "artist_name"), js(o, "album_name"),
            js(o, "image").ifEmpty { null }, js(o, "audio"),
            if (allowed) js(o, "audiodownload").ifEmpty { null } else null,
            o.optInt("duration"), if (lic.isEmpty()) "Creative Commons" else "CC $lic", "mp3"))
    }
    return out
}

private fun searchCcMixter(q: String): List<Track> {
    val a = JSONArray(httpText("https://ccmixter.org/api/query?f=json&search_type=all&search=${enc(q)}&limit=15"))
    val out = ArrayList<Track>()
    for (i in 0 until a.length()) {
        val o = a.getJSONObject(i)
        val url = o.optJSONArray("files")?.optJSONObject(0)?.optString("download_url") ?: ""
        if (url.isEmpty()) continue
        out.add(Track("CCMIXTER", js(o, "upload_id"), js(o, "upload_name"), js(o, "user_name"), "", null, url, url, 0,
            js(o, "license_name").ifEmpty { "Creative Commons" }, cleanExt(url.substringBefore('?').substringAfterLast('.', "mp3"))))
    }
    return out
}

private fun searchWikimedia(q: String): List<Track> {
    val u = "https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrsearch=${enc("$q filetype:audio")}" +
        "&gsrnamespace=6&gsrlimit=15&prop=imageinfo&iiprop=url%7Cextmetadata%7Cmime&format=json"
    val pages = JSONObject(httpText(u)).optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
    val out = ArrayList<Track>()
    val ks = pages.keys()
    while (ks.hasNext()) {
        val p = pages.getJSONObject(ks.next())
        val info = p.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
        val url = info.optString("url")
        if (url.isEmpty()) continue
        val meta = info.optJSONObject("extmetadata")
        val artist = meta?.optJSONObject("Artist")?.optString("value")?.replace(Regex("<[^>]*>"), "")?.trim() ?: ""
        val lic = meta?.optJSONObject("LicenseShortName")?.optString("value") ?: ""
        out.add(Track("WIKIMEDIA", p.optString("pageid"), p.optString("title").removePrefix("File:").substringBeforeLast('.'),
            artist.ifEmpty { "Wikimedia Commons" }, "", null, url, url, 0, lic.ifEmpty { "licencia libre" },
            cleanExt(url.substringAfterLast('.', "ogg"))))
    }
    return out
}

suspend fun searchSources(q: String, source: String, jamendoKey: String): List<Track> = coroutineScope {
    val all = source == "TODAS"
    val which = if (all) listOf("OPENVERSE", "ARCHIVE", "AUDIUS", "JAMENDO", "CCMIXTER", "WIKIMEDIA") else listOf(source)
    which.map { s ->
        async(Dispatchers.IO) {
            try {
                when (s) {
                    "OPENVERSE" -> searchOpenverse(q)
                    "ARCHIVE" -> searchArchive(q)
                    "AUDIUS" -> searchAudius(q)
                    "JAMENDO" -> if (all && jamendoKey.isBlank()) emptyList() else searchJamendo(q, jamendoKey)
                    "CCMIXTER" -> searchCcMixter(q)
                    "WIKIMEDIA" -> searchWikimedia(q)
                    else -> emptyList()
                }
            } catch (e: Exception) {
                if (all) emptyList() else throw e
            }
        }
    }.awaitAll().flatten()
}

/** Completa la dirección de audio cuando la fuente lo requiere (Internet Archive). */
suspend fun resolveTrack(t: Track): Track = withContext(Dispatchers.IO) {
    if (t.stream.isNotEmpty()) return@withContext t
    if (t.source != "ARCHIVE") return@withContext t
    val files = JSONObject(httpText("https://archive.org/metadata/" + t.id)).getJSONArray("files")
    var best: String? = null
    var bext = "mp3"
    for (i in 0 until files.length()) {
        val f = files.getJSONObject(i)
        val fmt = js(f, "format")
        val name = js(f, "name")
        if (fmt.contains("MP3", true) && name.endsWith(".mp3", true)) {
            best = name
            bext = "mp3"
            break
        }
        if (best == null && (fmt.contains("Ogg Vorbis", true) || name.endsWith(".ogg", true))) {
            best = name
            bext = "ogg"
        }
    }
    val n = best ?: throw RuntimeException("no hay un archivo de audio reproducible")
    val url = "https://archive.org/download/" + t.id + "/" + n.split("/").joinToString("/") { enc(it).replace("+", "%20") }
    t.copy(stream = url, download = url, ext = bext)
}
