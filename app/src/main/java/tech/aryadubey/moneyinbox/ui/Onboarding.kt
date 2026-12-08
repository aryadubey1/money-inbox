package tech.aryadubey.moneyinbox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
private fun Bullet(text: String) {
    val l = LocalLedger.current
    Row(Modifier.padding(vertical = 3.dp)) {
        Text("–", style = MaterialTheme.typography.bodyMedium, color = l.inkSoft, modifier = Modifier.width(16.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = l.inkSoft)
    }
}

/** One setup step as a ledger line: the step, why, and its button (or a tick when done). */
@Composable
private fun Step(n: Int, title: String, why: List<String>, done: Boolean, action: String, onAction: () -> Unit, optional: Boolean = false) {
    val l = LocalLedger.current
    Column(Modifier.fillMaxWidth().padding(horizontal = Gutter, vertical = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$n", style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = TNUM), color = l.red, modifier = Modifier.width(26.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, color = l.ink, modifier = Modifier.weight(1f))
            if (optional && !done) Hint("optional")
        }
        Column(Modifier.padding(start = 26.dp, top = 6.dp)) {
            why.forEach { Bullet(it) }
            Spacer(Modifier.height(10.dp))
            if (done) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Check, null, tint = l.moneyIn, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Done", style = MaterialTheme.typography.labelLarge, color = l.moneyIn)
                }
            } else {
                QuietButton(action, onAction)
            }
        }
    }
    Rule()
}

@Composable
fun FirstRunContent(sms: Boolean, notif: Boolean, configured: Boolean, onSms: () -> Unit, onNotif: () -> Unit, onServer: () -> Unit, onStart: () -> Unit) {
    val l = LocalLedger.current
    Column(Modifier.fillMaxSize().background(l.bg).statusBarsPadding().verticalScroll(rememberScrollState()).navigationBarsPadding()) {
        Column(Modifier.padding(horizontal = Gutter).padding(top = 40.dp, bottom = 20.dp)) {
            Icon(LedgerIcons.Khata, null, tint = l.red, modifier = Modifier.size(48.dp))
            Spacer(Modifier.height(18.dp))
            Text("Your khata, kept by itself", style = MaterialTheme.typography.headlineSmall, color = l.ink, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(8.dp))
            Text(
                "Money Inbox reads your bank alerts on this phone and sends only the money ones to your own server. Cash you add by hand.",
                style = MaterialTheme.typography.bodyLarge, color = l.inkSoft,
            )
        }
        Rule()
        Step(
            1, "Allow SMS", listOf(
                "Read: SMS from business senders (like AX-KOTAKB) that mention an amount and a money or bill word.",
                "Never read: messages from phone numbers, so personal chats stay out.",
                "OTPs and PINs are dropped on the phone, never stored or sent.",
            ), sms, "Allow SMS", onSms,
        )
        Step(
            2, "Bank notifications", listOf(
                "Some banks send chats (RCS) or app alerts that never reach the SMS inbox.",
                "Only Messages chats named like your bank, and apps you tick, are read.",
            ), notif, "Set up", onNotif, optional = true,
        )
        Step(3, "Connect your server", listOf("Paste the server link and token you were given."), configured, "Open settings", onServer)
        Column(Modifier.padding(Gutter)) {
            KhataButton(if (sms) "Open my khata" else "Skip for now", onStart, modifier = Modifier.fillMaxWidth())
        }
    }
}

data class AppChoice(val pkg: String, val label: String, val likelyMoney: Boolean)

@Composable
fun NotifSetupContent(
    access: Boolean,
    banks: List<String>,
    apps: List<AppChoice>,
    picked: Set<String>,
    onBack: () -> Unit,
    onOpenAccess: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onBanks: (List<String>) -> Unit,
    onToggleApp: (String, Boolean) -> Unit,
) {
    val l = LocalLedger.current
    var b by rememberSaveable { mutableStateOf(banks.joinToString("\n")) }
    LazyColumn(Modifier.fillMaxSize().background(l.bg).statusBarsPadding().navigationBarsPadding()) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = Gutter, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = l.ink) }
                Text("Bank notifications", style = MaterialTheme.typography.titleLarge, color = l.ink, modifier = Modifier.semantics { heading() })
            }
            Column(Modifier.padding(horizontal = Gutter, vertical = 8.dp)) {
                Text(
                    "Some banks send chats (RCS) instead of SMS, and some cards only alert from their app. These never reach the SMS inbox, so Money Inbox can read the notification instead.",
                    style = MaterialTheme.typography.bodyLarge, color = l.inkSoft,
                )
                Spacer(Modifier.height(8.dp))
                Bullet("Messages app: only chats whose name matches a bank below. A friend writing “paid Rs.500” is ignored.")
                Bullet("Other apps: only the ones you tick.")
                Bullet("OTPs are dropped and group chats skipped, before anything is stored.")
                Spacer(Modifier.height(14.dp))
                if (access) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Check, null, tint = l.moneyIn, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Notification access is on", style = MaterialTheme.typography.labelLarge, color = l.moneyIn)
                    }
                } else {
                    KhataButton("Turn on notification access", onOpenAccess)
                    Spacer(Modifier.height(10.dp))
                    Hint("Switch greyed out? App info → ⋮ → Allow restricted settings, then try again.")
                    QuietButton("Open App info", onOpenAppInfo, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
        item { SectionTitle("Bank names") }
        item {
            Column(Modifier.padding(horizontal = Gutter)) {
                Hint("One per line. Matches a whole word or the start of one, any case.")
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(b, { b = it; onBanks(it.split('\n')) }, minLines = 4, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp))
            }
        }
        item { SectionTitle("Apps") }
        item { Rule() }
        if (apps.isEmpty()) item { Hint("No apps found.", Modifier.padding(Gutter)) }
        items(apps, key = { it.pkg }) { app ->
            val on = app.pkg in picked
            LedgerLine(onClick = { onToggleApp(app.pkg, !on) }, amount = {
                Checkbox(on, null, colors = CheckboxDefaults.colors(checkedColor = l.red, checkmarkColor = l.onRed, uncheckedColor = l.inkSoft))
            }) {
                Column {
                    Text(app.label, style = MaterialTheme.typography.bodyLarge, color = l.ink)
                    if (app.likelyMoney) Hint("looks like a money app")
                }
            }
        }
    }
}

@Composable
fun LockContent(onUnlock: () -> Unit) {
    val l = LocalLedger.current
    Column(
        Modifier.fillMaxSize().background(l.bg).padding(Gutter),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(LedgerIcons.Khata, null, tint = l.red, modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(16.dp))
        Text("Money Inbox is locked", style = MaterialTheme.typography.titleLarge, color = l.ink)
        Spacer(Modifier.height(20.dp))
        KhataButton("Unlock", onUnlock)
    }
}
