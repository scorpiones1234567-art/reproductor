package com.vinilo.player

import android.Manifest
import android.content.ComponentName
import android.content.pm.PackageManager
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.palette.graphics.Palette
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private var controller by mutableStateOf<MediaController?>(null)
    private var songs by mutableStateOf<List<Song>>(emptyList())

    private val perm = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { loadIfAllowed() }

    private fun audioPerm() =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    private fun loadIfAllowed() {
        if (ContextCompat.checkSelfPermission(this, audioPerm()) == PackageManager.PERMISSION_GRANTED)
            songs = loadSongs(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val need = mutableListOf(audioPerm())
        if (Build.VERSION.SDK_INT >= 33) need.add(Manifest.permission.POST_NOTIFICATIONS)
        perm.launch(need.toTypedArray())
        val f = MediaController.Builder(this, SessionToken(this, ComponentName(this, PlaybackService::class.java))).buildAsync()
        f.addListener({ controller = f.get() }, ContextCompat.getMainExecutor(this))
        setContent { App(controller, songs) { songs = loadSongs(this@MainActivity) } }
    }
}

@Composable
fun App(c: MediaController?, songs: List<Song>, onSaved: () -> Unit) {
    val ctx = LocalContext.current
    val look = remember { Look(ctx) }
    var screen by remember { mutableStateOf(0) }
    var playing by remember { mutableStateOf(false) }
    var meta by remember { mutableStateOf(MediaMetadata.EMPTY) }
    DisposableEffect(c) {
        if (c == null) return@DisposableEffect onDispose { }
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onMediaMetadataChanged(m: MediaMetadata) { meta = m }
        }
        playing = c.isPlaying; meta = c.mediaMetadata
        c.addListener(l)
        onDispose { c.removeListener(l) }
    }
    BackHandler(screen != 0) { screen = 0 }
    MaterialTheme(colorScheme = darkColorScheme()) {
        Surface(Modifier.fillMaxSize(), color = Color(0xFF0B0B10), contentColor = Color.White) {
            when (screen) {
                0 -> Library(c, songs, meta, playing, look, onOpen = { screen = 1 }, onEdit = { screen = 2 }, onLook = { screen = 3 })
                1 -> NowPlaying(c, meta, playing, look, onBack = { screen = 0 })
                2 -> EditorScreen(songs, onSaved, onBack = { screen = 0 })
                else -> LookScreen(look, onBack = { screen = 0 })
            }
        }
    }
}

@Composable
fun Library(c: MediaController?, songs: List<Song>, meta: MediaMetadata, playing: Boolean, look: Look, onOpen: () -> Unit, onEdit: () -> Unit, onLook: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val shown = remember(q, songs) {
        if (q.isBlank()) songs.withIndex().toList()
        else songs.withIndex().filter { it.value.title.contains(q, true) || it.value.artist.contains(q, true) }
    }
    WallpaperBox(look, Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.padding(20.dp, 16.dp, 20.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.logo_vinilo), null, Modifier.size(46.dp))
            Spacer(Modifier.width(12.dp))
            Text("Mi música", fontSize = 30.sp, fontWeight = FontWeight.Bold)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(16.dp, 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledTonalButton(onClick = {
                if (songs.isNotEmpty()) {
                    c?.apply {
                        setMediaItems(songs.map { it.item() }, songs.indices.random(), 0L)
                        shuffleModeEnabled = true
                        prepare(); play()
                    }
                    onOpen()
                }
            }) {
                Icon(Icons.Filled.Shuffle, null)
                Text("  Aleatorio")
            }
            FilledTonalButton(onClick = onEdit) {
                Icon(Icons.Filled.Edit, null)
                Text("  Editar")
            }
            FilledTonalButton(onClick = onLook) {
                Icon(Icons.Filled.Palette, null)
                Text("  Fondos")
            }
        }
        OutlinedTextField(
            q, { q = it }, singleLine = true, placeholder = { Text("Buscar canción o artista") },
            leadingIcon = { Icon(Icons.Filled.Search, null) }, shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
        )
        LazyColumn(Modifier.weight(1f)) {
            itemsIndexed(shown) { _, iv ->
                val s = iv.value
                Row(
                    Modifier.fillMaxWidth().clickable {
                        c?.apply { setMediaItems(songs.map { it.item() }, iv.index, 0L); prepare(); play() }
                        onOpen()
                    }.padding(16.dp, 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF22222E))) {
                        AsyncImage(s.art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                        Text(listOf(s.artist, s.genre, s.date).filter { it.isNotBlank() }.joinToString(" · "), maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.Gray, fontSize = 13.sp)
                    }
                }
            }
        }
        if (meta.title != null) {
            Row(
                Modifier.fillMaxWidth().background(Color(0xFF1A1A26)).clickable { onOpen() }.navigationBarsPadding().padding(16.dp, 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(meta.title.toString(), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold)
                    Text(meta.artist?.toString() ?: "", maxLines = 1, color = Color.Gray, fontSize = 12.sp)
                }
                IconButton({ if (playing) c?.pause() else c?.play() }) {
                    Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, null)
                }
            }
        }
    }
    }
}
