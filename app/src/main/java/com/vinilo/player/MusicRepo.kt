package com.vinilo.player

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

data class Song(val id: Long, val title: String, val artist: String, val albumId: Long) {
    val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
    val art: Uri get() = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId)
    fun item(): MediaItem = MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(uri)
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(title).setArtist(artist).setArtworkUri(art).build()
        ).build()
}

fun loadSongs(ctx: Context): List<Song> {
    val out = mutableListOf<Song>()
    val M = MediaStore.Audio.Media
    val proj = arrayOf(M._ID, M.TITLE, M.ARTIST, M.ALBUM_ID)
    ctx.contentResolver.query(
        M.EXTERNAL_CONTENT_URI, proj, "${M.DURATION} >= 10000", null,
        "${M.TITLE} COLLATE NOCASE ASC"
    )?.use { c ->
        while (c.moveToNext()) {
            val artist = c.getString(2)?.takeIf { it != "<unknown>" } ?: "Artista desconocido"
            out.add(Song(c.getLong(0), c.getString(1) ?: "Sin título", artist, c.getLong(3)))
        }
    }
    return out
}