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
    val proj = arrayOf(
        MediaStore.Audio.Media._ID,
        MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST,
        MediaStore.Audio.Media.ALBUM_ID,
        MediaStore.Audio.Media.DISPLAY_NAME
    )
    ctx.contentResolver.query(
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, proj,
        "${MediaStore.Audio.Media.DURATION} >= 10000", null,
        "${MediaStore.Audio.Media.DISPLAY_NAME} COLLATE NOCASE ASC"
    )?.use { c ->
        while (c.moveToNext()) {
            val fileName = (c.getString(4) ?: "").substringBeforeLast('.').trim()
            val rawTitle = c.getString(1)?.trim()
            val title = when {
                !rawTitle.isNullOrBlank() && rawTitle != "<unknown>" -> rawTitle
                fileName.isNotBlank() -> fileName
                else -> "Sin título"
            }
            val rawArtist = c.getString(2)?.trim()
            val artist = if (rawArtist.isNullOrBlank() || rawArtist == "<unknown>") "Artista desconocido" else rawArtist
            out.add(Song(c.getLong(0), title, artist, c.getLong(3)))
        }
    }
    return out
}
