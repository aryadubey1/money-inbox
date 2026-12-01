package tech.aryadubey.moneyinbox.net

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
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
)

@Serializable
data class Txn(
    val id: Long,
    val amount: Double,
    val direction: String,
    val merchant: String? = null,
    val category: String? = null,
    val account: String? = null,
)

@Serializable
data class SmsResponse(val status: String, val txn: Txn? = null)

sealed interface Outcome {
    data class Ok(val res: SmsResponse) : Outcome
    data object Auth : Outcome          // 401: stop until settings change
    data object Rejected : Outcome      // 400 / 413: retrying will not help
    data object Retry : Outcome         // network or 5xx
}

object Api {
    private val json = Json { ignoreUnknownKeys = true }
    private val JSON = "application/json".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    fun isoTime(epochMillis: Long): String =
        OffsetDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), ZoneId.systemDefault())
            .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)

    fun postSms(url: String, token: String, p: SmsPayload): Outcome {
        val req = Request.Builder()
            .url("$url/v1/sms")
            .header("Authorization", "Bearer $token")
            .post(json.encodeToString(p).toRequestBody(JSON))
            .build()
        return try {
            http.newCall(req).execute().use { r ->
                when {
                    r.code == 200 -> Outcome.Ok(json.decodeFromString<SmsResponse>(r.body!!.string()))
                    r.code == 401 -> Outcome.Auth
                    r.code == 400 || r.code == 413 -> Outcome.Rejected
                    else -> Outcome.Retry
                }
            }
        } catch (e: IOException) {
            Outcome.Retry
        } catch (e: Exception) {
            Outcome.Rejected
        }
    }

    /** Returns null on success, else a short reason for the Settings screen. */
    fun health(url: String, token: String): String? {
        val req = try {
            Request.Builder().url("$url/v1/health").header("Authorization", "Bearer $token").build()
        } catch (e: IllegalArgumentException) {
            return "Invalid URL"
        }
        return try {
            http.newCall(req).execute().use { r ->
                when (r.code) {
                    200 -> if (r.body?.string()?.contains("\"ok\"") == true) null else "Unexpected reply"
                    401 -> "Token rejected (401)"
                    else -> "Server said ${r.code}"
                }
            }
        } catch (e: IOException) {
            "Can't reach server: ${e.javaClass.simpleName}"
        }
    }
}
