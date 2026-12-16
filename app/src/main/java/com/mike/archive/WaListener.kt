package com.mike.archive

import android.app.Notification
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
    private val apps = setOf("com.whatsapp", "com.whatsapp.w4b")
    private val deletedRx = Regex("a été supprimé|was deleted", RegexOption.IGNORE_CASE)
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
        if (sbn.packageName !in apps) return
        val n = sbn.notification
        if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return
        val text = n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: return
        if (title == "WhatsApp" || countRx.containsMatchIn(text)) return
        scope.launch {
            val dao = Db.get(this@WaListener).dao()
            val last = dao.lastFrom(title)
            if (deletedRx.containsMatchIn(text)) {
                // WhatsApp remplace le texte par "message supprimé" : on marque le dernier message du contact
                if (last != null) dao.markDeleted(last.id)
                return@launch
            }
            if (last != null && last.text == text && sbn.postTime - last.time < 60_000) return@launch
            dao.insert(Msg(sender = title, text = text, time = sbn.postTime))
        }
    }
}

object Archive {
    fun dir(c: Context, type: String): File =
        File(c.getExternalFilesDir(null), "archive/$type").apply { mkdirs() }
}

class MediaWatcher(private val ctx: Context) {
    private val root = File(Environment.getExternalStorageDirectory(), "Android/media/com.whatsapp/WhatsApp/Media")
    private val types = mapOf(
        "WhatsApp Images" to "photos",
        "WhatsApp Video" to "videos",
        "WhatsApp Voice Notes" to "vocaux",
        "WhatsApp Documents" to "documents"
    )
    private val observers = mutableListOf<FileObserver>()

    fun start() {
        if (!Environment.isExternalStorageManager()) return
        types.forEach { (folder, type) ->
            val base = File(root, folder)
            val subs = base.listFiles { f -> f.isDirectory && f.name != "Sent" }?.toList() ?: emptyList()
            (listOf(base) + subs).filter { it.exists() }.forEach { watch(it, type) }
        }
    }

    private fun watch(dir: File, type: String) {
        val o = object : FileObserver(dir, CLOSE_WRITE or MOVED_TO) {
            override fun onEvent(event: Int, path: String?) {
                val f = File(dir, path ?: return)
                if (f.isFile) runCatching { f.copyTo(File(Archive.dir(ctx, type), f.name), overwrite = true) }
            }
        }
        o.startWatching()
        observers += o
    }

    fun stop() {
        observers.forEach { it.stopWatching() }
        observers.clear()
    }
}
