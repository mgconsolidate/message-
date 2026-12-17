package com.mike.archive

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(val version: String, val url: String)

object Updater {
    /** Dépôt GitHub qui publie les versions (fixe). */
    const val REPO = "mgconsolidate/message-"
    fun repo(c: Context): String = REPO
    fun autoOn(c: Context): Boolean = c.getSharedPreferences("prefs", Context.MODE_PRIVATE).getBoolean("auto_update", true)
    fun localVersion(c: Context): String = c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "0"

    /** null = déjà à jour. Lève une exception si le dépôt ou le réseau est inaccessible. */
    suspend fun check(c: Context): UpdateInfo? = withContext(Dispatchers.IO) {
        val repo = repo(c).trim()
        require(repo.contains("/")) { "Renseigne d’abord le dépôt GitHub (compte/nom)" }
        val conn = URL("https://api.github.com/repos/$repo/releases/latest").openConnection() as HttpURLConnection
        conn.connectTimeout = 8000
        conn.readTimeout = 8000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        try {
            if (conn.responseCode == 404) error("Aucune version publiée (ou dépôt privé)")
            if (conn.responseCode != 200) error("Erreur GitHub ${conn.responseCode}")
            val j = JSONObject(conn.inputStream.bufferedReader().readText())
            val v = j.getString("tag_name").removePrefix("v")
            val assets = j.getJSONArray("assets")
            var url: String? = null
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.getString("name").endsWith(".apk")) url = a.getString("browser_download_url")
            }
            if (url != null && isNewer(v, localVersion(c))) UpdateInfo(v, url) else null
        } finally {
            conn.disconnect()
        }
    }

    fun isNewer(remote: String, local: String): Boolean {
        val r = remote.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val l = local.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(r.size, l.size)) {
            val a = r.getOrElse(i) { 0 }
            val b = l.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    /** Télécharge l'APK puis ouvre l'installateur Android. Retourne un message d'erreur, ou null si OK. */
    suspend fun install(c: Context, info: UpdateInfo): String? = withContext(Dispatchers.IO) {
        try {
            if (Build.VERSION.SDK_INT >= 26 && !c.packageManager.canRequestPackageInstalls()) {
                withContext(Dispatchers.Main) {
                    c.startActivity(
                        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${c.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
                return@withContext "Autorise « Installer des applications inconnues » pour Archive Messages, puis réessaie."
            }
            val f = File(File(c.cacheDir, "update").apply { mkdirs() }, "archive.apk")
            val conn = URL(info.url).openConnection() as HttpURLConnection
            conn.connectTimeout = 15000
            conn.readTimeout = 30000
            conn.inputStream.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
            conn.disconnect()
            val uri = FileProvider.getUriForFile(c, "${c.packageName}.fileprovider", f)
            withContext(Dispatchers.Main) {
                c.startActivity(
                    Intent(Intent.ACTION_VIEW)
                        .setDataAndType(uri, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            null
        } catch (e: Exception) {
            e.message ?: "Téléchargement impossible"
        }
    }
}

@Composable
fun UpdateSection() {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    var info by remember { mutableStateOf<UpdateInfo?>(null) }
    var busy by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    val btn = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(p.card).border(1.dp, p.border, shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Mises à jour", color = p.text, fontWeight = FontWeight.SemiBold)
        Text("Version installée : ${Updater.localVersion(ctx)}", color = p.muted, fontSize = 12.sp)
        var auto by remember { mutableStateOf(Updater.autoOn(ctx)) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Vérification automatique", color = p.text, fontSize = 14.sp)
                Text("Cherche une nouvelle version à chaque ouverture de l’app", color = p.muted, fontSize = 12.sp)
            }
            Switch(
                checked = auto,
                onCheckedChange = {
                    auto = it
                    ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE).edit().putBoolean("auto_update", it).apply()
                },
                colors = SwitchDefaults.colors(checkedTrackColor = p.accent, checkedThumbColor = p.onAccent)
            )
        }
        Button(
            enabled = !busy, colors = btn,
            onClick = {
                scope.launch {
                    busy = true; status = "Recherche en cours…"; info = null
                    try {
                        val r = Updater.check(ctx)
                        info = r
                        status = if (r == null) "Tu as déjà la dernière version." else "Version ${r.version} disponible."
                    } catch (e: Exception) {
                        status = e.message ?: "Impossible de vérifier (réseau ?)"
                    }
                    busy = false
                }
            }
        ) { Text("Rechercher une mise à jour") }
        if (status.isNotEmpty()) Text(status, color = p.text, fontSize = 13.sp)
        info?.let { i ->
            Button(
                enabled = !busy, colors = btn,
                onClick = {
                    scope.launch {
                        busy = true; status = "Téléchargement…"
                        status = Updater.install(ctx, i) ?: "Installation lancée."
                        busy = false
                    }
                }
            ) { Text("Installer la version ${i.version}") }
        }
    }
}

@Composable
fun AutoUpdateDialog() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf<UpdateInfo?>(null) }
    var msg by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        if (Updater.autoOn(ctx)) info = runCatching { Updater.check(ctx) }.getOrNull()
    }
    info?.let { i ->
        AlertDialog(
            onDismissRequest = { info = null },
            title = { Text("Mise à jour disponible") },
            text = { Text("Version ${i.version} (installée : ${Updater.localVersion(ctx)}).\n$msg") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        msg = "Téléchargement…"
                        val err = Updater.install(ctx, i)
                        if (err == null) info = null else msg = err
                    }
                }) { Text("Installer") }
            },
            dismissButton = { TextButton(onClick = { info = null }) { Text("Plus tard") } }
        )
    }
}
