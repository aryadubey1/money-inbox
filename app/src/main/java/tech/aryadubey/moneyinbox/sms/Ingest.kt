package tech.aryadubey.moneyinbox.sms

import android.content.Context
import tech.aryadubey.moneyinbox.data.AppDb
import tech.aryadubey.moneyinbox.data.Entry
import tech.aryadubey.moneyinbox.data.Prefs
import tech.aryadubey.moneyinbox.sync.Sync

object Ingest {
    /** SMS: filter, then store. Returns true if kept. Never logs bodies. */
    suspend fun acceptSms(ctx: Context, sender: String, body: String, at: Long): Boolean {
        val prefs = Prefs.get(ctx)
        if (SmsFilter.check(sender, body, prefs.blockedSenders) != SmsFilter.Verdict.ACCEPT) return false
        return store(ctx, SmsFilter.id(sender, body, at), sender, body, at, "sms")
    }

    /** Notifications are already filtered by [NotifFilter]. */
    suspend fun store(ctx: Context, id: String, sender: String, body: String, at: Long, channel: String): Boolean {
        val inserted = AppDb.get(ctx).entries().insert(
            Entry(
                id = id, sender = sender, body = body, receivedAt = at, channel = channel,
                amount = SmsFilter.amount(body), direction = SmsFilter.direction(body),
            ),
        )
        if (inserted != -1L) Prefs.get(ctx).lastCaught = System.currentTimeMillis()
        return true
    }

    fun enqueue(ctx: Context) = Sync.uploadSoon(ctx)
}
