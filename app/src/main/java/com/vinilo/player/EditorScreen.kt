package com.vinilo.player

import android.app.Activity
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(50))
            .background(if (selected) Color(0xFF6C4CF1) else Color(0xFF1A1A26))
            .clickable { onClick() }.padding(14.dp, 8.dp)
    ) { Text(text, fontSize = 14.sp) }
}

@Composable
fun EditorScreen(songs: List<Song>, onSaved: () -> Unit, onBack: () -> Unit) {
    var selected by remember { mutableStateOf<Song?>(null) }
    var q by remember { mutableStateOf("") }
    val s = selected
    val shown = remember(q, songs) {
        if (q.isBlank()) songs
        else songs.filter { it.title.contains(q, true) || it.artist.contains(q, true) }
    }
    Column(Modifier.fillMaxSize().background(Color(0xFF0B0B10)).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ if (s != null) selected = null else onBack() }) { Icon(Icons.Filled.ArrowBack, null) }
            Text(if (s == null) "Elige una canción" else "Editar canción", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        if (s == null) {
            OutlinedTextField(
                q, { q = it }, singleLine = true, placeholder = { Text("Buscar canción") },
                leadingIcon = { Icon(Icons.Filled.Search, null) }, shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            )
            LazyColumn(Modifier.weight(1f)) {
                items(shown) { song ->
                    Row(
                        Modifier.fillMaxWidth().clickable { selected = song }.padding(16.dp, 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF22222E))) {
                            AsyncImage(song.art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        }
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                            Text(
                                listOf(song.artist, song.genre, song.date).filter { it.isNotBlank() }.joinToString(" · "),
                                maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.Gray, fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        } else {
            EditForm(s) { onSaved(); selected = null }
        }
    }
}

@Composable
fun EditForm(song: Song, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val today = remember { SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date()) }
    var title by remember { mutableStateOf(song.title) }
    var artist by remember { mutableStateOf(if (song.artist == "Artista desconocido") "" else song.artist) }
    var genre by remember { mutableStateOf(song.genre) }
    var date by remember { mutableStateOf(song.date.ifBlank { today }) }
    var cover by remember { mutableStateOf(song.cover?.toString() ?: "") }
    var inFile by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) saveCover(ctx, song.id, uri)?.let { cover = it }
    }
    val writeReq = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            scope.launch {
                busy = true
                val res = withContext(Dispatchers.IO) {
                    TagWriter.write(ctx, song.uri, title.trim(), artist.trim(), genre.trim(), date.trim(), cover)
                }
                busy = false
                Toast.makeText(ctx, res.getOrElse { "No se pudo escribir: ${it.message}" }, Toast.LENGTH_LONG).show()
                onDone()
            }
        } else {
            Toast.makeText(ctx, "Sin permiso: se guardó solo en Vinilo", Toast.LENGTH_LONG).show()
            onDone()
        }
    }
    val genres = listOf("Romántica", "Salsa", "Cumbia", "Baladas", "Rock", "Pop")

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            Modifier.size(180.dp).align(Alignment.CenterHorizontally).clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF22222E)).clickable { pick.launch("image/*") }
        ) {
            AsyncImage(
                model = if (cover.isNotBlank()) cover else song.art.toString(),
                contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
            )
        }
        FilledTonalButton({ pick.launch("image/*") }, Modifier.align(Alignment.CenterHorizontally)) {
            Icon(Icons.Filled.Image, null)
            Text("  Cambiar imagen")
        }
        OutlinedTextField(
            title, { title = it }, label = { Text("Nombre de la canción") },
            singleLine = true, modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            artist, { artist = it }, label = { Text("Artista") },
            singleLine = true, modifier = Modifier.fillMaxWidth()
        )
        Row { Chip("Scorpions Ian", artist == "Scorpions Ian") { artist = "Scorpions Ian" } }
        Text("Género", color = Color.Gray, fontSize = 13.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            genres.forEach { g -> Chip(g, genre == g) { genre = g } }
        }
        OutlinedTextField(
            genre, { genre = it }, label = { Text("Género (o escribe otro)") },
            singleLine = true, modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            date, { date = it }, label = { Text("Fecha (día/mes/año)") },
            singleLine = true, modifier = Modifier.fillMaxWidth()
        )
        Row(
            Modifier.fillMaxWidth().clickable { inFile = !inFile },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(inFile, { inFile = it })
            Column {
                Text("Guardar también dentro del archivo")
                Text("Así otras apps lo ven. Mejor en MP3.", color = Color.Gray, fontSize = 12.sp)
            }
        }
        Button(
            {
                saveEdit(ctx, song.id, SongEdit(title.trim(), artist.trim(), genre.trim(), date.trim(), cover))
                if (inFile && Build.VERSION.SDK_INT >= 30) {
                    val pi = MediaStore.createWriteRequest(ctx.contentResolver, listOf(song.uri))
                    writeReq.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                } else {
                    if (inFile) Toast.makeText(ctx, "Escribir en el archivo requiere Android 11 o más", Toast.LENGTH_LONG).show()
                    onDone()
                }
            },
            Modifier.fillMaxWidth(), enabled = !busy
        ) { Text(if (busy) "Guardando…" else "Guardar") }
        TextButton({ clearEdit(ctx, song.id); onDone() }, Modifier.align(Alignment.CenterHorizontally)) {
            Text("Quitar cambios de esta canción")
        }
        Spacer(Modifier.height(24.dp))
    }
}
