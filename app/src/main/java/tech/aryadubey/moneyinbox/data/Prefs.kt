package tech.aryadubey.moneyinbox.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import tech.aryadubey.moneyinbox.sms.SmsFilter

/** Server URL, token and allow-list, encrypted with a key held in the Android Keystore. */
class Prefs private constructor(private val sp: SharedPreferences) {
    var serverUrl: String
        get() = sp.getString("url", "") ?: ""
        set(v) = sp.edit().putString("url", v.trim().trimEnd('/')).apply()
    var token: String
        get() = sp.getString("token", "") ?: ""
        set(v) = sp.edit().putString("token", v.trim()).apply()
    var allowList: List<String>
        get() = sp.getString("allow", null)?.split('\n')?.map { it.trim() }?.filter { it.isNotEmpty() }
            ?: SmsFilter.DEFAULT_SENDERS
        set(v) = sp.edit().putString("allow", v.joinToString("\n")).apply()
    var authError: Boolean
        get() = sp.getBoolean("auth_error", false)
        set(v) = sp.edit().putBoolean("auth_error", v).apply()

    val configured get() = serverUrl.isNotEmpty() && token.isNotEmpty()

    companion object {
        @Volatile private var inst: Prefs? = null
        fun get(ctx: Context): Prefs = inst ?: synchronized(this) {
            inst ?: run {
                val c = ctx.applicationContext
                val key = MasterKey.Builder(c).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
                Prefs(
                    EncryptedSharedPreferences.create(
                        c, "secure_prefs", key,
                        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
                    ),
                ).also { inst = it }
            }
        }
    }
}
