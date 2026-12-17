package com.mike.archive

import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import android.view.WindowManager
import androidx.compose.ui.graphics.toArgb
import android.widget.Toast
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import coil.compose.AsyncImage
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : FragmentActivity() {
    private val prefs by lazy { getSharedPreferences("prefs", MODE_PRIVATE) }
    private var lockOn by mutableStateOf(false)
    private var locked by mutableStateOf(false)
    private var stoppedAt = 0L
    private var look by mutableStateOf(DefaultLook)
    private val authTypes = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        look = Look(
            Color(prefs.getInt("look_accent", DefaultLook.accent.toArgb())),
            Color(prefs.getInt("look_header", DefaultLook.header.toArgb()))
        )
        lockOn = prefs.getBoolean("lock", false)
        locked = lockOn
        applySecure()
        setContent {
            var mode by remember {
                mutableStateOf(runCatching { ThemeMode.valueOf(prefs.getString("theme", "SYSTEM")!!) }.getOrDefault(ThemeMode.SYSTEM))
            }
            val dark = when (mode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            val setMode: (ThemeMode) -> Unit = { mode = it; prefs.edit().putString("theme", it.name).apply() }
            val pal = makePal(dark, look)
            val setLook: (Look) -> Unit = {
                look = it
                prefs.edit().putInt("look_accent", it.accent.toArgb()).putInt("look_header", it.header.toArgb()).apply()
            }
            CompositionLocalProvider(LocalPal provides pal) {
                AppTheme(pal, dark) {
                    AppRoot(
                        mode, setMode,
                        locked = locked,
                        onUnlock = { authenticate(false) { locked = false; stoppedAt = 0 } },
                        lockOn = lockOn,
                        onToggleLock = { on -> authenticate(true) { prefs.edit().putBoolean("lock", on).apply(); lockOn = on; applySecure() } },
                        look = look, setLook = setLook
                    )
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        stoppedAt = System.currentTimeMillis()
    }

    override fun onStart() {
        super.onStart()
        // Reverrouille si l'app est restée plus de 10 s en arrière-plan
        if (lockOn && stoppedAt > 0 && System.currentTimeMillis() - stoppedAt > 10_000) locked = true
    }

    private fun applySecure() {
        if (lockOn) window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    /** strict = true : changement du réglage (refusé si le téléphone n'a aucun verrouillage d'écran). */
    private fun authenticate(strict: Boolean, onOk: () -> Unit) {
        if (BiometricManager.from(this).canAuthenticate(authTypes) != BiometricManager.BIOMETRIC_SUCCESS) {
            if (strict) Toast.makeText(this, "Active d’abord un verrouillage d’écran (code, schéma ou empreinte) dans les réglages du téléphone", Toast.LENGTH_LONG).show()
            else onOk()
            return
        }
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Archive Messages")
            .setSubtitle("Confirme que c’est bien toi")
            .setAllowedAuthenticators(authTypes)
            .build()
        BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { onOk() }
        }).authenticate(info)
    }
}

fun fmt(t: Long): String = SimpleDateFormat("HH:mm dd/MM", Locale.getDefault()).format(Date(t))

@Composable
fun AppRoot(
    mode: ThemeMode, setMode: (ThemeMode) -> Unit,
    locked: Boolean, onUnlock: () -> Unit,
    lockOn: Boolean, onToggleLock: (Boolean) -> Unit,
    look: Look, setLook: (Look) -> Unit
) {
    val p = LocalPal.current
    var tab by remember { mutableIntStateOf(0) }
    var chat by remember { mutableStateOf<ChatKey?>(null) }
    var splash by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(3000); splash = false }
    BackHandler(enabled = chat != null) { chat = null }
    val labels = listOf("Messages", "Médias", "Réglages")
    val c = chat
    if (!splash && !locked) AutoUpdateDialog()
    if (splash) Splash() else if (locked) LockScreen(onUnlock) else Column(Modifier.fillMaxSize().background(p.header).statusBarsPadding()) {
        Header(
            title = c?.sender ?: if (tab == 0) "Messages captés" else labels[tab],
            sub = "Tout reste sur ce téléphone",
            mode = mode, setMode = setMode,
            back = if (c != null) ({ chat = null }) else null
        )
        Box(Modifier.weight(1f).fillMaxWidth().background(p.bg)) {
            when {
                c != null -> ChatScreen(c)
                tab == 0 -> MessagesTab { chat = it }
                tab == 1 -> MediaTab()
                else -> SettingsTab(mode, setMode, lockOn, onToggleLock, look, setLook)
            }
        }
        Row(Modifier.fillMaxWidth().background(p.card).navigationBarsPadding().height(64.dp)) {
            labels.forEachIndexed { i, t ->
                Box(Modifier.weight(1f).fillMaxHeight().clickable { tab = i; chat = null }, contentAlignment = Alignment.Center) {
                    Text(t, color = if (i == tab && c == null) p.accent else p.muted, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
fun Header(title: String, sub: String, mode: ThemeMode, setMode: (ThemeMode) -> Unit, back: (() -> Unit)?) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().background(p.header).padding(20.dp, 12.dp, 20.dp, 16.dp), verticalAlignment = Alignment.CenterVertically) {
        if (back != null) Text("‹", color = p.onHeader, fontSize = 30.sp, modifier = Modifier.clickable { back() }.padding(end = 12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = p.onHeader, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(sub, color = p.onHeader.copy(alpha = 0.75f), fontSize = 13.sp)
        }
        // Bouton de thème : Système -> Clair -> Sombre
        val next = ThemeMode.values()[(mode.ordinal + 1) % ThemeMode.values().size]
        OutlinedButton(onClick = { setMode(next) }) { Text("Thème : ${mode.label}", color = p.onHeader, fontSize = 12.sp) }
    }
}

@Composable
fun Chip(t: String, on: Boolean, click: () -> Unit) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(20.dp)
    Text(
        t, color = if (on) p.bg else p.text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
        modifier = Modifier.clip(shape).background(if (on) p.text else p.card).border(1.dp, p.border, shape)
            .clickable { click() }.padding(14.dp, 8.dp)
    )
}

@Composable
fun Tag(t: String) {
    val p = LocalPal.current
    Text(t, color = p.delText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 6.dp).clip(RoundedCornerShape(6.dp)).background(p.delBg).padding(8.dp, 2.dp))
}

data class ChatKey(val app: String, val sender: String)

fun netLabel(app: String) = when (app) {
    "business" -> "WhatsApp Business"
    "facebook" -> "Facebook"
    else -> "WhatsApp"
}

@Composable
fun MessagesTab(onOpen: (ChatKey) -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var toDelete by remember { mutableStateOf<ChatKey?>(null) }
    val flow = remember { Db.get(ctx).dao().all() }
    val all by flow.collectAsState(emptyList())
    var q by remember { mutableStateOf("") }
    var net by remember { mutableStateOf<String?>(null) }
    var onlyDel by remember { mutableStateOf(false) }
    val groups = all.filter { net == null || it.app == net }.groupBy { ChatKey(it.app, it.sender) }.values.filter { g ->
        (!onlyDel || g.any { it.deleted }) &&
            (q.isBlank() || g[0].sender.contains(q, true) || g.any { it.text.contains(q, true) })
    }
    Column {
        OutlinedTextField(
            value = q, onValueChange = { q = it }, singleLine = true,
            placeholder = { Text("Rechercher un contact ou un mot") },
            colors = fieldColors(p),
            modifier = Modifier.fillMaxWidth().padding(20.dp, 16.dp, 20.dp, 8.dp)
        )
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Tous (${all.size})", net == null) { net = null }
            listOf("whatsapp", "business", "facebook").forEach { a ->
                Chip("${netLabel(a)} (${all.count { it.app == a }})", net == a) { net = a }
            }
            Chip("Supprimés", onlyDel) { onlyDel = !onlyDel }
        }
        Text("Appui long sur une discussion pour la supprimer", color = p.muted, fontSize = 12.sp, modifier = Modifier.padding(20.dp, 8.dp))
        LazyColumn { items(groups) { g -> ConvRow(g, onOpen) { toDelete = it } } }
    }
    toDelete?.let { k ->
        Confirm(
            "Supprimer la discussion avec ${k.sender} (${netLabel(k.app)}) ? Les copies seront effacées de l’app, pas de l’application d’origine.",
            {
                scope.launch {
                    val d = Db.get(ctx).dao()
                    d.mediaOf(k.app, k.sender).forEach { File(it).delete() }
                    d.deleteChat(k.app, k.sender)
                }
                toDelete = null
            },
            { toDelete = null }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ConvRow(g: List<Msg>, onOpen: (ChatKey) -> Unit, onLong: (ChatKey) -> Unit) {
    val p = LocalPal.current
    val last = g[0]
    val key = ChatKey(last.app, last.sender)
    Row(
        Modifier.fillMaxWidth().combinedClickable(onLongClick = { onLong(key) }) { onOpen(key) }.padding(20.dp, 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(p.border), contentAlignment = Alignment.Center) {
            Text(last.sender.take(1).uppercase(), color = p.text, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row {
                Text(last.sender, color = p.text, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
                Text(fmt(last.time), color = p.muted, fontSize = 12.sp)
            }
            Text(netLabel(last.app), color = p.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Text(last.text, color = p.muted, fontSize = 13.sp, maxLines = 1)
            if (g.any { it.deleted }) Tag("Supprimé")
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatScreen(key: ChatKey) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val flow = remember(key) { Db.get(ctx).dao().chat(key.app, key.sender) }
    val msgs by flow.collectAsState(emptyList())
    val scope = rememberCoroutineScope()
    var del by remember { mutableStateOf<Msg?>(null) }
    var viewing by remember { mutableStateOf<File?>(null) }
    var delFile by remember { mutableStateOf<File?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(msgs) { m ->
            val d = m.deleted
            val file = m.media?.let { File(it) }?.takeIf { it.exists() }
            val kind = file?.parentFile?.name
            val shape = RoundedCornerShape(16.dp)
            Column(Modifier.widthIn(max = 280.dp).clip(shape).background(if (d) p.delBg else p.card).border(1.dp, p.border, shape).combinedClickable(onLongClick = { del = m }) { }.padding(12.dp, 10.dp)) {
                when {
                    file != null && kind == "photos" -> AsyncImage(
                        model = file, contentDescription = "Photo reçue", contentScale = ContentScale.Crop,
                        modifier = Modifier.width(220.dp).heightIn(max = 280.dp).clip(RoundedCornerShape(10.dp)).clickable { viewing = file }
                    )
                    file != null && kind == "videos" -> Box(
                        Modifier.width(220.dp).height(140.dp).clip(RoundedCornerShape(10.dp)).background(p.border).clickable { viewing = file },
                        contentAlignment = Alignment.Center
                    ) { Text("▶  Vidéo", color = p.text, fontWeight = FontWeight.SemiBold) }
                    file != null && kind == "vocaux" -> AudioBubble(file)
                    file != null -> Text("Document : ${file.name}", color = p.text, fontSize = 14.sp)
                    else -> Text(m.text, color = if (d) p.delText else p.text, fontSize = 14.sp)
                }
                Text(
                    if (d) "Supprimé par l’expéditeur · ${fmt(m.time)}" else fmt(m.time),
                    color = if (d) p.delText else p.muted, fontSize = 11.sp,
                    fontWeight = if (d) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
    viewing?.let { f -> Viewer(f, f.parentFile?.name ?: "photos", { delFile = f }) { viewing = null } }
    delFile?.let { f -> Confirm("Supprimer ce fichier ?", { f.delete(); delFile = null; viewing = null }, { delFile = null }) }
    del?.let { m ->
        Confirm(
            "Supprimer ce message de l’app ?",
            { scope.launch { m.media?.let { File(it).delete() }; Db.get(ctx).dao().deleteMsg(m.id) }; del = null },
            { del = null }
        )
    }
}

@Composable
fun AudioBubble(f: File) {
    val p = LocalPal.current
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    DisposableEffect(Unit) { onDispose { player?.release() } }
    Row(
        Modifier.clickable {
            val wasPlaying = player != null
            player?.release(); player = null
            if (!wasPlaying) {
                player = runCatching {
                    MediaPlayer().apply {
                        setDataSource(f.path); prepare(); start()
                        setOnCompletionListener { mp -> mp.release(); player = null }
                    }
                }.getOrNull()
            }
        },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(if (player != null) "■" else "▶", color = p.accent, fontSize = 22.sp, modifier = Modifier.width(32.dp))
        Text("Message vocal", color = p.text, fontSize = 14.sp)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaTab() {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val types = listOf("photos" to "Photos", "videos" to "Vidéos", "vocaux" to "Vocaux", "documents" to "Documents")
    var type by remember { mutableStateOf("photos") }
    var open by remember { mutableStateOf<File?>(null) }
    var toDel by remember { mutableStateOf<File?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    val files = remember(type, open, tick) {
        Archive.dir(ctx, type).listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()
    }
    Column {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(20.dp, 16.dp, 20.dp, 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            types.forEach { (k, l) -> Chip(l, k == type) { type = k } }
        }
        if (files.isEmpty()) {
            Text("Aucun fichier pour l’instant.", color = p.muted, modifier = Modifier.padding(20.dp))
        } else if (type == "photos" || type == "videos") {
            LazyVerticalGrid(
                GridCells.Fixed(3), contentPadding = PaddingValues(20.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                gridItems(files) { f ->
                    Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(p.card).combinedClickable(onLongClick = { toDel = f }) { open = f }, contentAlignment = Alignment.Center) {
                        if (type == "photos") AsyncImage(model = f, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        else Text("▶", color = p.accent, fontSize = 28.sp)
                    }
                }
            }
        } else {
            LazyColumn { items(files) { f -> FileRow(f, type == "vocaux") { toDel = f } } }
        }
    }
    open?.let { f -> Viewer(f, type, { toDel = f }) { open = null } }
    toDel?.let { f ->
        Confirm("Supprimer ${f.name} ?", { f.delete(); toDel = null; open = null; tick++ }, { toDel = null })
    }
}

@Composable
fun Viewer(f: File, type: String, onDelete: () -> Unit, close: () -> Unit) {
    Dialog(onDismissRequest = close) {
        Box(Modifier.fillMaxWidth().heightIn(max = 600.dp).clip(RoundedCornerShape(16.dp)).background(Color.Black)) {
            if (type == "photos") {
                AsyncImage(model = f, contentDescription = null, modifier = Modifier.fillMaxWidth(), contentScale = ContentScale.Fit)
            } else {
                AndroidView(
                    factory = { c ->
                        VideoView(c).apply {
                            setVideoPath(f.path)
                            setMediaController(MediaController(c).also { it.setAnchorView(this) })
                            start()
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(320.dp)
                )
            }
            TextButton(onClick = onDelete, modifier = Modifier.align(Alignment.TopEnd).background(Color(0x99000000))) {
                Text("Supprimer", color = Color.White)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileRow(f: File, audio: Boolean, onLong: () -> Unit) {
    val p = LocalPal.current
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    DisposableEffect(Unit) { onDispose { player?.release() } }
    Row(
        Modifier.fillMaxWidth().combinedClickable(onLongClick = onLong) {
            if (audio) {
                val wasPlaying = player != null
                player?.release(); player = null
                if (!wasPlaying) {
                    player = MediaPlayer().apply {
                        setDataSource(f.path); prepare(); start()
                        setOnCompletionListener { mp -> mp.release(); player = null }
                    }
                }
            }
        }.padding(20.dp, 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(if (audio) (if (player != null) "■" else "▶") else "•", color = p.accent, fontSize = 20.sp, modifier = Modifier.width(32.dp))
        Column {
            Text(f.name, color = p.text, fontSize = 14.sp, maxLines = 1)
            Text(fmt(f.lastModified()), color = p.muted, fontSize = 12.sp)
        }
    }
}

@Composable
fun SettingsTab(mode: ThemeMode, setMode: (ThemeMode) -> Unit, lockOn: Boolean, onToggleLock: (Boolean) -> Unit, look: Look, setLook: (Look) -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    val notif = remember(tick) { NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName) }
    val files = remember(tick) { Archive.hasFileAccess(ctx) }
    val battery = remember(tick) { ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName) }
    val uri = Uri.parse("package:${ctx.packageName}")
    Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Perm("Accès aux notifications", "Pour capter les messages texte", notif) {
            ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        Perm("Accès aux fichiers", "Pour copier photos, vidéos et vocaux", files) {
            val i = if (Build.VERSION.SDK_INT >= 30) Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, uri)
            else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri)
            ctx.startActivity(i)
        }
        Perm("Batterie", "Empêche Android d’arrêter l’app", battery) {
            ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, uri))
        }
        LockCard(lockOn, onToggleLock)
        UpdateSection()
        val shape = RoundedCornerShape(14.dp)
        Column(Modifier.fillMaxWidth().clip(shape).background(p.card).border(1.dp, p.border, shape).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Thème", color = p.text, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.values().forEach { m -> Chip(m.label, m == mode) { setMode(m) } }
            }
        }
        ColorCard(look, setLook)
        Text(
            "Archive Messages · créé par MIKE MG", color = p.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp)
        )
    }
}

@Composable
fun Perm(t: String, s: String, ok: Boolean, act: () -> Unit) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(14.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(p.card).border(1.dp, p.border, shape).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(t, color = p.text, fontWeight = FontWeight.SemiBold)
            Text(s, color = p.muted, fontSize = 12.sp)
        }
        if (ok) Text("Activé", color = p.accent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        else Button(onClick = act, colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent)) { Text("Activer") }
    }
}

@Composable
fun Confirm(msg: String, ok: () -> Unit, cancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = cancel,
        title = { Text("Supprimer ?") },
        text = { Text(msg) },
        confirmButton = { TextButton(onClick = ok) { Text("Supprimer") } },
        dismissButton = { TextButton(onClick = cancel) { Text("Annuler") } }
    )
}

@Composable
fun Splash() {
    val p = LocalPal.current
    var go by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { go = true }
    val scale by animateFloatAsState(if (go) 1f else 0.5f, tween(1000, easing = FastOutSlowInEasing), label = "scale")
    val a1 by animateFloatAsState(if (go) 1f else 0f, tween(900), label = "a1")
    val a2 by animateFloatAsState(if (go) 1f else 0f, tween(800, delayMillis = 1100), label = "a2")
    Box(Modifier.fillMaxSize().background(p.header), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painterResource(R.drawable.ic_launcher_foreground), contentDescription = null,
                modifier = Modifier.size(180.dp).graphicsLayer { scaleX = scale; scaleY = scale; alpha = a1 }
            )
            Text("Archive Messages", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.alpha(a2))
        }
        Text(
            "MIKE MG", color = p.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 32.dp).alpha(a2)
        )
    }
}
