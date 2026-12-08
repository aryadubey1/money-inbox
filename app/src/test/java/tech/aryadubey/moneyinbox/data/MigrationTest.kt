package tech.aryadubey.moneyinbox.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** v0.1 users have data in a version-1 database; the upgrade must keep every row. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MigrationTest {
    @Test fun v1RowsSurviveUpgrade() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val name = "migration-test.db"
        ctx.deleteDatabase(name)
        // Exactly the table Room 2.6 created for v0.1.
        SQLiteDatabase.openOrCreateDatabase(ctx.getDatabasePath(name).apply { parentFile?.mkdirs() }, null).use { db ->
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `entries` (`id` TEXT NOT NULL, `sender` TEXT NOT NULL, `body` TEXT NOT NULL, " +
                    "`receivedAt` INTEGER NOT NULL, `status` TEXT NOT NULL, `amount` REAL, `direction` TEXT, `merchant` TEXT, " +
                    "`category` TEXT, `account` TEXT, `txnId` INTEGER, `serverStatus` TEXT, PRIMARY KEY(`id`))",
            )
            db.insert("entries", null, ContentValues().apply {
                put("id", "abc"); put("sender", "VM-KOTAKB"); put("body", "Sent Rs.250.00 from Kotak Bank AC X1234")
                put("receivedAt", 1_764_560_000_000L); put("status", "SYNCED"); put("amount", 250.0); put("direction", "debit")
            })
            db.version = 1
        }

        val room = AppDb.build(ctx, name)
        val rows = room.entries().recent().first()
        assertEquals(1, rows.size)
        assertEquals("abc", rows[0].id)
        assertEquals("sms", rows[0].channel)
        assertEquals(250.0, rows[0].amount!!, 0.001)

        // The new outbox table works.
        room.outbox().insert(OutboxItem("x", "cash", "/v1/cash", "{}", 1L, amount = 40.0))
        assertEquals(1, room.outbox().pending().size)
        assertEquals(1, room.outbox().undo("x"))
        room.close()
    }
}
