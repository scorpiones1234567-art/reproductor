package com.vinilo.player

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap

data class AppEntry(val pkg: String, val label: String)

private const val PREFS = "vinilo_prefs"
private const val KEY = "linked_apps"

fun loadPinned(ctx: Context): List<String> =
    (ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "") ?: "")
        .split("|").filter { it.isNotBlank() }

fun savePinned(ctx: Context, list: List<String>) {
    ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        .putString(KEY, list.joinToString("|")).apply()
}

fun installedApps(ctx: Context): List<AppEntry> {
    val pm = ctx.packageManager
    val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(i, 0)
        .map { AppEntry(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
        .filter { it.pkg != ctx.packageName }
        .distinctBy { it.pkg }
        .sortedBy { it.label.lowercase() }
}

fun launchApp(ctx: Context, pkg: String) {
    val i = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return
    ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@Composable
fun AppIcon(pkg: String, size: Dp) {
    val ctx = LocalContext.current
    val bmp = remember(pkg) {
        runCatching { ctx.packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap() }.getOrNull()
    }
    if (bmp != null) Image(bmp, null, Modifier.size(size).clip(RoundedCornerShape(8.dp)))
}

@Composable
fun AppsBar() {
    val ctx = LocalContext.current
    var pinned by remember { mutableStateOf(loadPinned(ctx)) }
    var picking by remember { mutableStateOf(false) }

    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(16.dp, 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        pinned.forEach { pkg ->
            val label = remember(pkg) {
                runCatching {
                    ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString()
                }.getOrNull()
            }
            if (label != null) {
                Row(
                    Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xFF1A1A26))
                        .clickable { launchApp(ctx, pkg) }.padding(10.dp, 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppIcon(pkg, 28.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(label, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        FilledTonalButton({ picking = true }) {
            Icon(Icons.Filled.Add, null)
            if (pinned.isEmpty()) Text(" Enlazar apps")
        }
    }

    if (picking) {
        val all = remember { installedApps(ctx) }
        AlertDialog(
            onDismissRequest = { picking = false },
            confirmButton = { TextButton({ picking = false }) { Text("Listo") } },
            title = { Text("Elige tus apps") },
            text = {
                LazyColumn {
                    items(all) { a ->
                        val on = a.pkg in pinned
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                pinned = if (on) pinned - a.pkg else pinned + a.pkg
                                savePinned(ctx, pinned)
                            }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIcon(a.pkg, 36.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(a.label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Checkbox(on, null)
                        }
                    }
                }
            }
        )
    }
}
