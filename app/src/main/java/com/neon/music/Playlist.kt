package com.neon.music

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object ThumbCache {
    val map = LinkedHashMap<String, ImageBitmap>()
}

/** Carátula pequeña con caché; se usa en listas y en el mosaico de las listas de reproducción. */
@Composable
fun CoverThumb(song: Song?, modifier: Modifier, corner: Dp = 10.dp) {
    val ctx = LocalContext.current
    val key = (song?.id ?: 0L).toString() + ":" + CoverState.ver
    val bmp by produceState<ImageBitmap?>(ThumbCache.map[key], key) {
        val id = song?.id
        if (id != null && value == null) {
            val b = withContext(Dispatchers.IO) {
                loadCover(ctx, id)?.let { Bitmap.createScaledBitmap(it, 160, 160, true).asImageBitmap() }
            }
            if (b != null) {
                if (ThumbCache.map.size > 150) ThumbCache.map.remove(ThumbCache.map.keys.first())
                ThumbCache.map[key] = b
                value = b
            }
        }
    }
    Box(modifier.clip(RoundedCornerShape(corner)).background(Color(0xFF16222C)), contentAlignment = Alignment.Center) {
        val b = bmp
        if (b != null) Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text("♪", color = Neon, fontSize = 16.sp)
    }
}

@Composable
fun PlaylistHeader(name: String, list: List<Song>, onPlay: () -> Unit, onShuffle: () -> Unit) {
    val c = list.take(4)
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.size(200.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF16222C))) {
            Row(Modifier.weight(1f)) {
                CoverThumb(c.getOrNull(0), Modifier.weight(1f).fillMaxHeight(), 0.dp)
                CoverThumb(c.getOrNull(1), Modifier.weight(1f).fillMaxHeight(), 0.dp)
            }
            Row(Modifier.weight(1f)) {
                CoverThumb(c.getOrNull(2), Modifier.weight(1f).fillMaxHeight(), 0.dp)
                CoverThumb(c.getOrNull(3), Modifier.weight(1f).fillMaxHeight(), 0.dp)
            }
        }
        Text(name, color = Color(0xFFE8F6FF), fontFamily = Mono, fontSize = 24.sp, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 14.dp))
        Text("Lista de reproducción · ${list.size} canciones", color = Accent2, fontFamily = Mono, fontSize = 12.sp)
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("▶  REPRODUCIR", color = Neon, fontFamily = Mono, fontSize = 13.sp, textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f).glass(18.dp).clickable { onPlay() }.padding(vertical = 14.dp))
            Text("ALEATORIO", color = Neon, fontFamily = Mono, fontSize = 13.sp, textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f).glass(18.dp).clickable { onShuffle() }.padding(vertical = 14.dp))
        }
    }
}
