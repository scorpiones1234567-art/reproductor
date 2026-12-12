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
import androidx.compose.ui.graphics.lerp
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

val FX_NAMES = listOf("Tocadiscos", "Portada", "Pulso", "Ondas", "Espectro", "Circular", "Montañas", "Estrellas", "Mi fondo")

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
    val audio = remember { Audio() }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            audio.update(((now - last) / 1_000_000_000f).coerceAtMost(0.1f), SpectrumBus.current())
            last = now
        }
    }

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
                    1 -> CoverView(meta, fx, audio)
                    2 -> PulseView(meta, fx, audio)
                    3 -> WavesView(meta, fx, audio)
                    4 -> SpectrumView(fx, audio)
                    5 -> CircularView(meta, fx, audio)
                    6 -> MountainsView(fx, audio)
                    7 -> StarsView(meta, fx, audio)
                    else -> WallpaperView(look, meta, audio)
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

// ---------------------------------------------------------------- audio en vivo

/** Datos del sonido que se actualizan en cada cuadro de la pantalla. */
class Audio {
    val bands = FloatArray(SpectrumBus.BANDS)
    val peaks = FloatArray(SpectrumBus.BANDS)
    var level = 0f
    var bass = 0f
    var mid = 0f
    var high = 0f
    var rt = 0f
    var travel = 0f
    val beats = ArrayList<Float>()
    private var avgBass = 0f
    private var lastBeat = -10f
    var frame by mutableLongStateOf(0L)

    private fun avg(a: Int, b: Int): Float {
        var s = 0f
        for (i in a..b) s += bands[i]
        return s / (b - a + 1)
    }

    fun update(dt: Float, cur: FloatArray?) {
        rt += dt
        var sum = 0f
        for (i in bands.indices) {
            val target = cur?.get(i) ?: 0f
            val k = if (target > bands[i]) 0.65f else 0.14f
            bands[i] += (target - bands[i]) * k
            peaks[i] = maxOf(bands[i], peaks[i] - dt * 0.5f)
            sum += bands[i]
        }
        bass = avg(0, 5)
        mid = avg(6, 15)
        high = avg(16, bands.size - 1)
        level = sum / bands.size
        avgBass += (bass - avgBass) * 0.05f
        if (bass - avgBass > 0.07f && bass > 0.2f && rt - lastBeat > 0.22f) {
            beats.add(rt)
            lastBeat = rt
        }
        beats.removeAll { rt - it > 1.8f }
        travel += dt * (0.02f + 0.35f * level)
        frame++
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

/** Portada grande que late con los graves. */
@Composable
fun CoverView(meta: MediaMetadata, fx: Color, audio: Audio) {
    Box(
        Modifier.size(300.dp)
            .drawBehind {
                audio.frame
                val rad = size.minDimension * (0.65f + 0.25f * audio.level)
                drawCircle(
                    Brush.radialGradient(listOf(fx.copy(alpha = 0.25f + 0.6f * audio.level), Color.Transparent), radius = rad),
                    radius = rad
                )
            }
            .graphicsLayer {
                audio.frame
                val s = 1f + 0.10f * audio.bass
                scaleX = s; scaleY = s
            },
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(250.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF22222E))) {
            AsyncImage(meta.artworkUri, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

/** Ondas circulares que salen con cada golpe de bajo. */
@Composable
fun PulseView(meta: MediaMetadata, fx: Color, audio: Audio) {
    Box(Modifier.size(320.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            audio.frame
            val r0 = 78.dp.toPx()
            val maxR = size.minDimension / 2
            drawCircle(fx.copy(alpha = 0.25f + 0.4f * audio.level), r0 + 6.dp.toPx() * audio.bass * 3f, style = Stroke(2.dp.toPx()))
            for (b in audio.beats) {
                val p = ((audio.rt - b) / 1.6f).coerceIn(0f, 1f)
                drawCircle(
                    fx.copy(alpha = (1f - p) * 0.8f),
                    r0 + p * (maxR - r0), style = Stroke((2f + 5f * (1f - p)).dp.toPx())
                )
            }
        }
        Box(Modifier.graphicsLayer {
            audio.frame
            val s = 1f + 0.14f * audio.bass
            scaleX = s; scaleY = s
        }) { CoverCircle(meta.artworkUri, 150.dp, fx) }
    }
}

/** Ondas cuya altura sigue los graves, medios y agudos. */
@Composable
fun WavesView(meta: MediaMetadata, fx: Color, audio: Audio) {
    Box(Modifier.size(320.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            audio.frame
            val t = audio.rt
            val w = size.width
            val h = size.height
            for (k in 0 until 5) {
                val g = when (k % 3) { 0 -> audio.bass; 1 -> audio.mid; else -> audio.high }
                val amp = h * (0.02f + 0.32f * g) * (0.6f + 0.1f * k)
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

/** Espectro clásico: una barra por banda de frecuencia, con puntos que caen. */
@Composable
fun SpectrumView(fx: Color, audio: Audio) {
    Canvas(Modifier.size(320.dp, 260.dp)) {
        audio.frame
        val n = audio.bands.size
        val gap = 4.dp.toPx()
        val bw = (size.width - gap * (n - 1)) / n
        val mid = size.height / 2f
        for (i in 0 until n) {
            val hh = size.height * 0.02f + size.height * 0.46f * audio.bands[i]
            val ph = size.height * 0.02f + size.height * 0.46f * audio.peaks[i]
            val x = i * (bw + gap) + bw / 2f
            val c = lerp(fx, Color.White, i.toFloat() / (n - 1) * 0.6f)
            drawLine(
                Brush.verticalGradient(listOf(c.copy(alpha = 0.55f), c, c.copy(alpha = 0.55f)), startY = mid - hh, endY = mid + hh),
                Offset(x, mid - hh), Offset(x, mid + hh), strokeWidth = bw, cap = StrokeCap.Round
            )
            drawCircle(Color.White.copy(alpha = 0.9f), bw / 2.3f, Offset(x, mid - ph - 6.dp.toPx()))
            drawCircle(Color.White.copy(alpha = 0.9f), bw / 2.3f, Offset(x, mid + ph + 6.dp.toPx()))
        }
    }
}

/** Espectro en círculo alrededor de la portada. */
@Composable
fun CircularView(meta: MediaMetadata, fx: Color, audio: Audio) {
    Box(Modifier.size(320.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            audio.frame
            val n = 48
            val r0 = 82.dp.toPx()
            val maxLen = 62.dp.toPx()
            val spin = audio.rt * 0.25f
            for (i in 0 until n) {
                val b = if (i < n / 2) i else n - 1 - i
                val v = audio.bands[b]
                val ang = spin + i * (2f * PI.toFloat() / n)
                val len = 6.dp.toPx() + v * maxLen
                val dx = cos(ang)
                val dy = sin(ang)
                drawLine(
                    lerp(fx, Color.White, v * 0.8f),
                    center + Offset(dx * r0, dy * r0), center + Offset(dx * (r0 + len), dy * (r0 + len)),
                    strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round
                )
            }
        }
        Box(Modifier.graphicsLayer {
            audio.frame
            val s = 1f + 0.10f * audio.bass
            scaleX = s; scaleY = s
        }) { CoverCircle(meta.artworkUri, 140.dp, fx) }
    }
}

/** Espectro en forma de montañas con reflejo. */
@Composable
fun MountainsView(fx: Color, audio: Audio) {
    Canvas(Modifier.size(320.dp, 260.dp)) {
        audio.frame
        val n = audio.bands.size
        val w = size.width
        val h = size.height
        val base = h * 0.55f
        val top = Path()
        top.moveTo(0f, base)
        val low = Path()
        low.moveTo(0f, base)
        val line = Path()
        for (i in 0 until n) {
            val x = i * w / (n - 1)
            top.lineTo(x, base - audio.bands[i] * h * 0.5f)
            low.lineTo(x, base + audio.bands[i] * h * 0.3f)
            val py = base - audio.peaks[i] * h * 0.5f
            if (i == 0) line.moveTo(x, py) else line.lineTo(x, py)
        }
        top.lineTo(w, base); top.close()
        low.lineTo(w, base); low.close()
        drawPath(top, Brush.verticalGradient(listOf(fx.copy(alpha = 0.9f), fx.copy(alpha = 0.05f)), startY = 0f, endY = base))
        drawPath(low, Brush.verticalGradient(listOf(fx.copy(alpha = 0.35f), Color.Transparent), startY = base, endY = h))
        drawPath(line, Color.White.copy(alpha = 0.9f), style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
    }
}

/** Estrellas que viajan más rápido con el volumen y se agrandan con los agudos. */
@Composable
fun StarsView(meta: MediaMetadata, fx: Color, audio: Audio) {
    val stars = remember {
        List(110) { Triple(Random.nextFloat() * 2f * PI.toFloat(), Random.nextFloat(), Random.nextFloat()) }
    }
    Box(Modifier.size(320.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            audio.frame
            val maxR = size.minDimension * 0.62f
            for ((ang, ph, sz) in stars) {
                val p = (ph + audio.travel * (0.4f + sz)) % 1f
                val r = p * p * maxR
                val at = center + Offset(cos(ang) * r, sin(ang) * r)
                val a = (p * 3f).coerceAtMost(1f) * (1f - p * 0.4f)
                val col = if (sz > 0.6f) fx else Color.White
                drawCircle(col.copy(alpha = a), (0.8f + 2.6f * sz) * (0.4f + p) * (1f + audio.high) * density, at)
            }
        }
        Box(Modifier.graphicsLayer {
            audio.frame
            val s = 1f + 0.12f * audio.bass
            scaleX = s; scaleY = s
        }) { CoverCircle(meta.artworkUri, 120.dp, fx) }
    }
}

@Composable
fun WallpaperView(look: Look, meta: MediaMetadata, audio: Audio) {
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
                    audio.frame
                    val s = 1.08f + 0.12f * audio.bass
                    scaleX = s; scaleY = s
                    translationX = 14f * sin(audio.rt * 0.2f)
                },
                contentScale = ContentScale.Crop
            )
            Box(Modifier.align(Alignment.BottomStart).padding(12.dp).size(56.dp).clip(RoundedCornerShape(10.dp))) {
                AsyncImage(meta.artworkUri, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
        }
    }
}
