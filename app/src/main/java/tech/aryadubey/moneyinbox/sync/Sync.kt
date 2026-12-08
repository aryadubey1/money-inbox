package tech.aryadubey.moneyinbox.sync

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.provider.Telephony
import androidx.core.app.NotificationCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import tech.aryadubey.moneyinbox.R
import tech.aryadubey.moneyinbox.data.AppDb
import tech.aryadubey.moneyinbox.data.OutboxItem
import tech.aryadubey.moneyinbox.data.Prefs
import tech.aryadubey.moneyinbox.data.Status
import tech.aryadubey.moneyinbox.net.Api
import tech.aryadubey.moneyinbox.net.CashPayload
import tech.aryadubey.moneyinbox.net.CategoryPayload
import tech.aryadubey.moneyinbox.net.Outcome
import tech.aryadubey.moneyinbox.net.SmsPayload
import tech.aryadubey.moneyinbox.net.Summary
import tech.aryadubey.moneyinbox.sms.Ingest
import java.util.UUID
import java.util.concurrent.TimeUnit

/** What the screens read: the last summary from the server (cached encrypted) and how syncing is going. */
data class SyncState(val refreshing: Boolean = false, val offline: Boolean = false, val authError: Boolean = false)

object Sync {
    private val _summary = MutableStateFlow<Summary?>(null)
    val summary: StateFlow<Summary?> = _summary
    private val _state = MutableStateFlow(SyncState())
    val state: StateFlow<SyncState> = _state
    private var loaded = false

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        Prefs.get(ctx).summaryJson?.let { _summary.value = Api.parseSummary(it) }
    }

    /** GET /v1/summary. The summary is the truth for totals and the list. */
    suspend fun refresh(ctx: Context) = withContext(Dispatchers.IO) {
        load(ctx)
        val prefs = Prefs.get(ctx)
        if (!prefs.configured) return@withContext
        _state.value = _state.value.copy(refreshing = true)
        when (val o = Api.summary(prefs.serverUrl, prefs.token)) {
            is Outcome.Ok -> {
                val s = Api.parseSummary(o.body)
                if (s != null) {
                    _summary.value = s
                    prefs.summaryJson = o.body
                    prefs.lastSync = System.currentTimeMillis()
                }
                prefs.authError = false
                _state.value = SyncState()
            }
            Outcome.Auth -> { prefs.authError = true; _state.value = SyncState(authError = true) }
            else -> _state.value = SyncState(offline = true)
        }
    }

    fun clearCache(ctx: Context) {
        Prefs.get(ctx).summaryJson = null
        _summary.value = null
    }

    private val net = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun uploadSoon(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<UploadWorker>()
            .setConstraints(net)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("upload", ExistingWorkPolicy.APPEND_OR_REPLACE, req)
    }

    /** [delaySec] leaves time for Undo on a fresh cash entry. */
    fun outboxSoon(ctx: Context, delaySec: Long = 0) {
        val req = OneTimeWorkRequestBuilder<OutboxWorker>()
            .setConstraints(net)
            .setInitialDelay(delaySec, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("outbox", ExistingWorkPolicy.REPLACE, req)
    }

    fun syncNow(ctx: Context) {
        uploadSoon(ctx); outboxSoon(ctx)
    }

    const val IMPORT = "import"

    fun importYear(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<ImportWorker>()
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(IMPORT, ExistingWorkPolicy.KEEP, req)
    }

    // ---- cash + categories (offline outbox) ----

    suspend fun addCash(ctx: Context, amount: Double, credit: Boolean, category: String?, note: String?, at: Long): String {
        val id = UUID.randomUUID().toString()
        val dir = if (credit) "credit" else "debit"
        val p = CashPayload(id, amount, dir, category, note?.takeIf { it.isNotBlank() }, Api.isoTime(at))
        AppDb.get(ctx).outbox().insert(
            OutboxItem(
                id = id, kind = "cash", path = "/v1/cash", payload = Api.json.encodeToString(CashPayload.serializer(), p),
                createdAt = at, amount = amount, direction = dir, category = category, note = p.note,
            ),
        )
        category?.let { Prefs.get(ctx).usedCategory(it) }
        outboxSoon(ctx, delaySec = 6)
        return id
    }

    /** True if it was still unsent and is now gone. */
    suspend fun undo(ctx: Context, id: String): Boolean = AppDb.get(ctx).outbox().undo(id) == 1

    suspend fun setCategory(ctx: Context, txnId: String, category: String, note: String?) {
        val p = CategoryPayload(category, note?.takeIf { it.isNotBlank() })
        AppDb.get(ctx).outbox().insert(
            OutboxItem(
                id = "cat-$txnId-${System.currentTimeMillis()}", kind = "category", path = "/v1/txns/$txnId",
                payload = Api.json.encodeToString(CategoryPayload.serializer(), p),
                createdAt = System.currentTimeMillis(), category = category, note = p.note, target = txnId,
            ),
        )
        outboxSoon(ctx)
    }

    /** Sends every pending SMS/notification. Shared by the upload and import workers. */
    suspend fun uploadPending(ctx: Context, progress: suspend (done: Int, total: Int) -> Unit = { _, _ -> }): Outcome {
        val prefs = Prefs.get(ctx)
        if (!prefs.configured || prefs.authError) return Outcome.Ok("")
        val dao = AppDb.get(ctx).entries()
        val list = dao.pending()
        list.forEachIndexed { i, e ->
            progress(i, list.size)
            val p = SmsPayload(e.id, e.sender, e.body, Api.isoTime(e.receivedAt), e.channel)
            when (val o = Api.postSms(prefs.serverUrl, prefs.token, p)) {
                is Outcome.Ok -> {
                    val res = Api.parseSms(o.body)
                    val t = res?.txn
                    dao.update(
                        e.copy(
                            status = Status.SYNCED, serverStatus = res?.status,
                            amount = t?.amount ?: e.amount, direction = t?.direction ?: e.direction,
                            merchant = t?.merchant, category = t?.category, account = t?.account, txnId = t?.numericId,
                        ),
                    )
                }
                Outcome.Auth -> {
                    prefs.authError = true
                    return Outcome.Auth
                }
                Outcome.Rejected -> dao.update(e.copy(status = Status.ERROR))
                Outcome.Retry -> return Outcome.Retry
            }
        }
        progress(list.size, list.size)
        if (list.isNotEmpty()) prefs.lastSync = System.currentTimeMillis()
        return Outcome.Ok("")
    }

    suspend fun sendOutbox(ctx: Context): Outcome {
        val prefs = Prefs.get(ctx)
        if (!prefs.configured || prefs.authError) return Outcome.Ok("")
        val dao = AppDb.get(ctx).outbox()
        dao.requeue()
        var sent = 0
        for (item in dao.pending()) {
            if (dao.claim(item.id) != 1) continue // undone meanwhile
            when (Api.post(prefs.serverUrl, prefs.token, item.path, item.payload)) {
                is Outcome.Ok -> { dao.delete(item.id); sent++ }
                Outcome.Auth -> {
                    dao.setStatus(item.id, Status.PENDING)
                    prefs.authError = true
                    return Outcome.Auth
                }
                Outcome.Rejected -> dao.setStatus(item.id, Status.ERROR)
                // 404 until the server has v0.2 switched on: keep it and try again later.
                Outcome.Retry -> { dao.setStatus(item.id, Status.PENDING); return Outcome.Retry }
            }
        }
        if (sent > 0) prefs.lastSync = System.currentTimeMillis()
        return Outcome.Ok("")
    }
}

private fun Outcome.toResult(): androidx.work.ListenableWorker.Result = when (this) {
    Outcome.Retry -> androidx.work.ListenableWorker.Result.retry()
    Outcome.Auth -> androidx.work.ListenableWorker.Result.failure()
    else -> androidx.work.ListenableWorker.Result.success()
}

class UploadWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val r = Sync.uploadPending(applicationContext)
        if (r is Outcome.Ok) runCatching { Sync.refresh(applicationContext) }
        return r.toResult()
    }
}

class OutboxWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val r = Sync.sendOutbox(applicationContext)
        if (r is Outcome.Ok) runCatching { Sync.refresh(applicationContext) }
        return r.toResult()
    }
}

/** "Import past year": reads 365 days of SMS, filters, then sends. Runs as a foreground job so it survives leaving the app. */
class ImportWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    companion object {
        const val PHASE = "phase"; const val DONE = "done"; const val TOTAL = "total"; const val KEPT = "kept"
        private const val CHANNEL = "import"
        private const val NOTIF_ID = 42
    }

    private fun info(text: String): ForegroundInfo {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Import", NotificationManager.IMPORTANCE_LOW))
        }
        val n = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_ledger)
            .setContentTitle("Importing the past year")
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .build()
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(NOTIF_ID, n)
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = info("Starting…")

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        runCatching { setForeground(info("Reading messages…")) }
        val ctx = applicationContext
        val since = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(365)
        var kept = 0
        try {
            ctx.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
                "${Telephony.Sms.DATE} >= ?", arrayOf(since.toString()), "${Telephony.Sms.DATE} ASC",
            )?.use { c ->
                val total = c.count
                var i = 0
                while (c.moveToNext()) {
                    i++
                    val sender = c.getString(0) ?: continue
                    val body = c.getString(1) ?: continue
                    if (Ingest.acceptSms(ctx, sender, body, c.getLong(2))) kept++
                    if (i % 100 == 0) setProgress(workDataOf(PHASE to "reading", DONE to i, TOTAL to total, KEPT to kept))
                }
            }
        } catch (e: SecurityException) {
            return@withContext Result.failure(workDataOf(PHASE to "no_permission"))
        }
        val r = Sync.uploadPending(ctx) { done, total ->
            setProgress(workDataOf(PHASE to "sending", DONE to done, TOTAL to total, KEPT to kept))
            if (done % 20 == 0) runCatching { setForeground(info("Sending $done of $total")) }
        }
        if (r is Outcome.Ok) runCatching { Sync.refresh(ctx) }
        when (r) {
            Outcome.Retry -> Result.retry()
            Outcome.Auth -> Result.failure(workDataOf(PHASE to "auth"))
            else -> Result.success(workDataOf(PHASE to "done", KEPT to kept))
        }
    }
}
