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
import kotlinx.coroutines.flow.Flow

object Status {
    const val PENDING = "PENDING"
    const val SYNCED = "SYNCED"
    const val ERROR_AUTH = "ERROR_AUTH"
    const val ERROR = "ERROR"
}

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

    @Query("SELECT COUNT(*) FROM entries WHERE status = 'PENDING'")
    fun pendingCount(): Flow<Int>

    @Query("SELECT COALESCE(SUM(amount), 0) FROM entries WHERE direction = 'debit' AND receivedAt >= :since AND (serverStatus IS NULL OR serverStatus = 'added' OR serverStatus = 'duplicate')")
    fun spendSince(since: Long): Flow<Double>

    @Query("UPDATE entries SET status = 'PENDING' WHERE status = 'ERROR_AUTH'")
    suspend fun retryAuthErrors()

    @Query("DELETE FROM entries")
    suspend fun clear()
}

@Database(entities = [Entry::class], version = 1, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun entries(): EntryDao

    companion object {
        @Volatile private var inst: AppDb? = null
        fun get(ctx: Context): AppDb = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(ctx.applicationContext, AppDb::class.java, "money-inbox.db").build().also { inst = it }
        }
    }
}
