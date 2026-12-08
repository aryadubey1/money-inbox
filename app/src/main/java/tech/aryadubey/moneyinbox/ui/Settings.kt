package tech.aryadubey.moneyinbox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

data class Health(
    val sms: Boolean,
    val notif: Boolean,
    val battery: Boolean,
    val lastCaught: Long,
    val lastSync: Long,
    val now: Long,
)

/** What the import job is doing, for the progress line. */
data class ImportUi(val running: Boolean = false, val text: String? = null, val fraction: Float? = null)

class SettingsActions(
    val back: () -> Unit = {},
    val openSmsPermission: () -> Unit = {},
    val openNotifAccess: () -> Unit = {},
    val openBattery: () -> Unit = {},
    val openAppInfo: () -> Unit = {},
    val testConnection: (url: String, token: String) -> Unit = { _, _ -> },
    val saveServer: (url: String, token: String) -> Unit = { _, _ -> },
    val syncNow: () -> Unit = {},
    val importYear: () -> Unit = {},
    val openNotifSetup: () -> Unit = {},
    val saveBlocked: (List<String>) -> Unit = {},
    val setLock: (Boolean) -> Unit = {},
    val clearLocal: () -> Unit = {},
)

@Composable
fun SettingsContent(
    health: Health,
    url: String,
    token: String,
    blocked: List<String>,
    lock: Boolean,
    message: String?,
    import: ImportUi,
    a: SettingsActions,
) {
    val l = LocalLedger.current
    var u by rememberSaveable { mutableStateOf(url) }
    var t by rememberSaveable { mutableStateOf(token) }
    var b by rememberSaveable { mutableStateOf(blocked.joinToString("\n")) }

    Column(Modifier.fillMaxSize().background(l.bg).statusBarsPadding().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 32.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = Gutter, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = a.back, modifier = Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = l.ink) }
            Text("Settings", style = MaterialTheme.typography.titleLarge, color = l.ink, modifier = Modifier.semantics { heading() })
        }

        SectionTitle("Is it working?")
        Rule()
        val restricted = "Greyed out? Sideloaded apps need one extra step: App info → ⋮ (top right) → Allow restricted settings. Then come back here."
        HealthLine("SMS access", if (health.sms) "Bank SMS are caught as they arrive" else "Needed to catch bank SMS", health.sms, "Allow", a.openSmsPermission)
        if (!health.sms) RestrictedHelp(restricted, a.openAppInfo)
        HealthLine("Notification access", if (health.notif) "Bank chats and app alerts are read" else "Optional: catches RCS chats and app-only alerts", health.notif, "Turn on", a.openNotifSetup)
        if (!health.notif) RestrictedHelp(restricted, a.openAppInfo)
        HealthLine("Battery unrestricted", if (health.battery) "Android won't pause the app" else "Some phones stop background apps and miss alerts", health.battery, "Fix", a.openBattery)
        HealthLine("Last message caught", if (health.lastCaught > 0) Fmt.ago(health.lastCaught, health.now) else "Nothing yet", health.lastCaught > 0, null, null)
        HealthLine("Last sync", if (health.lastSync > 0) Fmt.ago(health.lastSync, health.now) else "Never", health.lastSync > 0, "Sync now", a.syncNow)

        SectionTitle("Server")
        Column(Modifier.padding(horizontal = Gutter), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(u, { u = it }, label = { Text("Server URL") }, placeholder = { Text("https://example.com") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp))
            OutlinedTextField(t, { t = it }, label = { Text("Token") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KhataButton("Save", { a.saveServer(u, t) })
                QuietButton("Test connection", { a.testConnection(u, t) })
            }
            message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = l.ink) }
        }

        SectionTitle("Import past year")
        Column(Modifier.padding(horizontal = Gutter), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Hint("Reads the last 365 days of SMS, keeps only bank money messages, and sends them. Safe to run again: nothing is counted twice.")
            if (import.running || import.text != null) {
                import.text?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = l.ink) }
                if (import.running) {
                    if (import.fraction != null) LinearProgressIndicator(progress = { import.fraction }, modifier = Modifier.fillMaxWidth(), color = l.red, trackColor = l.rules)
                    else LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = l.red, trackColor = l.rules)
                }
            }
            QuietButton(if (import.running) "Importing…" else "Import past year", a.importYear, enabled = !import.running)
        }

        SectionTitle("Bank notifications")
        Rule()
        LedgerLine(onClick = a.openNotifSetup, clickLabel = "Set up", amount = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = l.inkSoft) }) {
            Column {
                Text("Bank names and apps", style = MaterialTheme.typography.bodyLarge, color = l.ink)
                Hint("Which chats and apps count as your bank")
            }
        }

        SectionTitle("Blocked senders")
        Column(Modifier.padding(horizontal = Gutter), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Hint("One per line, e.g. AMAZON. Messages from these are never read.")
            OutlinedTextField(
                b, { b = it; a.saveBlocked(it.split('\n')) },
                placeholder = { Text("None") }, minLines = 3, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
            )
        }

        SectionTitle("Privacy")
        Rule()
        LedgerLine(onClick = { a.setLock(!lock) }, amount = {
            Switch(lock, null, colors = SwitchDefaults.colors(checkedTrackColor = l.red, checkedThumbColor = l.onRed, uncheckedTrackColor = l.bg, uncheckedBorderColor = l.inkSoft, uncheckedThumbColor = l.inkSoft))
        }) {
            Column {
                Text("Fingerprint lock", style = MaterialTheme.typography.bodyLarge, color = l.ink)
                Hint("Asks to unlock each time you open the app, and hides it from screenshots and recents")
            }
        }
        LedgerLine(onClick = a.clearLocal, clickLabel = "Clear") {
            Column {
                Text("Clear history on this phone", style = MaterialTheme.typography.bodyLarge, color = l.ink)
                Hint("Your server's ledger is not touched")
            }
        }
    }
}

@Composable
private fun HealthLine(title: String, detail: String, ok: Boolean, action: String?, onAction: (() -> Unit)?) {
    val l = LocalLedger.current
    LedgerLine(
        onClick = if (!ok || title == "Last sync") onAction else null,
        clickLabel = action,
        amount = {
            if (action != null && onAction != null && (!ok || title == "Last sync")) {
                Text(action, style = MaterialTheme.typography.labelLarge, color = l.red)
            }
        },
    ) {
        Icon(
            if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.Warning, contentDescription = if (ok) "OK" else "Needs attention",
            tint = if (ok) l.moneyIn else l.warn, modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = l.ink)
            Hint(detail)
        }
    }
}

@Composable
private fun RestrictedHelp(text: String, openAppInfo: () -> Unit) {
    val l = LocalLedger.current
    Column(
        Modifier.fillMaxWidth().background(l.surface).clickable(role = Role.Button, onClickLabel = "Open App info", onClick = openAppInfo)
            .heightIn(min = 48.dp).padding(horizontal = Gutter, vertical = 10.dp),
    ) {
        Hint(text)
        Spacer(Modifier.height(4.dp))
        Text("Open App info", style = MaterialTheme.typography.labelLarge, color = l.red)
    }
    Rule()
}
