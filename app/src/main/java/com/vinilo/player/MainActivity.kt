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
                0 -> Library(c, songs, meta, playing, onOpen = { screen = 1 }, onEdit = { screen = 2 })
                1 -> NowPlaying(c, meta, playing, onBack = { screen = 0 })
                else -> EditorScreen(songs, onSaved, onBack = { screen = 0 })
            }
        }
    }
}

@Composable
fun Library(c: MediaController?, songs: List<Song>, meta: MediaMetadata, playing: Boolean, onOpen: () -> Unit, onEdit: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val shown = remember(q, songs) {
        if (q.isBlank()) songs.withIndex().toList()
        else songs.withIndex().filter { it.value.title.contains(q, true) || it.value.artist.contains(q, true) }
    }
    Column(Modifier.fillMaxSize().background(Color(0xFF0B0B10)).statusBarsPadding()) {
        Row(Modifier.padding(20.dp, 16.dp, 20.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.logo_vinilo), null, Modifier.size(46.dp))
            Spacer(Modifier.width(12.dp))
            Text("Mi música", fontSize = 30.sp, fontWeight = FontWeight.Bold)
        }
        Row(Modifier.padding(16.dp, 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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

private fun fmt(ms: Long) = "%d:%02d".format(ms / 60000, (ms / 1000) % 60)

@Composable
fun NowPlaying(c: MediaController?, meta: MediaMetadata, playing: Boolean, onBack: () -> Unit) {
    val defaultAccent = Color(0xFF3B2F63)
    var accent by remember { mutableStateOf(defaultAccent) }
    val bg by animateColorAsState(accent, tween(800), label = "bg")
    val rot = remember { Animatable(0f) }
    LaunchedEffect(playing) {
        if (playing) while (true) rot.animateTo(rot.value + 360f, tween(5000, easing = LinearEasing))
    }
    val armAngle by animateFloatAsState(if (playing) 20f else 0f, tween(700), label = "arm")

    var shuffle by remember { mutableStateOf(c?.shuffleModeEnabled ?: false) }
    var repeat by remember { mutableStateOf(c?.repeatMode ?: Player.REPEAT_MODE_OFF) }
    DisposableEffect(c) {
        if (c == null) return@DisposableEffect onDispose { }
        shuffle = c.shuffleModeEnabled
        repeat = c.repeatMode
        val l = object : Player.Listener {
            override fun onShuffleModeEnabledChanged(enabled: Boolean) { shuffle = enabled }
            override fun onRepeatModeChanged(repeatMode: Int) { repeat = repeatMode }
        }
        c.addListener(l)
        onDispose { c.removeListener(l) }
    }
    val on = Color(0xFFB39DFF)

    var pos by remember { mutableStateOf(0L) }
    var dur by remember { mutableStateOf(1L) }
    LaunchedEffect(c) {
        while (true) {
            pos = c?.currentPosition ?: 0L
            dur = (c?.duration ?: 1L).coerceAtLeast(1L)
            delay(400)
        }
    }

    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(bg, Color(0xFF0B0B10))))
            .statusBarsPadding().navigationBarsPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth()) {
            IconButton(onBack) { Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(32.dp)) }
        }
        Spacer(Modifier.weight(1f))
        Box(Modifier.size(320.dp)) {
            Box(Modifier.align(Alignment.Center).size(280.dp).rotate(rot.value % 360f), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    drawCircle(Color(0xFF101010))
                    val r = size.minDimension / 2
                    for (i in 1..10) drawCircle(Color.White.copy(alpha = 0.06f), r - i * r * 0.05f, style = Stroke(1.5f))
                }
                Box(Modifier.size(150.dp).clip(CircleShape).background(bg)) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current).data(meta.artworkUri).allowHardware(false).build(),
                        contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                        onSuccess = { s ->
                            val bmp = (s.result.drawable as? BitmapDrawable)?.bitmap
                            if (bmp != null) Palette.from(bmp).generate { p ->
                                p?.let { accent = Color(it.getDarkMutedColor(0xFF3B2F63.toInt())) }
                            }
                        },
                        onError = { accent = defaultAccent }
                    )
                }
                Box(Modifier.size(14.dp).clip(CircleShape).background(Color(0xFF0B0B10)))
            }
            Canvas(Modifier.size(150.dp, 220.dp).align(Alignment.TopEnd)) {
                val pivot = Offset(size.width - 20.dp.toPx(), 24.dp.toPx())
                rotate(armAngle, pivot) {
                    val end = pivot + Offset(0f, 170.dp.toPx())
                    drawLine(Color(0xFFD0D0D8), pivot, end, 6.dp.toPx(), StrokeCap.Round)
                    drawLine(Color(0xFFEFEFF5), end, end + Offset(-6.dp.toPx(), 22.dp.toPx()), 12.dp.toPx(), StrokeCap.Round)
                    drawCircle(Color(0xFF8A8A96), 16.dp.toPx(), pivot)
                    drawCircle(Color(0xFF2A2A33), 7.dp.toPx(), pivot)
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Text(meta.title?.toString() ?: "—", fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(meta.artist?.toString() ?: "", color = Color.LightGray, maxLines = 1)
        val extra = listOfNotNull(meta.genre?.toString(), meta.description?.toString()).filter { it.isNotBlank() }.joinToString(" · ")
        if (extra.isNotBlank()) Text(extra, color = Color.Gray, fontSize = 13.sp, maxLines = 1)
        Spacer(Modifier.height(16.dp))
        Slider(value = (pos.toFloat() / dur).coerceIn(0f, 1f), onValueChange = { c?.seekTo((it * dur).toLong()) })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(fmt(pos), fontSize = 12.sp, color = Color.Gray)
            Text(fmt(dur), fontSize = 12.sp, color = Color.Gray)
        }
        Row(
            Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            IconButton({ c?.shuffleModeEnabled = !shuffle }) {
                Icon(Icons.Filled.Shuffle, null, tint = if (shuffle) on else Color.Gray)
            }
            IconButton({ c?.seekToPreviousMediaItem() }) { Icon(Icons.Filled.SkipPrevious, null, Modifier.size(40.dp)) }
            FilledIconButton(
                { if (playing) c?.pause() else c?.play() }, Modifier.size(72.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White, contentColor = Color.Black)
            ) { Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, Modifier.size(40.dp)) }
            IconButton({ c?.seekToNextMediaItem() }) { Icon(Icons.Filled.SkipNext, null, Modifier.size(40.dp)) }
            IconButton({
                c?.repeatMode = when (repeat) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                }
            }) {
                Icon(
                    if (repeat == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                    null, tint = if (repeat == Player.REPEAT_MODE_OFF) Color.Gray else on
                )
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
