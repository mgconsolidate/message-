package com.mike.archive

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "messages")
data class Msg(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sender: String,
    val text: String,
    val time: Long,
    val deleted: Boolean = false,
    val app: String = "whatsapp" // whatsapp | business | facebook
)

@Dao
interface MsgDao {
    @Insert suspend fun insert(m: Msg)
    @Query("SELECT * FROM messages ORDER BY time DESC") fun all(): Flow<List<Msg>>
    @Query("SELECT * FROM messages WHERE app = :app AND sender = :s ORDER BY time ASC") fun chat(app: String, s: String): Flow<List<Msg>>
    @Query("SELECT * FROM messages WHERE app = :app AND sender = :s ORDER BY time DESC LIMIT 1") suspend fun lastFrom(app: String, s: String): Msg?
    @Query("UPDATE messages SET deleted = 1 WHERE id = :id") suspend fun markDeleted(id: Long)
    @Query("DELETE FROM messages WHERE time < :t") suspend fun purge(t: Long)
    @Query("DELETE FROM messages WHERE app = :app AND sender = :s") suspend fun deleteChat(app: String, s: String)
    @Query("DELETE FROM messages WHERE id = :id") suspend fun deleteMsg(id: Long)
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Les anciens messages restent classés dans WhatsApp
        db.execSQL("ALTER TABLE messages ADD COLUMN app TEXT NOT NULL DEFAULT 'whatsapp'")
    }
}

@Database(entities = [Msg::class], version = 2, exportSchema = false)
abstract class Db : RoomDatabase() {
    abstract fun dao(): MsgDao

    companion object {
        @Volatile private var inst: Db? = null
        fun get(c: Context): Db = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(c.applicationContext, Db::class.java, "archive.db")
                .addMigrations(MIGRATION_1_2).build().also { inst = it }
        }
    }
}
