package com.neon.music

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.view.Surface
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sin

class AudioChunk(val data: ByteArray, val size: Int, val pts: Long)

/** Decodifica un fragmento de la canción y lo vuelve a codificar en AAC (queda en memoria). */
private fun encodeAudioSnippet(ctx: Context, id: Long, startUs: Long, lenUs: Long): Pair<MediaFormat, List<AudioChunk>>? {
    var ex: MediaExtractor? = null
    var dec: MediaCodec? = null
    var enc: MediaCodec? = null
    try {
        val e = MediaExtractor()
        ex = e
        e.setDataSource(ctx, ContentUris.withAppendedId(AUDIO_URI, id), null)
        var fmt: MediaFormat? = null
        for (i in 0 until e.trackCount) {
            val f = e.getTrackFormat(i)
            if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) {
                e.selectTrack(i)
                fmt = f
                break
            }
        }
        if (fmt == null) return null
        val mime = fmt.getString(MediaFormat.KEY_MIME) ?: return null
        val sr = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        e.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

        val d = MediaCodec.createDecoderByType(mime)
        dec = d
        d.configure(fmt, null, null, 0)
        d.start()
        val ef = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sr, ch)
        ef.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
        ef.setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
        val en = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        enc = en
        en.configure(ef, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        en.start()

        val bytesPerSec = sr.toLong() * ch * 2L
        val maxBytes = lenUs / 1_000_000L * bytesPerSec
        val fadeBytes = (0.8 * bytesPerSec).toLong()
        val dinfo = MediaCodec.BufferInfo()
        val einfo = MediaCodec.BufferInfo()
        var decInDone = false
        var decOutDone = false
        var encInDone = false
        var encOutDone = false
        var pcm = ByteArray(0)
        var pcmPos = 0
        var fed = 0L
        val chunks = ArrayList<AudioChunk>()
        var outFmt: MediaFormat? = null
        var guard = 0
        while (!encOutDone && guard < 300000) {
            guard++
            if (!decInDone) {
                val ib = d.dequeueInputBuffer(2000)
                if (ib >= 0) {
                    val buf = d.getInputBuffer(ib) ?: return null
                    val sz = e.readSampleData(buf, 0)
                    val t = e.sampleTime
                    if (sz < 0 || t > startUs + lenUs + 500_000L) {
                        d.queueInputBuffer(ib, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        decInDone = true
                    } else {
                        d.queueInputBuffer(ib, 0, sz, t, 0)
                        e.advance()
                    }
                }
            }
            if (pcmPos >= pcm.size && !decOutDone) {
                val ob = d.dequeueOutputBuffer(dinfo, 2000)
                if (ob >= 0) {
                    val out = d.getOutputBuffer(ob)
                    if (out != null && dinfo.size > 0) {
                        pcm = ByteArray(dinfo.size)
                        out.position(dinfo.offset)
                        out.get(pcm, 0, dinfo.size)
                        pcmPos = 0
                    }
                    d.releaseOutputBuffer(ob, false)
                    if ((dinfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) decOutDone = true
                }
            }
            val haveData = pcmPos < pcm.size && fed < maxBytes
            val shouldEnd = fed >= maxBytes || (decOutDone && pcmPos >= pcm.size)
            if (!encInDone && (haveData || shouldEnd)) {
                val ib = en.dequeueInputBuffer(2000)
                if (ib >= 0) {
                    val buf = en.getInputBuffer(ib) ?: return null
                    buf.clear()
                    val pts = fed * 1_000_000L / bytesPerSec
                    if (haveData) {
                        var n = minOf(buf.remaining(), pcm.size - pcmPos, (maxBytes - fed).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
                        n -= n % (2 * ch)
                        if (n > 0) {
                            val bb = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
                            var i = pcmPos
                            while (i + 1 < pcmPos + n) {
                                val posBytes = fed + (i - pcmPos)
                                if (posBytes > maxBytes - fadeBytes) {
                                    val g = ((maxBytes - posBytes).toFloat() / fadeBytes).coerceIn(0f, 1f)
                                    bb.putShort(i, (bb.getShort(i) * g).toInt().toShort())
                                }
                                i += 2
                            }
                            buf.put(pcm, pcmPos, n)
                            en.queueInputBuffer(ib, 0, n, pts, 0)
                            pcmPos += n
                            fed += n
                        } else {
                            en.queueInputBuffer(ib, 0, 0, pts, 0)
                            pcmPos = pcm.size
                        }
                    } else {
                        en.queueInputBuffer(ib, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        encInDone = true
                    }
                }
            }
            val eo = en.dequeueOutputBuffer(einfo, 2000)
            if (eo == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                outFmt = en.outputFormat
            } else if (eo >= 0) {
                val out = en.getOutputBuffer(eo)
                if (out != null && einfo.size > 0 && (einfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                    val bytes = ByteArray(einfo.size)
                    out.position(einfo.offset)
                    out.limit(einfo.offset + einfo.size)
                    out.get(bytes)
                    chunks.add(AudioChunk(bytes, einfo.size, einfo.presentationTimeUs))
                }
                en.releaseOutputBuffer(eo, false)
                if ((einfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) encOutDone = true
            }
        }
        val of = outFmt ?: return null
        if (chunks.isEmpty()) return null
        return Pair(of, chunks)
    } catch (e: Exception) {
        return null
    } finally {
        try { dec?.stop() } catch (e: Exception) { }
        try { dec?.release() } catch (e: Exception) { }
        try { enc?.stop() } catch (e: Exception) { }
        try { enc?.release() } catch (e: Exception) { }
        try { ex?.release() } catch (e: Exception) { }
    }
}

/** Genera un MP4 vertical de 15 s: tarjeta Cristal animada con el audio de la canción. */
fun renderVideo(
    ctx: Context, song: Song, cover: Bitmap?, wave: FloatArray?, lrc: List<Lrc>, info: String,
    accent: Int, accent2: Int, startMs: Long, lenMs: Long, durMs: Long, onPct: (Int) -> Unit
): File? {
    val w = 720
    val h = 1280
    val fps = 30
    val frames = (lenMs / 1000.0 * fps).toInt().coerceAtLeast(30)
    val dir = File(ctx.cacheDir, "share")
    dir.mkdirs()
    dir.listFiles()?.forEach { if (it.name.endsWith(".mp4")) it.delete() }
    val out = File(dir, "video_" + System.currentTimeMillis() + ".mp4")

    val audio = try { encodeAudioSnippet(ctx, song.id, startMs * 1000L, lenMs * 1000L) } catch (e: Exception) { null }
    var muxer: MediaMuxer? = null
    var venc: MediaCodec? = null
    var surface: Surface? = null
    try {
        val album = song.album.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Ahora suena"
        val staticBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val sc = Canvas(staticBmp)
        sc.scale(w / 1080f, h / 1920f)
        drawStatic(sc, song.title, clean(song.artist), album, cover, accent2, info)

        val fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h)
        fmt.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
        fmt.setInteger(MediaFormat.KEY_BIT_RATE, 4_000_000)
        fmt.setInteger(MediaFormat.KEY_FRAME_RATE, fps)
        fmt.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        venc = enc
        enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val surf = enc.createInputSurface()
        surface = surf
        enc.start()
        val mux = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        muxer = mux

        val binfo = MediaCodec.BufferInfo()
        var vTrack = -1
        var aTrack = -1
        var started = false
        var outFrames = 0L

        fun drain(end: Boolean) {
            var tries = 0
            while (true) {
                val idx = enc.dequeueOutputBuffer(binfo, if (end) 10_000L else 0L)
                if (idx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (!end) return
                    tries++
                    if (tries > 600) return
                    continue
                }
                if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    vTrack = mux.addTrack(enc.outputFormat)
                    if (audio != null) aTrack = mux.addTrack(audio.first)
                    mux.start()
                    started = true
                } else if (idx >= 0) {
                    val buf = enc.getOutputBuffer(idx)
                    if ((binfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) binfo.size = 0
                    if (binfo.size > 0 && started && buf != null) {
                        buf.position(binfo.offset)
                        buf.limit(binfo.offset + binfo.size)
                        binfo.presentationTimeUs = outFrames * 1_000_000L / fps
                        outFrames++
                        mux.writeSampleData(vTrack, buf, binfo)
                    }
                    val eos = (binfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    enc.releaseOutputBuffer(idx, false)
                    if (eos) return
                }
            }
        }

        for (f in 0 until frames) {
            val t = f.toFloat() / fps
            val pos = startMs + (t * 1000f).toLong()
            val progress = if (durMs > 0) (pos.toFloat() / durMs).coerceIn(0f, 1f) else 0f
            val ci = lrc.indexOfLast { it.t <= pos }
            val line = if (ci >= 0) lrc[ci].text else ""
            val cv = try { surf.lockHardwareCanvas() } catch (e: Exception) { surf.lockCanvas(null) }
            try {
                cv.drawBitmap(staticBmp, 0f, 0f, null)
                cv.save()
                cv.scale(w / 1080f, h / 1920f)
                drawDynamic(cv, song.title.hashCode(), line, accent, wave, progress, pos, durMs, t, 0.5f + 0.5f * sin(t * 3f))
                cv.restore()
            } finally {
                surf.unlockCanvasAndPost(cv)
            }
            drain(false)
            if (f % 15 == 0) onPct(f * 100 / frames)
        }
        enc.signalEndOfInputStream()
        drain(true)
        if (!started) return null
        if (audio != null) {
            for (chk in audio.second) {
                val bi = MediaCodec.BufferInfo()
                bi.set(0, chk.size, chk.pts, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                mux.writeSampleData(aTrack, ByteBuffer.wrap(chk.data), bi)
            }
        }
        mux.stop()
        return out
    } catch (e: Exception) {
        out.delete()
        return null
    } finally {
        try { venc?.stop() } catch (e: Exception) { }
        try { venc?.release() } catch (e: Exception) { }
        try { surface?.release() } catch (e: Exception) { }
        try { muxer?.release() } catch (e: Exception) { }
    }
}
