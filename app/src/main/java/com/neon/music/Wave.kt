package com.neon.music

import android.content.ContentUris
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

private const val BINS = 100

private fun waveFile(ctx: Context, id: Long): File {
    val dir = File(ctx.filesDir, "waves")
    dir.mkdirs()
    return File(dir, "$id.w")
}

private fun loadWave(ctx: Context, id: Long): FloatArray? {
    val f = waveFile(ctx, id)
    if (!f.exists() || f.length() != BINS * 4L) return null
    return try {
        val bb = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        FloatArray(BINS) { bb.getFloat() }
    } catch (e: Exception) {
        null
    }
}

private fun saveWave(ctx: Context, id: Long, w: FloatArray) {
    try {
        val bb = ByteBuffer.allocate(BINS * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (v in w) bb.putFloat(v)
        waveFile(ctx, id).writeBytes(bb.array())
    } catch (e: Exception) { }
}

private fun computeWave(ctx: Context, id: Long): FloatArray? {
    var ex: MediaExtractor? = null
    var codec: MediaCodec? = null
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
        val durUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) else 0L
        if (durUs <= 0L) return null
        val totalFrames = (durUs / 1_000_000.0 * sr).toLong().coerceAtLeast(1L)
        val c = MediaCodec.createDecoderByType(mime)
        codec = c
        c.configure(fmt, null, null, 0)
        c.start()

        val info = MediaCodec.BufferInfo()
        val sumSq = DoubleArray(BINS)
        val cnt = LongArray(BINS)
        var frame = 0L
        var inputDone = false
        var outputDone = false
        var guard = 0
        while (!outputDone && guard < 400000) {
            guard++
            if (!inputDone) {
                val ib = c.dequeueInputBuffer(5000)
                if (ib >= 0) {
                    val buf = c.getInputBuffer(ib) ?: return null
                    val sz = e.readSampleData(buf, 0)
                    if (sz < 0) {
                        c.queueInputBuffer(ib, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        c.queueInputBuffer(ib, 0, sz, e.sampleTime, 0)
                        e.advance()
                    }
                }
            }
            val ob = c.dequeueOutputBuffer(info, 5000)
            if (ob >= 0) {
                val out = c.getOutputBuffer(ob)
                if (out != null && info.size > 0) {
                    out.position(info.offset)
                    out.limit(info.offset + info.size)
                    val sb = out.order(ByteOrder.nativeOrder()).asShortBuffer()
                    val total = sb.remaining()
                    var j = 0
                    while (j + ch <= total) {
                        var s = 0
                        for (k in 0 until ch) s += sb.get(j + k).toInt()
                        val v = s / ch
                        val bin = ((frame.toDouble() / totalFrames) * BINS).toInt().coerceIn(0, BINS - 1)
                        sumSq[bin] += v.toDouble() * v
                        cnt[bin]++
                        frame += 4
                        j += ch * 4
                    }
                }
                c.releaseOutputBuffer(ob, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
            }
        }
        val rms = FloatArray(BINS) { i -> if (cnt[i] > 0) (sqrt(sumSq[i] / cnt[i]) / 32768.0).toFloat() else 0f }
        var mx = 0f
        for (v in rms) mx = max(mx, v)
        if (mx <= 0f) return null
        return FloatArray(BINS) { i -> (rms[i] / mx).pow(0.6f).coerceIn(0.06f, 1f) }
    } catch (e: Exception) {
        return null
    } finally {
        try { codec?.stop() } catch (e: Exception) { }
        try { codec?.release() } catch (e: Exception) { }
        try { ex?.release() } catch (e: Exception) { }
    }
}

suspend fun waveFor(ctx: Context, id: Long): FloatArray? = withContext(Dispatchers.IO) {
    loadWave(ctx, id) ?: computeWave(ctx, id)?.also { saveWave(ctx, id, it) }
}
