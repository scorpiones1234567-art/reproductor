package com.vinilo.player

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.io.RandomAccessFile

/** Escribe nombre, artista, género, fecha y portada DENTRO del archivo (MP3 con ID3v2.4, WAV con LIST/id3). */
object TagWriter {
    private class Frame(val id: String, val flags: ByteArray, val body: ByteArray)

    fun write(
        ctx: Context, uri: Uri, title: String, artist: String, genre: String, date: String, cover: String
    ): Result<String> = runCatching {
        val tmp = File(ctx.cacheDir, "tag_backup.bin")
        (ctx.contentResolver.openInputStream(uri) ?: error("No se pudo abrir el archivo")).use { i ->
            tmp.outputStream().use { o -> i.copyTo(o) }
        }
        val kind = detect(tmp) ?: error("Formato no compatible (solo MP3 y WAV)")
        val coverBytes: ByteArray? = if (cover.isBlank()) null else
            Uri.parse(cover).path?.let { File(it) }?.takeIf { it.exists() }?.readBytes()
        val iso = isoDate(date)

        try {
            val os = ctx.contentResolver.openOutputStream(uri, "wt") ?: error("No se pudo escribir el archivo")
            os.buffered().use { out ->
                if (kind == "mp3") writeMp3(tmp, out, title, artist, genre, iso, coverBytes)
                else writeWav(tmp, out, title, artist, genre, iso, coverBytes)
            }
        } catch (e: Exception) {
            runCatching {
                ctx.contentResolver.openOutputStream(uri, "wt")?.use { o -> tmp.inputStream().use { it.copyTo(o) } }
            }
            throw e
        }

        updateMediaStore(ctx, uri, title, artist, genre, iso)
        if (kind == "mp3") {
            val path = ctx.contentResolver.query(uri, arrayOf(MediaStore.Audio.Media.DATA), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
            if (path != null) MediaScannerConnection.scanFile(ctx, arrayOf(path), null, null)
        }
        tmp.delete()
        if (kind == "mp3") "Guardado dentro del MP3"
        else "Guardado en el WAV (algunas apps pueden no leerlo)"
    }

    private fun detect(f: File): String? {
        val h = ByteArray(12)
        RandomAccessFile(f, "r").use { if (it.length() < 12) return null; it.readFully(h) }
        val s = String(h, Charsets.ISO_8859_1)
        return when {
            s.startsWith("RIFF") && s.substring(8, 12) == "WAVE" -> "wav"
            s.startsWith("ID3") -> "mp3"
            (h[0].toInt() and 0xFF) == 0xFF && (h[1].toInt() and 0xE0) == 0xE0 -> "mp3"
            else -> null
        }
    }

    private fun isoDate(d: String): String? {
        val t = d.trim()
        Regex("""^(\d{1,2})/(\d{1,2})/(\d{4})$""").find(t)?.let {
            val (dd, mm, yy) = it.destructured
            return "%s-%02d-%02d".format(yy, mm.toInt(), dd.toInt())
        }
        if (Regex("""^\d{4}(-\d{2}-\d{2})?$""").matches(t)) return t
        return null
    }

    private fun updateMediaStore(ctx: Context, uri: Uri, title: String, artist: String, genre: String, iso: String?) {
        val v = ContentValues()
        if (title.isNotBlank()) v.put(MediaStore.Audio.Media.TITLE, title)
        if (artist.isNotBlank()) v.put(MediaStore.Audio.Media.ARTIST, artist)
        iso?.take(4)?.toIntOrNull()?.let { v.put(MediaStore.Audio.Media.YEAR, it) }
        if (v.size() > 0) runCatching { ctx.contentResolver.update(uri, v, null, null) }
        if (genre.isNotBlank() && Build.VERSION.SDK_INT >= 30) runCatching {
            val g = ContentValues().apply { put(MediaStore.Audio.Media.GENRE, genre) }
            ctx.contentResolver.update(uri, g, null, null)
        }
    }

    // ---------- utilidades de bytes ----------
    private fun ss(n: Int) = byteArrayOf(
        ((n shr 21) and 0x7F).toByte(), ((n shr 14) and 0x7F).toByte(),
        ((n shr 7) and 0x7F).toByte(), (n and 0x7F).toByte()
    )

    private fun ssRead(b: ByteArray, o: Int) =
        ((b[o].toInt() and 0x7F) shl 21) or ((b[o + 1].toInt() and 0x7F) shl 14) or
            ((b[o + 2].toInt() and 0x7F) shl 7) or (b[o + 3].toInt() and 0x7F)

    private fun beRead(b: ByteArray, o: Int) =
        ((b[o].toInt() and 0xFF) shl 24) or ((b[o + 1].toInt() and 0xFF) shl 16) or
            ((b[o + 2].toInt() and 0xFF) shl 8) or (b[o + 3].toInt() and 0xFF)

    private fun leRead(b: ByteArray, o: Int) =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8) or
            ((b[o + 2].toInt() and 0xFF) shl 16) or ((b[o + 3].toInt() and 0xFF) shl 24)

    private fun leInt(n: Int) =
        byteArrayOf(n.toByte(), (n shr 8).toByte(), (n shr 16).toByte(), (n shr 24).toByte())

    private fun copyRange(raf: RandomAccessFile, start: Long, len: Long, out: OutputStream) {
        raf.seek(start)
        val buf = ByteArray(64 * 1024)
        var left = len
        while (left > 0) {
            val n = raf.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
            if (n < 0) break
            out.write(buf, 0, n)
            left -= n
        }
    }

    // ---------- ID3 ----------
    private fun readOldTag(raf: RandomAccessFile): Pair<List<Frame>, Long> {
        val none = emptyList<Frame>()
        if (raf.length() < 10) return none to 0L
        val h = ByteArray(10)
        raf.seek(0)
        raf.readFully(h)
        if (String(h, 0, 3, Charsets.ISO_8859_1) != "ID3") return none to 0L
        val ver = h[3].toInt()
        val flags = h[5].toInt()
        val end = (10L + ssRead(h, 6)).coerceAtMost(raf.length())
        val frames = mutableListOf<Frame>()
        if ((ver == 3 || ver == 4) && (flags and 0xC0) == 0) {
            var pos = 10L
            while (pos + 10 <= end) {
                raf.seek(pos)
                val fh = ByteArray(10)
                raf.readFully(fh)
                if (fh[0].toInt() == 0) break
                val id = String(fh, 0, 4, Charsets.ISO_8859_1)
                val fs = if (ver == 4) ssRead(fh, 4) else beRead(fh, 4)
                if (fs < 0 || pos + 10 + fs > end) break
                val body = ByteArray(fs)
                raf.readFully(body)
                pos += 10L + fs
                val f2 = fh[9].toInt()
                val drop = if (ver == 3) (f2 and 0xE0) != 0 else (f2 and 0x0C) != 0
                if (drop) continue
                val fl = if (ver == 3) byteArrayOf(0, 0) else byteArrayOf(fh[8], fh[9])
                frames.add(Frame(id, fl, body))
            }
        }
        return frames to end
    }

    private fun putFrame(o: ByteArrayOutputStream, id: String, flags: ByteArray, body: ByteArray) {
        o.write(id.toByteArray(Charsets.ISO_8859_1))
        o.write(ss(body.size))
        o.write(flags)
        o.write(body)
    }

    private fun buildTag(
        old: List<Frame>, title: String, artist: String, genre: String, iso: String?, cover: ByteArray?
    ): ByteArray {
        val replace = mutableSetOf("TYER", "TDAT", "TIME", "TRDA", "TSIZ", "IPLS", "RVAD", "EQUA")
        if (title.isNotBlank()) replace.add("TIT2")
        if (artist.isNotBlank()) replace.add("TPE1")
        if (genre.isNotBlank()) replace.add("TCON")
        if (iso != null) replace.add("TDRC")
        if (cover != null) replace.add("APIC")

        val body = ByteArrayOutputStream()
        for (f in old) if (f.id !in replace) putFrame(body, f.id, f.flags, f.body)
        val noFlags = byteArrayOf(0, 0)
        fun text(id: String, v: String) = putFrame(body, id, noFlags, byteArrayOf(3) + v.toByteArray(Charsets.UTF_8))
        if (title.isNotBlank()) text("TIT2", title)
        if (artist.isNotBlank()) text("TPE1", artist)
        if (genre.isNotBlank()) text("TCON", genre)
        if (iso != null) text("TDRC", iso)
        if (cover != null) {
            val b = ByteArrayOutputStream()
            b.write(3)
            b.write("image/jpeg".toByteArray(Charsets.ISO_8859_1))
            b.write(0)
            b.write(3)   // portada frontal
            b.write(0)   // descripción vacía
            b.write(cover)
            putFrame(body, "APIC", noFlags, b.toByteArray())
        }
        val bytes = body.toByteArray()
        return byteArrayOf(0x49, 0x44, 0x33, 4, 0, 0) + ss(bytes.size) + bytes
    }

    // ---------- MP3 ----------
    private fun writeMp3(
        src: File, out: OutputStream, title: String, artist: String, genre: String, iso: String?, cover: ByteArray?
    ) {
        RandomAccessFile(src, "r").use { raf ->
            val (frames, end) = readOldTag(raf)
            out.write(buildTag(frames, title, artist, genre, iso, cover))
            copyRange(raf, end, raf.length() - end, out)
        }
    }

    // ---------- WAV ----------
    private fun writeWav(
        src: File, out: OutputStream, title: String, artist: String, genre: String, iso: String?, cover: ByteArray?
    ) {
        RandomAccessFile(src, "r").use { raf ->
            val len = raf.length()
            val keep = mutableListOf<Pair<Long, Long>>()
            val h = ByteArray(8)
            var pos = 12L
            while (pos + 8 <= len) {
                raf.seek(pos)
                raf.readFully(h)
                val id = String(h, 0, 4, Charsets.ISO_8859_1)
                var size = leRead(h, 4).toLong() and 0xFFFFFFFFL
                if (pos + 8 + size > len) size = len - pos - 8
                var skip = id == "id3 " || id == "ID3 "
                if (id == "LIST" && size >= 4) {
                    val t = ByteArray(4)
                    raf.readFully(t)
                    if (String(t, Charsets.ISO_8859_1) == "INFO") skip = true
                }
                if (!skip) keep.add(pos to size)
                pos += 8L + size + (size and 1L)
            }

            val info = ByteArrayOutputStream()
            info.write("INFO".toByteArray())
            fun sub(id: String, v: String) {
                if (v.isBlank()) return
                val b = v.toByteArray(Charsets.UTF_8) + byteArrayOf(0)
                info.write(id.toByteArray())
                info.write(leInt(b.size))
                info.write(b)
                if (b.size % 2 == 1) info.write(0)
            }
            sub("INAM", title)
            sub("IART", artist)
            sub("IGNR", genre)
            if (iso != null) sub("ICRD", iso)

            val extra = ByteArrayOutputStream()
            if (info.size() > 4) {
                extra.write("LIST".toByteArray())
                extra.write(leInt(info.size()))
                extra.write(info.toByteArray())
            }
            val tag = buildTag(emptyList(), title, artist, genre, iso, cover)
            extra.write("id3 ".toByteArray())
            extra.write(leInt(tag.size))
            extra.write(tag)
            if (tag.size % 2 == 1) extra.write(0)
            val extraBytes = extra.toByteArray()

            var total = 4L + extraBytes.size
            for ((_, s) in keep) total += 8L + s + (s and 1L)
            out.write("RIFF".toByteArray())
            out.write(leInt(total.toInt()))
            out.write("WAVE".toByteArray())
            for ((p, s) in keep) {
                copyRange(raf, p, 8L + s, out)
                if (s % 2L == 1L) out.write(0)
            }
            out.write(extraBytes)
        }
    }
}
