package com.neon.music

import android.content.Intent
import android.graphics.Bitmap
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var tick: Job? = null
    private var curId: String? = null
    private var cover: Bitmap? = null
    private var lrc: List<Lrc> = emptyList()
    private var lastCarLine: String? = null
    private var lastTransId: String? = null
    private var sleepJob: Job? = null
    private var ghost: ExoPlayer? = null
    private var fading = false
    private var fadeJob: Job? = null
    private var sleepAtEnd = false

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
                onPlayerEvents(p)
            }

            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK &&
                    oldPosition.mediaItem?.mediaId != newPosition.mediaItem?.mediaId &&
                    oldPosition.positionMs < 30_000L
                ) {
                    oldPosition.mediaItem?.mediaId?.toLongOrNull()
                        ?.let { recordSkip(getSharedPreferences("jeo", MODE_PRIVATE), it) }
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val tid = mediaItem?.mediaId
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED && tid == lastTransId) return
                lastTransId = tid
                tid?.toLongOrNull()?.let { recordStart(getSharedPreferences("jeo", MODE_PRIVATE), it) }
                lastCarLine = null
                if (sleepAtEnd && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    player.pause()
                    sleepAtEnd = false
                    getSharedPreferences("jeo", MODE_PRIVATE).edit().putLong("sleep_end", 0L).apply()
                }
                val sp = getSharedPreferences("jeo", MODE_PRIVATE)
                if (sp.getInt("rep", 0) == 1) {
                    player.repeatMode = Player.REPEAT_MODE_OFF
                    sp.edit().putInt("rep", 0).apply()
                }
            }
        })
        session = MediaSession.Builder(this, player).build()
    }

    private fun state(p: Player): WState {
        val md = p.currentMediaItem?.mediaMetadata
        val title = md?.title?.toString() ?: ""
        val artist = md?.extras?.getString("artist0") ?: md?.artist?.toString() ?: ""
        val album = md?.extras?.getString("album0") ?: md?.albumTitle?.toString() ?: ""
        val line = if (album.isBlank() || album == "<unknown>") artist else "$artist · $album"
        val pos = p.currentPosition
        val i = lrc.indexOfLast { it.t <= pos }
        val lyric = if (i >= 0) lrc[i].text else ""
        val id = curId
        val favs = getSharedPreferences("jeo", MODE_PRIVATE).getStringSet("favs", emptySet()) ?: emptySet()
        val fav = id != null && favs.contains(id)
        return WState(title, line, lyric, pos, maxOf(p.duration, 0L), p.isPlaying, p.shuffleModeEnabled, fav, cover)
    }

    private fun onPlayerEvents(p: Player) {
        if (fading && !p.isPlaying) endFade()
        val item = p.currentMediaItem
        val id = item?.mediaId
        if (id != curId) {
            curId = id
            cover = null
            lrc = emptyList()
            val num = id?.toLongOrNull()
            val path = item?.mediaMetadata?.extras?.getString("path") ?: ""
            if (num != null) main.launch {
                val c = loadCover(applicationContext, num)?.let { Bitmap.createScaledBitmap(it, 200, 200, true) }
                val txt = withContext(Dispatchers.IO) { readLyrics(path) }
                if (curId == id) {
                    cover = c
                    lrc = if (txt != null) parseLrc(txt) else emptyList()
                    withContext(Dispatchers.IO) { PlayerWidget.saveCover(applicationContext, c) }
                    PlayerWidget.render(applicationContext, state(p))
                }
            }
        }
        PlayerWidget.render(applicationContext, state(p))
        tick?.cancel()
        if (p.isPlaying) tick = main.launch {
            while (true) {
                delay(700)
                if (PlayerWidget.count(applicationContext) > 0) PlayerWidget.partial(applicationContext, state(p))
                updateCar(p)
                maybeCrossfade(p)
            }
        }
    }

    private fun maybeCrossfade(p: Player) {
        val secs = getSharedPreferences("jeo", MODE_PRIVATE).getInt("xfade", 0)
        if (secs <= 0 || fading || !p.isPlaying || sleepAtEnd) return
        if (p.repeatMode == Player.REPEAT_MODE_ONE || !p.hasNextMediaItem()) return
        val dur = p.duration
        if (dur <= 0L || dur < secs * 2000L) return
        val left = dur - p.currentPosition
        if (left > secs * 1000L || left < 400L) return
        startCrossfade(p, secs)
    }

    private fun startCrossfade(p: Player, secs: Int) {
        val item = p.currentMediaItem ?: return
        val pos = p.currentPosition
        fading = true
        val g = ExoPlayer.Builder(this).build()
        ghost = g
        g.setMediaItem(item, pos)
        g.volume = 1f
        g.prepare()
        g.play()
        p.volume = 0f
        p.seekToNextMediaItem()
        fadeJob?.cancel()
        fadeJob = main.launch {
            val steps = secs * 20
            for (i in 1..steps) {
                delay(50)
                val t = i / steps.toFloat()
                p.volume = t
                g.volume = 1f - t
            }
            endFade()
        }
    }

    private fun endFade() {
        ghost?.release()
        ghost = null
        fading = false
        session?.player?.volume = 1f
    }

    private fun updateCar(p: Player) {
        if (lrc.isEmpty() && lastCarLine == null) return
        val on = getSharedPreferences("jeo", MODE_PRIVATE).getBoolean("carlyrics", false)
        val item = p.currentMediaItem ?: return
        val artist0 = item.mediaMetadata.extras?.getString("artist0") ?: item.mediaMetadata.artist?.toString() ?: ""
        val i = lrc.indexOfLast { it.t <= p.currentPosition }
        val line = if (on && i >= 0) lrc[i].text.ifBlank { "♪" } else null
        if (line == lastCarLine) return
        lastCarLine = line
        val md = item.mediaMetadata.buildUpon().setArtist(line ?: artist0).build()
        p.replaceMediaItem(p.currentMediaItemIndex, item.buildUpon().setMediaMetadata(md).build())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val p = session?.player
        when (intent?.action) {
            "jeo.PLAYPAUSE" -> if (p != null) { if (p.isPlaying) p.pause() else p.play() }
            "jeo.NEXT" -> p?.seekToNextMediaItem()
            "jeo.PREV" -> p?.seekToPreviousMediaItem()
            "jeo.SLEEP" -> {
                val min = intent?.getIntExtra("min", 0) ?: 0
                val sp = getSharedPreferences("jeo", MODE_PRIVATE)
                sleepJob?.cancel()
                sleepAtEnd = false
                when {
                    min > 0 -> {
                        sp.edit().putLong("sleep_end", System.currentTimeMillis() + min * 60_000L).apply()
                        sleepJob = main.launch {
                            delay(min * 60_000L)
                            session?.player?.pause()
                            sp.edit().putLong("sleep_end", 0L).apply()
                        }
                    }
                    min < 0 -> {
                        sleepAtEnd = true
                        sp.edit().putLong("sleep_end", -1L).apply()
                    }
                    else -> sp.edit().putLong("sleep_end", 0L).apply()
                }
            }
            "jeo.SHUFFLE" -> if (p != null) p.shuffleModeEnabled = !p.shuffleModeEnabled
            "jeo.FAV" -> {
                val id = curId
                if (id != null) {
                    val sp = getSharedPreferences("jeo", MODE_PRIVATE)
                    val s = (sp.getStringSet("favs", emptySet()) ?: emptySet()).toMutableSet()
                    if (!s.add(id)) s.remove(id)
                    sp.edit().putStringSet("favs", s).apply()
                    if (p != null) PlayerWidget.render(applicationContext, state(p))
                }
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady) stopSelf()
    }

    override fun onDestroy() {
        ghost?.release()
        ghost = null
        main.cancel()
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }
}
