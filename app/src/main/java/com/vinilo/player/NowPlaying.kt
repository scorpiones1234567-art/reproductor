package com.vinilo.player

import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.palette.graphics.Palette
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private fun fmt(ms: Long) = "%d:%02d".format(ms / 60000, (ms / 1000) % 60)

val FX_NAMES = listOf("Tocadiscos", "Portada", "Pulso", "Ondas", "Barras", "Estrellas", "Mi fondo")

/** Lee los colores de la portada (fondo oscuro y color brillante para los efectos). */
@Composable
fun AccentLoader(art: Uri?, onColors: (Color?, Color?) -> Unit) {
    AsyncImage(
        model = ImageRequest.Builder(LocalContext.current).data(art).allowHardware(false).size(96).build(),
        contentDescription = null, modifier = Modifier.size(1.dp),
        onSuccess = { s ->
            val bmp = (s.result.drawable as? BitmapDrawable)?.bitmap
            if (bmp != null) Palette.from(bmp).generate { p ->
                if (p == null) onColors(null, null)
                else onColors(
                    Color(p.getDarkMutedColor(0xFF3B2F63.toInt())),
                    Color(p.getVibrantColor(p.getLightVibrantColor(0xFFB39DFF.toInt())))
                )
            }
        },
        onError = { onColors(null, null) }
    )
}

@Composable
fun CoverCircle(art: Uri?, size: Dp, tint: Color) {
    Box(Modifier.size(size).clip(CircleShape).background(tint)) {
        AsyncImage(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
fun NowPlaying(c: MediaController?, meta: MediaMetadata, playing: Boolean, look: Look, onBack: () -> Unit) {
    val defaultAccent = Color(0xFF3B2F63)
    val defaultFx = Color(0xFFB39DFF)
    var accent by remember { mutableStateOf(defaultAccent) }
    var fx by remember { mutableStateOf(defaultFx) }
    val bg by animateColorAsState(accent, tween(800), label = "bg")
    val on = Color(0xFFB39DFF)
    val energy by animateFloatAsState(if (playing) 1f else 0.15f, tween(600), label = "energy")

    // Reloj de los efectos: solo avanza mientras suena la música
    val clock = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing) {
        if (playing) {
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                clock.floatValue += (now - last) / 1_000_000_000f
                last = now
            }
        }
    }
    val time: () -> Float = { clock.floatValue }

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

    var pos by remember { mutableStateOf(0L) }
    var dur by remember { mutableStateOf(1L) }
    LaunchedEffect(c) {
        while (true) {
            pos = c?.currentPosition ?: 0L
            dur = (c?.duration ?: 1L).coerceAtLeast(1L)
            delay(400)
        }
    }

    val wp = look.inPlayer && look.image.isNotBlank()
    Box(Modifier.fillMaxSize()) {
        if (wp) {
            AsyncImage(look.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = look.dim)))
        }
        AccentLoader(meta.artworkUri) { dark, bright ->
            accent = dark ?: defaultAccent
            fx = bright ?: defaultFx
        }
        Column(
            Modifier.fillMaxSize()
                .then(if (wp) Modifier else Modifier.background(Brush.verticalGradient(listOf(bg, Color(0xFF0B0B10)))))
                .statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onBack) { Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(32.dp)) }
                Row(
                    Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FX_NAMES.forEachIndexed { i, n -> Chip(n, look.mode == i) { look.selectMode(i) } }
                }
            }
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(320.dp), contentAlignment = Alignment.Center) {
                when (look.mode) {
                    0 -> Turntable(playing, meta, bg)
                    1 -> CoverView(meta, fx, time, energy)
                    2 -> PulseView(meta, fx, time, energy)
                    3 -> WavesView(meta, fx, time, energy)
                    4 -> BarsView(fx, time, energy)
                    5 -> StarsView(meta, fx, time)
                    else -> WallpaperView(look, meta, time)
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
            Spacer(Modifier.height(8.dp))
        }
    }
}

// ---------------------------------------------------------------- efectos

@Composable
fun Turntable(playing: Boolean, meta: MediaMetadata, bg: Color) {
    val rot = remember { Animatable(0f) }
    LaunchedEffect(playing) {
        if (playing) while (true) rot.animateTo(rot.value + 360f, tween(5000, easing = LinearEasing))
    }
    val armAngle by animateFloatAsState(if (playing) 20f else 0f, tween(700), label = "arm")
    Box(Modifier.size(320.dp)) {
        Box(
            Modifier.align(Alignment.Center).size(280.dp).graphicsLayer { rotationZ = rot.value % 360f },
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(Color(0xFF101010))
                val r = size.minDimension / 2
                for (i in 1..10) drawCircle(Color.White.copy(alpha = 0.06f), r - i * r * 0.05f, style = Stroke(1.5f))
            }
            CoverCircle(meta.artworkUri, 150.dp, bg)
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
}

@Composable
fun CoverView(meta: MediaMetadata, fx: Color, time: () -> Float, energy: Float) {
    Box(
        Modifier.size(300.dp)
            .drawBehind {
                val rad = size.minDimension * 0.8f
                drawCircle(Brush.radialGradient(listOf(fx.copy(alpha = 0.5f), Color.Transparent), radius = rad), radius = rad)
            }
            .graphicsLayer {
                val s = 1f + 0.03f * sin(time() * 1.6f) * energy
                scaleX = s; scaleY = s
            },
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(250.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF22222E))) {
            AsyncImage(meta.artworkUri, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
fun PulseView(meta: MediaMetadata, fx: Color, time: () -> Float, energy: Float) {
    Box(Modifier.size(320.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val t = time()
            val r0 = 78.dp.toPx()
            val maxR = size.minDimension / 2
            for (k in 0 until 4) {
                val p = (t * 0.3f + k / 4f) % 1f
                drawCircle(
                    fx.copy(alpha = ((1f - p) * 0.6f * energy).coerceIn(0f, 1f)),
                    r0 + p * (maxR - r0), style = Stroke(3.dp.toPx())
                )
            }
        }
        Box(Modifier.graphicsLayer {
            val s = 1f + 0.05f * abs(sin(time() * 3f)) * energy
            scaleX = s; scaleY = s
        }) { CoverCircle(meta.artworkUri, 150.dp, fx) }
    }
}

@Composable
fun WavesView(meta: MediaMetadata, fx: Color, time: () -> Float, energy: Float) {
    Box(Modifier.size(320.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val t = time()
            val w = size.width
            val h = size.height
            for (k in 0 until 5) {
                val amp = h * (0.07f + 0.04f * k) * (0.25f + 0.75f * energy)
                val freq = 1.1f + k * 0.5f
                val ph = t * (0.9f + k * 0.35f) + k * 1.3f
                val path = Path()
                var x = 0f
                var first = true
                while (x <= w) {
                    val y = h / 2f + amp * sin(x / w * 2f * PI.toFloat() * freq + ph) *
                        (0.65f + 0.35f * sin(t * 0.7f + x / w * 4f + k))
                    if (first) { path.moveTo(x, y); first = false } else path.lineTo(x, y)
                    x += 5f
                }
                drawPath(path, fx.copy(alpha = 0.9f - k * 0.16f), style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
            }
        }
        CoverCircle(meta.artworkUri, 110.dp, fx)
    }
}

@Composable
fun BarsView(fx: Color, time: () -> Float, energy: Float) {
    Canvas(Modifier.size(320.dp, 240.dp)) {
        val t = time()
        val n = 26
        val gap = 4.dp.toPx()
        val bw = (size.width - gap * (n - 1)) / n
        val mid = size.height / 2f
        for (i in 0 until n) {
            val a = abs(sin(t * (1.4f + (i % 5) * 0.37f) + i * 0.9f))
            val b = abs(sin(t * 0.8f + i * 0.35f))
            val hh = (size.height * 0.05f + size.height * 0.45f * a * (0.4f + 0.6f * b)) * (0.2f + 0.8f * energy)
            val x = i * (bw + gap) + bw / 2f
            drawLine(
                Brush.verticalGradient(listOf(fx, Color.White), startY = mid - hh, endY = mid + hh),
                Offset(x, mid - hh), Offset(x, mid + hh), strokeWidth = bw, cap = StrokeCap.Round
            )
        }
    }
}

@Composable
fun StarsView(meta: MediaMetadata, fx: Color, time: () -> Float) {
    val stars = remember {
        List(110) { Triple(Random.nextFloat() * 2f * PI.toFloat(), Random.nextFloat(), Random.nextFloat()) }
    }
    Box(Modifier.size(320.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val t = time()
            val maxR = size.minDimension * 0.62f
            for ((ang, ph, sz) in stars) {
                val p = (ph + t * (0.07f + 0.12f * sz)) % 1f
                val r = p * p * maxR
                val at = center + Offset(cos(ang) * r, sin(ang) * r)
                val a = (p * 3f).coerceAtMost(1f) * (1f - p * 0.4f)
                val col = if (sz > 0.6f) fx else Color.White
                drawCircle(col.copy(alpha = a), (0.8f + 2.6f * sz) * (0.4f + p) * density, at)
            }
        }
        CoverCircle(meta.artworkUri, 120.dp, fx)
    }
}

@Composable
fun WallpaperView(look: Look, meta: MediaMetadata, time: () -> Float) {
    if (look.image.isBlank()) {
        Text(
            "Aún no elegiste una imagen de fondo.\nEntra a Fondos, en la biblioteca.",
            textAlign = TextAlign.Center, color = Color.Gray
        )
    } else {
        Box(Modifier.size(320.dp).clip(RoundedCornerShape(24.dp)).background(Color.Black)) {
            AsyncImage(
                look.image, null,
                Modifier.fillMaxSize().graphicsLayer {
                    val s = 1.1f + 0.06f * sin(time() * 0.25f)
                    scaleX = s; scaleY = s
                    translationX = 14f * sin(time() * 0.2f)
                },
                contentScale = ContentScale.Crop
            )
            Box(Modifier.align(Alignment.BottomStart).padding(12.dp).size(56.dp).clip(RoundedCornerShape(10.dp))) {
                AsyncImage(meta.artworkUri, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
        }
    }
}
