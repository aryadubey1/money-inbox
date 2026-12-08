package tech.aryadubey.moneyinbox.net

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

@Serializable
data class SmsPayload(
    val id: String,
    val sender: String,
    val body: String,
    @SerialName("received_at") val receivedAt: String,
    val channel: String = "sms",
)

@Serializable
data class CashPayload(
    val id: String,
    val amount: Double,
    val direction: String,
    val category: String? = null,
    val note: String? = null,
    val at: String,
)

@Serializable
data class CategoryPayload(val category: String, val note: String? = null)

@Serializable
data class Txn(
    val id: JsonElement? = null,
    val amount: Double = 0.0,
    val direction: String = "debit",
    val merchant: String? = null,
    val category: String? = null,
    val account: String? = null,
    val note: String? = null,
    val ts: String? = null,
    val channel: String? = null,
    @SerialName("needs_category") val needsCategory: Boolean = false,
) {
    /** Server ids may be numbers or strings. */
    val key: String? get() = (id as? JsonPrimitive)?.contentOrNull
    val numericId: Long? get() = key?.toLongOrNull()
}

@Serializable
data class SmsResponse(val status: String, val txn: Txn? = null)

@Serializable
data class DaySpend(val date: String, val spent: Double = 0.0)

@Serializable
data class CategorySpend(val category: String, val spent: Double = 0.0)

@Serializable
data class Month(
    val spent: Double = 0.0,
    @SerialName("last_month_same_days") val lastMonthSameDays: Double? = null,
    @SerialName("by_category") val byCategory: List<CategorySpend> = emptyList(),
)

@Serializable
data class Balance(
    val account: String? = null,
    val amount: Double,
    @SerialName("as_of") val asOf: String? = null,
    val estimated: Boolean = false,
)

@Serializable
data class Bill(
    val id: JsonElement? = null,
    val name: String,
    val amount: Double? = null,
    val due: String? = null,
    @SerialName("days_left") val daysLeft: Int? = null,
    val covered: Boolean? = null,
)

@Serializable
data class Summary(
    @SerialName("as_of") val asOf: String? = null,
    val today: Double = 0.0,
    val week: List<DaySpend> = emptyList(),
    val month: Month = Month(),
    val balance: Balance? = null,
    val bills: List<Bill> = emptyList(),
    val categories: List<String> = emptyList(),
    val review: List<Txn> = emptyList(),
    val recent: List<Txn> = emptyList(),
)

sealed interface Outcome {
    data class Ok(val body: String) : Outcome
    data object Auth : Outcome          // 401: stop until settings change
    data object Rejected : Outcome      // 400 / 413: retrying will not help
    data object Retry : Outcome         // offline, 404 (server not on v0.2 yet) or 5xx
}

object Api {
    val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }
    private val JSON = "application/json".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    fun isoTime(epochMillis: Long): String =
        OffsetDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), ZoneId.systemDefault())
            .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)

    private fun call(req: Request): Outcome = try {
        http.newCall(req).execute().use { r ->
            when (r.code) {
                200, 201 -> Outcome.Ok(r.body?.string() ?: "")
                401 -> Outcome.Auth
                400, 413 -> Outcome.Rejected
                else -> Outcome.Retry
            }
        }
    } catch (e: IOException) {
        Outcome.Retry
    } catch (e: IllegalArgumentException) {
        Outcome.Rejected
    }

    private fun builder(url: String, token: String, path: String): Request.Builder? = try {
        Request.Builder().url(url + path).header("Authorization", "Bearer $token")
    } catch (e: IllegalArgumentException) {
        null
    }

    fun post(url: String, token: String, path: String, body: String): Outcome =
        builder(url, token, path)?.post(body.toRequestBody(JSON))?.build()?.let(::call) ?: Outcome.Rejected

    fun postSms(url: String, token: String, p: SmsPayload): Outcome =
        post(url, token, "/v1/sms", json.encodeToString(SmsPayload.serializer(), p))

    fun summary(url: String, token: String): Outcome =
        builder(url, token, "/v1/summary")?.get()?.build()?.let(::call) ?: Outcome.Rejected

    fun parseSummary(body: String): Summary? = runCatching { json.decodeFromString(Summary.serializer(), body) }.getOrNull()
    fun parseSms(body: String): SmsResponse? = runCatching { json.decodeFromString(SmsResponse.serializer(), body) }.getOrNull()

    /** Returns null on success, else a short reason for the Settings screen. */
    fun health(url: String, token: String): String? {
        val req = builder(url, token, "/v1/health")?.build() ?: return "That URL doesn't look right"
        return try {
            http.newCall(req).execute().use { r ->
                when (r.code) {
                    200 -> if (r.body?.string()?.contains("\"ok\"") == true) null else "The server answered, but not like Money Inbox expects"
                    401 -> "The server rejected the token (401)"
                    else -> "The server said ${r.code}"
                }
            }
        } catch (e: IOException) {
            "Can't reach the server (${e.javaClass.simpleName})"
        }
    }
}
