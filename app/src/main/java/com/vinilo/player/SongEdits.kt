package com.vinilo.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import org.json.JSONObject
import java.io.File

data class SongEdit(
    val title: String = "",
    val artist: String = "",
    val genre: String = "",
    val date: String = "",
    val cover: String = ""
)

private const val PREFS = "vinilo_prefs"
private const val KEY = "song_edits"

private fun readAll(ctx: Context): JSONObject =
    runCatching { JSONObject(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "{}") ?: "{}") }
        .getOrDefault(JSONObject())

fun loadEdits(ctx: Context): Map<Long, SongEdit> {
    val o = readAll(ctx)
    val out = mutableMapOf<Long, SongEdit>()
    for (k in o.keys()) {
        val id = k.toLongOrNull() ?: continue
        val e = o.optJSONObject(k) ?: continue
        out[id] = SongEdit(
            e.optString("t"), e.optString("a"), e.optString("g"), e.optString("d"), e.optString("c")
        )
    }
    return out
}

fun saveEdit(ctx: Context, id: Long, e: SongEdit) {
    val o = readAll(ctx)
    o.put(
        id.toString(),
        JSONObject().put("t", e.title).put("a", e.artist).put("g", e.genre).put("d", e.date).put("c", e.cover)
    )
    ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, o.toString()).apply()
}

fun clearEdit(ctx: Context, id: Long) {
    val o = readAll(ctx)
    o.remove(id.toString())
    ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, o.toString()).apply()
}

/** Copia la imagen elegida a la carpeta privada de la app (reducida) y devuelve su ruta como texto. */
fun saveCover(ctx: Context, songId: Long, src: Uri): String? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(src)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (bounds.outWidth / sample > 1200) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    val bmp = ctx.contentResolver.openInputStream(src)?.use { BitmapFactory.decodeStream(it, null, opts) }
        ?: error("no se pudo leer la imagen")
    val dir = File(ctx.filesDir, "covers").apply { mkdirs() }
    val f = File(dir, "cover_${songId}_${System.currentTimeMillis()}.jpg")
    f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    Uri.fromFile(f).toString()
}.getOrNull()
