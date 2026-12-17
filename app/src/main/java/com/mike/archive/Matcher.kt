package com.mike.archive

import android.content.Context
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.abs

/**
 * WhatsApp ne dit pas de qui vient un fichier. On relie donc chaque fichier copié au message
 * « Photo / Vidéo / Message vocal » du contact reçu au même moment (à quelques secondes près).
 */
object Matcher {
    private val lock = Mutex()
    private const val WINDOW_MS = 120_000L

    /** Type de média annoncé par une notification, ou null si c'est un message texte normal. */
    fun kindOf(text: String): String? {
        val body = text.substringAfterLast(": ")
        val core = body.lowercase().replace(Regex("[^\\p{L}\\s]"), " ").replace(Regex("\\s+"), " ").trim()
        return when {
            core.startsWith("message vocal") || core.startsWith("voice message") ||
                core.startsWith("message audio") || core == "audio" -> "vocaux"
            core == "photo" || core == "image" || core == "photos" || core == "images" -> "photos"
            core == "vidéo" || core == "video" || core == "vidéos" || core == "videos" || core == "gif" -> "videos"
            core == "document" || core == "documents" -> "documents"
            else -> null
        }
    }

    suspend fun link(ctx: Context) {
        lock.withLock {
            val dao = Db.get(ctx).dao()
            val pend = dao.pending(System.currentTimeMillis() - 30 * 60_000L).filter { kindOf(it.text) != null }
            if (pend.isEmpty()) return@withLock
            val used = dao.usedMedia().toHashSet()
            for (m in pend) {
                val kind = kindOf(m.text) ?: continue
                val f = Archive.dir(ctx, kind).listFiles()
                    ?.filter { it.path !in used && abs(it.lastModified() - m.time) <= WINDOW_MS }
                    ?.minByOrNull { abs(it.lastModified() - m.time) }
                    ?: continue
                dao.setMedia(m.id, f.path)
                used.add(f.path)
            }
        }
    }
}
