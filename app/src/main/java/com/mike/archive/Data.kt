package com.mike.archive

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "messages")
data class Msg(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sender: String,
    val text: String,
    val time: Long,
    val deleted: Boolean = false
)

@Dao
interface MsgDao {
    @Insert suspend fun insert(m: Msg)
    @Query("SELECT * FROM messages ORDER BY time DESC") fun all(): Flow<List<Msg>>
    @Query("SELECT * FROM messages WHERE sender = :s ORDER BY time ASC") fun chat(s: String): Flow<List<Msg>>
    @Query("SELECT * FROM messages WHERE sender = :s ORDER BY time DESC LIMIT 1") suspend fun lastFrom(s: String): Msg?
    @Query("UPDATE messages SET deleted = 1 WHERE id = :id") suspend fun markDeleted(id: Long)
    @Query("DELETE FROM messages WHERE time < :t") suspend fun purge(t: Long)
    @Query("DELETE FROM messages WHERE sender = :s") suspend fun deleteChat(s: String)
    @Query("DELETE FROM messages WHERE id = :id") suspend fun deleteMsg(id: Long)
}

@Database(entities = [Msg::class], version = 1, exportSchema = false)
abstract class Db : RoomDatabase() {
    abstract fun dao(): MsgDao

    companion object {
        @Volatile private var inst: Db? = null
        fun get(c: Context): Db = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(c.applicationContext, Db::class.java, "archive.db").build().also { inst = it }
        }
    }
}
