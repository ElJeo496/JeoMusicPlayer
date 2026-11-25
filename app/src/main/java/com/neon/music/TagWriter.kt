package com.neon.music

import android.content.Context
import android.media.MediaScannerConnection
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.images.ArtworkFactory
import java.io.File

/** Escribe portada y datos dentro del archivo de audio, con copia de respaldo previa. */
object TagWriter {
    fun write(
        ctx: Context, s: Song, title: String?, artist: String?, album: String?, year: String?, cover: ByteArray?
    ): String? {
        val f = File(s.path)
        if (s.path.isEmpty() || !f.exists()) return "no se encontró el archivo"
        if (!f.canWrite()) return "sin permiso de escritura (activa el acceso a todos los archivos)"
        try {
            val dir = File(ctx.filesDir, "respaldo")
            dir.mkdirs()
            val bk = File(dir, s.id.toString() + "_" + f.name)
            if (!bk.exists()) f.copyTo(bk)
        } catch (e: Exception) {
            return "no se pudo crear la copia de respaldo: " + (e.message ?: "")
        }
        return try {
            val af = AudioFileIO.read(f)
            val tag = af.tagOrCreateAndSetDefault
            if (!title.isNullOrBlank()) tag.setField(FieldKey.TITLE, title)
            if (!artist.isNullOrBlank()) tag.setField(FieldKey.ARTIST, artist)
            if (!album.isNullOrBlank()) tag.setField(FieldKey.ALBUM, album)
            if (!year.isNullOrBlank()) tag.setField(FieldKey.YEAR, year)
            if (cover != null) {
                val art = ArtworkFactory.getNew()
                art.binaryData = cover
                art.mimeType = "image/jpeg"
                art.pictureType = 3
                art.description = ""
                try { tag.deleteArtworkField() } catch (e: Exception) { }
                tag.setField(art)
            }
            af.commit()
            MediaScannerConnection.scanFile(ctx, arrayOf(f.path), null, null)
            null
        } catch (e: Throwable) {
            e.message ?: e.javaClass.simpleName
        }
    }
}
