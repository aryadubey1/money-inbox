package tech.aryadubey.moneyinbox.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import tech.aryadubey.moneyinbox.sms.NotifFilter

/**
 * Everything small the app keeps: server, token, lists, flags and the last summary.
 * All of it is encrypted with a key held in the Android Keystore (the summary has amounts, so it never goes to Room).
 */
class Prefs private constructor(private val sp: SharedPreferences) {
    private fun list(key: String, def: List<String>): List<String> =
        sp.getString(key, null)?.split('\n')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: def

    private fun putList(key: String, v: List<String>) =
        sp.edit().putString(key, v.map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")).apply()

    var serverUrl: String
        get() = sp.getString("url", "") ?: ""
        set(v) = sp.edit().putString("url", v.trim().trimEnd('/')).apply()
    var token: String
        get() = sp.getString("token", "") ?: ""
        set(v) = sp.edit().putString("token", v.trim()).apply()
    var authError: Boolean
        get() = sp.getBoolean("auth_error", false)
        set(v) = sp.edit().putBoolean("auth_error", v).apply()

    /** Senders never read (starts empty). Replaces the v0.1 allow-list. */
    var blockedSenders: List<String>
        get() = list("blocked", emptyList())
        set(v) = putList("blocked", v)

    /** Conversation titles in the Messages app that count as a bank. */
    var bankNames: List<String>
        get() = list("banks", NotifFilter.DEFAULT_BANKS)
        set(v) = putList("banks", v)

    /** Package names of apps whose notifications are read (none by default). */
    var notifApps: Set<String>
        get() = sp.getStringSet("notif_apps", emptySet())?.toSet() ?: emptySet()
        set(v) = sp.edit().putStringSet("notif_apps", v).apply()

    var lockEnabled: Boolean
        get() = sp.getBoolean("lock", false)
        set(v) = sp.edit().putBoolean("lock", v).apply()

    var onboarded: Boolean
        get() = sp.getBoolean("onboarded", false)
        set(v) = sp.edit().putBoolean("onboarded", v).apply()

    var lastCaught: Long
        get() = sp.getLong("last_caught", 0L)
        set(v) = sp.edit().putLong("last_caught", v).apply()

    var lastSync: Long
        get() = sp.getLong("last_sync", 0L)
        set(v) = sp.edit().putLong("last_sync", v).apply()

    var summaryJson: String?
        get() = sp.getString("summary", null)
        set(v) = sp.edit().putString("summary", v).apply()

    /** How often each category was picked for cash, so the most used come first. */
    var categoryUse: Map<String, Int>
        get() = sp.getString("cat_use", null)?.let {
            runCatching { Json.decodeFromString(USE, it) }.getOrNull()
        } ?: emptyMap()
        set(v) = sp.edit().putString("cat_use", Json.encodeToString(USE, v)).apply()

    fun usedCategory(c: String) {
        val m = categoryUse.toMutableMap(); m[c] = (m[c] ?: 0) + 1; categoryUse = m
    }

    val configured get() = serverUrl.isNotEmpty() && token.isNotEmpty()

    companion object {
        private val USE = MapSerializer(String.serializer(), Int.serializer())
        private val Json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

        @Volatile private var inst: Prefs? = null
        fun get(ctx: Context): Prefs = inst ?: synchronized(this) {
            inst ?: run {
                val c = ctx.applicationContext
                val key = MasterKey.Builder(c).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
                val sp = EncryptedSharedPreferences.create(
                    c, "secure_prefs", key,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
                )
                // v0.1's sender allow-list is no longer used.
                if (sp.contains("allow")) sp.edit().remove("allow").apply()
                Prefs(sp).also { inst = it }
            }
        }
    }
}
