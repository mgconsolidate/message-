package com.mike.archive

import android.Manifest
import android.app.Notification
import android.content.pm.PackageManager
import android.os.Build
import android.content.Context
import android.os.Environment
import android.os.FileObserver
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.*
import java.io.File

class WaListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var watcher: MediaWatcher? = null
    private val apps = mapOf(
        "com.whatsapp" to "whatsapp",
        "com.whatsapp.w4b" to "business",
        "com.facebook.orca" to "facebook",   // Messenger
        "com.facebook.mlite" to "facebook"   // Messenger Lite
    )
    private val skipTitles = setOf("WhatsApp", "WhatsApp Business", "Messenger", "Facebook")
    private val deletedRx = Regex("a été supprimé|was deleted|unsent a message|a annulé l.envoi|removed a message", RegexOption.IGNORE_CASE)
    private val countRx = Regex("^\\d+ (nouveaux? messages?|new messages?)", RegexOption.IGNORE_CASE)

    override fun onListenerConnected() {
        watcher = MediaWatcher(this).also { it.start() }
        scope.launch {
            Db.get(this@WaListener).dao().purge(System.currentTimeMillis() - 30L * 24 * 3600 * 1000)
        }
    }

    override fun onListenerDisconnected() { watcher?.stop() }

    override fun onDestroy() {
        watcher?.stop()
        scope.cancel()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val app = apps[sbn.packageName] ?: return
        val n = sbn.notification
        if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0 || (n.flags and Notification.FLAG_ONGOING_EVENT) != 0) return
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return
        val text = n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: return
        if (title in skipTitles || countRx.containsMatchIn(text)) return
        scope.launch {
            val dao = Db.get(this@WaListener).dao()
            val last = dao.lastFrom(app, title)
            if (deletedRx.containsMatchIn(text)) {
                // Le texte est remplacé par "message supprimé" : on marque le dernier message du contact
                if (last != null) dao.markDeleted(last.id)
                return@launch
            }
            if (last != null && last.text == text && sbn.postTime - last.time < 60_000) return@launch
            dao.insert(Msg(sender = title, text = text, time = sbn.postTime, app = app))
            Matcher.link(this@WaListener)
        }
    }
}

object Archive {
    fun hasFileAccess(c: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else c.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    fun dir(c: Context, type: String): File =
        File(c.getExternalFilesDir(null), "archive/$type").apply { mkdirs() }
}

class MediaWatcher(private val ctx: Context) {
    private val roots = listOf("Android/media/com.whatsapp/WhatsApp/Media", "WhatsApp/Media")
        .map { File(Environment.getExternalStorageDirectory(), it) }
    private val types = mapOf(
        "WhatsApp Images" to "photos",
        "WhatsApp Video" to "videos",
        "WhatsApp Voice Notes" to "vocaux",
        "WhatsApp Documents" to "documents"
    )
    private val observers = mutableListOf<FileObserver>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun start() {
        if (!Archive.hasFileAccess(ctx)) return
        roots.forEach { root -> types.forEach { (folder, type) ->
            val base = File(root, folder)
            val subs = base.listFiles { f -> f.isDirectory && f.name != "Sent" }?.toList() ?: emptyList()
            (listOf(base) + subs).filter { it.exists() }.forEach { watch(it, type) }
        } }
    }

    private fun watch(dir: File, type: String) {
        val o = object : FileObserver(dir.path, CLOSE_WRITE or MOVED_TO) {
            override fun onEvent(event: Int, path: String?) {
                val f = File(dir, path ?: return)
                if (f.isFile) {
                    val ok = runCatching { f.copyTo(File(Archive.dir(ctx, type), f.name), overwrite = true) }.isSuccess
                    if (ok) scope.launch { Matcher.link(ctx) }
                }
            }
        }
        o.startWatching()
        observers += o
    }

    fun stop() {
        observers.forEach { it.stopWatching() }
        observers.clear()
        scope.cancel()
    }
}
