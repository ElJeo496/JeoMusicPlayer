package com.neon.music

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.net.URLEncoder

private const val UA_MOBILE =
    "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
private const val UA_DESKTOP =
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

fun streamUrl(input: String): String? {
    val t = input.trim()
    if (t.isEmpty()) return null
    val yt = Regex("(?:youtu\\.be/|youtube\\.com/(?:watch\\?(?:.*&)?v=|shorts/|embed/)|music\\.youtube\\.com/watch\\?(?:.*&)?v=)([A-Za-z0-9_-]{11})").find(t)
    if (yt != null) return "https://music.youtube.com/watch?v=" + yt.groupValues[1]
    val sp = Regex("open\\.spotify\\.com/(?:intl-[a-z]+/)?(track|album|playlist|episode|artist|show)/([A-Za-z0-9]+)").find(t)
    if (sp != null) return "https://open.spotify.com/embed/" + sp.groupValues[1] + "/" + sp.groupValues[2]
    val dz = Regex("deezer\\.com/(?:[a-z]{2}/)?(track|album|playlist|artist)/(\\d+)").find(t)
    if (dz != null) return "https://widget.deezer.com/widget/dark/" + dz.groupValues[1] + "/" + dz.groupValues[2]
    if (t.startsWith("http")) return t
    return "https://music.youtube.com/search?q=" + URLEncoder.encode(t, "UTF-8")
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun StreamScreen(onBack: () -> Unit) {
    var url by remember { mutableStateOf("https://music.youtube.com") }
    var input by remember { mutableStateOf("") }
    var desktop by remember { mutableStateOf(false) }
    val ref = remember { arrayOfNulls<WebView>(1) }
    val last = remember { arrayOf("", "") }
    BackHandler(enabled = true) {
        val w = ref[0]
        if (w != null && w.canGoBack()) w.goBack() else onBack()
    }
    DisposableEffect(Unit) {
        onDispose {
            ref[0]?.let { it.loadUrl("about:blank"); it.destroy() }
            ref[0] = null
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("◀ Streaming", color = Neon, fontFamily = Mono, fontSize = 13.sp,
                modifier = Modifier.clickable { onBack() }.padding(vertical = 10.dp))
            Spacer(Modifier.weight(1f))
            Text(if (desktop) "VISTA: ESCRITORIO" else "VISTA: MÓVIL", color = Dim, fontFamily = Mono, fontSize = 10.sp,
                modifier = Modifier.clickable { desktop = !desktop }.padding(10.dp))
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("YOUTUBE MUSIC", false) { url = "https://music.youtube.com" }
            Chip("SPOTIFY", false) { url = "https://open.spotify.com" }
            Chip("DEEZER", false) { url = "https://www.deezer.com" }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            NeonField(input, { input = it }, "pega un enlace o escribe para buscar", Modifier.weight(1f))
            Text("IR", color = Neon, fontFamily = Mono, fontSize = 13.sp,
                modifier = Modifier.clickable { streamUrl(input)?.let { url = it } }.padding(14.dp))
        }
        AndroidView(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 6.dp),
            factory = { c ->
                WebView(c).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    settings.setSupportZoom(true)
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    settings.userAgentString = UA_MOBILE
                    webViewClient = WebViewClient()
                    webChromeClient = WebChromeClient()
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    ref[0] = this
                }
            },
            update = { w ->
                val ua = if (desktop) UA_DESKTOP else UA_MOBILE
                if (last[1] != ua) {
                    last[1] = ua
                    w.settings.userAgentString = ua
                    if (last[0].isNotEmpty()) w.reload()
                }
                if (last[0] != url) {
                    last[0] = url
                    w.loadUrl(url)
                }
            }
        )
    }
}
