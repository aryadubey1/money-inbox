package tech.aryadubey.moneyinbox.sms

import android.content.Context
import android.provider.Telephony
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tech.aryadubey.moneyinbox.data.AppDb
import tech.aryadubey.moneyinbox.data.Entry
import tech.aryadubey.moneyinbox.data.Prefs
import tech.aryadubey.moneyinbox.data.Status
import tech.aryadubey.moneyinbox.net.Api
import tech.aryadubey.moneyinbox.net.Outcome
import tech.aryadubey.moneyinbox.net.SmsPayload
import java.util.concurrent.TimeUnit

object Ingest {
    /** Filter, then queue. Returns true if the SMS was kept. */
    suspend fun accept(ctx: Context, sender: String, body: String, at: Long): Boolean {
        val verdict = SmsFilter.check(sender, body, Prefs.get(ctx).allowList)
        if (verdict != SmsFilter.Verdict.ACCEPT) return false
        AppDb.get(ctx).entries().insert(
            Entry(
                id = SmsFilter.id(sender, body, at), sender = sender, body = body, receivedAt = at,
                amount = SmsFilter.amount(body), direction = SmsFilter.direction(body),
            ),
        )
        return true
    }

    /** Backfill from the SMS inbox (needs READ_SMS). Returns how many were queued. */
    suspend fun importDays(ctx: Context, days: Int = 30): Int = withContext(Dispatchers.IO) {
        val since = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(days.toLong())
        var n = 0
        ctx.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
            "${Telephony.Sms.DATE} >= ?", arrayOf(since.toString()), "${Telephony.Sms.DATE} ASC",
        )?.use { c ->
            while (c.moveToNext()) {
                val sender = c.getString(0) ?: continue
                val body = c.getString(1) ?: continue
                if (accept(ctx, sender, body, c.getLong(2))) n++
            }
        }
        enqueue(ctx)
        n
    }

    fun enqueue(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<UploadWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("upload", ExistingWorkPolicy.APPEND_OR_REPLACE, req)
    }
}

class UploadWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val prefs = Prefs.get(applicationContext)
        if (!prefs.configured || prefs.authError) return Result.success()
        val dao = AppDb.get(applicationContext).entries()
        for (e in dao.pending()) {
            val p = SmsPayload(e.id, e.sender, e.body, Api.isoTime(e.receivedAt))
            when (val o = Api.postSms(prefs.serverUrl, prefs.token, p)) {
                is Outcome.Ok -> {
                    val t = o.res.txn
                    dao.update(
                        e.copy(
                            status = Status.SYNCED, serverStatus = o.res.status,
                            amount = t?.amount ?: e.amount, direction = t?.direction ?: e.direction,
                            merchant = t?.merchant, category = t?.category, account = t?.account, txnId = t?.id,
                        ),
                    )
                }
                Outcome.Auth -> {
                    prefs.authError = true
                    dao.update(e.copy(status = Status.ERROR_AUTH))
                    return Result.failure()
                }
                Outcome.Rejected -> dao.update(e.copy(status = Status.ERROR))
                Outcome.Retry -> return Result.retry()
            }
        }
        return Result.success()
    }
}
