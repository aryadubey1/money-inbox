package tech.aryadubey.moneyinbox

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import tech.aryadubey.moneyinbox.data.Prefs
import tech.aryadubey.moneyinbox.ui.App
import tech.aryadubey.moneyinbox.ui.AppTheme
import tech.aryadubey.moneyinbox.ui.Lock
import tech.aryadubey.moneyinbox.ui.LockContent

/** FragmentActivity because BiometricPrompt needs one. */
class MainActivity : FragmentActivity() {
    companion object {
        const val ACTION_CASH = "tech.aryadubey.moneyinbox.CASH"
    }

    private var cashRequests by mutableIntStateOf(0)
    private var locked by mutableStateOf(false)
    private var prompting = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val prefs = Prefs.get(this)
        applySecure(prefs.lockEnabled)
        locked = prefs.lockEnabled
        if (intent?.action == ACTION_CASH && savedInstanceState == null) cashRequests++
        setContent {
            AppTheme {
                if (locked) LockContent(::unlock)
                else App(cashRequests, onCashConsumed = { cashRequests = 0 }) { on -> applySecure(on) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ACTION_CASH) cashRequests++
    }

    override fun onResume() {
        super.onResume()
        if (locked) unlock()
    }

    override fun onStop() {
        super.onStop()
        // Lock again when the app leaves the screen (not on rotation).
        if (Prefs.get(this).lockEnabled && !isChangingConfigurations) locked = true
    }

    private fun unlock() {
        if (prompting) return
        prompting = true
        Lock.authenticate(this, "Unlock Money Inbox") { ok ->
            prompting = false
            if (ok) locked = false
        }
    }

    private fun applySecure(on: Boolean) {
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
}
