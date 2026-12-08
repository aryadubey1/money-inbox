package tech.aryadubey.moneyinbox.sms

import android.app.Notification
import android.content.pm.PackageManager
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import tech.aryadubey.moneyinbox.data.Prefs

/**
 * Catches bank alerts that never reach the SMS inbox: RCS chats in the Messages app and app-only card alerts.
 * Runs only after the user grants notification access. Everything is filtered before it is stored; bodies are never logged.
 */
class BankNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val n = sbn.notification ?: return
        val prefs = Prefs.get(this)
        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)
        val extras = n.extras
        val title = (
            style?.conversationTitle
                ?: extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)
                ?: extras.getCharSequence(Notification.EXTRA_TITLE)
            )?.toString().orEmpty()
        val body = (
            style?.messages?.lastOrNull()?.text
                ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
                ?: extras.getCharSequence(Notification.EXTRA_TEXT)
            )?.toString().orEmpty()
        if (body.isBlank()) return

        val input = NotifFilter.Input(
            pkg = sbn.packageName, title = title, body = body,
            isGroupSummary = (n.flags and Notification.FLAG_GROUP_SUMMARY) != 0,
            isGroupChat = style?.isGroupConversation == true,
        )
        val messagesPkg = Telephony.Sms.getDefaultSmsPackage(this)
        if (NotifFilter.check(input, messagesPkg, prefs.bankNames, prefs.notifApps) != NotifFilter.Verdict.ACCEPT) return

        val sender = if (sbn.packageName == messagesPkg) title else appLabel(sbn.packageName)
        val id = NotifFilter.id(title, body, sbn.postTime)
        scope.launch {
            Ingest.store(this@BankNotificationListener, id, sender, body, sbn.postTime, "notif")
            Ingest.enqueue(this@BankNotificationListener)
        }
    }

    private fun appLabel(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        pkg
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
