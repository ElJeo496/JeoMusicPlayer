package com.neon.music

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val AUTHOR = "Jeovani Tg"
private const val FACEBOOK = "https://www.facebook.com/share/19Vh8ww2kJ/"

@Composable
fun InfoScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val ver = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (e: Exception) { "" }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text("◀ Info", color = Neon, fontFamily = Mono, fontSize = 13.sp,
            modifier = Modifier.clickable { onBack() }.padding(vertical = 10.dp))
        Text("MusicIvJe", color = Color(0xFFE8F6FF), fontFamily = Mono, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text("versión $ver", color = Dim, fontFamily = Mono, fontSize = 12.sp)
        Column(Modifier.fillMaxWidth().padding(top = 18.dp).glass().padding(18.dp)) {
            Text("DESARROLLADO POR", color = Dim, fontFamily = Mono, fontSize = 10.sp)
            Text(AUTHOR, color = Color(0xFFE8F6FF), fontFamily = Mono, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 4.dp))
            Text("¿Dudas, ideas o quieres contactarme?", color = Dim, fontFamily = Mono, fontSize = 12.sp,
                modifier = Modifier.padding(top = 8.dp))
            Text("CONTACTAR POR FACEBOOK ›", color = Neon, fontFamily = Mono, fontSize = 13.sp,
                modifier = Modifier.padding(top = 12.dp).glass(50.dp).clickable {
                    try {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(FACEBOOK)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (e: Exception) { }
                }.padding(horizontal = 18.dp, vertical = 12.dp))
        }
        Text("Reproductor de música personal: biblioteca local, letras, portadas, ecualizador, widgets y descubrimiento " +
            "de música libre con descargas para escuchar sin conexión.", color = Dim, fontFamily = Mono, fontSize = 11.sp,
            modifier = Modifier.padding(top = 18.dp))
        Text("FUENTES DE MÚSICA LIBRE", color = Dim, fontFamily = Mono, fontSize = 10.sp, modifier = Modifier.padding(top = 18.dp))
        Text("Openverse · Internet Archive · Audius · Jamendo · ccMixter · Wikimedia Commons. " +
            "Cada pista conserva la licencia de su autor; respétala al compartirla.", color = Dim, fontFamily = Mono,
            fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
        Text("LETRAS", color = Dim, fontFamily = Mono, fontSize = 10.sp, modifier = Modifier.padding(top = 18.dp))
        Text("LRCLIB, LYRICS.OVH y NetEase.", color = Dim, fontFamily = Mono, fontSize = 11.sp,
            modifier = Modifier.padding(top = 4.dp, bottom = 24.dp))
    }
}
