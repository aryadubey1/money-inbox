package tech.aryadubey.moneyinbox.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

object Status {
    const val PENDING = "PENDING"
    const val SENDING = "SENDING"
    const val SYNCED = "SYNCED"
    const val ERROR_AUTH = "ERROR_AUTH"
    const val ERROR = "ERROR"
}

/** A bank SMS or notification that passed the filter. */
@Entity(tableName = "entries")
data class Entry(
    @PrimaryKey val id: String,
    val sender: String,
    val body: String,
    val receivedAt: Long,
    val status: String = Status.PENDING,
    val amount: Double? = null,
    val direction: String? = null,
    val merchant: String? = null,
    val category: String? = null,
    val account: String? = null,
    val txnId: Long? = null,
    val serverStatus: String? = null,
    /** "sms" or "notif" (v2). */
    val channel: String = "sms",
)

/** Cash entries and category edits wait here until the server takes them. Retries are safe (ids are stable). */
@Entity(tableName = "outbox")
data class OutboxItem(
    @PrimaryKey val id: String,
    /** "cash" or "category" */
    val kind: String,
    /** e.g. "/v1/cash" or "/v1/txns/123" */
    val path: String,
    val payload: String,
    val createdAt: Long,
    val status: String = Status.PENDING,
    val amount: Double? = null,
    val direction: String? = null,
    val category: String? = null,
    val note: String? = null,
    /** For category edits: the server txn id. */
    val target: String? = null,
)

@Dao
interface EntryDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(e: Entry): Long

    @Update
    suspend fun update(e: Entry)

    @Query("SELECT * FROM entries ORDER BY receivedAt DESC LIMIT 200")
    fun recent(): Flow<List<Entry>>

    @Query("SELECT * FROM entries WHERE status = 'PENDING' ORDER BY receivedAt")
    suspend fun pending(): List<Entry>

    @Query("SELECT * FROM entries WHERE status != 'SYNCED' ORDER BY receivedAt DESC")
    fun unsent(): Flow<List<Entry>>

    @Query("SELECT COUNT(*) FROM entries WHERE status = 'PENDING'")
    fun pendingCount(): Flow<Int>

    @Query("UPDATE entries SET status = 'PENDING' WHERE status = 'ERROR_AUTH'")
    suspend fun retryAuthErrors()

    @Query("DELETE FROM entries")
    suspend fun clear()
}

@Dao
interface OutboxDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(o: OutboxItem): Long

    @Query("SELECT * FROM outbox WHERE status = 'PENDING' ORDER BY createdAt")
    suspend fun pending(): List<OutboxItem>

    @Query("SELECT * FROM outbox ORDER BY createdAt DESC")
    fun all(): Flow<List<OutboxItem>>

    /** Claim an item before sending, so Undo can't delete something already on its way. */
    @Query("UPDATE outbox SET status = 'SENDING' WHERE id = :id AND status = 'PENDING'")
    suspend fun claim(id: String): Int

    @Query("UPDATE outbox SET status = :status WHERE id = :id")
    suspend fun setStatus(id: String, status: String)

    /** A send that was cut off goes back to the queue (the server dedupes on id). */
    @Query("UPDATE outbox SET status = 'PENDING' WHERE status IN ('SENDING', 'ERROR_AUTH')")
    suspend fun requeue()

    @Query("DELETE FROM outbox WHERE id = :id")
    suspend fun delete(id: String)

    /** Undo: only while still unsent. Returns 1 if removed. */
    @Query("DELETE FROM outbox WHERE id = :id AND status = 'PENDING'")
    suspend fun undo(id: String): Int

    @Query("DELETE FROM outbox WHERE status != 'PENDING' AND status != 'SENDING'")
    suspend fun clearDone()
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `entries` ADD COLUMN `channel` TEXT NOT NULL DEFAULT 'sms'")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `outbox` (`id` TEXT NOT NULL, `kind` TEXT NOT NULL, `path` TEXT NOT NULL, " +
                "`payload` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `status` TEXT NOT NULL, `amount` REAL, " +
                "`direction` TEXT, `category` TEXT, `note` TEXT, `target` TEXT, PRIMARY KEY(`id`))",
        )
    }
}

@Database(entities = [Entry::class, OutboxItem::class], version = 2, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun entries(): EntryDao
    abstract fun outbox(): OutboxDao

    companion object {
        const val NAME = "money-inbox.db"
        @Volatile private var inst: AppDb? = null
        fun get(ctx: Context): AppDb = inst ?: synchronized(this) {
            inst ?: build(ctx, NAME).also { inst = it }
        }

        fun build(ctx: Context, name: String): AppDb =
            Room.databaseBuilder(ctx.applicationContext, AppDb::class.java, name)
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
