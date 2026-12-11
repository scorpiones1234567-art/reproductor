package com.vinilo.player

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

val PRESETS: List<Pair<String, List<Color>>> = listOf(
    "Noche" to listOf(Color(0xFF14141C), Color(0xFF0B0B10)),
    "Morado" to listOf(Color(0xFF4A2A8A), Color(0xFF0B0B10)),
    "Océano" to listOf(Color(0xFF0F4C75), Color(0xFF0B132B)),
    "Fuego" to listOf(Color(0xFF9A2424), Color(0xFF1A0B0B)),
    "Bosque" to listOf(Color(0xFF1F6B44), Color(0xFF07120C)),
    "Dorado" to listOf(Color(0xFF7A5A1A), Color(0xFF120D04)),
    "Rosa" to listOf(Color(0xFFC2185B), Color(0xFF1A0B1F)),
    "Aurora" to listOf(Color(0xFF1B9AAA), Color(0xFF3B1F6B), Color(0xFF0B0B10))
)

/** Ajustes de apariencia guardados en el celular. */
class Look(ctx: Context) {
    private val sp = ctx.getSharedPreferences("vinilo_prefs", Context.MODE_PRIVATE)

    var preset by mutableIntStateOf(sp.getInt("wp_preset", 0).coerceIn(0, PRESETS.size - 1))
        private set
    var image by mutableStateOf(sp.getString("wp_image", "") ?: "")
        private set
    var dim by mutableFloatStateOf(sp.getFloat("wp_dim", 0.45f))
        private set
    var mode by mutableIntStateOf(sp.getInt("fx_mode", 0).coerceIn(0, FX_NAMES.size - 1))
        private set
    var inPlayer by mutableStateOf(sp.getBoolean("wp_player", true))
        private set

    fun selectPreset(i: Int) {
        preset = i; image = ""
        sp.edit().putInt("wp_preset", i).putString("wp_image", "").apply()
    }
    fun selectImage(path: String) { image = path; sp.edit().putString("wp_image", path).apply() }
    fun updateDim(v: Float) { dim = v; sp.edit().putFloat("wp_dim", v).apply() }
    fun selectMode(i: Int) { mode = i; sp.edit().putInt("fx_mode", i).apply() }
    fun updateInPlayer(b: Boolean) { inPlayer = b; sp.edit().putBoolean("wp_player", b).apply() }
}

/** Fondo de pantalla: imagen elegida (oscurecida) o un degradado de color. */
@Composable
fun WallpaperBox(look: Look, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier) {
        if (look.image.isNotBlank()) {
            AsyncImage(look.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = look.dim)))
        } else {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(PRESETS[look.preset].second)))
        }
        content()
    }
}

@Composable
fun LookScreen(look: Look, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var full by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) saveCover(ctx, -1L, uri)?.let { look.selectImage(it) }
    }
    BackHandler(full) { full = false }

    if (full) {
        Box(Modifier.fillMaxSize().background(Color.Black).clickable { full = false }) {
            if (look.image.isNotBlank()) {
                AsyncImage(look.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            } else {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(PRESETS[look.preset].second)))
            }
            Text(
                "Toca para cerrar", fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f),
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp)
            )
        }
    } else {
        Column(Modifier.fillMaxSize().background(Color(0xFF0B0B10)).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onBack) { Icon(Icons.Filled.ArrowBack, null) }
                Text("Fondos", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                WallpaperBox(
                    look,
                    Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(20.dp)).clickable { full = true }
                ) {
                    Text(
                        "Toca para verlo en pantalla completa", fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.align(Alignment.BottomCenter).padding(10.dp)
                    )
                }
                FilledTonalButton({ pick.launch("image/*") }, Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Image, null)
                    Text("  Elegir imagen de mi galería")
                }
                if (look.image.isNotBlank()) {
                    Text("Oscuridad del fondo", color = Color.Gray, fontSize = 13.sp)
                    Slider(look.dim, { look.updateDim(it) }, valueRange = 0f..0.85f)
                    TextButton({ look.selectPreset(look.preset) }) { Text("Quitar la imagen") }
                }
                Row(
                    Modifier.fillMaxWidth().clickable { look.updateInPlayer(!look.inPlayer) },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Switch(look.inPlayer, { look.updateInPlayer(it) })
                    Text("  Usar la imagen también en el reproductor")
                }
                Text("Colores", color = Color.Gray, fontSize = 13.sp)
                PRESETS.chunked(4).forEachIndexed { r, row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEachIndexed { j, p ->
                            val idx = r * 4 + j
                            val sel = look.image.isBlank() && look.preset == idx
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(
                                    Modifier.size(72.dp).clip(RoundedCornerShape(16.dp))
                                        .background(Brush.verticalGradient(p.second))
                                        .then(if (sel) Modifier.border(3.dp, Color.White, RoundedCornerShape(16.dp)) else Modifier)
                                        .clickable { look.selectPreset(idx) }
                                )
                                Text(p.first, fontSize = 12.sp, color = Color.Gray)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
