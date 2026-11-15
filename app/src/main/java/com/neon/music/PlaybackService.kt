package com.neon.music

import android.content.Intent
import android.graphics.Bitmap
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        val attrs = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).setUsage(C.USAGE_MEDIA).build()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(attrs, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        player.addListener(object : Player.Listener {
            override fun onEvents(p: Player, events: Player.Events) {
                pushWidget(p)
            }
        })
        session = MediaSession.Builder(this, player).build()
    }

    private fun pushWidget(p: Player) {
        val item = p.currentMediaItem
        val id = item?.mediaId?.toLongOrNull()
        val title = item?.mediaMetadata?.title?.toString() ?: ""
        val artist = item?.mediaMetadata?.artist?.toString() ?: ""
        val playing = p.isPlaying
        scope.launch {
            val raw = if (id != null) loadCover(applicationContext, id) else null
            val cover = raw?.let { Bitmap.createScaledBitmap(it, 160, 160, true) }
            PlayerWidget.render(applicationContext, title, artist, playing, cover)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val p = session?.player
        when (intent?.action) {
            "jeo.PLAYPAUSE" -> if (p != null) { if (p.isPlaying) p.pause() else p.play() }
            "jeo.NEXT" -> p?.seekToNextMediaItem()
            "jeo.PREV" -> p?.seekToPreviousMediaItem()
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady) stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }
}
