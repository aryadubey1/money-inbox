package tech.aryadubey.moneyinbox.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Joins multipart SMS, filters on-device, queues accepted ones for upload. Never logs bodies. */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        val grouped = parts.filterNotNull().groupBy { it.originatingAddress ?: "" }
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                var any = false
                for ((sender, msgs) in grouped) {
                    if (sender.isEmpty()) continue
                    val body = msgs.joinToString("") { it.messageBody ?: "" }
                    val at = msgs.first().timestampMillis
                    if (Ingest.acceptSms(ctx, sender, body, at)) any = true
                }
                if (any) Ingest.enqueue(ctx)
            } finally {
                pending.finish()
            }
        }
    }
}
